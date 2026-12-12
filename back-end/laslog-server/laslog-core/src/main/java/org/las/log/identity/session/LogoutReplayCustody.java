package org.las.log.identity.session;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.las.log.identity.session.infrastructure.persistence.LogoutReplayMapper;
import org.las.log.identity.session.infrastructure.persistence.LogoutReplayMapper.ReplayKey;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Back-channel revocation and its replay receipt commit together under the formal scope lock. */
public final class LogoutReplayCustody {
    public enum State {
        SUCCESS,
        CONFLICT
    }

    private final LogoutReplayMapper mapper;
    private final Clock clock;
    private final Duration retention;

    public LogoutReplayCustody(LogoutReplayMapper mapper, Clock clock, Duration retention) {
        if (retention == null || retention.compareTo(Duration.ofMinutes(3)) < 0)
            throw new SecurityStateException();
        this.mapper = mapper;
        this.clock = clock;
        this.retention = retention;
    }

    State processIndependent(String issuer, String recipient, String jti, String digest,
            Instant replayUntil, Runnable effect) {
        if (recipient == null || recipient.isBlank() || recipient.length() > 512) throw new SecurityStateException();
        try {
            String registration = "c2." + java.util.HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(recipient.getBytes(StandardCharsets.UTF_8)));
            return processAtomically(issuer, registration, jti, digest, replayUntil, effect);
        } catch (java.security.NoSuchAlgorithmException exception) {
            throw new SecurityStateException();
        }
    }

    private State processAtomically(
            String issuer,
            String registration,
            String jti,
            String digest,
            Instant replayUntil,
            Runnable effect) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()
                || digest == null
                || !digest.matches("[A-Za-z0-9_-]{43}")
                || replayUntil == null) throw new SecurityStateException();
        var key = key(issuer, registration, jti);
        Instant initial = now();
        if (!initial.isBefore(replayUntil)) throw new SecurityStateException();
        mapper.insert(key, digest, later(replayUntil, initial.plus(retention)));
        var row = mapper.lock(key);
        if (row == null || !now().isBefore(replayUntil)) throw new SecurityStateException();
        if (!MessageDigest.isEqual(
                digest.getBytes(StandardCharsets.US_ASCII),
                row.contentDigest().getBytes(StandardCharsets.US_ASCII))) return State.CONFLICT;
        if ("SUCCEEDED".equals(row.state())) return State.SUCCESS;
        effect.run();
        Instant completedAt = now();
        if (!completedAt.isBefore(replayUntil) || mapper.acceptAtomic(key, completedAt) != 1)
            throw new SecurityStateException();
        return State.SUCCESS;
    }

    private static ReplayKey key(String issuer, String registration, String jti) {
        if (issuer == null
                || issuer.isBlank()
                || issuer.length() > 2048
                || registration == null
                || !registration.matches("[A-Za-z0-9._-]{1,128}")
                || jti == null
                || jti.isBlank()
                || jti.length() > 512
                || jti.chars().anyMatch(Character::isISOControl))
            throw new SecurityStateException();
        return new ReplayKey(issuer, registration, jti);
    }

    private static Instant later(Instant first, Instant second) {
        return first.isAfter(second) ? first : second;
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }
}
