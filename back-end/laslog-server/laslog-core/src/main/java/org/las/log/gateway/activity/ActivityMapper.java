package org.las.log.gateway.activity;

import java.time.Instant;
import java.util.UUID;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
interface ActivityMapper {
    record Session(UUID processGeneration, UUID generation, long credentialGeneration, long sequence,
                   UUID token, UUID previousToken, byte[] fingerprint, Instant watermark, Instant lastAcceptedAt) { }

    boolean hasTarget(@Param("gateway") UUID gateway);
    int ensureSession(@Param("gateway") UUID gateway, @Param("process") UUID process, @Param("generation") UUID generation,
                      @Param("credential") long credential, @Param("token") UUID token, @Param("at") Instant at);
    Session lockSession(@Param("gateway") UUID gateway);
    int clearLive(@Param("gateway") UUID gateway);
    int replaceSession(@Param("gateway") UUID gateway, @Param("process") UUID process, @Param("generation") UUID generation,
                       @Param("credential") long credential, @Param("token") UUID token, @Param("at") Instant at);
    int lockArrivals(@Param("gateway") UUID gateway, @Param("active") String active);
    boolean pinCoverage();
    int acceptSnapshot(@Param("gateway") UUID gateway, @Param("active") String active, @Param("previous") Instant previous,
                       @Param("at") Instant at, @Param("stale") int stale);
    int advance(@Param("gateway") UUID gateway, @Param("sequence") long sequence, @Param("token") UUID token,
                @Param("fingerprint") byte[] fingerprint, @Param("at") Instant at);
    boolean lockMaintenance();
    boolean maintain(@Param("at") Instant at, @Param("process") UUID process, @Param("minutes") Integer minutes,
                     @Param("stale") Integer stale);
    int expireRankSnapshots(@Param("at") Instant at);
}
