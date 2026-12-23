package org.las.log.project;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.*;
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
import org.las.log.platform.entry.EntryActor;
import org.las.log.server.ServerText;
import org.las.log.time.TimeAuthority;

/** Current-set consensus and narrowly scoped platform ownership intervention. */
public final class ProjectOwnerService {
    public record Guard(long managementVersion, long ownerSetVersion, boolean confirmed) {}

    public record Proposal(
            UUID proposalId,
            UUID projectId,
            UUID proposerId,
            UUID candidatePrincipalId,
            String ownerSetVersion,
            String state,
            String revision,
            Instant createdAt,
            Instant endedAt) {}

    public record Response(
            UUID principalId, String response, Instant respondedAt, String ownerSetVersion) {}

    public record Detail(Proposal proposal, List<Response> responses) {}

    public record Receipt(
            UUID operationId,
            UUID projectId,
            String action,
            UUID targetId,
            String outcome,
            Instant acceptedAt,
            boolean repeated,
            String notificationStatus) {}

    public record Page<T>(List<T> items, String nextCursor) {}

    private record Context(EntryActor actor, Facts caller, UUID generation) {}

    private final ProjectOwnerMapper owners;
    private final ProjectMembershipMapper members;
    private final ProjectMapper projects;
    private final PlatformMutation entry;
    private final AuthorizationSubjects facts;
    private final SessionTokenCustody sessions;
    private final PasswordEvidenceCustody passwords;
    private final SsoAccessObservationService access;
    private final TimeAuthority time;
    private final ProtectedCursor cursor;
    private final String issuer;

    public ProjectOwnerService(
            ProjectOwnerMapper owners,
            ProjectMembershipMapper members,
            ProjectMapper projects,
            PlatformMutation entry,
            AuthorizationSubjects facts,
            SessionTokenCustody sessions,
            PasswordEvidenceCustody passwords,
            SsoAccessObservationService access,
            TimeAuthority time,
            ProtectedCursor cursor,
            String issuer) {
        this.owners = owners;
        this.members = members;
        this.projects = projects;
        this.entry = entry;
        this.facts = facts;
        this.sessions = sessions;
        this.passwords = passwords;
        this.access = access;
        this.time = time;
        this.cursor = cursor;
        this.issuer = issuer;
    }

    public Page<ProjectOwnerMapper.Owner> owners(
            EntryActor actor, UUID project, Integer requested, String token) {
        int limit = limit(requested);
        return browser(
                actor,
                List.of(),
                false,
                false,
                c -> {
                    audience(c, project);
                    var binding = binding(c, project, "PROJECT_OWNERS", "PRINCIPAL_ASC", limit);
                    var page = token == null ? cursor.first(binding) : cursor.read(binding, token);
                    var rows = owners.owners(project, page.lastId(), limit + 1);
                    String next = null;
                    if (rows.size() > limit) {
                        rows = rows.subList(0, limit);
                        next =
                                cursor.next(
                                        binding, page, "PRINCIPAL", rows.getLast().principalId());
                    }
                    audience(c, project);
                    return new Page<>(List.copyOf(rows), next);
                });
    }

    public Page<Proposal> proposals(
            EntryActor actor, UUID project, Integer requested, String token) {
        int limit = limit(requested);
        return browser(
                actor,
                List.of(),
                false,
                false,
                c -> {
                    proposalReview(c, project);
                    var binding =
                            binding(c, project, "PROJECT_OWNER_PROPOSALS", "CREATED_DESC", limit);
                    var page = token == null ? cursor.first(binding) : cursor.read(binding, token);
                    var rows = owners.proposals(project, lastTime(page), page.lastId(), limit + 1);
                    String next = null;
                    if (rows.size() > limit) {
                        rows = rows.subList(0, limit);
                        var last = rows.getLast();
                        next =
                                cursor.next(
                                        binding,
                                        page,
                                        last.createdAt().toString(),
                                        last.proposalId());
                    }
                    proposalReview(c, project);
                    return new Page<>(rows.stream().map(ProjectOwnerService::view).toList(), next);
                });
    }

