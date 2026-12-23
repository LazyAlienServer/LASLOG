package org.las.log.platform.recovery;

import java.time.Instant;
import java.util.UUID;

public record RecoveryAudit(
        UUID id,
        UUID claimId,
        UUID operationId,
        String phase,
        String operator,
        String issuer,
        UUID subject,
        UUID target,
        Instant time,
        String receipt,
        String reason,
        Instant retainUntil) {}
