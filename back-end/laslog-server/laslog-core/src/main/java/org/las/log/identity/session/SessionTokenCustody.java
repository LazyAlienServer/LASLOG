package org.las.log.identity.session;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Supplier;
import org.las.log.identity.session.infrastructure.persistence.SessionCustodyMapper;
import org.las.log.identity.session.infrastructure.persistence.SessionCustodyMapper.ClientRow;
import org.las.log.identity.session.infrastructure.persistence.SessionCustodyMapper.LogoutScope;
import org.las.log.identity.session.infrastructure.persistence.SessionCustodyMapper.RefreshRow;
import org.las.log.identity.session.infrastructure.persistence.SessionCustodyMapper.SessionRow;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Internal restricted-login/token custody. No authentication, external refresh call, HTTP routes or
 * remote worker.
 */
public final class SessionTokenCustody {
    private static final Duration ACTIVITY_WRITE_INTERVAL = Duration.ofMinutes(5);
    private final SessionCustodyMapper mapper;
    private final TokenSnapshotCipher cipher;
    private final TransactionTemplate transactions;
    private final TransactionTemplate participating;
    private final org.las.log.time.TimeAuthority timeAuthority;
    private final InitialLoginFence initialFence;
    private final Supplier<? extends FormalSessionAuthority> formalStore;
    private final UUID generation = UUID.randomUUID();
    private final Set<UUID> invalidated = ConcurrentHashMap.newKeySet();
    private final Map<UUID, EncryptedTokenSnapshot> uncommittedRefreshResults =
            new ConcurrentHashMap<>();
    private final Map<UUID, InitialRecovery> uncommittedInitialResults = new ConcurrentHashMap<>();
    private final Map<LogoutScope, Instant> invalidatedScopes = new ConcurrentHashMap<>();
    private volatile boolean started;

    public SessionTokenCustody(
            SessionCustodyMapper mapper,
            TokenSnapshotCipher cipher,
            PlatformTransactionManager transactionManager,
            org.las.log.time.TimeAuthority clock) {
        this(mapper, cipher, transactionManager, clock, null);
    }

    public SessionTokenCustody(
            SessionCustodyMapper mapper,
            TokenSnapshotCipher cipher,
            PlatformTransactionManager transactionManager,
            org.las.log.time.TimeAuthority clock,
            InitialLoginFence initialFence) {
        this(mapper, cipher, transactionManager, clock, initialFence, () -> null);
    }

    public SessionTokenCustody(
            SessionCustodyMapper mapper,
            TokenSnapshotCipher cipher,
            PlatformTransactionManager transactionManager,
            org.las.log.time.TimeAuthority clock,
            InitialLoginFence initialFence,
            Supplier<? extends FormalSessionAuthority> formalStore) {
        this.mapper = mapper;
        this.cipher = cipher;
        this.transactions = new TransactionTemplate(transactionManager);
        // Custody acceptance must be committed before returning, independent of any caller
        // transaction.
        this.transactions.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.participating = new TransactionTemplate(transactionManager);
        this.timeAuthority = java.util.Objects.requireNonNull(clock);
        this.initialFence = initialFence;
        this.formalStore = formalStore;
    }

    public synchronized void start() {
        if (started) throw new SecurityStateException();
        safely(
                () ->
                        transactions.execute(
                                status -> {
                                    if (mapper.lockMarker() == null)
                                        throw new SecurityStateException();
                                    for (var session : mapper.lockActiveSessions())
                                        finish(session, now());
                                    requireOne(mapper.setGeneration(generation));
                                    return null;
                                }));
        started = true;
    }

    /** Storage-level login for unregistered callers, never a browser authentication path. */
    public LocalLoginHandle establish(
            String httpSessionId,
            String issuer,
            UUID subject,
            String sid,
            Instant idleExpiresAt,
            Instant absoluteExpiresAt) {
        if (initialFence != null)
            throw new SecurityStateException(); // fenced runtime must accept the verified
        // initial-client path
        String digest = digest(httpSessionId);
        validateIdentity(issuer, subject, sid);
        return currentTransaction(
                () -> {
                    Instant time = now();
                    Instant idle = precision(idleExpiresAt);
                    Instant absolute = precision(absoluteExpiresAt);
                    if (!time.isBefore(idle) || idle.isAfter(absolute))
                        throw new SecurityStateException();
                    timeAuthority.before(idle);
                    var session =
                            new SessionRow(
                                    UUID.randomUUID(),
                                    generation,
                                    issuer,
                                    subject,
                                    sid,
                                    digest,
                                    time,
                                    idle,
                                    absolute,
                                    "ACTIVE",
                                    null);
                    requireOne(mapper.insertSession(session));
                    return new LocalLoginHandle(session.loginId(), generation, digest);
                });
    }

    /**
     * Stage a received initial result before DB access; login/client acceptance commits atomically.
     */
    public LocalLoginHandle establishInitial(
            String httpSessionId,
            String issuer,
            UUID subject,
            String sid,
            Instant idleExpiresAt,
            Instant absoluteExpiresAt,
            String registrationId,
            TokenSnapshot snapshot) {
        return establishInitial(
                httpSessionId,
                issuer,
                subject,
                sid,
                idleExpiresAt,
                absoluteExpiresAt,
                registrationId,
                null,
                snapshot);
    }

    public LocalLoginHandle establishInitial(
            String httpSessionId,
            String issuer,
            UUID subject,
            String sid,
            Instant idleExpiresAt,
            Instant absoluteExpiresAt,
            String registrationId,
            String clientId,
            TokenSnapshot snapshot) {
        return establishInitial(
                httpSessionId,
                issuer,
                subject,
                sid,
                idleExpiresAt,
                absoluteExpiresAt,
                registrationId,
                clientId,
                snapshot,
                null);
    }

    public LocalLoginHandle establishInitial(
            String httpSessionId,
            String issuer,
            UUID subject,
            String sid,
            Instant idleExpiresAt,
            Instant absoluteExpiresAt,
            String registrationId,
            String clientId,
            TokenSnapshot snapshot,
            InitialLoginFence.Checkpoint checkpoint) {
        return establishInitial(
                httpSessionId,
                issuer,
                subject,
                sid,
                idleExpiresAt,
                absoluteExpiresAt,
                registrationId,
                clientId,
                snapshot,
                checkpoint,
                false);
    }