    public Detail detail(EntryActor actor, UUID project, UUID proposal) {
        return browser(
                actor,
                List.of(),
                false,
                false,
                c -> {
                    proposalReview(c, project);
                    var row = proposal(project, proposal);
                    var result =
                            new Detail(
                                    view(row),
                                    owners.responses(proposal).stream()
                                            .map(
                                                    r ->
                                                            new Response(
                                                                    r.principalId(),
                                                                    r.response(),
                                                                    r.respondedAt(),
                                                                    Long.toString(
                                                                            r.ownerSetVersion())))
                                            .toList());
                    proposalReview(c, project);
                    return result;
                });
    }

    public Receipt propose(
            EntryActor actor,
            UUID project,
            UUID candidate,
            Guard guard,
            String expected,
            String key,
            String requestId) {
        validate(guard, key);
        if (candidate == null) invalid();
        var evidence =
                commandEvidence(
                        actor,
                        key,
                        () -> {
                            preflight(actor, project, false);
                            return targetEvidence(candidate);
                        });
        return browser(
                actor,
                evidence,
                true,
                false,
                c ->
                        command(
                                c,
                                project,
                                key,
                                hash("PROPOSE", project, candidate, guard, expected),
                                () -> {
                                    var row = locked(project);
                                    owner(c, project, true);
                                    versions(row, guard, expected);
                                    eligible(candidate, project, true);
                                    if (members.owners(project).contains(candidate)
                                            || owners.pendingCandidate(project, candidate))
                                        conflict();
                                    Instant at = now();
                                    UUID id = BusinessIds.at(at);
                                    require(
                                            owners.propose(
                                                    new ProjectOwnerMapper.Proposal(
                                                            id,
                                                            project,
                                                            c.caller().id(),
                                                            candidate,
                                                            row.ownerSetVersion(),
                                                            "PENDING",
                                                            0,
                                                            at,
                                                            null)));
                                    require(members.advance(project, at));
                                    return record(
                                            c,
                                            project,
                                            "OWNER_PROPOSE",
                                            id,
                                            "PENDING",
                                            null,
                                            requestId,
                                            at,
                                            members.owners(project));
                                }));
    }

    public Receipt respond(
            EntryActor actor,
            UUID project,
            UUID proposal,
            String response,
            long revision,
            Guard guard,
            String expected,
            String key,
            String requestId) {
        validate(guard, key);
        if (revision < 0 || response == null || !Set.of("APPROVE", "REJECT").contains(response))
            invalid();
        var evidence =
                commandEvidence(
                        actor,
                        key,
                        () -> {
                            UUID candidate =
                                    browser(
                                            actor,
                                            List.of(),
                                            false,
                                            false,
                                            c -> {
                                                owner(c, project, false);
                                                return proposal(project, proposal)
                                                        .candidatePrincipalId();
                                            });
                            return response.equals("APPROVE")
                                    ? targetEvidence(candidate)
                                    : List.of();
                        });
        return browser(
                actor,
                evidence,
                true,
                response.equals("APPROVE"),
                c ->
                        command(
                                c,
                                project,
                                key,
                                hash(
                                        "RESPOND", project, proposal, response, revision, guard,
                                        expected),
                                () -> {
                                    var row = locked(project);
                                    owner(c, project, true);
                                    versions(row, guard);
                                    var pending = proposal(project, proposal);
                                    new ResourceVersion(pending.revision())
                                            .requireIfMatch(expected);
                                    if (revision != pending.revision()) stale();
                                    pending(pending, row);
                                    if (owners.responses(proposal).stream()
                                            .anyMatch(r -> r.principalId().equals(c.caller().id())))
                                        conflict();
                                    if (response.equals("APPROVE"))
                                        eligible(pending.candidatePrincipalId(), project, true);
                                    Instant at = now();
                                    require(
                                            owners.respond(
                                                    proposal,
                                                    c.caller().id(),
                                                    response,
                                                    row.ownerSetVersion(),
                                                    at));
                                    String outcome;
                                    if (response.equals("REJECT")) {
                                        require(owners.finish(proposal, "REJECTED", at));
                                        require(members.advance(project, at));
                                        outcome = "REJECTED";
                                    } else if (owners.unanimous(
                                            proposal, project, row.ownerSetVersion())) {
                                        eligible(pending.candidatePrincipalId(), project, true);
                                        require(owners.finish(proposal, "APPROVED", at));
                                        require(
                                                owners.add(
                                                        project,
                                                        pending.candidatePrincipalId(),
                                                        "OWNER_CONSENSUS",
                                                        at));
                                        require(owners.advance(project, at));
                                        outcome = "APPROVED";
                                    } else {
                                        require(owners.touch(proposal));
                                        require(members.advance(project, at));
                                        outcome = "PENDING";
                                    }
                                    var notified = new TreeSet<>(members.owners(project));
                                    if (outcome.equals("APPROVED"))
                                        notified.add(pending.candidatePrincipalId());
                                    return record(
                                            c,
                                            project,
                                            "OWNER_" + response,
                                            proposal,
                                            outcome,
                                            null,
                                            requestId,
                                            at,
                                            notified);
                                }));
    }

