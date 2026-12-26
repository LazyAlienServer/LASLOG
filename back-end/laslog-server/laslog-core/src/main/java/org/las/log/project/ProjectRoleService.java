package org.las.log.project;

import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Supplier;
import org.las.log.api.*;
import org.las.log.identity.access.*;
import org.las.log.identity.session.*;
import org.las.log.platform.PlatformJournal;
import org.las.log.platform.entry.EntryActor;
import org.las.log.project.ProjectRoleAccess.Context;
import org.las.log.time.TimeAuthority;

/** Project-row serialized role changes. No detached explanation is accepted as authority. */
public final class ProjectRoleService {
    public record Guard(boolean confirmed, String managementVersion, String ownerSetVersion) {}

    public record AssignmentCommand(
            boolean confirmed,
            String managementVersion,
            String ownerSetVersion,
            UUID principalId,
            Instant expiresAt) {}

    public record Receipt(
            UUID operationId,
            UUID projectId,
            String action,
            UUID targetId,
            String outcome,
            Instant acceptedAt,
            boolean repeated,
            String notificationStatus) {}

    private final ProjectRoleMapper roles;
    private final ProjectMembershipMapper memberships;
    private final PlatformJournal entry;
    private final ProjectRoleAccess authority;
    private final TimeAuthority time;

    ProjectRoleService(
            ProjectRoleMapper roles,
            ProjectMembershipMapper memberships,
            PlatformJournal entry,
            ProjectRoleAccess authority,
            TimeAuthority time) {
        this.roles = roles;
        this.memberships = memberships;
        this.entry = entry;
        this.authority = authority;
        this.time = time;
    }

    public Receipt assign(
            EntryActor actor,
            UUID project,
            AssignmentCommand command,
            String expected,
            String key,
            String requestId) {
        var guard = ProjectRoleWriteRules.assignmentCommand(command);
        var fields = ProjectRoleFingerprint.assignment(command);
        String action = "PROJECT_ADMINISTRATOR_APPOINTED";
        var replay =
                grantReplay(
                        actor,
                        project,
                        action,
                        command.principalId(),
                        guard,
                        fields,
                        expected,
                        key);
        if (replay != null) return replay;
        var target = authority.target(actor, project, command.principalId(), null);
        Instant expires = precision(command.expiresAt());
        return mutate(
                actor,
                project,
                action,
                command.principalId(),
                guard,
                expected,
                key,
                requestId,
                List.of(target.observation()),
                fields,
                () -> {
                    authority.eligible(target, project);
                    validExpiry(expires);
                    if (roles.effectiveAssignment(project, command.principalId(), authority.now())
                            != null) conflict();
                    UUID id = BusinessIds.at(authority.now());
                    require(
                            roles.insertAssignment(
                                    new ProjectRoleMapper.Assignment(
                                            id,
                                            project,
                                            command.principalId(),
                                            authority.now(),
                                            expires,
                                            null,
                                            0)));
                    if (expires != null) time.before(expires);
                    return id;
                });
    }

    public Receipt extend(
            EntryActor actor,
            UUID project,
            UUID id,
            AssignmentCommand command,
            String expected,
            String key,
            String requestId) {
        var guard = ProjectRoleWriteRules.assignmentCommand(command);
        var fields = ProjectRoleFingerprint.assignment(command);
        String action = "PROJECT_ADMINISTRATOR_EXTENDED";
        var replay = grantReplay(actor, project, action, id, guard, fields, expected, key);
        if (replay != null) return replay;
        var target = authority.target(actor, project, command.principalId(), id);
        Instant expires = precision(command.expiresAt());
        return mutate(
                actor,
                project,
                action,
                id,
                guard,
                expected,
                key,
                requestId,
                List.of(target.observation()),
                fields,
                () -> {
                    var row = authority.assignment(project, id);
                    if (!row.principalId().equals(command.principalId())) missing();
                    version(row.revision(), expected);
                    live(row);
                    authority.eligible(target, project);
                    validExpiry(expires);
                    if (row.expiresAt() == null
                            || (expires != null && !expires.isAfter(row.expiresAt()))) conflict();
                    time.before(row.expiresAt());
                    require(roles.updateAssignment(row, expires, null));
                    return id;
                });
    }

