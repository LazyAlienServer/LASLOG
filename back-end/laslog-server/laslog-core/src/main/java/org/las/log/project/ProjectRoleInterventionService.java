package org.las.log.project;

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
import org.las.log.platform.entry.EntryActor;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.server.ServerText;
import org.las.log.time.TimeAuthority;

/** Explicit platform intervention, never an impersonated owner or ordinary role permit. */
public final class ProjectRoleInterventionService {
    public record Intervention(String context, String reason) {}

    private record Context(EntryActor actor, Facts caller) {}

    private record Target(Facts principal, SsoAccessObservation observation) {}

    private static final Set<String> CONTEXTS =
            Set.of("VIOLATION", "SECURITY_EVENT", "OWNER_UNAVAILABLE", "DISPUTE", "OWNER_REQUEST");
    private final ProjectRoleMapper roles;
    private final ProjectMapper projects;
    private final ProjectMembershipMapper members;
    private final EntryMapper entry;
    private final AuthorizationSubjects facts;
    private final SessionTokenCustody sessions;
    private final SsoAccessObservationService access;
    private final TimeAuthority time;
    private final String issuer;

    public ProjectRoleInterventionService(
            ProjectRoleMapper roles,
            ProjectMapper projects,
            ProjectMembershipMapper members,
            EntryMapper entry,
            AuthorizationSubjects facts,
            SessionTokenCustody sessions,
            SsoAccessObservationService access,
            TimeAuthority time,
            String issuer) {
        this.roles = roles;
        this.projects = projects;
        this.members = members;
        this.entry = entry;
        this.facts = facts;
        this.sessions = sessions;
        this.access = access;
        this.time = time;
        this.issuer = issuer;
    }

    public ProjectRoleService.Receipt createRole(
            EntryActor actor,
            UUID project,
            ProjectRoleService.RoleCommand body,
            Intervention intervention,
            String match,
            String key,
            String request) {
        var guard = ProjectRoleWriteRules.guard(body);
        String name = ProjectRoleWriteRules.roleName(body.name());
        var capabilities = ProjectRoleWriteRules.capabilities(body.capabilities(), false);
        var intent = intent(intervention);
        String hash =
                ProjectRoleFingerprint.intervention(
                        project,
                        "ROLE_CREATE",
                        null,
                        guard,
                        match,
                        intent,
                        List.of(name, body.administratorAssignable(), capabilities));
        return command(
                actor,
                project,
                guard,
                match,
                key,
                hash,
                intent,
                request,
                List.of(),
                true,
                c -> {
                    UUID id = BusinessIds.at(now());
                    require(
                            roles.insertRole(
                                    new ProjectRoleMapper.Role(
                                            id,
                                            project,
                                            name,
                                            body.administratorAssignable(),
                                            false,
                                            0)));
                    ProjectRoleService.replaceCapabilities(roles, project, id, capabilities);
                    return complete(c, project, "PROJECT_ROLE_CREATED", id, null, intent, request);
                });
    }

    public ProjectRoleService.Receipt updateRole(
            EntryActor actor,
            UUID project,
            UUID role,
            ProjectRoleService.RoleCommand body,
            Intervention intervention,
            String match,
            String key,
            String request) {
        var guard = ProjectRoleWriteRules.guard(body);
        String name = ProjectRoleWriteRules.roleName(body.name());
        var capabilities = ProjectRoleWriteRules.capabilities(body.capabilities(), false);
        var intent = intent(intervention);
        String hash =
                ProjectRoleFingerprint.intervention(
                        project,
                        "ROLE_UPDATE",
                        role,
                        guard,
                        match,
                        intent,
                        List.of(name, body.administratorAssignable(), capabilities));
        return command(
                actor,
                project,
                guard,
                match,
                key,
                hash,
                intent,
                request,
                List.of(),
                false,
                c -> {
                    var row = role(project, role);
                    version(row.revision(), match);
                    if (row.retired()) conflict();
                    require(
                            roles.updateRole(
                                    new ProjectRoleMapper.Role(
                                            role,
                                            project,
                                            name,
                                            body.administratorAssignable(),
                                            false,
                                            row.revision())));
                    ProjectRoleService.replaceCapabilities(roles, project, role, capabilities);
                    return complete(
                            c, project, "PROJECT_ROLE_UPDATED", role, null, intent, request);
                });
    }

