package org.las.log.identity.session;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.UUID;
import org.las.log.identity.session.infrastructure.persistence.PasswordEvidenceMapper;
import org.las.log.identity.session.infrastructure.persistence.PasswordEvidenceMapper.Row;

/** Correlated password evidence is not identity, account eligibility or business authorization. */
public final class PasswordEvidenceCustody {
    public record Attempt(UUID id, String returnPath) {}

    public record Status(boolean recent, Instant authTime, Instant expiresAt) {}

    private final SessionTokenCustody sessions;
    private final PasswordEvidenceMapper mapper;
    private final org.las.log.time.TimeAuthority clock;

    public PasswordEvidenceCustody(
            SessionTokenCustody sessions,
            PasswordEvidenceMapper mapper,
            org.las.log.time.TimeAuthority clock) {
        this.sessions = sessions;
        this.mapper = mapper;
        this.clock = clock;
    }

    public Attempt begin(LocalLoginHandle handle, String returnPath) {
        if (!org.las.log.api.BrowserReturnPaths.password(returnPath))
            throw new SecurityStateException();
        return sessions.withActiveLogin(
                handle,
                login -> {
                    Instant now = now();
                    UUID id = UUID.randomUUID();
                    require(
                            mapper.prepare(
                                    new Row(
                                            login.loginId(),
                                            login.processGeneration(),
                                            id,
                                            "PREPARED",
                                            returnPath,
                                            now,
                                            now.plusSeconds(300),
                                            null,
                                            null,
                                            null)));
                    return new Attempt(id, returnPath);
                });
    }

    public void bind(LocalLoginHandle handle, UUID attempt, String state) {
        sessions.withActiveLogin(
                handle,
                login -> {
                    Row row = current(handle, attempt, "PREPARED");
                    require(mapper.bind(handle.loginId(), row.transactionId(), digest(state)));
                    return null;
                });
    }

    public void requireCallback(LocalLoginHandle handle, UUID attempt, String state) {
        sessions.withActiveLogin(
                handle,
                login -> {
                    bound(handle, attempt, state);
                    return null;
                });
    }

    public String complete(
            LocalLoginHandle handle,
            UUID attempt,
            String state,
            String issuer,
            UUID subject,
            String sid,
            Instant authTime) {
        return sessions.withActiveLogin(
                handle,
                login -> {
                    Row row = bound(handle, attempt, state);
                    Instant now = now();
                    if (!login.issuer().equals(issuer)
                            || !login.subject().equals(subject)
                            || !java.util.Objects.equals(login.ssoSid(), sid)
                            || authTime == null
                            || authTime.getNano() != 0
                            || authTime.isBefore(row.createdAt().truncatedTo(ChronoUnit.SECONDS))
                            || authTime.isAfter(clock.instant())
                            || !now.isBefore(authTime.plusSeconds(900)))
                        throw new SecurityStateException();
                    if (!now().isBefore(row.expiresAt())) throw new SecurityStateException();
                    require(
                            mapper.consume(
                                    handle.loginId(),
                                    attempt,
                                    authTime,
                                    authTime.plusSeconds(900)));
                    Instant after = now();
                    if (!after.isBefore(row.expiresAt())
                            || !after.isBefore(authTime.plusSeconds(900)))
                        throw new SecurityStateException();
                    clock.before(row.expiresAt());
                    clock.before(authTime.plusSeconds(900));
                    return row.returnPath();
                });
    }

    public Status status(LocalLoginHandle handle) {
        return sessions.withActiveLogin(
                handle,
                login -> {
                    var row = mapper.find(handle.loginId());
                    Instant now = now();
                    if (row == null
                            || !row.generation().equals(handle.processGeneration())
                            || !"CONSUMED".equals(row.state())
                            || row.authTime().isAfter(now)
                            || !now.isBefore(row.evidenceExpiresAt()))
                        return new Status(false, null, null);
                    return new Status(true, row.authTime(), row.evidenceExpiresAt());
                });
    }

    /** Owning command must still resolve current eligibility/authority/resource state. */
    public void requireRecent(LocalLoginHandle handle) {
        if (!status(handle).recent())
            throw new org.las.log.api.ApiException(
                    org.las.log.api.ApiErrorCode.RECENT_AUTHENTICATION_REQUIRED);
    }

    /**
     * Authority activation joins the owning SSO/login transaction and rechecks exact expiry after
     * work.
     */
    public <T> T withRecent(LocalLoginHandle handle, java.util.function.Supplier<T> operation) {
        return withRecentDeadline(handle, ignored -> operation.get());
    }

    /** Supplies the exact verified expiry without opening another session transaction. */
    public <T> T withRecentDeadline(
            LocalLoginHandle handle, java.util.function.Function<Instant, T> operation) {
        return sessions.withCurrentLogin(
                handle,
                login -> {
                    var row = mapper.find(handle.loginId());
                    if (row == null
                            || !row.generation().equals(handle.processGeneration())
                            || !"CONSUMED".equals(row.state())
                            || row.authTime().isAfter(now())
                            || !now().isBefore(row.evidenceExpiresAt()))
                        throw new org.las.log.api.ApiException(
                                org.las.log.api.ApiErrorCode.RECENT_AUTHENTICATION_REQUIRED);
                    T result = operation.apply(row.evidenceExpiresAt());
                    if (!now().isBefore(row.evidenceExpiresAt()))
                        throw new org.las.log.api.ApiException(
                                org.las.log.api.ApiErrorCode.RECENT_AUTHENTICATION_REQUIRED);
                    clock.before(row.evidenceExpiresAt());
                    return result;
                });
    }

    public void fail(LocalLoginHandle handle, UUID attempt) {
        sessions.withActiveLogin(
                handle,
                login -> {
                    mapper.fail(handle.loginId(), attempt);
                    return null;
                });
    }

    private Row bound(LocalLoginHandle handle, UUID attempt, String state) {
        Row row = current(handle, attempt, "BOUND");
        if (!MessageDigest.isEqual(
                row.stateDigest().getBytes(StandardCharsets.US_ASCII),
                digest(state).getBytes(StandardCharsets.US_ASCII))) {
            throw new SecurityStateException();
        }
        return row;
    }

    private Row current(LocalLoginHandle handle, UUID attempt, String state) {
        Row row = mapper.find(handle.loginId());
        Instant now = now();
        if (row == null
                || !row.generation().equals(handle.processGeneration())
                || !row.transactionId().equals(attempt)
                || !state.equals(row.state())
                || now.isBefore(row.createdAt())
                || !now.isBefore(row.expiresAt())) throw new SecurityStateException();
        return row;
    }

    private Instant now() {
        try {
            return clock.instant().truncatedTo(ChronoUnit.MICROS);
        } catch (org.las.log.api.ApiException unavailable) {
            throw new SecurityStateException();
        }
    }

    private static String digest(String state) {
        if (state == null || state.isBlank() || state.length() > 512)
            throw new SecurityStateException();
        try {
            return HexFormat.of()
                    .formatHex(
                            MessageDigest.getInstance("SHA-256")
                                    .digest(state.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new SecurityStateException();
        }
    }

    private static void require(int count) {
        if (count != 1) throw new SecurityStateException();
    }
}
