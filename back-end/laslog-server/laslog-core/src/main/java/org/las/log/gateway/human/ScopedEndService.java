package org.las.log.gateway.human;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Function;
import org.las.log.api.*;
import org.las.log.authorization.*;
import org.las.log.authorization.AuthorizationSubjects;
import org.las.log.gateway.*;
import org.las.log.gateway.login.infrastructure.GatewayLoginMapper;
import org.las.log.identity.access.*;
import org.las.log.identity.session.*;
import org.las.log.identity.session.infrastructure.persistence.SessionCustodyMapper;
import org.las.log.platform.PlatformJournal;
import org.las.log.platform.entry.EntryActor;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.server.ServerAuthority;
import org.las.log.server.infrastructure.ServerMapper;
import org.las.log.time.TimeAuthority;

/** Scoped commands never terminalize a target until the exact owner reports its claimed close. */
public final class ScopedEndService {
    public record Inspection(
            UUID connectionId, UUID serverId, String stateVersion, String inspectionRef) {}

    public record Operation(
            UUID operationRef,
            UUID connectionId,
            UUID serverId,
            String state,
            String outcome,
            String physicalState,
            boolean repeated) {}

    public record Command(
            UUID operationId,
            UUID connectionId,
            UUID nativeHandle,
            UUID serverId,
            UUID transferId,
            String transferSequence,
            String executionVersion,
            Instant authorizeUntil) {}

    public record Poll(List<Command> commands) {}

    public record Proof(
            UUID connectionId,
            UUID nativeHandle,
            UUID serverId,
            UUID transferId,
            String transferSequence,
            String executionVersion) {}

    public record Claim(UUID operationId, boolean allowed, Instant expiresAt) {}

    public record Receipt(Proof proof, String outcome) {}

    private record Context(
            EntryActor actor,
            AuthorizationSubjects.Facts caller,
            DomainAuthority.Proof scope,
            String epoch,
            Instant deadline) {}

    private final ScopedEndMapper mapper;
    private final GatewayLoginMapper login;
    private final EntryMapper entry;
    private final AuthorizationSubjects facts;
    private final ServerAuthority authority;
    private final ServerMapper servers;
    private final SessionTokenCustody sessions;
    private final SessionCustodyMapper custody;
    private final PasswordEvidenceCustody passwords;
    private final SsoAccessObservationService access;
    private final GatewayServiceIdentity gateways;
    private final TimeAuthority time;
    private final org.las.log.api.pagination.ProtectedCursor inspections;
    private final String issuer;

    public ScopedEndService(
            ScopedEndMapper mapper,
            GatewayLoginMapper login,
            EntryMapper entry,
            AuthorizationSubjects facts,
            ServerAuthority authority,
            ServerMapper servers,
            SessionTokenCustody sessions,
            SessionCustodyMapper custody,
            PasswordEvidenceCustody passwords,
            SsoAccessObservationService access,
            GatewayServiceIdentity gateways,
            TimeAuthority time,
            org.las.log.api.pagination.ProtectedCursor inspections,
            String issuer) {
        this.mapper = mapper;
        this.login = login;
        this.entry = entry;
        this.facts = facts;
        this.authority = authority;
        this.servers = servers;
        this.sessions = sessions;
        this.custody = custody;
        this.passwords = passwords;
        this.access = access;
        this.gateways = gateways;
        this.time = time;
        this.inspections = inspections;
        this.issuer = issuer;
    }

    public Inspection inspect(EntryActor actor, UUID server, UUID connection) {
        return browser(
                actor,
                server,
                false,
                c -> {
                    var target = target(connection);
                    var arrival = mapper.arrival(connection, server);
                    if (arrival == null) missing();
                    var binding = inspectionContext(c, server, connection, target.version());
                    var page = inspections.first(binding);
                    return new Inspection(
                            connection,
                            server,
                            Long.toString(target.version()),
                            inspections.next(
                                    binding,
                                    page,
                                    Long.toString(arrival.sequence()),
                                    arrival.transferId()));
                });
    }

