package org.las.log.identity.session.infrastructure.persistence;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.las.log.identity.session.EncryptedTokenSnapshot;
import org.las.log.identity.session.LoginFacts;

@Mapper
public interface SessionCustodyMapper {
    record Marker(boolean singleton, UUID generation) {}

    record SessionRow(
            UUID loginId,
            UUID processGeneration,
            String issuer,
            UUID subject,
            String ssoSid,
            String httpSessionDigest,
            Instant createdAt,
            Instant idleExpiresAt,
            Instant absoluteExpiresAt,
            String state,
            Instant endedAt,
            String ssoRegistrationId,
            String ssoClientId,
            boolean persistent,
            String securityEpoch,
            UUID browserBinding,
            UUID browserGeneration)
            implements LoginFacts {
        @Override
        public Instant expiresAt() {
            return idleExpiresAt.isBefore(absoluteExpiresAt) ? idleExpiresAt : absoluteExpiresAt;
        }

        @Override
        public String toString() {
            return "SessionRow[REDACTED]";
        }

        public SessionRow(
                UUID loginId,
                UUID processGeneration,
                String issuer,
                UUID subject,
                String ssoSid,
                String httpSessionDigest,
                Instant createdAt,
                Instant idleExpiresAt,
                Instant absoluteExpiresAt,
                String state,
                Instant endedAt,
                String ssoRegistrationId,
                String ssoClientId,
                boolean persistent) {
            this(
                    loginId,
                    processGeneration,
                    issuer,
                    subject,
                    ssoSid,
                    httpSessionDigest,
                    createdAt,
                    idleExpiresAt,
                    absoluteExpiresAt,
                    state,
                    endedAt,
                    ssoRegistrationId,
                    ssoClientId,
                    persistent,
                    null,
                    null,
                    null);
        }

        public SessionRow(
                UUID loginId,
                UUID processGeneration,
                String issuer,
                UUID subject,
                String ssoSid,
                String httpSessionDigest,
                Instant createdAt,
                Instant idleExpiresAt,
                Instant absoluteExpiresAt,
                String state,
                Instant endedAt) {
            this(
                    loginId,
                    processGeneration,
                    issuer,
                    subject,
                    ssoSid,
                    httpSessionDigest,
                    createdAt,
                    idleExpiresAt,
                    absoluteExpiresAt,
                    state,
                    endedAt,
                    null,
                    null,
                    false);
        }

        public SessionRow(
                UUID loginId,
                UUID processGeneration,
                String issuer,
                UUID subject,
                String ssoSid,
                String httpSessionDigest,
                Instant createdAt,
                Instant idleExpiresAt,
                Instant absoluteExpiresAt,
                String state,
                Instant endedAt,
                String ssoRegistrationId) {
            this(
                    loginId,
                    processGeneration,
                    issuer,
                    subject,
                    ssoSid,
                    httpSessionDigest,
                    createdAt,
                    idleExpiresAt,
                    absoluteExpiresAt,
                    state,
                    endedAt,
                    ssoRegistrationId,
                    null,
                    false);
        }

        public SessionRow(
                UUID loginId,
                UUID processGeneration,
                String issuer,
                UUID subject,
                String ssoSid,
                String httpSessionDigest,
                Instant createdAt,
                Instant idleExpiresAt,
                Instant absoluteExpiresAt,
                String state,
                Instant endedAt,
                String ssoRegistrationId,
                String ssoClientId) {
            this(
                    loginId,
                    processGeneration,
                    issuer,
                    subject,
                    ssoSid,
                    httpSessionDigest,
                    createdAt,
                    idleExpiresAt,
                    absoluteExpiresAt,
                    state,
                    endedAt,
                    ssoRegistrationId,
                    ssoClientId,
                    false);
        }
    }

    record LogoutScope(String issuer, String registrationId, String sid) {
        @Override
        public String toString() {
            return "LogoutScope[REDACTED]";
        }
    }

    record LogoutGuard(Instant revokedUntil) {}

    record ClientRow(
            UUID loginId,
            String registrationId,
            UUID processGeneration,
            String keyId,
            byte[] nonce,
            byte[] ciphertext,
            long revision) {
        @Override
        public String toString() {
            return "ClientRow[REDACTED]";
        }
    }

    record RefreshRow(
            UUID attemptId,
            UUID loginId,
            String registrationId,
            UUID processGeneration,
            long expectedRevision,
            String state,
            Instant startedAt,
            Instant resolvedAt) {}

