package org.las.log.platform.entry;

import static org.las.log.platform.entry.EntryTransactions.checkProfile;
import static org.las.log.platform.entry.EntryTransactions.require;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.api.pagination.VisibleWindow;
import org.las.log.api.text.InputText;
import org.las.log.identity.access.SsoAccessObservationService;
import org.las.log.identity.session.SessionTokenCustody;
import org.las.log.platform.action.ActionItem;
import org.las.log.platform.entry.EntryTransactions.Policy;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.platform.entry.infrastructure.EntryMapper.Invitation;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * Explicit invitation entry. Queries happen before locks; exact SSO/domain facts are pinned at
 * commit.
 */
public final class PlatformEntryService {
    public record Initialization(String state, List<String> missing) {}

    public record EntryState(
            String relationship,
            UUID principalId,
            boolean administrator,
            String revision,
            Initialization initialization) {}

    private static final EntryState UNENTERED =
            new EntryState(
                    "UNENTERED",
                    null,
                    false,
                    null,
                    new Initialization("NOT_APPLICABLE", List.of()));

    public record Inspect(
            UUID invitationId,
            String kind,
            String state,
            Instant expiresAt,
            int remaining,
            boolean alreadyRedeemed,
            boolean alreadyMember,
            List<InvitationGrantService.View> grants,
            List<MemberInvitationOwner.Offer> memberServers) {}

    public record Redeemed(
            UUID invitationId,
            String relationship,
            Instant redeemedAt,
            boolean repeated,
            List<UUID> entitlementIds,
            String deferredState) {
        public Redeemed(
                UUID invitationId, String relationship, Instant redeemedAt, boolean repeated) {
            this(invitationId, relationship, redeemedAt, repeated, List.of(), null);
        }
    }

    public record IssueCommand(
            String kind,
            UUID targetPrincipalId,
            int maxRedemptions,
            int lifetimeDays,
            List<InvitationGrant> grants,
            List<MemberInvitationOwner.Grant> serverEntitlements,
            String reason) {
        public IssueCommand(
                String kind, UUID targetPrincipalId, int maxRedemptions, int lifetimeDays) {
            this(kind, targetPrincipalId, maxRedemptions, lifetimeDays, List.of());
        }

        public IssueCommand(
                String kind,
                UUID targetPrincipalId,
                int maxRedemptions,
                int lifetimeDays,
                List<InvitationGrant> grants) {
            this(kind, targetPrincipalId, maxRedemptions, lifetimeDays, grants, List.of(), null);
        }

        @Override
        public String toString() {
            return "InvitationIssueCommand[REDACTED]";
        }
    }

    public record Issued(UUID invitationId, Instant expiresAt, String token, boolean repeated) {
        @Override
        public String toString() {
            return "IssuedInvitation[REDACTED]";
        }
    }

    public record Bundle(
            UUID invitationId,
            String relationship,
            Instant redeemedAt,
            String state,
            String reason,
            String revision,
            Instant activateBefore,
            Instant completedAt,
            List<UUID> entitlementIds,
            List<MemberInvitationOwner.Offer> consentChanges) {}

    private record SavedConsent(UUID principal, Bundle receipt) {}

    private final EntryMapper mapper;
    private final InvitationSecrets secrets;
    private final EntryTransactions tx;
    private final InvitationTerms terms;
    private final DeferredInvitationActivation activation;

    public PlatformEntryService(
            EntryMapper mapper,
            SsoAccessObservationService access,
            SessionTokenCustody sessions,
            InvitationSecrets secrets,
            Clock clock,
            PlatformTransactionManager transactions) {
        this(mapper, access, sessions, secrets, clock, transactions, null, null);
    }

    public PlatformEntryService(
            EntryMapper mapper,
            SsoAccessObservationService access,
            SessionTokenCustody sessions,
            InvitationSecrets secrets,
            Clock clock,
            PlatformTransactionManager transactions,
            InvitationGrantService grants,
            org.las.log.identity.session.PasswordEvidenceCustody passwords) {
        this(mapper, access, sessions, secrets, clock, transactions, grants, passwords, null);
    }

