package org.las.log.gateway.human;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Function;
import org.las.log.api.*;
import org.las.log.api.pagination.ProtectedCursor;
import org.las.log.authorization.PlatformAuthority;
import org.las.log.gateway.execution.*;
import org.las.log.gateway.infrastructure.GatewayMapper;
import org.las.log.gateway.login.infrastructure.GatewayLoginMapper;
import org.las.log.identity.access.*;
import org.las.log.identity.session.*;
import org.las.log.platform.PlatformJournal;
import org.las.log.platform.entry.EntryActor;
import org.las.log.platform.entry.EntrySubjects;
import org.las.log.time.TimeAuthority;

/** Platform-only selected gateway inspection and exact single native-owner END. */
public final class PlatformConnectionService {
    public record Connection(
            UUID gatewayId,
            UUID connectionId,
            String mode,
            UUID minecraftUuid,
            String exactName,
            String state,
            String stateVersion,
            Instant createdAt,
            Instant confirmedAt,
            Instant expiresAt,
            Instant endedAt,
            String physicalState,
            Instant physicalClosedAt) {}

    public record Page(List<Connection> items, String nextCursor) {}

    public record Ended(
            UUID operationRef,
            UUID gatewayId,
            UUID connectionId,
            String state,
            String revision,
            Instant endedAt,
            boolean repeated) {}

    public record Execution(String state, String pendingCommands, String appliedCommands) {}

    public record Physical(String state) {}

    public record Status(
            UUID operationRef,
            UUID gatewayId,
            UUID connectionId,
            String state,
            String revision,
            Instant endedAt,
            Execution execution,
            Physical physical) {}

    private final PlatformConnectionMapper mapper;
    private final GatewayLoginMapper login;
    private final GatewayMapper gateways;
    private final EntrySubjects.Command entry;
    private final SessionTokenCustody sessions;
    private final PasswordEvidenceCustody passwords;
    private final SsoAccessObservationService access;
    private final TimeAuthority time;
    private final ProtectedCursor cursor;
    private final String issuer;

    public PlatformConnectionService(
            PlatformConnectionMapper mapper,
            GatewayLoginMapper login,
            GatewayMapper gateways,
            EntrySubjects.Command entry,
            SessionTokenCustody sessions,
            PasswordEvidenceCustody passwords,
            SsoAccessObservationService access,
            TimeAuthority time,
            ProtectedCursor cursor,
            String issuer) {
        this.mapper = mapper;
        this.login = login;
        this.gateways = gateways;
        this.entry = entry;
        this.sessions = sessions;
        this.passwords = passwords;
        this.access = access;
        this.time = time;
        this.cursor = cursor;
        this.issuer = issuer;
    }

    public Page list(EntryActor actor, UUID gateway, Integer requested, String token) {
        int limit = requested == null ? 20 : requested;
        if (limit < 1 || limit > 100) throw new ApiException(ApiErrorCode.VALIDATION_FAILED);
        return browser(
                actor,
                false,
                false,
                p -> {
                    gateway(gateway);
                    var binding =
                            new ProtectedCursor.Context(
                                    "PLATFORM_GATEWAY_CONNECTIONS",
                                    p,
                                    actor.login().loginId(),
                                    actor.login().processGeneration(),
                                    "GATEWAY:" + gateway,
                                    "",
                                    "CREATED_DESC",
                                    limit);
                    var page = token == null ? cursor.first(binding) : cursor.read(binding, token);
                    Instant last = null;
                    try {
                        if (page.lastTime() != null) last = Instant.parse(page.lastTime());
                    } catch (DateTimeException invalid) {
                        invalid();
                    }
                    var rows = mapper.list(gateway, now(), last, page.lastId(), limit + 1);
                    String next = null;
                    if (rows.size() > limit) {
                        rows = rows.subList(0, limit);
                        var tail = rows.getLast();
                        next =
                                cursor.next(
                                        binding,
                                        page,
                                        tail.createdAt().toString(),
                                        tail.connectionId());
                    }
                    return new Page(rows.stream().map(row -> view(gateway, row)).toList(), next);
                });
    }

