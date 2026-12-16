package org.las.log.identity.c2.transport;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import org.las.log.identity.c2.FormalStreamStore;
import org.las.log.identity.c2.FormalStreamStore.Fence;
import org.las.log.identity.c2.FormalStreamStore.Scope;
import org.las.log.identity.c2.FormalStreamStore.Snapshot;
import org.las.log.identity.c2.FormalStreamStore.SnapshotEntry;
import org.las.log.identity.c2.FormalStreamStore.State;
import org.las.log.identity.c2.transport.FormalStreamHttp.Failure;
import org.las.log.identity.c2.transport.FormalStreamHttp.WireFailure;
import org.springframework.transaction.support.TransactionSynchronizationManager;

final class FormalStreamPoller {
    // The owner expires frozen snapshots after ten minutes. Bound the entire fetch as well as each
    // request.
    private static final long SNAPSHOT_BUDGET = Duration.ofMinutes(9).toNanos();

    enum Outcome {
        READY,
        CATCHING_UP,
        FENCED,
        AUTHENTICATION,
        RATE_LIMITED,
        UNAVAILABLE,
        TIMEOUT,
        INVALID_RESPONSE,
        LOCAL_FAILURE
    }

    record Poll(Outcome outcome, Fence fence, Duration retryAfter) {
        Poll(Outcome outcome) {
            this(outcome, null, Duration.ZERO);
        }
    }

    private final FormalStreamStore store;
    private final FormalStreamHttp http;
    private final Scope scope;
    private final FormalTransportProperties properties;

    FormalStreamPoller(
            FormalStreamStore store,
            FormalStreamHttp http,
            FormalTransportProperties properties,
            Scope scope) {
        this.store = store;
        this.http = http;
        this.properties = properties;
        this.scope = scope;
    }

