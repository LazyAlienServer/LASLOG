package org.las.log.project;

import java.nio.charset.StandardCharsets;
import java.security.*;
import java.sql.SQLException;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.BiFunction;
import java.util.function.Function;
import org.las.log.api.*;
import org.las.log.api.pagination.ProtectedCursor;
import org.las.log.authorization.infrastructure.AuthorizationFactsMapper;
import org.las.log.authorization.infrastructure.AuthorizationFactsMapper.Facts;
import org.las.log.identity.access.*;
import org.las.log.identity.session.*;
import org.las.log.platform.entry.EntryActor;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.server.ServerText;
import org.las.log.time.TimeAuthority;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.transaction.TransactionSystemException;

/** Project-row serialized role governance. No detached explanation is accepted as authority. */
public final class ProjectRoleService {
    public record Guard(boolean confirmed, String managementVersion, String ownerSetVersion) {}

    public record RoleCommand(
            boolean confirmed,
            String managementVersion,
            String ownerSetVersion,
            String name,
            boolean administratorAssignable,
            List<String> capabilities) {}

    public record AdministratorCommand(
            boolean confirmed,
            String managementVersion,
            String ownerSetVersion,
            List<String> capabilities) {}

    public record AssignmentCommand(
            boolean confirmed,
            String managementVersion,
            String ownerSetVersion,
            UUID principalId,
            UUID roleId,
            Instant expiresAt) {}

    public record Role(
            UUID roleId,
            UUID projectId,
            String name,
            boolean administratorAssignable,
            boolean retired,
            String revision,
            List<String> capabilities) {}

    public record AdministratorRole(UUID projectId, String revision, List<String> capabilities) {}

    public record Assignment(
            UUID assignmentId,
            UUID projectId,
            UUID principalId,
            UUID roleId,
            Instant createdAt,
            Instant expiresAt,
            Instant endedAt,
            String revision) {}

    public record AssignmentRow(
            UUID assignmentId,
            UUID projectId,
            UUID principalId,
            UUID roleId,
            Instant createdAt,
            Instant expiresAt,
            Instant endedAt,
            String revision,
            String kind,
            String handle,
            String displayName,
            boolean hasAvatar) {}

    public record Capability(
            String key, String classification, boolean implemented, boolean assignable) {}

    public record AssignmentTarget(
            UUID principalId, String displayName, String handle, boolean hasAvatar, String kind) {}

    public record Page<T>(List<T> items, String nextCursor) {}

    public record Receipt(
            UUID operationId,
            UUID projectId,
            String action,
            UUID targetId,
            String outcome,
            Instant acceptedAt,
            boolean repeated,
            String notificationStatus) {}

    private record Context(EntryActor actor, Facts caller, UUID generation) {}

    private record Target(Facts facts, SsoAccessObservation observation) {}

    public static final Set<String> WORK_CAPABILITIES =
            Set.of(
                    "project.work.create",
                    "project.work.edit",
                    "project.work.publish",
                    "project.work.archive",
                    "project.work.attribution.manage",
                    "project.work.draft.delete");
    private static final Set<String> ADMINISTRATOR_CAPABILITIES =
            Set.of(
                    "project.announcement.manage",
                    "project.poll.manage",
                    "project.member.manage",
                    "project.role_assignment.manage",
                    "project.profile.update",
                    "project.work.create",
                    "project.work.edit",
                    "project.work.publish",
                    "project.work.archive",
                    "project.work.attribution.manage",
                    "project.work.draft.delete");
    private static final List<String> OWNER_CAPABILITIES =
            List.of(
                    "project.role_definition.manage",
                    "project.administrator.manage",
                    "project.owner.manage",
                    "project.visibility.manage",
                    "project.visitor_admission.manage",
                    "project.lifecycle.archive",
                    "project.lifecycle.restore",
                    "project.deletion.request",
                    "project.deletion.cancel",
                    "project.work.deletion.request",
                    "project.work.deletion.cancel");
    private static final List<String> UNAVAILABLE_CAPABILITIES = List.of();
    private final ProjectRoleMapper roles;
    private final ProjectMapper projects;
    private final ProjectMembershipMapper memberships;
    private final EntryMapper entry;
    private final AuthorizationFactsMapper facts;
    private final SessionTokenCustody sessions;
    private final SsoAccessObservationService access;
    private final TimeAuthority time;
    private final ProtectedCursor cursors;
    private final String issuer;

