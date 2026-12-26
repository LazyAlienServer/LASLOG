package org.las.log.server;

import static org.las.log.server.WhitelistAccess.safe;

import java.time.*;
import java.util.*;
import org.las.log.api.*;
import org.las.log.authorization.*;
import org.las.log.authorization.AuthorizationSubjects;
import org.las.log.identity.access.*;
import org.las.log.identity.session.*;
import org.las.log.platform.entry.EntryActor;
import org.las.log.server.WhitelistAccess.Mode;
import org.las.log.server.infrastructure.*;

/** Independent member/visitor sources and exact terminal governance; never a game-admission API. */
public final class EntitlementGovernanceService {
    public record Item(
            UUID entitlementId,
            String source,
            String state,
            String revision,
            Instant createdAt,
            Instant expiresAt,
            Instant endedAt) {}

    public record Target(
            UUID principalId,
            boolean member,
            boolean suspended,
            boolean terminal,
            String serverRevision,
            UUID pendingApplicationId,
            List<Item> entitlements,
            boolean visitorQualified,
            WhitelistSupportService.Support support,
            ServerPerson person) {}

    public record Grant(
            UUID grantorPrincipalId, String reason, boolean selfGrant, Instant grantedAt) {
        @Override
        public String toString() {
            return "GrantAttribution[REDACTED]";
        }
    }

    public record Ending(
            UUID actorPrincipalId,
            String action,
            String reason,
            Instant endedAt,
            String emailStatus) {
        @Override
        public String toString() {
            return "EndingAttribution[REDACTED]";
        }
    }

    public record Invitation(
            UUID invitationId,
            UUID issuerPrincipalId,
            String reason,
            UUID rulesId,
            String rulesVersion,
            Instant grantedAt) {
        @Override
        public String toString() {
            return "InvitationAttribution[REDACTED]";
        }
    }

    public record Detail(
            UUID entitlementId,
            UUID serverId,
            UUID principalId,
            UUID applicationId,
            String source,
            String state,
            String revision,
            Instant createdAt,
            Instant expiresAt,
            Instant endedAt,
            Grant grant,
            Ending ending,
            String eligibility,
            Invitation invitation,
            List<String> expiredTextFields) {
        @Override
        public String toString() {
            return "EntitlementDetail[REDACTED]";
        }
    }

    public record Granted(UUID entitlementId, boolean repeated) {}

    public record Extension(
            UUID extensionId,
            String revision,
            UUID actorPrincipalId,
            Instant previousExpiresAt,
            Instant expiresAt,
            String reason,
            Instant extendedAt,
            boolean reasonExpired) {
        @Override
        public String toString() {
            return "Extension[REDACTED]";
        }
    }

    public record ExecutionStatus(String state, String pendingCommands, String appliedCommands) {}

    public record Ended(Detail detail, ExecutionStatus execution) {}

    private final EntitlementGovernanceMapper mapper;
    private final WhitelistReviewMapper entitlements;
    private final WhitelistApplicationMapper applications;
    private final ServerMapper servers;
    private final WhitelistEntitlementLifecycle lifecycle;
    private final EntitlementAccess guard;
    private final AuthorizationSubjects facts;
    private final SsoAccessObservationService access;
    private final PasswordEvidenceCustody passwords;
    private final BanPolicy bans;
    private final ServerParticipationPolicy participation;
    private final WhitelistSupportService supports;
    private final EntitlementDetails details;
    private static final String GRANT = "server.whitelist_entitlement.grant",
            REMOVE = "server.whitelist_entitlement.remove",
            EXTEND = "server.whitelist_entitlement.extend";

