package org.las.log.project;

import java.time.*;
import java.util.*;
import org.las.log.api.BusinessIds;
import org.las.log.platform.deletion.*;
import org.las.log.platform.governance.infrastructure.GovernanceMapper;
import org.las.log.platform.notification.NotificationPublisher;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.*;

/**
 * Local irreversible barrier, independent typed-root append, then idempotent project-only purge.
 */
public final class ProjectDeletionExecutor implements SuppressionReplay.Owner {
    private final ProjectDeletionMapper deletions;
    private final ProjectMembershipMapper members;
    private final GovernanceMapper governance;
    private final NotificationPublisher publisher;
    private final SuppressionLedger ledger;
    private final UUID ledgerId;
    private final String issuer;
    private final Clock clock;
    private final TransactionTemplate tx;

    public ProjectDeletionExecutor(
            ProjectDeletionMapper deletions,
            ProjectMembershipMapper members,
            GovernanceMapper governance,
            NotificationPublisher publisher,
            SuppressionLedger ledger,
            UUID ledgerId,
            String issuer,
            Clock clock,
            PlatformTransactionManager transactions) {
        this.deletions = deletions;
        this.members = members;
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
                                var current = deletions.next(now());
                                if (current == null) return null;
                                if (current.state().equals("WAITING")) {
                                    var project = members.lock(current.projectId());
                                    if (project == null || members.executing(current.projectId()))
                                        throw unavailable();
                                    Instant at = now();
                                    require(deletions.barrier(current.projectId(), at));
                                    require(
                                            deletions.begin(
                                                    current.requestId(),
                                                    BusinessIds.at(at),
                                                    BusinessIds.at(at),
                                                    at));
                                    current = deletions.latest(current.projectId());
                                    audit(
                                            new SuppressionLedger.Root(
                                                    kind(),
                                                    current.projectId(),
                                                    0,
                                                    current.irreversibleAt(),
                                                    1,
                                                    current.auditId(),
                                                    current.executionId(),
                                                    null));
                                }
                                require(deletions.attempt(current.requestId()));
                                return current;
                            });
            if (request == null) break;
            var root =
                    ledger.append(
                            kind(),
                            request.projectId(),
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
        return SuppressionLedger.Kind.PROJECT;
    }

    @Override
    public void replayRoot(SuppressionLedger.Root root) {
        outside();
        if (root == null
                || root.kind() != kind()
                || root.sequence() < 1
                || root.scopeVersion() != 1
                || root.deletedAt() == null) throw unavailable();
        tx.execute(
                status -> {
                    lock();
                    int inserted = deletions.root(root, ledgerId);
                    if (inserted != 0 && inserted != 1) throw unavailable();
                    if (!deletions.rootMatches(root, ledgerId)) throw unavailable();
                    var project = members.lock(root.rootId());
                    if (project != null
                            || now().isBefore(
                                            root.deletedAt()
                                                    .atOffset(ZoneOffset.UTC)
                                                    .plusYears(2)
                                                    .toInstant())) audit(root);
                    if (project != null)
                        for (UUID recipient : members.owners(root.rootId())) {
                            int notified =
                                    publisher.publish(
                                            root.auditId(),
                                            recipient,
                                            "PROJECT_DELETED",
                                            root.deletedAt());
                            if ((notified != 0 && notified != 1)
                                    || !deletions.notificationMatches(root, recipient))
                                throw unavailable();
                        }
                    deletions.purge(root.rootId());
                    return null;
                });
    }

    private void audit(SuppressionLedger.Root root) {
        int inserted =
                deletions.systemAudit(
                        root,
                        issuer,
                        root.deletedAt().atOffset(ZoneOffset.UTC).plusYears(2).toInstant());
        if (inserted != 0 && inserted != 1) throw unavailable();
        if (!deletions.auditMatches(root)) throw unavailable();
    }

    private void lock() {
        if (governance.lockGate() == null) throw unavailable();
    }

    private Instant now() {
        return clock.instant().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
    }

    private static void outside() {
        if (TransactionSynchronizationManager.isActualTransactionActive()) throw unavailable();
    }

    private static void require(int count) {
        if (count != 1) throw unavailable();
    }

    private static IllegalStateException unavailable() {
        return new IllegalStateException(
                "Project deletion suppression or required local state unavailable");
    }
}
