package org.las.log.probe;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class ProbeModels {
    private ProbeModels() { }

    public enum Visibility { MEMBER_VISIBLE, PROJECT_PRIVATE }
    public record ProjectView(UUID id, String name, Visibility visibility, String lifecycle,
            long version, Instant changedAt, Instant expiresAt, String metadata) { }
    public record Position(Instant changedAt, UUID id) { }
    public record ProjectQuery(UUID actor, Instant now, String lifecycle, String contains, Position after, int limit) {
        public ProjectQuery {
            if (actor == null || now == null || limit < 1 || limit > 100) throw new IllegalArgumentException();
            if (lifecycle != null && !List.of("ACTIVE", "ARCHIVED").contains(lifecycle)) throw new IllegalArgumentException();
        }
    }
    public record ApplicationView(UUID id, UUID serverId, UUID applicantId,
            String state, String statement, String reviewNote) { }
    public record Invitation(UUID id, int capacity, int redeemed, Instant expiresAt) { }
}
