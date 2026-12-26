package org.las.log.project;

import java.time.Instant;
import java.util.UUID;
import org.las.log.api.pagination.ProtectedCursor;
import org.las.log.platform.AdminHistoryPage;
import org.las.log.platform.entry.EntryActor;
import org.las.log.platform.profile.PlatformProfileService;
import org.las.log.project.infrastructure.ManagedPersonProjectsMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

@Service
@ConditionalOnProperty(prefix = "laslog.onboarding", name = "enabled", havingValue = "true")
public final class ManagedPersonProjects {
    public record Participation(
            UUID projectId,
            String name,
            boolean owner,
            boolean participant,
            String lifecycle,
            Instant createdAt)
            implements AdminHistoryPage.Positioned {
        @Override
        public Instant positionTime() {
            return createdAt;
        }

        @Override
        public UUID positionId() {
            return projectId;
        }
    }

    private final PlatformProfileService profiles;
    private final ManagedPersonProjectsMapper mapper;
    private final ProtectedCursor cursors;

    public ManagedPersonProjects(
            PlatformProfileService profiles,
            ManagedPersonProjectsMapper mapper,
            ProtectedCursor cursors) {
        this.profiles = profiles;
        this.mapper = mapper;
        this.cursors = cursors;
    }

    public AdminHistoryPage<Participation> list(
            EntryActor actor, String selector, Integer limit, String cursor) {
        return profiles.managedRead(
                actor,
                selector,
                (caller, target) -> {
                    var id = target.principalId();
                    // Use current roster/owner records. These facts are not the target's effective
                    // authority.
                    return AdminHistoryPage.read(
                            cursors,
                            actor,
                            caller,
                            "MANAGED_PERSON_PROJECTS",
                            id.toString(),
                            limit,
                            cursor,
                            (after, size) -> mapper.list(id, after, size));
                });
    }
}
