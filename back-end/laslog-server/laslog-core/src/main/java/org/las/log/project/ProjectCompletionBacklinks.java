package org.las.log.project;

import java.util.List;
import java.util.UUID;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.api.ResourceReader;
import org.las.log.reference.ReferenceBacklinks;
import org.las.log.reference.ReferenceKey;
import org.las.log.reference.ReferenceSource;
import org.las.log.time.TimeAuthority;

/**
 * A completion is a reverse source only; a qualified backlink read does not authorize a future
 * click.
 */
public final class ProjectCompletionBacklinks implements ReferenceBacklinks.Owner {
    private final ProjectCompletionMapper completions;
    private final ProjectMapper projects;
    private final TimeAuthority time;

    public ProjectCompletionBacklinks(
            ProjectCompletionMapper completions, ProjectMapper projects, TimeAuthority time) {
        this.completions = completions;
        this.projects = projects;
        this.time = time;
    }

    @Override
    public ReferenceSource.Field field() {
        return ReferenceSource.Field.PROJECT_COMPLETION;
    }

    @Override
    public List<ReferenceBacklinks.Link> readableSources(
            ResourceReader reader, ReferenceKey target, UUID after, int limit) {
        var first = page(reader, target, after, limit);
        if (first.isEmpty()) return List.of();
        projects.pinSearch(
                first.stream().map(ProjectCompletionMapper.Source::projectId).distinct().toList());
        var current = page(reader, target, after, limit);
        if (!current.equals(first)) throw new ApiException(ApiErrorCode.STATE_CONFLICT);
        for (var row : current) if (row.authorityUntil() != null) time.before(row.authorityUntil());
        return current.stream()
                .map(
                        row ->
                                new ReferenceBacklinks.Link(
                                        field(), row.completionId(), row.projectId(), row.title()))
                .toList();
    }

    private List<ProjectCompletionMapper.Source> page(
            ResourceReader reader, ReferenceKey target, UUID after, int limit) {
        // The V101 browser backlink entry point qualifies admins before providing their reader
        // facts.
        return completions.readableSources(
                reader.id(),
                reader.member(),
                reader.member() && reader.administrator(),
                time.instant(),
                target,
                after,
                limit);
    }
}