    Poll poll() {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException(
                    "Session revocation sync requires no surrounding transaction");
        }
        State state = store.state(scope);
        if (state.epoch() == null) state = store.initialize(scope, properties.securityEpoch());
        String epoch = state.epoch();
        try {
            var head = http.head();
            state = store.observeHead(scope, state, head);
            if (!epoch.equals(head.epoch())
                    || !epoch.equals(state.epoch())
                    || (state.fence() != null && state.fence() != Fence.HISTORY_LOST)) {
                return status(state);
            }
            if (state.fence() == Fence.HISTORY_LOST && !state.recovering()) {
                var snapshot = readSnapshot(epoch);
                // The owner may have advanced or pruned while serving a frozen snapshot.
                head = http.head();
                state = store.observeHead(scope, state, head);
                if (!epoch.equals(state.epoch())
                        || state.fence() != Fence.HISTORY_LOST
                        || state.recovering()
                        || snapshot.cut() < state.appliedThrough()
                        || snapshot.cut() < head.oldest() - 1) {
                    return status(state);
                }
                if (snapshot.cut() > head.through()) {
                    return status(store.fence(scope, epoch, Fence.CONTRADICTION));
                }
                state = store.installSnapshot(scope, state, head, snapshot);
            }
            if (!epoch.equals(state.epoch())) return status(state);
            var baseline = state.pendingSnapshotAck();
            if (baseline != null) {
                // A normal PAGE cannot extend the owner's delivered prefix across a pruned gap.
                // Establish the reconciled cut first, using only the committed snapshot ACK
                // evidence.
                try {
                    http.acknowledgeSnapshot(epoch, baseline);
                } catch (WireFailure failure) {
                    if (failure.kind != Failure.SNAPSHOT_UNAVAILABLE) throw failure;
                    return status(store.cancelSnapshot(scope, epoch, baseline));
                }
                head = http.head();
                state = store.observeHead(scope, state, head);
                state = store.confirmSnapshotAck(scope, epoch, baseline);
            }
            if (!mayApply(state, epoch)) return status(state);
            long through = head.through();
            long prefix = Math.min(state.appliedThrough(), through);
            for (int page = 0; page < properties.pagesPerPoll() && prefix < through; page++) {
                var events = http.page(epoch, prefix, through, properties.pageSize());
                long next = events.getLast().sequence();
                state = store.append(scope, epoch, prefix, through, events);
                if (!mayApply(state, epoch) || state.appliedThrough() < next) return status(state);
                // Do not acknowledge a concurrent worker's newer cursor as though this PAGE proved
                // it.
                prefix = next;
            }
            if (prefix > state.acknowledgedThrough()) {
                http.acknowledge(epoch, prefix);
                if (state.recovering() && prefix == through) {
                    // Positive ACK of an older suffix cannot reopen beyond a newly witnessed head.
                    state = store.observeHead(scope, state, http.head());
                }
                state = store.confirmAck(scope, epoch, prefix);
            }
            return status(state);
        } catch (WireFailure failure) {
            return switch (failure.kind) {
                case PAGE_RANGE_UNAVAILABLE -> observeAfterMissingPage(state);
                case EPOCH_MISMATCH -> status(store.fence(scope, epoch, Fence.EPOCH_MISMATCH));
                case CONTRADICTION -> status(store.fence(scope, epoch, Fence.CONTRADICTION));
                default -> failed(failure, state);
            };
        }
    }

    private static boolean mayApply(State state, String epoch) {
        return epoch.equals(state.epoch())
                && (state.fence() == null
                        || (state.fence() == Fence.HISTORY_LOST
                                && state.recovering()
                                && state.pendingSnapshotAck() == null));
    }

    private Poll observeAfterMissingPage(State beforePage) {
        try {
            State current = store.observeHead(scope, beforePage, http.head());
            // Retention may have moved since the fixed HEAD. Only a verified HEAD proves the gap;
            // otherwise an exact still-needed range refused by this epoch contradicts that HEAD.
            if (current.appliedThrough() == beforePage.appliedThrough()
                    && current.fence() == beforePage.fence()
                    && mayApply(current, beforePage.epoch())) {
                return status(store.fence(scope, beforePage.epoch(), Fence.CONTRADICTION));
            }
            return status(current);
        } catch (WireFailure failure) {
            if (failure.kind == Failure.CONTRADICTION) {
                return status(store.fence(scope, beforePage.epoch(), Fence.CONTRADICTION));
            }
            return failed(failure, beforePage);
        }
    }

    private Snapshot readSnapshot(String epoch) {
        long started = System.nanoTime();
        var manifest = http.snapshot(epoch, null, 0);
        List<SnapshotEntry> entries = new ArrayList<>(manifest.total());
        entries.addAll(manifest.entries());
        int next = manifest.next();
        while (next < manifest.total()) {
            if (System.nanoTime() - started >= SNAPSHOT_BUDGET)
                throw new WireFailure(Failure.TIMEOUT);
            var page = http.snapshot(epoch, manifest.id(), next);
            if (page.cut() != manifest.cut()
                    || page.total() != manifest.total()
                    || !page.digest().equals(manifest.digest())) {
                throw new WireFailure(Failure.INVALID_RESPONSE);
            }
            entries.addAll(page.entries());
            next = page.next();
        }
        if (System.nanoTime() - started >= SNAPSHOT_BUDGET) throw new WireFailure(Failure.TIMEOUT);
        MessageDigest digest = sha256();
        for (String field :
                List.of(
                        scope.issuer(),
                        scope.recipient(),
                        epoch,
                        manifest.id().toString(),
                        Long.toString(manifest.cut()),
                        Integer.toString(manifest.total()))) {
            digestField(digest, field);
        }
        for (var entry : entries) {
            digestField(digest, entry.kind().name());
            digestField(digest, entry.scopeRef());
            digestField(digest, Long.toString(entry.authoritativeVersion()));
        }
        if (!HexFormat.of().formatHex(digest.digest()).equals(manifest.digest())) {
            throw new WireFailure(Failure.INVALID_RESPONSE);
        }
        return new Snapshot(
                manifest.id(), manifest.cut(), manifest.total(), manifest.digest(), entries);
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException unavailable) {
            throw new IllegalStateException(unavailable);
        }
    }

    private static void digestField(MessageDigest digest, String field) {
        byte[] bytes = field.getBytes(StandardCharsets.UTF_8);
        for (int shift = 24; shift >= 0; shift -= 8) digest.update((byte) (bytes.length >>> shift));
        digest.update(bytes);
    }

    private static Poll status(State state) {
        Outcome outcome =
                state.fence() != null
                        ? Outcome.FENCED
                        : state.caughtUp() && state.appliedThrough() >= state.through()
                                ? Outcome.READY
                                : Outcome.CATCHING_UP;
        return new Poll(outcome, state.fence(), Duration.ZERO);
    }

    private static Poll failed(WireFailure failure, State state) {
        Outcome outcome =
                switch (failure.kind) {
                    case AUTHENTICATION -> Outcome.AUTHENTICATION;
                    case RATE_LIMITED -> Outcome.RATE_LIMITED;
                    case TIMEOUT -> Outcome.TIMEOUT;
                    case UNAVAILABLE, SNAPSHOT_UNAVAILABLE -> Outcome.UNAVAILABLE;
                    default -> Outcome.INVALID_RESPONSE;
                };
        return new Poll(outcome, state.fence(), failure.retryAfter);
    }
}