    public Receipt cancel(
            EntryActor actor,
            UUID project,
            UUID proposal,
            long revision,
            Guard guard,
            String expected,
            String key,
            String requestId) {
        validate(guard, key);
        if (revision < 0) invalid();
        return browser(
                actor,
                List.of(),
                true,
                false,
                c ->
                        command(
                                c,
                                project,
                                key,
                                hash("CANCEL", project, proposal, revision, guard, expected),
                                () -> {
                                    var row = locked(project);
                                    owner(c, project, true);
                                    versions(row, guard);
                                    var pending = proposal(project, proposal);
                                    if (!pending.proposerId().equals(c.caller().id())) missing();
                                    new ResourceVersion(pending.revision())
                                            .requireIfMatch(expected);
                                    if (revision != pending.revision()) stale();
                                    pending(pending, row);
                                    Instant at = now();
                                    require(owners.finish(proposal, "CANCELLED", at));
                                    require(members.advance(project, at));
                                    return record(
                                            c,
                                            project,
                                            "OWNER_CANCEL",
                                            proposal,
                                            "CANCELLED",
                                            null,
                                            requestId,
                                            at,
                                            members.owners(project));
                                }));
    }

    public Receipt exit(
            EntryActor actor,
            UUID project,
            Guard guard,
            String expected,
            String key,
            String requestId) {
        validate(guard, key);
        return browser(
                actor,
                List.of(),
                true,
                false,
                true,
                c ->
                        command(
                                c,
                                project,
                                key,
                                hash("EXIT", project, guard, expected),
                                () -> {
                                    var row = locked(project);
                                    owner(c, project, true);
                                    versions(row, guard, expected);
                                    var notified = members.owners(project);
                                    if (notified.size() < 2) lastOwner();
                                    Instant at = now();
                                    require(owners.remove(project, c.caller().id()));
                                    require(owners.advance(project, at));
                                    return record(
                                            c,
                                            project,
                                            "OWNER_EXIT",
                                            c.caller().id(),
                                            "ENDED",
                                            null,
                                            requestId,
                                            at,
                                            notified);
                                }));
    }

    public Receipt replace(
            EntryActor actor,
            UUID project,
            UUID target,
            String context,
            String reason,
            String lifecycle,
            String archiveReason,
            Guard guard,
            String expected,
            String key,
            String requestId) {
        validate(guard, key);
        String text = intervention(context, reason);
        if (target == null
                || !"ARCHIVED".equals(lifecycle)
                || archiveReason == null
                || !Set.of("SOLE_OWNER_DELETED", "SOLE_OWNER_DEMOTED").contains(archiveReason))
            invalid();
        var evidence =
                commandEvidence(
                        actor,
                        key,
                        () -> {
                            preflight(actor, project, true);
                            return targetEvidence(target);
                        });
        return browser(
                actor,
                evidence,
                true,
                true,
                c ->
                        command(
                                c,
                                project,
                                key,
                                hash(
                                        "REPLACE",
                                        project,
                                        target,
                                        context,
                                        reason,
                                        lifecycle,
                                        archiveReason,
                                        guard,
                                        expected),
                                () -> {
                                    platform(c);
                                    var row = locked(project);
                                    versions(row, guard, expected);
                                    if (!row.lifecycle().equals(lifecycle)
                                            || !archiveReason.equals(owners.archiveReason(project))
                                            || !members.owners(project).isEmpty()) conflict();
                                    eligible(target, project, false);
                                    Instant at = now();
                                    if (!owners.currentMember(project, target))
                                        require(
                                                members.join(
                                                        BusinessIds.at(at), project, target, at));
                                    require(
                                            owners.add(
                                                    project,
                                                    target,
                                                    "PLATFORM_INTERVENTION_REPLACEMENT",
                                                    at));
                                    require(owners.advance(project, at));
                                    return record(
                                            c,
                                            project,
                                            "OWNER_REPLACEMENT",
                                            target,
                                            "APPOINTED",
                                            context + ": " + text,
                                            requestId,
                                            at,
                                            List.of(target));
                                }));
    }

