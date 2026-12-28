package org.las.log.platform.recovery.infrastructure;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.las.log.platform.recovery.RecoveryAudit;
import org.las.log.platform.recovery.RecoveryOperation;

@Mapper
public interface RecoveryMapper {
    record Gate(boolean initialized, long revision) {}

    record Claim(
            UUID id,
            String mode,
            String state,
            String issuer,
            Instant createdAt,
            Instant expiresAt,
            String operator,
            String keyId,
            String digest,
            UUID subject,
            UUID loginId,
            UUID generation,
            Instant boundAt,
            Instant confirmedAt,
            String receipt,
            Instant activatedAt,
            Instant recoveryExpiresAt) {
        @Override
        public String toString() {
            return "HostClaim[REDACTED]";
        }
    }

    record Administrator(
            UUID id,
            String issuer,
            UUID subject,
            boolean active,
            boolean member,
            boolean suspended,
            boolean terminal) {}

    Gate lockGate();

    int advanceGate(@Param("initialized") boolean initialized);

    List<Administrator> administrators();

    Claim claim(@Param("id") UUID id);

    Claim openClaim();

    Claim lockClaim(@Param("id") UUID id);

    int closeExpired(@Param("now") Instant now);

    int insertClaim(Claim claim);

    int bind(
            @Param("id") UUID id,
            @Param("subject") UUID subject,
            @Param("login") UUID login,
            @Param("generation") UUID generation,
            @Param("now") Instant now);

    int confirm(
            @Param("id") UUID id,
            @Param("operator") String operator,
            @Param("receipt") String receipt,
            @Param("now") Instant now);

    int activate(@Param("id") UUID id, @Param("now") Instant now, @Param("until") Instant until);

    int close(@Param("id") UUID id);

    int insertAdministrator(@Param("principal") UUID principal, @Param("now") Instant now);

    int suspendAdministrator(@Param("principal") UUID principal);

    int insertOperation(RecoveryOperation operation);

    RecoveryOperation operation(@Param("id") UUID id);

    RecoveryOperation pendingOperation(@Param("claim") UUID claim);

    RecoveryOperation lockOperation(@Param("id") UUID id);

    int confirmOperation(
            @Param("id") UUID id,
            @Param("operator") String operator,
            @Param("receipt") String receipt,
            @Param("now") Instant now);

    int applyOperation(@Param("id") UUID id, @Param("now") Instant now);

    int cancelOperations(@Param("claim") UUID claim);

    int audit(RecoveryAudit audit);

    List<RecoveryAudit> auditFor(@Param("claim") UUID claim);
}
