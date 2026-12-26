package org.las.log.project;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.io.InputStream;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.api.BusinessIds;
import org.las.log.api.NumberedPage;
import org.las.log.api.NumberedPageParameters;
import org.las.log.authorization.AuthorizationSubjects.Facts;
import org.las.log.project.ProjectMediaDocuments.AttemptOwner;
import org.las.log.project.ProjectMediaDocuments.Budget;
import org.las.log.project.ProjectMediaDocuments.Key;
import org.las.log.project.ProjectMediaDocuments.Kind;
import org.las.log.project.ProjectProfileService.Guard;
import org.las.log.reference.ReferenceDocuments;
import org.las.log.reference.ReferenceKey;
import org.las.log.reference.ReferenceProjection;
import org.las.log.reference.ReferenceSource;
import org.las.log.server.ServerText;

/** Immutable completion bodies. The profile owner holds the actual login and project row. */
public final class ProjectCompletions implements ProjectMediaDocuments.OwnerProbe {
    private static final int RESTORE_PAGE = 64;

    public record Input(String summaryMarkdown, UUID attemptId) {
        public Input {
            summaryMarkdown = ServerText.text(summaryMarkdown, 16000, false, true);
        }
    }

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Item(UUID completionId, Instant completedAt, Instant reopenedAt) {}

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Detail(
            UUID projectId,
            UUID completionId,
            Instant completedAt,
            Instant reopenedAt,
            String summaryMarkdown,
            List<ReferenceProjection> resources) {}

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Upload(UUID attemptId, UUID imageId, boolean available) {}

    private final ProjectCompletionMapper rows;
    private final ProjectMediaDocuments media;
    private final ReferenceDocuments references;

    public ProjectCompletions(
            ProjectCompletionMapper rows,
            ProjectMediaDocuments media,
            ReferenceDocuments references) {
        this.rows = rows;
        this.media = media;
        this.references = references;
    }

    UUID append(Facts caller, UUID project, Input input, Guard guard, UUID audit, Instant at) {
        String markdown = input == null ? null : input.summaryMarkdown();
        UUID attempt = input == null ? null : input.attemptId();
        UUID id = attempt == null ? BusinessIds.at(at) : attempt;
        var prepared = input == null ? null : ReferenceDocuments.prepare(markdown);
        if (prepared != null
                && !prepared.targets().isEmpty()
                && references.qualify(caller, prepared.targets()).size()
                        != prepared.targets().size()) {
            throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
        }
        AttemptOwner checked = attempt == null ? null : owner(project, caller, guard);
        if (checked != null) media.reserve(checked, attempt, at);
        require(rows.insert(project, id, audit, markdown, at));
        if (prepared != null) {
            Key key = key(project, id);
            if (checked == null) media.adopt(key, markdown, budget(), at);
            else {
                media.adopt(key, checked, markdown, budget(), at);
                rows.clearFirstUpload(project, id);
            }
            references.replace(caller, source(project, id), prepared, false);
        }
        return id;
    }

    void reopen(UUID project, Instant at) {
        rows.reopen(project, at);
    }

    NumberedPage<Item> history(UUID project, NumberedPageParameters page) {
        var matches = rows.history(project, page.limit(), page.offset());
        var items = new ArrayList<Item>(matches.size());
        for (var row : matches) {
            if (row.completionId() != null)
                items.add(new Item(row.completionId(), row.completedAt(), row.reopenedAt()));
        }
        return new NumberedPage<>(items, matches.getFirst().total());
    }

    List<ReferenceProjection> qualify(Facts viewer, List<ReferenceKey> targets) {
        return references.qualify(viewer, targets);
    }

