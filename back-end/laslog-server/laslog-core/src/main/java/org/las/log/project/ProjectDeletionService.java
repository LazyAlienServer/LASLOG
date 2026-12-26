package org.las.log.project;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.*;
import org.las.log.api.*;
import org.las.log.authorization.AuthorizationSubjects;
import org.las.log.authorization.AuthorizationSubjects.Facts;
import org.las.log.identity.access.*;
import org.las.log.identity.session.*;
import org.las.log.platform.PlatformJournal;
import org.las.log.platform.PlatformMutation;
import org.las.log.platform.entry.EntryActor;
import org.las.log.server.ServerText;
import org.las.log.time.TimeAuthority;

/** Thirty-day project deletion is independent of archive and ordinary modification. */
public final class ProjectDeletionService {
    public record Guard(long managementVersion, long ownerSetVersion, boolean confirmed) {}

    public record Deletion(
            UUID requestId,
            Instant requestedAt,
            Instant dueAt,
            String state,
            String revision,
            Instant irreversibleAt) {}

    public record Detail(
            UUID projectId, String managementVersion, String ownerSetVersion, Deletion deletion) {}

    public record Receipt(
            UUID operationId,
            UUID projectId,
            String action,
            UUID targetId,
            String outcome,
            Instant acceptedAt,
            boolean repeated,
            String notificationStatus) {}

    private record Context(EntryActor actor, Facts caller) {}

    private final ProjectDeletionMapper deletions;
    private final ProjectMembershipMapper members;
    private final ProjectMapper projects;
    private final PlatformMutation entry;
    private final AuthorizationSubjects facts;
    private final SessionTokenCustody sessions;
    private final PasswordEvidenceCustody passwords;
    private final SsoAccessObservationService access;
    private final TimeAuthority time;
    private final String issuer;

    public ProjectDeletionService(
            ProjectDeletionMapper deletions,
            ProjectMembershipMapper members,
            ProjectMapper projects,
            PlatformMutation entry,
            AuthorizationSubjects facts,
            SessionTokenCustody sessions,
            PasswordEvidenceCustody passwords,
            SsoAccessObservationService access,
            TimeAuthority time,
            String issuer) {
        this.deletions = deletions;
        this.members = members;
        this.projects = projects;
        this.entry = entry;
        this.facts = facts;
        this.sessions = sessions;
        this.passwords = passwords;
        this.access = access;
        this.time = time;
        this.issuer = issuer;
    }

    public Detail detail(EntryActor actor, UUID project) {
        return browser(
                actor,
                false,
                c -> {
                    var scope = audience(c, project, false);
                    var request = deletions.latest(project);
                    return new Detail(
                            project,
                            Long.toString(scope.project().managementVersion()),
                            Long.toString(scope.project().ownerSetVersion()),
                            request == null
                                    ? null
                                    : new Deletion(
                                            request.requestId(),
                                            request.requestedAt(),
                                            request.dueAt(),
                                            request.state(),
                                            Long.toString(request.revision()),
                                            request.irreversibleAt()));
                });
    }

    public OperationImpact requestImpact(EntryActor actor, UUID project, boolean intervention) {
        return browser(
                actor,
                false,
                c -> {
                    if (intervention && !platform(c)) missing();
                    var row = locked(project);
                    var scope = audience(c, project, !intervention);
                    requireRequestAvailable(project);
                    var at = now();
                    return new OperationImpact(
                                    intervention ? "PROJECT_DELETE_INTERVENTION" : "PROJECT_DELETE",
                                    project,
                                    project,
                                    List.of(
                                            Long.toString(row.managementVersion()),
                                            Long.toString(row.ownerSetVersion())),
                                    OperationImpact.deadline(at, scope.authorityUntil()),
                                    List.of(
                                            OperationImpact.change("START_30_DAY_WAIT"),
                                            OperationImpact.change(
                                                    "PROJECT_DELETE_OWNED_RECORDS_AT_EXECUTION"),
                                            OperationImpact.preserved(
                                                    "PROJECT_DELETE_RETAINS_INDEPENDENT_RECORDS"),
                                            OperationImpact.unknown("DELETION_CHILD_TOTALS")))
                            .current(now());
                });
    }

    public ProjectTombstone tombstone(EntryActor actor, UUID project) {
        return browser(
                actor,
                false,
                c -> {
                    if (!platform(c)) missing();
                    var row = deletions.tombstone(project);
                    if (row == null) missing();
                    return row;
                });
    }