    public ProjectRoleService(
            ProjectRoleMapper roles,
            ProjectMapper projects,
            ProjectMembershipMapper memberships,
            EntryMapper entry,
            AuthorizationFactsMapper facts,
            SessionTokenCustody sessions,
            SsoAccessObservationService access,
            TimeAuthority time,
            ProtectedCursor cursors,
            String issuer) {
        this.roles = roles;
        this.projects = projects;
        this.memberships = memberships;
        this.entry = entry;
        this.facts = facts;
        this.sessions = sessions;
        this.access = access;
        this.time = time;
        this.cursors = cursors;
        this.issuer = issuer;
    }

    public List<Capability> capabilities(EntryActor actor, UUID project) {
        return browser(
                actor,
                List.of(),
                false,
                c -> {
                    authorize(c, project, false, false);
                    var result = new ArrayList<Capability>();
                    for (String key : OWNER_CAPABILITIES)
                        result.add(
                                new Capability(
                                        key,
                                        "OWNER_RESERVED",
                                        org.las.log.authorization.CapabilityCatalog.require(key)
                                                .implemented(),
                                        false));
                    for (String key : ADMINISTRATOR_CAPABILITIES)
                        result.add(
                                new Capability(
                                        key,
                                        WORK_CAPABILITIES.contains(key)
                                                ? "ORDINARY"
                                                : "DELEGABLE_ADMIN",
                                        true,
                                        true));
                    for (String key : UNAVAILABLE_CAPABILITIES)
                        result.add(new Capability(key, "UNAVAILABLE", false, false));
                    for (String key : List.of("project.deletion.hold", "project.suspension.manage"))
                        result.add(new Capability(key, "OWNER_RESERVED", implemented(key), false));
                    result.sort(Comparator.comparing(Capability::key));
                    authorize(c, project, false, false);
                    return List.copyOf(result);
                });
    }

    public Page<Role> roles(EntryActor actor, UUID project, Integer requested, String cursor) {
        int limit = limit(requested);
        return browser(
                actor,
                List.of(),
                false,
                c -> {
                    var scope = authorize(c, project, false, false);
                    var binding = binding(c, project, "PROJECT_ROLES", "ROLE_ASC", limit);
                    var page =
                            cursor == null ? cursors.first(binding) : cursors.read(binding, cursor);
                    var rows =
                            roles.roles(
                                    project,
                                    !scope.owner() && !platform(c),
                                    page.lastId(),
                                    limit + 1);
                    String next = null;
                    if (rows.size() > limit) {
                        rows = rows.subList(0, limit);
                        next = cursors.next(binding, page, "ROLE", rows.getLast().roleId());
                    }
                    var capabilities = new HashMap<UUID, List<String>>();
                    if (!rows.isEmpty())
                        for (var grant :
                                roles.pageCapabilities(
                                        project,
                                        rows.stream().map(ProjectRoleMapper.Role::roleId).toList()))
                            capabilities
                                    .computeIfAbsent(grant.roleId(), ignored -> new ArrayList<>())
                                    .add(grant.capability());
                    var result =
                            rows.stream()
                                    .map(
                                            row ->
                                                    view(
                                                            row,
                                                            capabilities.getOrDefault(
                                                                    row.roleId(), List.of())))
                                    .toList();
                    authorize(c, project, false, false);
                    return new Page<>(result, next);
                });
    }

    public Role role(EntryActor actor, UUID project, UUID id) {
        return browser(
                actor,
                List.of(),
                false,
                c -> {
                    var scope = authorize(c, project, false, false);
                    var row = role(project, id);
                    if (!scope.owner()
                            && !platform(c)
                            && (!row.administratorAssignable() || row.retired())) missing();
                    var result = view(row);
                    authorize(c, project, false, false);
                    return result;
                });
    }

    public AdministratorRole administratorRole(EntryActor actor, UUID project) {
        return browser(
                actor,
                List.of(),
                false,
                c -> {
                    var scope = authorize(c, project, true, false);
                    var result =
                            new AdministratorRole(
                                    project,
                                    Long.toString(scope.project().managementVersion()),
                                    List.copyOf(roles.capabilities(project, null)));
                    authorize(c, project, true, false);
                    return result;
                });
    }

