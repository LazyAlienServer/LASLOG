package org.las.log.server;

import java.time.*;
import java.util.*;
import java.util.function.Function;
import org.las.log.api.*;
import org.las.log.api.text.InputText;
import org.las.log.authorization.*;
import org.las.log.authorization.AuthorizationSubjects;
import org.las.log.authorization.AuthorizationSubjects.Facts;
import org.las.log.gateway.execution.GameExecutionQuery;
import org.las.log.gateway.execution.GameExecutionStatus;
import org.las.log.identity.access.*;
import org.las.log.identity.session.*;
import org.las.log.platform.PlatformJournal;
import org.las.log.platform.PlatformMutation;
import org.las.log.platform.entry.EntryActor;
import org.las.log.server.infrastructure.*;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Reversible local lifecycle; never claims a physical game disconnect or starts deletion. */
public final class ServerLifecycleService {
    public record Result(
            UUID serverId,
            String state,
            String intake,
            String revision,
            boolean changed,
            int closedApplications,
            String emailStatus) {}

    public record History(
            UUID eventId,
            String action,
            UUID actorPrincipalId,
            String reason,
            String revision,
            int closedApplications,
            String emailStatus,
            Instant occurredAt,
            boolean reasonExpired) {
        @Override
        public String toString() {
            return "ServerLifecycleHistory[REDACTED]";
        }
    }

    private final ServerLifecycleMapper mapper;
    private final GameExecutionQuery executions;
    private final ServerMapper servers;
    private final WhitelistApplicationMapper applications;
    private final WhitelistApplicationLifecycle applicationLifecycle;
    private final ServerAuthority authority;
    private final PlatformMutation entry;
    private final AuthorizationSubjects facts;
    private final SsoAccessObservationService access;
    private final SessionTokenCustody sessions;
    private final PasswordEvidenceCustody passwords;
    private final Clock clock;
    private final String issuer;
    private final TransactionTemplate auditTx;
    private final org.las.log.platform.retention.BusinessTextProjection text;