    public PlatformEntryService(
            EntryMapper mapper,
            SsoAccessObservationService access,
            SessionTokenCustody sessions,
            InvitationSecrets secrets,
            Clock clock,
            PlatformTransactionManager transactions,
            InvitationGrantService grants,
            org.las.log.identity.session.PasswordEvidenceCustody passwords,
            MemberInvitationOwner members) {
        this.mapper = mapper;
        this.secrets = secrets;
        tx = new EntryTransactions(mapper, access, sessions, clock, transactions, passwords);
        terms = new InvitationTerms(mapper, grants, members);
        activation =
                new DeferredInvitationActivation(mapper, tx, terms, access, sessions, transactions);
    }

    public EntryState entry(EntryActor actor, String requestId) {
        return tx.run(
                actor,
                "ENTRY_STATE",
                null,
                requestId,
                Policy.ORDINARY_SHARED,
                () -> {
                    var principal = mapper.findPrincipal(actor.issuer(), actor.subject());
                    if (principal == null) return UNENTERED;
                    tx.checkPrincipal(principal);
                    var profile = mapper.entryProfile(principal.id());
                    if (profile == null) return UNENTERED;
                    if (profile.suspended())
                        throw new ApiException(ApiErrorCode.PLATFORM_ACCESS_SUSPENDED);
                    List<String> missing =
                            profile.hasHandle()
                                    ? (profile.hasRequiredContact() ? List.of() : List.of("QQ"))
                                    : (profile.hasRequiredContact()
                                            ? List.of("HANDLE")
                                            : List.of("HANDLE", "QQ"));
                    var initialization =
                            new Initialization(
                                    missing.isEmpty() ? "READY" : "PENDING_INITIALIZATION",
                                    missing);
                    return new EntryState(
                            profile.member() ? "MEMBER" : "VISITOR",
                            principal.id(),
                            mapper.activeAdministrator(principal.id()),
                            Long.toString(profile.revision()),
                            initialization);
                });
    }

    public Inspect inspect(EntryActor actor, String token, String requestId) {
        UUID id = reference(actor, token, "INVITATION_INSPECT", requestId);
        return tx.run(
                actor,
                "INVITATION_INSPECT",
                id,
                requestId,
                Policy.QUALIFIED_SHARED,
                () -> {
                    var invitation = verified(mapper.invitation(id), token);
                    var principal = mapper.findPrincipal(actor.issuer(), actor.subject());
                    if (principal != null) {
                        tx.checkPrincipal(principal);
                        checkProfile(mapper.profile(principal.id()));
                    }
                    target(invitation, principal == null ? null : principal.id());
                    var prior = principal == null ? null : mapper.redemption(id, principal.id());
                    var profile = principal == null ? null : mapper.profile(principal.id());
                    boolean member = profile != null && profile.member();
                    if (prior == null) usable(invitation);
                    boolean memberInvite = "MEMBER_INVITATION".equals(invitation.kind());
                    return new Inspect(
                            id,
                            invitation.kind(),
                            effectiveState(invitation),
                            invitation.expiresAt(),
                            invitation.maximum() - invitation.redeemed(),
                            prior != null,
                            member && memberInvite,
                            terms.snapshot(invitation),
                            terms.memberOffers(invitation));
                });
    }

    public Redeemed redeem(EntryActor actor, String token, boolean confirmed, String requestId) {
        return redeem(actor, token, confirmed, List.of(), requestId);
    }

    public Redeemed redeem(
            EntryActor actor,
            String token,
            boolean confirmed,
            List<MemberInvitationOwner.Consent> consents,
            String requestId) {
        if (consents == null || consents.size() > 10)
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        if (!confirmed) {
            tx.recordFailure(
                    actor, "INVITATION_REDEEM", null, requestId, "DENIED", "INVALID_REQUEST");
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        }
        UUID id = reference(actor, token, "INVITATION_REDEEM", requestId);
        return tx.run(
                actor,
                "INVITATION_REDEEM",
                id,
                requestId,
                Policy.QUALIFIED_EXCLUSIVE,
                () -> redeemLocked(actor, id, token, consents, requestId));
    }

