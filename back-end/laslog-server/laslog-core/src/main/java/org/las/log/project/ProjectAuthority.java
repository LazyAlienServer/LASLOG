package org.las.log.project;

import java.time.*;
import java.util.*;
import org.las.log.api.*;
import org.las.log.authorization.*;
import org.las.log.authorization.AuthorizationSubjects.Facts;
import org.las.log.server.ServerText;
import org.las.log.time.TimeAuthority;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Project source candidates inside the caller's pinned transaction, never detached authorization.
 */
public final class ProjectAuthority implements DomainAuthority {
    private static final Set<String> CAPABILITIES =
            Set.of(
                    "project.create",
                    "project.profile.update",
                    "project.member.manage",
                    "project.member_invitation.respond",
                    "project.membership.leave",
                    "project.role_assignment.manage",
                    "project.role_definition.manage",
                    "project.administrator.manage",
                    "project.owner.manage",
                    "project.visibility.manage",
                    "project.visitor_admission.manage",
                    "project.lifecycle.archive",
                    "project.lifecycle.restore",
                    "project.deletion.request",
                    "project.deletion.cancel",
                    "project.deletion.hold",
                    "project.suspension.manage",
                    "project.audit.read",
                    "project.announcement.manage",
                    "project.poll.manage");
    private static final Set<String> SELF_CAPABILITIES =
            Set.of("project.member_invitation.respond", "project.membership.leave");
    private static final Set<String> OWNER_CAPABILITIES =
            Set.of(
                    "project.role_definition.manage",
                    "project.administrator.manage",
                    "project.owner.manage",
                    "project.visibility.manage",
                    "project.visitor_admission.manage",
                    "project.lifecycle.archive",
                    "project.lifecycle.restore",
                    "project.deletion.request",
                    "project.deletion.cancel");
    private static final Set<String> PLATFORM_CAPABILITIES =
            Set.of("project.deletion.hold", "project.suspension.manage");
    private static final Set<String> INTERVENTION_CONTEXTS =
            Set.of("VIOLATION", "SECURITY_EVENT", "OWNER_UNAVAILABLE", "DISPUTE", "OWNER_REQUEST");
    private final ProjectMapper projects;
    private final ProjectMembershipMapper memberships;
    private final ProjectVisibilityMapper visibility;
    private final ProjectWorkCapabilityMapper workCapabilities;
    private final TimeAuthority time;

    public ProjectAuthority(
            ProjectMapper projects,
            ProjectMembershipMapper memberships,
            ProjectVisibilityMapper visibility,
            ProjectWorkCapabilityMapper workCapabilities,
            TimeAuthority time) {
        this.projects = projects;
        this.memberships = memberships;
        this.visibility = visibility;
        this.workCapabilities = workCapabilities;
        this.time = time;
    }

    /**
     * In-process snapshot only. Callers own current SSO/login/platform pinning and final resource
     * checks.
     */
    public record ScopeProof(
            Facts subject,
            ProjectMapper.Access access,
            boolean childVisitorAdmitted,
            String capability,
            InterventionContext intervention) {}

    public record InterventionContext(String context, String reason) {}

    /** Caller-visible evidence for the explanation; the full snapshot stays in this owner. */
    public sealed interface WorkScopeProof permits CheckedWorkScope {
        UUID projectId();

        long managementVersion();

        long ownerSetVersion();

        Instant supportUntil();
    }

    private record CheckedWorkScope(
            Facts subject,
            ProjectMapper.Access access,
            ProjectWorkCapabilityMapper.Support support,
            String capability,
            boolean mutable,
            InterventionContext intervention,
            boolean managerRead)
            implements WorkScopeProof {
        public UUID projectId() {
            return access.projectId();
        }

        public long managementVersion() {
            return access.project().managementVersion();
        }

        public long ownerSetVersion() {
            return access.project().ownerSetVersion();
        }

        public Instant supportUntil() {
            return support == null ? null : support.until();
        }
    }

