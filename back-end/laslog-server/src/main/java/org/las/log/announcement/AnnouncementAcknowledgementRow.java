package org.las.log.announcement;

import java.time.Instant;
import java.util.UUID;

public record AnnouncementAcknowledgementRow(
        UUID principalId,
        boolean acknowledged,
        Instant acknowledgedAt,
        String handle,
        String displayName,
        boolean hasAvatar,
        String kind) {}
