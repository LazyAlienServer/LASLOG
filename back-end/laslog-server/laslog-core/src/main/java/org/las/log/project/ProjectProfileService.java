package org.las.log.project;

import static org.las.log.api.ContentCommandChecks.hash;
import static org.las.log.project.ProjectProfileAccess.platform;

import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import org.las.log.api.*;
import org.las.log.platform.PlatformJournal;
import org.las.log.platform.PlatformMutation;
import org.las.log.platform.entry.BrowserLoginAuthority;
import org.las.log.platform.entry.EntryActor;
import org.las.log.project.ProjectProfileAccess.Context;
import org.las.log.server.ServerText;
import org.las.log.time.TimeAuthority;

/** Current-audience plain-text profiles and atomic first-owner creation. */
public final class ProjectProfileService {
    public record Profile(
            UUID projectId,
            String name,
            @com.fasterxml.jackson.annotation.JsonInclude(
                            com.fasterxml.jackson.annotation.JsonInclude.Include.ALWAYS)
                    String summary,
            String revision,
            @com.fasterxml.jackson.annotation.JsonInclude(
                            com.fasterxml.jackson.annotation.JsonInclude.Include.ALWAYS)
                    String projectType,
            @com.fasterxml.jackson.annotation.JsonInclude(
                            com.fasterxml.jackson.annotation.JsonInclude.Include.ALWAYS)
                    String businessStatus) {}

    public record AffectedTerm(
            Instant startsAt,
            @com.fasterxml.jackson.annotation.JsonInclude(
                            com.fasterxml.jackson.annotation.JsonInclude.Include.ALWAYS)
                    Instant expiresAt,
            boolean locallyEligible) {}

    public record ClassificationPreview(
            UUID projectId,
            String managementVersion,
            String ownerSetVersion,
            String impact,
            List<AffectedTerm> affectedTerms) {}

    private record Impact(String digest, List<ProjectProfileMapper.Term> terms) {}

    static final Set<String> TYPES = Set.of("LONG_TERM", "ENGINEERING");
    static final Set<String> STATUSES = Set.of("PREPARING", "IN_PROGRESS", "PAUSED", "COMPLETED");

    public record Guard(long managementVersion, long ownerSetVersion, boolean confirmed) {}

    private final ProjectProfileMapper profiles;
    private final ProjectMembershipMapper members;
    private final ProjectMapper projects;
    private final PlatformMutation entry;
    private final ProjectProfileAccess callerAccess;
    private final TimeAuthority time;
    private final String issuer;
    private final ProjectActivityEvents activity;
    private final ProjectCompletions completions;

    public ProjectProfileService(
            ProjectProfileMapper profiles,
            ProjectMembershipMapper members,
            ProjectMapper projects,
            PlatformMutation entry,
            ProjectProfileAccess callerAccess,
            TimeAuthority time,
            String issuer,
            ProjectActivityEvents activity,
            ProjectCompletions completions) {
        this.profiles = profiles;
        this.members = members;
        this.projects = projects;
        this.entry = entry;
        this.callerAccess = callerAccess;
        this.time = time;
        this.issuer = issuer;
        this.activity = activity;
        this.completions = completions;
    }

    public Profile profile(EntryActor actor, UUID project) {
        return callerAccess.review(
                actor,
                (c, qualified) -> {
                var scope =
                        projects.access(
                                project,
                                c.caller().id(),
                                c.caller().member(),
                                false,
                                now());
                if ((scope == null || !scope.readable()) && platform(c))
                    BrowserLoginAuthority.requireQualification(qualified);
                var row =
                        callerAccess.readable(c, project, qualified && platform(c))
                                .project();
                var value =
                        new Profile(
                                row.projectId(),
                                row.name(),
                                row.summary(),
                                Long.toString(row.managementVersion()),
                                row.projectType(),
                                row.businessStatus());
                callerAccess.readable(c, project, qualified && platform(c));
                return value;
                });
    }

    public ProjectMembershipService.Receipt create(
            EntryActor actor,
            String name,
            String summary,
            boolean confirmed,
            String key,
            String request) {
        return create(actor, name, summary, null, null, confirmed, key, request);
    }