    public LocalLoginHandle establishInitial(
            String httpSessionId,
            String issuer,
            UUID subject,
            String sid,
            Instant idleExpiresAt,
            Instant absoluteExpiresAt,
            String registrationId,
            String clientId,
            TokenSnapshot snapshot,
            InitialLoginFence.Checkpoint checkpoint,
            boolean persistent) {
        Instant issuedAt = now();
        validateIdentity(issuer, subject, sid);
        validateRegistration(registrationId);
        if (clientId != null && (clientId.isBlank() || clientId.length() > 512))
            throw new SecurityStateException();
        if (!started) throw new SecurityStateException();
        Instant idle = precision(idleExpiresAt);
        Instant absolute = precision(absoluteExpiresAt);
        if (!issuedAt.isBefore(idle) || idle.isAfter(absolute)) throw new SecurityStateException();
        var session =
                new SessionRow(
                        UUID.randomUUID(),
                        generation,
                        issuer,
                        subject,
                        sid,
                        digest(httpSessionId),
                        issuedAt,
                        idle,
                        absolute,
                        "ACTIVE",
                        null,
                        registrationId,
                        clientId,
                        persistent);
        var encrypted = cipher.encrypt(generation, session.loginId(), registrationId, snapshot);
        var recovery = new InitialRecovery(session.loginId(), registrationId, encrypted, session);
        UUID sourceId = UUID.randomUUID();
        uncommittedInitialResults.put(sourceId, recovery);
        try {
            Supplier<LocalLoginHandle> acceptance =
                    () ->
                            participating.execute(
                                    status -> {
                                        var marker = mapper.shareMarker();
                                        if (marker == null
                                                || !generation.equals(marker.generation()))
                                            throw new SecurityStateException();
                                        if (scopeRefused(
                                                new LogoutScope(issuer, registrationId, sid)))
                                            throw new SecurityStateException();
                                        // Deadlines can expire while waiting for the
                                        // current-generation marker.
                                        timeAuthority.before(idle);
                                        requireOne(mapper.insertSession(session));
                                        requireOne(
                                                mapper.insertClient(
                                                        new ClientRow(
                                                                session.loginId(),
                                                                registrationId,
                                                                generation,
                                                                encrypted.keyId(),
                                                                encrypted.nonce(),
                                                                encrypted.ciphertext(),
                                                                0)));
                                        return new LocalLoginHandle(
                                                session.loginId(),
                                                generation,
                                                session.httpSessionDigest());
                                    });
            var handle =
                    initialFence == null
                            ? currentTransaction(acceptance)
                            : initialFence.accept(checkpoint, issuer, subject, acceptance);
            uncommittedInitialResults.remove(sourceId, recovery);
            return handle;
        } catch (RuntimeException exception) {
            invalidated.add(session.loginId());
            throw new SecurityStateException();
        }
    }

    public record IndependentCheckpoint(
            String epoch,
            long appliedThrough,
            UUID admissionGeneration,
            InitialLoginFence.Checkpoint eligibility)
            implements java.io.Serializable {}

    public record IndependentLogin(
            UUID id,
            UUID browserBinding,
            UUID browserGeneration,
            String issuer,
            UUID subject,
            String recipient,
            String sid,
            String epoch,
            Instant issuedAt,
            Instant idleExpiresAt,
            Instant absoluteExpiresAt) {}

    /** A signed callback cannot establish the issuer epoch or open a previously fenced scope. */
    public IndependentCheckpoint captureIndependentLogin(String issuer, String recipient) {
        var eligibility = initialFence == null ? null : initialFence.capture(issuer);
        return transactions.execute(
                status -> {
                    var scope = formal().captureSessionScope(issuer, recipient);
                    if (scope == null) throw new SecurityStateException();
                    return new IndependentCheckpoint(
                            scope.epoch(),
                            scope.appliedThrough(),
                            scope.admissionGeneration(),
                            eligibility);
                });
    }

    /**
     * Committed login acceptance without an authorized client. No callback input can change its
     * scope.
     */
    public Optional<LocalLoginHandle> establishIndependent(
            IndependentLogin login,
            String httpSessionId,
            String registration,
            boolean persistent,
            IndependentCheckpoint checkpoint,
            BooleanSupplier stillValid) {
        validateIdentity(login.issuer(), login.subject(), login.sid());
        validateRegistration(registration);
        if (checkpoint == null || !checkpoint.epoch().equals(login.epoch()))
            return Optional.empty();
        var row =
                new SessionRow(
                        login.id(),
                        generation,
                        login.issuer(),
                        login.subject(),
                        login.sid(),
                        digest(httpSessionId),
                        precision(login.issuedAt()),
                        precision(login.idleExpiresAt()),
                        precision(login.absoluteExpiresAt()),
                        "ACTIVE",
                        null,
                        registration,
                        login.recipient(),
                        persistent,
                        login.epoch(),
                        login.browserBinding(),
                        login.browserGeneration());
        // When onboarding is enabled the issuer/subject fence owns the transaction. Take its
        // locks before the formal scope and keep them through insertion, never over OP I/O.
        if (initialFence != null) {
            return initialFence.accept(
                    checkpoint.eligibility(),
                    row.issuer(),
                    row.subject(),
                    () -> acceptIndependent(row, checkpoint, stillValid));
        }
        return transactions.execute(status -> acceptIndependent(row, checkpoint, stillValid));
    }