    public Page<AssignmentRow> assignments(
            EntryActor actor,
            UUID project,
            boolean administrator,
            Integer requested,
            String cursor) {
        int limit = limit(requested);
        return browser(
                actor,
                List.of(),
                false,
                c -> {
                    var scope = authorize(c, project, administrator, false);
                    var binding =
                            binding(
                                    c,
                                    project,
                                    administrator ? "PROJECT_ADMINS" : "PROJECT_ROLE_ASSIGNMENTS",
                                    "CREATED_DESC",
                                    limit);
                    var page =
                            cursor == null ? cursors.first(binding) : cursors.read(binding, cursor);
                    Instant last = parse(page.lastTime());
                    var rows =
                            roles.assignmentSummaries(
                                    project,
                                    administrator,
                                    !scope.owner() && !platform(c),
                                    c.caller().id(),
                                    now(),
                                    last,
                                    page.lastId(),
                                    limit + 1);
                    String next = null;
                    if (rows.size() > limit) {
                        rows = rows.subList(0, limit);
                        var end = rows.getLast();
                        next =
                                cursors.next(
                                        binding,
                                        page,
                                        end.createdAt().toString(),
                                        end.assignmentId());
                    }
                    authorize(c, project, administrator, false);
                    return new Page<>(List.copyOf(rows), next);
                });
    }

    public Assignment assignment(EntryActor actor, UUID project, boolean administrator, UUID id) {
        return browser(
                actor,
                List.of(),
                false,
                c -> {
                    var scope = authorize(c, project, administrator, false);
                    var row = assignment(project, id, administrator);
                    assignmentAudience(c, scope, row, administrator);
                    var result = view(row);
                    authorize(c, project, administrator, false);
                    return result;
                });
    }

    public Page<AssignmentTarget> assignmentTargets(
            EntryActor actor, UUID project, Integer requested, String cursor, String q) {
        var search = org.las.log.authorization.CandidateSearch.of(q);
        int limit = limit(requested);
        return browser(
                actor,
                List.of(),
                false,
                c -> {
                    var scope = authorize(c, project, false, true);
                    var binding =
                            new ProtectedCursor.Context(
                                    "PROJECT_ROLE_ASSIGNMENT_TARGETS",
                                    c.caller().id(),
                                    c.actor().login().loginId(),
                                    c.generation(),
                                    "PROJECT:" + project,
                                    (scope.owner() ? "OWNER:" : "DELEGATED:") + search.filter(),
                                    "PRINCIPAL_ASC",
                                    limit);
                    var page =
                            cursor == null ? cursors.first(binding) : cursors.read(binding, cursor);
                    var rows =
                            roles.assignmentTargets(
                                    project,
                                    issuer,
                                    !scope.owner(),
                                    c.caller().id(),
                                    now(),
                                    search,
                                    page.lastId(),
                                    limit + 1);
                    String next = null;
                    if (rows.size() > limit) {
                        rows = rows.subList(0, limit);
                        next =
                                cursors.next(
                                        binding, page, "PRINCIPAL", rows.getLast().principalId());
                    }
                    authorize(c, project, false, true);
                    return new Page<>(List.copyOf(rows), next);
                });
    }

    public Receipt createRole(
            EntryActor actor,
            UUID project,
            RoleCommand command,
            String expected,
            String key,
            String requestId) {
        var guard = guard(command);
        String name = ServerText.text(command.name(), 64, true, false);
        var capabilities = capabilities(command.capabilities(), false);
        return mutate(
                actor,
                project,
                "PROJECT_ROLE_CREATED",
                null,
                guard,
                expected,
                key,
                requestId,
                List.of(),
                List.of(name, command.administratorAssignable(), capabilities),
                (c, scope) -> {
                    UUID id = BusinessIds.at(now());
                    require(
                            roles.insertRole(
                                    new ProjectRoleMapper.Role(
                                            id,
                                            project,
                                            name,
                                            command.administratorAssignable(),
                                            false,
                                            0)));
                    replaceCapabilities(project, id, capabilities);
                    return id;
                });
    }

    public Receipt updateRole(
            EntryActor actor,
            UUID project,
            UUID id,
            RoleCommand command,
            String expected,
            String key,
            String requestId) {
        var guard = guard(command);
        String name = ServerText.text(command.name(), 64, true, false);
        var capabilities = capabilities(command.capabilities(), false);
        return mutate(
                actor,
                project,
                "PROJECT_ROLE_UPDATED",
                id,
                guard,
                expected,
                key,
                requestId,
                List.of(),
                List.of(name, command.administratorAssignable(), capabilities),
                (c, scope) -> {
                    var row = role(project, id);
                    version(row.revision(), expected);
                    if (row.retired()) conflict();
                    require(
                            roles.updateRole(
                                    new ProjectRoleMapper.Role(
                                            id,
                                            project,
                                            name,
                                            command.administratorAssignable(),
                                            false,
                                            row.revision())));
                    replaceCapabilities(project, id, capabilities);
                    return id;
                });
    }