    public Receipt request(
            EntryActor actor,
            UUID project,
            Guard guard,
            String expected,
            String key,
            String requestId) {
        validate(guard, key);
        return browser(
                actor,
                true,
                c ->
                        command(
                                c,
                                project,
                                key,
                                hash("REQUEST", project, guard, expected),
                                true,
                                () -> {
                                    var row = locked(project);
                                    audience(c, project, true);
                                    versions(row, guard, expected);
                                    requireRequestAvailable(project);
                                    Instant at = now();
                                    UUID id = BusinessIds.at(at);
                                    require(
                                            deletions.insert(
                                                    new ProjectDeletionMapper.Request(
                                                            id,
                                                            project,
                                                            c.caller().id(),
                                                            at,
                                                            at.plusSeconds(30 * 86400L),
                                                            "WAITING",
                                                            0,
                                                            null,
                                                            null,
                                                            null)));
                                    require(members.advance(project, at));
                                    return record(
                                            c,
                                            project,
                                            "PROJECT_DELETION_REQUEST",
                                            id,
                                            "WAITING",
                                            null,
                                            requestId,
                                            at);
                                }));
    }

    public Receipt cancel(
            EntryActor actor,
            UUID project,
            UUID request,
            long revision,
            Guard guard,
            String expected,
            String key,
            String requestId) {
        validate(guard, key);
        if (request == null || revision < 0) invalid();
        return browser(
                actor,
                true,
                c ->
                        command(
                                c,
                                project,
                                key,
                                hash("CANCEL", project, request, revision, guard, expected),
                                false,
                                () -> {
                                    var row = locked(project);
                                    audience(c, project, true);
                                    versions(row, guard, expected);
                                    var current = current(project, request, revision);
                                    if (!Set.of("WAITING", "HELD").contains(current.state()))
                                        conflict();
                                    Instant at = now();
                                    require(deletions.state(request, current.state(), "CANCELLED"));
                                    require(members.advance(project, at));
                                    return record(
                                            c,
                                            project,
                                            "PROJECT_DELETION_CANCEL",
                                            request,
                                            "CANCELLED",
                                            null,
                                            requestId,
                                            at);
                                }));
    }

    public Receipt requestIntervention(
            EntryActor actor,
            UUID project,
            String context,
            String reason,
            Guard guard,
            String expected,
            String key,
            String requestId) {
        validate(guard, key);
        String text = intervention(context, reason);
        return browser(
                actor,
                true,
                c -> {
                    if (!platform(c)) throw new ApiException(ApiErrorCode.ACCESS_DENIED);
                    return command(
                            c,
                            project,
                            key,
                            hash("INTERVENTION_REQUEST", project, context, text, guard, expected),
                            true,
                            () -> {
                                var row = locked(project);
                                audience(c, project, false);
                                versions(row, guard, expected);
                                requireRequestAvailable(project);
                                Instant at = now();
                                UUID id = BusinessIds.at(at);
                                require(
                                        deletions.insert(
                                                new ProjectDeletionMapper.Request(
                                                        id,
                                                        project,
                                                        c.caller().id(),
                                                        at,
                                                        at.plusSeconds(30 * 86400L),
                                                        "WAITING",
                                                        0,
                                                        null,
                                                        null,
                                                        null)));
                                require(members.advance(project, at));
                                return record(
                                        c,
                                        project,
                                        "PROJECT_DELETION_REQUEST",
                                        id,
                                        "WAITING",
                                        context + ": " + text,
                                        requestId,
                                        at);
                            });
                });
    }

    public Receipt cancelIntervention(
            EntryActor actor,
            UUID project,
            UUID request,
            long revision,
            String context,
            String reason,
            Guard guard,
            String expected,
            String key,
            String requestId) {
        validate(guard, key);
        if (request == null || revision < 0) invalid();
        String text = intervention(context, reason);
        return browser(
                actor,
                true,
                c -> {
                    if (!platform(c)) throw new ApiException(ApiErrorCode.ACCESS_DENIED);
                    return command(
                            c,
                            project,
                            key,
                            hash(
                                    "INTERVENTION_CANCEL",
                                    project,
                                    request,
                                    revision,
                                    context,
                                    text,
                                    guard,
                                    expected),
                            false,
                            () -> {
                                var row = locked(project);
                                audience(c, project, false);
                                versions(row, guard, expected);
                                var current = current(project, request, revision);
                                if (!Set.of("WAITING", "HELD").contains(current.state()))
                                    conflict();
                                Instant at = now();
                                require(deletions.state(request, current.state(), "CANCELLED"));
                                require(members.advance(project, at));
                                return record(
                                        c,
                                        project,
                                        "PROJECT_DELETION_CANCEL",
                                        request,
                                        "CANCELLED",
                                        context + ": " + text,
                                        requestId,
                                        at);
                            });
                });
    }