    private Redeemed redeemLocked(
            EntryActor actor,
            UUID id,
            String token,
            List<MemberInvitationOwner.Consent> consents,
            String requestId) {
        var invitation = verified(mapper.lockInvitation(id), token);
        mapper.ensurePrincipal(
                new EntryMapper.Principal(
                        org.las.log.api.BusinessIds.at(tx.now()),
                        actor.issuer(),
                        actor.subject(),
                        false));
        var principal = mapper.lockPrincipal(actor.issuer(), actor.subject());
        tx.checkPrincipal(principal);
        var profile = mapper.profile(principal.id());
        checkProfile(profile);
        target(invitation, principal.id());
        var prior = mapper.redemption(id, principal.id());
        if (prior != null) return previousRedemption(principal.id(), invitation, prior);
        usable(invitation);
        boolean member = "MEMBER_INVITATION".equals(invitation.kind());
        if (profile != null && profile.member() && member)
            return new Redeemed(id, "MEMBER", null, false);
        Instant now = tx.now();
        String before = profile == null ? "UNENTERED" : relationship(profile);
        if (profile == null) require(mapper.insertProfile(principal.id(), now, member));
        else if (member) require(mapper.promote(principal.id()));
        String after = member ? "MEMBER" : profile == null ? "VISITOR" : relationship(profile);
        require(
                mapper.insertRedemption(
                        new EntryMapper.Redemption(id, principal.id(), now, after)));
        boolean scoped = "SCOPED_VISITOR".equals(invitation.kind()),
                attached = terms.hasMemberOffers(invitation);
        if (!attached && !consents.isEmpty()) throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        boolean pending = (scoped || attached) && !mapper.peopleReady(principal.id());
        List<UUID> entitlementIds = List.of();
        if (pending) {
            if (scoped) terms.visitorGrants().preflight(actor, principal.id(), id);
            if (attached)
                terms.memberOwner().preflight(actor, principal.id(), invitation.issue(), consents);
            terms.insertDeferred(invitation, principal.id(), consents, now);
        } else {
            if (attached)
                entitlementIds =
                        terms.memberOwner()
                                .apply(
                                        actor,
                                        principal.id(),
                                        invitation.issue(),
                                        consents,
                                        requestId);
            if (scoped) terms.visitorGrants().apply(actor, principal.id(), id, requestId);
        }
        require(mapper.incrementInvitation(id));
        UUID event =
                tx.audit(
                        actor,
                        "INVITATION_REDEEM",
                        id,
                        "SUCCEEDED",
                        "REDEEMED",
                        before,
                        after,
                        requestId,
                        now);
        require(mapper.publish(event, principal.id(), "INVITATION_REDEEMED", now));
        if (!principal.id().equals(invitation.issuerId()))
            require(mapper.publish(event, invitation.issuerId(), "INVITATION_REDEEMED", now));
        if (scoped) terms.visitorGrants().recheck(id);
        if (attached) {
            if (pending)
                terms.memberOwner().preflight(actor, principal.id(), invitation.issue(), consents);
            else terms.memberOwner().recheck(id, principal.id(), consents);
        }
        tx.commitBefore(invitation.expiresAt());
        return new Redeemed(
                id,
                after,
                now,
                false,
                entitlementIds,
                pending ? "PENDING" : (scoped || attached) ? "APPLIED" : null);
    }

    private Redeemed previousRedemption(
            UUID principal, Invitation invitation, EntryMapper.Redemption prior) {
        UUID id = invitation.id();
        var bundle = mapper.lockDeferred(id, principal);
        boolean attached = terms.hasMemberOffers(invitation);
        String state =
                bundle == null
                        ? (invitation.kind().equals("SCOPED_VISITOR") || attached
                                ? "APPLIED"
                                : null)
                        : bundle.state();
        var ids =
                attached && "APPLIED".equals(state)
                        ? terms.memberOwner().granted(id, principal)
                        : List.<UUID>of();
        return new Redeemed(id, prior.relationship(), prior.redeemedAt(), true, ids, state);
    }

