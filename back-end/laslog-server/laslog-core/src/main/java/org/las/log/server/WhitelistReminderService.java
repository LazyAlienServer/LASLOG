package org.las.log.server;

import java.time.*;
import java.util.*;
import org.las.log.api.*;
import org.las.log.platform.governance.AuthorityRevision;
import org.las.log.platform.notification.WhitelistInbox;
import org.las.log.server.infrastructure.WhitelistReminderMapper;
import org.las.log.time.TimeAuthority;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Bounded local reminder delivery. No detached pending hint can outlive its checked union deadline.
 */
public final class WhitelistReminderService {
    private final WhitelistReminderMapper mapper;
    private final WhitelistSupportService support;
    private final WhitelistInbox notifications;
    private final AuthorityRevision governance;
    private final TimeAuthority time;
    private final TransactionTemplate tx;

    public WhitelistReminderService(
            WhitelistReminderMapper mapper,
            WhitelistSupportService support,
            WhitelistInbox notifications,
            AuthorityRevision governance,
            TimeAuthority time,
            PlatformTransactionManager transactions) {
        this.mapper = mapper;
        this.support = support;
        this.notifications = notifications;

        this.governance = governance;
        this.time = time;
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
                                notifications.deliver(event, scope.principalId(), stage, time);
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
                    for (var receipt : written) {
                        if (stage(receipt.effectiveUntil(), completed) != receipt.stageDays())
                            throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                        time.before(stageEnds(receipt.effectiveUntil(), receipt.stageDays()));
                    }
                    return written.size();
                });
    }

    private boolean eligible(UUID principal, UUID server) {
        return notifications.enabled(principal) && mapper.eligible(principal, server);
    }

    static int stage(Instant until, Instant time) {
        if (until == null || !time.isBefore(until)) return 0;
        var remaining = Duration.between(time, until);
        if (remaining.compareTo(Duration.ofDays(1)) <= 0) return 1;
        if (remaining.compareTo(Duration.ofDays(7)) <= 0) return 7;
        return remaining.compareTo(Duration.ofDays(30)) <= 0 ? 30 : 0;
    }

    private static Instant stageEnds(Instant until, int stage) {
        return switch (stage) {
            case 30 -> until.minus(Duration.ofDays(7));
            case 7 -> until.minus(Duration.ofDays(1));
            default -> until;
        };
    }

    private Instant now() {
        return time.instant().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
    }

    private static void require(int count) {
        if (count != 1) throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }
}
