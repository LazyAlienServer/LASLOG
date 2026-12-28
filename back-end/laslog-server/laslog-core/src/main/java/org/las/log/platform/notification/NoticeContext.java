package org.las.log.platform.notification;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Permission-filtered inbox pointers; none authorize a business action. */
public record NoticeContext(State state, Destination destination, String label, Instant deadline) {
    public enum State {
        AVAILABLE,
        PENDING,
        RESPONDED,
        ACCEPTED,
        DECLINED,
        APPROVED,
        REJECTED,
        REVOKED,
        EXPIRED,
        SUPERSEDED,
        ACKNOWLEDGED,
        PARTICIPATED,
        CLOSED,
        COMPLETED,
        NO_LONGER_ASSIGNED,
        NOT_ACCESSIBLE,
        UNKNOWN
    }

    public enum Target {
        PROJECT_INVITATION,
        OWNER_PROPOSAL,
        WORK_CREDIT,
        BUNDLE_CONSENT,
        WHITELIST_REVIEW,
        WHITELIST_OWN,
        ANNOUNCEMENT,
        POLL,
        PROJECT_TASK,
        PROJECT,
        WORK
    }

    public record Destination(Target kind, UUID id, UUID parentId) {}

    public record Viewer(UUID principal, boolean member, boolean administrator, boolean ready) {}

    public record Reference(UUID event, String kind) {}

    public record Match(
            UUID event,
            State state,
            Target target,
            UUID id,
            UUID parentId,
            String label,
            Instant deadline,
            Instant authorityUntil) {
        public NoticeContext view() {
            var destination = target == null ? null : new Destination(target, id, parentId);
            return new NoticeContext(state, destination, label, deadline);
        }
    }

    @FunctionalInterface
    public interface Reader {
        List<Match> read(Viewer viewer, List<Reference> references, Instant now);
    }

    public static NoticeContext missing() {
        return new NoticeContext(State.NOT_ACCESSIBLE, null, null, null);
    }

    public static NoticeContext unknown() {
        return new NoticeContext(State.UNKNOWN, null, null, null);
    }
}
