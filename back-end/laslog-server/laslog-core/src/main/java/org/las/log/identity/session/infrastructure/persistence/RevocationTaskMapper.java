package org.las.log.identity.session.infrastructure.persistence;

import java.time.Instant;
import java.util.UUID;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface RevocationTaskMapper {
    record Task(UUID taskId, String registrationId, String issuer, String clientId, String tokenHint,
                String digestKeyId, String tokenDigest, UUID encryptionGeneration, String keyId, byte[] nonce,
                byte[] ciphertext, String state, int attempts, Instant nextAttemptAt, UUID leaseId, Instant leaseUntil) {
        @Override public String toString() { return "RevocationTask[REDACTED]"; }
    }
    record Source(UUID jobId, UUID loginId, String registrationId, String issuer, String clientId, UUID generation,
                  String keyId, byte[] nonce, byte[] ciphertext) {
        @Override public String toString() { return "RevocationSource[REDACTED]"; }
    }
    Task find(@Param("registration") String registration, @Param("issuer") String issuer, @Param("client") String client,
              @Param("hint") String hint, @Param("key") String key, @Param("digest") String digest);
    int insert(@Param("task") Task task, @Param("time") Instant time);
    Source lockSource(@Param("time") Instant time);
    int postponeSource(@Param("job") UUID id, @Param("time") Instant time, @Param("code") String code);
    int linkSource(@Param("job") UUID jobId, @Param("task") UUID taskId);
    Task lockDue(@Param("time") Instant time);
    Task lockTask(@Param("id") UUID id);
    int claim(@Param("id") UUID id, @Param("lease") UUID lease, @Param("until") Instant until);
    int result(@Param("id") UUID id, @Param("lease") UUID lease, @Param("time") Instant time,
               @Param("state") String state, @Param("code") String code, @Param("next") Instant next,
               @Param("retain") Instant retain, @Param("secretUntil") Instant secretUntil);
    int exhaust(@Param("id") UUID id, @Param("time") Instant time, @Param("retain") Instant retain,
                @Param("secretUntil") Instant secretUntil);
    int propagate(@Param("id") UUID id, @Param("job") UUID job);
    int syncSources(@Param("limit") int limit);
    Boolean lockMaintenanceMarker();
    Boolean shareMaintenanceMarker();
    Boolean lockDedup(@Param("context") String context);
    int eraseFailedSources(@Param("time") Instant time, @Param("limit") int limit);
    int eraseFailedTasks(@Param("time") Instant time, @Param("limit") int limit);
    int deleteSources(@Param("time") Instant time, @Param("limit") int limit);
    int deleteTasks(@Param("time") Instant time, @Param("limit") int limit);
    int deleteReplay(@Param("time") Instant time, @Param("limit") int limit);
    int deleteGuards(@Param("time") Instant time, @Param("limit") int limit);
    int deleteIndependentGuards(@Param("time") Instant time, @Param("limit") int limit);
}
