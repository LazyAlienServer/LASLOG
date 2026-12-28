package org.las.log.work;

import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.api.ResourceReader;
import org.las.log.reference.ReferenceBacklinks;
import org.las.log.reference.ReferenceKey;
import org.las.log.reference.ReferenceMarkdown;
import org.las.log.reference.ReferenceProjection;
import org.las.log.reference.ReferenceResolver;
import org.las.log.reference.ReferenceSource;
import org.las.log.time.TimeAuthority;

public final class WorkReferenceOwner implements ReferenceResolver.Owner, ReferenceBacklinks.Owner {
    private final WorkAuthority authority;
    private final WorkMapper works;
    private final TimeAuthority time;

    public WorkReferenceOwner(WorkAuthority authority, WorkMapper works, TimeAuthority time) {
        this.authority = authority;
        this.works = works;
        this.time = time;
    }

    @Override
    public ReferenceKey.Kind kind() {
        return ReferenceKey.Kind.WORK;
    }

    @Override
    public List<ReferenceProjection> readTargets(ResourceReader reader, Set<UUID> ids) {
        if (ids.isEmpty()) return List.of();
        return qualified(() -> readable(reader, ids)).stream().map(this::projection).toList();
    }

    @Override
    public ReferenceSource.Field field() {
        return ReferenceSource.Field.WORK_BODY;
    }

    @Override
    public List<ReferenceBacklinks.Link> readableSources(
            ResourceReader reader, ReferenceKey target, UUID after, int limit) {
        return qualified(
                        () ->
                                works.referenceSources(
                                        target,
                                        after,
                                        limit,
                                        reader.id(),
                                        reader.member(),
                                        reader.member() && reader.administrator(),
                                        time.instant()))
                .stream()
                .map(
                        row ->
                                new ReferenceBacklinks.Link(
                                        field(), row.workId(), null, row.work().title()))
                .toList();
    }

    private List<WorkMapper.Access> qualified(Supplier<List<WorkMapper.Access>> read) {
        var initial = read.get();
        var parents =
                initial.stream()
                        .map(row -> row.work().projectId())
                        .filter(Objects::nonNull)
                        .distinct()
                        .sorted()
                        .toList();
        var keys = initial.stream().map(WorkMapper.Access::workId).toList();
        if ((!parents.isEmpty() && works.lockReadParents(parents).size() != parents.size())
                || (!keys.isEmpty() && works.lockReadWorks(keys).size() != keys.size())) conflict();
        if (!initial.equals(read.get())) conflict();
        for (var row : initial) authority.deadline(row);
        return initial;
    }

    private ReferenceProjection projection(WorkMapper.Access row) {
        var work = row.work();
        return new ReferenceProjection(
                kind(),
                row.workId(),
                work.projectId(),
                work.title(),
                ReferenceMarkdown.stripForSummary(work.summary()),
                work.state(),
                null);
    }

    private List<WorkMapper.Access> readable(ResourceReader reader, Set<UUID> ids) {
        return works.referenceTargets(
                ids,
                reader.id(),
                reader.member(),
                reader.member() && reader.administrator(),
                time.instant());
    }

    private static void conflict() {
        throw new ApiException(ApiErrorCode.STATE_CONFLICT);
    }
}
