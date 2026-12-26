package org.las.log.poll;

import static org.las.log.api.ContentCommandChecks.*;
import static org.las.log.platform.ContentCommandAudit.retain;

import java.time.Instant;
import java.util.*;
import org.las.log.bulletin.BulletinText;
import org.las.log.api.*;
import org.las.log.api.pagination.ProtectedCursor;
import org.las.log.authorization.ContentAccess;
import org.las.log.identity.session.PasswordEvidenceCustody;
import org.las.log.platform.audit.ContentInvestigationAudit;
import org.las.log.platform.entry.EntryActor;
import org.las.log.time.TimeAuthority;
import org.las.log.work.*;

/** Exact subject evidence, never ordinary manager authority or incident-preservation write. */
public final class PollInvestigationService {
    public record Evidence(
            UUID ballotId,
            String state,
            boolean abstention,
            List<UUID> optionIds,
            Instant acceptedAt,
            Instant endedAt) {}

    public record Page(List<Evidence> items, String nextCursor) {}

    private final ContentAccess access;
    private final PollMapper polls;
    private final PollInvestigationMapper evidence;
    private final PasswordEvidenceCustody passwords;
    private final ContentInvestigationAudit audit;
    private final TimeAuthority time;
    private final ProtectedCursor cursors;

    public PollInvestigationService(
            ContentAccess access,
            PollMapper polls,
            PollInvestigationMapper evidence,
            PasswordEvidenceCustody passwords,
            ContentInvestigationAudit audit,
            TimeAuthority time,
            ProtectedCursor cursors) {
        this.access = access;
        this.polls = polls;
        this.evidence = evidence;
        this.passwords = passwords;
        this.audit = audit;
        this.time = time;
        this.cursors = cursors;
    }

    public Page inspect(
            EntryActor actor,
            UUID poll,
            UUID subject,
            String reason,
            boolean confirmed,
            Integer requested,
            String cursor,
            String request) {
        return audit.attempt(
                actor,
                "POLL",
                poll,
                subject,
                null,
                reason,
                request,
                () -> {
                    confirmed(confirmed);
                    BulletinText.plain(reason);
                    if (reason.isBlank()) invalid();
                    int limit = PageParameters.of(requested, cursor).limit();
                    return access.withCaller(
                            actor,
                            List.of(),
                            c -> {
                                if (!ContentAccess.platform(c))
                                    throw new ApiException(ApiErrorCode.ACCESS_DENIED);
                                return passwords.withRecent(
                                        actor.login(),
                                        () -> {
                                            var row = polls.lock(poll);
                                            if (row == null || !row.privacy().equals("PROTECTED"))
                                                missing();
                                            Instant at = time.instant();
                                            var binding =
                                                    new ProtectedCursor.Context(
                                                            "POLL_PROTECTED_EVIDENCE",
                                                            c.caller().id(),
                                                            actor.login().loginId(),
                                                            c.proof().generation(),
                                                            poll.toString(),
                                                            subject.toString(),
                                                            "BALLOT_ASC",
                                                            limit);
                                            var page =
                                                    cursor == null
                                                            ? cursors.first(binding)
                                                            : cursors.read(binding, cursor);
                                            var records =
                                                    evidence.retained(
                                                            poll,
                                                            subject,
                                                            at,
                                                            page.lastId(),
                                                            limit + 1);
                                            String next = null;
                                            if (records.size() > limit) {
                                                records = records.subList(0, limit);
                                                next =
                                                        cursors.next(
                                                                binding,
                                                                page,
                                                                "BALLOT",
                                                                records.getLast().ballotId());
                                            }
                                            if (records.isEmpty()) missing();
                                            var result = new ArrayList<Evidence>(records.size());
                                            for (var ballot : records) {
                                                if (ballot.state().equals("CURRENT")
                                                        && row.closedAt() != null)
                                                    time.before(retain(row.closedAt()));
                                                if (ballot.historyUntil() != null)
                                                    time.before(ballot.historyUntil());
                                                if (ballot.associationUntil() != null)
                                                    time.before(ballot.associationUntil());
                                                result.add(
                                                        new Evidence(
                                                                ballot.ballotId(),
                                                                ballot.state(),
                                                                ballot.abstention(),
                                                                List.copyOf(
                                                                        polls.choices(
                                                                                ballot.ballotId())),
                                                                ballot.acceptedAt(),
                                                                ballot.endedAt()));
                                            }
                                            audit.success(
                                                    actor,
                                                    c.caller().id(),
                                                    "POLL",
                                                    poll,
                                                    subject,
                                                    null,
                                                    reason,
                                                    request,
                                                    at);
                                            return new Page(List.copyOf(result), next);
                                        });
                            });
                });
    }
}
