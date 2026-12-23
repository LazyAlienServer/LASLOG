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
import org.las.log.identity.session.SessionTokenCustody;
import org.las.log.platform.PlatformJournal;
import org.las.log.platform.entry.EntryActor;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.server.ServerText;
import org.las.log.time.TimeAuthority;

/**
 * Reasoned platform intervention, never project-owner impersonation or ordinary inherited mutation.
 */
public final class ProjectMemberInterventionService {
    public record Guard(String managementVersion, String ownerSetVersion, boolean confirmed) {}

    private record Context(EntryActor actor, Facts caller) {}

    private final ProjectMembershipMapper members;
    private final ProjectMemberInterventionMapper effects;
    private final EntryMapper entry;
    private final AuthorizationSubjects facts;
    private final SessionTokenCustody sessions;
    private final SsoAccessObservationService access;
    private final TimeAuthority time;
    private final String issuer;

    public ProjectMemberInterventionService(
            ProjectMembershipMapper members,
            ProjectMemberInterventionMapper effects,
            EntryMapper entry,
            AuthorizationSubjects facts,
            SessionTokenCustody sessions,
            SsoAccessObservationService access,
            TimeAuthority time,
            String issuer) {
        this.members = members;
        this.effects = effects;
        this.entry = entry;
        this.facts = facts;
        this.sessions = sessions;
        this.access = access;
        this.time = time;
        this.issuer = issuer;
    }

    public ProjectMembershipService.Receipt issue(
            EntryActor actor,
            UUID project,
            UUID target,
            String context,
            String reason,
            Guard guard,
            String expected,
            String key,
            String request) {
        validate(guard, key);
        String text = intervention(context, reason);
        if (project == null || target == null) invalid();
        String fingerprint =
                hash(
                        "MEMBER_INTERVENTION_ISSUE",
                        project,
                        target,
                        context,
                        reason,
                        guard,
                        expected);
        return browser(
                actor,
                c ->
                        command(
                                c,
                                project,
                                key,
                                fingerprint,
                                () -> {
                                    var row = locked(project, guard, expected);
                                    var targetFacts = facts.targetWithReadiness(target);
                                    if (targetFacts == null
                                            || !targetFacts.entered()
                                            || targetFacts.terminal()
                                            || !issuer.equals(targetFacts.issuer())) missing();
                                    org.las.log.authorization.PeopleAdmission.requireTarget(
                                            Boolean.TRUE.equals(targetFacts.ready()));
                                    if (members.member(project, target) != null) conflict();
                                    Instant at = now();
                                    UUID invitation = BusinessIds.at(at);
                                    require(
                                            members.invite(
                                                    new ProjectMembershipMapper.Invitation(
                                                            invitation,
                                                            project,
                                                            target,
                                                            c.caller().id(),
                                                            at,
                                                            at.plusSeconds(7 * 86400L),
                                                            "PENDING",
                                                            0,
                                                            null)));
                                    return record(
                                            c,
                                            row,
                                            "PROJECT_MEMBER_INVITATION_ISSUED",
                                            invitation,
                                            target,
                                            context + ": " + text,
                                            key,
                                            fingerprint,
                                            request,
                                            at);
                                }));
    }

    public ProjectMembershipService.Receipt revoke(
            EntryActor actor,
            UUID project,
            UUID invitation,
            String invitationVersion,
            String context,
            String reason,
            Guard guard,
            String expected,
            String key,
            String request) {
        validate(guard, key);
        String text = intervention(context, reason);
        if (project == null || invitation == null) invalid();
        version(invitationVersion);
        String fingerprint =
                hash(
                        "MEMBER_INTERVENTION_REVOKE",
                        project,
                        invitation,
                        invitationVersion,
                        context,
                        reason,
                        guard,
                        expected);
        return browser(
                actor,
                c ->
                        command(
                                c,
                                project,
                                key,
                                fingerprint,
                                () -> {
                                    var row = locked(project, guard, expected);
                                    var current = members.invitation(invitation);
                                    if (current == null || !project.equals(current.projectId()))
                                        missing();
                                    if (!Long.toString(current.revision())
                                            .equals(invitationVersion)) stale();
                                    if (!current.state().equals("PENDING")) conflict();
                                    if (!now().isBefore(current.expiresAt()))
                                        throw new ApiException(ApiErrorCode.INVITATION_EXPIRED);
                                    time.before(current.expiresAt());
                                    Instant at = now();
                                    require(members.invitationState(invitation, "REVOKED", at));
                                    return record(
                                            c,
                                            row,
                                            "PROJECT_MEMBER_INVITATION_REVOKED",
                                            invitation,
                                            current.principalId(),
                                            context + ": " + text,
                                            key,
                                            fingerprint,
                                            request,
                                            at);
                                }));
    }

