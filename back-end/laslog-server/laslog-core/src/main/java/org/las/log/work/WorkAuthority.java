package org.las.log.work;

import static org.las.log.work.WorkCommands.*;

import java.util.*;
import org.las.log.api.*;
import org.las.log.authorization.*;
import org.las.log.authorization.AuthorizationSubjects.Facts;
import org.las.log.platform.visitor.*;
import org.las.log.project.*;
import org.las.log.time.TimeAuthority;

/** Current exact-work authority. Platform review is not ordinary write. */
public final class WorkAuthority implements DomainAuthority {
    private static final Set<String> KEYS =
            Set.of(
                    "work.create",
                    "work.edit",
                    "work.publish",
                    "work.archive",
                    "work.visibility.manage",
                    "work.visitor_admission.manage",
                    "work.attribution.manage",
                    "work.draft.delete",
                    "work.deletion.request",
                    "work.deletion.cancel",
                    "work.attribution.respond",
                    "work.attribution.withdraw",
                    "work.deletion.hold",
                    "project.work.create",
                    "project.work.edit",
                    "project.work.publish",
                    "project.work.archive",
                    "project.work.attribution.manage",
                    "project.work.draft.delete",
                    "project.work.deletion.request",
                    "project.work.deletion.cancel");
    private final WorkMapper works;
    private final WorkAttributionMapper attributions;
    private final ProjectAuthority projects;

    private final TimeAuthority time;
    private final java.util.function.Supplier<VisitorAssignmentService> visitors;

    public WorkAuthority(
            WorkMapper works,
            WorkAttributionMapper attributions,
            ProjectAuthority projects,
            TimeAuthority time,
            java.util.function.Supplier<VisitorAssignmentService> visitors) {
        this.works = works;
        this.attributions = attributions;
        this.projects = projects;
        this.time = time;
        this.visitors = visitors;
    }

    public WorkMapper.Access read(Facts caller, UUID id) {
        var scope = snapshot(caller, id);
        if (!scope.readable()) missing();
        deadline(scope);
        if (scope.visitorRead()) {
            String key =
                    scope.work().ownerType().equals("PERSONAL")
                            ? "work.read"
                            : "project.content.read";
            var service = visitors.get();
            if (service == null) unavailable();
            var proof =
                    service.authorityProof(caller.id(), VisitorCapability.ScopeType.WORK, id, key);
            if (!proof.candidate()) missing();
            if (proof.supportUntil() != null) time.before(proof.supportUntil());
            service.recheckAuthorityProof(
                    caller.id(), VisitorCapability.ScopeType.WORK, id, key, proof);
        }
        return scope;
    }

    public WorkMapper.Access manager(Facts caller, UUID id) {
        var scope = snapshot(caller, id);
        if (!scope.readable() || !scope.manager()) missing();
        deadline(scope);
        return scope;
    }

    public WorkMapper.Access fileManager(Facts caller, UUID id) {
        var scope = snapshot(caller, id);
        if (!scope.readable() || (!scope.manager() && (!scope.coeditor() || scope.frozen())))
            missing();
        deadline(scope);
        return scope;
    }

    public WorkMapper.Access write(
            Facts caller,
            UUID id,
            String capability,
            boolean allowArchived,
            ProjectAuthority.InterventionContext intervention) {
        var initial = works.find(id);
        if (initial == null) missing();
        if (initial.projectId() != null) {
            var proof =
                    projects.requireWorkCapability(
                            caller,
                            initial.projectId(),
                            "project." + capability,
                            true,
                            intervention);
            projects.recheckWorkCapability(caller, proof);
        } else {
            if (!caller.member()) missing();
            if (intervention == null && !caller.id().equals(initial.ownerPrincipalId())) missing();
            if (intervention != null) intervention(caller, intervention);
        }
        var row = works.lock(id);
        if (row == null) missing();
        var scope = snapshot(caller, id);
        if (!scope.readable()) missing();
        if (initial.projectId() != null
                && intervention == null
                && !ordinaryProjectAction(scope, capability)) missing();
        deadline(scope);
        if (!mutable(scope, allowArchived)) throw new ApiException(ApiErrorCode.WORK_READ_ONLY);
        return scope;
    }

    static boolean mutable(WorkMapper.Access scope, boolean allowArchived) {
        return !scope.frozen()
                || allowArchived
                        && scope.work().state().equals("ARCHIVED")
                        && !scope.deleting()
                        && !scope.parentFrozen();
    }

    static boolean ordinaryProjectAction(WorkMapper.Access scope, String capability) {
        return switch (capability) {
            case "work.edit" -> scope.canEdit();
            case "work.publish", "work.archive", "work.attribution.manage", "work.draft.delete" ->
                    scope.dailyManager();
            case "work.deletion.request", "work.deletion.cancel" -> scope.owner();
            default -> false;
        };
    }

    WorkMapper.Row lockForSelf(UUID id) {
        var row = works.find(id);
        if (row == null) missing();
        if (row.projectId() != null && works.lockReadParents(List.of(row.projectId())).size() != 1)
            missing();
        row = works.lock(id);
        if (row == null) missing();
        return row;
    }

    public void selfMutable(Facts caller, UUID id) {
        lockForSelf(id);
        if (snapshot(caller, id).frozen()) throw new ApiException(ApiErrorCode.WORK_READ_ONLY);
    }

