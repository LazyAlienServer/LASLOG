package org.las.log.server.infrastructure;

import java.time.Instant;
import java.util.*;
import org.apache.ibatis.annotations.*;

@Mapper
public interface WhitelistSupportMapper extends org.las.log.server.WhitelistSupport {
    @Override
    Long revision(@Param("principal") UUID principal, @Param("server") UUID server);

    @Override
    List<Source> sources(
            @Param("principal") UUID principal,
            @Param("server") UUID server,
            @Param("time") Instant time);
}
