package org.las.log.platform.notification;

import java.time.Instant;
import java.util.UUID;

/**
 * Record an intent in the caller's business transaction. The event must already have audit
 * evidence. The owner chooses the recipients and a safe, fixed kind; never pass message bodies. A
 * new intent returns one. Zero is a duplicate, not proof of success: only recovery callers that
 * verify the original intent may accept it.
 */
@FunctionalInterface
public interface NotificationPublisher {
    int publish(UUID event, UUID recipient, String kind, Instant time);
}
