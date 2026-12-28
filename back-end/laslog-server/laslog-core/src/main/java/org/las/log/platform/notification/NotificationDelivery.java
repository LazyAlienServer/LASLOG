package org.las.log.platform.notification;

import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.api.BusinessIds;
import org.las.log.platform.notification.infrastructure.NotificationMapper;
import org.las.log.platform.notification.infrastructure.NotificationMapper.Outgoing;
import org.las.log.platform.notification.infrastructure.NotificationMapper.Pending;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

/** One locked worker window. Only deterministic inbox row failures can be split. */
final class NotificationDelivery {
    private static final Pattern KIND = Pattern.compile("[A-Z][A-Z0-9_]{1,47}");
    private final NotificationMapper mapper;
    private final TransactionTemplate tx;
    private final Clock clock;
    private volatile PlatformNotificationService.DeliveryRun lastRun;

    NotificationDelivery(NotificationMapper mapper, TransactionTemplate tx, Clock clock) {
        this.mapper = mapper;
        this.tx = tx;
        this.clock = clock;
    }

    static boolean validKind(String kind) {
        return kind != null && KIND.matcher(kind).matches();
    }

    PlatformNotificationService.DeliveryRun lastRun() {
        return lastRun;
    }

    int run(int limit) {
        if (limit < 1 || limit > 100)
            throw new IllegalArgumentException("Invalid notification batch");
        final Window window;
        try {
            window =
                    tx.execute(
                            status -> {
                                var now = clock.instant().truncatedTo(ChronoUnit.MICROS);
                                var rows = mapper.pending(limit, now);
                                var current = new Window(status, now);
                                if (!rows.isEmpty()) current.deliver(rows);
                                return current;
                            });
        } catch (RuntimeException failure) {
            recordRun("UNAVAILABLE", 0, 0);
            throw failure;
        }
        recordRun(window.failed == 0 ? "OK" : "RETRY_PENDING", window.sent, window.failed);
        // Signal a completely unsuccessful tick only after its retry evidence is durable.
        if (window.sent == 0 && window.failure != null) throw window.failure;
        return window.sent;
    }

    private void recordRun(String outcome, int delivered, int failed) {
        lastRun =
                new PlatformNotificationService.DeliveryRun(
                        clock.instant(), outcome, delivered, failed);
    }

    private final class Window {
        private final TransactionStatus transaction;
        private final Instant now;
        private int sent;
        private int failed;
        private RuntimeException failure;

        Window(TransactionStatus transaction, Instant now) {
            this.transaction = transaction;
            this.now = now;
        }

        void deliver(List<Pending> rows) {
            var writes = new ArrayList<Outgoing>(rows.size());
            for (var row : rows) {
                if (!validKind(row.kind()) || row.createdAt().isAfter(now)) {
                    isolate(
                            rows,
                            !validKind(row.kind()) ? "INVALID_KIND" : "EVENT_TIME",
                            unavailable());
                    return;
                }
                writes.add(new Outgoing(BusinessIds.at(now), row));
            }
            // Claims predate the savepoint. Rollback cannot release the outbox locks.
            Object mark = transaction.createSavepoint();
            final int inserted;
            try {
                inserted = mapper.putInbox(writes, now);
            } catch (DataIntegrityViolationException rejected) {
                if (!(rejected.getMostSpecificCause() instanceof SQLException sql)
                        || !("23514".equals(sql.getSQLState())
                                || "22001".equals(sql.getSQLState()))) throw rejected;
                rollback(mark);
                isolate(rows, "DATA_CONSTRAINT", rejected);
                return;
            }
            if (inserted != rows.size()) {
                rollback(mark);
                isolate(rows, "INBOX_CONFLICT", unavailable());
                return;
            }
            transaction.releaseSavepoint(mark);
            // A broken acknowledgement is a transaction failure, not evidence against one
            // recipient.
            if (mapper.acknowledge(rows) != rows.size()) throw unavailable();
            sent += rows.size();
        }

        private void rollback(Object mark) {
            transaction.rollbackToSavepoint(mark);
            transaction.releaseSavepoint(mark);
        }

        private void isolate(List<Pending> rows, String reason, RuntimeException cause) {
            if (rows.size() > 1) {
                int middle = rows.size() / 2;
                deliver(rows.subList(0, middle));
                deliver(rows.subList(middle, rows.size()));
                return;
            }
            if (mapper.failed(rows.getFirst(), reason, now) != 1) throw unavailable();
            failed++;
            failure = cause;
        }
    }

    private static ApiException unavailable() {
        return new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }
}
