package org.las.log.project;

import java.time.Instant;
import java.util.UUID;
import org.apache.ibatis.annotations.*;

@Mapper
public interface ProjectProfileMapper {
    record Restriction(boolean imposed,Instant until) { }
    Restriction restriction(@Param("principal") UUID principal);
    int create(@Param("project") UUID project,@Param("name") String name,@Param("summary") String summary,@Param("at") Instant at);
    int firstOwner(@Param("project") UUID project,@Param("principal") UUID principal,@Param("at") Instant at);
    int update(@Param("project") UUID project,@Param("name") String name,@Param("summary") String summary,@Param("version") long version,@Param("at") Instant at);
}