    public WorkScopeProof requireWorkCapability(
            Facts subject,
            UUID projectId,
            String capability,
            boolean mutation,
            InterventionContext intervention) {
        transaction();
        if (!Set.of(
                        "project.work.create",
                        "project.work.edit",
                        "project.work.publish",
                        "project.work.archive",
                        "project.work.attribution.manage",
                        "project.work.draft.delete",
                        "project.work.deletion.request",
                        "project.work.deletion.cancel")
                .contains(capability)) invalid();
        var current = workSnapshot(subject, projectId);
        if (!current.readable() || !subject.member()) missing();
        var support =
                workCapabilities.support(
                        projectId,
                        subject.id(),
                        subject.member(),
                        capability,
                        false,
                        time.instant());
        if (intervention != null) {
            validateIntervention(intervention);
            if (!platform(subject)) throw new ApiException(ApiErrorCode.ACCESS_DENIED);
        } else if (capability.equals("project.work.deletion.request")
                || capability.equals("project.work.deletion.cancel")) {
            if (!current.owner()) missing();
        } else if (support == null || !support.supported()) missing();
        if (memberships.executing(projectId)) readOnly();
        if (mutation) mutable(current);
        if (support != null && support.until() != null) time.before(support.until());
        return new CheckedWorkScope(
                subject, current, support, capability, mutation, intervention, false);
    }

    public void recheckWorkCapability(Facts subject, WorkScopeProof proof) {
        var original = (CheckedWorkScope) proof;
        if (original == null || original.managerRead()) invalid();
        if (original.supportUntil() != null) time.before(original.supportUntil());
        if (!original.equals(
                requireWorkCapability(
                        subject,
                        original.access().projectId(),
                        original.capability(),
                        original.mutable(),
                        original.intervention()))) conflict();
    }

    public WorkScopeProof requireWorkManagerRead(Facts subject, UUID projectId) {
        var current = workSnapshot(subject, projectId);
        if (!current.readable() || !subject.member()) missing();
        var support =
                workCapabilities.support(
                        projectId, subject.id(), subject.member(), null, true, time.instant());
        if (!platform(subject) && !current.owner() && (support == null || !support.supported()))
            missing();
        if (support != null && support.until() != null) time.before(support.until());
        return new CheckedWorkScope(subject, current, support, null, false, null, true);
    }

    public void recheckWorkManagerRead(Facts subject, WorkScopeProof proof) {
        var original = (CheckedWorkScope) proof;
        if (original == null || !original.managerRead()) invalid();
        if (original.supportUntil() != null) time.before(original.supportUntil());
        if (!original.equals(requireWorkManagerRead(subject, original.access().projectId())))
            conflict();
    }

    private ProjectMapper.Access workSnapshot(Facts subject, UUID projectId) {
        var current = snapshot(subject, projectId);
        return new ProjectMapper.Access(
                current.projectId(),
                current.project(),
                current.owner(),
                current.member(),
                false,
                false,
                current.readable(),
                current.suspended(),
                null,
                false);
    }

    public ScopeProof requireRead(Facts subject, UUID projectId, boolean childVisitorAdmitted) {
        var current = snapshot(subject, projectId);
        readable(subject, current, childVisitorAdmitted);
        deadline(current);
        return new ScopeProof(subject, current, childVisitorAdmitted, null, null);
    }

    public void recheckRead(Facts subject, ScopeProof original) {
        transaction();
        if (original == null || original.capability() != null) invalid();
        same(
                original,
                requireRead(
                        subject,
                        original.access().project().projectId(),
                        original.childVisitorAdmitted()));
    }

    /**
     * Current project membership, not public read, visitor assignment or inherited platform review.
     */
    public ScopeProof requireMember(Facts subject, UUID projectId) {
        var current = snapshot(subject, projectId);
        if (!current.member()) missing();
        mutable(current);
        deadline(current);
        return new ScopeProof(subject, current, false, "PROJECT_MEMBERSHIP", null);
    }

    public void recheckMember(Facts subject, ScopeProof original) {
        transaction();
        if (original == null || !"PROJECT_MEMBERSHIP".equals(original.capability())) invalid();
        same(original, requireMember(subject, original.access().project().projectId()));
    }

