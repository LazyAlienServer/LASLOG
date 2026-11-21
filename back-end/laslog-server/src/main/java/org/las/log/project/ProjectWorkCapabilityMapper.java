package org.las.log.project;

import java.time.Instant;
import java.util.UUID;
import org.apache.ibatis.annotations.*;

@Mapper
public interface ProjectWorkCapabilityMapper {
    record Support(boolean supported,Instant until) { }
    Support support(@Param("project") UUID project,@Param("principal") UUID principal,@Param("member") boolean member,
            @Param("capability") String capability,@Param("managerRead") boolean managerRead,@Param("at") Instant at);
}
