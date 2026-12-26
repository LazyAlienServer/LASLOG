package org.las.log.project;

import java.util.List;
import java.util.Set;
import java.util.UUID;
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

public final class ProjectReferenceOwner
        implements ReferenceResolver.Owner, ReferenceBacklinks.Owner {
    private final ProjectMapper projects;
    private final TimeAuthority time;

    public ProjectReferenceOwner(ProjectMapper projects, TimeAuthority time) {
        this.projects = projects;
        this.time = time;
    }

    @Override
    public ReferenceKey.Kind kind() {
        return ReferenceKey.Kind.PROJECT;
    }

    @Override
    public List<ReferenceProjection> readTargets(ResourceReader reader, Set<UUID> ids) {
        if (ids.isEmpty() || !reader.entered() || reader.terminal() || reader.suspended())
            return List.of();
        var initial = read(reader, ids);
        if (!initial.equals(read(reader, ids))) throw new ApiException(ApiErrorCode.STATE_CONFLICT);
        return initial.stream()
                .map(
                        row -> {
                            if (row.authorityUntil() != null) time.before(row.authorityUntil());
                            var project = row.project();
                            return new ReferenceProjection(
                                    kind(),
                                    row.projectId(),
                                    null,
                                    project.name(),
                                    ReferenceMarkdown.stripForSummary(project.summary()),
                                    project.lifecycle(),
                                    null);
                        })
                .toList();
    }

    @Override
    public ReferenceSource.Field field() {
        return ReferenceSource.Field.PROJECT_DESCRIPTION;
    }

    @Override
    public List<ReferenceBacklinks.Link> readableSources(
            ResourceReader reader, ReferenceKey target, UUID after, int limit) {
        var first = sources(reader, target, after, limit);
        if (!first.equals(sources(reader, target, after, limit)))
            throw new ApiException(ApiErrorCode.STATE_CONFLICT);
        return first.stream()
                .map(
                        row -> {
                            if (row.authorityUntil() != null) time.before(row.authorityUntil());
                            return new ReferenceBacklinks.Link(
                                    field(), row.projectId(), null, row.project().name());
                        })
                .toList();
    }

    private List<ProjectMapper.Access> sources(
            ResourceReader reader, ReferenceKey target, UUID after, int limit) {
        return projects.referenceSources(
                target,
                reader.id(),
                reader.member(),
                reader.member() && reader.administrator(),
                time.instant(),
                after,
                limit);
    }

    private List<ProjectMapper.Access> read(ResourceReader reader, Set<UUID> ids) {
        return projects.referenceTargets(
                ids,
                reader.id(),
                reader.member(),
                reader.member() && reader.administrator(),
                time.instant());
    }
}
