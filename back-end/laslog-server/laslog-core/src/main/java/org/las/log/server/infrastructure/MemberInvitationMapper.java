package org.las.log.server.infrastructure;

import java.time.Instant;
import java.util.*;
import org.apache.ibatis.annotations.*;

@Mapper
public interface MemberInvitationMapper {
    record Seal(UUID invitationId,UUID issuerPrincipalId,String reason,int serverCount){@Override public String toString(){return "MemberInvitationSeal[REDACTED]";}}
    record Snapshot(UUID invitationId,UUID serverId,Instant expiresAt) { }
    record Source(UUID entitlementId,UUID invitationId,UUID principalId,UUID serverId,UUID acceptanceId,UUID rulesId,long rulesVersion,Instant grantedAt) { }
    record Attribution(UUID invitationId,UUID issuerPrincipalId,String reason,UUID rulesId,long rulesVersion,Instant grantedAt){@Override public String toString(){return "MemberInvitationAttribution[REDACTED]";}}
    record SealFact(UUID issuerPrincipalId,int serverCount) { }
    SealFact seal(@Param("invitation") UUID invitation);
    int insertSeal(Seal seal);
    List<Snapshot> snapshots(@Param("invitation") UUID invitation);
    int insertSnapshot(Snapshot snapshot);
    int insertSource(Source source);
    List<UUID> granted(@Param("invitation") UUID invitation,@Param("principal") UUID principal);
    Attribution attribution(@Param("entitlement") UUID entitlement);
}