    public Operation end(
            EntryActor actor,
            UUID server,
            UUID connection,
            long expected,
            String inspection,
            boolean confirmed,
            String reason,
            String key,
            String request) {
        if (expected < 0
                || inspection == null
                || !confirmed
                || reason == null
                || reason.isBlank()
                || reason.codePointCount(0, reason.length()) > 512
                || reason.codePoints().anyMatch(Character::isISOControl)) invalid();
        key(key);
        String digest =
                hash(server + "|" + connection + "|" + expected + "|" + inspection + "|" + reason);
        return browser(
                actor,
                server,
                true,
                c -> {
                    if (!mapper.keyLock("scoped-end:" + c.caller().id() + ":" + key)) unavailable();
                    var old = mapper.receipt(c.caller().id(), key);
                    if (old != null) {
                        String[] f = receipt(old);
                        if (!f[0].equals(digest)) conflict();
                        return operation(
                                required(UUID.fromString(f[1]), c.caller().id(), server), true);
                    }
                    var token =
                            inspections.read(
                                    inspectionContext(c, server, connection, expected), inspection);
                    var initial = target(connection);
                    if (login.lockNative(initial.gateway(), initial.handle()) == null)
                        unavailable();
                    var target = target(connection);
                    if (target.version() != expected)
                        throw new ApiException(ApiErrorCode.MANAGEMENT_VERSION_CONFLICT);
                    var a = mapper.arrival(connection, server);
                    if (a == null
                            || !a.transferId().equals(token.lastId())
                            || !Long.toString(a.sequence()).equals(token.lastTime()))
                        throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                    Instant at = now(), until = min(at.plusSeconds(30), c.deadline());
                    if (c.scope().until() != null) until = min(until, c.scope().until());
                    var role =
                            c.caller().administrator()
                                    ? null
                                    : servers.effective(server, c.caller().id(), at);
                    UUID id = BusinessIds.at(at);
                    String payload = connection + "|" + server;
                    require(
                            mapper.insert(
                                    new ScopedEndMapper.Row(
                                            id,
                                            c.caller().id(),
                                            issuer,
                                            actor.subject(),
                                            actor.login().loginId(),
                                            actor.login().processGeneration(),
                                            c.caller().revision(),
                                            c.epoch(),
                                            role == null ? null : role.id(),
                                            c.caller().administrator(),
                                            Long.parseLong(
                                                    c.scope().dependencies().getFirst().revision()),
                                            server,
                                            connection,
                                            target.gateway(),
                                            target.handle(),
                                            a.transferId(),
                                            a.sequence(),
                                            a.executionVersion(),
                                            expected,
                                            at,
                                            until,
                                            null,
                                            "PENDING",
                                            null,
                                            payload,
                                            at.plusSeconds(90L * 86400))));
                    require(
                            entry.audit(
                                    new PlatformJournal.Audit(
                                            BusinessIds.at(at),
                                            issuer,
                                            actor.subject(),
                                            "SERVER_CONNECTION_END_REQUESTED",
                                            connection,
                                            "SUCCEEDED",
                                            reason,
                                            null,
                                            null,
                                            request,
                                            at,
                                            at.atOffset(ZoneOffset.UTC).plusYears(2).toInstant())));
                    require(
                            mapper.receiptInsert(
                                    BusinessIds.at(at),
                                    c.caller().id(),
                                    key,
                                    digest + "|" + id,
                                    at,
                                    at.plusSeconds(86400)));
                    time.before(until);
                    return operation(mapper.row(id), false);
                });
    }

    public Operation status(EntryActor actor, UUID server, UUID id) {
        return browser(
                actor, server, false, c -> operation(required(id, c.caller().id(), server), false));
    }

    public Operation byKey(EntryActor actor, UUID server, String key) {
        key(key);
        return browser(
                actor,
                server,
                false,
                c -> {
                    var r = mapper.receipt(c.caller().id(), key);
                    if (r == null) missing();
                    return operation(
                            required(UUID.fromString(receipt(r)[1]), c.caller().id(), server),
                            false);
                });
    }

    public Poll poll(GatewayServiceIdentity.Proof machine, int limit) {
        if (limit < 1 || limit > 100) invalid();
        return gateways.withCurrent(
                machine,
                null,
                () -> {
                    var result = new ArrayList<Command>();
                    for (UUID id : mapper.pending(machine.gatewayId(), limit)) {
                        mapper.lock(id);
                        var row = mapper.row(id);
                        if (row.state().equals("PENDING")) {
                            if (!now().isBefore(row.authorizeUntil())) {
                                require(mapper.transition(id, "NO_ACTION", "STALE", null));
                                continue;
                            }
                            result.add(command(row));
                        }
                    }
                    return new Poll(List.copyOf(result));
                });
    }