    Detail read(Facts viewer, UUID project, UUID id) {
        var row = present(project, id);
        var reading = references.read(viewer, source(project, id), row.summaryMarkdown(), false);
        var resources = reading.resources();
        String markdown = reading.markdown();
        if (resources == null
                && markdown != null
                && markdown.indexOf(':') >= 0
                && !ReferenceDocuments.prepare(markdown).targets().isEmpty())
            markdown = ReferenceDocuments.neutralBody(markdown, true);
        return new Detail(
                project,
                id,
                row.completedAt(),
                row.reopenedAt(),
                markdown,
                resources == null ? List.of() : resources);
    }

    ProjectMediaDocuments.UploadPlan prepare(
            Facts caller,
            UUID project,
            Guard guard,
            UUID attempt,
            UUID uploadKey,
            long size,
            Instant at) {
        var owner = owner(project, caller, guard);
        UUID existing =
                attempt == null ? rows.firstUpload(project, caller.id(), uploadKey) : attempt;
        var key = media.reserve(owner, existing, at);
        if (existing == null)
            require(rows.bindFirstUpload(project, key.document(), caller.id(), uploadKey));
        return media.prepare(key, caller.id(), uploadKey, size, budget(), owner, at);
    }

    Upload uploaded(
            Facts caller, UUID project, Guard guard, UUID attempt, UUID uploadKey, Instant at) {
        UUID id = attempt == null ? rows.firstUpload(project, caller.id(), uploadKey) : attempt;
        if (id == null) return new Upload(null, null, false);
        return describe(
                id,
                media.uploaded(
                        key(project, id),
                        caller.id(),
                        uploadKey,
                        owner(project, caller, guard),
                        at));
    }

    ProjectMediaService.StoredImage published(UUID project, UUID id, UUID image) {
        present(project, id);
        return media.published(key(project, id), image);
    }

    Upload stage(
            ProjectMediaDocuments.UploadPlan plan,
            InputStream input,
            Function<Function<Instant, ProjectMediaService.Upload>, ProjectMediaService.Upload>
                    reauthorize) {
        return describe(plan.key().document(), media.stage(plan, input, reauthorize));
    }

    private static Upload describe(UUID id, ProjectMediaService.Upload image) {
        return new Upload(id, image.imageId(), image.available());
    }

    @Override
    public Kind kind() {
        return Kind.PROJECT_COMPLETION;
    }

    @Override
    public Budget budget() {
        return Budget.DOCUMENT;
    }

    @Override
    public ProjectMediaDocuments.Content content(Key key) {
        if (key.kind() != kind())
            throw new IllegalArgumentException("Invalid completion owner key");
        var row = rows.find(key.project(), key.document());
        return new ProjectMediaDocuments.Content(
                row != null, row == null ? null : row.summaryMarkdown());
    }

    /** Reject a completely missing media document under the shared restore read transaction. */
    @Override
    public void verifySources() {
        UUID after = null;
        while (true) {
            var page = rows.unboundSources(after, RESTORE_PAGE);
            for (var source : page) {
                if (!ProjectMediaReferences.images(
                                key(source.projectId(), source.completionId()),
                                source.summaryMarkdown())
                        .isEmpty()) throw new ApiException(ApiErrorCode.FILE_STORAGE_UNAVAILABLE);
            }
            if (page.size() < RESTORE_PAGE) return;
            after = page.getLast().completionId();
        }
    }

    private ProjectCompletionMapper.Row present(UUID project, UUID id) {
        var row = rows.find(project, id);
        if (row == null) throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
        return row;
    }

    private static AttemptOwner owner(UUID project, Facts caller, Guard guard) {
        String base = guard.managementVersion() + ":" + guard.ownerSetVersion();
        return new AttemptOwner(project, Kind.PROJECT_COMPLETION, caller.id(), project, base);
    }

    private static Key key(UUID project, UUID id) {
        return new Key(project, Kind.PROJECT_COMPLETION, id);
    }

    private static ReferenceSource source(UUID project, UUID id) {
        return ReferenceSource.inProject(ReferenceSource.Field.PROJECT_COMPLETION, project, id);
    }

    private static void require(int rows) {
        if (rows != 1) throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }
}