    public ServerLifecycleService(
            ServerLifecycleMapper mapper,
            GameExecutionQuery executions,
            org.las.log.platform.retention.BusinessTextMetadata metadata,
            ServerMapper servers,
            WhitelistApplicationMapper applications,
            WhitelistApplicationLifecycle applicationLifecycle,
            ServerAuthority authority,
            PlatformMutation entry,
            AuthorizationSubjects facts,
            SsoAccessObservationService access,
            SessionTokenCustody sessions,
            PasswordEvidenceCustody passwords,
            Clock clock,
            String issuer,
            PlatformTransactionManager transactions) {
        this.mapper = mapper;
        this.executions = executions;
        this.servers = servers;
        this.applications = applications;
        this.applicationLifecycle = applicationLifecycle;
        this.authority = authority;
        this.entry = entry;
        this.facts = facts;
        this.access = access;
        this.sessions = sessions;
        this.passwords = passwords;
        this.clock = clock;
        this.issuer = issuer;
        this.text = new org.las.log.platform.retention.BusinessTextProjection(metadata, clock);
        auditTx = new TransactionTemplate(transactions);
        auditTx.setPropagationBehavior(
                org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public List<History> history(EntryActor actor, UUID server) {
        return browser(
                actor,
                false,
                caller -> {
                    var proof = authority.inspect(caller, server);
                    if (!proof.candidate()) missing();
                    var result =
                            text.project(
                                    "SERVER_LIFECYCLE",
                                    mapper.history(server),
                                    ServerLifecycleMapper.Change::eventId,
                                    (c, fields) -> {
                                        boolean expired = fields.contains("reason");
                                        return new History(
                                                c.eventId(),
                                                c.action(),
                                                c.actorPrincipalId(),
                                                expired ? null : c.reason(),
                                                Long.toString(c.revision()),
                                                c.closedApplications(),
                                                c.emailStatus(),
                                                c.occurredAt(),
                                                expired);
                                    });
                    if (!authority.inspect(caller, server).equals(proof)) conflict();
                    return result;
                });
    }

    public OperationImpact archiveImpact(EntryActor actor, UUID server) {
        return browser(
                actor,
                false,
                caller -> {
                    requirePlatform(caller);
                    var row = servers.share(server);
                    var request =
                            new AuthorizationRequest("server.lifecycle.archive", "SERVER", server);
                    var proof = authority.resolve(caller, request);
                    if (row == null || !proof.candidate()) missing();
                    if (!row.state().equals("ACTIVE")) conflict();
                    var at = now();
                    int pending = mapper.pendingCount(server);
                    if (pending > 1000 || row.revision() == Long.MAX_VALUE) unavailable();
                    var inspection = authority.inspect(caller, server);
                    int admitted =
                            inspection.candidate() ? executions.admittedOnServer(server, null) : -1;
                    authority.recheck(caller, request, proof);
                    if (!inspection.equals(authority.inspect(caller, server))) conflict();
                    return new OperationImpact(
                                    "SERVER_ARCHIVE",
                                    server,
                                    server,
                                    List.of(Long.toString(row.revision())),
                                    OperationImpact.deadline(at, proof.until(), inspection.until()),
                                    List.of(
                                            OperationImpact.change("SERVER_ARCHIVE"),
                                            OperationImpact.change("CLOSE_APPLICATIONS", pending),
                                            OperationImpact.preserved(
                                                    "SERVER_ARCHIVE_RETAINS_RECORDS"),
                                            admitted < 0 || admitted > 1000
                                                    ? OperationImpact.unknown(
                                                            "ADMITTED_CONNECTIONS")
                                                    : OperationImpact.change(
                                                            "ADMITTED_CONNECTIONS", admitted),
                                            OperationImpact.unknown("GAME_EXECUTION")))
                            .current(now());
                });
    }

    public Result change(
            EntryActor actor,
            UUID server,
            String action,
            String reason,
            boolean confirmed,
            String expected,
            String requestId) {
        return changeOutcome(actor, server, action, reason, confirmed, expected, requestId).data();
    }

    public GameExecutionStatus.Outcome<Result> changeOutcome(
            EntryActor actor,
            UUID server,
            String action,
            String reason,
            boolean confirmed,
            String expected,
            String requestId) {
        if (!Set.of("ARCHIVE", "RESTORE").contains(action == null ? "" : action)
                || !confirmed
                || reason == null
                || reason.length() > 512) throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        String text = InputText.text(reason, 512, true, false),
                key =
                        action.equals("ARCHIVE")
                                ? "server.lifecycle.archive"
                                : "server.lifecycle.restore";
        return browser(
                actor,
                true,
                caller -> {
                    requirePlatform(caller);
                    var row = servers.lock(server);
                    if (row == null) missing();
                    var proof =
                            authority.resolve(
                                    caller, new AuthorizationRequest(key, "SERVER", server));
                    if (!proof.candidate()) missing();
                    new ResourceVersion(row.revision()).requireIfMatch(expected);
                    if (action.equals("RESTORE") && mapper.pendingDeletion(server)) conflict();
                    String desired = action.equals("ARCHIVE") ? "ARCHIVED" : "ACTIVE";
                    if (row.state().equals(desired)) return result(row, false, 0);
                    if (row.revision() == Long.MAX_VALUE) unavailable();
                    var pending = mapper.pending(server);
                    if (pending.size() > 1000) unavailable();
                    if (action.equals("RESTORE") && !pending.isEmpty()) conflict();
                    var recipients = new TreeSet<UUID>(mapper.recipients(server, now()));
                    recipients.add(caller.id());
                    if (recipients.size() > 1000) unavailable();
                    int closed = 0;
                    for (var application : pending) {
                        applicationLifecycle.close(
                                applications.lock(application.id()), "SERVER_ARCHIVED");
                        closed++;
                    }
                    Instant time = now();
                    require(mapper.transition(server, desired, time));
                    require(mapper.advanceGate());
                    UUID event = BusinessIds.at(time);
                    Instant until = time.atOffset(ZoneOffset.UTC).plusYears(2).toInstant();
                    var updated = servers.get(server);
                    require(
                            mapper.insert(
                                    new ServerLifecycleMapper.Change(
                                            event,
                                            server,
                                            action,
                                            caller.id(),
                                            text,
                                            updated.revision(),
                                            closed,
                                            "CHANNEL_UNAVAILABLE",
                                            time,
                                            until)));
                    require(
                            entry.audit(
                                    new PlatformJournal.Audit(
                                            event,
                                            actor.issuer(),
                                            actor.subject(),
                                            action.equals("ARCHIVE")
                                                    ? "SERVER_ARCHIVED"
                                                    : "SERVER_RESTORED",
                                            server,
                                            "SUCCEEDED",
                                            "CHANNEL_UNAVAILABLE",
                                            row.state(),
                                            desired,
                                            requestId,
                                            time,
                                            until)));
                    for (UUID recipient : recipients)
                        require(
                                entry.publish(
                                        event,
                                        recipient,
                                        action.equals("ARCHIVE")
                                                ? "SERVER_ARCHIVED"
                                                : "SERVER_RESTORED",
                                        time));
                    requirePlatform(facts.own(actor.issuer(), actor.subject()));
                    if (!servers.share(server).equals(updated) || !mapper.pending(server).isEmpty())
                        conflict();
                    return result(updated, true, closed);
                });
    }

    private GameExecutionStatus.Outcome<Result> result(
            ServerMapper.Row row, boolean changed, int closed) {
        return new GameExecutionStatus.Outcome<>(
                new Result(
                        row.id(),
                        row.state(),
                        row.intake(),
                        Long.toString(row.revision()),
                        changed,
                        closed,
                        "CHANNEL_UNAVAILABLE"),
                GameExecutionStatus.from(executions.forServer(row.id())));
    }

    public GameExecutionStatus executionStatus(EntryActor actor, UUID server) {
        return browser(
                actor,
                false,
                caller -> {
                    var proof = authority.inspect(caller, server);
                    if (!proof.candidate()) missing();
                    var result = GameExecutionStatus.from(executions.forServer(server));
                    if (!authority.inspect(caller, server).equals(proof)) conflict();
                    return result;
                });
    }

    private <T> T browser(EntryActor actor, boolean write, Function<Facts, T> work) {
        try {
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
                                    login -> {
                                        if (!actor.issuer().equals(login.issuer())
                                                || !actor.subject().equals(login.subject()))
                                            throw new ApiException(
                                                    ApiErrorCode.AUTHENTICATION_REQUIRED);
                                        if (entry.pinLoginEpoch(
                                                        login.loginId(),
                                                        login.processGeneration(),
                                                        observed.state().stateEpoch())
                                                != 1)
                                            throw new ApiException(ApiErrorCode.SESSION_EXPIRED);
                                        java.util.function.Supplier<T> command =
                                                () -> {
                                                    if (!(write
                                                            ? entry.exclusiveGate()
                                                            : entry.shareGate())) unavailable();
                                                    var caller =
                                                            facts.own(
                                                                    actor.issuer(),
                                                                    actor.subject());
                                                    caller(caller);
                                                    facts.shareProfiles(List.of(caller.id()));
                                                    caller =
                                                            facts.ownWithReadiness(
                                                                    actor.issuer(),
                                                                    actor.subject());
                                                    caller(caller);
                                                    org.las.log.authorization.PeopleAdmission
                                                            .requireCaller(
                                                                    Boolean.TRUE.equals(
                                                                            caller.ready()));
                                                    var current = caller;
                                                    return text.current(() -> work.apply(current));
                                                };
                                        if (!write) return command.get();
                                        try {
                                            return passwords.withRecent(actor.login(), command);
                                        } catch (SecurityStateException required) {
                                            throw new ApiException(
                                                    ApiErrorCode.RECENT_AUTHENTICATION_REQUIRED);
                                        }
                                    }));
        } catch (ApiException denied) {
            failure(actor, denied.code().name());
            throw denied;
        } catch (SsoStateUnavailableException | SecurityStateException unavailable) {
            failure(actor, "SECURITY_STATE_UNAVAILABLE");
            throw unavailable;
        } catch (RuntimeException unavailable) {
            failure(actor, "AUTHORIZATION_STATE_UNAVAILABLE");
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        }
    }

