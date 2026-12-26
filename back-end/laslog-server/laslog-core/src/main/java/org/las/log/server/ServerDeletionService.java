package org.las.log.server;

import java.time.*;
import java.util.*;
import java.util.function.Function;
import org.las.log.api.*;
import org.las.log.api.text.InputText;
import org.las.log.authorization.*;
import org.las.log.authorization.AuthorizationSubjects;
import org.las.log.authorization.AuthorizationSubjects.Facts;
import org.las.log.identity.access.*;
import org.las.log.identity.session.*;
import org.las.log.platform.PlatformJournal;
import org.las.log.platform.PlatformMutation;
import org.las.log.platform.entry.EntryActor;
import org.las.log.server.infrastructure.*;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

public final class ServerDeletionService implements DomainAuthority {
    public record View(
            UUID serverId,
            String serverRevision,
            String serverState,
            UUID requestId,
            String state,
            String revision,
            Instant requestedAt,
            Instant dueAt,
            Instant irreversibleAt,
            String emailStatus) {}

    public record History(
            UUID eventId,
            UUID serverId,
            UUID requestId,
            UUID actorId,
            String action,
            String reason,
            Instant occurredAt,
            Instant retainUntil,
            boolean reasonExpired) {
        @Override
        public String toString() {
            return "ServerDeletionHistory[REDACTED]";
        }
    }

    private final ServerDeletionMapper mapper;
    private final ServerMapper servers;
    private final ServerLifecycleMapper lifecycle;
    private final PlatformMutation entry;
    private final AuthorizationSubjects facts;
    private final SsoAccessObservationService access;
    private final SessionTokenCustody sessions;
    private final PasswordEvidenceCustody passwords;
    private final Clock clock;
    private final String issuer;
    private final TransactionTemplate auditTx;
    private final org.las.log.platform.retention.BusinessTextProjection text;

