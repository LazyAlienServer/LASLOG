package org.las.log.gateway.source;

import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Function;
import org.las.log.api.*;
import org.las.log.authorization.AuthorizationRequest;
import org.las.log.authorization.AuthorizationSubjects;
import org.las.log.authorization.PlatformAuthority;
import org.las.log.gateway.GatewayServiceIdentity;
import org.las.log.gateway.login.infrastructure.GatewayLoginMapper;
import org.las.log.identity.access.*;
import org.las.log.identity.session.*;
import org.las.log.platform.PlatformJournal;
import org.las.log.platform.entry.EntryActor;
import org.las.log.platform.entry.EntrySubjects;
import org.las.log.server.ServerAuthority;
import org.las.log.time.TimeAuthority;
import org.springframework.transaction.*;
import org.springframework.transaction.support.TransactionTemplate;

/** Actual exact-attempt observations only; no network signal participates in authorization. */
public final class NetworkSourceService {
    public record Report(
            UUID nativeHandle,
            String provenance,
            String authorityId,
            String socketPeer,
            String playerAddress) {
        @Override
        public String toString() {
            return "SourceReport[REDACTED]";
        }
    }

    public record Receipt(String state) {}

    public record Masked(String source, String provenance, Instant ageAnchor, Instant expiresAt) {}

    public record Full(String address, String provenance, Instant ageAnchor, Instant expiresAt) {
        @Override
        public String toString() {
            return "NetworkSourceDisclosure[REDACTED]";
        }
    }

    private final NetworkSourceMapper mapper;
    private final GatewayLoginMapper login;
    private final GatewayServiceIdentity machines;
    private final NetworkSourceProperties policy;
    private final TokenSnapshotCipher cipher;
    private final EntrySubjects.Command entry;
    private final SessionTokenCustody sessions;
    private final PasswordEvidenceCustody passwords;
    private final SsoAccessObservationService access;
    private final ServerAuthority servers;
    private final TimeAuthority time;
    private final String issuer;
    private final TransactionTemplate denial;
    private final AuthorizationSubjects facts;