    EntitlementGovernanceService(
            EntitlementGovernanceMapper mapper,
            WhitelistReviewMapper entitlements,
            WhitelistApplicationMapper applications,
            ServerMapper servers,
            WhitelistEntitlementLifecycle lifecycle,
            EntitlementAccess guard,
            AuthorizationSubjects facts,
            SsoAccessObservationService access,
            PasswordEvidenceCustody passwords,
            BanPolicy bans,
            ServerParticipationPolicy participation,
            WhitelistSupportService supports,
            MemberInvitationMapper invitations) {
        this.mapper = mapper;
        this.entitlements = entitlements;
        this.applications = applications;
        this.servers = servers;
        this.lifecycle = lifecycle;
        this.guard = guard;
        this.facts = facts;
        this.access = access;
        this.passwords = passwords;
        this.bans = Objects.requireNonNull(bans);
        this.participation = Objects.requireNonNull(participation);
        this.supports = Objects.requireNonNull(supports);
        details = new EntitlementDetails(mapper, invitations, guard.text);
    }

    public Target target(EntryActor actor, UUID server, UUID principal) {
        return safe(
                () ->
                        guard.browser.qualified(
                                actor,
                                Mode.READY_READ,
                                null,
                                context -> {
                                    var proof = guard.management(context, server, GRANT);
                                    var target = guard.known(principal);
                                    var pending = applications.pending(principal, server);
                                    var rows =
                                            entitlements.own(principal, server).stream()
                                                    .map(
                                                            row ->
                                                                    new Item(
                                                                            row.id(),
                                                                            row.source(),
                                                                            row.state(),
                                                                            Long.toString(
                                                                                    row.revision()),
                                                                            row.createdAt(),
                                                                            row.expiresAt(),
                                                                            row.endedAt()))
                                                    .toList();
                                    boolean qualified =
                                            participation.visitorQualified(target, server);
                                    var support = supports.snapshot(principal, server);
                                    var result =
                                            new Target(
                                                    target.id(),
                                                    target.member(),
                                                    target.suspended(),
                                                    target.terminal(),
                                                    proof.dependencies().getFirst().revision(),
                                                    pending == null ? null : pending.id(),
                                                    rows,
                                                    qualified,
                                                    support,
                                                    servers.people(List.of(principal)).getFirst());
                                    guard.recheck(context, server, GRANT, proof);
                                    supports.recheck(support);
                                    if (qualified
                                            && !participation.visitorQualified(target, server))
                                        throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                                    return result;
                                }));
    }

    public WhitelistSupportService.Support ownSupport(EntryActor actor, UUID server) {
        return safe(
                () ->
                        guard.browser.qualified(
                                actor,
                                Mode.READY_READ,
                                null,
                                context -> {
                                    if (servers.share(server) == null)
                                        throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
                                    var support = supports.snapshot(context.caller().id(), server);
                                    supports.recheck(support);
                                    return support;
                                }));
    }

    public Detail detail(EntryActor actor, UUID server, UUID id) {
        return safe(
                () ->
                        guard.browser.qualified(
                                actor,
                                Mode.READY_READ,
                                null,
                                context -> {
                                    var proof = guard.management(context, server, REMOVE);
                                    var result = details.view(existing(server, id, false));
                                    guard.recheck(context, server, REMOVE, proof);
                                    return result;
                                }));
    }

    public Detail own(EntryActor actor, UUID server, UUID id) {
        return safe(
                () ->
                        guard.browser.qualified(
                                actor,
                                Mode.READ,
                                null,
                                context -> {
                                    var row = existing(server, id, false);
                                    if (!row.principalId().equals(context.caller().id()))
                                        throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
                                    return details.view(row);
                                }));
    }

    public List<Extension> extensions(EntryActor actor, UUID server, UUID id, boolean own) {
        return safe(
                () ->
                        guard.browser.qualified(
                                actor,
                                Mode.READY_READ,
                                null,
                                context -> {
                                    DomainAuthority.Proof proof = null;
                                    if (!own) proof = guard.management(context, server, EXTEND);
                                    var row = existing(server, id, false);
                                    if (own && !row.principalId().equals(context.caller().id()))
                                        throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
                                    var result = details.extensions(id);
                                    if (!own) guard.recheck(context, server, EXTEND, proof);
                                    return result;
                                }));
    }

