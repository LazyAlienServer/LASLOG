package org.las.log.gateway.human;

import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import java.util.function.Function;
import org.las.log.api.*;
import org.las.log.authorization.PlatformAuthority;
import org.las.log.gateway.execution.*;
import org.las.log.gateway.login.infrastructure.GatewayLoginMapper;
import org.las.log.identity.access.*;
import org.las.log.identity.session.SessionTokenCustody;
import org.las.log.platform.PlatformJournal;
import org.las.log.platform.entry.EntryActor;
import org.las.log.platform.entry.EntrySubjects;
import org.las.log.time.TimeAuthority;

/** Explicit self-only reduction. No recent-password gate and no administrator impersonation. */
public final class OwnConnectionEndService {
    public record Ended(
            UUID operationRef,
            UUID connectionId,
            String state,
            String revision,
            Instant endedAt,
            boolean repeated) {}

    public record Execution(String state, String pendingCommands, String appliedCommands) {}

    public record Physical(String state) {}

    public record Status(
            UUID operationRef,
            UUID connectionId,
            String state,
            String revision,
            Instant endedAt,
            Execution execution,
            Physical physical) {}

    private final OwnConnectionEndMapper mapper;
    private final GatewayLoginMapper login;
    private final EntrySubjects.Command entry;
    private final SessionTokenCustody sessions;
    private final SsoAccessObservationService access;
    private final TimeAuthority time;
    private final String issuer;

    public OwnConnectionEndService(
            OwnConnectionEndMapper mapper,
            GatewayLoginMapper login,
            EntrySubjects.Command entry,
            SessionTokenCustody sessions,
            SsoAccessObservationService access,
            TimeAuthority time,
            String issuer) {
        this.mapper = mapper;
        this.login = login;
        this.entry = entry;
        this.sessions = sessions;
        this.access = access;
        this.time = time;
        this.issuer = issuer;
    }

    public GameExecutionStatus.Outcome<Ended> end(
            EntryActor actor,
            UUID connection,
            long expected,
            boolean confirmed,
            String key,
            String request) {
        if (connection == null || expected < 0 || !confirmed) invalid();
        key(key);
        return browser(
                actor,
                true,
                principal -> {
                    if (!mapper.lock("own-connection-end:" + principal + ":" + key)) unavailable();
                    var receipt = mapper.receipt(principal, key);
                    if (receipt != null) {
                        var fields = receipt(receipt);
                        if (!fields[0].equals(connection.toString())
                                || !fields[1].equals(Long.toString(expected))) conflict();
                        return outcome(
                                fact(
                                        mapper.operation(UUID.fromString(fields[2]), principal),
                                        true));
                    }
                    var initial = login.connection(connection);
                    own(initial, principal);
                    var nativeOwner = login.lockNative(initial.gateway(), initial.handle());
                    if (nativeOwner == null) unavailable();
                    var current = login.connection(connection);
                    own(current, principal);
                    if (current.version() != expected)
                        throw new ApiException(ApiErrorCode.MANAGEMENT_VERSION_CONFLICT);
                    if (!current.state().equals("IDENTITY_CONFIRMED")
                            || nativeOwner.endedAt() != null)
                        throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                    Instant at = now();
                    UUID operation = BusinessIds.at(at);
                    require(mapper.end(connection, principal, expected, at));
                    var terminal = login.connection(connection);
                    if (terminal == null
                            || !terminal.state().equals("ENDED")
                            || terminal.version() != expected + 1
                            || !at.equals(terminal.endedAt())) unavailable();
                    login.endAttempts(current.gateway(), current.handle());
                    mapper.endChallenges(connection);
                    var attempt = login.attempt(current.attempt());
                    if (attempt == null
                            || !attempt.state().equals("ENDED")
                            || !mapper.challengesEnded(connection)) unavailable();
                    String payload = connection + "|" + terminal.version() + "|" + at;
                    require(
                            mapper.insert(
                                    operation,
                                    principal,
                                    payload,
                                    at,
                                    at.plusSeconds(90L * 86400)));
                    require(mapper.capture(operation, connection));
                    require(
                            entry.audit(
                                    new PlatformJournal.Audit(
                                            BusinessIds.at(at),
                                            issuer,
                                            actor.subject(),
                                            "MINECRAFT_CONNECTION_ENDED",
                                            connection,
                                            "SUCCEEDED",
                                            "EXPLICIT_OWN_CONNECTION_END",
                                            null,
                                            null,
                                            request,
                                            at,
                                            at.plusSeconds(90L * 86400))));
                    require(
                            mapper.receiptInsert(
                                    BusinessIds.at(at),
                                    principal,
                                    key,
                                    connection + "|" + expected + "|" + operation,
                                    at,
                                    at.plusSeconds(86400)));
                    return outcome(
                            new Ended(
                                    operation,
                                    connection,
                                    "ENDED",
                                    Long.toString(terminal.version()),
                                    at,
                                    false));
                });
    }

