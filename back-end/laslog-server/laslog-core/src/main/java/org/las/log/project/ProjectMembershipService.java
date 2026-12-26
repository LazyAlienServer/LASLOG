package org.las.log.project;

import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Function;
import org.las.log.api.*;
import org.las.log.api.pagination.ProtectedCursor;
import org.las.log.api.pagination.VisibleWindow;
import org.las.log.authorization.AuthorizationSubjects;
import org.las.log.authorization.AuthorizationSubjects.Facts;
import org.las.log.identity.access.*;
import org.las.log.identity.session.*;
import org.las.log.platform.PlatformJournal;
import org.las.log.platform.PlatformMutation;
import org.las.log.platform.action.ActionItem;
import org.las.log.platform.entry.BrowserLoginAuthority;
import org.las.log.platform.entry.EntryActor;
import org.las.log.server.ServerText;
import org.las.log.time.TimeAuthority;

/**
 * Named invitation admission and exact membership endings; no direct addition or ownership changes.
 */
public final class ProjectMembershipService {
    public record Invitation(
            UUID invitationId,
            UUID projectId,
            UUID principalId,
            UUID issuerId,
            Instant issuedAt,
            Instant expiresAt,
            String state,
            String revision,
            Instant endedAt) {}

    public record Receipt(
            UUID operationId,
            UUID projectId,
            String action,
            UUID targetId,
            String outcome,
            Instant acceptedAt,
            boolean repeated,
            String notificationStatus) {}

    public record Impact(
            UUID projectId,
            UUID principalId,
            UUID membershipId,
            String managementVersion,
            String ownerSetVersion,
            boolean administrator,
            boolean owner,
            boolean removable,
            boolean requiresAdministratorRevocation) {}

    public record ExitImpact(
            UUID projectId,
            UUID membershipId,
            String managementVersion,
            String ownerSetVersion,
            boolean owner,
            boolean lastOwner) {}

    public ExitImpact exitImpact(EntryActor actor, UUID project) {
        return browser(
                actor,
                false,
                true,
                c -> {
                    var scope =
                            projects.access(
                                    project, c.caller().id(), c.caller().member(), false, now());
                    if (scope == null || !scope.member()) missing();
                    var member = mapper.member(project, c.caller().id());
                    return new ExitImpact(
                            project,
                            member.membershipId(),
                            Long.toString(scope.project().managementVersion()),
                            Long.toString(scope.project().ownerSetVersion()),
                            scope.owner(),
                            scope.owner() && mapper.owners(project).size() == 1);
                });
    }

    private record Context(EntryActor actor, Facts caller, UUID generation, Instant deadline) {}

    private final ProjectMembershipMapper mapper;
    private final ProjectMapper projects;
    private final PlatformMutation entry;
    private final AuthorizationSubjects facts;
    private final BrowserLoginAuthority loginAuthority;
    private final TimeAuthority time;
    private final ProtectedCursor cursor;
    private final String issuer;

    public ProjectMembershipService(
            ProjectMembershipMapper mapper,
            ProjectMapper projects,
            PlatformMutation entry,
            AuthorizationSubjects facts,
            SessionTokenCustody sessions,
            SsoAccessObservationService access,
            TimeAuthority time,
            ProtectedCursor cursor,
            String issuer) {
        this.mapper = mapper;
        this.projects = projects;
        this.entry = entry;
        this.facts = facts;
        this.loginAuthority = new BrowserLoginAuthority(entry, sessions, access, issuer);
        this.time = time;
        this.cursor = cursor;
        this.issuer = issuer;
    }

