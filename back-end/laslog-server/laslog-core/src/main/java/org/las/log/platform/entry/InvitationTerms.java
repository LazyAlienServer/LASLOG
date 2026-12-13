package org.las.log.platform.entry;

import static org.las.log.platform.entry.EntryTransactions.require;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.platform.entry.infrastructure.EntryMapper.Invitation;

/** The accepted package, its exact consent and its seal. Always joins the caller's transaction. */
final class InvitationTerms {
    private final EntryMapper mapper;
    private final InvitationGrantService grants;
    private final MemberInvitationOwner members;

    InvitationTerms(
            EntryMapper mapper, InvitationGrantService grants, MemberInvitationOwner members) {
        this.mapper = mapper;
        this.grants = grants;
        this.members = members;
    }

    List<InvitationGrantService.View> snapshot(Invitation invitation) {
        if (!invitation.kind().equals("SCOPED_VISITOR")) return List.of();
        var rows = visitorGrants().views(invitation.id());
        if (rows.isEmpty()) throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        return rows;
    }

    InvitationGrantService visitorGrants() {
        if (grants == null) throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        return grants;
    }

    boolean hasMemberOffers(Invitation invitation) {
        return mapper.memberGrantCount(invitation.id()) > 0;
    }

    MemberInvitationOwner memberOwner() {
        if (members == null) throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        return members;
    }

    List<MemberInvitationOwner.Offer> memberOffers(Invitation invitation) {
        return hasMemberOffers(invitation) ? memberOwner().offers(invitation.id()) : List.of();
    }

    void insertDeferred(
            Invitation invitation,
            UUID principal,
            List<MemberInvitationOwner.Consent> consents,
            Instant time) {
        var seal = packageSeal(invitation);
        require(
                mapper.insertDeferred(
                        new EntryMapper.Deferred(
                                invitation.id(),
                                principal,
                                "PENDING",
                                "NOT_READY",
                                seal.digest(),
                                seal.deadline(),
                                0,
                                time,
                                0,
                                time,
                                null)));
        for (var consent : consents)
            require(
                    mapper.insertDeferredConsent(
                            consentRow(invitation.id(), principal, consent, time)));
    }

    List<MemberInvitationOwner.Offer> changedOffers(UUID invitation, UUID principal) {
        var old = deferredConsents(invitation, principal);
        return memberOwner().offers(invitation).stream()
                .filter(MemberInvitationOwner.Offer::usable)
                .filter(offer -> old.stream().noneMatch(consentOf(offer)::equals))
                .toList();
    }

    private static MemberInvitationOwner.Consent consentOf(MemberInvitationOwner.Offer offer) {
        return new MemberInvitationOwner.Consent(
                offer.serverId(), offer.rulesId(), offer.rulesVersion(), offer.serverRevision());
    }

    List<MemberInvitationOwner.Consent> deferredConsents(UUID invitation, UUID principal) {
        return mapper.deferredConsents(invitation, principal).stream()
                .map(
                        c ->
                                new MemberInvitationOwner.Consent(
                                        c.serverId(),
                                        c.rulesId(),
                                        Long.toString(c.rulesVersion()),
                                        Long.toString(c.serverRevision())))
                .toList();
    }

    List<MemberInvitationOwner.Consent> changedConsents(
            UUID invitation, List<MemberInvitationOwner.Consent> previous) {
        var current = memberOwner().currentConsents(invitation);
        if (previous.size() != current.size()
                || previous.stream()
                        .anyMatch(
                                old ->
                                        current.stream()
                                                .noneMatch(
                                                        c -> c.serverId().equals(old.serverId()))))
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        return current.stream().filter(c -> !previous.contains(c)).toList();
    }

    static EntryMapper.DeferredConsent consentRow(
            UUID invitation, UUID principal, MemberInvitationOwner.Consent consent, Instant time) {
        return new EntryMapper.DeferredConsent(
                invitation,
                principal,
                consent.serverId(),
                consent.rulesId(),
                Long.parseLong(consent.rulesVersion()),
                Long.parseLong(consent.serverRevision()),
                time);
    }

    static final class EvidenceConflict extends RuntimeException {}

    void verifySeal(Invitation invitation, EntryMapper.Deferred bundle) {
        if (invitation.targetId() != null && !invitation.targetId().equals(bundle.principalId()))
            throw new EvidenceConflict();
        Seal seal;
        try {
            seal = packageSeal(invitation);
        } catch (ApiException missing) {
            throw new EvidenceConflict();
        }
        if ("REVOKED".equals(invitation.state())
                || mapper.explicitlyRevoked(invitation.id())
                || !bundle.packageDigest().equals(seal.digest())
                || !java.util.Objects.equals(bundle.activateBefore(), seal.deadline()))
            throw new EvidenceConflict();
    }

    private record SealedItem(String key, Instant deadline) {}

    private record Seal(String digest, Instant deadline) {}

    private Seal packageSeal(Invitation invitation) {
        var items =
                invitation.kind().equals("SCOPED_VISITOR")
                        ? snapshot(invitation).stream()
                                .map(
                                        v ->
                                                new SealedItem(
                                                        v.capability()
                                                                + ":"
                                                                + v.scopeType()
                                                                + ":"
                                                                + v.scopeId(),
                                                        v.expiresAt()))
                                .toList()
                        : memberOwner().sealedServers(invitation.id()).stream()
                                .map(v -> new SealedItem(v.serverId().toString(), v.expiresAt()))
                                .toList();
        String text =
                invitation.id()
                        + "|"
                        + invitation.kind()
                        + "|"
                        + invitation.issuerId()
                        + "|"
                        + invitation.targetId()
                        + "|"
                        + items;
        return new Seal(
                digest(text),
                items.stream()
                        .map(SealedItem::deadline)
                        .filter(java.util.Objects::nonNull)
                        .min(Instant::compareTo)
                        .orElse(null));
    }

    static String digest(String value) {
        try {
            return java.util.HexFormat.of()
                    .formatHex(
                            java.security.MessageDigest.getInstance("SHA-256")
                                    .digest(
                                            value.getBytes(
                                                    java.nio.charset.StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