    public ProjectMembershipService.Receipt create(
            EntryActor actor,
            String name,
            String summary,
            String type,
            String status,
            boolean confirmed,
            String key,
            String request) {
        validKey(key, confirmed);
        if (type != null || status != null) {
            validateState(type, status);
            if (!status.equals("PREPARING") && !status.equals("IN_PROGRESS")) invalid();
        }
        String canonicalName = name(name),
                canonicalSummary = ServerText.text(summary, 500, false, true);
        String fingerprint =
                type == null
                        ? hash("PROJECT_CREATE", canonicalName, canonicalSummary, confirmed)
                        : hash(
                                "PROJECT_CREATE",
                                canonicalName,
                                canonicalSummary,
                                confirmed,
                                type,
                                status);
        return callerAccess.write(
                actor,
                false,
                c -> {
                    var prior = replay(c, key, fingerprint);
                    if (prior != null) return prior;
                    creation(c);
                    Instant at = now();
                    UUID project = BusinessIds.at(at);
                    require(
                            profiles.create(
                                    project, canonicalName, canonicalSummary, type, status, at));
                    require(members.join(BusinessIds.at(at), project, c.caller().id(), at));
                    require(profiles.firstOwner(project, c.caller().id(), at));
                    if (type == null) record(c, project, "PROJECT_CREATED", null, request, at);
                    else
                        recordState(
                                c,
                                project,
                                "PROJECT_CREATED",
                                null,
                                type,
                                null,
                                status,
                                null,
                                null,
                                null,
                                null,
                                "CHANGE_CONFIRMED",
                                request,
                                at);
                    creation(c);
                    return store(c, project, "PROJECT_CREATED", 0, 0, key, fingerprint, at);
                });
    }

    public ClassificationPreview classificationPreview(EntryActor actor, UUID project) {
        return callerAccess.qualifiedRead(
                actor,
                c -> {
                var row = callerAccess.stateScope(c, project, true).project();
                if (row.projectType() != null) conflict();
                var impact = impact(row);
                return new ClassificationPreview(
                        project,
                        Long.toString(row.managementVersion()),
                        Long.toString(row.ownerSetVersion()),
                        impact.digest(),
                        impact.terms().stream()
                                .map(
                                        term ->
                                                new AffectedTerm(
                                                        term.startsAt(),
                                                        term.expiresAt(),
                                                        term.locallyEligible()))
                                .toList());
                });
    }

    public ProjectMembershipService.Receipt classify(
            EntryActor actor,
            UUID project,
            String type,
            String status,
            String impact,
            boolean acknowledged,
            Guard guard,
            String match,
            String key,
            String request) {
        validateState(type, status);
        if (impact == null || !impact.matches("[0-9a-f]{64}")) invalid();
        return changeState(
                actor,
                project,
                type,
                status,
                null,
                null,
                impact,
                acknowledged,
                guard,
                match,
                key,
                request);
    }

    public ProjectMembershipService.Receipt changeBusinessStatus(
            EntryActor actor,
            UUID project,
            String status,
            String note,
            ProjectCompletions.Input completion,
            Guard guard,
            String match,
            String key,
            String request) {
        if (status == null || !STATUSES.contains(status)) invalid();
        String normalizedNote = ServerText.text(note, 512, false, true);
        if ((normalizedNote != null || completion != null) && !status.equals("COMPLETED")
                || note != null && completion != null) invalid();
        return changeState(
                actor,
                project,
                null,
                status,
                normalizedNote,
                completion,
                null,
                false,
                guard,
                match,
                key,
                request);
    }