    public Detail extend(
            EntryActor actor,
            UUID server,
            UUID id,
            Instant expires,
            String reason,
            boolean confirmed,
            String expected,
            String requestId) {
        return guard.audit.attempt(
                actor,
                id,
                requestId,
                () -> {
                    String normalized = EntitlementAccess.reason(reason, confirmed);
                    Instant deadline = EntitlementAccess.precision(expires);
                    var initial =
                            guard.browser.qualified(
                                    actor,
                                    Mode.READY_READ,
                                    null,
                                    context -> {
                                        guard.management(context, server, EXTEND);
                                        return existing(server, id, false);
                                    });
                    var target = guard.known(initial.principalId());
                    var observed = access.current(target.subject());
                    return guard.browser.qualified(
                            actor,
                            Mode.READY_WRITE,
                            observed,
                            context -> {
                                guard.management(context, server, EXTEND);
                                facts.shareProfiles(List.of(target.id()));
                                var current = guard.known(target.id(), true);
                                if (!current.issuer().equals(target.issuer())
                                        || !current.subject().equals(target.subject())
                                        || current.suspended()
                                        || current.terminal()
                                        || observed.state().decision()
                                                != SsoAccessState.Decision.ALLOWED)
                                    throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                                var eligibility =
                                        participation.requireEligibility(
                                                current, server, initial.eligibility());
                                var row = existing(server, id, true);
                                bans.requireNotBanned(row.principalId(), server);
                                version(row, expected);
                                active(row);
                                if (row.expiresAt() == null
                                        || (deadline != null && !deadline.isAfter(row.expiresAt())))
                                    throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                                org.las.log.authorization.PeopleAdmission.requireTarget(
                                        Boolean.TRUE.equals(current.ready()));
                                if (row.revision() == Long.MAX_VALUE) unavailable();
                                Instant time = guard.now();
                                require(mapper.extend(id, deadline));
                                require(
                                        mapper.insertExtension(
                                                new EntitlementGovernanceMapper.Extension(
                                                        BusinessIds.at(time),
                                                        id,
                                                        row.principalId(),
                                                        server,
                                                        context.caller().id(),
                                                        row.expiresAt(),
                                                        deadline,
                                                        row.revision() + 1,
                                                        normalized,
                                                        time)));
                                lifecycle.record(row, "EXTENDED", actor, requestId);
                                var result = details.view(entitlements.entitlement(id));
                                guard.management(context, server, EXTEND);
                                participation.recheckEligibility(current, eligibility);
                                beforeExpiry(row);
                                return result;
                            });
                });
    }