    public Status status(EntryActor actor, UUID operation) {
        if (operation == null) invalid();
        return browser(
                actor,
                false,
                principal -> status(fact(mapper.operation(operation, principal), false)));
    }

    public Status byKey(EntryActor actor, String key) {
        key(key);
        return browser(
                actor,
                false,
                principal -> {
                    var receipt = mapper.receipt(principal, key);
                    if (receipt == null) missing();
                    return status(
                            fact(
                                    mapper.operation(
                                            UUID.fromString(receipt(receipt)[2]), principal),
                                    false));
                });
    }

    private Status status(Ended fact) {
        var execution = execution(fact.operationRef());
        return new Status(
                fact.operationRef(),
                fact.connectionId(),
                "ENDED",
                fact.revision(),
                fact.endedAt(),
                new Execution(
                        execution.state().equals("PENDING") ? "ENFORCEMENT_PENDING" : "APPLIED",
                        execution.state().equals("PENDING") ? "1" : "0",
                        execution.state().equals("APPLIED") ? "1" : "0"),
                new Physical(execution.physicalClosedAt() == null ? "UNKNOWN" : "PHYSICAL_CLOSED"));
    }

    private GameExecutionStatus.Outcome<Ended> outcome(Ended fact) {
        var execution = execution(fact.operationRef());
        return new GameExecutionStatus.Outcome<>(
                fact,
                new GameExecutionStatus(
                        execution.state().equals("PENDING") ? "ENFORCEMENT_PENDING" : "APPLIED",
                        execution.state().equals("PENDING") ? "1" : "0",
                        execution.state().equals("APPLIED") ? "1" : "0"));
    }

    private OwnConnectionEndMapper.Execution execution(UUID operation) {
        var execution = mapper.execution(operation);
        if (execution == null
                || !(execution.state().equals("PENDING") || execution.state().equals("APPLIED")))
            unavailable();
        return execution;
    }

    private Ended fact(OwnConnectionEndMapper.Operation row, boolean repeated) {
        if (row == null || row.payload() == null) missing();
        var execution = execution(row.id());
        if (execution.state().equals("APPLIED")) {
            if (!now().isBefore(row.retainUntil())) missing();
            time.before(row.retainUntil());
        }
        String[] fields = row.payload().split("\\|", -1);
        if (fields.length != 3) unavailable();
        return new Ended(
                row.id(),
                UUID.fromString(fields[0]),
                "ENDED",
                fields[1],
                Instant.parse(fields[2]),
                repeated);
    }

    private String[] receipt(OwnConnectionEndMapper.Receipt row) {
        if (row.payload() == null || !now().isBefore(row.expiresAt())) conflict();
        time.before(row.expiresAt());
        String[] fields = row.payload().split("\\|", -1);
        if (fields.length != 3) unavailable();
        return fields;
    }

    private <T> T browser(EntryActor actor, boolean write, Function<UUID, T> work) {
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
                                    if (!(write ? entry.exclusiveGate() : entry.shareGate()))
                                        unavailable();
                                    UUID principal = authority(actor);
                                    T result = work.apply(principal);
                                    if (!principal.equals(authority(actor))) unavailable();
                                    time.before(observed.validUntil());
                                    return result;
                                }));
    }

    private UUID authority(EntryActor actor) {
        var principal = entry.findPrincipal(issuer, actor.subject());
        PlatformAuthority.require(
                "session.self.manage",
                principal,
                principal == null ? null : entry.profile(principal.id()),
                false);
        return principal.id();
    }

    private Instant now() {
        return time.instant().truncatedTo(ChronoUnit.MICROS);
    }

    private static void key(String key) {
        if (key == null || !key.matches("[A-Za-z0-9._:-]{8,128}")) invalid();
    }

    private void own(GatewayLoginMapper.Connection connection, UUID principal) {
        if (connection == null || !mapper.owned(connection.id(), principal)) missing();
    }

    private static void require(int count) {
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

    private static void conflict() {
        throw new ApiException(ApiErrorCode.IDEMPOTENCY_CONFLICT);
    }
}
