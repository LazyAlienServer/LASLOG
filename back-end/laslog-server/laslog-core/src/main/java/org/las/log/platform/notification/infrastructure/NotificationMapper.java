package org.las.log.platform.notification.infrastructure;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface NotificationMapper {
    record Pending(UUID eventId,UUID recipientId,String kind,Instant createdAt) { }
    record Notice(UUID id,UUID eventId,String kind,Instant createdAt,Instant readAt,Instant retentionAnchorAt) { public Notice(UUID id,UUID eventId,String kind,Instant createdAt,Instant readAt){this(id,eventId,kind,createdAt,readAt,null);} }
    record Status(long pending,long delivered,Instant oldestPendingAt) { }
    record Preference(boolean whitelistRemindersEnabled,long revision,Instant updatedAt) { }
    record Reminder(UUID serverId,Instant effectiveUntil,int stageDays) { }
    Preference preference(@Param("principal") UUID principal);
    int savePreference(@Param("principal") UUID principal,@Param("enabled") boolean enabled,@Param("revision") long revision,@Param("time") Instant time);
    Reminder reminder(@Param("event") UUID event,@Param("recipient") UUID recipient);
    List<Pending> pending(@Param("limit") int limit);
    int insert(@Param("notice") Notice notice,@Param("recipient") UUID recipient);
    Notice find(@Param("event") UUID event,@Param("recipient") UUID recipient);
    int deliver(@Param("event") UUID event,@Param("recipient") UUID recipient);
    List<Notice> list(@Param("recipient") UUID recipient);
    List<Notice> listAt(@Param("recipient") UUID recipient,@Param("time") Instant time);
    int anchor(@Param("event") UUID event,@Param("recipient") UUID recipient,@Param("time") Instant time);
    boolean readable(@Param("id")UUID id,@Param("recipient")UUID recipient,@Param("time")Instant time);
    int read(@Param("id") UUID id,@Param("recipient") UUID recipient,@Param("time") Instant time);
    Status status();
    Status statusAt(@Param("time")Instant time);
}
