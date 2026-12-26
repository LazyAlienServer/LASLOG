package org.las.log.gateway.execution;

import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import org.las.log.api.*;
import org.las.log.gateway.GatewayServiceIdentity;
import org.las.log.gateway.execution.infrastructure.GatewayExecutionMapper;

/** Durable at-least-once delivery;waiting never owns a DB transaction or native executor. */
public final class GatewayExecutionService implements AutoCloseable {
    public record Command(
            UUID commandId,
            UUID connectionId,
            UUID nativeHandle,
            UUID targetServerId,
            String executionVersion,
            String action,
            String reasonCode,
            Instant createdAt) {}

    public record Poll(List<Command> commands) {}

    public record Ack(
            UUID connectionId,
            UUID nativeHandle,
            String executionVersion,
            String outcome,
            UUID activeTargetServerId,
            String activeExecutionVersion,
            boolean oldTransfersSettled) {}

    public record Receipt(UUID commandId, String state, String outcome, String executionVersion) {}

    public record Status(String state, String pendingCommands, String appliedCommands) {}

    public record PendingEvidence(int count, boolean lowerBound) {}

    /** Bounded metadata only. Does not inspect, dequeue or reconcile individual commands. */
    public PendingEvidence pendingEvidence() {
        int count = mapper.boundedPendingCount(1001);
        return new PendingEvidence(count, count == 1001);
    }

    private final GatewayExecutionMapper mapper;
    private final GatewayServiceIdentity identities;
    private final GatewayExecutionProperties policy;
    private final ThreadPoolExecutor polls;

    public GatewayExecutionService(
            GatewayExecutionMapper mapper,
            GatewayServiceIdentity identities,
            GatewayExecutionProperties policy) {
        policy.validate();
        this.mapper = mapper;
        this.identities = identities;
        this.policy = policy;
        polls =
                new ThreadPoolExecutor(
                        policy.maximumConcurrentPolls(),
                        policy.maximumConcurrentPolls(),
                        0,
                        TimeUnit.MILLISECONDS,
                        new SynchronousQueue<>(),
                        Thread.ofPlatform().daemon().name("gateway-execution-wait-", 0).factory(),
                        new ThreadPoolExecutor.AbortPolicy());
    }

    public void submit(Runnable action) {
        try {
            polls.execute(action);
        } catch (RejectedExecutionException full) {
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        }
    }

    public Poll poll(
            GatewayServiceIdentity.Proof proof, long waitMillis, int limit, AtomicBoolean stopped) {
        if (waitMillis < 0
                || waitMillis > policy.maximumWait().toMillis()
                || limit < 1
                || limit > policy.maximumBatch()) invalid();
        long until = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(waitMillis);
        while (true) {
            var result =
                    identities.withCurrent(
                            proof,
                            null,
                            () -> {
                                mapper.reconcileClosed(proof.gatewayId(), limit);
                                return mapper.pending(proof.gatewayId(), limit).stream()
                                        .map(GatewayExecutionService::command)
                                        .toList();
                            });
            if (!result.isEmpty() || stopped.get() || System.nanoTime() >= until)
                return new Poll(result);
            try {
                Thread.sleep(
                        Math.min(
                                policy.checkInterval().toMillis(),
                                Math.max(
                                        1,
                                        TimeUnit.NANOSECONDS.toMillis(until - System.nanoTime()))));
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
            }
        }
    }

    public Receipt acknowledge(GatewayServiceIdentity.Proof proof, UUID id, Ack ack) {
        if (id == null
                || ack == null
                || ack.connectionId() == null
                || ack.nativeHandle() == null
                || !ack.oldTransfersSettled()
                || ack.outcome() == null
                || !Set.of("FENCED", "PHYSICAL_CLOSED").contains(ack.outcome())) invalid();
        long version = version(ack.executionVersion());
        Long active =
                ack.activeExecutionVersion() == null ? null : version(ack.activeExecutionVersion());
        if ((ack.activeTargetServerId() == null) != (active == null)) invalid();
        if (ack.outcome().equals("PHYSICAL_CLOSED") && active != null) invalid();
        return identities.withCurrent(
                proof,
                null,
                () -> {
                    var row = owned(proof, id);
                    if (!row.connection().equals(ack.connectionId())
                            || !row.handle().equals(ack.nativeHandle())
                            || row.version() != version)
                        throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                    if (ack.outcome().equals("FENCED")
                            && (!row.action().equals("FENCE_TARGET")
                                    || (Objects.equals(row.target(), ack.activeTargetServerId())
                                            && (active == null || active < row.version()))))
                        throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                    if (row.state().equals("APPLIED")
                            && !row.outcome().equals("NATIVE_CLOSED")
                            && (!row.outcome().equals(ack.outcome())
                                    || !Objects.equals(row.ackTarget(), ack.activeTargetServerId())
                                    || !Objects.equals(row.ackVersion(), active)))
                        throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                    if (row.state().equals("PENDING")) {
                        if (ack.outcome().equals("PHYSICAL_CLOSED")
                                && !mapper.physicalClosed(proof.gatewayId(), row.handle()))
                            throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                        if (!mapper.complete(
                                proof.gatewayId(),
                                id,
                                ack.outcome(),
                                ack.activeTargetServerId(),
                                active))
                            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
                    }
                    var current = owned(proof, id);
                    if (!current.state().equals("APPLIED"))
                        throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
                    return receipt(current);
                });
    }

    public Receipt read(GatewayServiceIdentity.Proof proof, UUID id) {
        return identities.withCurrent(proof, null, () -> receipt(owned(proof, id)));
    }

    /**
     * Internal aggregate only;human HTTP inspection uses EntitlementGovernanceService's guarded
     * transaction.
     */
    public Status status(String type, UUID source) {
        var counts = mapper.counts(type, source);
        return new Status(
                counts.pending() > 0
                        ? "ENFORCEMENT_PENDING"
                        : counts.applied() > 0 ? "APPLIED" : "NOT_REQUIRED",
                Long.toString(counts.pending()),
                Long.toString(counts.applied()));
    }

    private GatewayExecutionMapper.Command owned(GatewayServiceIdentity.Proof proof, UUID id) {
        var row = mapper.command(proof.gatewayId(), id);
        if (row == null) throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
        return row;
    }

    private static Command command(GatewayExecutionMapper.Command row) {
        return new Command(
                row.id(),
                row.connection(),
                row.handle(),
                row.target(),
                Long.toString(row.version()),
                row.action(),
                row.reason(),
                row.createdAt());
    }

    private static Receipt receipt(GatewayExecutionMapper.Command row) {
        return new Receipt(row.id(), row.state(), row.outcome(), Long.toString(row.version()));
    }

    private static long version(String value) {
        if (value == null || !value.matches("0|[1-9][0-9]{0,18}")) invalid();
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException invalid) {
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        }
    }

    private static void invalid() {
        throw new ApiException(ApiErrorCode.INVALID_REQUEST);
    }

    @Override
    public void close() {
        polls.shutdownNow();
    }
}
