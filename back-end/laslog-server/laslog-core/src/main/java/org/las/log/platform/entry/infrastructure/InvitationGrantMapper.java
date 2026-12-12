package org.las.log.platform.entry.infrastructure;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface InvitationGrantMapper {
    record Snapshot(UUID invitationId,int position,String capability,String scopeType,UUID scopeId,Instant expiresAt) { }
    int snapshot(Snapshot row);
    int seal(@Param("invitation") UUID invitation);
    List<Snapshot> snapshots(@Param("invitation") UUID invitation);
    int source(@Param("invitation") UUID invitation,@Param("position") int position,@Param("principal") UUID principal,@Param("assignment") UUID assignment);
}
