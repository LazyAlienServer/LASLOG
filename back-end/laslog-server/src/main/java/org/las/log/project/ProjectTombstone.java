package org.las.log.project;

import java.time.Instant;
import java.util.UUID;

public record ProjectTombstone(UUID projectId, Instant deletedAt, UUID auditRef) {}
