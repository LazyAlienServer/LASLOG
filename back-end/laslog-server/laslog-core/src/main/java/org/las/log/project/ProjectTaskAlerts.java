package org.las.log.project;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.platform.entry.EntryActor;

/** A compact projection of the current assignee's authorized tasks, not an inbox. */
public final class ProjectTaskAlerts {
    public record Item(UUID projectId, UUID taskId, String title, Instant deadline) {}

    public record Summary(
            long total, long dueSoon, long overdue, List<Item> nearest, List<Item> overdueItems) {}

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
                    var rows = mapper.summary(caller.id(), caller.facts().member(), at);
                    var counts = rows.getFirst();
                    var nearest = new ArrayList<Item>(3);
                    var overdue = new ArrayList<Item>(3);
                    for (var row : rows) {
                        if (row.taskId() == null) continue;
                        (row.overdueItem() ? overdue : nearest)
                                .add(
                                        new Item(
                                                row.projectId(),
                                                row.taskId(),
                                                row.title(),
                                                row.deadline()));
                    }
                    var snapshot =
                            new Snapshot(
                                    at,
                                    counts.validUntil(),
                                    new Summary(
                                            counts.total(),
                                            counts.dueSoon(),
                                            counts.overdue(),
                                            List.copyOf(nearest),
                                            List.copyOf(overdue)));
                    snapshot.requireCurrent(access.now());
                    if (snapshot.validUntil() != null) access.before(snapshot.validUntil());
                    return snapshot;
                });
    }
}