    public ProjectRoleService.Receipt retireRole(
            EntryActor actor,
            UUID project,
            UUID role,
            ProjectRoleService.Guard guard,
            Intervention intervention,
            String match,
            String key,
            String request) {
        var intent = intent(intervention);
        String hash =
                ProjectRoleFingerprint.intervention(
                        project, "ROLE_RETIRE", role, guard, match, intent, List.of());
        return command(
                actor,
                project,
                guard,
                match,
                key,
                hash,
                intent,
                request,
                List.of(),
                false,
                c -> {
                    var row = role(project, role);
                    version(row.revision(), match);
                    if (row.retired()) conflict();
                    Instant at = now();
                    for (var assignment : roles.roleAssignments(project, role, at)) {
                        require(
                                roles.updateAssignment(
                                        assignment, false, assignment.expiresAt(), at));
                        record(
                                c,
                                project,
                                "PROJECT_ROLE_ASSIGNMENT_ENDED",
                                assignment.assignmentId(),
                                assignment.principalId(),
                                intent,
                                request);
                    }
                    require(
                            roles.updateRole(
                                    new ProjectRoleMapper.Role(
                                            role,
                                            project,
                                            row.name(),
                                            row.administratorAssignable(),
                                            true,
                                            row.revision())));
                    return complete(
                            c, project, "PROJECT_ROLE_RETIRED", role, null, intent, request);
                });
    }

    public ProjectRoleService.Receipt configureAdministrator(
            EntryActor actor,
            UUID project,
            ProjectRoleService.AdministratorCommand body,
            Intervention intervention,
            String match,
            String key,
            String request) {
        if (body == null) invalid();
        var guard =
                new ProjectRoleService.Guard(
                        body.confirmed(), body.managementVersion(), body.ownerSetVersion());
        var capabilities = ProjectRoleWriteRules.capabilities(body.capabilities(), true);
        var intent = intent(intervention);
        String hash =
                ProjectRoleFingerprint.intervention(
                        project,
                        "ADMIN_CONFIGURE",
                        project,
                        guard,
                        match,
                        intent,
                        List.of(capabilities));
        return command(
                actor,
                project,
                guard,
                match,
                key,
                hash,
                intent,
                request,
                List.of(),
                true,
                c -> {
                    ProjectRoleService.replaceCapabilities(roles, project, null, capabilities);
                    return complete(
                            c,
                            project,
                            "PROJECT_ADMINISTRATOR_CONFIGURED",
                            project,
                            null,
                            intent,
                            request);
                });
    }

    public ProjectRoleService.Receipt assign(
            EntryActor actor,
            UUID project,
            boolean administrator,
            ProjectRoleService.AssignmentCommand body,
            Intervention intervention,
            String match,
            String key,
            String request) {
        var guard = ProjectRoleWriteRules.assignmentCommand(body, administrator);
        var intent = intent(intervention);
        String hash =
                ProjectRoleFingerprint.intervention(
                        project,
                        administrator ? "ADMIN_APPOINT" : "ROLE_ASSIGN",
                        body.principalId(),
                        guard,
                        match,
                        intent,
                        ProjectRoleFingerprint.assignment(body));
        var replay = replayPreflight(actor, project, key, hash);
        if (replay != null) return replay;
        var target = target(actor, project, administrator, body, null);
        return command(
                actor,
                project,
                guard,
                match,
                key,
                hash,
                intent,
                request,
                List.of(target.observation()),
                true,
                c -> {
                    definition(project, body.roleId(), administrator);
                    eligible(target, project);
                    Instant expires = precision(body.expiresAt());
                    expiry(expires);
                    if (roles.effectiveAssignment(
                                    project,
                                    body.principalId(),
                                    body.roleId(),
                                    administrator,
                                    now())
                            != null) conflict();
                    UUID id = BusinessIds.at(now());
                    require(
                            roles.insertAssignment(
                                    new ProjectRoleMapper.Assignment(
                                            id,
                                            project,
                                            body.principalId(),
                                            body.roleId(),
                                            now(),
                                            expires,
                                            null,
                                            0),
                                    administrator));
                    if (expires != null) time.before(expires);
                    return complete(
                            c,
                            project,
                            administrator
                                    ? "PROJECT_ADMINISTRATOR_APPOINTED"
                                    : "PROJECT_ROLE_ASSIGNED",
                            id,
                            body.principalId(),
                            intent,
                            request);
                });
    }