    public Receipt retireRole(
            EntryActor actor,
            UUID project,
            UUID id,
            Guard guard,
            String expected,
            String key,
            String requestId) {
        return mutate(
                actor,
                project,
                "PROJECT_ROLE_RETIRED",
                id,
                guard,
                expected,
                key,
                requestId,
                List.of(),
                List.of(),
                (c, scope) -> {
                    var row = role(project, id);
                    version(row.revision(), expected);
                    if (row.retired()) conflict();
                    Instant at = now();
                    for (var assignment : roles.roleAssignments(project, id, at)) {
                        require(
                                roles.updateAssignment(
                                        assignment, false, assignment.expiresAt(), at));
                        record(
                                c,
                                project,
                                "PROJECT_ROLE_ASSIGNMENT_ENDED",
                                assignment.assignmentId(),
                                requestId,
                                assignment.principalId());
                    }
                    require(
                            roles.updateRole(
                                    new ProjectRoleMapper.Role(
                                            id,
                                            project,
                                            row.name(),
                                            row.administratorAssignable(),
                                            true,
                                            row.revision())));
                    return id;
                });
    }

    public Receipt configureAdministrator(
            EntryActor actor,
            UUID project,
            AdministratorCommand command,
            String expected,
            String key,
            String requestId) {
        if (command == null) invalid();
        var guard =
                new Guard(
                        command.confirmed(),
                        command.managementVersion(),
                        command.ownerSetVersion());
        var capabilities = capabilities(command.capabilities(), true);
        return mutate(
                actor,
                project,
                "PROJECT_ADMINISTRATOR_CONFIGURED",
                project,
                guard,
                expected,
                key,
                requestId,
                List.of(),
                List.of(capabilities),
                (c, scope) -> {
                    replaceCapabilities(project, null, capabilities);
                    return project;
                });
    }

    public Receipt assign(
            EntryActor actor,
            UUID project,
            boolean administrator,
            AssignmentCommand command,
            String expected,
            String key,
            String requestId) {
        assignmentCommand(command, administrator);
        String action = administrator ? "PROJECT_ADMINISTRATOR_APPOINTED" : "PROJECT_ROLE_ASSIGNED";
        var replay =
                grantReplay(actor, project, action, command.principalId(), command, expected, key);
        if (replay != null) return replay;
        var target =
                target(
                        actor,
                        project,
                        administrator,
                        command.principalId(),
                        command.roleId(),
                        null);
        Instant expires = precision(command.expiresAt());
        return mutate(
                actor,
                project,
                action,
                command.principalId(),
                guard(command),
                expected,
                key,
                requestId,
                List.of(target.observation()),
                assignmentFingerprint(command),
                (c, scope) -> {
                    assignmentTarget(
                            c, scope, command.principalId(), command.roleId(), administrator);
                    eligible(target, project);
                    validExpiry(expires);
                    if (roles.effectiveAssignment(
                                    project,
                                    command.principalId(),
                                    command.roleId(),
                                    administrator,
                                    now())
                            != null) conflict();
                    UUID id = BusinessIds.at(now());
                    require(
                            roles.insertAssignment(
                                    new ProjectRoleMapper.Assignment(
                                            id,
                                            project,
                                            command.principalId(),
                                            command.roleId(),
                                            now(),
                                            expires,
                                            null,
                                            0),
                                    administrator));
                    if (expires != null) time.before(expires);
                    return id;
                });
    }

    public Receipt extend(
            EntryActor actor,
            UUID project,
            boolean administrator,
            UUID id,
            AssignmentCommand command,
            String expected,
            String key,
            String requestId) {
        assignmentCommand(command, administrator);
        String action =
                administrator
                        ? "PROJECT_ADMINISTRATOR_EXTENDED"
                        : "PROJECT_ROLE_ASSIGNMENT_EXTENDED";
        var replay = grantReplay(actor, project, action, id, command, expected, key);
        if (replay != null) return replay;
        var target =
                target(actor, project, administrator, command.principalId(), command.roleId(), id);
        Instant expires = precision(command.expiresAt());
        return mutate(
                actor,
                project,
                action,
                id,
                guard(command),
                expected,
                key,
                requestId,
                List.of(target.observation()),
                assignmentFingerprint(command),
                (c, scope) -> {
                    var row = assignment(project, id, administrator);
                    if (!row.principalId().equals(command.principalId())
                            || !Objects.equals(row.roleId(), command.roleId())) missing();
                    assignmentTarget(c, scope, row.principalId(), row.roleId(), administrator);
                    version(row.revision(), expected);
                    live(row);
                    eligible(target, project);
                    validExpiry(expires);
                    if (row.expiresAt() == null
                            || (expires != null && !expires.isAfter(row.expiresAt()))) conflict();
                    time.before(row.expiresAt());
                    require(roles.updateAssignment(row, administrator, expires, null));
                    return id;
                });
    }