    public Granted grant(
            EntryActor actor,
            UUID server,
            UUID principal,
            Instant expires,
            String reason,
            boolean confirmed,
            String expected,
            String key,
            String requestId) {
        return guard.audit.attempt(
                actor,
                server,
                requestId,
                () -> {
                    String normalized = EntitlementAccess.reason(reason, confirmed);
                    if (principal == null || key == null || !key.matches("[A-Za-z0-9._:-]{8,128}"))
                        invalid();
                    Instant deadline = EntitlementAccess.precision(expires);
                    guard.browser.qualified(
                            actor,
                            Mode.READY_READ,
                            null,
                            context -> {
                                guard.management(context, server, GRANT);
                                return null;
                            });
                    var target = guard.known(principal);
                    var observed = access.current(target.subject());
                    return guard.browser.qualified(
                            actor,
                            Mode.READY_WRITE,
                            observed,
                            context -> {
                                guard.management(context, server, GRANT);
                                facts.shareProfiles(List.of(principal));
                                var current = guard.known(principal);
                                bans.requireNotBanned(principal, server);
                                if (!current.issuer().equals(target.issuer())
                                        || !current.subject().equals(target.subject())
                                        || current.suspended()
                                        || current.terminal()
                                        || observed.state().decision()
                                                != SsoAccessState.Decision.ALLOWED)
                                    throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                                var eligibility = participation.require(current, server);
                                if (!mapper.lockKey(
                                        context.caller().id() + ":" + server + ":" + key))
                                    unavailable();
                                String fingerprint = fingerprint(principal, deadline, normalized);
                                var receipt = mapper.receipt(context.caller().id(), server, key);
                                if (receipt != null) {
                                    if (!guard.now().isBefore(receipt.expiresAt())
                                            || !Objects.equals(receipt.fingerprint(), fingerprint))
                                        throw new ApiException(ApiErrorCode.IDEMPOTENCY_CONFLICT);
                                    var row = existing(server, receipt.entitlementId(), false);
                                    if (!row.principalId().equals(principal)
                                            || !row.source().equals("DIRECT_GRANT")) unavailable();
                                    guard.management(context, server, GRANT);
                                    participation.recheckEligibility(
                                            current,
                                            participation.requireEligibility(
                                                    current, server, row.eligibility()));
                                    return new Granted(row.id(), true);
                                }
                                var resource = servers.share(server);
                                new ResourceVersion(resource.revision()).requireIfMatch(expected);
                                org.las.log.authorization.PeopleAdmission.requireTarget(
                                        Boolean.TRUE.equals(guard.known(principal, true).ready()));
                                if (applications.pending(principal, server) != null)
                                    throw new ApiException(
                                            ApiErrorCode.APPLICATION_ALREADY_PENDING);
                                lifecycle.expireScope(principal, server);
                                Instant time = guard.now();
                                if (deadline != null && !time.isBefore(deadline)) invalid();
                                UUID id = BusinessIds.at(time);
                                var row =
                                        new WhitelistReviewMapper.Entitlement(
                                                id,
                                                principal,
                                                server,
                                                null,
                                                "DIRECT_GRANT",
                                                eligibility.visitor() == null
                                                        ? "MEMBER"
                                                        : "VISITOR",
                                                time,
                                                deadline,
                                                "ACTIVE",
                                                0,
                                                null);
                                require(entitlements.insertEntitlement(row));
                                require(
                                        mapper.insertGrant(
                                                new EntitlementGovernanceMapper.Grant(
                                                        id,
                                                        principal,
                                                        server,
                                                        context.caller().id(),
                                                        normalized,
                                                        principal.equals(context.caller().id()),
                                                        time)));
                                require(
                                        mapper.insertReceipt(
                                                context.caller().id(),
                                                server,
                                                key,
                                                fingerprint,
                                                id,
                                                time,
                                                time.plusSeconds(86400)));
                                lifecycle.record(row, "CREATED", actor, requestId);
                                guard.management(context, server, GRANT);
                                participation.recheckEligibility(current, eligibility);
                                if (deadline != null && !guard.now().isBefore(deadline))
                                    throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                                return new Granted(id, false);
                            });
                });
    }

    public OperationImpact removalImpact(EntryActor actor, UUID server, UUID id) {
        return safe(
                () ->
                        guard.browser.qualified(
                                actor,
                                Mode.READY_READ,
                                null,
                                context -> {
                                    var proof = guard.management(context, server, REMOVE);
                                    var row = existing(server, id, false);
                                    var target = guard.known(row.principalId());
                                    if (target.terminal()
                                            || servers.people(List.of(target.id())).stream()
                                                    .noneMatch(
                                                            p -> !p.kind().equals("DELETED_USER")))
                                        throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
                                    active(row);
                                    var at = guard.now();
                                    var support = supports.snapshot(row.principalId(), server);
                                    if (row.eligibility().equals("VISITOR"))
                                        participation.requireVisitorSupport(
                                                row.principalId(), server);
                                    int other =
                                            support.sourceIds().size()
                                                    - (support.sourceIds().contains(id) ? 1 : 0);
                                    guard.recheck(context, server, REMOVE, proof);
                                    supports.recheck(support);
                                    return new OperationImpact(
                                                    "SERVER_ENTITLEMENT_REMOVE",
                                                    server,
                                                    id,
                                                    List.of(
                                                            Long.toString(row.revision()),
                                                            support.revision()),
                                                    OperationImpact.deadline(
                                                            at,
                                                            proof.until(),
                                                            row.expiresAt(),
                                                            support.nextRecheckAt()),
                                                    List.of(
                                                            OperationImpact.change(
                                                                    "REMOVE_EXACT_ENTITLEMENT"),
                                                            OperationImpact.preserved(
                                                                    "OTHER_ENTITLEMENT_SUPPORT",
                                                                    other),
                                                            OperationImpact.unknown(
                                                                    "GAME_EXECUTION")))
                                            .current(guard.now());
                                }));
    }

