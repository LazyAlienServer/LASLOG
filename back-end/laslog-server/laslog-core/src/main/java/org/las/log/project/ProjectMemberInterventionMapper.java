package org.las.log.project;

import java.time.Instant;
import java.util.UUID;
import org.apache.ibatis.annotations.*;

/** Required-effect counts are captured under the owning project's exclusive lock. */
@Mapper
public interface ProjectMemberInterventionMapper {
    record Counts(long administrators,long roles) { }
    Counts counts(@Param("project") UUID project,@Param("principal") UUID principal,@Param("at") Instant at);
    int endAdministrators(@Param("project") UUID project,@Param("principal") UUID principal,@Param("at") Instant at);
    int endRoles(@Param("project") UUID project,@Param("principal") UUID principal,@Param("at") Instant at);
}
