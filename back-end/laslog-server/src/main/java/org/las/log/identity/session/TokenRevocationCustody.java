package org.las.log.identity.session;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;
import java.util.Optional;
import org.las.log.identity.session.infrastructure.persistence.RevocationTaskMapper;
import org.las.log.identity.session.infrastructure.persistence.RevocationTaskMapper.Task;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/** Durable known-token execution custody; HTTP completion is not unknown-family cleanup. */
public final class TokenRevocationCustody {
    public record Registration(String id, String issuer, String clientId) { }
    public record Policy(Duration lease, int maxAttempts, Duration backoff, Duration maxBackoff,
                         Duration receiptRetention, Duration failedSecretRetention, int cleanupBatch) {
        public Policy {
            if (lease == null || lease.compareTo(Duration.ofSeconds(1)) < 0 || lease.compareTo(Duration.ofMinutes(5)) > 0
                    || maxAttempts < 1 || maxAttempts > 100 || backoff == null || backoff.isZero() || backoff.isNegative()
                    || maxBackoff == null || maxBackoff.compareTo(backoff) < 0 || receiptRetention == null
                    || failedSecretRetention == null || failedSecretRetention.isNegative()
                    || receiptRetention.isZero() || receiptRetention.isNegative()
                    || receiptRetention.compareTo(failedSecretRetention) < 0 || cleanupBatch < 1 || cleanupBatch > 1000) {
                throw new SecurityStateException();
            }
        }
    }
    public enum Outcome { ACKNOWLEDGED, RETRY, FAILED }
    private final RevocationTaskMapper mapper;
    private final TokenSnapshotCipher cipher;
    private final TransactionTemplate transaction;
    private final Clock clock;
    private final Policy policy;
    private final UUID encryptionGeneration = UUID.randomUUID();
    public TokenRevocationCustody(RevocationTaskMapper mapper, TokenSnapshotCipher cipher,
            PlatformTransactionManager transactions, Clock clock, Policy policy) {
        this.mapper = mapper; this.cipher = cipher; this.clock = clock; this.policy = policy;
        transaction = new TransactionTemplate(transactions);
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public UUID accept(Registration registration, String hint, String token) {
        validate(registration, hint, token);
        return safely(() -> transaction.execute(status -> {
            if(!Boolean.TRUE.equals(mapper.shareMaintenanceMarker())) throw new SecurityStateException();
            return acceptInside(registration, hint, token);
        }));
    }
    private UUID acceptInside(Registration registration, String hint, String token) {
        // Short per-registration/hint lock also serializes old/new key-ring duplicate matching.
        String context=registration.id().length()+":"+registration.id()+registration.issuer().length()+":"+registration.issuer()
                +registration.clientId().length()+":"+registration.clientId()+hint;
        if(!Boolean.TRUE.equals(mapper.lockDedup(context))) throw new SecurityStateException();
        // Prior keys stay available for matching until their receipts and ciphertext are retired.
        for (String key : cipher.keyIds().stream().sorted().toList()) {
            String digest = cipher.revocationDigest(key, registration.id(), registration.issuer(), registration.clientId(), hint, token);
            var existing = mapper.find(registration.id(), registration.issuer(), registration.clientId(), hint, key, digest);
            if (existing != null) return existing.taskId();
        }
        UUID id = UUID.randomUUID(); Instant time = now(); String key = cipher.activeKeyId();
        String digest = cipher.revocationDigest(key, registration.id(), registration.issuer(), registration.clientId(), hint, token);
        var snapshot = new TokenSnapshot(new TokenSnapshot.Token(token, time, null), null, java.util.Set.of());
        var encrypted = cipher.encrypt(encryptionGeneration, id, registration.id(), snapshot);
        var task = new Task(id, registration.id(), registration.issuer(), registration.clientId(), hint, key, digest,
                encryptionGeneration, encrypted.keyId(), encrypted.nonce(), encrypted.ciphertext(), "PENDING",0,time,null,null);
        if (mapper.insert(task,time) == 1) return id;
        var existing = mapper.find(registration.id(),registration.issuer(),registration.clientId(),hint,key,digest);
        if (existing == null) throw new SecurityStateException();
        return existing.taskId();
    }

    /** Import one durable custody source; no network call or source deletion before acceptance. */
    public boolean materialize(java.util.function.Function<String, Registration> registrations) {
        return safely(() -> transaction.execute(status -> {
            if(!Boolean.TRUE.equals(mapper.shareMaintenanceMarker())) throw new SecurityStateException();
            var source = mapper.lockSource(now()); if (source == null) return false;
            Registration registration;
            try { registration = registrations.apply(source.registrationId()); }
            catch(RuntimeException failure){registration=null;}
            if (registration == null || !source.registrationId().equals(registration.id())
                    || !source.issuer().equals(registration.issuer()) || source.clientId()==null
                    || !source.clientId().equals(registration.clientId())) {
                mapper.postponeSource(source.jobId(),now().plus(policy.backoff()),"CONFIG_UNAVAILABLE");return false;
            }
            TokenSnapshot snapshot;
            try { snapshot=cipher.decrypt(source.generation(), source.loginId(), source.registrationId(),
                    new EncryptedTokenSnapshot(source.keyId(),source.nonce(),source.ciphertext())); }
            catch(RuntimeException failure){mapper.postponeSource(source.jobId(),now().plus(policy.backoff()),"TOKEN_UNAVAILABLE");return false;}
            String hint = snapshot.refreshToken() == null ? "access_token" : "refresh_token";
            String token = snapshot.refreshToken() == null ? snapshot.accessToken().value() : snapshot.refreshToken().value();
            validate(registration,hint,token);
            UUID id = acceptInside(registration,hint,token);
            if (mapper.linkSource(source.jobId(),id) != 1) throw new SecurityStateException();
            mapper.propagate(id,source.jobId()); // touch only the source row already owned by this importer
            return true;
        }));
    }

    public Optional<Task> claim() {
        return safely(() -> transaction.execute(status -> {
            var row = mapper.lockDue(now()); if (row == null) return Optional.empty();
            Instant time = now();
            if (row.attempts() >= policy.maxAttempts()) {
                requireOne(mapper.exhaust(row.taskId(),time,time.plus(policy.receiptRetention()),time.plus(policy.failedSecretRetention())));
                return Optional.empty();
            }
            UUID lease = UUID.randomUUID(); Instant until = time.plus(policy.lease());
            requireOne(mapper.claim(row.taskId(),lease,until));
            return Optional.of(new Task(row.taskId(),row.registrationId(),row.issuer(),row.clientId(),row.tokenHint(),
                    row.digestKeyId(),row.tokenDigest(),row.encryptionGeneration(),row.keyId(),row.nonce(),row.ciphertext(),
                    "RUNNING",row.attempts()+1,row.nextAttemptAt(),lease,until));
        }));
    }
    public String token(Task task) {
        String token=cipher.decrypt(task.encryptionGeneration(),task.taskId(),task.registrationId(),
                new EncryptedTokenSnapshot(task.keyId(),task.nonce(),task.ciphertext())).accessToken().value();
        String digest=cipher.revocationDigest(task.digestKeyId(),task.registrationId(),task.issuer(),task.clientId(),task.tokenHint(),token);
        if(!java.security.MessageDigest.isEqual(digest.getBytes(java.nio.charset.StandardCharsets.US_ASCII),
                task.tokenDigest().getBytes(java.nio.charset.StandardCharsets.US_ASCII))) throw new SecurityStateException();
        return token;
    }
    public boolean record(Task task, Outcome outcome, String code) {
        if (code == null || !java.util.Set.of("HTTP_200","HTTP_4XX","HTTP_RETRY","NETWORK_UNAVAILABLE",
                "CONFIG_UNAVAILABLE","TOKEN_UNAVAILABLE").contains(code)) throw new SecurityStateException();
        return safely(() -> transaction.execute(status -> {
            var current=mapper.lockTask(task.taskId());
            if(current==null) return false;
            Instant time=now(); boolean terminal=outcome!=Outcome.RETRY || task.attempts()>=policy.maxAttempts();
            String state=outcome==Outcome.ACKNOWLEDGED?"ACKNOWLEDGED":terminal?"FAILED":"PENDING";
            Duration delay=policy.backoff();
            for(int i=1;i<task.attempts() && delay.compareTo(policy.maxBackoff())<0;i++) {
                delay=delay.compareTo(policy.maxBackoff().dividedBy(2))>0?policy.maxBackoff():delay.multipliedBy(2);
            }
            if (delay.compareTo(policy.maxBackoff())>0) delay=policy.maxBackoff();
            int changed=mapper.result(task.taskId(),task.leaseId(),time,state,code,time.plus(delay),
                    terminal?time.plus(policy.receiptRetention()):null,
                    "FAILED".equals(state)?time.plus(policy.failedSecretRetention()):null);
            return changed==1;
        }));
    }

    /** Bounded explicit maintenance, never drops PENDING/RUNNING or failed replay delivery. */
    public Map<String,Integer> cleanup() {
        return safely(() -> transaction.execute(status -> {
            int limit=policy.cleanupBatch();
            // Serialize expired guard deletion with establishment/startup; never invert guard→session.
            if (!Boolean.TRUE.equals(mapper.lockMaintenanceMarker())) throw new SecurityStateException();
            Instant time=now();
            int repaired=mapper.syncSources(limit);
            int sourceSecrets=mapper.eraseFailedSources(time,limit);
            int taskSecrets=mapper.eraseFailedTasks(time,limit);
            int sources=mapper.deleteSources(time,limit); int tasks=mapper.deleteTasks(time,limit);
            int replay=mapper.deleteReplay(time,limit); int guards=mapper.deleteGuards(time,limit);
            guards += mapper.deleteIndependentGuards(time,limit);
            return Map.of("sourceReceiptsRepaired",repaired,"sourceSecretsErased",sourceSecrets,"taskSecretsErased",taskSecrets,
                    "sourceReceiptsDeleted",sources,"taskReceiptsDeleted",tasks,"replayDeleted",replay,"guardsDeleted",guards);
        }));
    }
    private static void validate(Registration registration,String hint,String token) {
        if(registration==null || registration.id()==null || !registration.id().matches("[A-Za-z0-9._-]{1,128}")
                || registration.issuer()==null || registration.issuer().isBlank() || registration.issuer().length()>2048
                || registration.clientId()==null || registration.clientId().isBlank() || registration.clientId().length()>512
                || !java.util.Set.of("access_token","refresh_token").contains(hint) || token==null || token.isBlank()
                || token.length()>32768 || token.chars().anyMatch(Character::isISOControl)) throw new SecurityStateException();
    }
    private Instant now() { return clock.instant().truncatedTo(ChronoUnit.MICROS); }
    private static void requireOne(int changed) { if(changed!=1) throw new SecurityStateException(); }
    private static <T>T safely(java.util.function.Supplier<T> work) {
        try{return work.get();}catch(RuntimeException failure){throw new SecurityStateException();}
    }
}
