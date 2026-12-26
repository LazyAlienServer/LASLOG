package org.las.log.project;

import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Function;
import org.las.log.api.*;
import org.las.log.api.pagination.ProtectedCursor;
import org.las.log.authorization.AuthorizationSubjects;
import org.las.log.authorization.AuthorizationSubjects.Facts;
import org.las.log.identity.access.*;
import org.las.log.identity.session.*;
import org.las.log.platform.BrowserGate;
import org.las.log.platform.entry.EntryActor;
import org.las.log.time.TimeAuthority;

/**
 * Project business and governance-consent evidence only; never platform/security audit or poll
 * ballots.
 */
public final class ProjectAuditService {
    public record Actor(UUID principalId, String kind) {}

    public record Consent(
            UUID proposerId,
            UUID candidateId,
            String response,
            Instant respondedAt,
            String ownerSetVersion) {}

    public record Event(
            UUID eventId,
            UUID projectId,
            Actor actor,
            String action,
            UUID targetId,
            String outcome,
            String reason,
            boolean reasonExpired,
            Instant occurredAt,
            String previousVisibility,
            String resultingVisibility,
            Consent consent) {}

    public record Page(List<Event> items, String nextCursor) {}

    private record Context(EntryActor actor, Facts caller, UUID generation) {}

    private static final Set<String> TYPES =
            Set.of(
                    "PROFILE",
                    "MEMBER_INVITATION",
                    "MEMBERSHIP",
                    "ROLE",
                    "ROLE_ASSIGNMENT",
                    "ADMINISTRATOR_ASSIGNMENT",
                    "OWNER_PROPOSAL");
    private final ProjectAuditMapper mapper;
    private final ProjectMapper projects;
    private final BrowserGate entry;
    private final AuthorizationSubjects facts;
    private final SessionTokenCustody sessions;
    private final SsoAccessObservationService access;
    private final TimeAuthority time;
    private final ProtectedCursor cursors;
    private final ProjectAccountLifecycle lifecycle;
    private final String issuer;

    public ProjectAuditService(
            ProjectAuditMapper mapper,
            ProjectMapper projects,
            BrowserGate entry,
            AuthorizationSubjects facts,
            SessionTokenCustody sessions,
            SsoAccessObservationService access,
            TimeAuthority time,
            ProtectedCursor cursors,
            ProjectAccountLifecycle lifecycle,
            String issuer) {
        this.mapper = mapper;
        this.projects = projects;
        this.entry = entry;
        this.facts = facts;
        this.sessions = sessions;
        this.access = access;
        this.time = time;
        this.cursors = cursors;
        this.lifecycle = lifecycle;
        this.issuer = issuer;
    }

    public Page audit(EntryActor actor, UUID project, Integer requested, String cursor) {
        return read(actor, project, null, null, requested, cursor);
    }

    public Page history(
            EntryActor actor,
            UUID project,
            String type,
            UUID resource,
            Integer requested,
            String cursor) {
        if (type == null || !TYPES.contains(type) || resource == null) invalid();
        return read(actor, project, type, resource, requested, cursor);
    }

    private Page read(
            EntryActor actor,
            UUID project,
            String type,
            UUID resource,
            Integer requested,
            String token) {
        int limit = requested == null ? 20 : requested;
        if (limit < 1 || limit > 100) throw new ApiException(ApiErrorCode.VALIDATION_FAILED);
        return browser(
                actor,
                c -> {
                    boolean daily = dailyOnly(c, project, type, resource);
                    var binding =
                            new ProtectedCursor.Context(
                                    type == null
                                            ? "PROJECT_BUSINESS_AUDIT"
                                            : "PROJECT_RESOURCE_HISTORY",
                                    c.caller().id(),
                                    c.actor().login().loginId(),
                                    c.generation(),
                                    "PROJECT:" + project,
                                    (daily ? "DAILY:" : "")
                                            + (type == null ? "" : type + ":" + resource),
                                    "EVENT_TIME_ID_DESC",
                                    limit);
                    var page =
                            token == null ? cursors.first(binding) : cursors.read(binding, token);
                    boolean retired = mapper.retired(project);
                    Instant queriedAt = now();
                    var rows =
                            mapper.events(
                                    project,
                                    type,
                                    resource,
                                    daily,
                                    queriedAt,
                                    lastTime(page),
                                    page.lastId(),
                                    limit + 1);
                    Instant retainedUntil = null;
                    for (var row : rows) {
                        boolean deadlineApplies =
                                retired
                                        || row.action().equals("PROJECT_VISIBILITY_ATTEMPT")
                                        || row.reason() != null
                                        || row.previousVisibility() != null
                                        || row.resultingVisibility() != null
                                        || row.response() != null;
                        if (deadlineApplies
                                && queriedAt.isBefore(row.reasonUntil())
                                && (retainedUntil == null
                                        || row.reasonUntil().isBefore(retainedUntil)))
                            retainedUntil = row.reasonUntil();
                    }
                    if (retainedUntil != null) time.before(retainedUntil);
                    String next = null;
                    if (rows.size() > limit) {
                        rows = rows.subList(0, limit);
                        var last = rows.getLast();
                        next =
                                cursors.next(
                                        binding,
                                        page,
                                        last.occurredAt().toString(),
                                        last.eventId());
                    }
                    // Re-read logical deadlines after attribution work: physical retention is not a
                    // read gate.
                    var actors = new HashMap<UUID, Actor>();
                    for (var row : rows)
                        if (row.actorId() != null)
                            actors.computeIfAbsent(
                                    row.actorId(),
                                    id ->
                                            new Actor(
                                                    id,
                                                    lifecycle.attribution(id).isPresent()
                                                            ? "DELETED_USER"
                                                            : "USER"));
                    if (dailyOnly(c, project, type, resource) != daily)
                        throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                    Instant completed = now();
                    var result = new ArrayList<Event>(rows.size());
                    for (var row : rows) {
                        boolean expired =
                                row.reasonErased() || !completed.isBefore(row.reasonUntil());
                        if (expired
                                && (retired || row.action().equals("PROJECT_VISIBILITY_ATTEMPT")))
                            continue;
                        Consent consent =
                                !expired && row.response() != null
                                        ? new Consent(
                                                row.proposerId(),
                                                row.candidateId(),
                                                row.response(),
                                                row.respondedAt(),
                                                row.consentOwnerSetVersion())
                                        : null;
                        result.add(
                                new Event(
                                        row.eventId(),
                                        row.projectId(),
                                        row.actorId() == null
                                                ? new Actor(null, "SYSTEM")
                                                : actors.get(row.actorId()),
                                        row.action(),
                                        row.targetId(),
                                        row.outcome(),
                                        expired ? null : row.reason(),
                                        expired,
                                        row.occurredAt(),
                                        expired ? null : row.previousVisibility(),
                                        expired ? null : row.resultingVisibility(),
                                        consent));
                    }
                    return new Page(List.copyOf(result), next);
                });
    }

