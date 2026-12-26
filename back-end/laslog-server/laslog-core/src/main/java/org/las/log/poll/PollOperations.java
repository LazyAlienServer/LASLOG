package org.las.log.poll;

import static org.las.log.api.ContentCommandChecks.*;
import static org.las.log.platform.ContentCommandAudit.retain;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Set;
import java.util.UUID;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.api.BusinessIds;
import org.las.log.authorization.AuthorizationSubjects;
import org.las.log.authorization.ContentAccess;
import org.las.log.platform.PlatformJournal;
import org.las.log.platform.entry.EntryActor;
import org.las.log.project.ProjectAuthority.InterventionContext;
import org.las.log.project.ProjectContentAccess;
import org.las.log.time.TimeAuthority;

/** Owns successful poll operation evidence. Command callers keep their existing transaction. */
public final class PollOperations {
    public record Receipt(
            UUID operationId,
            UUID pollId,
            String action,
            String outcome,
            String version,
            Instant acceptedAt) {}

    private static final int AUDIENCE_BATCH = 100;

    private final ContentAccess access;
    private final PollAuthority authority;
    private final PollMapper polls;
    private final PlatformJournal journal;
    private final AuthorizationSubjects facts;
    private final ProjectContentAccess projects;
    private final TimeAuthority time;

    public PollOperations(
            ContentAccess access,
            PollAuthority authority,
            PollMapper polls,
            PlatformJournal journal,
            AuthorizationSubjects facts,
            ProjectContentAccess projects,
            TimeAuthority time) {
        this.access = access;
        this.authority = authority;
        this.polls = polls;
        this.journal = journal;
        this.facts = facts;
        this.projects = projects;
        this.time = time;
    }

    Instant now() {
        return time.instant().truncatedTo(ChronoUnit.MICROS);
    }

    Receipt record(
            ContentAccess.Context c,
            PollMapper.Row row,
            String action,
            String reason,
            String request) {
        Instant at = now();
        UUID event = BusinessIds.at(at);
        required(polls.audit(event, row.pollId(), c.caller().id(), action, reason, at, retain(at)));
        required(
                journal.audit(
                        new PlatformJournal.Audit(
                                event,
                                c.actor().issuer(),
                                c.actor().subject(),
                                action,
                                row.pollId(),
                                "SUCCEEDED",
                                "CHANGE_CONFIRMED",
                                null,
                                null,
                                request,
                                at,
                                retain(at))));
        if (action.equals("POLL_CLOSE") || action.equals("POLL_EXTEND"))
            PollNotices.participants(polls, journal, row.pollId(), event, action, at);
        if (action.equals("POLL_CANCEL")
                || action.equals("POLL_OPEN")
                        && (row.outcomeType().equals("DECISION") || row.notifyEligible()))
            notifyAudience(row, event, action, at);
        return new Receipt(
                event, row.pollId(), action, "SUCCEEDED", Long.toString(row.version()), at);
    }

    private void notifyAudience(PollMapper.Row row, UUID event, String action, Instant at) {
        UUID after = null;
        boolean opening = action.equals("POLL_OPEN");
        var recipients = new ArrayList<UUID>(AUDIENCE_BATCH);
        for (; ; ) {
            var batch = facts.activeProfilesAfter(after, AUDIENCE_BATCH);
            for (var candidate : batch) {
                if (!authority.audience(candidate, row)) continue;
                if (opening) {
                    try {
                        authority.vote(candidate, row);
                    } catch (ApiException denied) {
                        if (denied.code() == ApiErrorCode.ACCESS_DENIED
                                || denied.code() == ApiErrorCode.RESOURCE_NOT_FOUND
                                || denied.code() == ApiErrorCode.SERVER_BANNED) continue;
                        throw denied;
                    }
                }
                recipients.add(candidate.id());
            }
            PollNotices.publish(journal, event, recipients, action, at);
            if (batch.size() < AUDIENCE_BATCH) return;
            recipients.clear();
            after = batch.getLast().id();
        }
    }

    void interventionNotice(
            ContentAccess.Context c,
            PollMapper.Row row,
            Receipt receipt,
            InterventionContext intervention) {
        if (intervention == null) return;
        Instant at = now();
        String reason = intervention.context() + ": " + intervention.reason();
        required(
                polls.audit(
                        BusinessIds.at(at),
                        row.pollId(),
                        c.caller().id(),
                        "POLL_INTERVENTION",
                        reason,
                        at,
                        retain(at)));
        PollNotices.publish(
                journal,
                receipt.operationId(),
                projects.owners(row.projectId()),
                "POLL_INTERVENTION",
                receipt.acceptedAt());
    }

    Receipt saved(ContentAccess.Context c, Receipt receipt, String key, String fingerprint) {
        required(
                polls.operationInsert(
                        new PollMapper.Operation(
                                receipt.operationId(),
                                c.caller().id(),
                                receipt.pollId(),
                                receipt.action(),
                                receipt.outcome(),
                                Long.parseLong(receipt.version()),
                                receipt.acceptedAt(),
                                retain(receipt.acceptedAt()))));
        required(
                polls.keyInsert(
                        c.caller().id(),
                        hash(key),
                        receipt.operationId(),
                        fingerprint,
                        receipt.acceptedAt()));
        return receipt;
    }

    Receipt replay(ContentAccess.Context c, String key, String fingerprint) {
        validKey(key);
        String keyHash = hash(key);
        if (!polls.keyLock(c.caller().id(), keyHash)) unavailable();
        var prior = polls.key(c.caller().id(), keyHash);
        if (prior == null) return null;
        if (prior.fingerprint() == null
                || !now().isBefore(prior.replayUntil())
                || !prior.fingerprint().equals(fingerprint))
            throw new ApiException(ApiErrorCode.IDEMPOTENCY_CONFLICT);
        time.before(prior.replayUntil());
        return receipt(c, retainedOperation(c, prior.operationId()));
    }

    public Receipt operation(EntryActor actor, UUID id) {
        return access.withUnreadyCaller(actor, c -> inspect(c, id));
    }

    public Receipt byKey(EntryActor actor, String key) {
        validKey(key);
        return access.withUnreadyCaller(
                actor,
                c -> {
                    var saved = polls.key(c.caller().id(), hash(key));
                    if (saved == null || saved.operationId() == null) missing();
                    return inspect(c, saved.operationId());
                });
    }

    private Receipt inspect(ContentAccess.Context c, UUID id) {
        var op = retainedOperation(c, id);
        if (!op.action().equals("POLL_BALLOT_WITHDRAWN")) access.requireReady(c);
        return receipt(c, op);
    }

    private PollMapper.Operation retainedOperation(ContentAccess.Context c, UUID id) {
        var op = polls.operation(id, c.caller().id());
        if (op == null || !now().isBefore(op.retainUntil())) missing();
        return op;
    }

    private Receipt receipt(ContentAccess.Context c, PollMapper.Operation op) {
        if (op.pollId() == null) {
            if (!Set.of("POLL_BALLOT_SUBMITTED", "POLL_BALLOT_WITHDRAWN").contains(op.action()))
                missing();
        } else if (!op.action().equals("POLL_DRAFT_DELETED")) {
            authority.read(c.caller(), op.pollId());
        }
        return new Receipt(
                op.operationId(),
                op.pollId(),
                op.action(),
                op.outcome(),
                op.version().toString(),
                op.acceptedAt());
    }
}
