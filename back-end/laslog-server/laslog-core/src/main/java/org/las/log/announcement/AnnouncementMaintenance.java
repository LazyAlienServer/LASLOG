package org.las.log.announcement;

import static org.las.log.api.ContentCommandChecks.*;
import static org.las.log.platform.ContentCommandAudit.retain;

import java.time.Instant;
import java.util.*;
import org.las.log.api.*;
import org.las.log.platform.PlatformGate;
import org.las.log.time.TimeAuthority;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Logical expiry is enforced by reads; this bounded worker materializes it before recovery
 * activation.
 */
public final class AnnouncementMaintenance {
    private final AnnouncementMapper mapper;
    private final PlatformGate entry;
    private final TimeAuthority time;
    private final TransactionTemplate tx;

    public AnnouncementMaintenance(
            AnnouncementMapper mapper,
            PlatformGate entry,
            TimeAuthority time,
            PlatformTransactionManager transactions) {
        this.mapper = mapper;
        this.entry = entry;
        this.time = time;
        tx = new TransactionTemplate(transactions);
    }

    public int expire(int maximum) {
        return tx.execute(
                status -> {
                    if (!entry.shareGate()) unavailable();
                    Instant at = time.instant();
                    int count = 0;
                    for (UUID id : mapper.due(at, maximum)) {
                        var row = mapper.lock(id);
                        if (row == null
                                || !row.state().equals("PUBLISHED")
                                || row.expiresAt() == null
                                || at.isBefore(row.expiresAt())) continue;
                        var changed =
                                new AnnouncementMapper.Row(
                                        id,
                                        row.scopeKind(),
                                        row.serverId(),
                                        row.projectId(),
                                        "ARCHIVED",
                                        true,
                                        row.currentRevision(),
                                        row.priority(),
                                        row.requiresAck(),
                                        row.visitorAdmission(),
                                        row.expiresAt(),
                                        null,
                                        row.version(),
                                        row.createdAt(),
                                        at,
                                        null,
                                        null,
                                        null);
                        required(mapper.update(changed));
                        mapper.endAcks(id, retain(row.expiresAt()));
                        UUID event = BusinessIds.at(at);
                        required(
                                mapper.audit(
                                        event,
                                        id,
                                        null,
                                        "ANNOUNCEMENT_EXPIRED",
                                        row.currentRevision(),
                                        "EXPIRATION_REACHED",
                                        at,
                                        retain(at)));
                        count++;
                    }
                    time.instant();
                    return count;
                });
    }

    public void startup() {
        int pass = 0;
        while (expire(100) > 0)
            if (++pass > 10000)
                throw new IllegalStateException("Announcement expiration startup budget exceeded");
    }
}
