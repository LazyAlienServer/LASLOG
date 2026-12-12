package org.las.log.project;

import java.time.Instant;
import java.util.UUID;

public record ProjectMember(
        UUID principalId,
        UUID membershipId,
        Instant joinedAt,
        String kind,
        String handle,
        String displayName,
        boolean hasAvatar) {}