    /**
     * Read external SSO before any native/platform operation locks. Consumed claims never yield a
     * second ticket.
     */
    public Claim claim(GatewayServiceIdentity.Proof machine, UUID id, Proof proof) {
        var initial = mapper.row(id);
        if (initial == null
                || !machine.gatewayId().equals(initial.gateway())
                || !now().isBefore(initial.retainUntil())) missing();
        if (!initial.state().equals("PENDING")) return new Claim(id, false, null);
        var observed = access.current(initial.subject());
        if (!issuer.equals(observed.issuer())
                || observed.state().decision() != SsoAccessState.Decision.ALLOWED
                || !initial.epoch().equals(observed.state().stateEpoch()))
            return refuse(machine, id, "AUTHORITY_LOST");
        var snapshot = custody.managementOwnerSnapshot(initial.login());
        if (snapshot == null) return refuse(machine, id, "AUTHORITY_LOST");
        var handle =
                new LocalLoginHandle(
                        snapshot.loginId(),
                        snapshot.processGeneration(),
                        snapshot.httpSessionDigest());
        try {
            return access.withCurrent(
                    observed,
                    () ->
                            sessions.withCurrentLogin(
                                    handle,
                                    session ->
                                            gateways.withCurrent(
                                                    machine,
                                                    null,
                                                    () -> {
                                                        mapper.lock(id);
                                                        var row = mapper.row(id);
                                                        match(row, proof);
                                                        if (!row.state().equals("PENDING"))
                                                            return new Claim(id, false, null);
                                                        var caller =
                                                                facts.own(
                                                                        row.issuer(),
                                                                        row.subject());
                                                        var scope =
                                                                caller == null
                                                                        ? null
                                                                        : authority.resolve(
                                                                                caller,
                                                                                new AuthorizationRequest(
                                                                                        "server.session.end",
                                                                                        "SERVER",
                                                                                        row
                                                                                                .server()));
                                                        var role =
                                                                caller == null
                                                                        ? null
                                                                        : servers.effective(
                                                                                row.server(),
                                                                                caller.id(),
                                                                                now());
                                                        if (!session.loginId().equals(row.login())
                                                                || !session.processGeneration()
                                                                        .equals(
                                                                                row
                                                                                        .loginGeneration())
                                                                || caller == null
                                                                || caller.revision()
                                                                        != row.actorRevision()
                                                                || !caller.id().equals(row.actor())
                                                                || scope == null
                                                                || !scope.candidate()
                                                                || caller.administrator()
                                                                        != row.platformSource()
                                                                || (!row.platformSource()
                                                                        && (role == null
                                                                                || !role.id()
                                                                                        .equals(
                                                                                                row
                                                                                                        .assignment())))
                                                                || Long.parseLong(
                                                                                scope.dependencies()
                                                                                        .getFirst()
                                                                                        .revision())
                                                                        != row.serverRevision()
                                                                || !now().isBefore(
                                                                                row
                                                                                        .authorizeUntil())
                                                                || !currentArrival(row)) {
                                                            require(
                                                                    mapper.transition(
                                                                            id,
                                                                            "NO_ACTION",
                                                                            "STALE",
                                                                            null));
                                                            return new Claim(id, false, null);
                                                        }
                                                        var target =
                                                                login.connection(row.connection());
                                                        if (target == null
                                                                || target.version()
                                                                        != row.connectionVersion()
                                                                || !target.state()
                                                                        .equals(
                                                                                "IDENTITY_CONFIRMED")
                                                                || !mapper.currentTarget(
                                                                        row.connection(),
                                                                        row.executionVersion(),
                                                                        now())) {
                                                            require(
                                                                    mapper.transition(
                                                                            id,
                                                                            "NO_ACTION",
                                                                            "STALE",
                                                                            null));
                                                            return new Claim(id, false, null);
                                                        }
                                                        Instant until =
                                                                min(
                                                                        now().plusSeconds(2),
                                                                        min(
                                                                                row
                                                                                        .authorizeUntil(),
                                                                                min(
                                                                                        observed
                                                                                                .validUntil(),
                                                                                        min(
                                                                                                session
                                                                                                        .idleExpiresAt(),
                                                                                                session
                                                                                                        .absoluteExpiresAt()))));
                                                        if (scope.until() != null)
                                                            until = min(until, scope.until());
                                                        time.before(until);
                                                        require(
                                                                mapper.transition(
                                                                        id, "CLAIMED", null,
                                                                        until));
                                                        return new Claim(id, true, until);
                                                    })));
        } catch (SecurityStateException | ApiException denied) {
            return refuse(machine, id, "AUTHORITY_LOST");
        }
    }