    public ProjectRoleService.Receipt extend(
            EntryActor actor,
            UUID project,
            boolean administrator,
            UUID assignment,
            ProjectRoleService.AssignmentCommand body,
            Intervention intervention,
            String match,
            String key,
            String request) {
        var guard = ProjectRoleWriteRules.assignmentCommand(body, administrator);
        var intent = intent(intervention);
        String hash =
                ProjectRoleFingerprint.intervention(
                        project,
                        administrator ? "ADMIN_EXTEND" : "ROLE_EXTEND",
                        assignment,
                        guard,
                        match,
                        intent,
                        ProjectRoleFingerprint.assignment(body));
        var replay = replayPreflight(actor, project, key, hash);
        if (replay != null) return replay;
        var target = target(actor, project, administrator, body, assignment);
        return command(
                actor,
                project,
                guard,
                match,
                key,
                hash,
                intent,
                request,
                List.of(target.observation()),
                false,
                c -> {
                    var row = assignment(project, assignment, administrator);
                    binding(row, body);
                    definition(project, row.roleId(), administrator);
                    version(row.revision(), match);
                    live(row);
                    eligible(target, project);
                    Instant expires = precision(body.expiresAt());
                    expiry(expires);
                    if (row.expiresAt() == null
                            || (expires != null && !expires.isAfter(row.expiresAt()))) conflict();
                    require(roles.updateAssignment(row, administrator, expires, null));
                    return complete(
                            c,
                            project,
                            administrator
                                    ? "PROJECT_ADMINISTRATOR_EXTENDED"
                                    : "PROJECT_ROLE_ASSIGNMENT_EXTENDED",
                            assignment,
                            row.principalId(),
                            intent,
                            request);
                });
    }

    public ProjectRoleService.Receipt revoke(
            EntryActor actor,
            UUID project,
            boolean administrator,
            UUID assignment,
            ProjectRoleService.Guard guard,
            Intervention intervention,
            String match,
            String key,
            String request) {
        var intent = intent(intervention);
        String hash =
                ProjectRoleFingerprint.intervention(
                        project,
                        administrator ? "ADMIN_REVOKE" : "ROLE_REVOKE",
                        assignment,
                        guard,
                        match,
                        intent,
                        List.of());
        return command(
                actor,
                project,
                guard,
                match,
                key,
                hash,
                intent,
                request,
                List.of(),
                false,
                c -> {
                    var row = assignment(project, assignment, administrator);
                    definition(project, row.roleId(), administrator);
                    version(row.revision(), match);
                    live(row);
                    require(roles.updateAssignment(row, administrator, row.expiresAt(), now()));
                    return complete(
                            c,
                            project,
                            administrator
                                    ? "PROJECT_ADMINISTRATOR_REVOKED"
                                    : "PROJECT_ROLE_ASSIGNMENT_REVOKED",
                            assignment,
                            row.principalId(),
                            intent,
                            request);
                });
    }

    private ProjectRoleService.Receipt command(
            EntryActor actor,
            UUID project,
            ProjectRoleService.Guard guard,
            String match,
            String key,
            String hash,
            Intervention intent,
            String request,
            List<SsoAccessObservation> observations,
            boolean governanceMatch,
            Function<Context, ProjectMembershipMapper.Operation> work) {
        ProjectRoleWriteRules.validKey(key);
        ProjectRoleWriteRules.validate(guard);
        return browser(
                actor,
                observations,
                c -> {
                    var prior = replay(c, project, key, hash);
                    if (prior != null) return prior;
                    var row = members.lock(project);
                    if (row == null) missing();
                    mutable(c, project);
                    if (!Long.toString(row.managementVersion()).equals(guard.managementVersion())
                            || !Long.toString(row.ownerSetVersion())
                                    .equals(guard.ownerSetVersion())) stale();
                    if (governanceMatch) version(row.managementVersion(), match);
                    var operation = work.apply(c);
                    require(members.operationInsert(operation));
                    require(
                            members.keyInsert(
                                    c.caller().id(),
                                    key,
                                    operation.operationId(),
                                    hash,
                                    operation.acceptedAt()));
                    return receipt(operation, false);
                });
    }