    private void failure(EntryActor actor, String code) {
        auditTx.execute(
                status -> {
                    Instant time = now();
                    UUID id = BusinessIds.at(time);
                    require(
                            entry.audit(
                                    new PlatformJournal.Audit(
                                            id,
                                            actor.issuer(),
                                            actor.subject(),
                                            "SERVER_LIFECYCLE_ATTEMPT",
                                            null,
                                            "DENIED",
                                            code,
                                            null,
                                            null,
                                            id.toString(),
                                            time,
                                            time.plusSeconds(90 * 86400L))));
                    return null;
                });
    }

    private static void caller(Facts caller) {
        if (caller == null || !caller.entered()) throw new ApiException(ApiErrorCode.ACCESS_DENIED);
        if (caller.terminal()) throw new ApiException(ApiErrorCode.SSO_ACCESS_DENIED);
        if (caller.suspended()) throw new ApiException(ApiErrorCode.PLATFORM_ACCESS_SUSPENDED);
    }

    private static void requirePlatform(Facts caller) {
        caller(caller);
        if (!caller.member() || !caller.administrator())
            throw new ApiException(ApiErrorCode.ACCESS_DENIED);
    }

    private Instant now() {
        return clock.instant().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
    }

    private static void require(int count) {
        if (count != 1) unavailable();
    }

    private static void unavailable() {
        throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }

    private static void missing() {
        throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
    }

    private static void conflict() {
        throw new ApiException(ApiErrorCode.STATE_CONFLICT);
    }
}