    public ProjectMembershipService.Receipt remove(
            EntryActor actor,
            UUID project,
            UUID target,
            boolean revokeAdministrator,
            String context,
            String reason,
            Guard guard,
            String expected,
            String key,
            String request) {
        validate(guard, key);
        String text = intervention(context, reason);
        if (project == null || target == null) invalid();
        String fingerprint =
                hash(
                        "MEMBER_INTERVENTION_REMOVE",
                        project,
                        target,
                        revokeAdministrator,
                        context,
                        reason,
                        guard,
                        expected);
        return browser(
                actor,
                c ->
                        command(
                                c,
                                project,
                                key,
                                fingerprint,
                                () -> {
                                    var row = locked(project, guard, expected);
                                    var member = members.member(project, target);
                                    if (member == null) missing();
                                    // Stored ownership cannot be bypassed by reversible
                                    // SSO/platform ineligibility.
                                    if (members.owners(project).contains(target))
                                        throw new ApiException(ApiErrorCode.ACCESS_DENIED);
                                    Instant at = now();
                                    var counts = effects.counts(project, target, at);
                                    if (counts == null) unavailable();
                                    if (counts.administrators() > 0 && !revokeAdministrator)
                                        conflict();
                                    requireCount(
                                            effects.endAdministrators(project, target, at),
                                            counts.administrators());
                                    requireCount(
                                            effects.endRoles(project, target, at), counts.roles());
                                    require(
                                            members.endMember(
                                                    project, target, "PLATFORM_INTERVENTION", at));
                                    return record(
                                            c,
                                            row,
                                            "PROJECT_MEMBER_REMOVED",
                                            member.membershipId(),
                                            target,
                                            context + ": " + text,
                                            key,
                                            fingerprint,
                                            request,
                                            at);
                                }));
    }

    private ProjectMapper.Row locked(UUID project, Guard guard, String expected) {
        var row = members.lock(project);
        if (row == null) missing();
        new ResourceVersion(row.managementVersion()).requireIfMatch(expected);
        if (!Long.toString(row.managementVersion()).equals(guard.managementVersion())
                || !Long.toString(row.ownerSetVersion()).equals(guard.ownerSetVersion())) stale();
        if (members.executing(project)
                || !row.lifecycle().equals("ACTIVE")
                || (row.suspensionImposed()
                        && (row.suspensionUntil() == null
                                || now().isBefore(row.suspensionUntil()))))
            throw new ApiException(ApiErrorCode.PROJECT_READ_ONLY);
        return row;
    }

    private ProjectMembershipService.Receipt command(
            Context c,
            UUID project,
            String key,
            String fingerprint,
            Supplier<ProjectMembershipService.Receipt> mutation) {
        if (!members.keyLock(c.caller().id(), key)) unavailable();
        var saved = members.key(c.caller().id(), key);
        if (saved == null) return mutation.get();
        if (saved.fingerprint() == null
                || !fingerprint.equals(saved.fingerprint())
                || !now().isBefore(saved.expiresAt())) keyConflict();
        var original = members.operation(saved.operationId(), c.caller().id());
        if (original == null
                || !project.equals(original.projectId())
                || !now().isBefore(original.retainUntil())) keyConflict();
        time.before(saved.expiresAt());
        time.before(original.retainUntil());
        return receipt(original, true);
    }