    private static String intervention(String context, String reason) {
        if (context == null
                || !Set.of(
                                "VIOLATION",
                                "SECURITY_EVENT",
                                "OWNER_UNAVAILABLE",
                                "DISPUTE",
                                "OWNER_REQUEST")
                        .contains(context)) invalid();
        return ServerText.text(reason, 512, true, false);
    }

    public Receipt hold(
            EntryActor actor,
            UUID project,
            UUID request,
            long revision,
            boolean hold,
            String context,
            String reason,
            Guard guard,
            String expected,
            String key,
            String requestId) {
        validate(guard, key);
        if (request == null
                || revision < 0
                || context == null
                || !Set.of(
                                "VIOLATION",
                                "SECURITY_EVENT",
                                "OWNER_UNAVAILABLE",
                                "DISPUTE",
                                "OWNER_REQUEST")
                        .contains(context)) invalid();
        String text = ServerText.text(reason, 512, true, false);
        return browser(
                actor,
                true,
                c ->
                        command(
                                c,
                                project,
                                key,
                                hash(
                                        "HOLD", project, request, revision, hold, context, text,
                                        guard, expected),
                                false,
                                () -> {
                                    if (!platform(c))
                                        throw new ApiException(ApiErrorCode.ACCESS_DENIED);
                                    var row = locked(project);
                                    audience(c, project, false);
                                    versions(row, guard, expected);
                                    var current = current(project, request, revision);
                                    String from = hold ? "WAITING" : "HELD",
                                            to = hold ? "HELD" : "WAITING";
                                    if (!current.state().equals(from)) conflict();
                                    Instant at = now();
                                    require(deletions.state(request, from, to));
                                    require(members.advance(project, at));
                                    return record(
                                            c,
                                            project,
                                            hold
                                                    ? "PROJECT_DELETION_HOLD"
                                                    : "PROJECT_DELETION_UNHOLD",
                                            request,
                                            to,
                                            context + ": " + text,
                                            requestId,
                                            at);
                                }));
    }

    private ProjectDeletionMapper.Request current(UUID project, UUID request, long revision) {
        var current = deletions.latest(project);
        if (current == null || !current.requestId().equals(request)) missing();
        if (current.revision() != revision) stale();
        return current;
    }

    private Receipt command(
            Context c,
            UUID project,
            String key,
            String fingerprint,
            boolean recent,
            Supplier<Receipt> mutation) {
        if (!members.keyLock(c.caller().id(), key)) unavailable();
        var stored = members.key(c.caller().id(), key);
        if (stored != null) {
            if (stored.fingerprint() == null
                    || !now().isBefore(stored.expiresAt())
                    || !fingerprint.equals(stored.fingerprint())) keyConflict();
            var original = members.operation(stored.operationId(), c.caller().id());
            if (original == null
                    || !project.equals(original.projectId())
                    || !now().isBefore(original.retainUntil())) keyConflict();
            time.before(stored.expiresAt());
            return receipt(original, true);
        }
        Receipt result;
        if (recent) {
            try {
                result = passwords.withRecent(c.actor().login(), mutation);
            } catch (SecurityStateException required) {
                throw new ApiException(ApiErrorCode.RECENT_AUTHENTICATION_REQUIRED);
            }
        } else result = mutation.get();
        require(
                members.keyInsert(
                        c.caller().id(),
                        key,
                        result.operationId(),
                        fingerprint,
                        result.acceptedAt()));
        return result;
    }

    private Receipt record(
            Context c,
            UUID project,
            String action,
            UUID target,
            String outcome,
            String reason,
            String requestId,
            Instant at) {
        var row = members.lock(project);
        if (row == null) unavailable();
        UUID operation = BusinessIds.at(at), event = BusinessIds.at(at);
        Instant until = at.atOffset(ZoneOffset.UTC).plusYears(2).toInstant();
        require(members.change(event, project, c.caller().id(), action, target, reason, at, until));
        require(
                entry.audit(
                        new PlatformJournal.Audit(
                                event,
                                issuer,
                                c.actor().subject(),
                                action,
                                project,
                                "SUCCEEDED",
                                reason == null
                                        ? "PROJECT_DELETION_CONFIRMED"
                                        : "PLATFORM_INTERVENTION",
                                null,
                                null,
                                requestId,
                                at,
                                until)));
        for (UUID recipient : members.owners(project))
            require(entry.publish(event, recipient, action, at));
        var operationRow =
                new ProjectMembershipMapper.Operation(
                        operation,
                        c.caller().id(),
                        project,
                        target,
                        action,
                        outcome,
                        row.managementVersion(),
                        row.ownerSetVersion(),
                        at,
                        until);
        require(members.operationInsert(operationRow));
        return receipt(operationRow, false);
    }