    public Connection detail(EntryActor actor, UUID gateway, UUID id) {
        return browser(
                actor,
                false,
                false,
                p -> {
                    gateway(gateway);
                    var row = mapper.detail(gateway, id, now());
                    if (row == null) missing();
                    return view(gateway, row);
                });
    }

    public GameExecutionStatus.Outcome<Ended> end(
            EntryActor actor,
            UUID gateway,
            UUID id,
            long expected,
            boolean confirmed,
            String reason,
            String key,
            String request) {
        if (gateway == null
                || id == null
                || expected < 0
                || !confirmed
                || reason == null
                || reason.isBlank()
                || reason.codePointCount(0, reason.length()) > 512
                || reason.codePoints().anyMatch(Character::isISOControl)) invalid();
        key(key);
        String digest = hash(gateway + "|" + id + "|" + expected + "|" + reason);
        return browser(
                actor,
                true,
                true,
                p -> {
                    if (!mapper.lock("platform-connection-end:" + p + ":" + key)) unavailable();
                    var receipt = mapper.receipt(p, key);
                    if (receipt != null) {
                        var f = receipt(receipt);
                        if (!digest.equals(f[0]))
                            throw new ApiException(ApiErrorCode.IDEMPOTENCY_CONFLICT);
                        return outcome(fact(mapper.operation(UUID.fromString(f[1]), p), true));
                    }
                    gateway(gateway);
                    var readable = mapper.detail(gateway, id, now());
                    if (readable == null) missing();
                    var initial = login.connection(id);
                    if (initial == null || !gateway.equals(initial.gateway())) missing();
                    var physical = login.lockNative(gateway, initial.handle());
                    if (physical == null) unavailable();
                    var current = login.connection(id);
                    if (current == null || !gateway.equals(current.gateway())) missing();
                    if (current.version() != expected)
                        throw new ApiException(ApiErrorCode.MANAGEMENT_VERSION_CONFLICT);
                    if (!current.state().equals("IDENTITY_CONFIRMED") || physical.endedAt() != null)
                        throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                    Instant at = now();
                    UUID op = BusinessIds.at(at);
                    require(mapper.end(id, gateway, expected, at));
                    var ended = login.connection(id);
                    if (ended == null
                            || !ended.state().equals("ENDED")
                            || ended.version() != expected + 1
                            || !at.equals(ended.endedAt())) unavailable();
                    login.endAttempts(gateway, current.handle());
                    mapper.endChallenges(id);
                    var attempt = login.attempt(current.attempt());
                    if (attempt == null
                            || !attempt.state().equals("ENDED")
                            || !mapper.challengesEnded(id)) unavailable();
                    require(
                            mapper.insert(
                                    op,
                                    p,
                                    gateway + "|" + id + "|" + ended.version() + "|" + at,
                                    at,
                                    at.plusSeconds(90L * 86400)));
                    require(mapper.capture(op, gateway, id));
                    Instant auditUntil = at.atOffset(ZoneOffset.UTC).plusYears(2).toInstant();
                    require(
                            entry.audit(
                                    new PlatformJournal.Audit(
                                            BusinessIds.at(at),
                                            issuer,
                                            actor.subject(),
                                            "PLATFORM_MINECRAFT_CONNECTION_ENDED",
                                            id,
                                            "SUCCEEDED",
                                            reason,
                                            null,
                                            null,
                                            request,
                                            at,
                                            auditUntil)));
                    require(
                            mapper.receiptInsert(
                                    BusinessIds.at(at),
                                    p,
                                    key,
                                    digest + "|" + op,
                                    at,
                                    at.plusSeconds(86400)));
                    return outcome(
                            new Ended(
                                    op,
                                    gateway,
                                    id,
                                    "ENDED",
                                    Long.toString(ended.version()),
                                    at,
                                    false));
                });
    }

    public Status status(EntryActor actor, UUID op) {
        if (op == null) invalid();
        return browser(actor, false, false, p -> status(fact(mapper.operation(op, p), false)));
    }