    public Receipt revoke(
            EntryActor actor,
            UUID project,
            boolean administrator,
            UUID id,
            Guard guard,
            String expected,
            String key,
            String requestId) {
        String action =
                administrator ? "PROJECT_ADMINISTRATOR_REVOKED" : "PROJECT_ROLE_ASSIGNMENT_REVOKED";
        return mutate(
                actor,
                project,
                action,
                id,
                guard,
                expected,
                key,
                requestId,
                List.of(),
                List.of(),
                (c, scope) -> {
                    var row = assignment(project, id, administrator);
                    assignmentTarget(c, scope, row.principalId(), row.roleId(), administrator);
                    version(row.revision(), expected);
                    live(row);
                    require(roles.updateAssignment(row, administrator, row.expiresAt(), now()));
                    return id;
                });
    }

    private Receipt mutate(
            EntryActor actor,
            UUID project,
            String action,
            UUID target,
            Guard guard,
            String expected,
            String key,
            String requestId,
            List<SsoAccessObservation> observations,
            List<?> payload,
            BiFunction<Context, ProjectMapper.Access, UUID> work) {
        validate(guard);
        if (key == null || !key.matches("[A-Za-z0-9._:-]{8,128}")) invalid();
        String fingerprint = fingerprint(project, action, target, guard, expected, payload);
        return writeBrowser(
                actor,
                observations,
                true,
                c -> {
                    memberships.keyLock(c.caller().id(), key);
                    var replay = replay(c, project, key, fingerprint);
                    if (replay != null) return replay;

                    var locked = memberships.lock(project);
                    if (locked == null) missing();
                    boolean ordinaryAssignment =
                            switch (action) {
                                case "PROJECT_ROLE_ASSIGNED",
                                        "PROJECT_ROLE_ASSIGNMENT_EXTENDED",
                                        "PROJECT_ROLE_ASSIGNMENT_REVOKED" ->
                                        true;
                                default -> false;
                            };
                    var scope = authorize(c, project, !ordinaryAssignment, true);
                    if (!Long.toString(locked.managementVersion()).equals(guard.managementVersion())
                            || !Long.toString(locked.ownerSetVersion())
                                    .equals(guard.ownerSetVersion())) {
                        throw new ApiException(ApiErrorCode.PRECONDITION_FAILED);
                    }
                    switch (action) {
                        case "PROJECT_ROLE_CREATED",
                                "PROJECT_ADMINISTRATOR_CONFIGURED",
                                "PROJECT_ROLE_ASSIGNED",
                                "PROJECT_ADMINISTRATOR_APPOINTED" ->
                                version(locked.managementVersion(), expected);
                        default -> {}
                    }
                    UUID result = work.apply(c, scope);
                    require(memberships.advance(project, now()));
                    UUID recipient =
                            switch (action) {
                                case "PROJECT_ROLE_ASSIGNED",
                                        "PROJECT_ROLE_ASSIGNMENT_EXTENDED",
                                        "PROJECT_ROLE_ASSIGNMENT_REVOKED",
                                        "PROJECT_ADMINISTRATOR_APPOINTED",
                                        "PROJECT_ADMINISTRATOR_EXTENDED",
                                        "PROJECT_ADMINISTRATOR_REVOKED" ->
                                        assignment(project, result, !ordinaryAssignment)
                                                .principalId();
                                default -> null;
                            };
                    record(c, project, action, result, requestId, recipient);
                    var current = memberships.share(project);
                    if (current == null) missing();
                    var operation =
                            new ProjectMembershipMapper.Operation(
                                    BusinessIds.at(now()),
                                    c.caller().id(),
                                    project,
                                    result,
                                    action,
                                    "SUCCEEDED",
                                    current.managementVersion(),
                                    current.ownerSetVersion(),
                                    now(),
                                    retention(now()));
                    require(memberships.operationInsert(operation));
                    require(
                            memberships.keyInsert(
                                    c.caller().id(),
                                    key,
                                    operation.operationId(),
                                    fingerprint,
                                    operation.acceptedAt()));
                    return receipt(operation, false);
                });
    }

    private Receipt replay(Context c, UUID project, String key, String fingerprint) {
        var prior = memberships.key(c.caller().id(), key);
        if (prior == null) return null;
        if (prior.fingerprint() == null
                || !now().isBefore(prior.expiresAt())
                || !prior.fingerprint().equals(fingerprint))
            throw new ApiException(ApiErrorCode.IDEMPOTENCY_CONFLICT);
        time.before(prior.expiresAt());
        var operation = memberships.operation(prior.operationId(), c.caller().id());
        if (operation == null || !project.equals(operation.projectId()))
            throw new ApiException(ApiErrorCode.IDEMPOTENCY_CONFLICT);
        return receipt(operation, true);
    }