    public Receipt remove(
            EntryActor actor,
            UUID project,
            UUID target,
            String context,
            String reason,
            Guard guard,
            String expected,
            String key,
            String requestId) {
        validate(guard, key);
        String text = intervention(context, reason);
        if (target == null) invalid();
        return browser(
                actor,
                List.of(),
                true,
                true,
                c ->
                        command(
                                c,
                                project,
                                key,
                                hash("REMOVE", project, target, context, reason, guard, expected),
                                () -> {
                                    platform(c);
                                    var row = locked(project);
                                    versions(row, guard, expected);
                                    var notified = members.owners(project);
                                    if (!notified.contains(target)) missing();
                                    if (notified.size() < 2) lastOwner();
                                    Instant at = now();
                                    require(owners.remove(project, target));
                                    require(owners.advance(project, at));
                                    return record(
                                            c,
                                            project,
                                            "OWNER_REMOVAL",
                                            target,
                                            "ENDED",
                                            context + ": " + text,
                                            requestId,
                                            at,
                                            notified);
                                }));
    }

    private Receipt command(
            Context c, UUID project, String key, String fingerprint, Supplier<Receipt> mutation) {
        if (!members.keyLock(c.caller().id(), key)) unavailable();
        var stored = members.key(c.caller().id(), key);
        if (stored != null) {
            if (stored.fingerprint() == null
                    || !now().isBefore(stored.expiresAt())
                    || !fingerprint.equals(stored.fingerprint())) keyConflict();
            var original = members.operation(stored.operationId(), c.caller().id());
            if (original == null
                    || !original.projectId().equals(project)
                    || !now().isBefore(original.retainUntil())) keyConflict();
            time.before(stored.expiresAt());
            return receipt(original, true);
        }
        Receipt result = mutation.get();
        require(
                members.keyInsert(
                        c.caller().id(),
                        key,
                        result.operationId(),
                        fingerprint,
                        result.acceptedAt()));
        return result;
    }

