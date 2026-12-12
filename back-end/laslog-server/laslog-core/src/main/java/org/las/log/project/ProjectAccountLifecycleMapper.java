package org.las.log.project;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.las.log.platform.governance.PlatformResponsibilityParticipant.Impact;

@Mapper
public interface ProjectAccountLifecycleMapper {
    record DeletedUser(UUID principalId,String kind,Instant deletedAt) { }
    List<Impact> preview(@Param("principal") UUID principal);
    List<UUID> endDemoted(@Param("principal") UUID principal);
    int replayTrustedDeletions();
    DeletedUser deletedUser(@Param("principal") UUID principal);
}
