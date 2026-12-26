package org.las.log.project;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.api.BusinessIds;
import org.las.log.platform.PlatformGate;
import org.las.log.platform.notification.ImmediateInbox;
import org.las.log.time.TimeAuthority;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/** Only the current phase is considered. Missed prior phases are never replayed. */
public final class ProjectTaskDeadlineReminders {
    private final ProjectTaskAlertMapper mapper;
    private final PlatformGate gate;
    private final ImmediateInbox inbox;
    private final TimeAuthority time;
    private final String issuer;
    private final TransactionTemplate transaction;

    public ProjectTaskDeadlineReminders(
            ProjectTaskAlertMapper mapper,
            PlatformGate gate,
            ImmediateInbox inbox,
            TimeAuthority time,
            String issuer,
            PlatformTransactionManager transactions) {
        this.mapper = mapper;
        this.gate = gate;
        this.inbox = inbox;
        this.time = time;
        this.issuer = issuer;
        transaction = new TransactionTemplate(transactions);
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public int runBatch(int limit) {
        if (limit < 1 || limit > 100) throw new IllegalArgumentException("Invalid reminder batch");
        return transaction.execute(
                tx -> {
                    // Task changes, project lifecycle, membership and suppression take this same
                    // gate.
                    if (!gate.exclusiveGate()) return 0;
                    Instant checked = now();
                    var pending = mapper.candidates(checked, limit);
                    int count = pending.size();
                    if (count == 0) return 0;
                    Instant at = now(), nextPhase = null;
                    var issues = new ArrayList<ProjectTaskAlertMapper.Issue>(count);
                    var notices = new ArrayList<ImmediateInbox.Intent>(count);
                    for (var source : pending) {
                        Instant boundary =
                                switch (source.phase()) {
                                    case 3 -> source.deadline().minus(Duration.ofDays(1));
                                    case 1 -> source.deadline();
                                    default -> null;
                                };
                        if (boundary != null && (nextPhase == null || boundary.isBefore(nextPhase)))
                            nextPhase = boundary;
                        String kind =
                                switch (source.phase()) {
                                    case 3 -> "PROJECT_TASK_DUE_3D";
                                    case 1 -> "PROJECT_TASK_DUE_1D";
                                    default -> "PROJECT_TASK_OVERDUE";
                                };
                        var event = BusinessIds.at(at);
                        issues.add(new ProjectTaskAlertMapper.Issue(source, event, kind));
                        notices.add(new ImmediateInbox.Intent(event, source.recipient(), kind));
                    }
                    // All phases share [checked, earliest next phase). Commit cannot overtake it.
                    requireWindow(checked, nextPhase, at);
                    if (nextPhase != null) time.before(nextPhase);
                    if (mapper.record(issues) != count
                            || mapper.systemAudit(issues, issuer, at, at.plus(Duration.ofDays(90)))
                                    != count)
                        throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
                    inbox.deliver(notices, at);
                    requireWindow(checked, nextPhase, now());
                    return count;
                });
    }

    private static void requireWindow(Instant checked, Instant nextPhase, Instant at) {
        if (at.isBefore(checked) || nextPhase != null && !at.isBefore(nextPhase))
            throw new ApiException(ApiErrorCode.STATE_CONFLICT);
    }

    private Instant now() {
        return time.instant().truncatedTo(ChronoUnit.MICROS);
    }
}