    private Receipt record(
            Context c,
            UUID project,
            String action,
            UUID target,
            String outcome,
            String reason,
            String requestId,
            Instant at,
            Collection<UUID> recipients) {
        var row = members.lock(project);
        if (row == null) unavailable();
        UUID operation = BusinessIds.at(at), event = BusinessIds.at(at);
        Instant until = at.atOffset(ZoneOffset.UTC).plusYears(2).toInstant();
        require(members.change(event, project, c.caller().id(), action, target, reason, at, until));
        require(
                entry.audit(
                        new PlatformJournal.Audit(
                                event,
                                issuer,
                                c.actor().subject(),
                                action,
                                project,
                                "SUCCEEDED",
                                reason == null ? "OWNER_GOVERNANCE" : "PLATFORM_INTERVENTION",
                                null,
                                null,
                                requestId,
                                at,
                                until)));
        for (UUID recipient : new TreeSet<>(recipients))
            require(entry.publish(event, recipient, action, at));
        var stored =
                new ProjectMembershipMapper.Operation(
                        operation,
                        c.caller().id(),
                        project,
                        target,
                        action,
                        outcome,
                        row.managementVersion(),
                        row.ownerSetVersion(),
                        at,
                        until);
        require(members.operationInsert(stored));
        return receipt(stored, false);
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

    private ProjectMapper.Row locked(UUID project) {
        var row = members.lock(project);
        if (row == null) missing();
        if (owners.deletionExecuting(project)) readOnly();
        return row;
    }

    private ProjectMapper.Access audience(Context c, UUID project) {
        var current =
                projects.access(
                        project, c.caller().id(), c.caller().member(), isPlatform(c), now());
        if (current == null || !current.readable() || (!current.member() && !isPlatform(c)))
            missing();
        if (current.authorityUntil() != null) time.before(current.authorityUntil());
        return current;
    }

    private void proposalReview(Context c, UUID project) {
        var current = audience(c, project);
        if (!current.owner() && !isPlatform(c)) missing();
    }

    private void owner(Context c, UUID project, boolean mutable) {
        var current = audience(c, project);
        if (!current.owner()) missing();
        if (mutable && (!current.project().lifecycle().equals("ACTIVE") || current.suspended()))
            readOnly();
    }

    private static boolean isPlatform(Context c) {
        return c.caller().member() && c.caller().administrator();
    }

    private static void platform(Context c) {
        if (!isPlatform(c)) throw new ApiException(ApiErrorCode.ACCESS_DENIED);
    }

    private void preflight(EntryActor actor, UUID project, boolean intervention) {
        browser(
                actor,
                List.of(),
                false,
                false,
                c -> {
                    if (intervention) {
                        platform(c);
                        audience(c, project);
                    } else owner(c, project, false);
                    return null;
                });
    }

    private List<SsoAccessObservation> targetEvidence(UUID target) {
        var selected = facts.target(target);
        if (selected == null || !issuer.equals(selected.issuer())) missing();
        var observed = access.current(selected.subject());
        if (!issuer.equals(observed.issuer())) throw new SsoStateUnavailableException();
        if (observed.state().decision() != SsoAccessState.Decision.ALLOWED)
            throw new ApiException(ApiErrorCode.ACCESS_DENIED);
        return List.of(observed);
    }

    private void eligible(UUID target, UUID project, boolean existing) {
        var current = facts.targetWithReadiness(target);
        if (current == null
                || !issuer.equals(current.issuer())
                || current.terminal()
                || !current.entered()
                || !current.member()
                || current.suspended()) throw new ApiException(ApiErrorCode.ACCESS_DENIED);
        org.las.log.authorization.PeopleAdmission.requireTarget(
                Boolean.TRUE.equals(current.ready()));
        if (existing && !owners.currentMember(project, target)) conflict();
    }

    private ProjectOwnerMapper.Proposal proposal(UUID project, UUID id) {
        var row = owners.proposal(id);
        if (row == null || !row.projectId().equals(project)) missing();
        return row;
    }

    private static void pending(ProjectOwnerMapper.Proposal row, ProjectMapper.Row project) {
        if (row.ownerSetVersion() != project.ownerSetVersion() || row.state().equals("STALE"))
            throw new ApiException(ApiErrorCode.PROJECT_OWNER_SET_CHANGED);
        if (!row.state().equals("PENDING")) conflict();
    }

    private List<SsoAccessObservation> commandEvidence(
            EntryActor actor, String key, Supplier<List<SsoAccessObservation>> fresh) {
        boolean replay =
                browser(
                        actor,
                        List.of(),
                        false,
                        false,
                        c -> members.key(c.caller().id(), key) != null);
        return replay ? List.of() : fresh.get();
    }

    private static void versions(ProjectMapper.Row row, Guard guard, String expected) {
        new ResourceVersion(row.managementVersion()).requireIfMatch(expected);
        versions(row, guard);
    }

    private static void versions(ProjectMapper.Row row, Guard guard) {
        if (guard.managementVersion() != row.managementVersion()) stale();
        if (guard.ownerSetVersion() != row.ownerSetVersion())
            throw new ApiException(ApiErrorCode.PROJECT_OWNER_SET_CHANGED);
    }

    private static Proposal view(ProjectOwnerMapper.Proposal row) {
        return new Proposal(
                row.proposalId(),
                row.projectId(),
                row.proposerId(),
                row.candidatePrincipalId(),
                Long.toString(row.ownerSetVersion()),
                row.state(),
                Long.toString(row.revision()),
                row.createdAt(),
                row.endedAt());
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

    private static Instant lastTime(ProtectedCursor.Page page) {
        try {
            return page.lastTime() == null ? null : Instant.parse(page.lastTime());
        } catch (DateTimeException failure) {
            invalid();
            return null;
        }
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
                || guard.managementVersion() < 0
                || guard.ownerSetVersion() < 0
                || !guard.confirmed()
                || key == null
                || !key.matches("[A-Za-z0-9._:-]{8,128}")) invalid();
    }

    private static int limit(Integer requested) {
        int value = requested == null ? 20 : requested;
        if (value < 1 || value > 100) throw new ApiException(ApiErrorCode.VALIDATION_FAILED);
        return value;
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
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private Instant now() {
        return time.instant().truncatedTo(ChronoUnit.MICROS);
    }

    private static void usable(Facts caller) {
        if (caller == null || !caller.entered()) throw new ApiException(ApiErrorCode.ACCESS_DENIED);
        if (caller.terminal()) throw new ApiException(ApiErrorCode.SSO_ACCESS_DENIED);
        if (caller.suspended()) throw new ApiException(ApiErrorCode.PLATFORM_ACCESS_SUSPENDED);
    }

    private <T> T browser(
            EntryActor actor,
            List<SsoAccessObservation> extra,
            boolean write,
            boolean recent,
            Function<Context, T> work) {
        return browser(actor, extra, write, recent, false, work);
    }

    private <T> T browser(
            EntryActor actor,
            List<SsoAccessObservation> extra,
            boolean write,
            boolean recent,
            boolean selfReduction,
            Function<Context, T> work) {
        var observed = access.current(actor.subject());
        if (!issuer.equals(actor.issuer()) || !issuer.equals(observed.issuer()))
            throw new SsoStateUnavailableException();
        if (observed.state().decision() != SsoAccessState.Decision.ALLOWED)
            throw new ApiException(ApiErrorCode.SSO_ACCESS_DENIED);
        var evidence = new ArrayList<>(extra);
        evidence.add(observed);
        return access.withCurrentAll(
                evidence,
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
                                    Supplier<T> command =
                                            () -> {
                                                if (!(write
                                                        ? entry.exclusiveGate()
                                                        : entry.shareGate())) unavailable();
                                                var caller = facts.own(issuer, actor.subject());
                                                usable(caller);
                                                facts.shareProfiles(List.of(caller.id()));
                                                caller =
                                                        selfReduction
                                                                ? facts.own(issuer, actor.subject())
                                                                : facts.ownWithReadiness(
                                                                        issuer, actor.subject());
                                                usable(caller);
                                                if (!selfReduction)
                                                    org.las.log.authorization.PeopleAdmission
                                                            .requireCaller(
                                                                    Boolean.TRUE.equals(
                                                                            caller.ready()));
                                                T result =
                                                        work.apply(
                                                                new Context(
                                                                        actor,
                                                                        caller,
                                                                        login.processGeneration()));
                                                var current = facts.own(issuer, actor.subject());
                                                usable(current);
                                                for (var row : evidence)
                                                    time.before(row.validUntil());
                                                return result;
                                            };
                                    if (!recent) return command.get();
                                    try {
                                        return passwords.withRecent(actor.login(), command);
                                    } catch (SecurityStateException required) {
                                        throw new ApiException(
                                                ApiErrorCode.RECENT_AUTHENTICATION_REQUIRED);
                                    }
                                }));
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

    private static void stale() {
        throw new ApiException(ApiErrorCode.PRECONDITION_FAILED);
    }

    private static void unavailable() {
        throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }

    private static void keyConflict() {
        throw new ApiException(ApiErrorCode.IDEMPOTENCY_CONFLICT);
    }

    private static void lastOwner() {
        throw new ApiException(ApiErrorCode.PROJECT_LAST_OWNER);
    }

    private static void readOnly() {
        throw new ApiException(ApiErrorCode.PROJECT_READ_ONLY);
    }

    public VisibleWindow<ActionItem> pendingActions(EntryActor actor, UUID after, int limit) {
        return browser(
                actor,
                List.of(),
                false,
                false,
                c -> {
                    if (!c.caller().member()) return new VisibleWindow<>(List.of(), null);
                    return ActionItem.page(
                            owners.pendingActions(c.caller().id(), now(), after, limit + 1),
                            limit,
                            time::before);
                });
    }
}