    /**
     * Only actual release capabilities; this check does not execute or replace command-specific
     * validation.
     */
    public ScopeProof requireCapability(
            Facts subject, UUID projectId, String capability, InterventionContext intervention) {
        transaction();
        var definition = CapabilityCatalog.require(capability);
        if (!definition.implemented()
                || definition.scopeType() != CapabilityCatalog.Scope.PROJECT
                || !capabilities().contains(capability)) invalid();
        if (intervention != null) validateIntervention(intervention);
        var current = snapshot(subject, projectId);
        boolean platform = platform(subject);
        boolean allowed = false;
        if (intervention != null) {
            if (!platform) throw new ApiException(ApiErrorCode.ACCESS_DENIED);
            allowed = !SELF_CAPABILITIES.contains(capability);
        } else
            allowed =
                    switch (capability) {
                        case "project.member.manage" -> current.memberManage();
                        case "project.role_assignment.manage" ->
                                current.owner()
                                        || (current.administrator()
                                                && memberships.delegated(
                                                        projectId,
                                                        "project.role_assignment.manage"));
                        case "project.profile.update" -> current.profileUpdate();
                        case "project.announcement.manage" ->
                                current.owner()
                                        || (current.administrator()
                                                && memberships.delegated(
                                                        projectId, "project.announcement.manage"));
                        case "project.poll.manage" ->
                                current.owner()
                                        || (current.administrator()
                                                && memberships.delegated(
                                                        projectId, "project.poll.manage"));
                        case "project.member_invitation.respond" ->
                                memberships.invited(projectId, subject.id(), time.instant());
                        case "project.membership.leave" -> current.member() && !current.owner();
                        case "project.deletion.hold", "project.suspension.manage" -> false;
                        case "project.audit.read" -> current.owner() || platform;
                        default -> current.owner();
                    };
        if (!allowed) missing();
        if (!capability.equals("project.member_invitation.respond") && !current.readable())
            missing();
        if (!capability.equals("project.audit.read")) {
            if (memberships.executing(projectId)) readOnly();
            switch (capability) {
                case "project.suspension.manage",
                        "project.deletion.hold",
                        "project.deletion.cancel",
                        "project.deletion.request" -> {}
                case "project.lifecycle.restore" -> {
                    if (current.suspended()) readOnly();
                    if (!current.project().lifecycle().equals("ARCHIVED")) conflict();
                }
                default -> mutable(current);
            }
        }
        deadline(current);
        return new ScopeProof(subject, current, false, capability, intervention);
    }

    public void recheckCapability(Facts subject, ScopeProof original) {
        transaction();
        if (original == null
                || original.capability() == null
                || original.capability().equals("PROJECT_MEMBERSHIP")) invalid();
        same(
                original,
                requireCapability(
                        subject,
                        original.access().project().projectId(),
                        original.capability(),
                        original.intervention()));
    }

    private ProjectMapper.Access snapshot(Facts subject, UUID projectId) {
        transaction();
        if (subject == null || !subject.entered())
            throw new ApiException(ApiErrorCode.ACCESS_DENIED);
        if (subject.terminal()) throw new ApiException(ApiErrorCode.SSO_ACCESS_DENIED);
        if (subject.suspended()) throw new ApiException(ApiErrorCode.PLATFORM_ACCESS_SUSPENDED);
        if (projectId == null) invalid();
        var current =
                projects.access(
                        projectId,
                        subject.id(),
                        subject.member(),
                        platform(subject),
                        time.instant());
        if (current == null) missing();
        return current;
    }

    private static void readable(
            Facts subject, ProjectMapper.Access current, boolean childVisitorAdmitted) {
        if (!current.readable()) missing();
        boolean base =
                platform(subject)
                        || current.owner()
                        || (subject.member()
                                && (current.member()
                                        || current.project()
                                                .visibility()
                                                .equals("MEMBER_VISIBLE")));
        if (!base && !childVisitorAdmitted) missing();
    }

    private void mutable(ProjectMapper.Access current) {
        if (current.suspended()
                || !current.project().lifecycle().equals("ACTIVE")
                || memberships.executing(current.project().projectId())) readOnly();
    }

    private void deadline(ProjectMapper.Access current) {
        if (current.authorityUntil() != null) time.before(current.authorityUntil());
    }

    private void same(ScopeProof original, ScopeProof current) {
        if (original.access().authorityUntil() != null)
            time.before(original.access().authorityUntil());
        if (!original.equals(current)) conflict();
    }

    private static void transaction() {
        if (!TransactionSynchronizationManager.isActualTransactionActive())
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }

    private static boolean platform(Facts subject) {
        return subject.member() && subject.administrator();
    }