    public Status byKey(EntryActor actor, String key) {
        key(key);
        return browser(
                actor,
                false,
                false,
                p -> {
                    var r = mapper.receipt(p, key);
                    if (r == null) missing();
                    return status(fact(mapper.operation(UUID.fromString(receipt(r)[1]), p), false));
                });
    }

    private Status status(Ended f) {
        var e = execution(f.operationRef());
        return new Status(
                f.operationRef(),
                f.gatewayId(),
                f.connectionId(),
                "ENDED",
                f.revision(),
                f.endedAt(),
                new Execution(
                        e.state().equals("PENDING") ? "ENFORCEMENT_PENDING" : "APPLIED",
                        e.state().equals("PENDING") ? "1" : "0",
                        e.state().equals("APPLIED") ? "1" : "0"),
                new Physical(e.physicalClosedAt() == null ? "UNKNOWN" : "PHYSICAL_CLOSED"));
    }

    private GameExecutionStatus.Outcome<Ended> outcome(Ended f) {
        var e = execution(f.operationRef());
        return new GameExecutionStatus.Outcome<>(
                f,
                new GameExecutionStatus(
                        e.state().equals("PENDING") ? "ENFORCEMENT_PENDING" : "APPLIED",
                        e.state().equals("PENDING") ? "1" : "0",
                        e.state().equals("APPLIED") ? "1" : "0"));
    }

    private PlatformConnectionMapper.Execution execution(UUID op) {
        var e = mapper.execution(op);
        if (e == null || !Set.of("PENDING", "APPLIED").contains(e.state())) unavailable();
        return e;
    }

    private Ended fact(PlatformConnectionMapper.Operation row, boolean repeated) {
        if (row == null || row.payload() == null) missing();
        var e = execution(row.id());
        if (e.state().equals("APPLIED")) {
            if (!now().isBefore(row.retainUntil())) missing();
            time.before(row.retainUntil());
        }
        String[] f = row.payload().split("\\|", -1);
        if (f.length != 4) unavailable();
        return new Ended(
                row.id(),
                UUID.fromString(f[0]),
                UUID.fromString(f[1]),
                "ENDED",
                f[2],
                Instant.parse(f[3]),
                repeated);
    }

    private String[] receipt(PlatformConnectionMapper.Receipt row) {
        if (row.payload() == null || !now().isBefore(row.expiresAt()))
            throw new ApiException(ApiErrorCode.IDEMPOTENCY_CONFLICT);
        time.before(row.expiresAt());
        String[] f = row.payload().split("\\|", -1);
        if (f.length != 2) unavailable();
        return f;
    }

    private Connection view(UUID gateway, HumanConnectionMapper.Row r) {
        Instant at = now();
        if (r.createdAt().isAfter(at) || r.confirmedAt().isAfter(at)) unavailable();
        if (r.privateUntil() != null) time.before(r.privateUntil());
        return new Connection(
                gateway,
                r.connectionId(),
                r.mode(),
                r.minecraftUuid(),
                r.exactName(),
                r.state(),
                Long.toString(r.stateVersion()),
                r.createdAt(),
                r.confirmedAt(),
                r.expiresAt(),
                r.endedAt(),
                r.physicalClosedAt() == null ? "UNKNOWN" : "PHYSICAL_CLOSED",
                r.physicalClosedAt());
    }

    private void gateway(UUID id) {
        if (id == null || gateways.get(id) == null) missing();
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
        PlatformAuthority.require(
                "platform.minecraft_connection.manage",
                p,
                p == null ? null : entry.profile(p.id()),
                p != null && entry.activeAdministrator(p.id()));
        return p.id();
    }

    private Instant now() {
        return time.instant().truncatedTo(ChronoUnit.MICROS);
    }

    private static void key(String key) {
        if (key == null || !key.matches("[A-Za-z0-9._:-]{8,128}")) invalid();
    }

    private static String hash(String value) {
        try {
            return HexFormat.of()
                    .formatHex(
                            MessageDigest.getInstance("SHA-256")
                                    .digest(value.getBytes(StandardCharsets.UTF_8)));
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