    private Receipt grantReplay(
            EntryActor actor,
            UUID project,
            String action,
            UUID target,
            AssignmentCommand command,
            String expected,
            String key) {
        var guard = guard(command);
        validate(guard);
        if (key == null || !key.matches("[A-Za-z0-9._:-]{8,128}")) invalid();
        String fingerprint =
                fingerprint(
                        project, action, target, guard, expected, assignmentFingerprint(command));
        return writeBrowser(
                actor,
                List.of(),
                true,
                c -> {
                    memberships.keyLock(c.caller().id(), key);
                    return replay(c, project, key, fingerprint);
                });
    }

    private ProjectMapper.Access authorize(
            Context c, UUID project, boolean ownerOnly, boolean mutation) {
        var scope =
                projects.access(project, c.caller().id(), c.caller().member(), platform(c), now());
        if (scope == null || !scope.readable() || !c.caller().member()) missing();
        if (!mutation && platform(c)) return scope;
        if (!scope.owner()) {
            if (ownerOnly || !roles.delegated(project, c.caller().id(), now())) missing();
            if (scope.authorityUntil() != null) time.before(scope.authorityUntil());
        }
        if (mutation
                && (memberships.executing(project)
                        || scope.suspended()
                        || !scope.project().lifecycle().equals("ACTIVE")))
            throw new ApiException(ApiErrorCode.PROJECT_READ_ONLY);
        return scope;
    }

    private void assignmentAudience(
            Context c,
            ProjectMapper.Access scope,
            ProjectRoleMapper.Assignment row,
            boolean administrator) {
        if (!scope.owner() && !platform(c))
            assignmentTarget(c, scope, row.principalId(), row.roleId(), administrator);
    }

    private void assignmentTarget(
            Context c,
            ProjectMapper.Access scope,
            UUID principal,
            UUID role,
            boolean administrator) {
        if (!administrator) {
            var definition = role(scope.project().projectId(), role);
            if (!scope.owner() && (definition.retired() || !definition.administratorAssignable()))
                missing();
            if (definition.retired()) conflict();
        }
        if (!scope.owner()
                && (administrator
                        || c.caller().id().equals(principal)
                        || roles.privileged(scope.project().projectId(), principal, now())))
            missing();
    }

    private Target target(
            EntryActor actor,
            UUID project,
            boolean administrator,
            UUID principal,
            UUID role,
            UUID assignmentId) {
        var known =
                writeBrowser(
                        actor,
                        List.of(),
                        false,
                        c -> {
                            var scope = authorize(c, project, administrator, true);
                            if (assignmentId != null) {
                                var row = assignment(project, assignmentId, administrator);
                                if (!row.principalId().equals(principal)
                                        || !Objects.equals(row.roleId(), role)) missing();
                            }
                            assignmentTarget(c, scope, principal, role, administrator);
                            var row = facts.target(principal);
                            if (row == null || !row.entered() || !issuer.equals(row.issuer()))
                                missing();
                            return row;
                        });
        var observed = access.current(known.subject());
        if (!issuer.equals(observed.issuer())) throw new SsoStateUnavailableException();
        return new Target(known, observed);
    }

    private void eligible(Target target, UUID project) {
        facts.shareProfiles(List.of(target.facts().id()));
        var current = facts.targetWithReadiness(target.facts().id());
        if (current == null
                || !current.entered()
                || !current.member()
                || current.terminal()
                || current.suspended()
                || !issuer.equals(current.issuer())
                || !target.facts().subject().equals(current.subject())
                || target.observation().state().decision() != SsoAccessState.Decision.ALLOWED
                || !roles.member(project, current.id())) conflict();
        org.las.log.authorization.PeopleAdmission.requireTarget(
                Boolean.TRUE.equals(current.ready()));
        time.before(target.observation().validUntil());
    }

    private <T> T writeBrowser(
            EntryActor actor,
            List<SsoAccessObservation> observations,
            boolean exclusive,
            Function<Context, T> work) {
        try {
            // The SSO guard owns the transaction; failures can occur after the work returns.
            return browser(actor, observations, exclusive, work);
        } catch (CannotCreateTransactionException failure) {
            if (failure.getCause() instanceof SQLException) {
                throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
            }
            throw failure;
        } catch (TransactionSystemException failure) {
            if (failure.getApplicationException() instanceof RuntimeException original) {
                throw original;
            }
            if (failure.getOriginalException() instanceof SQLException) {
                throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
            }
            throw failure;
        }
    }

