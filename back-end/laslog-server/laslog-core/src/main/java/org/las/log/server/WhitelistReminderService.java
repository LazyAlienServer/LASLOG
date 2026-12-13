package org.las.log.server;

import java.time.*;
import java.util.*;
import org.las.log.api.*;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.platform.governance.infrastructure.GovernanceMapper;
import org.las.log.platform.notification.infrastructure.NotificationMapper;
import org.las.log.server.infrastructure.WhitelistReminderMapper;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Bounded local reminder delivery. No detached pending hint can outlive its checked union deadline.
 */
public final class WhitelistReminderService {
    private final WhitelistReminderMapper mapper;
    private final WhitelistSupportService support;
    private final NotificationMapper notifications;
    private final EntryMapper entry;
    private final GovernanceMapper governance;
    private final Clock clock;
    private final TransactionTemplate tx;

    public WhitelistReminderService(
            WhitelistReminderMapper mapper,
            WhitelistSupportService support,
            NotificationMapper notifications,
            EntryMapper entry,
            GovernanceMapper governance,
            Clock clock,
            PlatformTransactionManager transactions) {
        this.mapper = mapper;
        this.support = support;
        this.notifications = notifications;
        this.entry = entry;
        this.governance = governance;
        this.clock = clock;
        tx = new TransactionTemplate(transactions);
        tx.setPropagationBehavior(
                org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public int deliverBatch(int limit) {
        if (limit < 1 || limit > 100) throw new IllegalArgumentException("Invalid reminder batch");
        return tx.execute(
                status -> {
                    if (governance.lockGate() == null)
                        throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
                    var written = new ArrayList<WhitelistReminderMapper.Delivery>();
                    for (var scope : mapper.scopes(limit)) {
                        if (eligible(scope.principalId(), scope.serverId())) {
                            var current = support.snapshot(scope.principalId(), scope.serverId());
                            int stage =
                                    current.sourceIds().isEmpty()
                                            ? 0
                                            : stage(current.effectiveUntil(), now());
                            if (stage != 0
                                    && mapper.delivered(
                                                    scope.principalId(),
                                                    scope.serverId(),
                                                    current.effectiveUntil(),
                                                    stage)
                                            == null) {
                                Instant time = now();
                                UUID event = BusinessIds.at(time);
                                String kind = "WHITELIST_SUPPORT_EXPIRING_" + stage + "D";
                                var receipt =
                                        new WhitelistReminderMapper.Delivery(
                                                event,
                                                scope.principalId(),
                                                scope.serverId(),
                                                current.effectiveUntil(),
                                                stage,
                                                time);
                                require(mapper.record(receipt));
                                require(mapper.audit(receipt));
                                require(entry.notify(event, scope.principalId(), kind, time));
                                require(
                                        notifications.insert(
                                                new NotificationMapper.Notice(
                                                        BusinessIds.at(time),
                                                        event,
                                                        kind,
                                                        time,
                                                        null),
                                                scope.principalId()));
                                require(notifications.deliver(event, scope.principalId()));
                                require(notifications.anchor(event, scope.principalId(), time));
                                written.add(receipt);
                            }
                        }
                        require(mapper.advance(scope.principalId(), scope.serverId()));
                    }
                    // The final SQL may have waited across a support/threshold deadline. Never
                    // commit a stale hint.
                    for (var receipt : written) {
                        var current = support.snapshot(receipt.principalId(), receipt.serverId());
                        if (!eligible(receipt.principalId(), receipt.serverId())
                                || current.sourceIds().isEmpty()
                                || !Objects.equals(
                                        current.effectiveUntil(), receipt.effectiveUntil())
                                || stage(current.effectiveUntil(), now()) != receipt.stageDays())
                            throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                    }
                    Instant completed = now();
                    for (var receipt : written)
                        if (stage(receipt.effectiveUntil(), completed) != receipt.stageDays())
                            throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                    return written.size();
                });
    }

    private boolean eligible(UUID principal, UUID server) {
        var preference = notifications.preference(principal);
        return (preference == null || preference.whitelistRemindersEnabled())
                && mapper.eligible(principal, server);
    }

    static int stage(Instant until, Instant time) {
        if (until == null || !time.isBefore(until)) return 0;
        var remaining = Duration.between(time, until);
        if (remaining.compareTo(Duration.ofDays(1)) <= 0) return 1;
        if (remaining.compareTo(Duration.ofDays(7)) <= 0) return 7;
        return remaining.compareTo(Duration.ofDays(30)) <= 0 ? 30 : 0;
    }

    private Instant now() {
        return clock.instant().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
    }

    private static void require(int count) {
        if (count != 1) throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }
}
