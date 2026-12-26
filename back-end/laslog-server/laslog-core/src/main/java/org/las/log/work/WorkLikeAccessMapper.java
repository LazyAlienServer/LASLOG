package org.las.log.work;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface WorkLikeAccessMapper {
    boolean suppressed(@Param("id") UUID id);

    List<UUID> creators(
            @Param("id") UUID id, @Param("issuer") String issuer, @Param("at") Instant at);
}