    public Detail remove(
            EntryActor actor,
            UUID server,
            UUID id,
            String reason,
            boolean confirmed,
            String expected,
            String requestId) {
        return removeOutcome(actor, server, id, reason, confirmed, expected, requestId).detail();
    }

    public Ended removeOutcome(
            EntryActor actor,
            UUID server,
            UUID id,
            String reason,
            boolean confirmed,
            String expected,
            String requestId) {
        return guard.audit.attempt(
                actor,
                id,
                requestId,
                () -> {
                    String normalized = EntitlementAccess.reason(reason, confirmed);
                    return guard.browser.recent(
                            actor,
                            passwords,
                            context -> {
                                guard.management(context, server, REMOVE);
                                var row = existing(server, id, true);
                                version(row, expected);
                                if (row.state().equals("ACTIVE")
                                        && row.eligibility().equals("VISITOR")) {
                                    participation.reconcileVisitor(row.principalId(), server);
                                    row = entitlements.entitlement(id);
                                    if (!row.state().equals("ACTIVE")) {
                                        var result = ended(row);
                                        guard.management(context, server, REMOVE);
                                        return result;
                                    }
                                }
                                if (row.state().equals("ADMINISTRATIVE_REMOVAL")) {
                                    var result = ended(row);
                                    guard.management(context, server, REMOVE);
                                    return result;
                                }
                                requireOpen(row);
                                Instant time = guard.now();
                                require(
                                        mapper.insertEnding(
                                                new EntitlementGovernanceMapper.Ending(
                                                        row.id(),
                                                        row.principalId(),
                                                        server,
                                                        context.caller().id(),
                                                        "ADMINISTRATIVE_REMOVAL",
                                                        normalized,
                                                        time,
                                                        "CHANNEL_UNAVAILABLE")));
                                lifecycle.endBy(
                                        row, "ADMINISTRATIVE_REMOVAL", actor, requestId, time);
                                var result = ended(entitlements.entitlement(id));
                                guard.management(context, server, REMOVE);
                                if (row.eligibility().equals("VISITOR"))
                                    participation.requireVisitorSupport(row.principalId(), server);
                                beforeExpiry(row);
                                return result;
                            });
                });
    }

    public Detail surrender(
            EntryActor actor,
            UUID server,
            UUID id,
            boolean confirmed,
            String expected,
            String requestId) {
        return surrenderOutcome(actor, server, id, confirmed, expected, requestId).detail();
    }