    public Operation acknowledge(GatewayServiceIdentity.Proof machine, UUID id, Receipt receipt) {
        if (receipt == null
                || receipt.proof() == null
                || !Set.of("OTHER", "UNKNOWN", "STALE", "PHYSICAL_CLOSED", "UNCERTAIN")
                        .contains(receipt.outcome())) invalid();
        return gateways.withCurrent(
                machine,
                null,
                () -> {
                    mapper.lock(id);
                    var row = mapper.row(id);
                    if (row == null
                            || !machine.gatewayId().equals(row.gateway())
                            || !now().isBefore(row.retainUntil())) missing();
                    match(row, receipt.proof());
                    if (row.state().equals("EXECUTED")
                            || row.state().equals("NO_ACTION")
                            || row.state().equals("UNCERTAIN")) {
                        if (!Objects.equals(row.outcome(), receipt.outcome()))
                            throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                        return operation(row, false);
                    }
                    if (receipt.outcome().equals("PHYSICAL_CLOSED")) {
                        if (!row.state().equals("CLAIMED")
                                || !mapper.closed(row.gateway(), row.handle()))
                            throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                        require(
                                mapper.transition(
                                        id, "EXECUTED", "PHYSICAL_CLOSED", row.claimUntil()));
                    } else if (receipt.outcome().equals("UNCERTAIN")) {
                        if (!row.state().equals("CLAIMED"))
                            throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                        require(mapper.transition(id, "UNCERTAIN", "UNCERTAIN", row.claimUntil()));
                    } else
                        require(
                                mapper.transition(
                                        id, "NO_ACTION", receipt.outcome(), row.claimUntil()));
                    return operation(mapper.row(id), false);
                });
    }

    public Operation machineStatus(GatewayServiceIdentity.Proof machine, UUID id) {
        return gateways.withCurrent(
                machine,
                null,
                () -> {
                    mapper.lock(id);
                    var row = mapper.row(id);
                    if (row == null || !machine.gatewayId().equals(row.gateway())) missing();
                    if (row.state().equals("PENDING") && !now().isBefore(row.authorizeUntil()))
                        mapper.transition(id, "NO_ACTION", "STALE", null);
                    else if (row.state().equals("CLAIMED") && !now().isBefore(row.claimUntil()))
                        mapper.transition(id, "UNCERTAIN", "UNCERTAIN", row.claimUntil());
                    return operation(mapper.row(id), false);
                });
    }

    private org.las.log.api.pagination.ProtectedCursor.Context inspectionContext(
            Context c, UUID server, UUID connection, long version) {
        return new org.las.log.api.pagination.ProtectedCursor.Context(
                "SCOPED_END_INSPECTION",
                c.caller().id(),
                c.actor().login().loginId(),
                c.actor().login().processGeneration(),
                "SERVER:" + server,
                "CONNECTION:" + connection + ":" + version,
                "ADMISSION_SEQUENCE",
                1);
    }

    private Claim refuse(GatewayServiceIdentity.Proof machine, UUID id, String why) {
        return gateways.withCurrent(
                machine,
                null,
                () -> {
                    mapper.lock(id);
                    var row = mapper.row(id);
                    if (row == null || !machine.gatewayId().equals(row.gateway())) missing();
                    if (row.state().equals("PENDING"))
                        require(mapper.transition(id, "NO_ACTION", why, null));
                    return new Claim(id, false, null);
                });
    }

    private boolean currentArrival(ScopedEndMapper.Row row) {
        var a = mapper.arrival(row.connection(), row.server());
        return a != null
                && a.transferId().equals(row.transfer())
                && a.sequence() == row.sequence()
                && a.executionVersion() == row.executionVersion();
    }

