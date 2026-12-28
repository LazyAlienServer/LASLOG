package org.las.log.poll;

import java.time.Instant;
import java.util.*;
import org.apache.ibatis.annotations.*;

@Mapper
public interface PollInvestigationMapper {
    List<PollMapper.Ballot> retained(
            @Param("poll") UUID poll,
            @Param("principal") UUID principal,
            @Param("at") Instant at,
            @Param("after") UUID after,
            @Param("limit") int limit);
}