    private boolean dailyOnly(Context c, UUID project, String type, UUID resource) {
        var scope =
                projects.access(project, c.caller().id(), c.caller().member(), platform(c), now());
        if (scope == null) {
            if (!platform(c) || !mapper.retired(project)) missing();
            if (type != null
                    && !mapper.resource(project, type, resource, c.caller().id(), true, now()))
                missing();
            return false;
        }
        if (!scope.readable()) missing();
        boolean privileged = scope.owner() || platform(c);
        if (!privileged) {
            if (!scope.dailyManager()
                    || scope.suspended()
                    || scope.project().deletionExecuting()
                    || type != null
                            && !Set.of("PROFILE", "MEMBER_INVITATION", "MEMBERSHIP").contains(type))
                missing();
            if (scope.authorityUntil() != null) time.before(scope.authorityUntil());
        }
        if (type != null
                && !mapper.resource(project, type, resource, c.caller().id(), privileged, now()))
            missing();
        return !privileged;
    }

    private <T> T browser(EntryActor actor, Function<Context, T> work) {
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
                                    if (!issuer.equals(login.issuer())
                                            || !actor.subject().equals(login.subject()))
                                        throw new ApiException(
                                                ApiErrorCode.AUTHENTICATION_REQUIRED);
                                    if (entry.pinLoginEpoch(
                                                    login.loginId(),
                                                    login.processGeneration(),
                                                    observed.state().stateEpoch())
                                            != 1)
                                        throw new ApiException(ApiErrorCode.SESSION_EXPIRED);
                                    if (!entry.shareGate())
                                        throw new ApiException(
                                                ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
                                    var caller = facts.own(issuer, actor.subject());
                                    usable(caller);
                                    facts.shareProfiles(List.of(caller.id()));
                                    caller = facts.ownWithReadiness(issuer, actor.subject());
                                    usable(caller);
                                    org.las.log.authorization.PeopleAdmission.requireCaller(
                                            Boolean.TRUE.equals(caller.ready()));
                                    T result =
                                            work.apply(
                                                    new Context(
                                                            actor,
                                                            caller,
                                                            login.processGeneration()));
                                    var current = facts.own(issuer, actor.subject());
                                    usable(current);
                                    time.before(observed.validUntil());
                                    return result;
                                }));
    }

    private static boolean platform(Context c) {
        return c.caller().member() && c.caller().administrator();
    }

    private static Instant lastTime(ProtectedCursor.Page page) {
        try {
            return page.lastTime() == null ? null : Instant.parse(page.lastTime());
        } catch (DateTimeException failure) {
            invalid();
            return null;
        }
    }

    private Instant now() {
        return time.instant().truncatedTo(ChronoUnit.MICROS);
    }

    private static void usable(Facts caller) {
        if (caller == null || !caller.entered()) throw new ApiException(ApiErrorCode.ACCESS_DENIED);
        if (caller.terminal()) throw new ApiException(ApiErrorCode.SSO_ACCESS_DENIED);
        if (caller.suspended()) throw new ApiException(ApiErrorCode.PLATFORM_ACCESS_SUSPENDED);
    }

    private static void missing() {
        throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
    }

    private static void invalid() {
        throw new ApiException(ApiErrorCode.INVALID_REQUEST);
    }
}
