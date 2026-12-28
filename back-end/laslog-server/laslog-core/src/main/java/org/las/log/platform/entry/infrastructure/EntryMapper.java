package org.las.log.platform.entry.infrastructure;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.las.log.platform.entry.EntrySubjects;
import org.las.log.platform.entry.MemberInvitationOwner;

@Mapper
public interface EntryMapper
        extends EntrySubjects.Command, EntrySubjects.Visibility, MemberInvitationOwner.Eligibility {
    int memberGrantCount(@org.apache.ibatis.annotations.Param("invitation") UUID invitation);

    record EntrySnapshot(
            UUID principalId,
            boolean denied,
            Long revision,
            boolean member,
            boolean suspended,
            boolean hasHandle,
            boolean hasRequiredContact,
            boolean administrator) {}

    record Invitation(
            UUID id,
            UUID issuerId,
            String kind,
            UUID targetId,
            int maximum,
            int redeemed,
            Instant createdAt,
            Instant expiresAt,
            String state,
            Instant revokedAt,
            String keyId,
            String digest) {
        public MemberInvitationOwner.Issue issue() {
            return new MemberInvitationOwner.Issue(id, issuerId, kind);
        }

        @Override
        public String toString() {
            return "Invitation[REDACTED]";
        }
    }

    record Redemption(
            UUID invitationId, UUID principalId, Instant redeemedAt, String relationship) {}

    record Receipt(UUID invitationId, String fingerprint, Instant expiresAt) {}

    @Override
    boolean shareGate();

    @Override
    boolean exclusiveGate();

    boolean invitationGrantMatches(
            @Param("invitation") UUID invitation,
            @Param("capability") String capability,
            @Param("scope") UUID scope,
            @Param("expires") java.time.Instant expires);

    @Override
    int pinLoginEpoch(
            @Param("login") UUID login,
            @Param("generation") UUID generation,
            @Param("epoch") String epoch);

    @Override
    Principal findPrincipal(@Param("issuer") String issuer, @Param("subject") UUID subject);

    int ensurePrincipal(Principal principal);

    Principal lockPrincipal(@Param("issuer") String issuer, @Param("subject") UUID subject);

    @Override
    Profile profile(@Param("id") UUID id);

    EntrySnapshot entrySnapshot(@Param("issuer") String issuer, @Param("subject") UUID subject);

    @Override
    ProfileWithReadiness profileWithReadiness(@Param("id") UUID id);

    @Override
    boolean shareProfile(@Param("id") UUID id);

    @Override
    boolean activeAdministrator(@Param("id") UUID id);

    int insertProfile(
            @Param("id") UUID id, @Param("time") Instant time, @Param("member") boolean member);

    int promote(@Param("id") UUID id);

    @Override
    boolean profileSuppressed(@Param("id") UUID id);

    @Override
    MemberInvitationOwner.Issue membershipIssue(@Param("id") UUID id);

    @Override
    boolean redeemed(@Param("invitation") UUID invitation, @Param("principal") UUID principal);

    Invitation invitation(@Param("id") UUID id);

    Invitation lockInvitation(@Param("id") UUID id);

    int insertInvitation(Invitation invitation);

    int incrementInvitation(@Param("id") UUID id);

    int revoke(@Param("id") UUID id, @Param("time") Instant time);

    Redemption redemption(@Param("invitation") UUID invitation, @Param("principal") UUID principal);

    int insertRedemption(Redemption redemption);

    boolean lockIssueKey(@Param("key") String key);

    Receipt receipt(@Param("actor") UUID actor, @Param("key") String key);

    int insertReceipt(
            @Param("actor") UUID actor,
            @Param("key") String key,
            @Param("fingerprint") String fingerprint,
            @Param("invitation") UUID invitation,
            @Param("time") Instant time,
            @Param("until") Instant until);

    boolean knownProfile(@Param("id") UUID id);

    @Override
    int publish(
            @Param("event") UUID event,
            @Param("recipient") UUID recipient,
            @Param("kind") String kind,
            @Param("time") Instant time);

    @Override
    int publishToRecipients(
            @Param("event") UUID event,
            @Param("recipients") List<UUID> recipients,
            @Param("kind") String kind,
            @Param("time") Instant time);

    boolean peopleReady(@Param("id") UUID id);

    record Deferred(
            UUID invitationId,
            UUID principalId,
            String state,
            String reason,
            String packageDigest,
            Instant activateBefore,
            long revision,
            Instant nextAttemptAt,
            int attemptCount,
            Instant createdAt,
            Instant completedAt) {}

    record DeferredConsent(
            UUID invitationId,
            UUID principalId,
            UUID serverId,
            UUID rulesId,
            long rulesVersion,
            long serverRevision,
            Instant consentedAt) {}

    Deferred lockDeferred(@Param("invitation") UUID invitation, @Param("principal") UUID principal);

    int insertDeferred(Deferred bundle);

    int insertDeferredConsent(DeferredConsent consent);

    java.util.List<DeferredConsent> deferredConsents(
            @Param("invitation") UUID invitation, @Param("principal") UUID principal);

    java.util.List<Deferred> dueDeferred(
            @Param("principal") UUID principal,
            @Param("time") Instant time,
            @Param("limit") int limit);

    int updateDeferred(
            @Param("invitation") UUID invitation,
            @Param("principal") UUID principal,
            @Param("expected") long expected,
            @Param("state") String state,
            @Param("reason") String reason,
            @Param("time") Instant time,
            @Param("attempt") int attempt,
            @Param("next") Instant next,
            @Param("completed") Instant completed);

    int updateDeferredConsent(DeferredConsent consent);

    int deleteDeferredConsents(
            @Param("invitation") UUID invitation, @Param("principal") UUID principal);

    boolean deferredDueExists(@Param("invitation") UUID invitation);

    Deferred deferred(@Param("invitation") UUID invitation, @Param("principal") UUID principal);

    boolean hasInvitationSource(
            @Param("invitation") UUID invitation, @Param("principal") UUID principal);

    String boundDeferredWait();

    boolean explicitlyRevoked(@Param("id") UUID id);

    int closeDeferredBatch(
            @Param("time") Instant time,
            @Param("limit") int limit,
            @Param("restored") boolean restored);

    record DeferredBacklog(int sampled, int retrying, Instant oldest) {}

    DeferredBacklog deferredBacklog(@Param("limit") int limit);

    List<org.las.log.platform.action.ActionItem> pendingActions(
            @Param("principal") UUID principal,
            @Param("at") Instant at,
            @Param("after") UUID after,
            @Param("limit") int limit);
}
