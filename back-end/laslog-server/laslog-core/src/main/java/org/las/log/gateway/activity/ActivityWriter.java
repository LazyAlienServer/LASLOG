package org.las.log.gateway.activity;

import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.gateway.GatewayServiceIdentity;
import org.las.log.gateway.GatewayServiceIdentity.Proof;
import org.las.log.time.TimeAuthority;

/** A transactional, gateway-owned observational stream; never participates in admission or execution. */
final class ActivityWriter {
    record Arrival(UUID connectionId, UUID serverId, UUID transferId, long arrivalSequence) { }
    record Lease(UUID generation, int heartbeatSeconds, UUID freshnessToken) { }
    record Acknowledgement(UUID freshnessToken) { }

    private final ActivityStore store;
    private final GatewayServiceIdentity identities;
    private final TimeAuthority time;
    private final ActivitySettings settings;

    ActivityWriter(ActivityStore store, GatewayServiceIdentity identities, TimeAuthority time, ActivitySettings settings) {
        this.store = store;
        this.identities = identities;
        this.time = time;
        this.settings = settings;
    }

    Lease acquire(Proof proof) {
        return store.transact(() -> identities.withCurrent(proof, null, () -> {
            if (!store.hasTarget(proof.gatewayId())) throw new ApiException(ApiErrorCode.ACCESS_DENIED);
            var generation = UUID.randomUUID();
            var token = UUID.randomUUID();
            var now = now();
            store.ensureSession(proof, settings.processGeneration(), generation, token, now);
            var session = store.lockSession(proof.gatewayId());
            if (generation.equals(session.generation())) return new Lease(generation, settings.heartbeatSeconds(), token);
            now = now();
            requireClock(session, now);
            if (current(proof, session) && now.isBefore(session.watermark().plusSeconds(settings.staleSeconds()))) {
                throw conflict();
            }
            store.replaceSession(proof, settings.processGeneration(), generation, token, now);
            return new Lease(generation, settings.heartbeatSeconds(), token);
        }));
    }

    Acknowledgement heartbeat(Proof proof, UUID generation, long sequence, UUID token, List<Arrival> arrivals) {
        var fingerprint = fingerprint(arrivals);
        var active = encode(arrivals);
        return store.transact(() -> identities.withCurrent(proof, null, () -> {
            var session = store.lockSession(proof.gatewayId());
            if (session == null || !current(proof, session) || !session.generation().equals(generation)) throw conflict();
            var now = now();
            requireClock(session, now);
            var deadline = session.watermark().plusSeconds(settings.staleSeconds());
            if (!now.isBefore(deadline)) throw conflict();
            if (sequence == session.sequence() && token.equals(session.previousToken())
                    && Arrays.equals(fingerprint, session.fingerprint())) {
                time.before(deadline);
                return new Acknowledgement(session.token());
            }
            if (sequence <= session.sequence() || !token.equals(session.token())) throw conflict();
            var next = UUID.randomUUID();
            var previous = sequence - 1 == session.sequence() ? session.lastAcceptedAt() : null;
            if (previous != null && !arrivals.isEmpty()) store.pinCoverage();
            if (!arrivals.isEmpty()) store.lockArrivals(proof.gatewayId(), active);
            Instant acceptedAt = now();
            requireClock(session, acceptedAt);
            if (!acceptedAt.isBefore(deadline)) throw conflict();
            boolean allIncluded = store.acceptSnapshot(proof.gatewayId(), active, arrivals.size(), previous, acceptedAt, settings.staleSeconds());
            // Deletion finds affected receipts through live arrivals; excluded entries have no such row.
            // A partial success advances the session but is not replayable, even if the caller lost its reply.
            store.advance(proof.gatewayId(), sequence, next, allIncluded ? fingerprint : null, acceptedAt);
            time.before(deadline);
            return new Acknowledgement(next);
        }));
    }

    private boolean current(Proof proof, ActivityMapper.Session session) {
        return settings.processGeneration().equals(session.processGeneration()) && proof.generation() == session.credentialGeneration();
    }

    private Instant now() { return time.instant().truncatedTo(ChronoUnit.MICROS); }

    private static void requireClock(ActivityMapper.Session session, Instant now) {
        if (now.isBefore(session.watermark())) throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }

    private static ApiException conflict() { return new ApiException(ApiErrorCode.STATE_CONFLICT); }

    private static byte[] fingerprint(List<Arrival> arrivals) {
        final MessageDigest digest;
        try { digest = MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
        var bytes = ByteBuffer.allocate(3 * 2 * Long.BYTES + Long.BYTES);
        for (var arrival : arrivals) {
            put(bytes, arrival.connectionId()); put(bytes, arrival.serverId()); put(bytes, arrival.transferId());
            bytes.putLong(arrival.arrivalSequence());
            digest.update(bytes.flip());
            bytes.clear();
        }
        return digest.digest();
    }

    private static String encode(List<Arrival> arrivals) {
        var json = new StringBuilder(2 + arrivals.size() * 176).append('[');
        for (var a : arrivals) {
            if (json.length() > 1) json.append(',');
            json.append("{\"connection_id\":\"").append(a.connectionId()).append("\",\"server_id\":\"").append(a.serverId())
                    .append("\",\"transfer_id\":\"").append(a.transferId()).append("\",\"arrival_sequence\":")
                    .append(a.arrivalSequence()).append('}');
        }
        return json.append(']').toString();
    }

    private static void put(ByteBuffer buffer, UUID id) {
        buffer.putLong(id.getMostSignificantBits()).putLong(id.getLeastSignificantBits());
    }
}
