package org.las.log.project;

import java.util.UUID;

public record ProjectRoleAssignmentTarget(
        UUID principalId, String displayName, String handle, boolean hasAvatar, String kind) {}