    public Ended surrenderOutcome(
            EntryActor actor,
            UUID server,
            UUID id,
            boolean confirmed,
            String expected,
            String requestId) {
        return guard.audit.attempt(
                actor,
                id,
                requestId,
                () -> {
                    if (!confirmed) invalid();
                    return guard.browser.qualified(
                            actor,
                            Mode.WRITE,
                            null,
                            context -> {
                                var row = existing(server, id, true);
                                if (!row.principalId().equals(context.caller().id()))
                                    throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
                                var resource = servers.share(server);
                                if (resource == null || !resource.state().equals("ACTIVE"))
                                    throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                                version(row, expected);
                                if (row.state().equals("ACTIVE")
                                        && row.eligibility().equals("VISITOR")) {
                                    participation.reconcileVisitor(row.principalId(), server);
                                    row = entitlements.entitlement(id);
                                    if (!row.state().equals("ACTIVE")) return ended(row);
                                }
                                if (row.state().equals("VOLUNTARY_SURRENDER")) return ended(row);
                                requireOpen(row);
                                var eligibility =
                                        row.eligibility().equals("VISITOR")
                                                ? participation.requireEligibility(
                                                        context.caller(), server, "VISITOR")
                                                : null;
                                Instant time = guard.now();
                                require(
                                        mapper.insertEnding(
                                                new EntitlementGovernanceMapper.Ending(
                                                        row.id(),
                                                        row.principalId(),
                                                        server,
                                                        context.caller().id(),
                                                        "VOLUNTARY_SURRENDER",
                                                        null,
                                                        time,
                                                        null)));
                                lifecycle.endBy(row, "VOLUNTARY_SURRENDER", actor, requestId, time);
                                var result = ended(entitlements.entitlement(id));
                                if (eligibility != null)
                                    participation.recheckEligibility(context.caller(), eligibility);
                                beforeExpiry(row);
                                return result;
                            });
                });
    }

    public ExecutionStatus executionStatus(EntryActor actor, UUID server, UUID id, boolean own) {
        return safe(
                () ->
                        guard.browser.qualified(
                                actor,
                                own ? Mode.READ : Mode.READY_READ,
                                null,
                                context -> {
                                    DomainAuthority.Proof proof = null;
                                    if (!own) proof = guard.management(context, server, REMOVE);
                                    var row = existing(server, id, false);
                                    if (own && !row.principalId().equals(context.caller().id()))
                                        throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
                                    var result = executionStatus(id);
                                    if (!own) guard.recheck(context, server, REMOVE, proof);
                                    return result;
                                }));
    }

    private Ended ended(WhitelistReviewMapper.Entitlement row) {
        return new Ended(details.view(row), executionStatus(row.id()));
    }

    private ExecutionStatus executionStatus(UUID id) {
        var counts = mapper.executionCounts(id);
        if (counts == null) unavailable();
        return new ExecutionStatus(
                counts.pending() > 0
                        ? "ENFORCEMENT_PENDING"
                        : counts.applied() > 0 ? "APPLIED" : "NOT_REQUIRED",
                Long.toString(counts.pending()),
                Long.toString(counts.applied()));
    }

    private WhitelistReviewMapper.Entitlement existing(UUID server, UUID id, boolean lock) {
        var row =
                id == null
                        ? null
                        : lock ? entitlements.lockEntitlement(id) : entitlements.entitlement(id);
        if (row == null || !row.serverId().equals(server))
            throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
        return row;
    }

    private void active(WhitelistReviewMapper.Entitlement row) {
        if (guard.now().isBefore(row.createdAt()))
            throw new ApiException(ApiErrorCode.STATE_CONFLICT);
        requireOpen(row);
    }

    private void requireOpen(WhitelistReviewMapper.Entitlement row) {
        if (!row.state().equals("ACTIVE")) throw new ApiException(ApiErrorCode.STATE_CONFLICT);
        beforeExpiry(row);
    }

    private void beforeExpiry(WhitelistReviewMapper.Entitlement row) {
        if (row.expiresAt() != null && !guard.now().isBefore(row.expiresAt()))
            throw new ApiException(ApiErrorCode.STATE_CONFLICT);
    }

    private void version(WhitelistReviewMapper.Entitlement row, String expected) {
        TextRepresentation.require(
                expected, row.revision(), details.expired(row), TextRepresentation.ENTITLEMENT);
    }

    private static String fingerprint(UUID principal, Instant deadline, String reason) {
        try {
            return java.util.HexFormat.of()
                    .formatHex(
                            java.security.MessageDigest.getInstance("SHA-256")
                                    .digest(
                                            (principal + ":" + deadline + ":" + reason)
                                                    .getBytes(
                                                            java.nio.charset.StandardCharsets
                                                                    .UTF_8)));
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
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
