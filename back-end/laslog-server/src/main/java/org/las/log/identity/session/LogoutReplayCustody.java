package org.las.log.identity.session;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.las.log.identity.session.infrastructure.persistence.LogoutReplayMapper;
import org.las.log.identity.session.infrastructure.persistence.LogoutReplayMapper.ReplayKey;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/** Persistent digest-bound delivery lease; execution occurs outside the claim transaction. */
public final class LogoutReplayCustody {
    public enum State { CLAIMED, SUCCESS, CONFLICT, IN_PROGRESS }
    public record Claim(State state, UUID leaseId) { }
    private final LogoutReplayMapper mapper;
    private final TransactionTemplate transaction;
    private final Clock clock;
    private final Duration lease;
    private final Duration retention;
    public LogoutReplayCustody(LogoutReplayMapper mapper, PlatformTransactionManager transactions,
            Clock clock, Duration lease, Duration retention) {
        this.mapper = mapper;
        this.transaction = new TransactionTemplate(transactions);
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.clock = clock;
        this.lease = lease;
        this.retention = retention;
        if (lease == null || retention == null || lease.isZero() || lease.isNegative()
                || retention.compareTo(lease) <= 0) throw new SecurityStateException();
    }
    public Claim claim(String issuer, String registrationId, String jti, String digest, Instant tokenRetainUntil) {
        var key = key(issuer, registrationId, jti);
        if (digest == null || !digest.matches("[A-Za-z0-9_-]{43}") || tokenRetainUntil == null) throw new SecurityStateException();
        try {
            return transaction.execute(status -> {
                Instant initial = now();
                if (!initial.isBefore(tokenRetainUntil)) throw new SecurityStateException();
                Instant retain = later(tokenRetainUntil, initial.plus(retention));
                mapper.insert(key, digest, retain);
                var row = mapper.lock(key);
                Instant time = now();
                if (!time.isBefore(tokenRetainUntil)) throw new SecurityStateException();
                if (row == null) throw new SecurityStateException();
                // Records are not deleted by this slice: conflict bindings never silently reset.
                if (!MessageDigest.isEqual(digest.getBytes(StandardCharsets.US_ASCII),
                        row.contentDigest().getBytes(StandardCharsets.US_ASCII))) return new Claim(State.CONFLICT, null);
                if ("SUCCEEDED".equals(row.state())) return new Claim(State.SUCCESS, null);
                if ("RUNNING".equals(row.state()) && time.isBefore(row.leaseUntil())) return new Claim(State.IN_PROGRESS, null);
                UUID leaseId = UUID.randomUUID();
                if (mapper.claim(key, leaseId, time.plus(lease), later(retain, time.plus(retention))) != 1) throw new SecurityStateException();
                return new Claim(State.CLAIMED, leaseId);
            });
        } catch (RuntimeException exception) { throw new SecurityStateException(); }
    }
    public boolean finish(String issuer, String registrationId, String jti, UUID leaseId, boolean success) {
        var key = key(issuer, registrationId, jti);
        try {
            return transaction.execute(status -> {
                mapper.lock(key);
                return mapper.finish(key, leaseId, now(), success) == 1;
            });
        } catch (RuntimeException exception) { throw new SecurityStateException(); }
    }
    /** Independent BCL: the caller's durable scope transaction owns both the effect and the receipt. */
    State processAtomically(String issuer, String registration, String jti, String digest, Instant replayUntil, Runnable effect) {
        if (!org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive()
                || digest == null || !digest.matches("[A-Za-z0-9_-]{43}") || replayUntil == null) throw new SecurityStateException();
        var key = key(issuer, registration, jti);
        Instant initial = now();
        if (!initial.isBefore(replayUntil)) throw new SecurityStateException();
        mapper.insert(key, digest, later(replayUntil, initial.plus(retention)));
        var row = mapper.lock(key);
        if (row == null || !now().isBefore(replayUntil)) throw new SecurityStateException();
        if (!MessageDigest.isEqual(digest.getBytes(StandardCharsets.US_ASCII),
                row.contentDigest().getBytes(StandardCharsets.US_ASCII))) return State.CONFLICT;
        if ("SUCCEEDED".equals(row.state())) return State.SUCCESS;
        effect.run();
        Instant completedAt = now();
        if (!completedAt.isBefore(replayUntil) || mapper.acceptAtomic(key, completedAt) != 1) throw new SecurityStateException();
        return State.SUCCESS;
    }

    private static ReplayKey key(String issuer, String registration, String jti) {
        if (issuer == null || issuer.isBlank() || issuer.length() > 2048 || registration == null
                || !registration.matches("[A-Za-z0-9._-]{1,128}") || jti == null || jti.isBlank() || jti.length() > 512
                || jti.chars().anyMatch(Character::isISOControl)) throw new SecurityStateException();
        return new ReplayKey(issuer, registration, jti);
    }
    private static Instant later(Instant first, Instant second) { return first.isAfter(second) ? first : second; }
    private Instant now() { return clock.instant().truncatedTo(ChronoUnit.MICROS); }
}
