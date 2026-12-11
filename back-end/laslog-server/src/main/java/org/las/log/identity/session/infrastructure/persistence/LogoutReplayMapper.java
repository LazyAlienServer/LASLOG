package org.las.log.identity.session.infrastructure.persistence;

import java.time.Instant;
import java.util.UUID;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface LogoutReplayMapper {
    record ReplayKey(String issuer, String registrationId, String jti) {
        @Override public String toString() { return "ReplayKey[REDACTED]"; }
    }
    record ReplayRow(String contentDigest, String state, UUID leaseId, Instant leaseUntil, Instant retainUntil) {
        @Override public String toString() { return "ReplayRow[REDACTED]"; }
    }
    int insert(@Param("key") ReplayKey key, @Param("digest") String digest, @Param("retainUntil") Instant retainUntil);
    ReplayRow lock(ReplayKey key);
    int claim(@Param("key") ReplayKey key, @Param("leaseId") UUID leaseId,
              @Param("leaseUntil") Instant leaseUntil, @Param("retainUntil") Instant retainUntil);
    int finish(@Param("key") ReplayKey key, @Param("leaseId") UUID leaseId,
               @Param("time") Instant time, @Param("success") boolean success);
    int acceptAtomic(@Param("key") ReplayKey key, @Param("time") Instant time);
}