    private ProjectRoleService.Receipt replayPreflight(
            EntryActor actor, UUID project, String key, String hash) {
        ProjectRoleWriteRules.validKey(key);
        return browser(actor, List.of(), c -> replay(c, project, key, hash));
    }

    private ProjectRoleService.Receipt replay(Context c, UUID project, String key, String hash) {
        members.keyLock(c.caller().id(), key);
        var prior = members.key(c.caller().id(), key);
        if (prior == null) return null;
        if (prior.fingerprint() == null
                || !now().isBefore(prior.expiresAt())
                || !prior.fingerprint().equals(hash))
            throw new ApiException(ApiErrorCode.IDEMPOTENCY_CONFLICT);
        time.before(prior.expiresAt());
        var operation = members.operation(prior.operationId(), c.caller().id());
        if (operation == null || !project.equals(operation.projectId()))
            throw new ApiException(ApiErrorCode.IDEMPOTENCY_CONFLICT);
        return receipt(operation, true);
    }

    private ProjectMembershipMapper.Operation complete(
            Context c,
            UUID project,
            String action,
            UUID target,
            UUID recipient,
            Intervention intent,
            String request) {
        require(members.advance(project, now()));
        record(c, project, action, target, recipient, intent, request);
        var row = projects.access(project, c.caller().id(), true, true, now());
        if (row == null) missing();
        Instant at = now();
        return new ProjectMembershipMapper.Operation(
                BusinessIds.at(at),
                c.caller().id(),
                project,
                target,
                action,
                "SUCCEEDED",
                row.project().managementVersion(),
                row.project().ownerSetVersion(),
                at,
                retain(at));
    }

    private void record(
            Context c,
            UUID project,
            String action,
            UUID target,
            UUID recipient,
            Intervention intent,
            String request) {
        Instant at = now();
        UUID event = BusinessIds.at(at);
        String reason = intent.context() + ": " + intent.reason();
        require(
                entry.audit(
                        new PlatformJournal.Audit(
                                event,
                                c.actor().issuer(),
                                c.actor().subject(),
                                action,
                                project,
                                "SUCCEEDED",
                                "PLATFORM_INTERVENTION",
                                null,
                                null,
                                request,
                                at,
                                retain(at))));
        require(
                members.change(
                        event, project, c.caller().id(), action, target, reason, at, retain(at)));
        var recipients = new TreeSet<>(members.owners(project));
        if (recipient != null) recipients.add(recipient);
        for (UUID user : recipients)
            require(entry.publish(event, user, "PROJECT_ROLE_CHANGED", at));
    }

    private void mutable(Context c, UUID project) {
        var row = projects.access(project, c.caller().id(), true, true, now());
        if (row == null || !row.readable()) missing();
        if (members.executing(project)
                || row.suspended()
                || !row.project().lifecycle().equals("ACTIVE")) conflict();
    }

    private Target target(
            EntryActor actor,
            UUID project,
            boolean administrator,
            ProjectRoleService.AssignmentCommand body,
            UUID assignment) {
        var principal =
                browser(
                        actor,
                        List.of(),
                        c -> {
                            mutable(c, project);
                            if (assignment != null)
                                binding(assignment(project, assignment, administrator), body);
                            definition(project, body.roleId(), administrator);
                            var current = facts.target(body.principalId());
                            if (current == null
                                    || !current.entered()
                                    || !issuer.equals(current.issuer())) missing();
                            return current;
                        });
        var observation = access.current(principal.subject());
        if (!issuer.equals(observation.issuer())) throw new SsoStateUnavailableException();
        return new Target(principal, observation);
    }

    private void eligible(Target target, UUID project) {
        facts.shareProfiles(List.of(target.principal().id()));
        var current = facts.targetWithReadiness(target.principal().id());
        if (current == null
                || !current.entered()
                || !current.member()
                || current.terminal()
                || current.suspended()
                || !issuer.equals(current.issuer())
                || !target.principal().subject().equals(current.subject())
                || !roles.member(project, current.id())
                || target.observation().state().decision() != SsoAccessState.Decision.ALLOWED)
            conflict();
        org.las.log.authorization.PeopleAdmission.requireTarget(
                Boolean.TRUE.equals(current.ready()));
        time.before(target.observation().validUntil());
    }