    record ReceiptRow(String keyId, String resultDigest, String disposition) {
        @Override
        public String toString() {
            return "ReceiptRow[REDACTED]";
        }
    }

    Marker shareMarker();

    Marker lockMarker();

    int setGeneration(@Param("generation") UUID generation);

    List<SessionRow> lockActiveSessions();

    SessionRow lockSession(@Param("loginId") UUID loginId);

    SessionRow managementOwnerSnapshot(@Param("loginId") UUID loginId);

    @org.apache.ibatis.annotations.Select(
            "SELECT true FROM (SELECT pg_advisory_xact_lock(hashtextextended('browser-management:'||#{issuer}||':'||CAST(#{subject} AS text),0))) locked")
    boolean lockManagementSubject(@Param("issuer") String issuer, @Param("subject") UUID subject);

    LogoutScope findLogoutScope(@Param("loginId") UUID loginId);

    int ensureLogoutGuard(LogoutScope scope);

    LogoutGuard lockLogoutGuard(LogoutScope scope);

    int revokeLogoutGuard(@Param("scope") LogoutScope scope, @Param("until") Instant until);

    List<SessionRow> lockLogoutSessions(LogoutScope scope);

    List<SessionRow> lockFormalSessions(
            @Param("issuer") String issuer,
            @Param("recipient") String recipient,
            @Param("subject") UUID subject,
            @Param("sid") String sid);

    boolean hasIndependentBinding(@Param("binding") UUID binding);

    boolean hasParticipation(
            @Param("issuer") String issuer,
            @Param("recipient") String recipient,
            @Param("epoch") String epoch,
            @Param("sid") String sid);

    boolean lockIndependentSid(
            @Param("issuer") String issuer,
            @Param("recipient") String recipient,
            @Param("sid") String sid);

    boolean independentSidRevoked(
            @Param("issuer") String issuer,
            @Param("recipient") String recipient,
            @Param("sid") String sid,
            @Param("now") Instant now);

    int revokeIndependentSid(
            @Param("issuer") String issuer,
            @Param("recipient") String recipient,
            @Param("sid") String sid,
            @Param("until") Instant until);

    int insertSession(SessionRow row);

    int rotateSession(@Param("loginId") UUID loginId, @Param("digest") String digest);

    int touchSession(@Param("loginId") UUID loginId, @Param("idleExpiresAt") Instant idleExpiresAt);

    Instant renewIndependentSession(
            @Param("loginId") UUID loginId, @Param("idleExpiresAt") Instant idleExpiresAt);

    int endSession(@Param("loginId") UUID loginId, @Param("endedAt") Instant endedAt);

    int insertClient(ClientRow row);

    ClientRow findClient(
            @Param("loginId") UUID loginId, @Param("registrationId") String registrationId);

    ClientRow lockClient(
            @Param("loginId") UUID loginId, @Param("registrationId") String registrationId);

    int replaceClient(
            @Param("loginId") UUID loginId,
            @Param("registrationId") String registrationId,
            @Param("expectedRevision") long expectedRevision,
            @Param("encrypted") EncryptedTokenSnapshot encrypted);

    int insertRefresh(RefreshRow row);

    RefreshRow lockRefresh(@Param("attemptId") UUID attemptId);

    int resolveRefresh(
            @Param("attemptId") UUID attemptId,
            @Param("state") String state,
            @Param("resolvedAt") Instant resolvedAt);

    int queueRefreshResult(
            @Param("attemptId") UUID attemptId,
            @Param("loginId") UUID loginId,
            @Param("registrationId") String registrationId,
            @Param("generation") UUID generation,
            @Param("encrypted") EncryptedTokenSnapshot encrypted,
            @Param("acceptedAt") Instant acceptedAt);

    ReceiptRow findRefreshReceipt(@Param("attemptId") UUID attemptId);

    int insertRefreshReceipt(
            @Param("attemptId") UUID attemptId,
            @Param("keyId") String keyId,
            @Param("resultDigest") String resultDigest,
            @Param("disposition") String disposition,
            @Param("acceptedAt") Instant acceptedAt);

    int markPendingUncertain(
            @Param("loginId") UUID loginId, @Param("resolvedAt") Instant resolvedAt);

    boolean hasPendingRefresh(
            @Param("loginId") UUID loginId, @Param("registrationId") String registrationId);

    int queueClients(@Param("loginId") UUID loginId, @Param("acceptedAt") Instant acceptedAt);

    int removeClients(@Param("loginId") UUID loginId);

    int clearPasswordState(@Param("loginId") UUID loginId);
}
