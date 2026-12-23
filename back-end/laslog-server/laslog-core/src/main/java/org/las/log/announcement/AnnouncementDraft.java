package org.las.log.announcement;

import java.time.Instant;
import java.util.UUID;

public record AnnouncementDraft(
        UUID announcementId, String title, String body, UUID baseRevision, Instant updatedAt) {}
