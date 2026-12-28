package org.las.log.server;

import static org.las.log.server.WhitelistAccess.safe;

import java.time.*;
import java.util.*;
import org.las.log.api.*;
import org.las.log.api.text.InputText;
import org.las.log.authorization.*;
import org.las.log.authorization.AuthorizationSubjects;
import org.las.log.authorization.AuthorizationSubjects.Facts;
import org.las.log.identity.access.*;
import org.las.log.identity.session.*;
import org.las.log.platform.PlatformJournal;
import org.las.log.platform.PlatformMutation;
import org.las.log.platform.entry.EntryActor;
import org.las.log.server.WhitelistAccess.Context;
import org.las.log.server.WhitelistAccess.Mode;
import org.las.log.server.infrastructure.*;
import org.springframework.transaction.PlatformTransactionManager;

/** Exact scoped review. An approval record is not a game-admission response. */
public final class WhitelistReviewService {
    public record QueueItem(
            UUID applicationId,
            UUID principalId,
            String revision,
            String rulesVersion,
            Instant submittedAt,
            boolean selfReview,
            ServerPerson person) {}

    public record RenewalOriginal(
            UUID entitlementId, String revision, String state, Instant expiresAt) {}

    public record Preview(
            WhitelistApplicationService.Detail application,
            UUID applicantPrincipalId,
            String acceptedRules,
            RenewalOriginal renewalOriginal) {}

    public record Result(
            WhitelistApplicationService.Detail application, boolean alreadyProcessed) {}

    public record Entitlement(
            UUID entitlementId,
            UUID serverId,
            UUID applicationId,
            String source,
            String state,
            String revision,
            Instant createdAt,
            Instant expiresAt,
            Instant endedAt) {}

    private final WhitelistReviewMapper mapper;
    private final WhitelistApplicationMapper applications;
    private final ServerMapper servers;
    private final WhitelistEntitlementLifecycle lifecycle;
    private final ServerAuthority authority;
    private final PlatformMutation entry;
    private final AuthorizationSubjects facts;
    private final SsoAccessObservationService access;
    private final String issuer;
    private final Clock clock;
    private final WhitelistMutationAudit audit;
    private final WhitelistAccess browser;
    private final BanPolicy bans;
    private final ServerParticipationPolicy participation;
    private final org.las.log.platform.retention.BusinessTextProjection text;

    public WhitelistReviewService(
            WhitelistReviewMapper mapper,
            org.las.log.platform.retention.BusinessTextMetadata metadata,
            WhitelistApplicationMapper applications,
            ServerMapper servers,
            WhitelistEntitlementLifecycle lifecycle,
            ServerAuthority authority,
            PlatformMutation entry,
            AuthorizationSubjects facts,
            SsoAccessObservationService access,
            SessionTokenCustody sessions,
            String issuer,
            Clock clock,
            PlatformTransactionManager transactions,
            BanPolicy bans,
            ServerParticipationPolicy participation) {
        this.mapper = mapper;
        this.applications = applications;
        this.servers = servers;
        this.lifecycle = lifecycle;
        this.authority = authority;
        this.entry = entry;
        this.facts = facts;
        this.access = access;
        this.issuer = issuer;
        this.clock = clock;
        this.bans = Objects.requireNonNull(bans);
        this.participation = Objects.requireNonNull(participation);
        this.text = new org.las.log.platform.retention.BusinessTextProjection(metadata, clock);
        browser = new WhitelistAccess(entry, facts, sessions, access, issuer, text);
        audit = new WhitelistMutationAudit("WHITELIST_REVIEW_ATTEMPT", entry, clock, transactions);
    }

    public List<QueueItem> queue(EntryActor actor, UUID server) {
        return readManaged(
                actor,
                server,
                context -> {
                    var rows = mapper.pending(server);
                    if (rows.isEmpty()) return List.of();
                    var applicants =
                            rows.stream()
                                    .map(WhitelistApplicationMapper.Row::principalId)
                                    .distinct()
                                    .toList();
                    var people = new HashMap<UUID, ServerPerson>();
                    for (var person : servers.people(applicants))
                        people.put(person.principalId(), person);
                    return rows.stream()
                            .map(
                                    row ->
                                            new QueueItem(
                                                    row.id(),
                                                    row.principalId(),
                                                    Long.toString(row.revision()),
                                                    Long.toString(row.rulesVersion()),
                                                    row.submittedAt(),
                                                    row.principalId().equals(context.caller().id()),
                                                    people.get(row.principalId())))
                            .toList();
                });
    }