    private Optional<LocalLoginHandle> acceptIndependent(
            SessionRow row, IndependentCheckpoint checkpoint, BooleanSupplier stillValid) {
        if (!formal().checkLogin(
                        row.issuer(),
                        row.ssoClientId(),
                        row.securityEpoch(),
                        row.subject().toString(),
                        row.ssoSid(),
                        checkpoint.appliedThrough(),
                        checkpoint.admissionGeneration())) return Optional.empty();
        lockIndependentSid(row.issuer(), row.ssoClientId(), row.ssoSid());
        requireMarker();
        if (mapper.independentSidRevoked(row.issuer(), row.ssoClientId(), row.ssoSid(), now())
                || mapper.hasIndependentBinding(row.browserBinding())
                || mapper.hasParticipation(
                        row.issuer(), row.ssoClientId(), row.securityEpoch(), row.ssoSid())
                || !stillValid.getAsBoolean()) return Optional.empty();
        timeAuthority.before(row.idleExpiresAt());
        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public void beforeCommit(boolean readOnly) {
                        if (!stillValid.getAsBoolean()) throw new SecurityStateException();
                    }
                });
        requireOne(mapper.insertSession(row));
        var identity =
                new LocalLoginHandle.IndependentScope(
                        row.issuer(), row.ssoClientId(), row.ssoSid(), row.securityEpoch());
        return Optional.of(
                new LocalLoginHandle(row.loginId(), generation, row.httpSessionDigest(), identity));
    }

    public boolean permitsIndependent(LocalLoginHandle handle) {
        return independentEffect(participating, handle, ignored -> Boolean.TRUE) != null;
    }

    public boolean whileIndependentActive(LocalLoginHandle handle, BooleanSupplier work) {
        return independentEffect(
                        participating, handle, ignored -> work.getAsBoolean() ? Boolean.TRUE : null)
                != null;
    }

    /**
     * Browser authentication owns its transaction: never publish an outer transaction's uncommitted
     * deadline.
     */
    public Instant admitBrowser(
            LocalLoginHandle handle,
            UUID browserBinding,
            UUID browserGeneration,
            Duration idleLifetime) {
        return independentEffect(
                transactions,
                handle,
                row -> {
                    if (!browserBinding.equals(row.browserBinding())
                            || !browserGeneration.equals(row.browserGeneration())) return null;
                    Instant idle = row.idleExpiresAt(), absolute = row.absoluteExpiresAt();
                    if (idle.equals(absolute)) return idle;
                    Instant next = now().plus(idleLifetime);
                    if (next.isBefore(idle.plus(ACTIVITY_WRITE_INTERVAL))) return idle;
                    if (next.isAfter(absolute)) next = absolute;
                    return mapper.renewIndependentSession(row.loginId(), next);
                });
    }

    private <T> T independentEffect(
            TransactionTemplate transaction,
            LocalLoginHandle handle,
            Function<SessionRow, T> work) {
        return transaction.execute(
                status -> {
                    if (!independentScopeActive(handle)) return null;
                    requireMarker();
                    var row = active(handle);
                    if (row == null) return null;
                    T result = work.apply(row);
                    if (result != null) {
                        Instant atEffect = now();
                        // active() also pins both original deadlines through the owning
                        // transaction's final commit.
                        if (atEffect.isBefore(row.idleExpiresAt())
                                && atEffect.isBefore(row.absoluteExpiresAt())
                                && !invalidated.contains(row.loginId())) return result;
                    }
                    status.setRollbackOnly();
                    return null;
                });
    }

    /** Caller owns the formal scope lock; join its transaction without advancing a checkpoint. */
    public void endFormalSessions(String issuer, String recipient, String subject, String sid) {
        if (!TransactionSynchronizationManager.isActualTransactionActive())
            throw new SecurityStateException();
        requireMarker();
        for (var row :
                mapper.lockFormalSessions(
                        issuer,
                        recipient,
                        subject == null ? null : UUID.fromString(subject),
                        sid)) {
            finish(row, now());
        }
    }

    public LogoutReplayCustody.State receiveIndependentLogout(
            LogoutReplayCustody replay,
            String issuer,
            String recipient,
            String sid,
            String jwtId,
            String digest,
            Instant replayUntil,
            Duration guardLifetime) {
        validateIdentity(issuer, new UUID(0, 0), sid);
        if (sid == null) throw new SecurityStateException();
        return transactions.execute(
                status -> {
                    formal().lockSessionScopeForLogout(issuer, recipient);
                    lockIndependentSid(issuer, recipient, sid);
                    return replay.processIndependent(
                            issuer,
                            recipient,
                            jwtId,
                            digest,
                            replayUntil,
                            () -> {
                                requireOne(
                                        mapper.revokeIndependentSid(
                                                issuer, recipient, sid, now().plus(guardLifetime)));
                                endFormalSessions(issuer, recipient, null, sid);
                            });
                });
    }

    private void lockIndependentSid(String issuer, String recipient, String sid) {
        // Same exact-participation lock even when the formal scope has no row yet.
        if (!mapper.lockIndependentSid(issuer, recipient, sid)) throw new SecurityStateException();
    }

    private FormalSessionAuthority formal() {
        var store = formalStore.get();
        if (store == null) throw new SecurityStateException();
        return store;
    }

    private boolean independentScopeActive(LocalLoginHandle handle) {
        if (handle == null
                || handle.independent() == null
                || !generation.equals(handle.processGeneration())) return false;
        var login = handle.independent();
        return formal().sessionScopeActive(login.issuer(), login.recipient(), login.epoch());
    }

    public Optional<LocalLoginHandle> rotate(LocalLoginHandle handle, String newHttpSessionId) {
        String digest = digest(newHttpSessionId);
        return loginTransaction(
                handle,
                () -> {
                    var session = active(handle);
                    if (session == null) return Optional.empty();
                    requireOne(mapper.rotateSession(session.loginId(), digest));
                    return Optional.of(
                            new LocalLoginHandle(
                                    session.loginId(), generation, digest, handle.independent()));
                });
    }

    /** Adapter gate: check owner and existing deadlines before advancing only the idle deadline. */
    public boolean touch(
            LocalLoginHandle handle,
            String issuer,
            UUID subject,
            String sid,
            Duration idleLifetime) {
        validateIdentity(issuer, subject, sid);
        if (idleLifetime == null || idleLifetime.isNegative() || idleLifetime.isZero())
            throw new SecurityStateException();
        return currentTransaction(
                () -> {
                    var session = active(handle);
                    if (session == null) return false;
                    if (!session.issuer().equals(issuer)
                            || !session.subject().equals(subject)
                            || !java.util.Objects.equals(session.ssoSid(), sid))
                        throw new SecurityStateException();
                    Instant deadline = precision(now().plus(idleLifetime));
                    if (deadline.isAfter(session.absoluteExpiresAt()))
                        deadline = session.absoluteExpiresAt();
                    if (deadline.isAfter(session.idleExpiresAt()))
                        requireOne(mapper.touchSession(handle.loginId(), deadline));
                    return !invalidated.contains(handle.loginId());
                });
    }

    public boolean owns(LocalLoginHandle handle, String httpSessionId) {
        return handle != null
                && generation.equals(handle.processGeneration())
                && handle.httpSessionDigest().equals(digest(httpSessionId));
    }

    /**
     * Worker inspection does not touch idle lifetime and never turns an outage into session end.
     */
    public boolean isActive(LocalLoginHandle handle) {
        return handle != null && handle.independent() != null
                ? permitsIndependent(handle)
                : currentTransaction(() -> active(handle) != null);
    }

    /** Compose browser-bound security metadata in the same marker→sid→login transaction. */
    <T> T withActiveLogin(
            LocalLoginHandle handle, java.util.function.Function<SessionRow, T> operation) {
        return loginTransaction(
                handle,
                () -> {
                    var session = active(handle);
                    if (session == null) throw new SecurityStateException();
                    T result = operation.apply(session);
                    if (invalidated.contains(handle.loginId())
                            || !now().isBefore(session.idleExpiresAt())
                            || !now().isBefore(session.absoluteExpiresAt()))
                        throw new SecurityStateException();
                    return result;
                });
    }

    /**
     * Capture the initiating login from a persisted operation, never a caller-supplied login ID.
     * This non-locking lookup grants nothing. Pin the relevant SSO observation before withCurrent.
     */
    public InitiatingLogin initiatingLogin(UUID loginId, String issuer, UUID subject) {
        var row = mapper.managementOwnerSnapshot(loginId);
        if (row == null || !row.issuer().equals(issuer) || !row.subject().equals(subject))
            return null;
        return new InitiatingLogin(
                new LocalLoginHandle(
                        row.loginId(), row.processGeneration(), row.httpSessionDigest()));
    }

    /** Only the identity owner can construct this check or access the browser binding. */
    public final class InitiatingLogin {
        private final LocalLoginHandle handle;

        private InitiatingLogin(LocalLoginHandle handle) {
            this.handle = handle;
        }

        public <T> T withCurrent(Function<LoginFacts, T> work) {
            return withCurrentLogin(handle, work);
        }
    }

    /** Protected business composition joins the caller's pinned SSO/domain transaction. */
    public <T> T withCurrentLogin(LocalLoginHandle handle, Function<LoginFacts, T> operation) {
        return withCurrentLogin(handle, null, operation);
    }

    /** Joins the same transaction, allowing a distinct denial only for proven login expiry. */
    public <T> T withCurrentLogin(
            LocalLoginHandle handle,
            Supplier<? extends RuntimeException> expired,
            Function<LoginFacts, T> operation) {
        if (!started) throw new SecurityStateException();
        return participating.execute(
                status -> {
                    if (handle != null
                            && handle.independent() != null
                            && !independentScopeActive(handle)) throw new SecurityStateException();
                    requireMarker();
                    var login = active(handle, expired);
                    if (login == null) throw new SecurityStateException();
                    T result = operation.apply(login);
                    if (invalidated.contains(handle.loginId())) throw new SecurityStateException();
                    if (!now().isBefore(login.idleExpiresAt())
                            || !now().isBefore(login.absoluteExpiresAt())) {
                        if (expired != null && invalidated.add(login.loginId()))
                            throw expired.get();
                        throw new SecurityStateException();
                    }
                    return result;
                });
    }

    /** Own-management uses the existing ordered login locks in a local transaction. */
    <T> T withCurrentManagedSessions(
            LocalLoginHandle caller,
            Supplier<UUID> target,
            java.util.function.BiFunction<SessionRow, SessionRow, T> work) {
        return participating.execute(status -> withManagedSessions(caller, target.get(), work));
    }

    /**
     * Own-management composition: the caller's SSO transaction owns commit; no nested REQUIRES_NEW.
     */
    private <T> T withManagedSessions(
            LocalLoginHandle caller,
            UUID targetId,
            java.util.function.BiFunction<SessionRow, SessionRow, T> operation) {
        if (!started
                || !org.springframework.transaction.support.TransactionSynchronizationManager
                        .isActualTransactionActive()) throw new SecurityStateException();
        if (caller.independent() != null && !independentScopeActive(caller))
            throw new SecurityStateException();
        requireMarker();
        var initial = mapper.managementOwnerSnapshot(caller.loginId());
        if (initial == null) throw new SecurityStateException();
        if (!mapper.lockManagementSubject(initial.issuer(), initial.subject()))
            throw new SecurityStateException();
        var ids = new java.util.TreeSet<UUID>();
        ids.add(caller.loginId());
        if (targetId != null) ids.add(targetId);
        var scopes = new java.util.TreeMap<String, LogoutScope>();
        for (UUID id : ids) {
            var scope = mapper.findLogoutScope(id);
            if (scope != null)
                scopes.put(
                        scope.issuer() + "\n" + scope.registrationId() + "\n" + scope.sid(), scope);
        }
        var refused = new java.util.HashSet<LogoutScope>();
        for (var scope : scopes.values()) if (scopeRefused(scope)) refused.add(scope);
        var rows = new java.util.HashMap<UUID, SessionRow>();
        for (UUID id : ids) {
            var row = mapper.lockSession(id);
            if (row != null) rows.put(id, row);
        }
        var current = rows.get(caller.loginId());
        if (!matches(current, caller)
                || !"ACTIVE".equals(current.state())
                || invalidated.contains(caller.loginId())
                || refused.contains(mapper.findLogoutScope(caller.loginId())))
            throw new SecurityStateException();
        timeAuthority.before(current.idleExpiresAt());
        timeAuthority.before(current.absoluteExpiresAt());
        var target = targetId == null ? null : rows.get(targetId);
        if (target != null
                && (!target.issuer().equals(current.issuer())
                        || !target.subject().equals(current.subject())
                        || !target.processGeneration().equals(generation))) target = null;
        T result = operation.apply(current, target);
        if (!now().isBefore(current.idleExpiresAt())
                || !now().isBefore(current.absoluteExpiresAt())) throw new SecurityStateException();
        return result;
    }

    /**
     * Must be called only inside withManagedSessions owning transaction after current
     * authority/CAS.
     */
    void finishManaged(SessionRow target) {
        if (target == null
                || !generation.equals(target.processGeneration())
                || !org.springframework.transaction.support.TransactionSynchronizationManager
                        .isActualTransactionActive()) throw new SecurityStateException();
        finish(target, now());
        org.springframework.transaction.support.TransactionSynchronizationManager
                .registerSynchronization(
                        new org.springframework.transaction.support.TransactionSynchronization() {
                            @Override
                            public void afterCommit() {
                                invalidated.add(target.loginId());
                            }
                        });
    }

    public void saveInitial(
            LocalLoginHandle handle, String registrationId, TokenSnapshot snapshot) {
        validateRegistration(registrationId);
        boolean saved =
                currentTransaction(
                        () -> {
                            if (active(handle) == null) return false;
                            var encrypted =
                                    cipher.encrypt(
                                            generation, handle.loginId(), registrationId, snapshot);
                            requireOne(
                                    mapper.insertClient(
                                            new ClientRow(
                                                    handle.loginId(),
                                                    registrationId,
                                                    generation,
                                                    encrypted.keyId(),
                                                    encrypted.nonce(),
                                                    encrypted.ciphertext(),
                                                    0)));
                            return true;
                        });
        if (!saved) throw new SecurityStateException();
    }

    /** Keep a received initial client across same-process save failure, without reopening login. */
    public void retainFailedInitial(
            LocalLoginHandle handle, String registrationId, TokenSnapshot snapshot) {
        validateRegistration(registrationId);
        if (handle == null || !generation.equals(handle.processGeneration()))
            throw new SecurityStateException();
        var recovery =
                new InitialRecovery(
                        handle.loginId(),
                        registrationId,
                        cipher.encrypt(generation, handle.loginId(), registrationId, snapshot),
                        null);
        uncommittedInitialResults.put(UUID.randomUUID(), recovery);
        invalidated.add(handle.loginId());
    }

    private record InitialRecovery(
            UUID loginId,
            String registrationId,
            EncryptedTokenSnapshot encrypted,
            SessionRow initialSession) {
        @Override
        public String toString() {
            return "InitialRecovery[REDACTED]";
        }
    }

    public Optional<TokenSnapshot> load(LocalLoginHandle handle, String registrationId) {
        validateRegistration(registrationId);
        return currentTransaction(
                () -> {
                    if (active(handle) == null) return Optional.empty();
                    if (mapper.hasPendingRefresh(handle.loginId(), registrationId))
                        return Optional.empty();
                    var row = mapper.findClient(handle.loginId(), registrationId);
                    if (row == null) return Optional.empty();
                    if (!generation.equals(row.processGeneration()))
                        throw new SecurityStateException();
                    var snapshot =
                            cipher.decrypt(
                                    row.processGeneration(),
                                    row.loginId(),
                                    row.registrationId(),
                                    new EncryptedTokenSnapshot(
                                            row.keyId(), row.nonce(), row.ciphertext()));
                    return invalidated.contains(handle.loginId())
                            ? Optional.empty()
                            : Optional.of(snapshot);
                });
    }

    /** Commit before the remote request. An unresolved intent forbids reuse of the old snapshot. */
    public Optional<RefreshAttempt> beginRefresh(LocalLoginHandle handle, String registrationId) {
        validateRegistration(registrationId);
        return currentTransaction(
                () -> {
                    if (active(handle) == null
                            || mapper.hasPendingRefresh(handle.loginId(), registrationId))
                        return Optional.empty();
                    var row = mapper.lockClient(handle.loginId(), registrationId);
                    if (row == null
                            || !generation.equals(row.processGeneration())
                            || row.revision() == Long.MAX_VALUE) {
                        throw new SecurityStateException();
                    }
                    var previous =
                            cipher.decrypt(
                                    row.processGeneration(),
                                    row.loginId(),
                                    row.registrationId(),
                                    new EncryptedTokenSnapshot(
                                            row.keyId(), row.nonce(), row.ciphertext()));
                    // A client-row lock may wait beyond the session deadline. Never send an expired
                    // refresh credential.
                    var session = mapper.lockSession(handle.loginId());
                    Instant time = now();
                    if (!time.isBefore(session.idleExpiresAt())
                            || !time.isBefore(session.absoluteExpiresAt())) {
                        invalidated.add(handle.loginId());
                        finish(session, time);
                        return Optional.empty();
                    }
                    if (invalidated.contains(handle.loginId())
                            || previous.refreshToken() == null
                            || (previous.refreshToken().expiresAt() != null
                                    && !time.isBefore(previous.refreshToken().expiresAt()))) {
                        return Optional.empty();
                    }
                    var attempt =
                            new RefreshAttempt(
                                    UUID.randomUUID(),
                                    handle.loginId(),
                                    generation,
                                    registrationId,
                                    row.revision(),
                                    previous);
                    requireOne(
                            mapper.insertRefresh(
                                    new RefreshRow(
                                            attempt.attemptId(),
                                            attempt.loginId(),
                                            registrationId,
                                            generation,
                                            row.revision(),
                                            "PENDING",
                                            time,
                                            null)));
                    return Optional.of(attempt);
                });
    }

    /**
     * True only for the currently usable accepted revision; false never means remote revocation
     * succeeded.
     */
    public boolean completeRefresh(RefreshAttempt attempt, TokenSnapshot result) {
        if (!started
                || attempt == null
                || result == null
                || !generation.equals(attempt.processGeneration())) {
            throw new SecurityStateException();
        }
        // Stage before any database access: an outage during the first read must not lose a
        // returned Token while this process remains alive. Conflicting receipts discard this
        // staging.
        var encrypted =
                uncommittedRefreshResults.computeIfAbsent(
                        attempt.attemptId(),
                        ignored ->
                                cipher.encrypt(
                                        attempt.processGeneration(),
                                        attempt.loginId(),
                                        attempt.registrationId(),
                                        result));
        if (!sameResult(attempt, result, encrypted)) throw new SecurityStateException();
        try {
            String receiptKeyId = cipher.activeKeyId();
            String resultDigest = cipher.receiptDigest(receiptKeyId, result);
            boolean applied =
                    transactions.execute(
                            status -> {
                                var marker = mapper.shareMarker();
                                if (marker == null) throw new SecurityStateException();
                                boolean revoked =
                                        scopeRefused(mapper.findLogoutScope(attempt.loginId()));
                                var session = mapper.lockSession(attempt.loginId());
                                var intent = mapper.lockRefresh(attempt.attemptId());
                                if (session == null
                                        || !attempt.processGeneration()
                                                .equals(session.processGeneration())
                                        || intent == null
                                        || !attempt.loginId().equals(intent.loginId())
                                        || !attempt.processGeneration()
                                                .equals(intent.processGeneration())
                                        || !attempt.registrationId().equals(intent.registrationId())
                                        || attempt.expectedRevision()
                                                != intent.expectedRevision()) {
                                    throw new SecurityStateException();
                                }
                                if ("APPLIED".equals(intent.state())) {
                                    requireReceipt(attempt.attemptId(), result, "APPLIED");
                                    var saved =
                                            mapper.lockClient(
                                                    attempt.loginId(), attempt.registrationId());
                                    Instant time = now();
                                    if (generation.equals(marker.generation())
                                            && "ACTIVE".equals(session.state())
                                            && (!time.isBefore(session.idleExpiresAt())
                                                    || !time.isBefore(
                                                            session.absoluteExpiresAt()))) {
                                        invalidated.add(attempt.loginId());
                                        finish(session, time);
                                        return false;
                                    }
                                    return !revoked
                                            && "ACTIVE".equals(session.state())
                                            && !invalidated.contains(attempt.loginId())
                                            && generation.equals(marker.generation())
                                            && saved != null
                                            && saved.revision() == attempt.expectedRevision() + 1
                                            && !mapper.hasPendingRefresh(
                                                    attempt.loginId(), attempt.registrationId());
                                }
                                if ("QUEUED".equals(intent.state())) {
                                    requireReceipt(attempt.attemptId(), result, "QUEUED");
                                    return false;
                                }
                                if (!("PENDING".equals(intent.state())
                                        || "UNCERTAIN".equals(intent.state())))
                                    throw new SecurityStateException();
                                Instant time = now();
                                boolean current =
                                        generation.equals(marker.generation())
                                                && "PENDING".equals(intent.state())
                                                && !revoked
                                                && "ACTIVE".equals(session.state())
                                                && !invalidated.contains(attempt.loginId())
                                                && time.isBefore(session.idleExpiresAt())
                                                && time.isBefore(session.absoluteExpiresAt());
                                var client =
                                        current
                                                ? mapper.lockClient(
                                                        attempt.loginId(), attempt.registrationId())
                                                : null;
                                time = now();
                                current =
                                        current
                                                && !invalidated.contains(attempt.loginId())
                                                && time.isBefore(session.idleExpiresAt())
                                                && time.isBefore(session.absoluteExpiresAt());
                                if (current
                                        && client != null
                                        && client.revision() == attempt.expectedRevision()
                                        && generation.equals(client.processGeneration())) {
                                    timeAuthority.before(session.idleExpiresAt());
                                    timeAuthority.before(session.absoluteExpiresAt());
                                    requireOne(
                                            mapper.replaceClient(
                                                    attempt.loginId(),
                                                    attempt.registrationId(),
                                                    attempt.expectedRevision(),
                                                    encrypted));
                                    requireOne(
                                            mapper.insertRefreshReceipt(
                                                    attempt.attemptId(),
                                                    receiptKeyId,
                                                    resultDigest,
                                                    "APPLIED",
                                                    time));
                                    requireOne(
                                            mapper.resolveRefresh(
                                                    attempt.attemptId(), "APPLIED", time));
                                    return true;
                                }
                                // An ended, expired, superseded or uncertain login cannot acquire a
                                // new Token.
                                if ("ACTIVE".equals(session.state())
                                        && generation.equals(marker.generation())) {
                                    invalidated.add(attempt.loginId());
                                    finish(session, time);
                                }
                                requireOne(
                                        mapper.queueRefreshResult(
                                                attempt.attemptId(),
                                                attempt.loginId(),
                                                attempt.registrationId(),
                                                attempt.processGeneration(),
                                                encrypted,
                                                time));
                                requireOne(
                                        mapper.insertRefreshReceipt(
                                                attempt.attemptId(),
                                                receiptKeyId,
                                                resultDigest,
                                                "QUEUED",
                                                time));
                                requireOne(
                                        mapper.resolveRefresh(attempt.attemptId(), "QUEUED", time));
                                return false;
                            });
            uncommittedRefreshResults.remove(attempt.attemptId(), encrypted);
            return applied && !invalidated.contains(attempt.loginId());
        } catch (RefreshResultConflict exception) {
            // Content conflict is not a storage outage or an ambiguous remote result for this
            // login.
            uncommittedRefreshResults.remove(attempt.attemptId(), encrypted);
            throw new SecurityStateException();
        } catch (RuntimeException exception) {
            // The OP may already have rotated the refresh token; old local material stays unusable.
            invalidated.add(attempt.loginId());
            throw new SecurityStateException();
        }
    }

    private static final class RefreshResultConflict extends RuntimeException {}

    private boolean sameResult(
            RefreshAttempt attempt, TokenSnapshot result, EncryptedTokenSnapshot encrypted) {
        return result.equals(
                cipher.decrypt(
                        attempt.processGeneration(),
                        attempt.loginId(),
                        attempt.registrationId(),
                        encrypted));
    }

    private void requireReceipt(UUID attemptId, TokenSnapshot result, String disposition) {
        requireReceipt(mapper.findRefreshReceipt(attemptId), result, disposition);
    }

    private void requireReceipt(
            SessionCustodyMapper.ReceiptRow receipt, TokenSnapshot result, String disposition) {
        if (receipt == null
                || !disposition.equals(receipt.disposition())
                || !MessageDigest.isEqual(
                        cipher.receiptDigest(receipt.keyId(), result)
                                .getBytes(StandardCharsets.US_ASCII),
                        receipt.resultDigest().getBytes(StandardCharsets.US_ASCII))) {
            throw new RefreshResultConflict();
        }
    }

    /**
     * An ambiguous external failure ends this login; the original snapshot is retained for
     * revocation.
     */
    public void abandonRefresh(RefreshAttempt attempt) {
        if (attempt == null || !generation.equals(attempt.processGeneration()))
            throw new SecurityStateException();
        try {
            currentTransaction(
                    () -> {
                        var session = mapper.lockSession(attempt.loginId());
                        var intent = mapper.lockRefresh(attempt.attemptId());
                        if (session == null
                                || intent == null
                                || !attempt.loginId().equals(intent.loginId())
                                || !attempt.registrationId().equals(intent.registrationId())
                                || attempt.expectedRevision() != intent.expectedRevision()
                                || !generation.equals(intent.processGeneration())) {
                            throw new SecurityStateException();
                        }
                        // A delayed failure notification cannot undo a previously accepted result.
                        if ("APPLIED".equals(intent.state()) || "QUEUED".equals(intent.state()))
                            return null;
                        invalidated.add(attempt.loginId());
                        finish(session, now());
                        return null;
                    });
        } catch (RuntimeException exception) {
            // A failed database operation cannot prove the remote refresh did not rotate its Token.
            invalidated.add(attempt.loginId());
            throw new SecurityStateException();
        }
    }

    /** Latch first: failed persistence never allows this process to reload the ended login. */
    public void end(LocalLoginHandle handle) {
        if (handle == null || !generation.equals(handle.processGeneration()))
            throw new SecurityStateException();
        invalidated.add(handle.loginId());
        currentTransaction(
                () -> {
                    var session = mapper.lockSession(handle.loginId());
                    // Logout belongs to stable loginId; an intervening HTTP ID rotation must not
                    // defeat it.
                    if (session != null && generation.equals(session.processGeneration()))
                        finish(session, now());
                    return null;
                });
    }

    /**
     * Called only for a verified sid signal by the public SDK adapter. Commit barrier/end/jobs
     * atomically.
     */
    public java.util.List<UUID> revokeSsoSessions(
            String issuer, String registrationId, String sid, Instant retainUntil) {
        validateIssuer(issuer);
        validateRegistration(registrationId);
        if (sid == null
                || sid.isBlank()
                || sid.length() > 512
                || sid.chars().anyMatch(Character::isISOControl)
                || retainUntil == null
                || !now().isBefore(retainUntil)) throw new SecurityStateException();
        var scope = new LogoutScope(issuer, registrationId, sid);
        invalidatedScopes.merge(
                scope,
                precision(retainUntil),
                (first, second) -> first.isAfter(second) ? first : second);
        return currentTransaction(
                () -> {
                    mapper.ensureLogoutGuard(scope);
                    mapper.lockLogoutGuard(scope);
                    if (!now().isBefore(retainUntil)) throw new SecurityStateException();
                    requireOne(mapper.revokeLogoutGuard(scope, precision(retainUntil)));
                    var ids = new ArrayList<UUID>();
                    for (var session : mapper.lockLogoutSessions(scope)) {
                        invalidated.add(session.loginId());
                        finish(session, now());
                        ids.add(session.loginId());
                    }
                    return java.util.List.copyOf(ids);
                });
    }

    /**
     * Explicit post-outage repair; startup independently repairs all previous-generation sessions.
     */
    public void recoverInvalidated() {
        var recovered = new ArrayList<Map.Entry<UUID, EncryptedTokenSnapshot>>();
        // Snapshot only failed logins/results; a concurrently arriving result must not be cleared
        // without a commit.
        var endedIds = invalidated.stream().sorted().toList();
        var results = Map.copyOf(uncommittedRefreshResults);
        var initialResults = Map.copyOf(uncommittedInitialResults);
        var recoveredInitial = new ArrayList<Map.Entry<UUID, InitialRecovery>>();
        currentTransaction(
                () -> {
                    for (UUID id : endedIds) {
                        var session = mapper.lockSession(id);
                        if (session != null && generation.equals(session.processGeneration()))
                            finish(session, now());
                    }
                    for (var entry : results.entrySet()) {
                        var intent = mapper.lockRefresh(entry.getKey());
                        if (intent == null || !generation.equals(intent.processGeneration()))
                            throw new SecurityStateException();
                        if (!endedIds.contains(intent.loginId())) continue;
                        if ("UNCERTAIN".equals(intent.state())) {
                            requireOne(
                                    mapper.queueRefreshResult(
                                            intent.attemptId(),
                                            intent.loginId(),
                                            intent.registrationId(),
                                            intent.processGeneration(),
                                            entry.getValue(),
                                            now()));
                            var snapshot =
                                    cipher.decrypt(
                                            intent.processGeneration(),
                                            intent.loginId(),
                                            intent.registrationId(),
                                            entry.getValue());
                            String keyId = cipher.activeKeyId();
                            requireOne(
                                    mapper.insertRefreshReceipt(
                                            intent.attemptId(),
                                            keyId,
                                            cipher.receiptDigest(keyId, snapshot),
                                            "QUEUED",
                                            now()));
                            requireOne(mapper.resolveRefresh(intent.attemptId(), "QUEUED", now()));
                        } else if (!("QUEUED".equals(intent.state())
                                || "APPLIED".equals(intent.state()))) {
                            throw new SecurityStateException();
                        }
                        recovered.add(Map.entry(entry.getKey(), entry.getValue()));
                    }
                    for (var entry : initialResults.entrySet()) {
                        var material = entry.getValue();
                        if (!endedIds.contains(material.loginId())) continue;
                        var session = mapper.lockSession(material.loginId());
                        if (session == null) {
                            var initial = material.initialSession();
                            if (initial == null) throw new SecurityStateException();
                            requireOne(
                                    mapper.insertSession(
                                            new SessionRow(
                                                    initial.loginId(),
                                                    generation,
                                                    initial.issuer(),
                                                    initial.subject(),
                                                    initial.ssoSid(),
                                                    initial.httpSessionDigest(),
                                                    initial.createdAt(),
                                                    initial.idleExpiresAt(),
                                                    initial.absoluteExpiresAt(),
                                                    "ENDED",
                                                    now(),
                                                    initial.ssoRegistrationId(),
                                                    initial.ssoClientId(),
                                                    initial.persistent())));
                        } else if (!generation.equals(session.processGeneration())
                                || !"ENDED".equals(session.state())) {
                            throw new SecurityStateException();
                        }
                        requireOne(
                                mapper.queueRefreshResult(
                                        entry.getKey(),
                                        material.loginId(),
                                        material.registrationId(),
                                        generation,
                                        material.encrypted(),
                                        now()));
                        recoveredInitial.add(entry);
                    }
                    return null;
                });
        recovered.forEach(
                entry -> uncommittedRefreshResults.remove(entry.getKey(), entry.getValue()));
        recoveredInitial.forEach(
                entry -> uncommittedInitialResults.remove(entry.getKey(), entry.getValue()));
    }

    private SessionRow active(LocalLoginHandle handle) {
        return active(handle, null);
    }

    private SessionRow active(
            LocalLoginHandle handle, Supplier<? extends RuntimeException> expired) {
        if (handle == null
                || !generation.equals(handle.processGeneration())
                || invalidated.contains(handle.loginId())) {
            return null;
        }
        boolean revoked =
                handle.independent() == null
                        && scopeRefused(mapper.findLogoutScope(handle.loginId()));
        var session = mapper.lockSession(handle.loginId());
        if (!matches(session, handle) || !"ACTIVE".equals(session.state())) return null;
        if (revoked) {
            invalidated.add(handle.loginId());
            finish(session, now());
            return null;
        }
        Instant time = now();
        if (!time.isBefore(session.idleExpiresAt())
                || !time.isBefore(session.absoluteExpiresAt())) {
            boolean newlyInvalidated = invalidated.add(session.loginId());
            if (expired != null) {
                // This transaction rolls back; the caller ends the login after it exits.
                if (newlyInvalidated) throw expired.get();
                return null;
            }
            finish(session, time);
            return null;
        }
        timeAuthority.before(session.idleExpiresAt());
        timeAuthority.before(session.absoluteExpiresAt());
        return invalidated.contains(session.loginId()) ? null : session;
    }

    private boolean matches(SessionRow session, LocalLoginHandle handle) {
        return session != null
                && generation.equals(handle.processGeneration())
                && generation.equals(session.processGeneration())
                && session.httpSessionDigest().equals(handle.httpSessionDigest())
                && java.util.Objects.equals(session.securityEpoch(), handle.independentEpoch())
                && (handle.independent() == null
                        || (session.issuer().equals(handle.independent().issuer())
                                && session.ssoClientId().equals(handle.independent().recipient())
                                && session.ssoSid().equals(handle.independent().sid())));
    }

    private boolean scopeRefused(LogoutScope scope) {
        if (scope == null) return false; // legacy storage fixtures are not SDK-owned login
        mapper.ensureLogoutGuard(scope);
        var guard = mapper.lockLogoutGuard(scope);
        Instant time = now();
        var latch = invalidatedScopes.get(scope);
        return (latch != null && time.isBefore(latch))
                || (guard != null
                        && guard.revokedUntil() != null
                        && time.isBefore(guard.revokedUntil()));
    }

    private void finish(SessionRow session, Instant time) {
        if ("ACTIVE".equals(session.state()))
            requireOne(mapper.endSession(session.loginId(), time));
        mapper.markPendingUncertain(session.loginId(), time);
        mapper.queueClients(session.loginId(), time);
        mapper.removeClients(session.loginId());
        mapper.clearPasswordState(session.loginId());
    }

    private <T> T loginTransaction(LocalLoginHandle handle, Supplier<T> action) {
        if (handle == null || handle.independent() == null) return currentTransaction(action);
        return safely(
                () ->
                        transactions.execute(
                                status -> {
                                    if (!independentScopeActive(handle))
                                        throw new SecurityStateException();
                                    requireMarker();
                                    return action.get();
                                }));
    }

    private void requireMarker() {
        if (!started) throw new SecurityStateException();
        var marker = mapper.shareMarker();
        if (marker == null || !generation.equals(marker.generation()))
            throw new SecurityStateException();
    }

    private <T> T currentTransaction(Supplier<T> action) {
        if (!started) throw new SecurityStateException();
        return safely(
                () ->
                        transactions.execute(
                                status -> {
                                    var marker = mapper.shareMarker();
                                    if (marker == null || !generation.equals(marker.generation()))
                                        throw new SecurityStateException();
                                    return action.get();
                                }));
    }

    private static <T> T safely(Supplier<T> action) {
        try {
            return action.get();
        } catch (RuntimeException exception) {
            throw new SecurityStateException();
        }
    }

    private static void requireOne(int affected) {
        if (affected != 1) throw new SecurityStateException();
    }

    private Instant now() {
        return precision(timeAuthority.instant());
    }

    private static Instant precision(Instant value) {
        if (value == null) throw new SecurityStateException();
        return value.truncatedTo(ChronoUnit.MICROS);
    }

    private static void validateRegistration(String registrationId) {
        if (registrationId == null || !registrationId.matches("[A-Za-z0-9._-]{1,128}"))
            throw new SecurityStateException();
    }

    private static void validateIdentity(String issuer, UUID subject, String sid) {
        if (subject == null
                || (sid != null
                        && (sid.isBlank()
                                || sid.length() > 512
                                || sid.chars().anyMatch(Character::isISOControl)))) {
            throw new SecurityStateException();
        }
        validateIssuer(issuer);
    }

    private static void validateIssuer(String issuer) {
        if (issuer == null || issuer.length() > 2048) throw new SecurityStateException();
        try {
            URI uri = URI.create(issuer);
            if (!uri.isAbsolute()
                    || uri.getHost() == null
                    || uri.getUserInfo() != null
                    || uri.getRawQuery() != null
                    || uri.getRawFragment() != null
                    || (!"https".equalsIgnoreCase(uri.getScheme())
                            && !("http".equalsIgnoreCase(uri.getScheme())
                                    && Set.of("127.0.0.1", "localhost", "[::1]")
                                            .contains(uri.getHost())))) {
                throw new SecurityStateException();
            }
        } catch (IllegalArgumentException exception) {
            throw new SecurityStateException();
        }
    }

    private static String digest(String sessionId) {
        if (sessionId == null || sessionId.isBlank() || sessionId.length() > 512)
            throw new SecurityStateException();
        try {
            return HexFormat.of()
                    .formatHex(
                            MessageDigest.getInstance("SHA-256")
                                    .digest(sessionId.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new SecurityStateException();
        }
    }
}