    public ServerDeletionService(
            ServerDeletionMapper mapper,
            org.las.log.platform.retention.BusinessTextMetadata metadata,
            ServerMapper servers,
            ServerLifecycleMapper lifecycle,
            PlatformMutation entry,
            AuthorizationSubjects facts,
            SsoAccessObservationService access,
            SessionTokenCustody sessions,
            PasswordEvidenceCustody passwords,
            Clock clock,
            String issuer,
            PlatformTransactionManager transactions) {
        this.mapper = mapper;
        this.servers = servers;
        this.lifecycle = lifecycle;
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

    public View view(EntryActor actor, UUID server) {
        return browser(
                actor,
                false,
                false,
                caller -> view(server, mapper.raw(server), mapper.latest(server)));
    }

    public OperationImpact requestImpact(EntryActor actor, UUID server) {
        return browser(
                actor,
                false,
                false,
                caller -> {
                    var row = servers.share(server);
                    if (row == null) throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
                    var current = mapper.latest(server);
                    requireArchived(row);
                    requireRequestAvailable(current);
                    var at = now();
                    return new OperationImpact(
                                    "SERVER_DELETE",
                                    server,
                                    server,
                                    List.of(
                                            Long.toString(row.revision()),
                                            current == null
                                                    ? "0"
                                                    : Long.toString(current.revision()),
                                            current == null ? "" : current.requestId().toString()),
                                    OperationImpact.deadline(at),
                                    List.of(
                                            OperationImpact.change("START_30_DAY_WAIT"),
                                            OperationImpact.change(
                                                    "SERVER_DELETE_OWNED_RECORDS_AT_EXECUTION"),
                                            OperationImpact.change(
                                                    "SERVER_DELETE_REVOKES_LINKED_INVITES"),
                                            OperationImpact.preserved(
                                                    "SERVER_DELETE_RETAINS_INDEPENDENT_RIGHTS"),
                                            OperationImpact.unknown("DELETION_CHILD_TOTALS")))
                            .current(now());
                });
    }

    public List<History> history(EntryActor actor, UUID server) {
        return browser(
                actor,
                false,
                false,
                caller -> {
                    view(server, mapper.raw(server), mapper.latest(server));
                    return text.project(
                            "SERVER_DELETION_CHANGE",
                            mapper.historyFor(server),
                            ServerDeletionMapper.Change::eventId,
                            (c, fields) -> {
                                boolean expired = fields.contains("reason");
                                return new History(
                                        c.eventId(),
                                        c.serverId(),
                                        c.requestId(),
                                        c.actorId(),
                                        c.action(),
                                        expired ? null : c.reason(),
                                        c.occurredAt(),
                                        c.retainUntil(),
                                        expired);
                            });
                });
    }

    public View change(
            EntryActor actor,
            UUID server,
            String action,
            UUID expectedRequest,
            String expectedRevision,
            String reason,
            boolean confirmed,
            String expectedServer,
            String requestId) {
        if (!Set.of("REQUEST", "CANCEL", "HOLD", "UNHOLD").contains(action == null ? "" : action)
                || !confirmed
                || reason == null) throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        String text = InputText.text(reason, 512, true, false);
        return browser(
                actor,
                true,
                Set.of("REQUEST", "UNHOLD").contains(action),
                caller -> {
                    var row = servers.lock(server);
                    var current = mapper.latest(server);
                    if (row == null) throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
                    new ResourceVersion(row.revision()).requireIfMatch(expectedServer);
                    if (!Objects.equals(
                                    expectedRequest, current == null ? null : current.requestId())
                            || !Objects.equals(
                                    expectedRevision,
                                    current == null ? "0" : Long.toString(current.revision())))
                        throw new ApiException(ApiErrorCode.PRECONDITION_FAILED);
                    requireArchived(row);
                    Instant time = now();
                    UUID id = current == null ? null : current.requestId();
                    if (action.equals("REQUEST")) {
                        requireRequestAvailable(current);
                        id = BusinessIds.at(time);
                        current =
                                new ServerDeletionMapper.Request(
                                        id,
                                        server,
                                        caller.id(),
                                        time,
                                        time.plusSeconds(30 * 86400L),
                                        "WAITING",
                                        0,
                                        null,
                                        null,
                                        null);
                        require(mapper.insert(current));
                    } else {
                        if (current == null
                                || !Set.of("WAITING", "HELD").contains(current.state())
                                || current.revision() == Long.MAX_VALUE)
                            throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                        String desired =
                                switch (action) {
                                    case "CANCEL" -> "CANCELLED";
                                    case "HOLD" -> "HELD";
                                    default -> "WAITING";
                                };
                        if (current.state().equals(desired)) return view(server, row, current);
                        require(mapper.state(id, desired));
                    }
                    if (row.revision() == Long.MAX_VALUE)
                        throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
                    require(servers.advance(server, time));
                    require(lifecycle.advanceGate());
                    UUID event = BusinessIds.at(time);
                    Instant until = time.atOffset(ZoneOffset.UTC).plusYears(2).toInstant();
                    require(
                            mapper.history(
                                    new ServerDeletionMapper.Change(
                                            event,
                                            server,
                                            id,
                                            caller.id(),
                                            action,
                                            text,
                                            time,
                                            until)));
                    require(
                            entry.audit(
                                    new PlatformJournal.Audit(
                                            event,
                                            actor.issuer(),
                                            actor.subject(),
                                            "SERVER_DELETION_" + action,
                                            server,
                                            "SUCCEEDED",
                                            "CHANNEL_UNAVAILABLE",
                                            null,
                                            null,
                                            requestId,
                                            time,
                                            until)));
                    var recipients = new TreeSet<UUID>(lifecycle.recipients(server, time));
                    recipients.add(caller.id());
                    recipients.add(current.actorId());
                    if (recipients.size() > 1000)
                        throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
                    for (UUID recipient : recipients) {
                        int stored = mapper.recipient(id, recipient);
                        if ((stored != 0 && stored != 1) || !mapper.recipientStored(id, recipient))
                            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
                        require(entry.publish(event, recipient, "SERVER_DELETION_" + action, time));
                    }
                    requirePlatform(facts.own(actor.issuer(), actor.subject()));
                    return view(server, servers.get(server), mapper.latest(server));
                });
    }

    @Override
    public Set<String> capabilities() {
        return Set.of("server.deletion.request", "server.deletion.cancel", "server.deletion.hold");
    }

    @Override
    public Proof resolve(Facts subject, AuthorizationRequest request) {
        var row = mapper.raw(request.resourceId());
        boolean present =
                subject != null
                        && subject.entered()
                        && !subject.terminal()
                        && !subject.suspended()
                        && subject.member()
                        && subject.administrator()
                        && row != null
                        && row.state().equals("ARCHIVED");
        var pending = mapper.latest(request.resourceId());
        present &= pending == null || !Set.of("EXECUTING", "DELETED").contains(pending.state());
        return present
                ? new Proof(
                        true,
                        "SYSTEM_ROLE",
                        "SERVER",
                        row.id(),
                        List.of(
                                new AuthorizationDependency(
                                        "RESOURCE", Long.toString(row.revision()))),
                        null)
                : new Proof(false, null, null, null, List.of(), null);
    }

    @Override
    public void recheck(Facts subject, AuthorizationRequest request, Proof proof) {
        if (!resolve(subject, request).equals(proof))
            throw new ApiException(ApiErrorCode.STATE_CONFLICT);
    }

    private View view(UUID server, ServerMapper.Row row, ServerDeletionMapper.Request request) {
        Instant deleted = mapper.tombstone(server);
        if (deleted != null)
            return new View(
                    server,
                    null,
                    null,
                    null,
                    "DELETED",
                    "0",
                    null,
                    null,
                    deleted,
                    "CHANNEL_UNAVAILABLE");
        if (row == null && request == null) throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
        return new View(
                server,
                row == null ? null : Long.toString(row.revision()),
                row == null ? null : row.state(),
                request == null ? null : request.requestId(),
                request == null ? "NONE" : request.state(),
                request == null ? "0" : Long.toString(request.revision()),
                request == null ? null : request.requestedAt(),
                request == null ? null : request.dueAt(),
                request == null ? null : request.irreversibleAt(),
                "CHANNEL_UNAVAILABLE");
    }

    private <T> T browser(
            EntryActor actor, boolean write, boolean recent, Function<Facts, T> work) {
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
                                                            : entry.shareGate()))
                                                        throw new ApiException(
                                                                ApiErrorCode
                                                                        .AUTHORIZATION_STATE_UNAVAILABLE);
                                                    var caller =
                                                            facts.own(
                                                                    actor.issuer(),
                                                                    actor.subject());
                                                    requirePlatform(caller);
                                                    if (!write)
                                                        facts.shareProfiles(List.of(caller.id()));
                                                    var ready =
                                                            facts.ownWithReadiness(
                                                                    actor.issuer(),
                                                                    actor.subject());
                                                    org.las.log.authorization.PeopleAdmission
                                                            .requireCaller(
                                                                    Boolean.TRUE.equals(
                                                                            ready.ready()));
                                                    return text.current(() -> work.apply(caller));
                                                };
                                        if (!recent) return command.get();
                                        try {
                                            return passwords.withRecent(actor.login(), command);
                                        } catch (SecurityStateException required) {
                                            throw new ApiException(
                                                    ApiErrorCode.RECENT_AUTHENTICATION_REQUIRED);
                                        }
                                    }));
        } catch (RuntimeException failure) {
            auditTx.execute(
                    status -> {
                        Instant time = now();
                        require(
                                entry.audit(
                                        new PlatformJournal.Audit(
                                                BusinessIds.at(time),
                                                actor.issuer(),
                                                actor.subject(),
                                                "SERVER_DELETION_ATTEMPT",
                                                null,
                                                "DENIED",
                                                failure instanceof ApiException api
                                                        ? api.code().name()
                                                        : "STATE_UNAVAILABLE",
                                                null,
                                                null,
                                                UUID.randomUUID().toString(),
                                                time,
                                                time.plusSeconds(90 * 86400L))));
                        return null;
                    });
            if (failure instanceof ApiException
                    || failure instanceof SecurityStateException
                    || failure instanceof SsoStateUnavailableException) throw failure;
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        }
    }

    private static void requireArchived(ServerMapper.Row row) {
        if (!row.state().equals("ARCHIVED")) throw new ApiException(ApiErrorCode.STATE_CONFLICT);
    }

    private static void requireRequestAvailable(ServerDeletionMapper.Request current) {
        if (current != null && !current.state().equals("CANCELLED"))
            throw new ApiException(ApiErrorCode.STATE_CONFLICT);
    }

    private static void requirePlatform(Facts caller) {
        if (caller == null
                || !caller.entered()
                || caller.terminal()
                || caller.suspended()
                || !caller.member()
                || !caller.administrator()) throw new ApiException(ApiErrorCode.ACCESS_DENIED);
    }

    private Instant now() {
        return clock.instant().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
    }

    private static void require(int count) {
        if (count != 1) throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }
}
