package org.las.log.project;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Function;
import org.las.log.api.*;
import org.las.log.authorization.AuthorizationSubjects;
import org.las.log.authorization.AuthorizationSubjects.Facts;
import org.las.log.identity.access.*;
import org.las.log.identity.session.*;
import org.las.log.platform.PlatformJournal;
import org.las.log.platform.PlatformMutation;
import org.las.log.platform.entry.BrowserLoginAuthority;
import org.las.log.platform.entry.EntryActor;
import org.las.log.reference.ReferenceKey;
import org.las.log.reference.ReferenceProjection;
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

    private record Context(EntryActor actor, Facts caller, Instant deadline) {}

    private static final Set<String> INTERVENTIONS =
            Set.of("VIOLATION", "SECURITY_EVENT", "OWNER_UNAVAILABLE", "DISPUTE", "OWNER_REQUEST");
    private final ProjectProfileMapper profiles;
    private final ProjectMembershipMapper members;
    private final ProjectMapper projects;
    private final PlatformMutation entry;
    private final AuthorizationSubjects facts;
    private final BrowserLoginAuthority loginAuthority;
    private final TimeAuthority time;
    private final String issuer;
    private final ProjectActivityEvents activity;
    private final ProjectCompletions completions;

    public ProjectProfileService(
            ProjectProfileMapper profiles,
            ProjectMembershipMapper members,
            ProjectMapper projects,
            PlatformMutation entry,
            AuthorizationSubjects facts,
            SessionTokenCustody sessions,
            SsoAccessObservationService access,
            TimeAuthority time,
            String issuer,
            ProjectActivityEvents activity,
            ProjectCompletions completions) {
        this.profiles = profiles;
        this.members = members;
        this.projects = projects;
        this.entry = entry;
        this.facts = facts;
        this.loginAuthority = new BrowserLoginAuthority(entry, sessions, access, issuer);
        this.time = time;
        this.issuer = issuer;
        this.activity = activity;
        this.completions = completions;
    }

    public Profile profile(EntryActor actor, UUID project) {
        return loginAuthority.reviewable(
                actor,
                (login, deadline, qualified) ->
                        authorized(
                                actor,
                                false,
                                deadline,
                                c -> {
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
                                            readable(c, project, qualified && platform(c))
                                                    .project();
                                    var value =
                                            new Profile(
                                                    row.projectId(),
                                                    row.name(),
                                                    row.summary(),
                                                    Long.toString(row.managementVersion()),
                                                    row.projectType(),
                                                    row.businessStatus());
                                    readable(c, project, qualified && platform(c));
                                    return value;
                                }));
    }

    public NumberedPage<ProjectCompletions.Item> completionHistory(
            EntryActor actor, UUID project, NumberedPageParameters page) {
        return completionRead(actor, project, c -> completions.history(project, page));
    }

    public ProjectCompletions.Detail completion(EntryActor actor, UUID project, UUID completion) {
        return completionRead(
                actor, project, c -> completions.read(c.caller(), project, completion));
    }

    public List<ReferenceProjection> qualifyCompletionTargets(
            EntryActor actor, UUID project, List<ReferenceKey> targets) {
        return loginAuthority.qualified(
                actor,
                (login, deadline) ->
                        authorized(
                                actor,
                                false,
                                deadline,
                                c -> {
                                    var before = stateScope(c, project, false);
                                    if (before.project().businessStatus().equals("COMPLETED"))
                                        conflict();
                                    var visible = completions.qualify(c.caller(), targets);
                                    if (!before.equals(stateScope(c, project, false))) conflict();
                                    return visible;
                                }));
    }

    public <T> T completionImage(
            EntryActor actor,
            UUID project,
            UUID completion,
            UUID image,
            Function<ProjectMediaService.Read, T> open) {
        return completionRead(
                actor,
                project,
                c -> {
                    var pinned = time.proof();
                    return open.apply(
                            new ProjectMediaService.Read(
                                    c.caller().id(),
                                    completions.published(project, completion, image),
                                    c.deadline(),
                                    pinned));
                });
    }

    public ProjectCompletions.Upload stageCompletionImage(
            EntryActor actor,
            UUID project,
            Guard guard,
            String match,
            UUID attempt,
            UUID uploadKey,
            long size,
            InputStream input) {
        validate(guard, uploadKey.toString());
        var plan =
                browser(
                        actor,
                        true,
                        c -> {
                            completionUploadScope(c, project, guard, match);
                            return completions.prepare(
                                    c.caller(), project, guard, attempt, uploadKey, size, now());
                        });
        return completions.stage(
                plan,
                input,
                commit ->
                        browser(
                                actor,
                                true,
                                c -> {
                                    completionUploadScope(c, project, guard, match);
                                    if (!c.caller().id().equals(plan.principal())) missing();
                                    return commit.apply(now());
                                }));
    }

    public ProjectCompletions.Upload completionUpload(
            EntryActor actor,
            UUID project,
            Guard guard,
            String match,
            UUID attempt,
            UUID uploadKey) {
        validate(guard, uploadKey.toString());
        return browser(
                actor,
                true,
                c -> {
                    completionUploadScope(c, project, guard, match);
                    return completions.uploaded(
                            c.caller(), project, guard, attempt, uploadKey, now());
                });
    }

    private void completionUploadScope(Context c, UUID project, Guard guard, String match) {
        var locked = members.lock(project);
        if (locked == null) missing();
        var row = stateScope(c, project, false).project();
        versions(locked, guard, match);
        if (row.businessStatus().equals("COMPLETED")) conflict();
    }

    private <T> T completionRead(EntryActor actor, UUID project, Function<Context, T> work) {
        return loginAuthority.reviewable(
                actor,
                (login, deadline, qualified) ->
                        authorized(
                                actor,
                                false,
                                deadline,
                                c -> {
                                    if (members.share(project) == null
                                            || profiles.suppressed(project)) missing();
                                    var ordinary =
                                            projects.access(
                                                    project,
                                                    c.caller().id(),
                                                    c.caller().member(),
                                                    false,
                                                    now());
                                    if ((ordinary == null || !ordinary.readable()) && platform(c))
                                        BrowserLoginAuthority.requireQualification(qualified);
                                    var proof = readable(c, project, qualified && platform(c));
                                    if (proof.project().deletionExecuting()) missing();
                                    Instant support = proof.authorityUntil();
                                    var current =
                                            support != null && support.isBefore(c.deadline())
                                                    ? new Context(c.actor(), c.caller(), support)
                                                    : c;
                                    T result = work.apply(current);
                                    readable(c, project, qualified && platform(c));
                                    return result;
                                }));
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
        return browser(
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
        return loginAuthority.qualified(
                actor,
                (login, deadline) ->
                        authorized(
                                actor,
                                false,
                                deadline,
                                c -> {
                                    var row = stateScope(c, project, true).project();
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
                                }));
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
        return browser(
                actor,
                true,
                c -> {
                    var prior = replay(c, key, fingerprint);
                    var locked = members.lock(project);
                    if (locked == null) missing();
                    var row = stateScope(c, project, classification).project();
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
                    stateScope(c, project, classification);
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

    private ProjectMapper.Access stateScope(Context c, UUID project, boolean classification) {
        var scope = projects.access(project, c.caller().id(), c.caller().member(), false, now());
        if (scope == null
                || !scope.member()
                || (classification ? !scope.owner() : !scope.businessStatusManager())) missing();
        if (profiles.suppressed(project)) missing();
        if (!scope.project().lifecycle().equals("ACTIVE")
                || scope.suspended()
                || scope.project().deletionExecuting())
            throw new ApiException(ApiErrorCode.PROJECT_READ_ONLY);
        if (!scope.owner()) deadline(scope);
        return scope;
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
        if (context == null || !INTERVENTIONS.contains(context)) invalid();
        return change(
                actor,
                project,
                name,
                summary,
                context,
                ServerText.text(reason, 512, true, false),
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
        return browser(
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

    private ProjectMapper.Access readable(Context c, UUID project, boolean inherited) {
        var scope =
                projects.access(project, c.caller().id(), c.caller().member(), inherited, now());
        if (scope == null || !scope.readable()) missing();
        deadline(scope);
        return scope;
    }

    private ProjectMapper.Access manager(Context c, UUID project, boolean intervention) {
        var scope = readable(c, project, intervention);
        if (!intervention && !scope.profileUpdate()) missing();
        return scope;
    }

    private void mutable(ProjectMapper.Access scope) {
        if (!scope.project().lifecycle().equals("ACTIVE")
                || scope.suspended()
                || members.executing(scope.project().projectId()))
            throw new ApiException(ApiErrorCode.PROJECT_READ_ONLY);
        deadline(scope);
    }

    private void deadline(ProjectMapper.Access scope) {
        if (scope.authorityUntil() != null) time.before(scope.authorityUntil());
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

    private <T> T browser(EntryActor actor, boolean governance, Function<Context, T> work) {
        return governance
                ? loginAuthority.qualified(
                        actor, (login, deadline) -> authorized(actor, true, deadline, work))
                : loginAuthority.ordinary(
                        actor, (login, deadline) -> authorized(actor, true, deadline, work));
    }

    private <T> T authorized(
            EntryActor actor, boolean write, Instant deadline, Function<Context, T> work) {
        if (!(write ? entry.exclusiveGate() : entry.shareGate())) unavailable();
        var caller = facts.own(issuer, actor.subject());
        usable(caller);
        facts.shareProfiles(List.of(caller.id()));
        caller = facts.ownWithReadiness(issuer, actor.subject());
        usable(caller);
        org.las.log.authorization.PeopleAdmission.requireCaller(
                Boolean.TRUE.equals(caller.ready()));
        T result = work.apply(new Context(actor, caller, deadline));
        var current = facts.own(issuer, actor.subject());
        usable(current);
        time.before(deadline);
        return result;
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

    private static void versions(ProjectMapper.Row row, Guard guard, String match) {
        new ResourceVersion(row.managementVersion()).requireIfMatch(match);
        if (row.managementVersion() != guard.managementVersion()
                || row.ownerSetVersion() != guard.ownerSetVersion())
            throw new ApiException(ApiErrorCode.PRECONDITION_FAILED);
    }

    private static void validate(Guard guard, String key) {
        if (guard == null || guard.managementVersion() < 0 || guard.ownerSetVersion() < 0)
            invalid();
        validKey(key, guard.confirmed());
    }

    private static void validKey(String key, boolean confirmed) {
        if (!confirmed || key == null || !key.matches("[A-Za-z0-9._:-]{8,128}")) invalid();
    }

    private static boolean platform(Context c) {
        return c.caller().member() && c.caller().administrator();
    }

    private static void usable(Facts f) {
        if (f == null || !f.entered()) throw new ApiException(ApiErrorCode.ACCESS_DENIED);
        if (f.terminal()) throw new ApiException(ApiErrorCode.SSO_ACCESS_DENIED);
        if (f.suspended()) throw new ApiException(ApiErrorCode.PLATFORM_ACCESS_SUSPENDED);
    }

    private static String hash(Object... fields) {
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            for (Object field : fields) {
                digest.update((byte) (field == null ? 0 : 1));
                if (field != null) {
                    byte[] bytes = field.toString().getBytes(StandardCharsets.UTF_8);
                    int n = bytes.length;
                    digest.update((byte) (n >>> 24));
                    digest.update((byte) (n >>> 16));
                    digest.update((byte) (n >>> 8));
                    digest.update((byte) n);
                    digest.update(bytes);
                }
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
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
