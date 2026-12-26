package org.las.log.identity.access;

import java.time.*;
import java.util.*;
import org.las.log.identity.access.infrastructure.ReconciliationMapper;
import org.las.log.identity.access.infrastructure.ReconciliationMapper.Task;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Durable queue custody; queries execute only after a claim transaction commits. */
public final class SsoReconciliationService {
    public record Status(
            String active,
            String inactive,
            String dueActive,
            String dueInactive,
            String leased,
            String terminal,
            String stopped,
            String overdueActive,
            String overdueInactive,
            String unavailable,
            String budgetDeferred,
            Instant lastDiscoveredAt,
            boolean capacityExceeded,
            boolean epochBlocked,
            boolean rateLimited,
            boolean discoveryUnavailable) {}

    private final ReconciliationMapper mapper;
    private final SsoAccessObservationService access;
    private final SsoReconciliationProperties policy;
    private final String issuer;
    private final org.las.log.time.TimeAuthority clock;
    private final TransactionTemplate tx;
    private final UUID generation = UUID.randomUUID();
    private volatile boolean started;
    private Instant startedAt;

    public SsoReconciliationService(
            ReconciliationMapper mapper,
            SsoAccessObservationService access,
            SsoReconciliationProperties policy,
            String issuer,
            org.las.log.time.TimeAuthority clock,
            PlatformTransactionManager transactions) {
        this.mapper = mapper;
        this.access = access;
        this.policy = policy;
        this.issuer = issuer;
        this.clock = clock;
        tx = new TransactionTemplate(transactions);
        tx.setPropagationBehavior(
                org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public synchronized void start() {
        if (started) throw new SsoStateUnavailableException();
        tx.execute(
                status -> {
                    mapper.ensureWorker(issuer, generation);
                    mapper.lockWorker(issuer);
                    mapper.restart(issuer, generation, now());
                    require(mapper.generation(issuer, generation));
                    return null;
                });
        startedAt = now();
        started = true;
    }

    public void discover() {
        current();
        tx.execute(
                status -> {
                    if (!generation.equals(mapper.lockWorker(issuer)))
                        throw new SsoStateUnavailableException();
                    Instant time = now();
                    var sources = mapper.sources(issuer, time, policy.maxKnown() + 1);
                    boolean exceeded =
                            sources.size() > policy.maxKnown()
                                    || sources.stream()
                                                    .filter(ReconciliationMapper.Source::active)
                                                    .count()
                                            > policy.maxActive();
                    if (sources.size() <= policy.maxKnown()) {
                        var due =
                                sources.stream()
                                        .map(
                                                source -> {
                                                    long spread =
                                                            Math.floorMod(
                                                                    source.subject()
                                                                            .getLeastSignificantBits(),
                                                                    policy.inactiveInterval()
                                                                            .toMillis());
                                                    return new ReconciliationMapper.DueSource(
                                                            source.subject(),
                                                            source.active(),
                                                            source.active()
                                                                    ? time
                                                                    : time.plusMillis(spread));
                                                })
                                        .toList();
                        if (!due.isEmpty() && mapper.upsertSources(issuer, due, time) != due.size())
                            throw new SsoStateUnavailableException();
                        mapper.stopAbsent(issuer, time);
                    }
                    require(mapper.discovered(issuer, time, exceeded));
                    return null;
                });
    }

    public Optional<Task> claim(boolean active) {
        current();
        return tx.execute(
                status -> {
                    ownWorker();
                    Instant time = now();
                    var row = mapper.lockDue(issuer, active, time);
                    if (row == null) return Optional.empty();
                    UUID lease = UUID.randomUUID();
                    require(
                            mapper.claim(
                                    issuer,
                                    row.subject(),
                                    lease,
                                    generation,
                                    time.plus(policy.lease())));
                    return Optional.of(mapper.lock(issuer, row.subject()));
                });
    }

    public boolean runOne(boolean active) {
        var claim = claim(active);
        if (claim.isEmpty()) return false;
        var task = claim.get();
        try {
            var observed =
                    access.refresh(
                            task.subject(),
                            active
                                    ? SsoQueryAdmission.Lane.ACTIVE
                                    : SsoQueryAdmission.Lane.INACTIVE);
            complete(task, observed);
        } catch (SsoStateUnavailableException failure) {
            failed(task, failure.kind());
        } catch (RuntimeException failure) {
            failed(task, SsoStateUnavailableException.Kind.STATE_UNAVAILABLE);
        }
        return true;
    }

    public boolean complete(Task claim, SsoAccessObservation observed) {
        current();
        if (!issuer.equals(observed.issuer())
                || !claim.subject().equals(observed.subject())
                || observed.conflicted()) throw new SsoStateUnavailableException();
        return tx.execute(
                status -> {
                    ownWorker();
                    var current = mapper.lock(issuer, claim.subject());
                    if (!owned(claim, current, now())) return false;
                    Instant time = now();
                    boolean terminal =
                            observed.state().reason() == SsoAccessState.Reason.ACCOUNT_DELETED;
                    if (time.isBefore(observed.queryStartedAt())
                            || !time.isBefore(observed.validUntil())) return false;
                    require(
                            mapper.finish(
                                    issuer,
                                    claim.subject(),
                                    terminal ? "TERMINAL" : "READY",
                                    observed.queryStartedAt()
                                            .plus(
                                                    current.active()
                                                            ? policy.activeInterval()
                                                            : policy.inactiveInterval()),
                                    observed.queryStartedAt(),
                                    time,
                                    observed.queryId(),
                                    observed.state().reason().name()));
                    if (!now().isBefore(current.leaseUntil())
                            || !now().isBefore(observed.validUntil()))
                        throw new SsoStateUnavailableException();
                    return true;
                });
    }

    public boolean failed(Task claim, SsoStateUnavailableException.Kind reason) {
        current();
        return tx.execute(
                status -> {
                    ownWorker();
                    var current = mapper.lock(issuer, claim.subject());
                    if (!owned(claim, current, now())) return false;
                    boolean budget = reason == SsoStateUnavailableException.Kind.QUERY_BUDGET;
                    int failures =
                            budget ? current.failures() : Math.min(30, current.failures() + 1);
                    Duration delay =
                            budget
                                    ? policy.tickInterval()
                                    : policy.backoff()
                                            .multipliedBy(
                                                    1L << Math.min(20, Math.max(0, failures - 1)));
                    if (delay.compareTo(policy.maxBackoff()) > 0) delay = policy.maxBackoff();
                    require(
                            mapper.failed(
                                    issuer,
                                    claim.subject(),
                                    now().plus(delay),
                                    failures,
                                    reason.name()));
                    if (!now().isBefore(current.leaseUntil()))
                        throw new SsoStateUnavailableException();
                    return true;
                });
    }

    public record RuntimeEvidence(
            Instant discoveredAt,
            Instant freshUntil,
            boolean capacityExceeded,
            boolean epochBlocked,
            boolean rateLimited) {}

    /** Current worker, barrier and cooldown rows, without scanning subject tasks. */
    public RuntimeEvidence runtimeEvidence(Instant observedAt) {
        var row = started ? mapper.evidence(issuer, generation, observedAt) : null;
        if (row == null) return null;
        var discovered = row.lastDiscoveredAt();
        if (discovered != null && discovered.isBefore(startedAt)) discovered = null;
        return new RuntimeEvidence(
                discovered,
                discovered == null ? null : discovered.plus(policy.tickInterval().multipliedBy(2)),
                row.capacityExceeded(),
                row.epochBlocked(),
                row.rateLimited());
    }

    public Status status() {
        var time = now();
        var row = mapper.totals(issuer, time);
        if (row == null) throw new SsoStateUnavailableException();
        return new Status(
                Long.toString(row.active()),
                Long.toString(row.inactive()),
                Long.toString(row.dueActive()),
                Long.toString(row.dueInactive()),
                Long.toString(row.leased()),
                Long.toString(row.terminal()),
                Long.toString(row.stopped()),
                Long.toString(row.overdueActive()),
                Long.toString(row.overdueInactive()),
                Long.toString(row.unavailable()),
                Long.toString(row.budgetDeferred()),
                row.lastDiscoveredAt(),
                row.capacityExceeded(),
                row.epochBlocked(),
                row.rateLimited(),
                row.lastDiscoveredAt() == null
                        || !time.isBefore(
                                row.lastDiscoveredAt()
                                        .plus(policy.tickInterval().multipliedBy(2))));
    }

    private boolean owned(Task claim, Task row, Instant time) {
        return row != null
                && row.state().equals("LEASED")
                && generation.equals(row.leaseGeneration())
                && Objects.equals(claim.leaseId(), row.leaseId())
                && Objects.equals(claim.leaseGeneration(), row.leaseGeneration())
                && time.isBefore(row.leaseUntil());
    }

    private void ownWorker() {
        if (!generation.equals(mapper.shareWorker(issuer)))
            throw new SsoStateUnavailableException();
    }

    private void current() {
        if (!started) throw new SsoStateUnavailableException();
        now();
    }

    private Instant now() {
        try {
            return clock.instant().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
        } catch (org.las.log.api.ApiException unavailable) {
            throw new SsoStateUnavailableException();
        }
    }

    private static void require(int count) {
        if (count != 1) throw new SsoStateUnavailableException();
    }
}