    public Receipt issue(
            EntryActor actor,
            UUID project,
            UUID target,
            String management,
            String owners,
            String match,
            boolean confirmed,
            String key,
            String request) {
        validKey(key, confirmed);
        return browser(
                actor,
                true,
                c -> {
                    var prior =
                            replay(
                                    c,
                                    key,
                                    "ISSUE|"
                                            + project
                                            + "|"
                                            + target
                                            + "|"
                                            + management
                                            + "|"
                                            + owners);
                    if (prior != null) return prior;
                    var scope = manage(c, project, true);
                    requireVersions(scope.project(), management, owners, match);
                    var subject = facts.targetWithReadiness(target);
                    if (subject == null
                            || !subject.entered()
                            || subject.terminal()
                            || subject.suspended()
                            || !issuer.equals(subject.issuer())) missing();
                    org.las.log.authorization.PeopleAdmission.requireTarget(
                            Boolean.TRUE.equals(subject.ready()));
                    Instant at = now();
                    if (mapper.member(project, target) != null
                            || mapper.invited(project, target, at)) conflict();
                    UUID invitation = BusinessIds.at(at);
                    require(
                            mapper.invite(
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
                    return commit(
                            c,
                            scope.project(),
                            "INVITATION_ISSUED",
                            invitation,
                            target,
                            null,
                            key,
                            "ISSUE|" + project + "|" + target + "|" + management + "|" + owners,
                            request);
                });
    }

    public Invitation inspect(EntryActor actor, UUID project, UUID invitation) {
        return browser(
                actor,
                false,
                project == null,
                c -> {
                    if (project != null) {
                        manage(c, project, false);
                        var row = mapper.invitation(invitation);
                        if (row == null || !project.equals(row.projectId())) missing();
                        return view(row);
                    }
                    var row = mapper.invitation(invitation);
                    if (row == null || !row.principalId().equals(c.caller().id()))
                        invitationMissing();
                    return view(row);
                });
    }

    record PendingInvitee(
            ProjectMembershipMapper.Invitation invitation,
            ProjectMapper.Row project,
            Instant deadline) {}

    <T> T readPendingInvitee(EntryActor actor, UUID invitation, Function<PendingInvitee, T> read) {
        return browser(
                actor,
                false,
                c -> {
                    var initial = mapper.invitation(invitation);
                    if (initial == null
                            || !initial.principalId().equals(c.caller().id())
                            || !initial.state().equals("PENDING")) invitationMissing();
                    var project = mapper.share(initial.projectId());
                    var row = mapper.invitation(invitation);
                    Instant at = now();
                    if (project == null
                            || row == null
                            || !initial.equals(row)
                            || !at.isBefore(row.expiresAt())
                            || !project.lifecycle().equals("ACTIVE")
                            || project.deletionExecuting()
                            || project.suspensionImposed()
                                    && (project.suspensionUntil() == null
                                            || at.isBefore(project.suspensionUntil())))
                        invitationMissing();
                    time.before(row.expiresAt());
                    return read.apply(
                            new PendingInvitee(
                                    row,
                                    project,
                                    c.deadline().isBefore(row.expiresAt())
                                            ? c.deadline()
                                            : row.expiresAt()));
                });
    }

    public ProjectQueryService.Page<Invitation> list(
            EntryActor actor, UUID project, Integer requested, String token) {
        int limit = limit(requested);
        return browser(
                actor,
                false,
                project == null,
                c -> {
                    if (project != null) manage(c, project, false);
                    var binding =
                            binding(
                                    c,
                                    project == null
                                            ? "PROJECT_INVITE_INBOX"
                                            : "PROJECT_INVITE_MANAGE",
                                    project,
                                    limit);
                    var page = token == null ? cursor.first(binding) : cursor.read(binding, token);
                    var rows =
                            mapper.invitations(
                                    project,
                                    project == null ? c.caller().id() : null,
                                    lastTime(page),
                                    page.lastId(),
                                    limit + 1);
                    String next = null;
                    if (rows.size() > limit) {
                        rows = rows.subList(0, limit);
                        var last = rows.getLast();
                        next =
                                cursor.next(
                                        binding,
                                        page,
                                        last.issuedAt().toString(),
                                        last.invitationId());
                    }
                    return new ProjectQueryService.Page<>(
                            rows.stream().map(this::view).toList(), next);
                });
    }

    public Receipt respond(
            EntryActor actor,
            UUID invitation,
            String response,
            String invitationVersion,
            boolean confirmed,
            String key,
            String request) {
        if (!Set.of("ACCEPT", "DECLINE").contains(response == null ? "" : response)) invalid();
        validKey(key, confirmed);
        boolean accept = response.equals("ACCEPT");
        return browser(
                actor,
                true,
                !accept,
                c -> {
                    var initial = mapper.invitation(invitation);
                    if (initial == null || !initial.principalId().equals(c.caller().id()))
                        invitationMissing();
                    var project = mapper.lock(initial.projectId());
                    if (project == null) invitationMissing();
                    String fingerprint =
                            "RESPOND|" + invitation + "|" + response + "|" + invitationVersion;
                    var prior = replay(c, key, fingerprint);
                    if (prior != null) return prior;
                    var current = mapper.invitation(invitation);
                    requireInvitationVersion(current, invitationVersion);
                    pending(current);
                    mutable(project);
                    if (accept) {
                        if (!c.caller().member())
                            throw new ApiException(ApiErrorCode.ACCESS_DENIED);
                        org.las.log.authorization.PeopleAdmission.requireTarget(
                                Boolean.TRUE.equals(c.caller().ready()));
                        if (mapper.member(project.projectId(), c.caller().id()) != null) conflict();
                        require(
                                mapper.join(
                                        BusinessIds.at(now()),
                                        project.projectId(),
                                        c.caller().id(),
                                        now()));
                    }
                    require(
                            mapper.invitationState(
                                    invitation, accept ? "ACCEPTED" : "DECLINED", now()));
                    return commit(
                            c,
                            project,
                            accept ? "INVITATION_ACCEPTED" : "INVITATION_DECLINED",
                            invitation,
                            c.caller().id(),
                            null,
                            key,
                            fingerprint,
                            request);
                });
    }

    public Receipt revoke(
            EntryActor actor,
            UUID project,
            UUID invitation,
            String invitationVersion,
            boolean confirmed,
            String key,
            String request) {
        validKey(key, confirmed);
        return browser(
                actor,
                true,
                c -> {
                    String fingerprint =
                            "REVOKE|" + project + "|" + invitation + "|" + invitationVersion;
                    var prior = replay(c, key, fingerprint);
                    if (prior != null) return prior;
                    var scope = manage(c, project, true);
                    var current = mapper.invitation(invitation);
                    if (current == null || !current.projectId().equals(project))
                        invitationMissing();
                    requireInvitationVersion(current, invitationVersion);
                    pending(current);
                    require(mapper.invitationState(invitation, "REVOKED", now()));
                    return commit(
                            c,
                            scope.project(),
                            "INVITATION_REVOKED",
                            invitation,
                            current.principalId(),
                            null,
                            key,
                            fingerprint,
                            request);
                });
    }

    public Impact impact(EntryActor actor, UUID project, UUID target) {
        return browser(
                actor,
                false,
                c -> {
                    var scope = manage(c, project, false);
                    var member = mapper.member(project, target);
                    if (member == null) missing();
                    var targetFacts = facts.target(target);
                    var targetScope =
                            projects.access(
                                    project,
                                    target,
                                    targetFacts != null && targetFacts.member(),
                                    false,
                                    now());
                    boolean owner = targetScope != null && targetScope.owner(),
                            admin = targetScope != null && targetScope.administrator();
                    boolean removable =
                            !owner
                                    && (scope.owner()
                                            || (c.caller().member() && c.caller().administrator())
                                            || (!admin && !target.equals(c.caller().id())));
                    return new Impact(
                            project,
                            target,
                            member.membershipId(),
                            Long.toString(scope.project().managementVersion()),
                            Long.toString(scope.project().ownerSetVersion()),
                            admin,
                            owner,
                            removable,
                            admin);
                });
    }

    public Receipt leave(
            EntryActor actor,
            UUID project,
            String management,
            String owners,
            String match,
            boolean confirmed,
            String key,
            String request) {
        validKey(key, confirmed);
        return browser(
                actor,
                true,
                true,
                c -> {
                    var row = mapper.lock(project);
                    if (row == null) missing();
                    String fingerprint = "LEAVE|" + project + "|" + management + "|" + owners;
                    var prior = replay(c, key, fingerprint);
                    if (prior != null) return prior;
                    var scope =
                            projects.access(
                                    project, c.caller().id(), c.caller().member(), false, now());
                    if (scope == null || !scope.member()) missing();
                    if (scope.owner()) throw new ApiException(ApiErrorCode.PROJECT_LAST_OWNER);
                    if (!Long.toString(row.managementVersion()).equals(management)
                            || !Long.toString(row.ownerSetVersion()).equals(owners))
                        throw new ApiException(ApiErrorCode.PRECONDITION_FAILED);
                    mutable(row);
                    var member = mapper.member(project, c.caller().id());
                    if (member == null) missing();
                    end(project, c.caller().id(), "LEFT");
                    return commit(
                            c,
                            row,
                            "MEMBERSHIP_LEFT",
                            member.membershipId(),
                            c.caller().id(),
                            null,
                            key,
                            fingerprint,
                            request);
                });
    }

    public Receipt remove(
            EntryActor actor,
            UUID project,
            UUID target,
            String management,
            String owners,
            String match,
            boolean revokeAdmin,
            String reason,
            boolean confirmed,
            String key,
            String request) {
        validKey(key, confirmed);
        return browser(
                actor,
                true,
                c -> {
                    String fingerprint =
                            "REMOVE|"
                                    + project
                                    + "|"
                                    + target
                                    + "|"
                                    + management
                                    + "|"
                                    + owners
                                    + "|"
                                    + revokeAdmin
                                    + "|"
                                    + reason;
                    var prior = replay(c, key, fingerprint);
                    if (prior != null) return prior;
                    var scope = manage(c, project, true);
                    requireVersions(scope.project(), management, owners, match);
                    var member = mapper.member(project, target);
                    if (member == null) missing();
                    var targetFacts = facts.target(target);
                    var targetScope =
                            projects.access(
                                    project,
                                    target,
                                    targetFacts != null && targetFacts.member(),
                                    false,
                                    now());
                    if (targetScope != null && targetScope.owner())
                        throw new ApiException(ApiErrorCode.ACCESS_DENIED);
                    boolean admin = targetScope != null && targetScope.administrator();
                    if (!scope.owner() && (target.equals(c.caller().id()) || admin))
                        throw new ApiException(ApiErrorCode.ACCESS_DENIED);
                    if (admin && !revokeAdmin) conflict();
                    String text =
                            reason == null
                                    ? null
                                    : ServerText.text(reason, 512, !scope.owner(), false);
                    if (!scope.owner() && text == null) invalid();
                    end(project, target, "REMOVED");
                    return commit(
                            c,
                            scope.project(),
                            "MEMBER_REMOVED",
                            member.membershipId(),
                            target,
                            text,
                            key,
                            fingerprint,
                            request);
                });
    }

    public Receipt status(EntryActor actor, UUID operation, String key) {
        return browser(
                actor,
                false,
                true,
                c -> {
                    UUID id = operation;
                    if (id == null) {
                        validKey(key, true);
                        var saved = mapper.key(c.caller().id(), key);
                        if (saved == null) missing();
                        id = saved.operationId();
                    }
                    var row = mapper.operation(id, c.caller().id());
                    if (row == null || !now().isBefore(row.retainUntil())) missing();
                    if (!Set.of("MEMBERSHIP_LEFT", "OWNER_EXIT", "INVITATION_DECLINED")
                            .contains(row.action())) {
                        if (facts.shareProfiles(List.of(c.caller().id())).size() != 1)
                            unavailable();
                        var current = facts.ownWithReadiness(issuer, actor.subject());
                        usable(current);
                        org.las.log.authorization.PeopleAdmission.requireCaller(
                                Boolean.TRUE.equals(current.ready()));
                    }
                    time.before(row.retainUntil());
                    return receipt(row, true);
                });
    }

    public ProjectQueryService.Page<ProjectMembershipMapper.Target> targets(
            EntryActor actor, UUID project, Integer requested, String token, String q) {
        var search = org.las.log.authorization.CandidateSearch.of(q);
        int limit = limit(requested);
        return browser(
                actor,
                false,
                c -> {
                    var scope = manage(c, project, false);
                    if (!scope.memberManage()) missing();
                    mutable(scope.project());
                    var binding =
                            new ProtectedCursor.Context(
                                    "PROJECT_INVITE_TARGET",
                                    c.caller().id(),
                                    c.actor().login().loginId(),
                                    c.generation(),
                                    "PROJECT:" + project,
                                    search.filter(),
                                    "PRINCIPAL_ASC",
                                    limit);
                    var page = token == null ? cursor.first(binding) : cursor.read(binding, token);
                    var rows =
                            mapper.invitationTargets(
                                    issuer, project, now(), search, page.lastId(), limit + 1);
                    String next = null;
                    if (rows.size() > limit) {
                        rows = rows.subList(0, limit);
                        next =
                                cursor.next(
                                        binding, page, "PRINCIPAL", rows.getLast().principalId());
                    }
                    return new ProjectQueryService.Page<>(List.copyOf(rows), next);
                });
    }

    public ProjectQueryService.Page<ProjectMembershipMapper.Target> qualifyTargets(
            EntryActor actor, UUID project, List<UUID> principals) {
        if (principals.isEmpty()
                || principals.size() > 20
                || new HashSet<>(principals).size() != principals.size()) invalid();
        return browser(
                actor,
                false,
                c -> {
                    var scope = manage(c, project, false);
                    if (!scope.memberManage()) missing();
                    mutable(scope.project());
                    var rows =
                            mapper.qualifiedInvitationTargets(issuer, project, now(), principals);
                    return new ProjectQueryService.Page<>(List.copyOf(rows), null);
                });
    }

    private void end(UUID project, UUID principal, String reason) {
        mapper.endAdministrators(project, principal, now());
        mapper.endRoles(project, principal, now());
        require(mapper.endMember(project, principal, reason, now()));
    }

    private ProjectMapper.Access manage(Context c, UUID project, boolean write) {
        var row = write ? mapper.lock(project) : null;
        boolean platform = c.caller().member() && c.caller().administrator();
        var scope = projects.access(project, c.caller().id(), c.caller().member(), platform, now());
        if (scope == null || !scope.readable() || (!scope.memberManage() && (write || !platform)))
            missing();
        if (scope.authorityUntil() != null) time.before(scope.authorityUntil());
        if (write) mutable(row);
        return scope;
    }

    private void mutable(ProjectMapper.Row row) {
        if (row == null
                || mapper.executing(row.projectId())
                || !row.lifecycle().equals("ACTIVE")
                || (row.suspensionImposed()
                        && (row.suspensionUntil() == null
                                || now().isBefore(row.suspensionUntil()))))
            throw new ApiException(ApiErrorCode.PROJECT_READ_ONLY);
    }

    private Receipt commit(
            Context c,
            ProjectMapper.Row scope,
            String action,
            UUID target,
            UUID recipient,
            String reason,
            String key,
            String fingerprint,
            String request) {
        Instant at = now(), until = at.atOffset(ZoneOffset.UTC).plusYears(2).toInstant();
        require(mapper.advance(scope.projectId(), at));
        UUID operation = BusinessIds.at(at), event = BusinessIds.at(at);
        var stored =
                new ProjectMembershipMapper.Operation(
                        operation,
                        c.caller().id(),
                        scope.projectId(),
                        target,
                        action,
                        "SUCCEEDED",
                        scope.managementVersion() + 1,
                        scope.ownerSetVersion(),
                        at,
                        until);
        require(mapper.operationInsert(stored));
        require(mapper.keyInsert(c.caller().id(), key, operation, hash(fingerprint), at));
        require(
                entry.audit(
                        new PlatformJournal.Audit(
                                event,
                                issuer,
                                c.actor().subject(),
                                action,
                                scope.projectId(),
                                "SUCCEEDED",
                                "CHANGE_CONFIRMED",
                                null,
                                null,
                                request,
                                at,
                                until)));
        require(
                mapper.change(
                        event,
                        scope.projectId(),
                        c.caller().id(),
                        action,
                        target,
                        reason,
                        at,
                        until));
        var recipients = new TreeSet<>(mapper.owners(scope.projectId()));
        recipients.add(recipient);
        for (UUID person : recipients) require(entry.publish(event, person, action, at));
        return receipt(stored, false);
    }

    private Receipt replay(Context c, String key, String fingerprint) {
        if (!mapper.keyLock(c.caller().id(), key)) unavailable();
        var saved = mapper.key(c.caller().id(), key);
        if (saved == null) return null;
        if (saved.fingerprint() == null
                || !now().isBefore(saved.expiresAt())
                || !saved.fingerprint().equals(hash(fingerprint)))
            throw new ApiException(ApiErrorCode.IDEMPOTENCY_CONFLICT);
        time.before(saved.expiresAt());
        return receipt(required(mapper.operation(saved.operationId(), c.caller().id())), true);
    }

    private Receipt receipt(ProjectMembershipMapper.Operation row, boolean repeated) {
        return new Receipt(
                row.operationId(),
                row.projectId(),
                row.action(),
                row.targetId(),
                row.outcome(),
                row.acceptedAt(),
                repeated,
                mapper.operationNotificationRecorded(row.operationId())
                        ? "INTENT_RECORDED"
                        : "NOT_REQUIRED");
    }

    private Invitation view(ProjectMembershipMapper.Invitation row) {
        boolean expired = row.state().equals("PENDING") && !now().isBefore(row.expiresAt());
        return new Invitation(
                row.invitationId(),
                row.projectId(),
                row.principalId(),
                row.issuerId(),
                row.issuedAt(),
                row.expiresAt(),
                expired ? "EXPIRED" : row.state(),
                Long.toString(row.revision()),
                expired ? row.expiresAt() : row.endedAt());
    }

    private void pending(ProjectMembershipMapper.Invitation row) {
        if (!row.state().equals("PENDING")) conflict();
        if (!now().isBefore(row.expiresAt()))
            throw new ApiException(ApiErrorCode.INVITATION_EXPIRED);
        time.before(row.expiresAt());
    }

    private static void requireInvitationVersion(
            ProjectMembershipMapper.Invitation row, String expected) {
        if (expected == null) throw new ApiException(ApiErrorCode.PRECONDITION_REQUIRED);
        if (!Long.toString(row.revision()).equals(expected))
            throw new ApiException(ApiErrorCode.PRECONDITION_FAILED);
    }

    private static void requireVersions(
            ProjectMapper.Row row, String management, String owners, String match) {
        new ResourceVersion(row.managementVersion()).requireIfMatch(match);
        if (!Long.toString(row.managementVersion()).equals(management)
                || !Long.toString(row.ownerSetVersion()).equals(owners))
            throw new ApiException(ApiErrorCode.PRECONDITION_FAILED);
    }

    private <T> T browser(EntryActor actor, boolean write, Function<Context, T> work) {
        return browser(actor, write, false, work);
    }

    private <T> T browser(
            EntryActor actor, boolean write, boolean selfReduction, Function<Context, T> work) {
        java.util.function.BiFunction<LoginFacts, Instant, T> authorized =
                (login, deadline) -> {
                    if (!(write ? entry.exclusiveGate() : entry.shareGate())) unavailable();
                    Facts caller;
                    if (write && !selfReduction)
                        caller = facts.ownWithReadiness(issuer, actor.subject());
                    else {
                        caller = facts.own(issuer, actor.subject());
                        if (!selfReduction) {
                            usable(caller);
                            if (facts.shareProfiles(List.of(caller.id())).size() != 1)
                                unavailable();
                            caller = facts.ownWithReadiness(issuer, actor.subject());
                        }
                    }
                    usable(caller);
                    if (!selfReduction)
                        org.las.log.authorization.PeopleAdmission.requireCaller(
                                Boolean.TRUE.equals(caller.ready()));
                    T result =
                            work.apply(
                                    new Context(
                                            actor, caller, login.processGeneration(), deadline));
                    var current = facts.own(issuer, actor.subject());
                    usable(current);
                    time.before(deadline);
                    return result;
                };
        return selfReduction
                ? loginAuthority.ordinary(actor, authorized)
                : loginAuthority.qualified(actor, authorized);
    }

    private ProtectedCursor.Context binding(Context c, String purpose, UUID project, int limit) {
        return new ProtectedCursor.Context(
                purpose,
                c.caller().id(),
                c.actor().login().loginId(),
                c.generation(),
                project == null ? "SELF" : "PROJECT:" + project,
                "",
                "CREATED_DESC",
                limit);
    }

    private static Instant lastTime(ProtectedCursor.Page page) {
        try {
            return page.lastTime() == null ? null : Instant.parse(page.lastTime());
        } catch (DateTimeException failure) {
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        }
    }

    private static String hash(String body) {
        try {
            return HexFormat.of()
                    .formatHex(
                            MessageDigest.getInstance("SHA-256")
                                    .digest(body.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private Instant now() {
        return time.instant().truncatedTo(ChronoUnit.MICROS);
    }

    private static int limit(Integer n) {
        int value = n == null ? 20 : n;
        if (value < 1 || value > 100) throw new ApiException(ApiErrorCode.VALIDATION_FAILED);
        return value;
    }

    private static void validKey(String key, boolean confirmed) {
        if (!confirmed || key == null || !key.matches("[A-Za-z0-9._:-]{8,128}")) invalid();
    }

    private static void usable(Facts f) {
        if (f == null || !f.entered()) throw new ApiException(ApiErrorCode.ACCESS_DENIED);
        if (f.terminal()) throw new ApiException(ApiErrorCode.SSO_ACCESS_DENIED);
        if (f.suspended()) throw new ApiException(ApiErrorCode.PLATFORM_ACCESS_SUSPENDED);
    }

    private static <T> T required(T value) {
        if (value == null) unavailable();
        return value;
    }

    private static void require(int n) {
        if (n != 1) unavailable();
    }

    private static void unavailable() {
        throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }

    private static void invalid() {
        throw new ApiException(ApiErrorCode.INVALID_REQUEST);
    }

    private static void missing() {
        throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
    }

    private static void invitationMissing() {
        throw new ApiException(ApiErrorCode.INVITATION_UNAVAILABLE);
    }

    private static void conflict() {
        throw new ApiException(ApiErrorCode.STATE_CONFLICT);
    }

    public VisibleWindow<ActionItem> pendingActions(EntryActor actor, UUID after, int limit) {
        return browser(
                actor,
                false,
                true,
                c ->
                        ActionItem.page(
                                mapper.pendingActions(c.caller().id(), now(), after, limit + 1),
                                limit,
                                time::before));
    }
}