    public Preview preview(EntryActor actor, UUID server, UUID application) {
        return readManaged(
                actor,
                server,
                context -> {
                    var row = application(server, application, false);
                    var rule = servers.rules(row.rulesId());
                    if (rule == null
                            || !rule.serverId().equals(server)
                            || rule.version() != row.rulesVersion()) unavailable();
                    RenewalOriginal original = null;
                    if (row.renewalEntitlementId() != null) {
                        var source = mapper.entitlement(row.renewalEntitlementId());
                        if (source == null) unavailable();
                        original =
                                new RenewalOriginal(
                                        source.id(),
                                        Long.toString(source.revision()),
                                        source.state(),
                                        source.expiresAt());
                    }
                    return new Preview(detail(row), row.principalId(), rule.body(), original);
                });
    }

    private <T> T readManaged(
            EntryActor actor, UUID server, java.util.function.Function<Context, T> work) {
        return safe(
                () ->
                        browser.qualified(
                                actor,
                                Mode.READY_READ,
                                null,
                                context -> {
                                    var proof = management(context, server);
                                    var result = work.apply(context);
                                    authority.recheck(
                                            context.caller(), reviewRequest(server), proof);
                                    return result;
                                }));
    }

    public Result decide(
            EntryActor actor,
            UUID server,
            UUID application,
            String decision,
            String note,
            Instant expires,
            boolean confirmed,
            String expected,
            String requestId) {
        return decide(
                actor,
                server,
                application,
                decision,
                note,
                expires,
                confirmed,
                expected,
                null,
                requestId);
    }

    public Result decide(
            EntryActor actor,
            UUID server,
            UUID application,
            String decision,
            String note,
            Instant expires,
            boolean confirmed,
            String expected,
            String expectedEntitlementRevision,
            String requestId) {
        return audit.attempt(
                actor,
                application,
                requestId,
                () -> {
                    if (!confirmed
                            || decision == null
                            || !Set.of("APPROVE", "REJECT").contains(decision)
                            || (decision.equals("REJECT") && expires != null)) invalid();
                    if (expected == null)
                        throw new ApiException(ApiErrorCode.PRECONDITION_REQUIRED);
                    var command =
                            new Decision(
                                    decision, note(note), precision(expires), expected, requestId);
                    var initial =
                            browser.qualified(
                                    actor,
                                    Mode.READY_READ,
                                    null,
                                    context -> {
                                        management(context, server);
                                        return application(server, application, false);
                                    });
                    Long sourceRevision = renewalRevision(initial, expectedEntitlementRevision);
                    // Resolve SSO before acquiring the exclusive gate. Re-read the application
                    // under lock.
                    var applicant = applicant(initial, command);
                    return browser.qualified(
                            actor,
                            Mode.READY_WRITE,
                            applicant == null ? null : applicant.observed(),
                            context ->
                                    decideLocked(
                                            context,
                                            server,
                                            application,
                                            command,
                                            sourceRevision,
                                            applicant));
                });
    }

    private record Decision(
            String action, String note, Instant deadline, String expected, String requestId) {
        boolean approves() {
            return action.equals("APPROVE");
        }
    }

    private record Applicant(Facts selected, SsoAccessObservation observed) {}

    private record Approval(
            UUID entitlement,
            Instant originalDeadline,
            Facts target,
            ServerParticipationPolicy.Proof eligibility) {}

    private static Long renewalRevision(WhitelistApplicationMapper.Row initial, String expected) {
        if (initial.renewalEntitlementId() != null)
            return WhitelistApplicationService.revision(expected);
        if (expected != null) invalid();
        return null;
    }

    private Applicant applicant(WhitelistApplicationMapper.Row initial, Decision command) {
        if (!initial.state().equals("SUBMITTED") || !command.approves()) return null;
        var target = facts.target(initial.principalId());
        if (target == null || !target.entered() || !issuer.equals(target.issuer()))
            throw new ApiException(ApiErrorCode.STATE_CONFLICT);
        return new Applicant(target, access.current(target.subject()));
    }

    private Result decideLocked(
            Context context,
            UUID server,
            UUID application,
            Decision command,
            Long sourceRevision,
            Applicant applicant) {
        management(context, server);
        var row = application(server, application, true);
        if (!row.state().equals("SUBMITTED")) {
            management(context, server);
            return new Result(detail(row), true);
        }
        new ResourceVersion(row.revision()).requireIfMatch(command.expected());
        if (row.revision() == Long.MAX_VALUE) unavailable();
        boolean self = row.principalId().equals(context.caller().id());
        if ((!command.approves() || self) && command.note() == null) invalid();
        var original = lockRenewal(row, sourceRevision);
        var approval =
                command.approves() ? approve(context, row, command, original, applicant) : null;
        persistDecision(
                context, row, command, self, approval == null ? null : approval.entitlement());
        var result = new Result(detail(applications.get(application)), false);
        management(context, server);
        if (approval != null) {
            participation.recheckEligibility(approval.target(), approval.eligibility());
            if ((command.deadline() != null && !now().isBefore(command.deadline()))
                    || (approval.originalDeadline() != null
                            && !now().isBefore(approval.originalDeadline())))
                throw new ApiException(ApiErrorCode.STATE_CONFLICT);
        }
        return result;
    }