    private ProjectMembershipService.Receipt changeState(
            EntryActor actor,
            UUID project,
            String type,
            String status,
            String note,
            ProjectCompletions.Input completion,
            String checkedImpact,
            boolean acknowledged,
            Guard guard,
            String match,
            String key,
            String request) {
        validate(guard, key);
        boolean classification = type != null;
        String action = classification ? "PROJECT_CLASSIFIED" : "PROJECT_BUSINESS_STATUS_CHANGED";
        String legacyFingerprint =
                hash(
                        action,
                        project,
                        type,
                        status,
                        note,
                        checkedImpact,
                        acknowledged,
                        guard.managementVersion(),
                        guard.ownerSetVersion(),
                        guard.confirmed(),
                        match);
        String fingerprint =
                completion == null
                        ? legacyFingerprint
                        : hash(
                                "PROJECT_COMPLETION_V102",
                                legacyFingerprint,
                                completion.summaryMarkdown(),
                                completion.attemptId());
        return callerAccess.write(
                actor,
                true,
                c -> {
                    var prior = replay(c, key, fingerprint);
                    var locked = members.lock(project);
                    if (locked == null) missing();
                    var row = callerAccess.stateScope(c, project, classification).project();
                    if (prior != null) return prior;
                    versions(locked, guard, match);
                    Impact impact = null;
                    String decision = "CHANGE_CONFIRMED";
                    if (classification) {
                        if (row.projectType() != null) conflict();
                        impact = impact(row);
                        if (!impact.digest().equals(checkedImpact))
                            throw new ApiException(ApiErrorCode.PRECONDITION_FAILED);
                        if (!impact.terms().isEmpty() && !acknowledged) invalid();
                        decision =
                                acknowledged
                                        ? "ADMIN_STATUS_IMPACT_ACKNOWLEDGED"
                                        : "NO_ADMIN_STATUS_IMPACT";
                    } else if (row.businessStatus().equals(status)
                            || (row.businessStatus().equals("COMPLETED")
                                    && !status.equals("IN_PROGRESS"))) {
                        conflict();
                    }
                    Instant at = now();
                    require(
                            profiles.businessState(
                                    project,
                                    type,
                                    row.businessStatus(),
                                    status,
                                    locked.managementVersion(),
                                    at));
                    boolean notified =
                            recordState(
                                    c,
                                    project,
                                    action,
                                    note,
                                    type,
                                    row.businessStatus(),
                                    status,
                                    checkedImpact,
                                    classification ? acknowledged : null,
                                    completion,
                                    guard,
                                    decision,
                                    request,
                                    at);
                    callerAccess.stateScope(c, project, classification);
                    if (impact != null
                            && !impact.terms().equals(profiles.affectedTerms(project, now())))
                        throw new ApiException(ApiErrorCode.PRECONDITION_FAILED);
                    return store(
                            c,
                            project,
                            action,
                            locked.managementVersion() + 1,
                            locked.ownerSetVersion(),
                            key,
                            fingerprint,
                            at,
                            notified);
                });
    }

    private Impact impact(ProjectMapper.Row row) {
        var terms = profiles.affectedTerms(row.projectId(), now());
        Instant earliest = null;
        for (var term : terms)
            if (term.expiresAt() != null
                    && (earliest == null || term.expiresAt().isBefore(earliest)))
                earliest = term.expiresAt();
        if (earliest != null) time.before(earliest);
        return new Impact(
                hash(
                        "PROJECT_CLASSIFICATION_IMPACT",
                        row.projectId(),
                        row.managementVersion(),
                        row.ownerSetVersion(),
                        terms),
                terms);
    }

    private static void validateState(String type, String status) {
        if (type == null || status == null || !TYPES.contains(type) || !STATUSES.contains(status))
            invalid();
    }

    public ProjectMembershipService.Receipt update(
            EntryActor actor,
            UUID project,
            String name,
            String summary,
            Guard guard,
            String match,
            String key,
            String request) {
        return change(actor, project, name, summary, null, null, guard, match, key, request);
    }

    public ProjectMembershipService.Receipt intervene(
            EntryActor actor,
            UUID project,
            String name,
            String summary,
            String context,
            String reason,
            Guard guard,
            String match,
            String key,
            String request) {
        return change(
                actor,
                project,
                name,
                summary,
                context,
                ProjectAuthority.interventionReason(context, reason),
                guard,
                match,
                key,
                request);
    }

