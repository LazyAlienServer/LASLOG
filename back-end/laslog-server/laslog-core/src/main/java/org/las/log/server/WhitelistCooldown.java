package org.las.log.server;

import static org.las.log.server.WhitelistAccess.safe;

import java.time.*;
import java.util.*;
import org.las.log.api.*;
import org.las.log.identity.session.PasswordEvidenceCustody;
import org.las.log.platform.PlatformJournal;
import org.las.log.platform.entry.EntryActor;
import org.las.log.server.WhitelistAccess.Mode;
import org.las.log.server.infrastructure.*;

/** Inspect and waive only the exact live sources covered by the confirmed server revision. */
public final class WhitelistCooldown {
    private static final int WRITE_WINDOW = 20;
    private static final String COOLDOWN = "server.whitelist_cooldown.end";
    private final EntitlementGovernanceMapper mapper;
    private final WhitelistReviewMapper entitlements;
    private final ServerMapper servers;
    private final PlatformJournal entry;
    private final EntitlementAccess guard;
    private final PasswordEvidenceCustody passwords;

    WhitelistCooldown(
            EntitlementGovernanceMapper mapper,
            WhitelistReviewMapper entitlements,
            ServerMapper servers,
            PlatformJournal entry,
            EntitlementAccess guard,
            PasswordEvidenceCustody passwords) {
        this.mapper = mapper;
        this.entitlements = entitlements;
        this.servers = servers;
        this.entry = entry;
        this.guard = guard;
        this.passwords = passwords;
    }

    // The name, fields and order participate in the existing impact digest.
    public record CooldownSource(
            String kind, UUID sourceId, Instant endedAt, Instant cooldownUntil) {}

    public record Cooldown(
            UUID principalId,
            UUID serverId,
            String serverRevision,
            Instant cooldownUntil,
            String impactDigest,
            List<CooldownSource> sources) {}

    public record CooldownEnded(UUID overrideId, int endedSources) {}

    public Cooldown inspect(EntryActor actor, UUID server, UUID principal) {
        return safe(
                () ->
                        guard.browser.qualified(
                                actor,
                                Mode.READY_READ,
                                null,
                                context -> {
                                    var proof = guard.management(context, server, COOLDOWN);
                                    guard.known(principal);
                                    var result =
                                            cooldownSnapshot(
                                                    principal,
                                                    server,
                                                    proof.dependencies().getFirst().revision());
                                    guard.recheck(context, server, COOLDOWN, proof);
                                    recheckSources(result);
                                    return result;
                                }));
    }

    public CooldownEnded end(
            EntryActor actor,
            UUID server,
            UUID principal,
            String reason,
            boolean confirmed,
            String expected,
            String digest,
            String requestId) {
        return guard.audit.attempt(
                actor,
                principal,
                requestId,
                () -> {
                    String normalized = EntitlementAccess.reason(reason, confirmed);
                    if (digest == null || !digest.matches("[0-9a-f]{64}")) invalid();
                    return guard.browser.recent(
                            actor,
                            passwords,
                            context -> {
                                var proof = guard.management(context, server, COOLDOWN);
                                guard.known(principal);
                                new ResourceVersion(
                                                Long.parseLong(
                                                        proof.dependencies().getFirst().revision()))
                                        .requireIfMatch(expected);
                                var checked =
                                        cooldownSnapshot(
                                                principal,
                                                server,
                                                proof.dependencies().getFirst().revision());
                                if (checked.sources().isEmpty()
                                        || !java.security.MessageDigest.isEqual(
                                                digest.getBytes(
                                                        java.nio.charset.StandardCharsets.US_ASCII),
                                                checked.impactDigest()
                                                        .getBytes(
                                                                java.nio.charset.StandardCharsets
                                                                        .US_ASCII)))
                                    throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                                Instant time = guard.now();
                                UUID event = BusinessIds.at(time);
                                require(
                                        mapper.insertOverride(
                                                event,
                                                principal,
                                                server,
                                                context.caller().id(),
                                                digest,
                                                normalized,
                                                time));
                                var sources = checked.sources();
                                for (int first = 0; first < sources.size(); first += WRITE_WINDOW) {
                                    var batch =
                                            sources.size() <= WRITE_WINDOW
                                                    ? sources
                                                    : sources.subList(
                                                            first,
                                                            Math.min(
                                                                    first + WRITE_WINDOW,
                                                                    sources.size()));
                                    if (mapper.insertOverrideSources(
                                                    event, principal, server, batch)
                                            != batch.size()) unavailable();
                                }
                                require(entitlements.advanceGate());
                                require(servers.advance(server, time));
                                require(
                                        entry.audit(
                                                new PlatformJournal.Audit(
                                                        event,
                                                        actor.issuer(),
                                                        actor.subject(),
                                                        "WHITELIST_COOLDOWN_ENDED",
                                                        principal,
                                                        "SUCCEEDED",
                                                        "EXACT_SOURCES",
                                                        null,
                                                        null,
                                                        requestId,
                                                        time,
                                                        time.atOffset(ZoneOffset.UTC)
                                                                .plusYears(2)
                                                                .toInstant())));
                                require(
                                        entry.publish(
                                                event,
                                                principal,
                                                "WHITELIST_COOLDOWN_ENDED",
                                                time));
                                if (!principal.equals(context.caller().id()))
                                    require(
                                            entry.publish(
                                                    event,
                                                    context.caller().id(),
                                                    "WHITELIST_COOLDOWN_ENDED",
                                                    time));
                                guard.management(context, server, COOLDOWN);
                                recheckSources(checked);
                                return new CooldownEnded(event, checked.sources().size());
                            });
                });
    }

    private Cooldown cooldownSnapshot(UUID principal, UUID server, String revision) {
        var sources = mapper.cooldownSources(principal, server, guard.now());
        if (sources.size() > 100) unavailable();
        Instant until =
                sources.stream()
                        .map(CooldownSource::cooldownUntil)
                        .max(Comparator.naturalOrder())
                        .orElse(null);
        return new Cooldown(
                principal,
                server,
                revision,
                until,
                digest(principal + ":" + server + ":" + sources),
                List.copyOf(sources));
    }

    private void recheckSources(Cooldown checked) {
        if (checked.sources().stream()
                .anyMatch(
                        source ->
                                guard.now().isBefore(source.endedAt())
                                        || !guard.now().isBefore(source.cooldownUntil())))
            throw new ApiException(ApiErrorCode.STATE_CONFLICT);
    }

    private static String digest(String text) {
        try {
            return java.util.HexFormat.of()
                    .formatHex(
                            java.security.MessageDigest.getInstance("SHA-256")
                                    .digest(
                                            text.getBytes(
                                                    java.nio.charset.StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static void require(int count) {
        if (count != 1) unavailable();
    }

    private static void unavailable() {
        throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }

    private static void invalid() {
        throw new ApiException(ApiErrorCode.INVALID_REQUEST);
    }
}
