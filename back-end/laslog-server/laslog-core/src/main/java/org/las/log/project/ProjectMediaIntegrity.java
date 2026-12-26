package org.las.log.project;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.project.ProjectMediaDocuments.Budget;
import org.las.log.project.ProjectMediaDocuments.Content;
import org.las.log.project.ProjectMediaDocuments.Key;
import org.las.log.project.ProjectMediaDocuments.Kind;
import org.las.log.project.ProjectMediaDocuments.OwnerProbe;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Checks restored references against the current owner records before the store can admit reads.
 */
public final class ProjectMediaIntegrity {
    private static final int PAGE = 64;
    private static final List<Kind> MARKDOWN_SOURCES =
            List.of(Kind.DESCRIPTION, Kind.TASK, Kind.TASK_COMPLETION, Kind.STAGE, Kind.MILESTONE);
    private final ProjectMediaMapper media;
    private final TransactionTemplate transactions;
    private final Map<Kind, OwnerProbe> probes = new EnumMap<>(Kind.class);

    public ProjectMediaIntegrity(
            ProjectMediaMapper media,
            PlatformTransactionManager transactions,
            List<OwnerProbe> extensions) {
        this.media = media;
        this.transactions = new TransactionTemplate(transactions);
        for (var probe : extensions) {
            if (probe.kind() != Kind.PROJECT_POST && probe.kind() != Kind.PROJECT_COMPLETION
                    || probes.putIfAbsent(probe.kind(), probe) != null)
                throw new IllegalArgumentException(
                        "Duplicate or invalid project media owner probe");
        }
    }

    public void verifyDocuments() {
        MARKDOWN_SOURCES.forEach(this::verifySources);
        if (!probes.isEmpty()) {
            transactions.executeWithoutResult(
                    status -> probes.values().forEach(OwnerProbe::verifySources));
        }
        ProjectMediaMapper.DocumentRow cursor = null;
        while (true) {
            var after = cursor;
            var page =
                    Objects.requireNonNull(
                            transactions.execute(
                                    s -> {
                                        var rows = media.documents(after, PAGE);
                                        for (var row : rows) verify(row);
                                        return rows;
                                    }));
            if (page.size() < PAGE) return;
            cursor = page.getLast();
        }
    }

    private void verifySources(Kind kind) {
        ProjectMediaMapper.SourceRow cursor = null;
        while (true) {
            var after = cursor;
            var page =
                    Objects.requireNonNull(
                            transactions.execute(
                                    status -> {
                                        var rows = media.sourcesWithoutBinding(kind, after, PAGE);
                                        for (var source : rows) {
                                            var key =
                                                    new Key(
                                                            source.project(),
                                                            kind,
                                                            source.document());
                                            if (!ProjectMediaReferences.images(
                                                            key, source.markdown())
                                                    .isEmpty()) throw invalid();
                                        }
                                        return rows;
                                    }));
            if (page.size() < PAGE) return;
            cursor = page.getLast();
        }
    }

    private void verify(ProjectMediaMapper.DocumentRow row) {
        var key = new Key(row.project(), row.kind(), row.document());
        var linked = media.referenced(key.project(), key.kind().name(), key.document(), Set.of());
        var owner =
                switch (key.kind()) {
                    case PROJECT_POST, PROJECT_COMPLETION -> {
                        var exact = probes.get(key.kind());
                        if (exact == null) throw invalid();
                        yield exact;
                    }
                    default -> null;
                };
        var budget = owner == null ? Budget.DOCUMENT : owner.budget();
        var usage = media.usage(key);
        if (usage.bytes() > budget.totalBytes()
                || usage.images() > budget.maxImages()
                || usage.maxImageBytes() > budget.perImageBytes()) throw invalid();
        if (!"BOUND".equals(row.state())) {
            if (!linked.isEmpty()) throw invalid();
            return;
        }
        if (key.kind() == Kind.COVER) {
            if (linked.size() > 1) throw invalid();
            return;
        }
        var proof =
                switch (key.kind()) {
                    case DESCRIPTION -> proof(media.projectProof(key));
                    case TASK, TASK_COMPLETION -> proof(media.taskProof(key));
                    case STAGE, MILESTONE -> proof(media.progressProof(key));
                    case PROJECT_POST, PROJECT_COMPLETION ->
                            Objects.requireNonNull(owner).content(key);
                    case COVER -> throw invalid();
                };
        if (proof == null || !proof.exists()) throw invalid();
        var expected = ProjectMediaReferences.images(key, proof.markdown());
        if (expected.size() != linked.size()
                || linked.stream().anyMatch(i -> !expected.contains(i.imageId()))) throw invalid();
    }

    private static Content proof(ProjectMediaMapper.Proof row) {
        return row == null ? null : new Content(row.exists(), row.markdown());
    }

    private static ApiException invalid() {
        return new ApiException(ApiErrorCode.FILE_STORAGE_UNAVAILABLE);
    }
}