    public Issued issue(EntryActor actor, IssueCommand command, String key, String requestId) {
        IssueCommand normalized;
        try {
            normalized = canonicalIssue(command);
            validate(normalized, key);
        } catch (ApiException invalid) {
            tx.recordFailure(
                    actor, "INVITATION_ISSUE", null, requestId, "DENIED", "INVALID_REQUEST");
            throw invalid;
        }
        boolean privileged =
                "SCOPED_VISITOR".equals(normalized.kind())
                        || !normalized.serverEntitlements().isEmpty();
        return tx.run(
                actor,
                "INVITATION_ISSUE",
                null,
                requestId,
                privileged ? Policy.RECENT_EXCLUSIVE : Policy.QUALIFIED_SHARED,
                () -> issueLocked(actor, normalized, key, requestId));
    }

    private static IssueCommand canonicalIssue(IssueCommand command) {
        if (command == null || (command.reason() != null && command.reason().length() > 512))
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        return new IssueCommand(
                command.kind(),
                command.targetPrincipalId(),
                command.maxRedemptions(),
                command.lifetimeDays(),
                InvitationGrantService.canonical(command.grants()),
                MemberInvitationOwner.canonical(command.serverEntitlements()),
                command.reason() == null
                        ? null
                        : InputText.text(command.reason(), 512, true, false));
    }

    private Issued issueLocked(
            EntryActor actor, IssueCommand normalized, String key, String requestId) {
        boolean attached = !normalized.serverEntitlements().isEmpty();
        var admin = administrator(actor);
        if (normalized.targetPrincipalId() != null
                && !mapper.knownProfile(normalized.targetPrincipalId()))
            throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
        mapper.lockIssueKey(admin.id() + ":" + key);
        String fingerprint = fingerprint(normalized);
        var receipt = mapper.receipt(admin.id(), key);
        if (receipt != null) {
            if (!tx.now().isBefore(receipt.expiresAt())
                    || !java.util.Objects.equals(receipt.fingerprint(), fingerprint))
                throw new ApiException(ApiErrorCode.IDEMPOTENCY_CONFLICT);
            var previous = mapper.invitation(receipt.invitationId());
            return new Issued(
                    previous.id(), previous.expiresAt(), null, true); // never replay raw bearer
        }
        Instant now = tx.now();
        UUID id = org.las.log.api.BusinessIds.at(now);
        var secret = secrets.issue(id);
        var invitation =
                new Invitation(
                        id,
                        admin.id(),
                        normalized.kind(),
                        normalized.targetPrincipalId(),
                        normalized.maxRedemptions(),
                        0,
                        now,
                        now.plusSeconds(normalized.lifetimeDays() * 86400L),
                        "ACTIVE",
                        null,
                        secret.keyId(),
                        secret.digest());
        require(mapper.insertInvitation(invitation));
        if (normalized.kind().equals("SCOPED_VISITOR"))
            terms.visitorGrants().capture(id, normalized.grants());
        if (attached)
            terms.memberOwner().capture(id, normalized.serverEntitlements(), normalized.reason());
        require(
                mapper.insertReceipt(
                        admin.id(), key, fingerprint, id, now, now.plusSeconds(86400)));
        tx.audit(actor, "INVITATION_ISSUE", id, "SUCCEEDED", "ISSUED", null, null, requestId, now);
        if (normalized.kind().equals("SCOPED_VISITOR")) terms.visitorGrants().recheck(id);
        if (attached) terms.memberOwner().recheckIssue(id, normalized.serverEntitlements());
        return new Issued(id, invitation.expiresAt(), secret.token(), false);
    }

