package org.las.log.platform.entry.infrastructure;

import java.time.Instant;
import java.util.UUID;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface EntryMapper {
    int memberGrantCount(@org.apache.ibatis.annotations.Param("invitation") UUID invitation);
    record Principal(UUID id,String issuer,UUID subject,boolean terminal) { }
    record Profile(UUID id,Instant enteredAt,boolean member,boolean suspended,long revision) { }
    record Invitation(UUID id,UUID issuerId,String kind,UUID targetId,int maximum,int redeemed,
                      Instant createdAt,Instant expiresAt,String state,Instant revokedAt,String keyId,String digest) {
        @Override public String toString(){return "Invitation[REDACTED]";}
    }
    record Redemption(UUID invitationId,UUID principalId,Instant redeemedAt,String relationship) { }
    record Receipt(UUID invitationId,String fingerprint,Instant expiresAt) { }
    record Audit(UUID id,String issuer,UUID subject,String action,UUID target,String outcome,String reason,
                 String before,String after,String requestId,Instant time,Instant retainUntil) { }
    boolean shareGate();
    boolean exclusiveGate();
    boolean invitationGrantMatches(@Param("invitation") UUID invitation,@Param("capability") String capability,@Param("scope") UUID scope,@Param("expires") java.time.Instant expires);
    int pinLoginEpoch(@Param("login") UUID login,@Param("generation") UUID generation,@Param("epoch") String epoch);
    Principal findPrincipal(@Param("issuer") String issuer,@Param("subject") UUID subject);
    int ensurePrincipal(Principal principal);
    Principal lockPrincipal(@Param("issuer") String issuer,@Param("subject") UUID subject);
    Profile profile(@Param("id") UUID id);
    boolean activeAdministrator(@Param("id") UUID id);
    int insertProfile(@Param("id") UUID id,@Param("time") Instant time,@Param("member") boolean member);
    int promote(@Param("id") UUID id);
    boolean profileSuppressed(@Param("id") UUID id);
    boolean hasContact(@Param("id") UUID id);
    int saveContact(@Param("id") UUID id,@Param("qq") String qq);
    Invitation invitation(@Param("id") UUID id);
    Invitation lockInvitation(@Param("id") UUID id);
    int insertInvitation(Invitation invitation);
    int incrementInvitation(@Param("id") UUID id);
    int revoke(@Param("id") UUID id,@Param("time") Instant time);
    Redemption redemption(@Param("invitation") UUID invitation,@Param("principal") UUID principal);
    int insertRedemption(Redemption redemption);
    boolean lockIssueKey(@Param("key") String key);
    Receipt receipt(@Param("actor") UUID actor,@Param("key") String key);
    int insertReceipt(@Param("actor") UUID actor,@Param("key") String key,@Param("fingerprint") String fingerprint,
                      @Param("invitation") UUID invitation,@Param("time") Instant time,@Param("until") Instant until);
    boolean knownProfile(@Param("id") UUID id);
    int audit(Audit audit);
    int notify(@Param("event") UUID event,@Param("recipient") UUID recipient,@Param("kind") String kind,@Param("time") Instant time);
}
