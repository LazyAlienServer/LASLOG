package org.las.log.identity.session.infrastructure.persistence;

import java.time.Instant;
import java.util.UUID;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface PasswordEvidenceMapper {
    record Row(UUID loginId, UUID generation, UUID transactionId, String state, String returnPath,
               Instant createdAt, Instant expiresAt, String stateDigest, Instant authTime, Instant evidenceExpiresAt) {
        @Override public String toString() { return "PasswordEvidence[REDACTED]"; }
    }
    Row find(@Param("loginId") UUID loginId);
    int prepare(Row row);
    int bind(@Param("loginId") UUID loginId, @Param("transactionId") UUID transactionId, @Param("digest") String digest);
    int consume(@Param("loginId") UUID loginId, @Param("transactionId") UUID transactionId,
                @Param("authTime") Instant authTime, @Param("until") Instant until);
    int fail(@Param("loginId") UUID loginId, @Param("transactionId") UUID transactionId);
}