    private ProjectMembershipService.Receipt record(
            Context c,
            ProjectMapper.Row row,
            String action,
            UUID target,
            UUID recipient,
            String reason,
            String key,
            String fingerprint,
            String request,
            Instant at) {
        Instant until = at.atOffset(ZoneOffset.UTC).plusYears(2).toInstant();
        UUID event = BusinessIds.at(at), operation = BusinessIds.at(at);
        require(members.advance(row.projectId(), at));
        require(
                members.change(
                        event,
                        row.projectId(),
                        c.caller().id(),
                        action,
                        target,
                        reason,
                        at,
                        until));
        require(
                entry.audit(
                        new PlatformJournal.Audit(
                                event,
                                issuer,
                                c.actor().subject(),
                                action,
                                row.projectId(),
                                "SUCCEEDED",
                                "PLATFORM_INTERVENTION",
                                null,
                                null,
                                request,
                                at,
                                until)));
        var recipients = new TreeSet<>(members.owners(row.projectId()));
        recipients.add(recipient);
        for (UUID principal : recipients) require(entry.publish(event, principal, action, at));
        var stored =
                new ProjectMembershipMapper.Operation(
                        operation,
                        c.caller().id(),
                        row.projectId(),
                        target,
                        action,
                        "SUCCEEDED",
                        Math.addExact(row.managementVersion(), 1),
                        row.ownerSetVersion(),
                        at,
                        until);
        require(members.operationInsert(stored));
        require(members.keyInsert(c.caller().id(), key, operation, fingerprint, at));
        return receipt(stored, false);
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
                                    if (!entry.exclusiveGate()) unavailable();
                                    var caller = facts.own(issuer, actor.subject());
                                    usable(caller);
                                    facts.shareProfiles(List.of(caller.id()));
                                    caller = facts.ownWithReadiness(issuer, actor.subject());
                                    platform(caller);
                                    org.las.log.authorization.PeopleAdmission.requireCaller(
                                            Boolean.TRUE.equals(caller.ready()));
                                    T result = work.apply(new Context(actor, caller));
                                    var current = facts.own(issuer, actor.subject());
                                    platform(current);
                                    time.before(observed.validUntil());
                                    return result;
                                }));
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

    private static void usable(Facts caller) {
        if (caller == null || !caller.entered()) throw new ApiException(ApiErrorCode.ACCESS_DENIED);
        if (caller.terminal()) throw new ApiException(ApiErrorCode.SSO_ACCESS_DENIED);
        if (caller.suspended()) throw new ApiException(ApiErrorCode.PLATFORM_ACCESS_SUSPENDED);
    }

    private static void platform(Facts caller) {
        usable(caller);
        if (!caller.member() || !caller.administrator())
            throw new ApiException(ApiErrorCode.ACCESS_DENIED);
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

    private static void validate(Guard guard, String key) {
        if (guard == null
                || !guard.confirmed()
                || key == null
                || !key.matches("[A-Za-z0-9._:-]{8,128}")) invalid();
        version(guard.managementVersion());
        version(guard.ownerSetVersion());
    }

    private static void version(String value) {
        if (value == null) throw new ApiException(ApiErrorCode.PRECONDITION_REQUIRED);
        try {
            if (!value.matches("0|[1-9][0-9]{0,18}")) invalid();
            Long.parseLong(value);
        } catch (NumberFormatException invalid) {
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        }
    }

    private static String hash(Object... values) {
        StringBuilder text = new StringBuilder();
        for (Object value : values) {
            String field = String.valueOf(value);
            text.append(field.length()).append(':').append(field);
        }
        try {
            return HexFormat.of()
                    .formatHex(
                            MessageDigest.getInstance("SHA-256")
                                    .digest(text.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private Instant now() {
        return time.instant().truncatedTo(ChronoUnit.MICROS);
    }

    private static void require(int count) {
        requireCount(count, 1);
    }

    private static void requireCount(int count, long expected) {
        if (count != expected) unavailable();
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

    private static void unavailable() {
        throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }

    private static void keyConflict() {
        throw new ApiException(ApiErrorCode.IDEMPOTENCY_CONFLICT);
    }
}