    private WhitelistReviewMapper.Entitlement lockRenewal(
            WhitelistApplicationMapper.Row row, Long revision) {
        if (row.renewalEntitlementId() == null) return null;
        var original = mapper.lockEntitlement(row.renewalEntitlementId());
        if (original == null || revision == null || original.revision() != revision)
            throw new ApiException(ApiErrorCode.PRECONDITION_FAILED);
        if (!original.principalId().equals(row.principalId())
                || !original.serverId().equals(row.serverId())) unavailable();
        return original;
    }

    private Approval approve(
            Context context,
            WhitelistApplicationMapper.Row row,
            Decision command,
            WhitelistReviewMapper.Entitlement original,
            Applicant applicant) {
        var target = eligibleApplicant(row, applicant);
        String relationship = row.source().equals("VISITOR_SELF") ? "VISITOR" : "MEMBER";
        var eligibility = participation.requireEligibility(target, row.serverId(), relationship);
        boolean extend =
                original != null
                        && original.state().equals("ACTIVE")
                        && original.expiresAt() != null
                        && now().isBefore(original.expiresAt());
        UUID entitlement;
        if (extend) {
            lifecycle.renew(
                    original,
                    row.id(),
                    command.deadline(),
                    context.caller().id(),
                    command.note(),
                    context.actor(),
                    command.requestId());
            entitlement = original.id();
        } else {
            entitlement = createEntitlement(context.actor(), row, command, original, relationship);
        }
        if (original != null) {
            require(
                    applications.insertRenewalOutcome(
                            new WhitelistApplicationMapper.RenewalOutcome(
                                    row.id(),
                                    row.principalId(),
                                    row.serverId(),
                                    original.id(),
                                    entitlement,
                                    extend ? "EXTENDED" : "REPLACED",
                                    extend ? original.revision() + 1 : 0,
                                    command.deadline())));
        }
        return new Approval(entitlement, extend ? original.expiresAt() : null, target, eligibility);
    }

    private Facts eligibleApplicant(WhitelistApplicationMapper.Row row, Applicant applicant) {
        bans.requireNotBanned(row.principalId(), row.serverId());
        if (applicant == null
                || applicant.observed() == null
                || applicant.observed().state().decision() != SsoAccessState.Decision.ALLOWED)
            throw new ApiException(ApiErrorCode.STATE_CONFLICT);
        facts.shareProfiles(List.of(row.principalId()));
        var current = facts.targetWithReadiness(row.principalId());
        if (current == null
                || !current.issuer().equals(applicant.selected().issuer())
                || !current.subject().equals(applicant.selected().subject())
                || current.suspended()
                || current.terminal()) throw new ApiException(ApiErrorCode.STATE_CONFLICT);
        PeopleAdmission.requireTarget(Boolean.TRUE.equals(current.ready()));
        return current;
    }

    private UUID createEntitlement(
            EntryActor actor,
            WhitelistApplicationMapper.Row row,
            Decision command,
            WhitelistReviewMapper.Entitlement original,
            String relationship) {
        if (original != null
                && (!Set.of("ACTIVE", "EXPIRED").contains(original.state())
                        || original.expiresAt() == null
                        || now().isBefore(original.expiresAt())))
            throw new ApiException(ApiErrorCode.STATE_CONFLICT);
        lifecycle.expireScope(row.principalId(), row.serverId());
        Instant time = now();
        if (command.deadline() != null && !time.isBefore(command.deadline())) invalid();
        var entitlement =
                new WhitelistReviewMapper.Entitlement(
                        BusinessIds.at(time),
                        row.principalId(),
                        row.serverId(),
                        row.id(),
                        "APPLICATION_APPROVAL",
                        relationship,
                        time,
                        command.deadline(),
                        "ACTIVE",
                        0,
                        null);
        require(mapper.insertEntitlement(entitlement));
        lifecycle.record(entitlement, "CREATED", actor, command.requestId());
        return entitlement.id();
    }