    private <T> T browser(
            EntryActor actor, List<SsoAccessObservation> extra, Function<Context, T> work) {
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
                                    if (!entry.exclusiveGate()) unavailable();
                                    var caller = facts.own(issuer, actor.subject());
                                    usable(caller);
                                    facts.shareProfiles(List.of(caller.id()));
                                    caller = facts.ownWithReadiness(issuer, actor.subject());
                                    usable(caller);
                                    if (!caller.member() || !caller.administrator())
                                        throw new ApiException(ApiErrorCode.ACCESS_DENIED);
                                    org.las.log.authorization.PeopleAdmission.requireCaller(
                                            Boolean.TRUE.equals(caller.ready()));
                                    T value = work.apply(new Context(actor, caller));
                                    var current = facts.own(issuer, actor.subject());
                                    usable(current);
                                    for (var observation : observations)
                                        time.before(observation.validUntil());
                                    return value;
                                }));
    }

    private ProjectRoleMapper.Role role(UUID project, UUID role) {
        var row = roles.role(project, role);
        if (row == null) missing();
        return row;
    }

    private ProjectRoleMapper.Assignment assignment(
            UUID project, UUID assignment, boolean administrator) {
        var row = roles.assignment(project, assignment, administrator);
        if (row == null) missing();
        return row;
    }

    private void definition(UUID project, UUID role, boolean administrator) {
        if (!administrator && role(project, role).retired()) conflict();
    }

    private static void binding(
            ProjectRoleMapper.Assignment row, ProjectRoleService.AssignmentCommand body) {
        if (!row.principalId().equals(body.principalId())
                || !Objects.equals(row.roleId(), body.roleId())) missing();
    }

    private static Intervention intent(Intervention value) {
        if (value == null || value.context() == null || !CONTEXTS.contains(value.context()))
            invalid();
        return new Intervention(value.context(), ServerText.text(value.reason(), 512, true, false));
    }

    private static ProjectRoleService.Receipt receipt(
            ProjectMembershipMapper.Operation row, boolean repeated) {
        return new ProjectRoleService.Receipt(
                row.operationId(),
                row.projectId(),
                row.action(),
                row.targetId(),
                row.outcome(),
                row.acceptedAt(),
                repeated,
                "INTENT_RECORDED");
    }

    private static void version(long revision, String match) {
        new ResourceVersion(revision).requireIfMatch(match);
        if (revision == Long.MAX_VALUE) unavailable();
    }

    private void live(ProjectRoleMapper.Assignment row) {
        if (row.endedAt() != null || (row.expiresAt() != null && !now().isBefore(row.expiresAt())))
            conflict();
        if (row.expiresAt() != null) time.before(row.expiresAt());
    }

    private void expiry(Instant expires) {
        if (expires != null && !now().isBefore(expires)) invalid();
    }

    private static Instant precision(Instant value) {
        return value == null ? null : value.truncatedTo(ChronoUnit.MICROS);
    }

    private Instant now() {
        return precision(time.instant());
    }

    private static Instant retain(Instant value) {
        return value.atOffset(ZoneOffset.UTC).plusYears(2).toInstant();
    }

    private static void usable(Facts value) {
        if (value == null || !value.entered()) throw new ApiException(ApiErrorCode.ACCESS_DENIED);
        if (value.terminal()) throw new ApiException(ApiErrorCode.SSO_ACCESS_DENIED);
        if (value.suspended()) throw new ApiException(ApiErrorCode.PLATFORM_ACCESS_SUSPENDED);
    }

    private static void require(int value) {
        if (value != 1) unavailable();
    }

    private static void missing() {
        throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
    }

    private static void stale() {
        throw new ApiException(ApiErrorCode.PRECONDITION_FAILED);
    }

    private static void conflict() {
        throw new ApiException(ApiErrorCode.STATE_CONFLICT);
    }

    private static void invalid() {
        throw new ApiException(ApiErrorCode.INVALID_REQUEST);
    }

    private static void unavailable() {
        throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }
}
