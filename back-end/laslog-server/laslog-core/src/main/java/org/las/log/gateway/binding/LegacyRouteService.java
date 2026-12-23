package org.las.log.gateway.binding;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Function;
import org.las.log.api.*;
import org.las.log.authorization.PlatformAuthority;
import org.las.log.gateway.login.OfficialNameProfiles;
import org.las.log.identity.access.*;
import org.las.log.identity.session.*;
import org.las.log.platform.PlatformJournal;
import org.las.log.platform.entry.EntryActor;
import org.las.log.platform.entry.EntrySubjects;
import org.las.log.time.TimeAuthority;

/** High-impact shared legacy route governance; never binding or SSO administration. */
public final class LegacyRouteService {
    public record Detail(String nameKey, String state, String mode, String revision) {}

    public record Changed(
            UUID operationRef,
            String nameKey,
            String action,
            String state,
            String mode,
            String revision,
            Instant changedAt,
            boolean repeated) {}

    private final LegacyRouteMapper mapper;
    private final EntrySubjects.Command entry;
    private final SessionTokenCustody sessions;
    private final PasswordEvidenceCustody passwords;
    private final SsoAccessObservationService access;
    private final TimeAuthority time;
    private final OfficialNameProfiles profiles;
    private final String issuer;

    public LegacyRouteService(
            LegacyRouteMapper mapper,
            EntrySubjects.Command entry,
            SessionTokenCustody sessions,
            PasswordEvidenceCustody passwords,
            SsoAccessObservationService access,
            TimeAuthority time,
            OfficialNameProfiles profiles,
            String issuer) {
        this.mapper = mapper;
        this.entry = entry;
        this.sessions = sessions;
        this.passwords = passwords;
        this.access = access;
        this.time = time;
        this.profiles = profiles;
        this.issuer = issuer;
    }

    public Detail detail(EntryActor actor, String raw) {
        String name = name(raw);
        return browser(
                actor,
                false,
                false,
                principal -> {
                    var row = mapper.route(name);
                    return new Detail(
                            name,
                            row.mode() == null ? "ABSENT" : "PRESENT",
                            row.mode(),
                            Long.toString(row.revision()));
                });
    }

    public Changed change(
            EntryActor actor,
            String raw,
            String action,
            String mode,
            long expected,
            boolean confirmed,
            boolean impact,
            String reason,
            String key,
            String request) {
        String name = name(raw);
        key(key);
        if (expected < 0
                || !confirmed
                || !impact
                || action == null
                || !Set.of("CLEAR", "SWITCH").contains(action)
                || (action.equals("CLEAR")
                        ? mode != null
                        : mode == null || !Set.of("PREMIUM", "OFFLINE").contains(mode))
                || reason == null
                || reason.isBlank()
                || reason.codePointCount(0, reason.length()) > 512
                || reason.codePoints().anyMatch(Character::isISOControl)) invalid();
        String fingerprint = hash(name + "|" + action + "|" + mode + "|" + expected + "|" + reason);
        Changed replay =
                browser(actor, false, true, principal -> replay(principal, key, fingerprint));
        if (replay != null) return replay;
        // Remote official name lookup is outside every business/login/platform lock.
        var profile = profiles.lookup(name);
        return browser(
                actor,
                true,
                true,
                principal -> {
                    if (!mapper.keyLock("legacy-route-key:" + principal + ":" + key)) unavailable();
                    var repeated = replay(principal, key, fingerprint);
                    if (repeated != null) return repeated;
                    time.before(profile.expiresAt());
                    if (!mapper.lock(name)) unavailable();
                    mapper.ensure(name);
                    var row = mapper.route(name);
                    if (row.revision() != expected)
                        throw new ApiException(ApiErrorCode.MANAGEMENT_VERSION_CONFLICT);
                    if (action.equals("SWITCH") && row.mode() == null
                            || action.equals("CLEAR") && row.mode() == null && !mapper.window(name))
                        throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                    if (mapper.conflict(
                            name, profile.status().equals("FOUND") ? profile.profileUuid() : null))
                        throw new ApiException(ApiErrorCode.IDENTITY_UNAVAILABLE);
                    mapper.preserve(name);
                    require(mapper.advance(name, expected));
                    mapper.clear(name);
                    mapper.clearWindow(name);
                    if (mapper.window(name)) unavailable();
                    long next = expected + 1;
                    if (action.equals("SWITCH")) require(mapper.insert(name, mode, next));
                    var current = mapper.route(name);
                    if (current.revision() != next
                            || !Objects.equals(
                                    current.mode(), action.equals("CLEAR") ? null : mode))
                        unavailable();
                    Instant at = now();
                    UUID operation = BusinessIds.at(at);
                    String result =
                            name
                                    + "|"
                                    + action
                                    + "|"
                                    + (current.mode() == null ? "-" : current.mode())
                                    + "|"
                                    + next
                                    + "|"
                                    + at;
                    Instant retain = at.atOffset(ZoneOffset.UTC).plusYears(2).toInstant();
                    require(mapper.operationInsert(operation, principal, result, at, retain));
                    require(
                            entry.audit(
                                    new PlatformJournal.Audit(
                                            BusinessIds.at(at),
                                            issuer,
                                            actor.subject(),
                                            "MINECRAFT_LEGACY_ROUTE_CHANGED",
                                            operation,
                                            "SUCCEEDED",
                                            reason,
                                            null,
                                            null,
                                            request,
                                            at,
                                            retain)));
                    require(
                            mapper.receiptInsert(
                                    BusinessIds.at(at),
                                    principal,
                                    key,
                                    fingerprint + "|" + operation,
                                    at,
                                    at.plusSeconds(86400)));
                    time.before(profile.expiresAt());
                    return fact(mapper.operation(operation, principal), false);
                });
    }