    private static Receipt receipt(ProjectMembershipMapper.Operation row, boolean repeated) {
        return new Receipt(
                row.operationId(),
                row.projectId(),
                row.action(),
                row.targetId(),
                row.outcome(),
                row.acceptedAt(),
                repeated,
                "INTENT_RECORDED");
    }

    private void requireRequestAvailable(UUID project) {
        var prior = deletions.latest(project);
        if (prior != null && !prior.state().equals("CANCELLED")) conflict();
    }

    private ProjectMapper.Row locked(UUID project) {
        var row = members.lock(project);
        if (row == null) missing();
        if (members.executing(project)) throw new ApiException(ApiErrorCode.PROJECT_READ_ONLY);
        return row;
    }

    private ProjectMapper.Access audience(Context c, UUID project, boolean owner) {
        var scope =
                projects.access(project, c.caller().id(), c.caller().member(), platform(c), now());
        if (scope == null || !scope.readable() || (!scope.owner() && (owner || !platform(c))))
            missing();
        if (scope.authorityUntil() != null) time.before(scope.authorityUntil());
        return scope;
    }

    private static boolean platform(Context c) {
        return c.caller().member() && c.caller().administrator();
    }

    private static void versions(ProjectMapper.Row row, Guard guard, String expected) {
        new ResourceVersion(row.managementVersion()).requireIfMatch(expected);
        if (row.managementVersion() != guard.managementVersion()
                || row.ownerSetVersion() != guard.ownerSetVersion()) stale();
    }

    private <T> T browser(EntryActor actor, boolean write, Function<Context, T> work) {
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
                                    if (!(write ? entry.exclusiveGate() : entry.shareGate()))
                                        unavailable();
                                    var caller = facts.own(issuer, actor.subject());
                                    usable(caller);
                                    facts.shareProfiles(List.of(caller.id()));
                                    caller = facts.ownWithReadiness(issuer, actor.subject());
                                    usable(caller);
                                    org.las.log.authorization.PeopleAdmission.requireCaller(
                                            Boolean.TRUE.equals(caller.ready()));
                                    T result = work.apply(new Context(actor, caller));
                                    var current = facts.own(issuer, actor.subject());
                                    usable(current);
                                    time.before(observed.validUntil());
                                    return result;
                                }));
    }

    private static void usable(Facts caller) {
        if (caller == null || !caller.entered()) throw new ApiException(ApiErrorCode.ACCESS_DENIED);
        if (caller.terminal()) throw new ApiException(ApiErrorCode.SSO_ACCESS_DENIED);
        if (caller.suspended()) throw new ApiException(ApiErrorCode.PLATFORM_ACCESS_SUSPENDED);
    }

    private static void validate(Guard guard, String key) {
        if (key == null) throw new ApiException(ApiErrorCode.PRECONDITION_REQUIRED);
        if (guard == null
                || guard.managementVersion() < 0
                || guard.ownerSetVersion() < 0
                || !guard.confirmed()
                || !key.matches("[A-Za-z0-9._:-]{8,128}")) invalid();
    }

    private static String hash(Object... fields) {
        var text = new StringBuilder();
        for (Object value : fields) {
            String field = String.valueOf(value);
            text.append(field.length()).append(':').append(field);
        }
        try {
            return HexFormat.of()
                    .formatHex(
                            MessageDigest.getInstance("SHA-256")
                                    .digest(text.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private Instant now() {
        return time.instant().truncatedTo(ChronoUnit.MICROS);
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

    private static void conflict() {
        throw new ApiException(ApiErrorCode.STATE_CONFLICT);
    }

    private static void stale() {
        throw new ApiException(ApiErrorCode.PRECONDITION_FAILED);
    }

    private static void keyConflict() {
        throw new ApiException(ApiErrorCode.IDEMPOTENCY_CONFLICT);
    }

    private static void unavailable() {
        throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }
}
