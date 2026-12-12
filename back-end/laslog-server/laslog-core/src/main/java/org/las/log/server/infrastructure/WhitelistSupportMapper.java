package org.las.log.server.infrastructure;

import java.time.Instant;
import java.util.*;
import org.apache.ibatis.annotations.*;

@Mapper
public interface WhitelistSupportMapper {
    record Source(UUID entitlementId,String eligibility,long revision,Instant expiresAt,Instant supportedFrom,Instant supportedUntil) { }
    Long revision(@Param("principal") UUID principal,@Param("server") UUID server);
    List<Source> sources(@Param("principal") UUID principal,@Param("server") UUID server,@Param("time") Instant time);
}
