package org.las.log.work;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.api.pagination.ProtectedCursor;
import org.las.log.platform.AdminHistoryPage;
import org.las.log.platform.entry.EntryActor;
import org.las.log.platform.profile.PlatformProfileService;
import org.las.log.time.TimeAuthority;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

@Service
@ConditionalOnProperty(prefix = "laslog.onboarding", name = "enabled", havingValue = "true")
public final class ManagedPersonWorks {
    public record Publication(
            UUID workId,
            String title,
            boolean publishedBy,
            boolean author,
            boolean contributor,
            Instant createdAt) {}

    private final PlatformProfileService profiles;
    private final ManagedPersonWorksMapper mapper;
    private final WorkMapper works;
    private final ProtectedCursor cursors;
    private final TimeAuthority time;

    public ManagedPersonWorks(
            PlatformProfileService profiles,
            ManagedPersonWorksMapper mapper,
            WorkMapper works,
            ProtectedCursor cursors,
            TimeAuthority time) {
        this.profiles = profiles;
        this.mapper = mapper;
        this.works = works;
        this.cursors = cursors;
        this.time = time;
    }

    public AdminHistoryPage<Publication> list(
            EntryActor actor, String selector, Integer limit, String cursor) {
        return profiles.managedRead(
                actor,
                selector,
                (caller, target) -> {
                    var id = target.principalId();
                    var page =
                            AdminHistoryPage.read(
                                    cursors,
                                    actor,
                                    caller,
                                    "MANAGED_PERSON_WORKS",
                                    id.toString(),
                                    limit,
                                    cursor,
                                    (after, size) -> {
                                        Instant at = time.instant();
                                        var initial = mapper.list(id, at, after, size);
                                        if (initial.isEmpty()) return initial;
                                        var parents =
                                                initial.stream()
                                                        .map(
                                                                ManagedPersonWorksMapper.Row
                                                                        ::projectId)
                                                        .filter(Objects::nonNull)
                                                        .distinct()
                                                        .sorted()
                                                        .toList();
                                        var candidates =
                                                initial.stream()
                                                        .map(ManagedPersonWorksMapper.Row::workId)
                                                        .sorted()
                                                        .toList();
                                        if ((!parents.isEmpty()
                                                        && works.lockReadParents(parents).size()
                                                                != parents.size())
                                                || works.lockReadWorks(candidates).size()
                                                        != candidates.size()
                                                || !initial.equals(
                                                        mapper.list(id, at, after, size)))
                                            throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                                        return initial;
                                    });
                    page.items().stream()
                            .map(ManagedPersonWorksMapper.Row::evidenceUntil)
                            .filter(Objects::nonNull)
                            .min(Instant::compareTo)
                            .ifPresent(time::before);
                    return new AdminHistoryPage<>(
                            page.items().stream()
                                    .map(
                                            row ->
                                                    new Publication(
                                                            row.workId(),
                                                            row.title(),
                                                            row.evidenceUntil() != null,
                                                            row.author(),
                                                            row.contributor(),
                                                            row.createdAt()))
                                    .toList(),
                            page.nextCursor());
                });
    }
}
