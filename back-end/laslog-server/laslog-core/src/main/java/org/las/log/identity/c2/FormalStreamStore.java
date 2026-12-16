package org.las.log.identity.c2;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;
import javax.sql.DataSource;
import org.las.log.identity.session.FormalSessionAuthority;
import org.las.log.identity.session.SessionTokenCustody;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The local authority for one independently verified v2 issuer/recipient/epoch. No network I/O
 * under its lock.
 */
@Repository
@ConditionalOnProperty(prefix = "laslog.sso.security-state", name = "enabled", havingValue = "true")
public class FormalStreamStore implements FormalSessionAuthority {
    public static final int MAX_PAGE_EVENTS = 200;
    public static final int MAX_SNAPSHOT_ENTRIES = 100_000;
    private static final Pattern EPOCH = Pattern.compile("[A-Za-z0-9._~-]{1,64}");
    private static final Pattern DIGEST = Pattern.compile("[0-9a-f]{64}");

    private final DataSource dataSource;
    private final JdbcClient jdbc;
    private final SessionTokenCustody custody;
    private final TransactionTemplate transaction;

    public FormalStreamStore(DataSource dataSource, SessionTokenCustody custody) {
        this.dataSource = dataSource;
        this.custody = custody;
        jdbc = JdbcClient.create(dataSource);
        transaction = new TransactionTemplate(new JdbcTransactionManager(dataSource));
        // An ACK-eligible return must be externally committed even if the caller has an outer
        // transaction.
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    public record Scope(String issuer, String recipient) {
        public Scope {
            identifier(issuer, 512);
            identifier(recipient, 100);
        }
    }

    public record Head(String epoch, long oldest, long through) {
        public Head {
            requireEpoch(epoch);
            if (oldest < 1 || through < 0 || through == Long.MAX_VALUE || oldest > through + 1) {
                throw new IllegalArgumentException("Invalid formal stream head");
            }
        }
    }

    public enum Kind {
        ACCOUNT_ALLOWED,
        ACCOUNT_DENIED,
        ACCOUNT_DELETED,
        PARTICIPATION_REVOKED,
        PARTICIPATION_ACTIVE;

        private String family() {
            return this == PARTICIPATION_REVOKED || this == PARTICIPATION_ACTIVE
                    ? "PARTICIPATION"
                    : "ACCOUNT";
        }

        private boolean terminal() {
            return this == ACCOUNT_DELETED || this == PARTICIPATION_REVOKED;
        }
    }

    public record Event(
            long sequence, String eventId, Kind kind, String scopeRef, long authoritativeVersion) {
        public Event {
            canonicalUuid(eventId);
            canonicalUuid(scopeRef);
            Objects.requireNonNull(kind);
            if (sequence <= 0
                    || sequence == Long.MAX_VALUE
                    || authoritativeVersion <= 0
                    || kind == Kind.PARTICIPATION_ACTIVE) {
                throw new IllegalArgumentException("Invalid formal stream event");
            }
        }
    }

    public record SnapshotEntry(Kind kind, String scopeRef, long authoritativeVersion) {
        public SnapshotEntry {
            Objects.requireNonNull(kind);
            canonicalUuid(scopeRef);
            if (authoritativeVersion <= 0)
                throw new IllegalArgumentException("Invalid snapshot fact version");
        }
    }

    public record Snapshot(
            UUID id, long cut, int total, String digest, List<SnapshotEntry> entries) {
        public Snapshot {
            Objects.requireNonNull(id);
            if (cut < 0
                    || cut == Long.MAX_VALUE
                    || total < 0
                    || total > MAX_SNAPSHOT_ENTRIES
                    || total != entries.size()
                    || !DIGEST.matcher(digest).matches()) {
                throw new IllegalArgumentException("Incomplete or invalid snapshot manifest");
            }
            entries = List.copyOf(entries);
        }
    }

    public record SnapshotAck(UUID id, long cut) {}

    public enum Fence {
        EPOCH_MISMATCH,
        HISTORY_LOST,
        HEAD_ROLLBACK,
        CONTRADICTION
    }

    public record State(
            Scope scope,
            String epoch,
            long appliedThrough,
            long oldest,
            long through,
            long acknowledgedThrough,
            Fence fence,
            boolean caughtUp,
            SnapshotAck pendingSnapshotAck,
            Long recoveryThrough,
            UUID admissionGeneration) {
        public boolean recovering() {
            return recoveryThrough != null;
        }
    }

    /** Idempotent explicit genesis. A configured epoch alone is not proof of catch-up. */
    public State initialize(Scope scope, String verifiedEpoch) {
        requireEpoch(verifiedEpoch);
        return transaction.execute(
                status -> {
                    jdbc.sql(
                                    """
                    INSERT INTO laslog.sso_access_epoch_barrier(issuer,generation,blocked)
                    VALUES (:issuer,gen_random_uuid(),true) ON CONFLICT (issuer) DO NOTHING
                    """)
                            .param("issuer", scope.issuer())
                            .update();
                    lockIssuer(scope);
                    scoped(
                                    """
                    INSERT INTO laslog.formal_streams(issuer,recipient,epoch) VALUES (:issuer,:recipient,:epoch)
                    ON CONFLICT (issuer,recipient) DO NOTHING
                    """,
                                    scope)
                            .param("epoch", verifiedEpoch)
                            .update();
                    var checkpoint = read(scope, Lock.WRITE);
                    return verifiedEpoch.equals(checkpoint.state().epoch())
                            ? checkpoint.state()
                            : setFence(checkpoint, Fence.EPOCH_MISMATCH);
                });
    }

    public State state(Scope scope) {
        return read(scope, Lock.NONE).state();
    }

    /**
     * Hold a shared scope lock through the caller's effect; publication requires the exclusive
     * lock.
     */
    public State lockScope(String issuer, String recipient) {
        requireTransaction();
        return read(new Scope(issuer, recipient), Lock.SHARE).state();
    }

    /**
     * BCL writes a durable no-match participation guard and ends matching logins in the caller's
     * transaction.
     */
    public State lockScopeForUpdate(String issuer, String recipient) {
        requireTransaction();
        return read(new Scope(issuer, recipient), Lock.WRITE).state();
    }

    @Override
    public FormalSessionAuthority.Checkpoint captureSessionScope(String issuer, String recipient) {
        var state = lockScope(issuer, recipient);
        return state.epoch() == null || !state.caughtUp() || state.fence() != null
                ? null
                : new FormalSessionAuthority.Checkpoint(
                        state.epoch(), state.appliedThrough(), state.admissionGeneration());
    }

    @Override
    public boolean sessionScopeActive(String issuer, String recipient, String epoch) {
        var state = lockScope(issuer, recipient);
        return epoch != null
                && epoch.equals(state.epoch())
                && state.fence() == null
                && state.caughtUp();
    }

    @Override
    public void lockSessionScopeForLogout(String issuer, String recipient) {
        lockScopeForUpdate(issuer, recipient);
    }

    /** The caller must keep the transaction open through establishment of the new local login. */
    @Override
    public boolean checkLogin(
            String issuer,
            String recipient,
            String epoch,
            String subject,
            String sid,
            long initiatedAppliedThrough,
            UUID admissionGeneration) {
        requireTransaction();
        var checkpoint = read(new Scope(issuer, recipient), Lock.SHARE);
        var current = checkpoint.state();
        if (epoch == null
                || !epoch.equals(current.epoch())
                || current.fence() != null
                || !current.caughtUp()
                || !current.admissionGeneration().equals(admissionGeneration)
                || initiatedAppliedThrough < 0
                || initiatedAppliedThrough > current.appliedThrough()
                || current.appliedThrough() != current.through()) return false;
        return !stream(
                        """
                SELECT EXISTS (
                    SELECT 1 FROM laslog.formal_stream_facts
                    WHERE stream_id=:id AND ((family='ACCOUNT' AND scope_ref=:subject
                        AND (kind<>'ACCOUNT_ALLOWED' OR invalidated_after>:initiated))
                        OR (family='PARTICIPATION' AND scope_ref=:sid))
                ) OR EXISTS (SELECT 1 FROM laslog.sso_deleted_principals WHERE issuer=:issuer AND subject=:subject)
                """,
                        checkpoint)
                .param("issuer", issuer)
                .param("subject", canonicalUuid(subject))
                .param("sid", canonicalUuid(sid))
                .param("initiated", initiatedAppliedThrough)
                .query(Boolean.class)
                .single();
    }

    /** A concurrent newer observation is not proof that an older in-flight response rolled back. */
    public State observeHead(Scope scope, State requestBasis, Head head) {
        Objects.requireNonNull(head);
        if (requestBasis != null && !scope.equals(requestBasis.scope())) {
            throw new IllegalArgumentException("Head request basis belongs to a different scope");
        }
        return transaction.execute(
                status -> {
                    var checkpoint = lockForMutation(scope);
                    var current = checkpoint.state();
                    if (current.epoch() == null || permanent(current.fence())) return current;
                    if (!current.epoch().equals(head.epoch()))
                        return setFence(checkpoint, Fence.EPOCH_MISMATCH);
                    var basis = requestBasis == null ? current : requestBasis;
                    if (head.through() < basis.through() || head.oldest() < basis.oldest()) {
                        return setFence(checkpoint, Fence.HEAD_ROLLBACK);
                    }
                    long oldest = Math.max(current.oldest(), head.oldest());
                    long through = Math.max(current.through(), head.through());
                    boolean lost = oldest > current.appliedThrough() + 1;
                    boolean caughtUp =
                            current.fence() == null
                                    && !lost
                                    && (current.caughtUp() || current.appliedThrough() == through);
                    Long target = current.recovering() && !lost ? through : null;
                    long floor =
                            current.fence() == null && !lost
                                    ? pruneReceipts(
                                            checkpoint, current.acknowledgedThrough(), oldest)
                                    : checkpoint.receiptFloor();
                    if (oldest == current.oldest()
                            && through == current.through()
                            && caughtUp == current.caughtUp()
                            && floor == checkpoint.receiptFloor()
                            && Objects.equals(target, current.recoveryThrough())
                            && (!lost || current.fence() != null)) return current;
                    if (lost && current.fence() == null) endScope(current.scope());
                    return stream(
                                    """
                    UPDATE laslog.formal_streams SET upstream_oldest=:oldest, upstream_through=:through,
                        fence=:fence, caught_up=:caughtUp, recovery_through=:target, receipt_floor=:floor,
                        admission_generation=CASE WHEN :lost AND fence IS NULL THEN gen_random_uuid() ELSE admission_generation END,
                        snapshot_id=CASE WHEN :lost THEN NULL ELSE snapshot_id END,
                        snapshot_cut=CASE WHEN :lost THEN NULL ELSE snapshot_cut END
                    WHERE stream_id=:id RETURNING *
                    """,
                                    checkpoint)
                            .param("oldest", oldest)
                            .param("through", through)
                            .param("floor", floor)
                            .param("fence", fenceName(lost ? Fence.HISTORY_LOST : current.fence()))
                            .param("caughtUp", caughtUp)
                            .param("target", target)
                            .param("lost", lost)
                            .query((rs, row) -> fromRow(scope, rs).state())
                            .single();
                });
    }

    /**
     * Apply exactly one verified PAGE; failure rolls back facts, domain effects and receipts as a
     * unit.
     */
    public State append(Scope scope, String epoch, long after, long through, List<Event> events) {
        requireEpoch(epoch);
        if (after < 0
                || through < after
                || through == Long.MAX_VALUE
                || events.size() > MAX_PAGE_EVENTS) {
            throw new IllegalArgumentException("Invalid formal page bounds");
        }
        return transaction.execute(
                status -> {
                    var checkpoint = lockForMutation(scope);
                    var current = checkpoint.state();
                    if (current.epoch() == null || permanent(current.fence())) return current;
                    if (!epoch.equals(current.epoch()))
                        return setFence(checkpoint, Fence.EPOCH_MISMATCH);
                    if ((current.fence() != null && !current.recovering())
                            || current.pendingSnapshotAck() != null
                            || after > current.appliedThrough()
                            || after < checkpoint.receiptFloor() - 1
                            || through > current.through()
                            || (events.isEmpty() && after < through)) return current;

                    long next = after;
                    for (var event : events) {
                        if (event.sequence() != ++next || next > through)
                            return setFence(checkpoint, Fence.CONTRADICTION);
                    }
                    if (events.isEmpty()) return current;
                    Object savepoint = status.createSavepoint();
                    MessageDigest digest = sha256();
                    for (var event : events) {
                        if (!applyEvent(checkpoint, event, digest))
                            return reject(checkpoint, status, savepoint);
                    }
                    status.releaseSavepoint(savepoint);

                    if (next <= current.appliedThrough()) return current;
                    return stream(
                                    """
                    UPDATE laslog.formal_streams SET applied_through=:through,
                        caught_up=caught_up OR (fence IS NULL AND :through=upstream_through)
                    WHERE stream_id=:id RETURNING *
                    """,
                                    checkpoint)
                            .param("through", next)
                            .query((rs, row) -> fromRow(scope, rs).state())
                            .single();
                });
    }

    public State fence(Scope scope, String localEpoch, Fence reason) {
        requireEpoch(localEpoch);
        Objects.requireNonNull(reason);
        return transaction.execute(
                status -> {
                    var checkpoint = lockForMutation(scope);
                    return localEpoch.equals(checkpoint.state().epoch())
                            ? setFence(checkpoint, reason)
                            : checkpoint.state();
                });
    }

    /**
     * Install a verified same-epoch baseline without admitting a login or claiming completion of
     * the suffix.
     */
    public State installSnapshot(
            Scope scope, State expectedFence, Head verifiedHead, Snapshot snapshot) {
        // The authenticated manifest is immutable; hash its bounded contents before acquiring
        // database locks.
        boolean digestMatches =
                snapshot.digest().equals(snapshotDigest(scope, verifiedHead.epoch(), snapshot));
        return transaction.execute(
                status -> {
                    var checkpoint = lockForMutation(scope);
                    var current = checkpoint.state();
                    if (!current.equals(expectedFence)
                            || current.fence() != Fence.HISTORY_LOST
                            || current.recovering()
                            || !verifiedHead.epoch().equals(current.epoch())) return current;
                    if (verifiedHead.oldest() < current.oldest()
                            || verifiedHead.through() < current.through()) {
                        return setFence(checkpoint, Fence.HEAD_ROLLBACK);
                    }
                    if (snapshot.cut() < current.appliedThrough()
                            || snapshot.cut() < verifiedHead.oldest() - 1
                            || snapshot.cut() > verifiedHead.through()) return current;
                    if (!digestMatches) {
                        return setFence(checkpoint, Fence.CONTRADICTION);
                    }

                    // The OP's compact ACCOUNT facts do not expire; omitting one is not permission
                    // to forget it.
                    var missingAccounts =
                            new HashSet<>(
                                    stream(
                                                    """
                    SELECT scope_ref FROM laslog.formal_stream_facts WHERE stream_id=:id AND family='ACCOUNT'
                    LIMIT :limit
                    """,
                                                    checkpoint)
                                            .param("limit", snapshot.total() + 1)
                                            .query(UUID.class)
                                            .list());
                    if (missingAccounts.size() > snapshot.total())
                        return setFence(checkpoint, Fence.CONTRADICTION);
                    var seen = new HashSet<FactKey>();
                    Object savepoint = status.createSavepoint();
                    for (var entry : snapshot.entries()) {
                        UUID subject = canonicalUuid(entry.scopeRef());
                        Kind kind = entry.kind();
                        if (!seen.add(new FactKey(kind.family(), subject))
                                || !applyFact(
                                        checkpoint,
                                        kind,
                                        subject,
                                        entry.authoritativeVersion(),
                                        snapshot.cut(),
                                        true)) {
                            return reject(checkpoint, status, savepoint);
                        }
                        if (kind.family().equals("ACCOUNT")) missingAccounts.remove(subject);
                    }
                    if (!missingAccounts.isEmpty()) return reject(checkpoint, status, savepoint);
                    status.releaseSavepoint(savepoint);

                    return stream(
                                    """
                    UPDATE laslog.formal_streams SET applied_through=:cut, upstream_oldest=:oldest,
                        upstream_through=:through, recovery_through=:through, snapshot_id=:snapshot, snapshot_cut=:cut,
                        receipt_floor=CASE WHEN :cut>applied_through THEN :cut+1 ELSE receipt_floor END
                    WHERE stream_id=:id RETURNING *
                    """,
                                    checkpoint)
                            .param("cut", snapshot.cut())
                            .param("oldest", verifiedHead.oldest())
                            .param("through", verifiedHead.through())
                            .param("snapshot", snapshot.id())
                            .query((rs, row) -> fromRow(scope, rs).state())
                            .single();
                });
    }

    /**
     * An authenticated stale/unavailable snapshot response never rewinds committed effects or opens
     * admission.
     */
    public State cancelSnapshot(Scope scope, String epoch, SnapshotAck snapshot) {
        return transaction.execute(
                status -> {
                    var checkpoint = lockForMutation(scope);
                    var current = checkpoint.state();
                    return snapshot != null
                                    && epoch.equals(current.epoch())
                                    && snapshot.equals(current.pendingSnapshotAck())
                            ? setFence(checkpoint, Fence.HISTORY_LOST)
                            : current;
                });
    }

    /** Call only after positive ACK of this exact snapshot id and cut. */
    public State confirmSnapshotAck(Scope scope, String epoch, SnapshotAck snapshot) {
        return transaction.execute(
                status -> {
                    var checkpoint = read(scope, Lock.WRITE);
                    var current = checkpoint.state();
                    if (snapshot == null
                            || !epoch.equals(current.epoch())
                            || !snapshot.equals(current.pendingSnapshotAck())) {
                        return current;
                    }
                    return recordAck(
                            checkpoint, snapshot.cut(), snapshot.cut() == current.through());
                });
    }

    /** Call only after a positive ordinary ACK, and never use it as snapshot ACK evidence. */
    public State confirmAck(Scope scope, String epoch, long through) {
        return transaction.execute(
                status -> {
                    var checkpoint = read(scope, Lock.WRITE);
                    var current = checkpoint.state();
                    if (!epoch.equals(current.epoch())
                            || through < current.acknowledgedThrough()
                            || through > current.appliedThrough()
                            || (current.fence() != null && !current.recovering())
                            || current.pendingSnapshotAck() != null) return current;
                    return recordAck(
                            checkpoint,
                            through,
                            current.recovering() && through == current.through());
                });
    }

    private State recordAck(Checkpoint checkpoint, long through, boolean reopen) {
        var current = checkpoint.state();
        long floor = pruneReceipts(checkpoint, through, current.oldest());
        return stream(
                        """
                UPDATE laslog.formal_streams SET acknowledged_through=:through, receipt_floor=:floor,
                    snapshot_id=NULL, snapshot_cut=NULL,
                    recovery_through=CASE WHEN :reopen THEN NULL ELSE recovery_through END,
                    fence=CASE WHEN :reopen THEN NULL ELSE fence END, caught_up=caught_up OR :reopen
                WHERE stream_id=:id RETURNING *
                """,
                        checkpoint)
                .param("through", through)
                .param("floor", floor)
                .param("reopen", reopen)
                .query((rs, row) -> fromRow(current.scope(), rs).state())
                .single();
    }

    private long pruneReceipts(Checkpoint checkpoint, long acknowledged, long oldest) {
        // Signed participation/terminal guards outlive receipts. Only the acknowledged prefix below
        // OP's floor can go.
        long eligible = Math.min(acknowledged + 1, oldest);
        if (eligible > 1) {
            stream(
                            """
                    DELETE FROM laslog.formal_stream_receipts WHERE stream_id=:id AND sequence IN (
                        SELECT sequence FROM laslog.formal_stream_receipts
                        WHERE stream_id=:id AND sequence<:eligible ORDER BY sequence LIMIT :limit
                    )
                    """,
                            checkpoint)
                    .param("eligible", eligible)
                    .param("limit", MAX_PAGE_EVENTS)
                    .update();
        }
        return Math.max(checkpoint.receiptFloor(), eligible);
    }

    private boolean applyEvent(Checkpoint checkpoint, Event event, MessageDigest digest) {
        byte[] identity = digest.digest(event.eventId().getBytes(StandardCharsets.UTF_8));
        digest.update(identity);
        digestField(digest, event.kind().name());
        digestField(digest, event.scopeRef());

        digestField(digest, Long.toString(event.authoritativeVersion()));
        byte[] fingerprint = digest.digest();
        if (event.sequence() <= checkpoint.state().appliedThrough()) {
            var prior =
                    stream(
                                    """
                    SELECT fingerprint FROM laslog.formal_stream_receipts WHERE stream_id=:id AND sequence=:sequence
                    """,
                                    checkpoint)
                            .param("sequence", event.sequence())
                            .query((rs, row) -> rs.getBytes(1))
                            .optional();
            return prior.isPresent() && MessageDigest.isEqual(prior.get(), fingerprint);
        }

        return stream(
                                        """
                INSERT INTO laslog.formal_stream_receipts(stream_id,sequence,event_identity,fingerprint)
                VALUES (:id,:sequence,:identity,:fingerprint) ON CONFLICT DO NOTHING
                """,
                                        checkpoint)
                                .param("sequence", event.sequence())
                                .param("identity", identity)
                                .param("fingerprint", fingerprint)
                                .update()
                        == 1
                && applyFact(
                        checkpoint,
                        event.kind(),
                        canonicalUuid(event.scopeRef()),
                        event.authoritativeVersion(),
                        event.sequence(),
                        false);
    }

    private boolean applyFact(
            Checkpoint checkpoint,
            Kind kind,
            UUID subject,
            long version,
            long sequence,
            boolean snapshot) {
        var prior =
                stream(
                                """
                SELECT kind,authoritative_version FROM laslog.formal_stream_facts
                WHERE stream_id=:id AND family=:family AND scope_ref=:subject
                """,
                                checkpoint)
                        .param("family", kind.family())
                        .param("subject", subject)
                        .query((rs, row) -> new Fact(Kind.valueOf(rs.getString(1)), rs.getLong(2)))
                        .optional()
                        .orElse(null);
        if (prior != null) {
            if (snapshot && prior.kind() == kind && prior.version() == version) return true;
            if (prior.version() >= version || prior.kind().terminal()) return false;
        }
        if (kind == Kind.PARTICIPATION_ACTIVE)
            return true; // Never restore a login or write an allow guard for a SID.
        var current = checkpoint.state();
        if (kind == Kind.PARTICIPATION_REVOKED) {
            custody.endFormalSessions(
                    current.scope().issuer(),
                    current.scope().recipient(),
                    null,
                    subject.toString());
        } else if (!jdbc.sql(
                        "SELECT laslog.apply_formal_account_effect(:issuer,:epoch,:subject,:kind,:version)")
                .param("issuer", current.scope().issuer())
                .param("epoch", current.epoch())
                .param("subject", subject)
                .param("kind", kind.name())
                .param("version", version)
                .query(Boolean.class)
                .single()) {
            return false;
        }
        if (kind == Kind.ACCOUNT_DENIED || kind == Kind.ACCOUNT_DELETED) {
            // A newer observation may already own the current domain state. It cannot revive this
            // scope's older logins.
            custody.endFormalSessions(
                    current.scope().issuer(),
                    current.scope().recipient(),
                    subject.toString(),
                    null);
        }

        stream(
                        """
                INSERT INTO laslog.formal_stream_facts(stream_id,family,scope_ref,kind,authoritative_version,invalidated_after)
                VALUES (:id,:family,:subject,:kind,:version,:invalidated)
                ON CONFLICT (stream_id,family,scope_ref) DO UPDATE
                SET kind=excluded.kind,authoritative_version=excluded.authoritative_version,
                    invalidated_after=greatest(laslog.formal_stream_facts.invalidated_after, excluded.invalidated_after)
                """,
                        checkpoint)
                .param("family", kind.family())
                .param("subject", subject)
                .param("kind", kind.name())
                .param("version", version)
                .param(
                        "invalidated",
                        kind == Kind.ACCOUNT_DENIED || kind == Kind.ACCOUNT_DELETED ? sequence : 0)
                .update();
        return true;
    }

    private State reject(Checkpoint checkpoint, TransactionStatus status, Object savepoint) {
        status.rollbackToSavepoint(savepoint);
        status.releaseSavepoint(savepoint);
        return setFence(checkpoint, Fence.CONTRADICTION);
    }

    private State setFence(Checkpoint checkpoint, Fence reason) {
        var current = checkpoint.state();
        if (current.epoch() == null
                || permanent(current.fence())
                || (current.fence() == reason && !current.recovering())) return current;
        if (current.fence() == null) endScope(current.scope());
        return stream(
                        """
                UPDATE laslog.formal_streams SET fence=:reason, caught_up=false,
                    snapshot_id=NULL, snapshot_cut=NULL, recovery_through=NULL,
                    admission_generation=CASE WHEN fence IS NULL THEN gen_random_uuid() ELSE admission_generation END
                WHERE stream_id=:id RETURNING *
                """,
                        checkpoint)
                .param("reason", reason.name())
                .query((rs, row) -> fromRow(current.scope(), rs).state())
                .single();
    }

    private void endScope(Scope scope) {
        custody.endFormalSessions(scope.issuer(), scope.recipient(), null, null);
    }

    private Checkpoint lockForMutation(Scope scope) {
        // If provisioning is concurrent, do not use a newly visible stream without its issuer lock.
        return lockIssuer(scope) ? read(scope, Lock.WRITE) : unseen(scope);
    }

    private boolean lockIssuer(Scope scope) {
        // Existing eligibility consumers lock issuer -> observation -> formal scope -> local
        // effects.
        // V84 can invalidate an observation only while holding this same issuer lock.
        return jdbc.sql(
                        "SELECT issuer FROM laslog.sso_access_epoch_barrier WHERE issuer=:issuer FOR UPDATE")
                .param("issuer", scope.issuer())
                .query(String.class)
                .optional()
                .isPresent();
    }

    private enum Lock {
        NONE(""),
        SHARE(" FOR SHARE"),
        WRITE(" FOR UPDATE");

        private final String clause;

        Lock(String clause) {
            this.clause = clause;
        }
    }

    private Checkpoint read(Scope scope, Lock lock) {
        String sql =
                "SELECT * FROM laslog.formal_streams WHERE issuer=:issuer AND recipient=:recipient";
        return scoped(sql + lock.clause, scope)
                .query((rs, row) -> fromRow(scope, rs))
                .optional()
                .orElseGet(() -> unseen(scope));
    }

    private static Checkpoint unseen(Scope scope) {
        return new Checkpoint(
                0, new State(scope, null, 0, 1, 0, 0, null, false, null, null, null), 1);
    }

    private static Checkpoint fromRow(Scope scope, ResultSet row) throws SQLException {
        var fence = row.getString("fence");
        var snapshot = row.getObject("snapshot_id", UUID.class);
        return new Checkpoint(
                row.getLong("stream_id"),
                new State(
                        scope,
                        row.getString("epoch"),
                        row.getLong("applied_through"),
                        row.getLong("upstream_oldest"),
                        row.getLong("upstream_through"),
                        row.getLong("acknowledged_through"),
                        fence == null ? null : Fence.valueOf(fence),
                        row.getBoolean("caught_up"),
                        snapshot == null
                                ? null
                                : new SnapshotAck(snapshot, row.getLong("snapshot_cut")),
                        row.getObject("recovery_through", Long.class),
                        row.getObject("admission_generation", UUID.class)),
                row.getLong("receipt_floor"));
    }

    private JdbcClient.StatementSpec scoped(String sql, Scope scope) {
        return jdbc.sql(sql).param("issuer", scope.issuer()).param("recipient", scope.recipient());
    }

    private JdbcClient.StatementSpec stream(String sql, Checkpoint checkpoint) {
        return jdbc.sql(sql).param("id", checkpoint.id());
    }

    private void requireTransaction() {
        if (!TransactionSynchronizationManager.isActualTransactionActive()
                || !TransactionSynchronizationManager.hasResource(dataSource)) {
            throw new IllegalStateException(
                    "The formal scope lock must cover the caller's database effect");
        }
    }

    private static boolean permanent(Fence fence) {
        return fence != null && fence != Fence.HISTORY_LOST;
    }

    private static String fenceName(Fence fence) {
        return fence == null ? null : fence.name();
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String snapshotDigest(Scope scope, String epoch, Snapshot snapshot) {
        var digest = sha256();
        for (String field :
                List.of(
                        scope.issuer(),
                        scope.recipient(),
                        epoch,
                        snapshot.id().toString(),
                        Long.toString(snapshot.cut()),
                        Integer.toString(snapshot.total()))) digestField(digest, field);
        for (var entry : snapshot.entries()) {
            digestField(digest, entry.kind().name());
            digestField(digest, entry.scopeRef());
            digestField(digest, Long.toString(entry.authoritativeVersion()));
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    private static void digestField(MessageDigest digest, String field) {
        byte[] bytes = field.getBytes(StandardCharsets.UTF_8);
        for (int shift = 24; shift >= 0; shift -= Byte.SIZE)
            digest.update((byte) (bytes.length >>> shift));
        digest.update(bytes);
    }

    private static void requireEpoch(String epoch) {
        if (epoch == null || !EPOCH.matcher(epoch).matches())
            throw new IllegalArgumentException("Invalid formal stream epoch");
    }

    private static UUID canonicalUuid(String value) {
        UUID parsed = UUID.fromString(value);
        if (!parsed.toString().equals(value))
            throw new IllegalArgumentException("Noncanonical formal stream reference");
        return parsed;
    }

    private static void identifier(String value, int maxLength) {
        if (value == null
                || value.length() > maxLength
                || value.isBlank()
                || value.codePoints()
                        .anyMatch(
                                ch ->
                                        Character.isISOControl(ch)
                                                || ch >= Character.MIN_SURROGATE
                                                        && ch <= Character.MAX_SURROGATE)) {
            throw new IllegalArgumentException("Invalid formal stream identifier");
        }
    }

    private record Checkpoint(long id, State state, long receiptFloor) {}

    private record Fact(Kind kind, long version) {}

    private record FactKey(String family, UUID subject) {}
}