    private static void validateIntervention(InterventionContext intervention) {
        if (intervention.context() == null
                || !INTERVENTION_CONTEXTS.contains(intervention.context())) invalid();
        ServerText.text(intervention.reason(), 512, true, false);
    }

    private static void missing() {
        throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
    }

    private static void invalid() {
        throw new ApiException(ApiErrorCode.INVALID_REQUEST);
    }

    private static void readOnly() {
        throw new ApiException(ApiErrorCode.PROJECT_READ_ONLY);
    }

    private static void conflict() {
        throw new ApiException(ApiErrorCode.STATE_CONFLICT);
    }

    @Override
    public Set<String> capabilities() {
        return CAPABILITIES;
    }

    @Override
    public Proof resolve(Facts subject, AuthorizationRequest request) {
        if (subject == null || !subject.entered() || subject.terminal() || subject.suspended())
            return denied();
        if (request.capability().equals("project.create")) {
            var restriction = visibility.restriction(subject.id());
            boolean blocked =
                    restriction != null
                            && restriction.imposed()
                            && (restriction.until() == null
                                    || time.instant().isBefore(restriction.until()));
            return subject.member() && !blocked
                    ? new Proof(true, "MEMBERSHIP", "PLATFORM", null, List.of(), null)
                    : denied();
        }
        var current =
                projects.access(
                        request.resourceId(),
                        subject.id(),
                        subject.member(),
                        subject.member() && subject.administrator(),
                        time.instant());
        if (current == null) return denied();
        String source = null;
        if (request.capability().equals("project.member.manage")) {
            if (current.readable()
                    && !current.suspended()
                    && current.project().lifecycle().equals("ACTIVE")) {
                if (current.memberManage()) source = "SCOPED_ASSIGNMENT";
                else if (subject.member() && subject.administrator()) source = "SYSTEM_ROLE";
            }
        } else if (request.capability().equals("project.membership.leave")) {
            if (current.member() || current.owner()) source = "BASELINE";
        } else if (request.capability().equals("project.member_invitation.respond")) {
            if (memberships.invited(request.resourceId(), subject.id(), time.instant()))
                source = "BASELINE";
        } else if (request.capability().equals("project.role_assignment.manage")) {
            if (current.readable()
                    && !current.suspended()
                    && current.project().lifecycle().equals("ACTIVE")) {
                if (current.owner()
                        || (current.administrator()
                                && memberships.delegated(
                                        request.resourceId(), "project.role_assignment.manage")))
                    source = "SCOPED_ASSIGNMENT";
                else if (subject.member() && subject.administrator()) source = "SYSTEM_ROLE";
            }
        } else if (request.capability().equals("project.profile.update")) {
            if (current.readable()
                    && !current.suspended()
                    && current.project().lifecycle().equals("ACTIVE")) {
                if (current.profileUpdate()) source = "SCOPED_ASSIGNMENT";
                else if (subject.member() && subject.administrator()) source = "SYSTEM_ROLE";
            }
        } else if (OWNER_CAPABILITIES.contains(request.capability())) {
            if (current.owner() && current.readable()) source = "SCOPED_ASSIGNMENT";
        } else if (PLATFORM_CAPABILITIES.contains(request.capability())) {
            if (subject.member() && subject.administrator() && current.readable())
                source = "SYSTEM_ROLE";
        } else if (request.capability().equals("project.audit.read")) {
            if (current.owner() && current.readable()) source = "SCOPED_ASSIGNMENT";
            else if (subject.member() && subject.administrator() && current.readable())
                source = "SYSTEM_ROLE";
        }
        if (source == null) return denied();
        var row = current.project();
        return new Proof(
                true,
                source,
                "PROJECT",
                row.projectId(),
                List.of(
                        new AuthorizationDependency(
                                "RESOURCE", Long.toString(row.managementVersion())),
                        new AuthorizationDependency("SCOPE", Long.toString(row.ownerSetVersion()))),
                current.authorityUntil());
    }

    @Override
    public void recheck(Facts subject, AuthorizationRequest request, Proof original) {
        if (!original.equals(resolve(subject, request)))
            throw new ApiException(ApiErrorCode.STATE_CONFLICT);
        if (original.until() != null) time.before(original.until());
    }

    private static Proof denied() {
        return new Proof(false, null, null, null, List.of(), null);
    }
}