    private <T> T browser(
            EntryActor actor,
            List<SsoAccessObservation> extra,
            boolean exclusive,
            Function<Context, T> work) {
        var observed = access.current(actor.subject());
        if (!issuer.equals(actor.issuer()) || !issuer.equals(observed.issuer()))
            throw new SsoStateUnavailableException();
        if (observed.state().decision() != SsoAccessState.Decision.ALLOWED)
            throw new ApiException(ApiErrorCode.SSO_ACCESS_DENIED);
        var observations = new ArrayList<>(extra);
        observations.add(observed);
        return access.withCurrentAll(
                observations,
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
                                    if (!(exclusive ? entry.exclusiveGate() : entry.shareGate()))
                                        unavailable();
                                    var caller = facts.own(issuer, actor.subject());
                                    usable(caller);
                                    facts.shareProfiles(List.of(caller.id()));
                                    caller = facts.ownWithReadiness(issuer, actor.subject());
                                    usable(caller);
                                    org.las.log.authorization.PeopleAdmission.requireCaller(
                                            Boolean.TRUE.equals(caller.ready()));
                                    T value =
                                            work.apply(
                                                    new Context(
                                                            actor,
                                                            caller,
                                                            login.processGeneration()));
                                    var current = facts.own(issuer, actor.subject());
                                    usable(current);
                                    for (var observation : observations)
                                        time.before(observation.validUntil());
                                    return value;
                                }));
    }

    private void record(Context c, UUID project, String action, UUID target, String requestId) {
        record(
                c,
                project,
                action,
                target,
                requestId,
                target != null && facts.target(target) != null ? target : null);
    }

    private void record(
            Context c, UUID project, String action, UUID target, String requestId, UUID recipient) {
        Instant at = now();
        UUID event = BusinessIds.at(at);
        require(
                entry.audit(
                        new EntryMapper.Audit(
                                event,
                                c.actor().issuer(),
                                c.actor().subject(),
                                action,
                                project,
                                "SUCCEEDED",
                                "MANAGEMENT_CONFIRMED",
                                null,
                                null,
                                requestId,
                                at,
                                retention(at))));
        require(
                memberships.change(
                        event,
                        project,
                        c.caller().id(),
                        action,
                        target,
                        "MANAGEMENT_CONFIRMED",
                        at,
                        retention(at)));
        var recipients = new TreeSet<>(memberships.owners(project));
        if (recipient != null) recipients.add(recipient);
        for (UUID principal : recipients)
            require(entry.notify(event, principal, "PROJECT_ROLE_CHANGED", at));
    }

    private void replaceCapabilities(UUID project, UUID role, List<String> values) {
        int count = roles.capabilities(project, role).size();
        if (roles.clearCapabilities(project, role) != count) unavailable();
        for (String capability : values) require(roles.insertCapability(project, role, capability));
    }

    private Role view(ProjectRoleMapper.Role row) {
        return view(row, roles.capabilities(row.projectId(), row.roleId()));
    }

    private static Role view(ProjectRoleMapper.Role row, List<String> capabilities) {
        return new Role(
                row.roleId(),
                row.projectId(),
                row.name(),
                row.administratorAssignable(),
                row.retired(),
                Long.toString(row.revision()),
                List.copyOf(capabilities));
    }

    private static Assignment view(ProjectRoleMapper.Assignment row) {
        return new Assignment(
                row.assignmentId(),
                row.projectId(),
                row.principalId(),
                row.roleId(),
                row.createdAt(),
                row.expiresAt(),
                row.endedAt(),
                Long.toString(row.revision()));
    }

    private ProjectRoleMapper.Role role(UUID project, UUID id) {
        var row = roles.role(project, id);
        if (row == null) missing();
        return row;
    }

    private ProjectRoleMapper.Assignment assignment(UUID project, UUID id, boolean administrator) {
        var row = roles.assignment(project, id, administrator);
        if (row == null) missing();
        return row;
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

    private ProtectedCursor.Context binding(
            Context c, UUID project, String purpose, String order, int limit) {
        return new ProtectedCursor.Context(
                purpose,
                c.caller().id(),
                c.actor().login().loginId(),
                c.generation(),
                "PROJECT:" + project,
                "",
                order,
                limit);
    }

    private static List<String> capabilities(List<String> values, boolean administrator) {
        if (values == null
                || values.stream().anyMatch(Objects::isNull)
                || new HashSet<>(values).size() != values.size()) invalid();
        if (!(administrator ? ADMINISTRATOR_CAPABILITIES : WORK_CAPABILITIES).containsAll(values))
            invalid();
        return values.stream().sorted().toList();
    }

    private static boolean implemented(String key) {
        return switch (key) {
            case "project.role_definition.manage",
                    "project.administrator.manage",
                    "project.owner.manage",
                    "project.visibility.manage",
                    "project.visitor_admission.manage",
                    "project.lifecycle.archive",
                    "project.lifecycle.restore",
                    "project.deletion.request",
                    "project.deletion.cancel",
                    "project.deletion.hold",
                    "project.suspension.manage" ->
                    org.las.log.authorization.CapabilityCatalog.require(key).implemented();
            default -> false;
        };
    }

    private static Guard guard(RoleCommand command) {
        if (command == null) invalid();
        return new Guard(
                command.confirmed(), command.managementVersion(), command.ownerSetVersion());
    }

    private static Guard guard(AssignmentCommand command) {
        if (command == null) invalid();
        return new Guard(
                command.confirmed(), command.managementVersion(), command.ownerSetVersion());
    }

    private static void assignmentCommand(AssignmentCommand command, boolean administrator) {
        if (command == null
                || command.principalId() == null
                || (administrator ? command.roleId() != null : command.roleId() == null)) invalid();
        validate(guard(command));
    }

    private static List<String> assignmentFingerprint(AssignmentCommand command) {
        return Arrays.asList(
                command.principalId().toString(),
                Objects.toString(command.roleId(), null),
                Objects.toString(precision(command.expiresAt()), null));
    }

    private static void validate(Guard guard) {
        if (guard == null
                || !guard.confirmed()
                || !decimal(guard.managementVersion())
                || !decimal(guard.ownerSetVersion())) invalid();
    }

    private static boolean decimal(String value) {
        if (value == null || !value.matches("0|[1-9][0-9]{0,18}")) return false;
        try {
            return Long.parseLong(value) >= 0;
        } catch (NumberFormatException invalid) {
            return false;
        }
    }

    private static String fingerprint(
            UUID project,
            String action,
            UUID target,
            Guard guard,
            String expected,
            List<?> payload) {
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            fingerprintPart(
                    digest,
                    Arrays.asList(
                            project,
                            action,
                            target,
                            guard.managementVersion(),
                            guard.ownerSetVersion(),
                            expected,
                            payload));
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static void fingerprintPart(MessageDigest digest, Object value) {
        if (value instanceof List<?> list) {
            digest.update((byte) 1);
            for (Object part : list) fingerprintPart(digest, part);
            digest.update((byte) 2);
        } else {
            digest.update((byte) (value == null ? 3 : 4));
            if (value != null) {
                byte[] bytes = value.toString().getBytes(StandardCharsets.UTF_8);
                int length = bytes.length;
                digest.update((byte) (length >>> 24));
                digest.update((byte) (length >>> 16));
                digest.update((byte) (length >>> 8));
                digest.update((byte) length);
                digest.update(bytes);
            }
        }
    }

    private static void version(long revision, String expected) {
        new ResourceVersion(revision).requireIfMatch(expected);
        if (revision == Long.MAX_VALUE) unavailable();
    }

    private void live(ProjectRoleMapper.Assignment row) {
        if (row.endedAt() != null || (row.expiresAt() != null && !now().isBefore(row.expiresAt())))
            conflict();
        if (row.expiresAt() != null) time.before(row.expiresAt());
    }

    private void validExpiry(Instant expires) {
        if (expires != null && !now().isBefore(expires)) invalid();
    }

    private static int limit(Integer requested) {
        int result = requested == null ? 20 : requested;
        if (result < 1 || result > 100) throw new ApiException(ApiErrorCode.VALIDATION_FAILED);
        return result;
    }

    private static Instant parse(String value) {
        try {
            return value == null ? null : Instant.parse(value);
        } catch (DateTimeException invalid) {
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        }
    }

    private static boolean platform(Context c) {
        return c.caller().member() && c.caller().administrator();
    }

    private static Instant precision(Instant value) {
        return value == null ? null : value.truncatedTo(ChronoUnit.MICROS);
    }

    private Instant now() {
        return precision(time.instant());
    }

    private static Instant retention(Instant at) {
        return at.atOffset(ZoneOffset.UTC).plusYears(2).toInstant();
    }

    private static void usable(Facts row) {
        if (row == null || !row.entered()) throw new ApiException(ApiErrorCode.ACCESS_DENIED);
        if (row.terminal()) throw new ApiException(ApiErrorCode.SSO_ACCESS_DENIED);
        if (row.suspended()) throw new ApiException(ApiErrorCode.PLATFORM_ACCESS_SUSPENDED);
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

    private static void unavailable() {
        throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }
}
