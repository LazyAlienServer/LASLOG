package org.las.log.reference;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.api.ResourceReader;
import org.las.log.time.TimeAuthority;

public final class PlanningReferenceOwner
        implements ReferenceResolver.Owner, ReferenceBacklinks.Owner {
    private final ReferenceKey.Kind kind;
    private final ReferenceSource.Field source;
    private final PlanningReferenceMapper rows;
    private final TimeAuthority time;

    public PlanningReferenceOwner(
            ReferenceKey.Kind kind, PlanningReferenceMapper rows, TimeAuthority time) {
        this.kind = kind;
        this.rows = rows;
        this.time = time;
        this.source =
                switch (kind) {
                    case TASK -> ReferenceSource.Field.TASK_DESCRIPTION;
                    case STAGE -> ReferenceSource.Field.STAGE_DESCRIPTION;
                    case MILESTONE -> ReferenceSource.Field.MILESTONE_DESCRIPTION;
                    default -> throw new IllegalArgumentException("Not a planning resource");
                };
    }

    @Override
    public ReferenceKey.Kind kind() {
        return kind;
    }

    @Override
    public ReferenceSource.Field field() {
        return source;
    }

    @Override
    public List<ReferenceProjection> readTargets(ResourceReader reader, Set<UUID> ids) {
        if (ids.isEmpty()) return List.of();
        return page(reader, ids, null, null, 0).stream()
                .map(
                        row ->
                                new ReferenceProjection(
                                        kind,
                                        row.id(),
                                        row.projectId(),
                                        row.title(),
                                        null,
                                        row.state(),
                                        null))
                .toList();
    }

    @Override
    public List<ReferenceBacklinks.Link> readableSources(
            ResourceReader reader, ReferenceKey target, UUID after, int limit) {
        return page(reader, null, target, after, limit).stream()
                .map(
                        row ->
                                new ReferenceBacklinks.Link(
                                        source, row.id(), row.projectId(), row.title()))
                .toList();
    }

    private List<PlanningReferenceMapper.Row> page(
            ResourceReader reader, Set<UUID> ids, ReferenceKey target, UUID after, int limit) {
        if (!reader.entered() || !reader.member() || reader.terminal() || reader.suspended())
            return List.of();
        var initial =
                rows.page(
                        kind,
                        reader.id(),
                        true,
                        reader.administrator(),
                        time.instant(),
                        ids,
                        target,
                        after,
                        limit);
        if (!initial.equals(
                rows.page(
                        kind,
                        reader.id(),
                        true,
                        reader.administrator(),
                        time.instant(),
                        ids,
                        target,
                        after,
                        limit))) {
            throw new ApiException(ApiErrorCode.STATE_CONFLICT);
        }
        for (var row : initial) if (row.until() != null) time.before(row.until());
        return initial;
    }
}
