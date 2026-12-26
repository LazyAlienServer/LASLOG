package org.las.log.project;

import java.nio.charset.StandardCharsets;
import java.security.*;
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
import org.las.log.platform.entry.BrowserLoginAuthority;
import org.las.log.platform.entry.EntryActor;
import org.las.log.server.ServerText;
import org.las.log.time.TimeAuthority;
import org.springframework.transaction.*;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Stored edit settings and current, independently expiring restriction overlays. No public
 * profile/create API.
 */
public final class ProjectVisibilityService {
    public record Guard(long managementVersion, long ownerSetVersion, boolean confirmed) {}

    public record Visibility(
            UUID projectId, String visibility, String managementVersion, String ownerSetVersion) {}

    public record Admission(
            UUID projectId, boolean enabled, String managementVersion, String ownerSetVersion) {}

    public record Suspension(
            UUID projectId,
            boolean imposed,
            Instant until,
            String managementVersion,
            String ownerSetVersion) {}

    public record Restriction(UUID principalId, boolean imposed, Instant until, String revision) {}

    private record Context(EntryActor actor, Facts caller) {}

    private final ProjectVisibilityMapper settings;
    private final ProjectMembershipMapper members;
    private final ProjectMapper projects;
    private final PlatformMutation entry;
    private final AuthorizationSubjects facts;
    private final BrowserLoginAuthority loginAuthority;
    private final TimeAuthority time;
    private final String issuer;
    private final TransactionTemplate auditTx;

