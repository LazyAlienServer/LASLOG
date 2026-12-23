package org.las.log.server;

import java.time.*;
import java.util.*;
import org.las.log.api.*;
import org.las.log.platform.deletion.SuppressionLedger;
import org.las.log.platform.governance.infrastructure.GovernanceMapper;
import org.las.log.platform.notification.NotificationPublisher;
import org.las.log.server.infrastructure.ServerDeletionMapper;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Three commits: local irreversible claim, independent suppression, idempotent root-local purge.
 */
public final class ServerDeletionExecutor
        implements org.las.log.platform.deletion.SuppressionReplay.Owner {
    private final ServerDeletionMapper mapper;
    private final GovernanceMapper governance;
    private final NotificationPublisher publisher;
    private final SuppressionLedger ledger;
    private final UUID ledgerId;
    private final String issuer;
    private final Clock clock;
    private final TransactionTemplate tx;

    public ServerDeletionExecutor(
            ServerDeletionMapper mapper,
            GovernanceMapper governance,
            NotificationPublisher publisher,
            SuppressionLedger ledger,
            UUID ledgerId,
            String issuer,
            Clock clock,
            PlatformTransactionManager transactions) {
        this.mapper = mapper;
        this.governance = governance;
        this.publisher = publisher;
        this.ledger = ledger;
        this.ledgerId = ledgerId;
        this.issuer = issuer;
        this.clock = clock;
        tx = new TransactionTemplate(transactions);
        tx.setPropagationBehavior(
                org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public int runBatch(int limit) {
        if (limit < 1 || limit > 10) throw new IllegalArgumentException("Invalid deletion batch");
        outside();
        int complete = 0;
        for (int i = 0; i < limit; i++) {
            var request =
                    tx.execute(
                            status -> {
                                lock();
                                var current = mapper.next(now());
                                if (current == null) return null;
                                if (current.state().equals("WAITING")) {
                                    var server = mapper.raw(current.serverId());
                                    if (server == null || !server.state().equals("ARCHIVED"))
                                        throw unavailable();
                                    Instant time = now();
                                    require(
                                            mapper.begin(
                                                    current.requestId(),
                                                    BusinessIds.at(time),
                                                    BusinessIds.at(time),
                                                    time));
                                    current = mapper.latest(current.serverId());
                                    var root =
                                            new SuppressionLedger.Root(
                                                    kind(),
                                                    current.serverId(),
                                                    0,
                                                    current.irreversibleAt(),
                                                    1,
                                                    current.auditId(),
                                                    current.executionId(),
                                                    null);
                                    audit(root);
                                }
                                require(mapper.attempt(current.requestId()));
                                return current;
                            });
            if (request == null) break;
            var root =
                    ledger.append(
                            kind(),
                            request.serverId(),
                            request.irreversibleAt(),
                            1,
                            request.auditId(),
                            request.executionId(),
                            null);
            replayRoot(root);
            complete++;
        }
        return complete;
    }

    @Override
    public SuppressionLedger.Kind kind() {
        return SuppressionLedger.Kind.SERVER;
    }

    @Override
    public void replayRoot(SuppressionLedger.Root root) {
        outside();
        if (root.kind() != kind() || root.sequence() < 1 || root.scopeVersion() != 1)
            throw unavailable();
        tx.execute(
                status -> {
                    lock();
                    int inserted = mapper.root(root, ledgerId);
                    if (inserted != 0 && inserted != 1) throw unavailable();
                    if (!mapper.rootMatches(root, ledgerId)) throw unavailable();
                    var request = mapper.latest(root.rootId());
                    boolean required =
                            request != null
                                    && Set.of("WAITING", "HELD", "EXECUTING")
                                            .contains(request.state());
                    if (required
                            || now().isBefore(
                                            root.deletedAt()
                                                    .atOffset(ZoneOffset.UTC)
                                                    .plusYears(2)
                                                    .toInstant())) audit(root);
                    if (request != null
                            && Set.of("WAITING", "HELD", "EXECUTING").contains(request.state())) {
                        for (UUID recipient : mapper.recipients(request.requestId()))
                            require(
                                    publisher.publish(
                                            root.auditId(),
                                            recipient,
                                            "SERVER_DELETED",
                                            root.deletedAt()));
                    }
                    mapper.purge(root.rootId());
                    int finished = mapper.finish(root.rootId());
                    if (request != null
                            && Set.of("WAITING", "HELD", "EXECUTING").contains(request.state()))
                        require(finished);
                    return null;
                });
    }

    private void audit(SuppressionLedger.Root root) {
        int inserted =
                mapper.systemAudit(
                        root,
                        issuer,
                        root.deletedAt().atOffset(ZoneOffset.UTC).plusYears(2).toInstant());
        if (inserted != 0 && inserted != 1) throw unavailable();
        if (!mapper.auditMatches(root)) throw unavailable();
    }

    private void lock() {
        if (governance.lockGate() == null) throw unavailable();
    }

    private Instant now() {
        return clock.instant().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
    }

    private static void outside() {
        if (org.springframework.transaction.support.TransactionSynchronizationManager
                .isActualTransactionActive()) throw unavailable();
    }

    private static void require(int count) {
        if (count != 1) throw unavailable();
    }

    private static IllegalStateException unavailable() {
        return new IllegalStateException(
                "Deletion suppression or required local state unavailable");
    }
}
