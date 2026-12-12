package org.las.log.platform.visitor;

import java.time.Instant;
import java.util.UUID;

public record VisitorAssignment(
        UUID id,
        String capability,
        String scopeType,
        UUID scopeId,
        String state,
        Instant expiresAt,
        String revision,
        boolean ownerAvailable) {}