    private ProjectMembershipService.Receipt change(
            EntryActor actor,
            UUID project,
            String name,
            String summary,
            String context,
            String reason,
            Guard guard,
            String match,
            String key,
            String request) {
        validate(guard, key);
        String canonicalName = name(name),
                canonicalSummary = ServerText.text(summary, 500, false, true);
        String fingerprint =
                hash(
                        context == null ? "PROJECT_PROFILE_UPDATE" : "PROJECT_PROFILE_INTERVENTION",
                        project,
                        canonicalName,
                        canonicalSummary,
                        guard.managementVersion(),
                        guard.ownerSetVersion(),
                        guard.confirmed(),
                        match,
                        context,
                        reason);
        return callerAccess.write(
                actor,
                context != null,
                c -> {
                    var prior = replay(c, key, fingerprint);
                    if (prior != null) return prior;
                    if (context != null && !platform(c))
                        throw new ApiException(ApiErrorCode.ACCESS_DENIED);
                    var locked = members.lock(project);
                    if (locked == null) missing();
                    var scope = manager(c, project, context != null);
                    versions(locked, guard, match);
                    mutable(scope);
                    Instant at = now();
                    require(
                            profiles.update(
                                    project,
                                    canonicalName,
                                    canonicalSummary,
                                    locked.managementVersion(),
                                    at));
                    record(
                            c,
                            project,
                            "PROJECT_PROFILE_CHANGED",
                            context == null ? null : context + ": " + reason,
                            request,
                            at);
                    mutable(manager(c, project, context != null));
                    return store(
                            c,
                            project,
                            "PROJECT_PROFILE_CHANGED",
                            locked.managementVersion() + 1,
                            locked.ownerSetVersion(),
                            key,
                            fingerprint,
                            at);
                });
    }

    private ProjectMapper.Access manager(Context c, UUID project, boolean intervention) {
        var scope = callerAccess.readable(c, project, intervention);
        if (!intervention && !scope.profileUpdate()) missing();
        return scope;
    }

    private void mutable(ProjectMapper.Access scope) {
        if (!scope.project().lifecycle().equals("ACTIVE")
                || scope.suspended()
                || members.executing(scope.project().projectId()))
            throw new ApiException(ApiErrorCode.PROJECT_READ_ONLY);
        callerAccess.deadline(scope);
    }

    private void creation(Context c) {
        if (!c.caller().member()) throw new ApiException(ApiErrorCode.ACCESS_DENIED);
        var restriction = profiles.restriction(c.caller().id());
        if (restriction != null
                && restriction.imposed()
                && (restriction.until() == null || now().isBefore(restriction.until())))
            throw new ApiException(ApiErrorCode.PROJECT_CREATION_SUSPENDED);
    }

    private void record(
            Context c, UUID project, String action, String reason, String request, Instant at) {
        UUID event = BusinessIds.at(at);
        Instant until = retain(at);
        require(
                members.change(
                        event, project, c.caller().id(), action, project, reason, at, until));
        publish(
                c,
                project,
                action,
                reason == null ? "CHANGE_CONFIRMED" : "PLATFORM_INTERVENTION",
                event,
                request,
                at,
                until);
    }

    private boolean recordState(
            Context c,
            UUID project,
            String action,
            String note,
            String type,
            String previous,
            String status,
            String impact,
            Boolean acknowledged,
            ProjectCompletions.Input completion,
            Guard guard,
            String decision,
            String request,
            Instant at) {
        UUID event = BusinessIds.at(at);
        Instant until = retain(at);
        require(
                profiles.stateAudit(
                        new ProjectProfileMapper.StateAudit(
                                event,
                                project,
                                c.caller().id(),
                                action,
                                note,
                                type,
                                previous,
                                status,
                                impact,
                                acknowledged,
                                at,
                                until)));
        if (type != null) {
            publish(c, project, action, decision, event, request, at, until);
            return true;
        }
        UUID completionId = null;
        if (status.equals("COMPLETED"))
            completionId = completions.append(c.caller(), project, completion, guard, event, at);
        else if ("COMPLETED".equals(previous)) completions.reopen(project, at);
        audit(c, project, action, decision, event, request, at, until);
        return activity.projectState(c.actor(), project, previous, status, event, completionId, at);
    }

    private void publish(
            Context c,
            UUID project,
            String action,
            String decision,
            UUID event,
            String request,
            Instant at,
            Instant until) {
        audit(c, project, action, decision, event, request, at, until);
        for (UUID recipient : new TreeSet<>(members.owners(project)))
            require(entry.publish(event, recipient, action, at));
    }

