package org.las.log.work;

import static org.las.log.api.ContentCommandChecks.*;
import static org.las.log.platform.ContentCommandAudit.retain;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.*;
import java.util.*;
import org.las.log.api.*;
import org.las.log.authorization.ContentAccess;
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

    public WorkCommands(
            WorkOperationMapper operations,
            WorkAuditMapper audit,
            WorkMapper works,
            PlatformJournal journal,
            TimeAuthority time) {
        this.operations = operations;
        this.audit = audit;
        this.works = works;
        this.journal = journal;
        this.time = time;
    }

    public Receipt replay(ContentAccess.Context c, String key, String fingerprint) {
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

    public Receipt byKey(ContentAccess.Context c, String key) {
        validKey(key);
        var saved = operations.key(c.caller().id(), hash(key));
        if (saved == null || saved.operationId() == null) missing();
        return receipt(operation(c, saved.operationId()), true);
    }

    public Receipt byId(ContentAccess.Context c, UUID id) {
        return receipt(operation(c, id), true);
    }

    private WorkOperationMapper.Operation operation(ContentAccess.Context c, UUID id) {
        var row = operations.operation(id, c.caller().id());
        if (row == null || !now().isBefore(row.retainUntil())) missing();
        time.before(row.retainUntil());
        return row;
    }

    public Receipt store(
            ContentAccess.Context c,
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
            ContentAccess.Context c,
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

}
