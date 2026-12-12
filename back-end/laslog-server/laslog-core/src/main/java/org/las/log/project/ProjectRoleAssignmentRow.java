package org.las.log.project;

import java.time.Instant;
import java.util.UUID;

public record ProjectRoleAssignmentRow(
        UUID assignmentId,
        UUID projectId,
        UUID principalId,
        UUID roleId,
        Instant createdAt,
        Instant expiresAt,
        Instant endedAt,
        String revision,
        String kind,
        String handle,
        String displayName,
        boolean hasAvatar) {}
