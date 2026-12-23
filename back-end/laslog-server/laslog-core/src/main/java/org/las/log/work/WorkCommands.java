package org.las.log.work;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.*;
import java.util.*;
import org.las.log.api.*;
import org.las.log.platform.PlatformJournal;
import org.las.log.project.ProjectAuthority.InterventionContext;
import org.las.log.time.TimeAuthority;

/** Minimum durable receipts, actor/key non-reuse and same-transaction effects. */
public final class WorkCommands {
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Receipt(
            UUID operationId,
            UUID workId,
            String action,
            UUID targetId,
            String outcome,
            Instant acceptedAt,
            boolean repeated,
            String workVersion,
            String filesVersion) {}

    private final WorkOperationMapper operations;
    private final WorkAuditMapper audit;
    private final WorkMapper works;
    private final PlatformJournal journal;
    private final TimeAuthority time;
    private final org.springframework.transaction.support.TransactionTemplate failureTx;

    public WorkCommands(
            WorkOperationMapper operations,
            WorkAuditMapper audit,
            WorkMapper works,
            PlatformJournal journal,
            TimeAuthority time,
            org.springframework.transaction.PlatformTransactionManager transactions) {
        this.operations = operations;
        this.audit = audit;
        this.works = works;
        this.journal = journal;
        this.time = time;
        failureTx = new org.springframework.transaction.support.TransactionTemplate(transactions);
        failureTx.setPropagationBehavior(
                org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public <T> T mutation(
            org.las.log.platform.entry.EntryActor actor,
            UUID target,
            String action,
            String request,
            java.util.function.Supplier<T> operation) {
        try {
            return operation.get();
        } catch (ApiException failure) {
            failed(actor, target, action, request, failure.code());
            throw failure;
        } catch (org.las.log.identity.access.SsoStateUnavailableException failure) {
            failed(actor, target, action, request, ApiErrorCode.SSO_STATE_UNAVAILABLE);
            throw failure;
        } catch (org.las.log.identity.session.SecurityStateException failure) {
            failed(actor, target, action, request, ApiErrorCode.AUTHENTICATION_STATE_UNAVAILABLE);
            throw failure;
        } catch (org.springframework.dao.DataAccessException failure) {
            failed(actor, target, action, request, ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
            throw failure;
        } catch (RuntimeException failure) {
            failed(actor, target, action, request, ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        }
    }

    private void failed(
            org.las.log.platform.entry.EntryActor actor,
            UUID target,
            String action,
            String request,
            ApiErrorCode code) {
        failureTx.executeWithoutResult(
                status -> {
                    Instant at = time.instant().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
                    required(
                            journal.audit(
                                    new PlatformJournal.Audit(
                                            BusinessIds.at(at),
                                            actor.issuer(),
                                            actor.subject(),
                                            action,
                                            target,
                                            code.status() >= 500 ? "UNAVAILABLE" : "DENIED",
                                            code.publicCode(),
                                            null,
                                            null,
                                            request,
                                            at,
                                            retain(at))));
                });
    }

    public Receipt replay(WorkAccess.Context c, String key, String fingerprint) {
        validKey(key);
        if (!operations.keyLock(c.caller().id(), key)) unavailable();
        var saved = operations.key(c.caller().id(), hash(key));
        if (saved == null) return null;
        if (saved.fingerprint() == null
                || !now().isBefore(saved.replayUntil())
                || !saved.fingerprint().equals(fingerprint))
            throw new ApiException(ApiErrorCode.IDEMPOTENCY_CONFLICT);
        time.before(saved.replayUntil());
        return receipt(operation(c, saved.operationId()), true);
    }

    public Receipt byKey(WorkAccess.Context c, String key) {
        validKey(key);
        var saved = operations.key(c.caller().id(), hash(key));
        if (saved == null || saved.operationId() == null) missing();
        return receipt(operation(c, saved.operationId()), true);
    }

    public Receipt byId(WorkAccess.Context c, UUID id) {
        return receipt(operation(c, id), true);
    }

    private WorkOperationMapper.Operation operation(WorkAccess.Context c, UUID id) {
        var row = operations.operation(id, c.caller().id());
        if (row == null || !now().isBefore(row.retainUntil())) missing();
        time.before(row.retainUntil());
        return row;
    }

    public Receipt store(
            WorkAccess.Context c,
            UUID work,
            String action,
            UUID target,
            String outcome,
            Long version,
            Long files,
            String key,
            String fingerprint) {
        Instant at = now();
        var row =
                new WorkOperationMapper.Operation(
                        BusinessIds.at(at),
                        c.caller().id(),
                        work,
                        target,
                        action,
                        outcome,
                        at,
                        retain(at),
                        version,
                        files);
        required(operations.insert(row));
        required(
                operations.keyInsert(
                        c.caller().id(), hash(key), row.operationId(), fingerprint, at));
        return receipt(row, false);
    }

    public void record(
            WorkAccess.Context c,
            WorkMapper.Row before,
            WorkMapper.Row after,
            String action,
            UUID target,
            InterventionContext intervention,
            String request,
            boolean notify,
            Collection<UUID> related) {
        Instant at = now();
        UUID event = BusinessIds.at(at);
        String reason =
                intervention == null
                        ? "CHANGE_CONFIRMED"
                        : intervention.context() + ": " + intervention.reason();
        required(
                audit.insert(
                        new WorkAuditMapper.Change(
                                event,
                                before.workId(),
                                before.ownerType(),
                                before.ownerId(),
                                c.caller().id(),
                                action,
                                target,
                                "SUCCEEDED",
                                reason,
                                before.state(),
                                after == null ? null : after.state(),
                                after == null ? null : after.version(),
                                after == null ? null : after.filesVersion(),
                                at,
                                retain(at))));
        required(
                journal.audit(
                        new PlatformJournal.Audit(
                                event,
                                c.actor().issuer(),
                                c.actor().subject(),
                                action,
                                before.workId(),
                                "SUCCEEDED",
                                intervention == null ? "CHANGE_CONFIRMED" : "PLATFORM_INTERVENTION",
                                null,
                                null,
                                request,
                                at,
                                retain(at))));
        var recipients = new TreeSet<UUID>();
        if (notify || intervention != null) recipients.addAll(works.recipients(before.workId()));
        recipients.addAll(related);
        for (UUID recipient : recipients) required(journal.publish(event, recipient, action, at));
    }

    public Instant now() {
        return time.instant().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
    }

    public static Instant retain(Instant at) {
        return at.atOffset(ZoneOffset.UTC).plusYears(2).toInstant();
    }

    public static String hash(Object... fields) {
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            for (Object field : fields) {
                digest.update((byte) (field == null ? 0 : 1));
                if (field != null) {
                    byte[] bytes = field.toString().getBytes(StandardCharsets.UTF_8);
                    int n = bytes.length;
                    digest.update((byte) (n >>> 24));
                    digest.update((byte) (n >>> 16));
                    digest.update((byte) (n >>> 8));
                    digest.update((byte) n);
                    digest.update(bytes);
                }
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    public static void validKey(String key) {
        if (key == null || !key.matches("[A-Za-z0-9._:-]{8,128}")) invalid();
    }

    public static void confirmed(boolean value) {
        if (!value) invalid();
    }

    public static void version(long actual, long expected, String match) {
        if (expected < 0) invalid();
        new ResourceVersion(actual).requireIfMatch(match);
        if (actual != expected) throw new ApiException(ApiErrorCode.PRECONDITION_FAILED);
    }

    private static Receipt receipt(WorkOperationMapper.Operation row, boolean repeated) {
        return new Receipt(
                row.operationId(),
                row.workId(),
                row.action(),
                row.targetId(),
                row.outcome(),
                row.acceptedAt(),
                repeated,
                row.workVersion() == null ? null : row.workVersion().toString(),
                row.filesVersion() == null ? null : row.filesVersion().toString());
    }

    public static void required(int count) {
        if (count != 1) unavailable();
    }

    public static void invalid() {
        throw new ApiException(ApiErrorCode.INVALID_REQUEST);
    }

    public static void missing() {
        throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
    }

    public static void unavailable() {
        throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }
}