    <T> T readInvitationHistory(
            EntryActor actor,
            UUID id,
            String requestId,
            java.util.function.BiFunction<UUID, Instant, T> work) {
        return tx.run(
                actor,
                "INVITATION_HISTORY_READ",
                id,
                requestId,
                Policy.QUALIFIED_SHARED,
                () -> work.apply(administrator(actor).id(), tx.now()));
    }

    public Inspect administratorDetail(EntryActor actor, UUID id, String requestId) {
        return tx.run(
                actor,
                "INVITATION_DETAIL",
                id,
                requestId,
                Policy.QUALIFIED_SHARED,
                () -> {
                    administrator(actor);
                    var row = mapper.invitation(id);
                    if (row == null) throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
                    return new Inspect(
                            id,
                            row.kind(),
                            effectiveState(row),
                            row.expiresAt(),
                            row.maximum() - row.redeemed(),
                            false,
                            false,
                            terms.snapshot(row),
                            terms.memberOffers(row));
                });
    }

    public void revoke(EntryActor actor, UUID id, String requestId) {
        tx.run(
                actor,
                "INVITATION_REVOKE",
                id,
                requestId,
                Policy.QUALIFIED_EXCLUSIVE,
                () -> {
                    administrator(actor);
                    var row = mapper.lockInvitation(id);
                    if (row == null) throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
                    if ("REVOKED".equals(row.state()) || mapper.explicitlyRevoked(id)) return null;
                    Instant time = tx.now();
                    if (!("ACTIVE".equals(row.state())
                                    && row.redeemed() < row.maximum()
                                    && time.isBefore(row.expiresAt()))
                            && !mapper.deferredDueExists(id)) usable(row);
                    require(mapper.revoke(id, time));
                    tx.audit(
                            actor,
                            "INVITATION_REVOKE",
                            id,
                            "SUCCEEDED",
                            "REVOKED",
                            null,
                            null,
                            requestId,
                            time);
                    return null;
                });
    }

    private EntryMapper.Principal administrator(EntryActor actor) {
        var principal = mapper.findPrincipal(actor.issuer(), actor.subject());
        if (principal == null) throw new ApiException(ApiErrorCode.ACCESS_DENIED);
        tx.checkPrincipal(principal);
        var facts =
                mapper.shareProfile(principal.id())
                        ? mapper.profileWithReadiness(principal.id())
                        : null;
        org.las.log.platform.PlatformAuthority.require(
                "platform.invitation.manage",
                principal,
                facts == null ? null : facts.base(),
                mapper.activeAdministrator(principal.id()));
        org.las.log.authorization.PeopleAdmission.requireCaller(facts != null && facts.ready());
        return principal;
    }

    private Invitation verified(Invitation invitation, String token) {
        if (invitation == null || !secrets.matches(token, invitation.keyId(), invitation.digest()))
            throw new ApiException(ApiErrorCode.INVITATION_UNAVAILABLE);
        return invitation;
    }

    public Bundle ownBundle(EntryActor actor, UUID id, String requestId) {
        return tx.run(
                actor,
                "INVITATION_REDEMPTION_READ",
                id,
                requestId,
                Policy.ORDINARY_SHARED,
                () -> {
                    UUID principal = tx.ownPrincipal(actor);
                    var receipt = mapper.redemption(id, principal);
                    if (receipt == null) throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
                    var bundle = mapper.deferred(id, principal);
                    var invitation = mapper.invitation(id);
                    boolean attached = terms.hasMemberOffers(invitation);
                    var values =
                            attached && (bundle == null || "APPLIED".equals(bundle.state()))
                                    ? terms.memberOwner().granted(id, principal)
                                    : List.<UUID>of();
                    var changes =
                            bundle != null
                                            && "CONSENT_STALE".equals(bundle.reason())
                                            && !activation.expired(bundle)
                                    ? terms.changedOffers(id, principal)
                                    : List.<MemberInvitationOwner.Offer>of();
                    String state =
                            bundle == null
                                    ? (invitation.kind().equals("SCOPED_VISITOR") || attached
                                            ? "APPLIED"
                                            : "NONE")
                                    : bundle.state();
                    return new Bundle(
                            id,
                            receipt.relationship(),
                            receipt.redeemedAt(),
                            state,
                            bundle == null ? null : bundle.reason(),
                            bundle == null ? null : Long.toString(bundle.revision()),
                            bundle == null ? null : bundle.activateBefore(),
                            bundle == null ? null : bundle.completedAt(),
                            values,
                            changes);
                });
    }