    private void persistDecision(
            Context context,
            WhitelistApplicationMapper.Row row,
            Decision command,
            boolean self,
            UUID entitlement) {
        Instant reviewedAt = now();
        require(
                mapper.decide(
                        row.id(),
                        command.approves() ? "APPROVED" : "REJECTED",
                        command.approves() ? "APPLICATION_APPROVED" : "APPLICATION_REJECTED",
                        reviewedAt));
        require(
                mapper.insertReview(
                        new WhitelistReviewMapper.Review(
                                row.id(),
                                row.principalId(),
                                row.serverId(),
                                command.action(),
                                context.caller().id(),
                                reviewedAt,
                                command.note(),
                                self,
                                entitlement)));
        record(context, row, command.action(), self, command.requestId());
    }

    public List<Entitlement> ownEntitlements(EntryActor actor, UUID server) {
        return safe(
                () ->
                        browser.qualified(
                                actor,
                                Mode.READ,
                                null,
                                context -> {
                                    if (servers.share(server) == null)
                                        throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
                                    var result =
                                            mapper.own(context.caller().id(), server).stream()
                                                    .map(this::entitlement)
                                                    .toList();
                                    if (result.stream()
                                            .anyMatch(
                                                    row ->
                                                            row.state().equals("ACTIVE")
                                                                    && row.expiresAt() != null
                                                                    && !now().isBefore(
                                                                                    row
                                                                                            .expiresAt())))
                                        throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                                    return result;
                                }));
    }

    private static AuthorizationRequest reviewRequest(UUID server) {
        return new AuthorizationRequest("server.whitelist_application.review", "SERVER", server);
    }

    private DomainAuthority.Proof management(Context context, UUID server) {
        var proof = authority.resolve(context.caller(), reviewRequest(server));
        if (!proof.candidate() || (proof.until() != null && !now().isBefore(proof.until())))
            throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
        return proof;
    }

    private WhitelistApplicationMapper.Row application(UUID server, UUID id, boolean lock) {
        var row = lock ? applications.lock(id) : applications.get(id);
        if (row == null || !row.serverId().equals(server))
            throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
        return row;
    }

    private WhitelistApplicationService.Detail detail(WhitelistApplicationMapper.Row row) {
        if (row == null) unavailable();
        var review = mapper.review(row.id());
        var outcome = applications.renewalOutcome(row.id());
        return WhitelistApplicationService.detail(
                row, review, outcome, text.fields("APPLICATION", row.id()));
    }

    private Entitlement entitlement(WhitelistReviewMapper.Entitlement row) {
        boolean due =
                row.state().equals("ACTIVE")
                        && row.expiresAt() != null
                        && !now().isBefore(row.expiresAt());
        return new Entitlement(
                row.id(),
                row.serverId(),
                row.applicationId(),
                row.source(),
                due ? "EXPIRED" : row.state(),
                Long.toString(row.revision()),
                row.createdAt(),
                row.expiresAt(),
                due ? row.expiresAt() : row.endedAt());
    }

    private void record(
            Context context,
            WhitelistApplicationMapper.Row row,
            String decision,
            boolean self,
            String requestId) {
        require(mapper.advanceGate());
        Instant time = now();
        UUID event = BusinessIds.at(time);
        require(
                entry.audit(
                        new PlatformJournal.Audit(
                                event,
                                context.actor().issuer(),
                                context.actor().subject(),
                                "WHITELIST_APPLICATION_REVIEWED",
                                row.id(),
                                "SUCCEEDED",
                                self ? "SELF_REVIEW_" + decision : "REVIEW_" + decision,
                                null,
                                null,
                                requestId,
                                time,
                                time.atOffset(ZoneOffset.UTC).plusYears(2).toInstant())));
        var recipients = new TreeSet<UUID>();
        recipients.add(row.principalId());
        recipients.add(context.caller().id());
        for (var role : servers.assignments(row.serverId()))
            if (role.state().equals("ACTIVE")
                    && (role.expiresAt() == null || now().isBefore(role.expiresAt())))
                recipients.add(role.principalId());
        for (UUID recipient : recipients)
            require(entry.publish(event, recipient, "WHITELIST_APPLICATION_REVIEWED", time));
    }

    private static String note(String value) {
        if (value == null) return null;
        if (value.length() > 512) invalid();
        return InputText.text(value, 512, false, false);
    }

    private Instant now() {
        return precision(clock.instant());
    }

    private static Instant precision(Instant time) {
        return time == null ? null : time.truncatedTo(java.time.temporal.ChronoUnit.MICROS);
    }

    private static void require(int count) {
        if (count != 1) unavailable();
    }

    private static void unavailable() {
        throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }

    private static void invalid() {
        throw new ApiException(ApiErrorCode.INVALID_REQUEST);
    }
}
