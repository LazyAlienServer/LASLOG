package org.las.log.platform.governance;

import static org.las.log.api.ContentCommandChecks.required;

import java.time.Clock;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.TreeSet;
import java.util.UUID;
import org.las.log.api.BusinessIds;
import org.las.log.platform.PlatformJournal;
import org.las.log.platform.entry.EntryActor;
import org.las.log.platform.governance.infrastructure.GovernanceMapper;
import org.las.log.platform.governance.infrastructure.GovernanceMapper.Profile;

/** Applies a checked access change inside the caller's locked governance transaction. */
final class PlatformAccessTransition {
    record Change(
            PlatformAccessAction action,
            Profile before,
            PlatformAccessImpactPlan impact,
            boolean member,
            boolean suspended) {}

    private final GovernanceMapper mapper;
    private final PlatformJournal journal;
    private final PlatformResponsibilityRegistry responsibilities;
    private final Clock clock;

    PlatformAccessTransition(
            GovernanceMapper mapper,
            PlatformJournal journal,
            PlatformResponsibilityRegistry responsibilities,
            Clock clock) {
        this.mapper = mapper;
        this.journal = journal;
        this.responsibilities = responsibilities;
        this.clock = clock;
    }

    long apply(
            EntryActor actor,
            Change change,
            List<Profile> administrators,
            String reason,
            String requestId) {
        var before = change.before();
        UUID target = before.id();
        var action = change.action();
        var owned =
                change.impact().impacts().stream()
                        .filter(i -> !i.domain().equals("platform"))
                        .toList();
        var recipients = new TreeSet<>(responsibilities.apply(target, action, owned));
        var time = clock.instant().truncatedTo(ChronoUnit.MICROS);
        UUID event = BusinessIds.at(time);
        long revision = Math.addExact(mapper.lockGate().revision(), 1);
        var retainUntil = time.atOffset(ZoneOffset.UTC).plusYears(2).toInstant();
        if (action == PlatformAccessAction.DEMOTE && before.administrator()) {
            required(mapper.revoke(target));
            required(
                    mapper.recordChange(
                            new GovernanceMapper.Change(
                                    event,
                                    actor.issuer(),
                                    actor.subject(),
                                    target,
                                    before.issuer(),
                                    before.subject(),
                                    true,
                                    false,
                                    revision,
                                    time)));
            required(mapper.recordReason(event, reason, retainUntil));
        }
        required(mapper.accessState(target, change.member(), change.suspended()));
        required(mapper.advanceGate());
        required(
                mapper.recordAccessChange(
                        new GovernanceMapper.AccessChange(
                                event,
                                actor.issuer(),
                                actor.subject(),
                                target,
                                action.name(),
                                before.member(),
                                change.member(),
                                before.suspended(),
                                change.suspended(),
                                revision,
                                change.impact().digest(),
                                reason,
                                time,
                                retainUntil)));
        required(
                journal.audit(
                        new PlatformJournal.Audit(
                                event,
                                actor.issuer(),
                                actor.subject(),
                                "PLATFORM_" + action.name(),
                                target,
                                "SUCCEEDED",
                                "CHANGE_CONFIRMED",
                                before.member() ? "MEMBER" : "VISITOR",
                                change.member() ? "MEMBER" : "VISITOR",
                                requestId,
                                time,
                                retainUntil)));
        recipients.add(target);
        administrators.forEach(row -> recipients.add(row.id()));
        String kind =
                action == PlatformAccessAction.DEMOTE
                        ? "PLATFORM_MEMBERSHIP_REMOVED"
                        : "PLATFORM_ACCESS_CHANGED";
        for (var recipient : recipients) required(journal.publish(event, recipient, kind, time));
        return revision;
    }
}