    private void match(ScopedEndMapper.Row row, Proof p) {
        if (row == null
                || p == null
                || !row.connection().equals(p.connectionId())
                || !row.handle().equals(p.nativeHandle())
                || !row.server().equals(p.serverId())
                || !row.transfer().equals(p.transferId())
                || !Long.toString(row.sequence()).equals(p.transferSequence())
                || !Long.toString(row.executionVersion()).equals(p.executionVersion()))
            throw new ApiException(ApiErrorCode.STATE_CONFLICT);
    }

    private Command command(ScopedEndMapper.Row r) {
        return new Command(
                r.id(),
                r.connection(),
                r.handle(),
                r.server(),
                r.transfer(),
                Long.toString(r.sequence()),
                Long.toString(r.executionVersion()),
                r.authorizeUntil());
    }

    private Operation operation(ScopedEndMapper.Row r, boolean repeated) {
        if (r == null || r.payload() == null || !now().isBefore(r.retainUntil())) missing();
        time.before(r.retainUntil());
        return new Operation(
                r.id(),
                r.connection(),
                r.server(),
                r.state(),
                r.outcome(),
                r.state().equals("EXECUTED") ? "PHYSICAL_CLOSED" : "UNKNOWN",
                repeated);
    }

    private ScopedEndMapper.Row required(UUID id, UUID actor, UUID server) {
        var r = mapper.row(id);
        if (r == null || !r.actor().equals(actor) || !Objects.equals(r.server(), server)) missing();
        return r;
    }

    private GatewayLoginMapper.Connection target(UUID id) {
        var c = login.connection(id);
        if (c == null || !c.state().equals("IDENTITY_CONFIRMED")) missing();
        return c;
    }

    private <T> T browser(
            EntryActor actor, UUID server, boolean recent, Function<Context, T> work) {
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
                                    Function<Instant, T> action =
                                            passwordDeadline -> {
                                                if (!entry.exclusiveGate()) unavailable();
                                                var caller = facts.own(issuer, actor.subject());
                                                var scope =
                                                        caller == null
                                                                ? null
                                                                : authority.resolve(
                                                                        caller,
                                                                        new AuthorizationRequest(
                                                                                "server.session.end",
                                                                                "SERVER",
                                                                                server));
                                                if (scope == null || !scope.candidate()) missing();
                                                Instant deadline =
                                                        min(
                                                                observed.validUntil(),
                                                                min(
                                                                        session.idleExpiresAt(),
                                                                        session
                                                                                .absoluteExpiresAt()));
                                                if (passwordDeadline != null)
                                                    deadline = min(deadline, passwordDeadline);
                                                T result =
                                                        work.apply(
                                                                new Context(
                                                                        actor,
                                                                        caller,
                                                                        scope,
                                                                        observed.state()
                                                                                .stateEpoch(),
                                                                        deadline));
                                                authority.recheck(
                                                        facts.own(issuer, actor.subject()),
                                                        new AuthorizationRequest(
                                                                "server.session.end",
                                                                "SERVER",
                                                                server),
                                                        scope);
                                                time.before(deadline);
                                                if (scope.until() != null)
                                                    time.before(scope.until());
                                                return result;
                                            };
                                    if (!recent) return action.apply(null);
                                    try {
                                        return passwords.withRecentDeadline(actor.login(), action);
                                    } catch (SecurityStateException denied) {
                                        throw new ApiException(
                                                ApiErrorCode.RECENT_AUTHENTICATION_REQUIRED);
                                    }
                                }));
    }

    private String[] receipt(ScopedEndMapper.Receipt r) {
        if (r.payload() == null || !now().isBefore(r.expiresAt())) conflict();
        time.before(r.expiresAt());
        String[] f = r.payload().split("\\|", -1);
        if (f.length != 2) unavailable();
        return f;
    }

    private Instant now() {
        return time.instant().truncatedTo(ChronoUnit.MICROS);
    }

    private static Instant min(Instant a, Instant b) {
        return a.isBefore(b) ? a : b;
    }

    private static String hash(String s) {
        try {
            return HexFormat.of()
                    .formatHex(
                            MessageDigest.getInstance("SHA-256")
                                    .digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static void key(String k) {
        if (k == null || !k.matches("[A-Za-z0-9._:-]{8,128}")) invalid();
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

    private static void conflict() {
        throw new ApiException(ApiErrorCode.IDEMPOTENCY_CONFLICT);
    }
}