    public WorkMapper.Access snapshot(Facts caller, UUID id) {
        var initial = works.find(id);
        if (initial == null) missing();
        if (initial.projectId() != null
                && works.lockReadParents(List.of(initial.projectId())).size() != 1) missing();
        if (works.lockReadWorks(List.of(id)).size() != 1) missing();
        var scope =
                works.access(
                        id,
                        caller.id(),
                        caller.member(),
                        caller.member() && caller.administrator(),
                        time.instant());
        if (scope == null) missing();
        return scope;
    }

    public void deadline(WorkMapper.Access scope) {
        if (scope.supportUntil() != null) time.before(scope.supportUntil());
    }

    public static void intervention(Facts caller, ProjectAuthority.InterventionContext context) {
        if (!caller.member() || !caller.administrator())
            throw new ApiException(ApiErrorCode.ACCESS_DENIED);
        if (context == null
                || !Set.of(
                                "VIOLATION",
                                "SECURITY_EVENT",
                                "OWNER_UNAVAILABLE",
                                "DISPUTE",
                                "OWNER_REQUEST")
                        .contains(context.context())) invalid();
        org.las.log.server.ServerText.text(context.reason(), 512, true, false);
    }

    @Override
    public Set<String> capabilities() {
        return KEYS;
    }

    @Override
    public Proof resolve(Facts caller, AuthorizationRequest request) {
        if (caller == null || !caller.entered() || caller.terminal() || caller.suspended())
            return denied();
        String key = request.capability();
        if (key.equals("work.create"))
            return caller.member()
                    ? new Proof(true, "MEMBERSHIP", "PLATFORM", null, List.of(), null)
                    : denied();
        try {
            if (key.equals("project.work.create")
                    || key.equals("project.work.deletion.request")
                    || key.equals("project.work.deletion.cancel")) {
                String source = "SCOPED_ASSIGNMENT";
                boolean creation = key.equals("project.work.create");
                ProjectAuthority.WorkScopeProof proof;
                try {
                    proof =
                            projects.requireWorkCapability(
                                    caller, request.resourceId(), key, creation, null);
                } catch (ApiException denied) {
                    if (denied.code() != ApiErrorCode.RESOURCE_NOT_FOUND
                            || !caller.member()
                            || !caller.administrator()) throw denied;
                    proof =
                            projects.requireWorkCapability(
                                    caller,
                                    request.resourceId(),
                                    key,
                                    creation,
                                    new ProjectAuthority.InterventionContext(
                                            "OWNER_REQUEST",
                                            "Explicit platform intervention candidate"));
                    source = "SYSTEM_ROLE";
                }
                return new Proof(
                        true,
                        source,
                        "PROJECT",
                        proof.projectId(),
                        List.of(
                                new AuthorizationDependency(
                                        "RESOURCE", Long.toString(proof.managementVersion())),
                                new AuthorizationDependency(
                                        "SCOPE", Long.toString(proof.ownerSetVersion()))),
                        proof.supportUntil());
            }
            var scope = snapshot(caller, request.resourceId());
            String source = null;
            if (key.startsWith("project.work.")) {
                if (scope.work().projectId() == null
                        || !scope.readable()
                        || !mutable(scope, key.equals("project.work.archive"))) return denied();
                if (ordinaryProjectAction(scope, key.substring("project.".length())))
                    source = "SCOPED_ASSIGNMENT";
                else if (caller.member() && caller.administrator()) source = "SYSTEM_ROLE";
            } else if (key.equals("work.attribution.respond")
                    || key.equals("work.attribution.withdraw")) {
                boolean requestKey = key.equals("work.attribution.respond");
                if (scope.frozen()
                        || !attributions.self(
                                scope.workId(), caller.id(), requestKey, time.instant()))
                    return denied();
                var until =
                        requestKey
                                ? attributions.selfDeadline(
                                        scope.workId(), caller.id(), time.instant())
                                : null;
                if (until != null) time.before(until);
                return new Proof(
                        true,
                        "BASELINE",
                        "WORK",
                        scope.workId(),
                        List.of(
                                new AuthorizationDependency(
                                        "RESOURCE", Long.toString(scope.work().version()))),
                        until);
            } else if (key.equals("work.deletion.hold")) {
                if (caller.member() && caller.administrator()) source = "SYSTEM_ROLE";
            } else if (scope.work().ownerType().equals("PERSONAL") && scope.owner())
                source = "BASELINE";
            else if (caller.member() && caller.administrator()) source = "SYSTEM_ROLE";
            if (source == null) return denied();
            return new Proof(
                    true,
                    source,
                    "WORK",
                    scope.workId(),
                    List.of(
                            new AuthorizationDependency(
                                    "RESOURCE", Long.toString(scope.work().version()))),
                    scope.supportUntil());
        } catch (ApiException denied) {
            if (denied.code() == ApiErrorCode.RESOURCE_NOT_FOUND
                    || denied.code() == ApiErrorCode.PROJECT_READ_ONLY) return denied();
            throw denied;
        }
    }

    @Override
    public void recheck(Facts subject, AuthorizationRequest request, Proof original) {
        if (original.until() != null) time.before(original.until());
        if (!original.equals(resolve(subject, request)))
            throw new ApiException(ApiErrorCode.STATE_CONFLICT);
    }

    private static Proof denied() {
        return new Proof(false, null, null, null, List.of(), null);
    }
}
