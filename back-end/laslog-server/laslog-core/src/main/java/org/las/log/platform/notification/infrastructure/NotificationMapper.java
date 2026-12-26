package org.las.log.platform.notification.infrastructure;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface NotificationMapper {
    record Pending(UUID eventId, UUID recipientId, String kind, Instant createdAt) {}

    record Outgoing(UUID id, Pending intent) {}

    record QueueGroup(
            String source,
            String failureCode,
            long pending,
            long delayed,
            long attempts,
            Instant oldestAt,
            Instant lastFailureAt,
            Instant nextRetryAt) {}

    record Notice(
            UUID id,
            UUID eventId,
            String kind,
            Instant createdAt,
            Instant readAt,
            Instant retentionAnchorAt) {
        public Notice(UUID id, UUID eventId, String kind, Instant createdAt, Instant readAt) {
            this(id, eventId, kind, createdAt, readAt, null);
        }
    }

    record Status(long pending, long delivered, Instant oldestPendingAt) {}

    record Preference(boolean whitelistRemindersEnabled, long revision, Instant updatedAt) {}

    record InboxRow(
            UUID id,
            UUID eventId,
            String kind,
            Instant createdAt,
            Instant readAt,
            Instant retentionAnchorAt,
            UUID serverId,
            Instant effectiveUntil,
            Integer stageDays) {}

    Preference preference(@Param("principal") UUID principal);

    int savePreference(
            @Param("principal") UUID principal,
            @Param("enabled") boolean enabled,
            @Param("revision") long revision,
            @Param("time") Instant time);

    List<Pending> pending(@Param("limit") int limit, @Param("time") Instant time);

    int publishBatch(@Param("rows") List<Pending> rows);

    int putInbox(@Param("writes") List<Outgoing> writes, @Param("time") Instant time);

    int acknowledge(@Param("rows") List<Pending> rows);

    int failed(@Param("row") Pending row, @Param("code") String code, @Param("time") Instant time);

    List<QueueGroup> queue(@Param("time") Instant time);

    int insert(@Param("notice") Notice notice, @Param("recipient") UUID recipient);

    int deliver(@Param("event") UUID event, @Param("recipient") UUID recipient);

    List<Notice> list(@Param("recipient") UUID recipient);

    List<InboxRow> inbox(
            @Param("recipient") UUID recipient,
            @Param("time") Instant time,
            @Param("offset") long offset,
            @Param("limit") int limit,
            @Param("unread") boolean unread,
            @Param("category") String category,
            @Param("readOnly") boolean readOnly,
            @Param("topic") String topic);

    InboxRow inboxNotice(
            @Param("id") UUID id, @Param("recipient") UUID recipient, @Param("time") Instant time);

    long unreadCount(@Param("recipient") UUID recipient, @Param("time") Instant time);

    int readAll(@Param("recipient") UUID recipient, @Param("time") Instant time);

    int anchor(
            @Param("event") UUID event,
            @Param("recipient") UUID recipient,
            @Param("time") Instant time);

    boolean readable(
            @Param("id") UUID id, @Param("recipient") UUID recipient, @Param("time") Instant time);

    int read(@Param("id") UUID id, @Param("recipient") UUID recipient, @Param("time") Instant time);

    Status status();

    Status statusAt(@Param("time") Instant time);
}