    public Bundle updateConsents(
            EntryActor actor,
            UUID id,
            long revision,
            List<MemberInvitationOwner.Consent> changes,
            String requestId) {
        if (changes.isEmpty()
                || changes.size() > 10
                || revision < 0
                || new java.util.HashSet<>(changes).size() != changes.size())
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        SavedConsent accepted =
                tx.run(
                        actor,
                        "INVITATION_SERVER_CONSENT",
                        id,
                        requestId,
                        Policy.QUALIFIED_EXCLUSIVE,
                        () -> saveConsents(actor, id, revision, changes, requestId));
        activation.wake(actor, accepted.principal(), id, requestId);
        return accepted.receipt();
    }

    private SavedConsent saveConsents(
            EntryActor actor,
            UUID id,
            long revision,
            List<MemberInvitationOwner.Consent> changes,
            String requestId) {
        UUID owner = tx.ownPrincipal(actor);
        var invitation = mapper.lockInvitation(id);
        var bundle = mapper.lockDeferred(id, owner);
        if (invitation == null || bundle == null)
            throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
        if (bundle.revision() != revision) throw new ApiException(ApiErrorCode.PRECONDITION_FAILED);
        if (!"CONSENT_STALE".equals(bundle.reason()) || activation.expired(bundle))
            throw new ApiException(ApiErrorCode.STATE_CONFLICT);
        terms.verifySeal(invitation, bundle);
        var required = terms.changedConsents(id, terms.deferredConsents(id, owner));
        if (required.size() != changes.size()
                || !new java.util.HashSet<>(required).equals(new java.util.HashSet<>(changes)))
            throw new ApiException(ApiErrorCode.CURRENT_RULES_ACCEPTANCE_REQUIRED);
        Instant time = tx.now();
        for (var change : required)
            require(
                    mapper.updateDeferredConsent(
                            InvitationTerms.consentRow(id, owner, change, time)));
        require(
                mapper.updateDeferred(
                        id, owner, revision, "PENDING", "RETRY", time, 0, time, null));
        tx.audit(
                actor,
                "INVITATION_SERVER_CONSENT",
                id,
                "SUCCEEDED",
                "CONSENT_UPDATED",
                null,
                null,
                requestId,
                time);
        if (activation.expired(bundle)) throw new ApiException(ApiErrorCode.INVITATION_EXPIRED);
        var original = mapper.redemption(id, owner);
        return new SavedConsent(
                owner,
                new Bundle(
                        id,
                        original.relationship(),
                        original.redeemedAt(),
                        "PENDING",
                        "RETRY",
                        Long.toString(revision + 1),
                        bundle.activateBefore(),
                        null,
                        List.of(),
                        List.of()));
    }

    public void activateDeferred(EntryActor actor, UUID requestedPrincipal, String requestId) {
        activation.wake(actor, requestedPrincipal, null, requestId);
    }

    @org.springframework.context.event.EventListener
    public void profileInitialized(
            org.las.log.platform.profile.ProfileInitializationCommittedEvent event) {
        if (event.ready()) activateDeferred(event.actor(), event.principalId(), "profile-write");
    }

    public void wakeAfterLogin(
            String issuer, UUID subject, org.las.log.identity.session.LocalLoginHandle login) {
        activateDeferred(new EntryActor(issuer, subject, login), null, "login-wake");
    }

    public void pauseActivationForStartup() {
        activation.pause();
    }

    public void resumeActivationAfterStartup() {
        activation.resume();
    }

    public void closeExpiredBundles() {
        activation.closeExpiredBundles();
    }

