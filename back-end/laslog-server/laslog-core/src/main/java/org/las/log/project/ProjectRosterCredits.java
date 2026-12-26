package org.las.log.project;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Work-owned count of readable published credits for an already authorized roster page. */
public interface ProjectRosterCredits {
    Map<UUID, Long> count(
            UUID project,
            org.las.log.authorization.AuthorizationSubjects.Facts subject,
            List<UUID> participants,
            Instant at);
}