    public Receipt revoke(
            EntryActor actor,
            UUID project,
            UUID id,
            Guard guard,
            String expected,
            String key,
            String requestId) {
        String action = "PROJECT_ADMINISTRATOR_REVOKED";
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
                () -> {
                    var row = authority.assignment(project, id);
                    version(row.revision(), expected);
                    live(row);
                    require(roles.updateAssignment(row, row.expiresAt(), authority.now()));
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
            Supplier<UUID> work) {
        ProjectRoleWriteRules.validate(guard);
        ProjectRoleWriteRules.validKey(key);
        String fingerprint =
                ProjectRoleFingerprint.governance(
                        project, action, target, guard, expected, payload);
        return authority.command(
                actor,
                observations,
                true,
                c -> {
                    memberships.keyLock(c.caller().id(), key);
                    var replay = replay(c, project, key, fingerprint);
                    if (replay != null) return replay;

                    var locked = memberships.lock(project);
                    if (locked == null) missing();
                    authority.authorize(c, project, true);
                    if (!Long.toString(locked.managementVersion()).equals(guard.managementVersion())
                            || !Long.toString(locked.ownerSetVersion())
                                    .equals(guard.ownerSetVersion())) {
                        throw new ApiException(ApiErrorCode.PRECONDITION_FAILED);
                    }
                    if (action.equals("PROJECT_ADMINISTRATOR_APPOINTED"))
                        version(locked.managementVersion(), expected);
                    UUID result = work.get();
                    require(memberships.advance(project, authority.now()));
                    record(
                            c,
                            project,
                            action,
                            result,
                            requestId,
                            authority.assignment(project, result).principalId());
                    var current = memberships.share(project);
                    if (current == null) missing();
                    var operation =
                            new ProjectMembershipMapper.Operation(
                                    BusinessIds.at(authority.now()),
                                    c.caller().id(),
                                    project,
                                    result,
                                    action,
                                    "SUCCEEDED",
                                    current.managementVersion(),
                                    current.ownerSetVersion(),
                                    authority.now(),
                                    retention(authority.now()));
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
                || !authority.now().isBefore(prior.expiresAt())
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
            Guard guard,
            List<String> fields,
            String expected,
            String key) {
        ProjectRoleWriteRules.validKey(key);
        String fingerprint =
                ProjectRoleFingerprint.governance(project, action, target, guard, expected, fields);
        return authority.command(
                actor,
                List.of(),
                true,
                c -> {
                    memberships.keyLock(c.caller().id(), key);
                    return replay(c, project, key, fingerprint);
                });
    }

    private void record(
            Context c, UUID project, String action, UUID target, String requestId, UUID recipient) {
        Instant at = authority.now();
        UUID event = BusinessIds.at(at);
        require(
                entry.audit(
                        new PlatformJournal.Audit(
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
            require(entry.publish(event, principal, "PROJECT_ROLE_CHANGED", at));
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

    private static void version(long revision, String expected) {
        new ResourceVersion(revision).requireIfMatch(expected);
        if (revision == Long.MAX_VALUE) unavailable();
    }

    private void live(ProjectRoleMapper.Assignment row) {
        if (row.endedAt() != null
                || (row.expiresAt() != null && !authority.now().isBefore(row.expiresAt())))
            conflict();
        if (row.expiresAt() != null) time.before(row.expiresAt());
    }

    private void validExpiry(Instant expires) {
        if (expires != null && !authority.now().isBefore(expires)) invalid();
    }

    private static Instant precision(Instant value) {
        return value == null ? null : value.truncatedTo(ChronoUnit.MICROS);
    }

    private static Instant retention(Instant at) {
        return at.atOffset(ZoneOffset.UTC).plusYears(2).toInstant();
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
