package org.las.log.platform;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.las.log.platform.notification.NotificationPublisher;

/** Append business evidence and required delivery intents without starting another transaction. */
public interface PlatformJournal extends NotificationPublisher {
    record Audit(
            UUID id,
            String issuer,
            UUID subject,
            String action,
            UUID target,
            String outcome,
            String reason,
            String before,
            String after,
            String requestId,
            Instant time,
            Instant retainUntil) {}

    int audit(Audit audit);

    /** One event for a nonempty, bounded set of recipients; returns the number of new intents. */
    int publishToRecipients(UUID event, List<UUID> recipients, String kind, Instant time);
}
