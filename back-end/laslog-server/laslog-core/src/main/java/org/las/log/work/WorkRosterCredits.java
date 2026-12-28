package org.las.log.work;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.las.log.authorization.AuthorizationSubjects.Facts;
import org.las.log.project.ProjectRosterCredits;

/** Reuses the work catalogue's own read predicate, never the project roster's visibility alone. */
public final class WorkRosterCredits implements ProjectRosterCredits {
    private final WorkMapper works;

    public WorkRosterCredits(WorkMapper works) {
        this.works = works;
    }

    @Override
    public Map<UUID, Long> count(UUID project, Facts subject, List<UUID> participants, Instant at) {
        var rows =
                works.rosterCredits(
                        project,
                        subject.id(),
                        subject.issuer(),
                        subject.member(),
                        subject.member() && subject.administrator(),
                        participants,
                        at);
        if (rows.isEmpty()) return Map.of();
        var result = new HashMap<UUID, Long>();
        for (var row : rows) result.put(row.principalId(), row.count());
        return result;
    }
}
