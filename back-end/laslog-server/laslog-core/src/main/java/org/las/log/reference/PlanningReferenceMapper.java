package org.las.log.reference;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface PlanningReferenceMapper {
    record Row(UUID projectId, UUID id, String title, String state, Instant until) {}

    List<Row> page(
            @Param("kind") ReferenceKey.Kind kind,
            @Param("principal") UUID principal,
            @Param("platformMember") boolean member,
            @Param("platformAdmin") boolean admin,
            @Param("at") Instant at,
            @Param("ids") Set<UUID> ids,
            @Param("target") ReferenceKey target,
            @Param("after") UUID after,
            @Param("limit") int limit);
}
