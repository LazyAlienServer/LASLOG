package org.las.log.platform.recovery;

import java.time.Instant;
import java.util.UUID;

public record RecoveryOperation(
        UUID id,
        UUID claimId,
        String action,
        UUID target,
        String state,
        String reason,
        Instant createdAt,
        String operator,
        String receipt,
        Instant confirmedAt,
        Instant appliedAt) {}