    public ProjectVisibilityService(
            ProjectVisibilityMapper settings,
            ProjectMembershipMapper members,
            ProjectMapper projects,
            PlatformMutation entry,
            AuthorizationSubjects facts,
            SessionTokenCustody sessions,
            SsoAccessObservationService access,
            TimeAuthority time,
            PlatformTransactionManager transactions,
            String issuer) {
        this.settings = settings;
        this.members = members;
        this.projects = projects;
        this.entry = entry;
        this.facts = facts;
        this.loginAuthority = new BrowserLoginAuthority(entry, sessions, access, issuer);
        this.time = time;
        this.issuer = issuer;
        auditTx = new TransactionTemplate(transactions);
        auditTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public Visibility visibility(EntryActor actor, UUID project) {
        return browser(
                actor,
                false,
                c -> {
                    var p = settingsAudience(c, project);
                    return new Visibility(project, p.visibility(), version(p), owners(p));
                });
    }

    public Admission admission(EntryActor actor, UUID project) {
        return browser(
                actor,
                false,
                c -> {
                    var p = settingsAudience(c, project);
                    return new Admission(project, p.visitorAdmission(), version(p), owners(p));
                });
    }

    public Suspension suspension(EntryActor actor, UUID project) {
        return browser(
                actor,
                false,
                c -> {
                    platform(c);
                    var p = review(c, project, false);
                    return new Suspension(
                            project,
                            p.suspensionImposed(),
                            p.suspensionUntil(),
                            version(p),
                            owners(p));
                });
    }

    public ProjectQueryService.Creation creation(EntryActor actor) {
        return loginAuthority.ordinary(
                actor,
                (login, deadline) ->
                        authorized(
                                actor,
                                false,
                                deadline,
                                c -> {
                                    var row = settings.restriction(c.caller().id());
                                    boolean blocked =
                                            row != null
                                                    && row.imposed()
                                                    && (row.until() == null
                                                            || now().isBefore(row.until()));
                                    if (blocked && row.until() != null) time.before(row.until());
                                    return new ProjectQueryService.Creation(
                                            c.caller().member(),
                                            blocked,
                                            blocked ? row.until() : null);
                                }));
    }

    public Restriction restriction(EntryActor actor, UUID principal) {
        return browser(
                actor,
                false,
                c -> {
                    platform(c);
                    target(principal);
                    return restrictionView(principal, settings.restriction(principal));
                });
    }

    public ProjectMembershipService.Receipt visibility(
            EntryActor actor,
            UUID project,
            String value,
            boolean impact,
            Guard guard,
            String match,
            String key,
            String request) {
        return visibilityAttempt(
                actor,
                project,
                value,
                request,
                () -> {
                    validate(guard, key);
                    if (!Set.of("MEMBER_VISIBLE", "PROJECT_PRIVATE")
                            .contains(value == null ? "" : value)) invalid();
                    return browser(
                            actor,
                            true,
                            c -> {
                                String fingerprint =
                                        hash("VISIBILITY", project, value, impact, guard, match);
                                var prior = replay(c, key, fingerprint);
                                if (prior != null) return prior;
                                var p = owner(c, project, true);
                                versions(p, guard, match);
                                mutable(p);
                                if (p.visibility().equals(value)) conflict();
                                if (p.visibility().equals("PROJECT_PRIVATE")
                                        && value.equals("MEMBER_VISIBLE")
                                        && !impact) invalid();
                                require(settings.visibility(project, value));
                                Instant at = now();
                                UUID event = BusinessIds.at(at);
                                require(
                                        settings.visibilityEvent(
                                                event,
                                                project,
                                                issuer,
                                                actor.subject(),
                                                p.visibility(),
                                                value,
                                                "SUCCEEDED",
                                                "CHANGE_CONFIRMED",
                                                request,
                                                at,
                                                retain(at)));
                                return complete(
                                        c,
                                        p,
                                        "PROJECT_VISIBILITY_CHANGED",
                                        null,
                                        null,
                                        key,
                                        fingerprint,
                                        request,
                                        event,
                                        at);
                            });
                });
    }

    public ProjectMembershipService.Receipt admission(
            EntryActor actor,
            UUID project,
            boolean enabled,
            boolean impact,
            Guard guard,
            String match,
            String key,
            String request) {
        validate(guard, key);
        if (!impact) invalid();
        return browser(
                actor,
                true,
                c -> {
                    String fingerprint = hash("ADMISSION", project, enabled, impact, guard, match);
                    var prior = replay(c, key, fingerprint);
                    if (prior != null) return prior;
                    var p = owner(c, project, true);
                    versions(p, guard, match);
                    mutable(p);
                    if (p.visitorAdmission() == enabled) conflict();
                    require(settings.admission(project, enabled));
                    Instant at = now();
                    return complete(
                            c,
                            p,
                            "PROJECT_VISITOR_ADMISSION_CHANGED",
                            null,
                            null,
                            key,
                            fingerprint,
                            request,
                            BusinessIds.at(at),
                            at);
                });
    }

    public OperationImpact archiveImpact(EntryActor actor, UUID project, boolean intervention) {
        return browser(
                actor,
                false,
                c -> {
                    if (intervention) platform(c);
                    var row = intervention ? review(c, project, true) : owner(c, project, true);
                    lifecycleTransition(row, "ARCHIVED");
                    var at = now();
                    return new OperationImpact(
                                    intervention
                                            ? "PROJECT_ARCHIVE_INTERVENTION"
                                            : "PROJECT_ARCHIVE",
                                    project,
                                    project,
                                    List.of(
                                            Long.toString(row.managementVersion()),
                                            Long.toString(row.ownerSetVersion())),
                                    OperationImpact.deadline(at),
                                    List.of(
                                            OperationImpact.change("PROJECT_ARCHIVE"),
                                            OperationImpact.preserved(
                                                    "PROJECT_ARCHIVE_RETAINS_RELATIONSHIPS"),
                                            OperationImpact.unknown("PROJECT_AUDIENCE_TOTALS")))
                            .current(now());
                });
    }

    public ProjectMembershipService.Receipt archive(
            EntryActor actor, UUID project, Guard guard, String match, String key, String request) {
        return lifecycle(actor, project, "ARCHIVED", guard, match, key, request);
    }

    public ProjectMembershipService.Receipt restore(
            EntryActor actor, UUID project, Guard guard, String match, String key, String request) {
        return lifecycle(actor, project, "ACTIVE", guard, match, key, request);
    }

    private ProjectMembershipService.Receipt lifecycle(
            EntryActor actor,
            UUID project,
            String value,
            Guard guard,
            String match,
            String key,
            String request) {
        validate(guard, key);
        return browser(
                actor,
                true,
                c -> {
                    String fingerprint = hash("LIFECYCLE", project, value, guard, match);
                    var prior = replay(c, key, fingerprint);
                    if (prior != null) return prior;
                    var p = owner(c, project, true);
                    versions(p, guard, match);
                    lifecycleTransition(p, value);
                    require(settings.lifecycle(project, value));
                    Instant at = now();
                    return complete(
                            c,
                            p,
                            value.equals("ACTIVE") ? "PROJECT_RESTORED" : "PROJECT_ARCHIVED",
                            null,
                            null,
                            key,
                            fingerprint,
                            request,
                            BusinessIds.at(at),
                            at);
                });
    }

    public ProjectMembershipService.Receipt interveneVisibility(
            EntryActor actor,
            UUID project,
            String value,
            boolean impact,
            String context,
            String reason,
            Guard guard,
            String match,
            String key,
            String request) {
        return visibilityAttempt(
                actor,
                project,
                value,
                request,
                () -> {
                    validate(guard, key);
                    String text = intervention(context, reason);
                    if (!Set.of("MEMBER_VISIBLE", "PROJECT_PRIVATE")
                            .contains(value == null ? "" : value)) invalid();
                    return browser(
                            actor,
                            true,
                            c -> {
                                platform(c);
                                String fingerprint =
                                        hash(
                                                "INTERVENTION_VISIBILITY",
                                                project,
                                                value,
                                                impact,
                                                context,
                                                text,
                                                guard,
                                                match);
                                var prior = replay(c, key, fingerprint);
                                if (prior != null) return prior;
                                var p = review(c, project, true);
                                versions(p, guard, match);
                                mutable(p);
                                if (p.visibility().equals(value)) conflict();
                                if (p.visibility().equals("PROJECT_PRIVATE")
                                        && value.equals("MEMBER_VISIBLE")
                                        && !impact) invalid();
                                require(settings.visibility(project, value));
                                Instant at = now();
                                UUID event = BusinessIds.at(at);
                                require(
                                        settings.visibilityEvent(
                                                event,
                                                project,
                                                issuer,
                                                actor.subject(),
                                                p.visibility(),
                                                value,
                                                "SUCCEEDED",
                                                "PLATFORM_INTERVENTION",
                                                request,
                                                at,
                                                retain(at)));
                                return complete(
                                        c,
                                        p,
                                        "PROJECT_VISIBILITY_CHANGED",
                                        null,
                                        context + ": " + text,
                                        key,
                                        fingerprint,
                                        request,
                                        event,
                                        at);
                            });
                });
    }

    public ProjectMembershipService.Receipt interveneAdmission(
            EntryActor actor,
            UUID project,
            boolean enabled,
            boolean impact,
            String context,
            String reason,
            Guard guard,
            String match,
            String key,
            String request) {
        validate(guard, key);
        String text = intervention(context, reason);
        if (!impact) invalid();
        return browser(
                actor,
                true,
                c -> {
                    platform(c);
                    String fingerprint =
                            hash(
                                    "INTERVENTION_ADMISSION",
                                    project,
                                    enabled,
                                    impact,
                                    context,
                                    text,
                                    guard,
                                    match);
                    var prior = replay(c, key, fingerprint);
                    if (prior != null) return prior;
                    var p = review(c, project, true);
                    versions(p, guard, match);
                    mutable(p);
                    if (p.visitorAdmission() == enabled) conflict();
                    require(settings.admission(project, enabled));
                    Instant at = now();
                    return complete(
                            c,
                            p,
                            "PROJECT_VISITOR_ADMISSION_CHANGED",
                            null,
                            context + ": " + text,
                            key,
                            fingerprint,
                            request,
                            BusinessIds.at(at),
                            at);
                });
    }

    public ProjectMembershipService.Receipt interveneArchive(
            EntryActor actor,
            UUID project,
            String context,
            String reason,
            Guard guard,
            String match,
            String key,
            String request) {
        return interveneLifecycle(
                actor, project, "ARCHIVED", context, reason, guard, match, key, request);
    }

    public ProjectMembershipService.Receipt interveneRestore(
            EntryActor actor,
            UUID project,
            String context,
            String reason,
            Guard guard,
            String match,
            String key,
            String request) {
        return interveneLifecycle(
                actor, project, "ACTIVE", context, reason, guard, match, key, request);
    }

    private ProjectMembershipService.Receipt interveneLifecycle(
            EntryActor actor,
            UUID project,
            String value,
            String context,
            String reason,
            Guard guard,
            String match,
            String key,
            String request) {
        validate(guard, key);
        String text = intervention(context, reason);
        return browser(
                actor,
                true,
                c -> {
                    platform(c);
                    String fingerprint =
                            hash(
                                    "INTERVENTION_LIFECYCLE",
                                    project,
                                    value,
                                    context,
                                    text,
                                    guard,
                                    match);
                    var prior = replay(c, key, fingerprint);
                    if (prior != null) return prior;
                    var p = review(c, project, true);
                    versions(p, guard, match);
                    lifecycleTransition(p, value);
                    require(settings.lifecycle(project, value));
                    Instant at = now();
                    return complete(
                            c,
                            p,
                            value.equals("ACTIVE") ? "PROJECT_RESTORED" : "PROJECT_ARCHIVED",
                            null,
                            context + ": " + text,
                            key,
                            fingerprint,
                            request,
                            BusinessIds.at(at),
                            at);
                });
    }

    public ProjectMembershipService.Receipt suspension(
            EntryActor actor,
            UUID project,
            boolean imposed,
            Instant until,
            String context,
            String reason,
            Guard guard,
            String match,
            String key,
            String request) {
        validate(guard, key);
        String text = intervention(context, reason);
        return browser(
                actor,
                true,
                c -> {
                    platform(c);
                    String fingerprint =
                            hash(
                                    "SUSPENSION",
                                    project,
                                    imposed,
                                    until,
                                    context,
                                    text,
                                    guard,
                                    match);
                    var prior = replay(c, key, fingerprint);
                    if (prior != null) return prior;
                    var p = review(c, project, true);
                    versions(p, guard, match);
                    barrier(p);
                    expiry(imposed, until);
                    if (p.suspensionImposed() == imposed
                            && Objects.equals(p.suspensionUntil(), until)) conflict();
                    require(settings.suspension(project, imposed, until));
                    Instant at = now();
                    return complete(
                            c,
                            p,
                            imposed ? "PROJECT_SUSPENSION_IMPOSED" : "PROJECT_SUSPENSION_LIFTED",
                            null,
                            context + ": " + text,
                            key,
                            fingerprint,
                            request,
                            BusinessIds.at(at),
                            at);
                });
    }

    public ProjectMembershipService.Receipt restriction(
            EntryActor actor,
            UUID principal,
            boolean imposed,
            Instant until,
            String reason,
            String revision,
            String match,
            boolean confirmed,
            String key,
            String request) {
        validKey(key, confirmed);
        String text = ServerText.text(reason, 512, true, false);
        return browser(
                actor,
                true,
                c -> {
                    platform(c);
                    String fingerprint =
                            hash(
                                    "CREATION_RESTRICTION",
                                    principal,
                                    imposed,
                                    until,
                                    text,
                                    revision,
                                    match,
                                    confirmed);
                    var prior = replay(c, key, fingerprint);
                    if (prior != null) return prior;
                    target(principal);
                    var row = settings.restriction(principal);
                    long current = row == null ? 0 : row.revision();
                    new ResourceVersion(current).requireIfMatch(match);
                    if (!Long.toString(current).equals(revision))
                        throw new ApiException(ApiErrorCode.PRECONDITION_FAILED);
                    expiry(imposed, until);
                    if ((row == null && !imposed)
                            || (row != null
                                    && row.imposed() == imposed
                                    && Objects.equals(row.until(), until))) conflict();
                    Instant at = now();
                    require(
                            settings.restrictionWrite(
                                    principal, imposed, until, text, current, at));
                    UUID event = BusinessIds.at(at);
                    String action =
                            imposed
                                    ? "PROJECT_CREATION_RESTRICTED"
                                    : "PROJECT_CREATION_RESTRICTION_LIFTED";
                    require(
                            settings.restrictionEvent(
                                    event,
                                    principal,
                                    c.caller().id(),
                                    imposed,
                                    until,
                                    text,
                                    at,
                                    retain(at)));
                    require(
                            entry.audit(
                                    new PlatformJournal.Audit(
                                            event,
                                            issuer,
                                            actor.subject(),
                                            action,
                                            principal,
                                            "SUCCEEDED",
                                            "REASON_RECORDED",
                                            null,
                                            null,
                                            request,
                                            at,
                                            retain(at))));
                    require(entry.publish(event, principal, action, at));
                    return store(c, null, principal, action, 0, 0, key, fingerprint, at);
                });
    }

    private ProjectMembershipService.Receipt complete(
            Context c,
            ProjectMapper.Row p,
            String action,
            UUID target,
            String reason,
            String key,
            String fingerprint,
            String request,
            UUID event,
            Instant at) {
        require(members.advance(p.projectId(), at));
        require(
                members.change(
                        event,
                        p.projectId(),
                        c.caller().id(),
                        action,
                        target,
                        reason,
                        at,
                        retain(at)));
        require(
                entry.audit(
                        new PlatformJournal.Audit(
                                event,
                                issuer,
                                c.actor().subject(),
                                action,
                                p.projectId(),
                                "SUCCEEDED",
                                reason == null ? "OWNER_GOVERNANCE" : "PLATFORM_INTERVENTION",
                                null,
                                null,
                                request,
                                at,
                                retain(at))));
        for (UUID recipient : new TreeSet<>(members.owners(p.projectId())))
            require(entry.publish(event, recipient, action, at));
        return store(
                c,
                p.projectId(),
                target,
                action,
                p.managementVersion() + 1,
                p.ownerSetVersion(),
                key,
                fingerprint,
                at);
    }

    private ProjectMembershipService.Receipt store(
            Context c,
            UUID project,
            UUID target,
            String action,
            long version,
            long owners,
            String key,
            String fingerprint,
            Instant at) {
        UUID operation = BusinessIds.at(at);
        var row =
                new ProjectMembershipMapper.Operation(
                        operation,
                        c.caller().id(),
                        project,
                        target,
                        action,
                        "SUCCEEDED",
                        version,
                        owners,
                        at,
                        retain(at));
        require(members.operationInsert(row));
        require(members.keyInsert(c.caller().id(), key, operation, fingerprint, at));
        return receipt(row, false);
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
        return receipt(row, true);
    }

    private static ProjectMembershipService.Receipt receipt(
            ProjectMembershipMapper.Operation row, boolean repeated) {
        return new ProjectMembershipService.Receipt(
                row.operationId(),
                row.projectId(),
                row.action(),
                row.targetId(),
                row.outcome(),
                row.acceptedAt(),
                repeated,
                "INTENT_RECORDED");
    }

    private ProjectMapper.Row settingsAudience(Context c, UUID project) {
        if (c.caller().member() && c.caller().administrator()) return review(c, project, false);
        return owner(c, project, false);
    }

    private ProjectMapper.Row owner(Context c, UUID project, boolean write) {
        var row = write ? members.lock(project) : null;
        var scope = projects.access(project, c.caller().id(), c.caller().member(), false, now());
        if (scope == null || !scope.owner() || !scope.readable()) missing();
        return write ? row : scope.project();
    }

    private ProjectMapper.Row review(Context c, UUID project, boolean write) {
        var row = write ? members.lock(project) : null;
        var scope = projects.access(project, c.caller().id(), c.caller().member(), true, now());
        if (scope == null || !scope.readable()) missing();
        return write ? row : scope.project();
    }

    private void target(UUID principal) {
        var target = facts.target(principal);
        if (target == null
                || !issuer.equals(target.issuer())
                || !target.entered()
                || target.terminal()) missing();
    }

    private static Restriction restrictionView(
            UUID principal, ProjectVisibilityMapper.Restriction row) {
        return row == null
                ? new Restriction(principal, false, null, "0")
                : new Restriction(
                        principal, row.imposed(), row.until(), Long.toString(row.revision()));
    }

    private void lifecycleTransition(ProjectMapper.Row p, String value) {
        barrier(p);
        if (suspended(p)) readOnly();
        if (p.lifecycle().equals(value)) conflict();
    }

    private void mutable(ProjectMapper.Row p) {
        barrier(p);
        if (!p.lifecycle().equals("ACTIVE") || suspended(p)) readOnly();
    }

    private void barrier(ProjectMapper.Row p) {
        if (p == null || members.executing(p.projectId())) readOnly();
    }

    private boolean suspended(ProjectMapper.Row p) {
        return p.suspensionImposed()
                && (p.suspensionUntil() == null || now().isBefore(p.suspensionUntil()));
    }

    private void expiry(boolean imposed, Instant until) {
        if (!imposed && until != null) invalid();
        if (imposed && until != null) {
            if (!now().isBefore(until)) throw new ApiException(ApiErrorCode.VALIDATION_FAILED);
            time.before(until);
        }
    }

    private static void versions(ProjectMapper.Row p, Guard g, String match) {
        new ResourceVersion(p.managementVersion()).requireIfMatch(match);
        if (p.managementVersion() != g.managementVersion()
                || p.ownerSetVersion() != g.ownerSetVersion())
            throw new ApiException(ApiErrorCode.PRECONDITION_FAILED);
    }

    private <T> T browser(EntryActor actor, boolean write, Function<Context, T> work) {
        return loginAuthority.qualified(
                actor, (login, deadline) -> authorized(actor, write, deadline, work));
    }

    private <T> T authorized(
            EntryActor actor, boolean write, Instant deadline, Function<Context, T> work) {
        if (!(write ? entry.exclusiveGate() : entry.shareGate())) unavailable();
        var caller = facts.own(issuer, actor.subject());
        usable(caller);
        if (!write) {
            facts.shareProfiles(List.of(caller.id()));
        }
        caller = facts.ownWithReadiness(issuer, actor.subject());
        usable(caller);
        org.las.log.authorization.PeopleAdmission.requireCaller(
                Boolean.TRUE.equals(caller.ready()));
        T result = work.apply(new Context(actor, caller));
        var current = facts.own(issuer, actor.subject());
        usable(current);
        time.before(deadline);
        return result;
    }

    private <T> T visibilityAttempt(
            EntryActor actor, UUID project, String requested, String request, Supplier<T> work) {
        try {
            return work.get();
        } catch (RuntimeException failure) {
            String reason =
                    failure instanceof ApiException api
                            ? api.code().name()
                            : failure instanceof SsoStateUnavailableException
                                    ? "SSO_STATE_UNAVAILABLE"
                                    : failure instanceof SecurityStateException
                                            ? "SESSION_EXPIRED"
                                            : "AUTHORIZATION_STATE_UNAVAILABLE";
            String outcome =
                    failure instanceof ApiException || failure instanceof SecurityStateException
                            ? "DENIED"
                            : "UNAVAILABLE";
            String attempted =
                    Set.of("MEMBER_VISIBLE", "PROJECT_PRIVATE")
                                    .contains(requested == null ? "" : requested)
                            ? requested
                            : null;
            auditTx.execute(
                    status -> {
                        Instant at = now();
                        UUID event = BusinessIds.at(at);
                        require(
                                settings.visibilityEvent(
                                        event,
                                        project,
                                        actor.issuer(),
                                        actor.subject(),
                                        null,
                                        attempted,
                                        outcome,
                                        reason,
                                        request,
                                        at,
                                        retain(at)));
                        require(
                                entry.audit(
                                        new PlatformJournal.Audit(
                                                event,
                                                actor.issuer(),
                                                actor.subject(),
                                                "PROJECT_VISIBILITY_ATTEMPT",
                                                project,
                                                outcome,
                                                reason,
                                                null,
                                                null,
                                                request,
                                                at,
                                                retain(at))));
                        return null;
                    });
            if (failure instanceof ApiException
                    || failure instanceof SsoStateUnavailableException
                    || failure instanceof SecurityStateException) throw failure;
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        }
    }

    private static void platform(Context c) {
        if (!c.caller().member() || !c.caller().administrator())
            throw new ApiException(ApiErrorCode.ACCESS_DENIED);
    }

    private static void usable(Facts f) {
        if (f == null || !f.entered()) throw new ApiException(ApiErrorCode.ACCESS_DENIED);
        if (f.terminal()) throw new ApiException(ApiErrorCode.SSO_ACCESS_DENIED);
        if (f.suspended()) throw new ApiException(ApiErrorCode.PLATFORM_ACCESS_SUSPENDED);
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

    private static void validate(Guard g, String key) {
        if (g == null || g.managementVersion() < 0 || g.ownerSetVersion() < 0) invalid();
        validKey(key, g.confirmed());
    }

    private static void validKey(String key, boolean confirmed) {
        if (!confirmed || key == null || !key.matches("[A-Za-z0-9._:-]{8,128}")) invalid();
    }

    private static String hash(Object... fields) {
        StringBuilder body = new StringBuilder();
        for (Object field : fields) {
            String value = String.valueOf(field);
            body.append(value.length()).append(':').append(value);
        }
        try {
            return HexFormat.of()
                    .formatHex(
                            MessageDigest.getInstance("SHA-256")
                                    .digest(body.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static String version(ProjectMapper.Row p) {
        return Long.toString(p.managementVersion());
    }

    private static String owners(ProjectMapper.Row p) {
        return Long.toString(p.ownerSetVersion());
    }

    private Instant now() {
        return time.instant().truncatedTo(ChronoUnit.MICROS);
    }

    private static Instant retain(Instant at) {
        return at.atOffset(ZoneOffset.UTC).plusYears(2).toInstant();
    }

    private static void require(int rows) {
        if (rows != 1) unavailable();
    }

    private static void unavailable() {
        throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }

    private static void missing() {
        throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
    }

    private static void invalid() {
        throw new ApiException(ApiErrorCode.INVALID_REQUEST);
    }

    private static void conflict() {
        throw new ApiException(ApiErrorCode.STATE_CONFLICT);
    }

    private static void readOnly() {
        throw new ApiException(ApiErrorCode.PROJECT_READ_ONLY);
    }
}
