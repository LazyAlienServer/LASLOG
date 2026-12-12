package org.las.log.identity.session.infrastructure.persistence;

import java.time.Instant;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface LogoutReplayMapper {
    record ReplayKey(String issuer, String registrationId, String jti) {
        @Override
        public String toString() {
            return "ReplayKey[REDACTED]";
        }
    }

    record ReplayRow(String contentDigest, String state) {
        @Override
        public String toString() {
            return "ReplayRow[REDACTED]";
        }
    }

    int insert(
            @Param("key") ReplayKey key,
            @Param("digest") String digest,
            @Param("retainUntil") Instant retainUntil);

    ReplayRow lock(ReplayKey key);

    int acceptAtomic(@Param("key") ReplayKey key, @Param("time") Instant time);
}