    public Changed operation(EntryActor actor, UUID id) {
        if (id == null) invalid();
        return browser(actor, false, false, p -> fact(mapper.operation(id, p), false));
    }

    public Changed byKey(EntryActor actor, String key) {
        key(key);
        return browser(
                actor,
                false,
                false,
                p -> {
                    var receipt = mapper.receipt(p, key);
                    if (receipt == null) missing();
                    return fact(mapper.operation(UUID.fromString(receipt(receipt)[1]), p), false);
                });
    }

    private Changed replay(UUID principal, String key, String fingerprint) {
        var row = mapper.receipt(principal, key);
        if (row == null) return null;
        String[] fields = receipt(row);
        if (!fields[0].equals(fingerprint))
            throw new ApiException(ApiErrorCode.IDEMPOTENCY_CONFLICT);
        return fact(mapper.operation(UUID.fromString(fields[1]), principal), true);
    }

    private String[] receipt(LegacyRouteMapper.Receipt row) {
        if (row.payload() == null || !now().isBefore(row.expiresAt()))
            throw new ApiException(ApiErrorCode.IDEMPOTENCY_CONFLICT);
        time.before(row.expiresAt());
        String[] fields = row.payload().split("\\|", -1);
        if (fields.length != 2) unavailable();
        return fields;
    }

    private Changed fact(LegacyRouteMapper.Operation row, boolean repeated) {
        if (row == null || row.payload() == null || !now().isBefore(row.retainUntil())) missing();
        time.before(row.retainUntil());
        String[] f = row.payload().split("\\|", -1);
        if (f.length != 5) unavailable();
        String mode = f[2].equals("-") ? null : f[2];
        return new Changed(
                row.id(),
                f[0],
                f[1],
                mode == null ? "ABSENT" : "PRESENT",
                mode,
                f[3],
                Instant.parse(f[4]),
                repeated);
    }

    private <T> T browser(EntryActor actor, boolean write, boolean recent, Function<UUID, T> work) {
        var observed = access.current(actor.subject());
        if (!issuer.equals(actor.issuer()) || !issuer.equals(observed.issuer()))
            throw new SsoStateUnavailableException();
        if (observed.state().decision() != SsoAccessState.Decision.ALLOWED)
            throw new ApiException(ApiErrorCode.SSO_ACCESS_DENIED);
        return access.withCurrent(
                observed,
                () ->
                        sessions.withCurrentLogin(
                                actor.login(),
                                session -> {
                                    if (!issuer.equals(session.issuer())
                                            || !actor.subject().equals(session.subject()))
                                        throw new ApiException(
                                                ApiErrorCode.AUTHENTICATION_REQUIRED);
                                    if (entry.pinLoginEpoch(
                                                    session.loginId(),
                                                    session.processGeneration(),
                                                    observed.state().stateEpoch())
                                            != 1)
                                        throw new ApiException(ApiErrorCode.SESSION_EXPIRED);
                                    java.util.function.Supplier<T> command =
                                            () -> {
                                                if (!(write
                                                        ? entry.exclusiveGate()
                                                        : entry.shareGate())) unavailable();
                                                UUID p = authority(actor);
                                                if (!write && !entry.shareProfile(p)) unavailable();
                                                org.las.log.authorization.PeopleAdmission
                                                        .requireCaller(
                                                                entry.profileWithReadiness(p)
                                                                        .ready());
                                                T result = work.apply(p);
                                                authority(actor);
                                                time.before(observed.validUntil());
                                                return result;
                                            };
                                    if (!recent) return command.get();
                                    try {
                                        return passwords.withRecent(actor.login(), command);
                                    } catch (SecurityStateException required) {
                                        throw new ApiException(
                                                ApiErrorCode.RECENT_AUTHENTICATION_REQUIRED);
                                    }
                                }));
    }

    private UUID authority(EntryActor actor) {
        var p = entry.findPrincipal(issuer, actor.subject());
        boolean admin = p != null && entry.activeAdministrator(p.id());
        PlatformAuthority.require(
                "minecraft.authentication_route.change",
                p,
                p == null ? null : entry.profile(p.id()),
                admin);
        return p.id();
    }

    private Instant now() {
        return time.instant().truncatedTo(ChronoUnit.MICROS);
    }

    private static String name(String raw) {
        if (raw == null || !raw.matches("[A-Za-z0-9_]{1,16}")) invalid();
        return raw.toLowerCase(Locale.ROOT);
    }

    private static void key(String key) {
        if (key == null || !key.matches("[A-Za-z0-9._:-]{8,128}")) invalid();
    }

    private static String hash(String s) {
        try {
            return HexFormat.of()
                    .formatHex(
                            MessageDigest.getInstance("SHA-256")
                                    .digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static void require(int n) {
        if (n != 1) unavailable();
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