    public void closeUnverifiedRestoredBundles() {
        activation.closeUnverifiedRestoredBundles();
    }

    private void usable(Invitation invitation) {
        if (!"ACTIVE".equals(invitation.state()) || invitation.redeemed() >= invitation.maximum())
            throw new ApiException(ApiErrorCode.INVITATION_UNAVAILABLE);
        usableTime(invitation);
    }

    private void usableTime(Invitation invitation) {
        if (!tx.now().isBefore(invitation.expiresAt()))
            throw new ApiException(ApiErrorCode.INVITATION_EXPIRED);
    }

    private String effectiveState(Invitation invitation) {
        return "ACTIVE".equals(invitation.state()) && !tx.now().isBefore(invitation.expiresAt())
                ? "EXPIRED"
                : invitation.state();
    }

    private static void target(Invitation row, UUID principal) {
        if (row.targetId() != null && !row.targetId().equals(principal))
            throw new ApiException(ApiErrorCode.INVITATION_UNAVAILABLE);
    }

    private static String relationship(EntryMapper.Profile profile) {
        return profile.member() ? "MEMBER" : "VISITOR";
    }

    private UUID reference(EntryActor actor, String token, String action, String requestId) {
        try {
            return secrets.reference(token);
        } catch (ApiException invalid) {
            tx.recordFailure(actor, action, null, requestId, "DENIED", invalid.code().name());
            throw invalid;
        }
    }

    private static void validate(IssueCommand command, String key) {
        if (command.kind() == null
                || !java.util.Set.of("MEMBER_INVITATION", "BASIC_VISITOR", "SCOPED_VISITOR")
                        .contains(command.kind())
                || command.maxRedemptions() < 1
                || command.maxRedemptions() > 1000
                || command.lifetimeDays() < 1
                || command.lifetimeDays() > 30
                || ("MEMBER_INVITATION".equals(command.kind()) && command.maxRedemptions() != 1)
                || (command.targetPrincipalId() != null && command.maxRedemptions() != 1)
                || key == null
                || !key.matches("[A-Za-z0-9._:-]{8,128}")
                || (command.kind().equals("SCOPED_VISITOR")
                        ? command.grants().isEmpty()
                        : !command.grants().isEmpty())
                || (!command.serverEntitlements().isEmpty()
                        && (!command.kind().equals("MEMBER_INVITATION")
                                || command.reason() == null
                                || command.reason().length() > 512))
                || (command.serverEntitlements().isEmpty() && command.reason() != null)) {
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        }
    }

    // The persisted fingerprint includes separators, null values and canonical grant order.
    private static String fingerprint(IssueCommand command) {
        var text =
                new StringBuilder(command.kind())
                        .append('|')
                        .append(command.targetPrincipalId())
                        .append('|')
                        .append(command.maxRedemptions())
                        .append('|')
                        .append(command.lifetimeDays());
        for (var grant : command.grants()) {
            text.append('|')
                    .append(grant.capability())
                    .append(':')
                    .append(grant.scopeId())
                    .append(':')
                    .append(grant.expiresAt());
        }
        if (!command.serverEntitlements().isEmpty()) {
            for (var grant : command.serverEntitlements()) {
                text.append("|MEMBER:")
                        .append(grant.serverId())
                        .append(':')
                        .append(grant.expiresAt())
                        .append(':')
                        .append(grant.expectedServerRevision());
            }
            text.append('|').append(command.reason());
        }
        return InvitationTerms.digest(text.toString());
    }

    public VisibleWindow<ActionItem> pendingActions(
            EntryActor actor, UUID after, int limit, String requestId) {
        return tx.run(
                actor,
                "INVITATION_REDEMPTION_READ",
                null,
                requestId,
                Policy.ORDINARY_SHARED,
                () ->
                        ActionItem.page(
                                mapper.pendingActions(
                                        tx.ownPrincipal(actor), tx.now(), after, limit + 1),
                                limit,
                                tx::commitBefore));
    }
}
