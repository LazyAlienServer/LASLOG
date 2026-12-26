package org.las.log.project;

import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.platform.entry.EntryActor;

/** A compact projection of the current assignee's authorized tasks, not an inbox. */
public final class ProjectTaskAlerts {
    private static final ZoneId COMMUNITY_DAY = ZoneId.of("Asia/Shanghai");
    private static final Bucket[] BUCKETS = Bucket.values();

    public enum Bucket {
        OVERDUE,
        TODAY,
        UPCOMING,
        UNDATED_IN_PROGRESS,
        OTHER
    }

    public record Item(
            UUID projectId,
            UUID taskId,
            String title,
            String projectName,
            ProjectTaskQueries.State state,
            Instant deadline,
            Bucket bucket,
            boolean hasUnfinishedPrerequisite) {}

    public record Summary(long total, long dueSoon, long overdue, List<Item> items) {}

    public record Snapshot(Instant asOf, Instant validUntil, Summary summary) {
        public void requireCurrent(Instant at) {
            if (at.isBefore(asOf) || (validUntil != null && !at.isBefore(validUntil)))
                throw new ApiException(ApiErrorCode.STATE_CONFLICT);
        }
    }

    private final ProjectTaskAccess access;
    private final ProjectTaskAlertMapper mapper;

    ProjectTaskAlerts(ProjectTaskAccess access, ProjectTaskAlertMapper mapper) {
        this.access = access;
        this.mapper = mapper;
    }

    public Snapshot mine(EntryActor actor) {
        return access.run(
                actor,
                false,
                caller -> {
                    Instant at = access.now();
                    Instant tomorrow =
                            at.atZone(COMMUNITY_DAY)
                                    .toLocalDate()
                                    .plusDays(1)
                                    .atStartOfDay(COMMUNITY_DAY)
                                    .toInstant();
                    var rows = mapper.summary(caller.id(), caller.facts().member(), at, tomorrow);
                    var counts = rows.getFirst();
                    var items = new ArrayList<Item>(rows.size());
                    for (var row : rows) {
                        if (row.taskId() == null) continue;
                        items.add(
                                new Item(
                                        row.projectId(),
                                        row.taskId(),
                                        row.title(),
                                        row.projectName(),
                                        ProjectTaskQueries.State.valueOf(row.state()),
                                        row.deadline(),
                                        BUCKETS[row.bucket()],
                                        row.hasUnfinishedPrerequisite()));
                    }
                    var snapshot =
                            new Snapshot(
                                    at,
                                    counts.validUntil(),
                                    new Summary(
                                            counts.total(),
                                            counts.dueSoon(),
                                            counts.overdue(),
                                            List.copyOf(items)));
                    snapshot.requireCurrent(access.now());
                    if (snapshot.validUntil() != null) access.before(snapshot.validUntil());
                    return snapshot;
                });
    }
}