    private void audit(
            Context c,
            UUID project,
            String action,
            String decision,
            UUID event,
            String request,
            Instant at,
            Instant until) {
        require(
                entry.audit(
                        new PlatformJournal.Audit(
                                event,
                                issuer,
                                c.actor().subject(),
                                action,
                                project,
                                "SUCCEEDED",
                                decision,
                                null,
                                null,
                                request,
                                at,
                                until)));
    }

    private ProjectMembershipService.Receipt store(
            Context c,
            UUID project,
            String action,
            long version,
            long owners,
            String key,
            String fingerprint,
            Instant at) {
        return store(c, project, action, version, owners, key, fingerprint, at, true);
    }

    private ProjectMembershipService.Receipt store(
            Context c,
            UUID project,
            String action,
            long version,
            long owners,
            String key,
            String fingerprint,
            Instant at,
            boolean notified) {
        var row =
                new ProjectMembershipMapper.Operation(
                        BusinessIds.at(at),
                        c.caller().id(),
                        project,
                        project,
                        action,
                        "SUCCEEDED",
                        version,
                        owners,
                        at,
                        retain(at));
        require(members.operationInsert(row));
        if (!notified) require(members.recordOperationNotification(row.operationId(), false));
        require(members.keyInsert(c.caller().id(), key, row.operationId(), fingerprint, at));
        return receipt(row, false, notified);
    }

    private ProjectMembershipService.Receipt replay(Context c, String key, String fingerprint) {
        if (!members.keyLock(c.caller().id(), key)) unavailable();
        var saved = members.key(c.caller().id(), key);
        if (saved == null) return null;
        if (saved.fingerprint() == null
                || !now().isBefore(saved.expiresAt())
                || !saved.fingerprint().equals(fingerprint))
            throw new ApiException(ApiErrorCode.IDEMPOTENCY_CONFLICT);
        time.before(saved.expiresAt());
        var row = members.operation(saved.operationId(), c.caller().id());
        if (row == null || !now().isBefore(row.retainUntil())) missing();
        time.before(row.retainUntil());
        return receipt(row, true, members.operationNotificationRecorded(row.operationId()));
    }

    private static ProjectMembershipService.Receipt receipt(
            ProjectMembershipMapper.Operation row, boolean repeated, boolean notified) {
        return new ProjectMembershipService.Receipt(
                row.operationId(),
                row.projectId(),
                row.action(),
                row.targetId(),
                row.outcome(),
                row.acceptedAt(),
                repeated,
                notified ? "INTENT_RECORDED" : "NOT_REQUIRED");
    }

    private static String name(String value) {
        if (value != null && value.codePoints().anyMatch(cp -> cp == 0x2028 || cp == 0x2029))
            invalid();
        String canonical = ServerText.text(value, 64, true, false);
        if (canonical
                .codePoints()
                .allMatch(cp -> Character.isWhitespace(cp) || Character.isSpaceChar(cp))) invalid();
        return canonical;
    }

    static void versions(ProjectMapper.Row row, Guard guard, String match) {
        new ResourceVersion(row.managementVersion()).requireIfMatch(match);
        if (row.managementVersion() != guard.managementVersion()
                || row.ownerSetVersion() != guard.ownerSetVersion())
            throw new ApiException(ApiErrorCode.PRECONDITION_FAILED);
    }

    static void validate(Guard guard, String key) {
        if (guard == null || guard.managementVersion() < 0 || guard.ownerSetVersion() < 0)
            invalid();
        validKey(key, guard.confirmed());
    }

    private static void validKey(String key, boolean confirmed) {
        if (!confirmed) invalid();
        ContentCommandChecks.validKey(key);
    }
    private Instant now() {
        return time.instant().truncatedTo(ChronoUnit.MICROS);
    }

    private static Instant retain(Instant at) {
        return at.atOffset(ZoneOffset.UTC).plusYears(2).toInstant();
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

    private static void invalid() {
        throw new ApiException(ApiErrorCode.INVALID_REQUEST);
    }
}