    public NetworkSourceService(
            NetworkSourceMapper mapper,
            GatewayLoginMapper login,
            GatewayServiceIdentity machines,
            NetworkSourceProperties policy,
            EntrySubjects.Command entry,
            SessionTokenCustody sessions,
            PasswordEvidenceCustody passwords,
            SsoAccessObservationService access,
            ServerAuthority servers,
            TimeAuthority time,
            String issuer,
            PlatformTransactionManager transactions,
            AuthorizationSubjects facts) {
        policy.validate();
        this.mapper = mapper;
        this.login = login;
        this.machines = machines;
        this.policy = policy;
        cipher = policy.cipher();
        this.entry = entry;
        this.sessions = sessions;
        this.passwords = passwords;
        this.access = access;
        this.servers = servers;
        this.time = time;
        this.issuer = issuer;
        this.facts = facts;
        denial = new TransactionTemplate(transactions);
        denial.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public Receipt report(GatewayServiceIdentity.Proof proof, UUID attempt, Report input) {
        if (attempt == null || input == null || input.nativeHandle() == null) invalid();
        String socket = SourceAddress.canonical(input.socketPeer()),
                player = SourceAddress.canonical(input.playerAddress());
        policy.authority(
                proof.gatewayId(), input.authorityId(), input.provenance(), socket, player);
        return machines.withCurrent(
                proof,
                null,
                () -> {
                    if (login.lockNative(proof.gatewayId(), input.nativeHandle()) == null)
                        missing();
                    var stored = login.attempt(attempt);
                    if (stored == null
                            || !stored.gateway().equals(proof.gatewayId())
                            || !stored.handle().equals(input.nativeHandle())) missing();
                    Instant at = now(), anchor = stored.issuedAt();
                    if (anchor.isAfter(at) || !at.isBefore(anchor.plusSeconds(30L * 86400)))
                        missing();
                    time.before(anchor.plusSeconds(30L * 86400));
                    var previous = mapper.get(attempt);
                    String digestKey = previous == null ? cipher.activeKeyId() : previous.keyId();
                    if (digestKey == null)
                        throw new ApiException(ApiErrorCode.IDEMPOTENCY_CONFLICT);
                    String digest =
                            cipher.revocationDigest(
                                    digestKey,
                                    "minecraft-network-source",
                                    proof.gatewayId().toString(),
                                    attempt.toString(),
                                    input.provenance() + "|" + input.authorityId(),
                                    socket + "|" + player);
                    if (previous != null) {
                        if (previous.fingerprint() == null
                                || !previous.fingerprint().equals(digest))
                            throw new ApiException(ApiErrorCode.IDEMPOTENCY_CONFLICT);
                        return new Receipt("ACCEPTED");
                    }
                    var encrypted =
                            cipher.encrypt(
                                    proof.gatewayId(),
                                    attempt,
                                    "minecraft-network-source",
                                    new TokenSnapshot(
                                            new TokenSnapshot.Token(
                                                    player,
                                                    anchor,
                                                    anchor.plusSeconds(30L * 86400)),
                                            null,
                                            Set.of()));
                    required(
                            mapper.insert(
                                    new NetworkSourceMapper.Row(
                                            attempt,
                                            proof.gatewayId(),
                                            input.nativeHandle(),
                                            anchor,
                                            input.provenance(),
                                            input.authorityId(),
                                            SourceAddress.masked(player),
                                            encrypted.keyId(),
                                            encrypted.nonce(),
                                            encrypted.ciphertext(),
                                            digest)));
                    return new Receipt("ACCEPTED");
                });
    }

    public Masked server(EntryActor actor, UUID server, UUID connection) {
        return browser(
                actor,
                false,
                p -> {
                    var request = new AuthorizationRequest("server.session.read", "SERVER", server);
                    if (!entry.shareProfile(p)) unavailable();
                    var caller = facts.ownWithReadiness(issuer, actor.subject());
                    org.las.log.authorization.PeopleAdmission.requireCaller(
                            Boolean.TRUE.equals(caller.ready()));
                    var proof = servers.resolve(caller, request);
                    if (!proof.candidate()) missing();
                    if (proof.until() != null) time.before(proof.until());
                    var c = mapper.connection(connection);
                    if (c == null || !mapper.allowed(connection, server)) missing();
                    var result = masked(row(c.attempt(), 90));
                    servers.recheck(facts.own(issuer, actor.subject()), request, proof);
                    return result;
                });
    }

    public Full investigate(
            EntryActor actor, UUID connection, String reason, boolean confirmed, String request) {
        if (connection == null
                || !confirmed
                || reason == null
                || reason.isBlank()
                || reason.codePointCount(0, reason.length()) > 512
                || reason.codePoints().anyMatch(Character::isISOControl)) invalid();
        boolean[] authenticated = {false};
        UUID[] auditPrincipal = {null};
        try {
            return browser(
                    actor,
                    () -> authenticated[0] = true,
                    p -> {
                        var principal = entry.findPrincipal(issuer, actor.subject());
                        if (!entry.shareProfile(p)) unavailable();
                        var profile = entry.profileWithReadiness(p);
                        PlatformAuthority.require(
                                "platform.minecraft_source.investigate",
                                principal,
                                profile.base(),
                                entry.activeAdministrator(p));
                        org.las.log.authorization.PeopleAdmission.requireCaller(profile.ready());
                        auditPrincipal[0] = p;
                        return passwords.withRecentDeadline(
                                actor.login(),
                                deadline -> {
                                    var c = mapper.connection(connection);
                                    if (c == null) missing();
                                    var r = row(c.attempt(), 30);
                                    if (r.ciphertext() == null) missing();
                                    Instant at = now();
                                    record(actor, connection, reason, "SUCCEEDED", request, at);
                                    var address =
                                            cipher.decrypt(
                                                            r.gateway(),
                                                            r.attempt(),
                                                            "minecraft-network-source",
                                                            new EncryptedTokenSnapshot(
                                                                    r.keyId(),
                                                                    r.nonce(),
                                                                    r.ciphertext()))
                                                    .accessToken()
                                                    .value();
                                    time.before(deadline);
                                    time.before(r.ageAnchor().plusSeconds(30L * 86400));
                                    return new Full(
                                            address,
                                            r.provenance(),
                                            r.ageAnchor(),
                                            r.ageAnchor().plusSeconds(30L * 86400));
                                });
                    });
        } catch (RuntimeException failure) {
            if (authenticated[0])
                denial.executeWithoutResult(
                        status ->
                                record(
                                        actor,
                                        auditPrincipal[0] == null ? null : connection,
                                        auditPrincipal[0] == null
                                                ? "RESTRICTED_SOURCE_ACCESS_DENIED"
                                                : reason,
                                        "DENIED",
                                        request,
                                        time.instant().truncatedTo(ChronoUnit.MICROS)));
            throw failure;
        }
    }

    private NetworkSourceMapper.Row row(UUID attempt, int days) {
        var r = mapper.get(attempt);
        if (r == null
                || r.ageAnchor().isAfter(now())
                || !now().isBefore(r.ageAnchor().plusSeconds(days * 86400L))) missing();
        time.before(r.ageAnchor().plusSeconds(days * 86400L));
        return r;
    }

    private Masked masked(NetworkSourceMapper.Row row) {
        return new Masked(
                row.masked(),
                row.provenance(),
                row.ageAnchor(),
                row.ageAnchor().plusSeconds(90L * 86400));
    }

    private void record(
            EntryActor actor,
            UUID connection,
            String reason,
            String outcome,
            String request,
            Instant at) {
        Instant until = at.atOffset(ZoneOffset.UTC).plusYears(2).toInstant();
        required(
                entry.audit(
                        new PlatformJournal.Audit(
                                BusinessIds.at(at),
                                actor.issuer(),
                                actor.subject(),
                                "MINECRAFT_NETWORK_SOURCE_INVESTIGATED",
                                connection,
                                outcome,
                                reason,
                                null,
                                null,
                                request,
                                at,
                                until)));
    }

    private <T> T browser(EntryActor actor, boolean ignored, Function<UUID, T> operation) {
        return browser(actor, () -> {}, operation);
    }

    private <T> T browser(EntryActor actor, Runnable authenticated, Function<UUID, T> operation) {
        var observed = access.current(actor.subject());
        if (!issuer.equals(actor.issuer())
                || !issuer.equals(observed.issuer())
                || observed.state().decision() != SsoAccessState.Decision.ALLOWED)
            throw new ApiException(ApiErrorCode.ACCESS_DENIED);
        return access.withCurrent(
                observed,
                () ->
                        sessions.withCurrentLogin(
                                actor.login(),
                                session -> {
                                    if (!session.issuer().equals(issuer)
                                            || !session.subject().equals(actor.subject()))
                                        throw new ApiException(
                                                ApiErrorCode.AUTHENTICATION_REQUIRED);
                                    authenticated.run();
                                    if (entry.pinLoginEpoch(
                                                    session.loginId(),
                                                    session.processGeneration(),
                                                    observed.state().stateEpoch())
                                            != 1)
                                        throw new ApiException(ApiErrorCode.SESSION_EXPIRED);
                                    if (!entry.shareGate()) unavailable();
                                    var principal = entry.findPrincipal(issuer, actor.subject());
                                    PlatformAuthority.require(
                                            "session.self.manage",
                                            principal,
                                            principal == null
                                                    ? null
                                                    : entry.profile(principal.id()),
                                            false);
                                    T result = operation.apply(principal.id());
                                    time.before(observed.validUntil());
                                    return result;
                                }));
    }

    private Instant now() {
        return time.instant().truncatedTo(ChronoUnit.MICROS);
    }

    private static void required(int count) {
        if (count != 1) unavailable();
    }

    private static void invalid() {
        throw new ApiException(ApiErrorCode.INVALID_REQUEST);
    }

    private static void missing() {
        throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
    }

    private static void unavailable() {
        throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }
}
