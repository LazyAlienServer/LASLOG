package org.las.log.project;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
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
        Key cursor = null;
        while (true) {
            var after = cursor;
            var page =
                    Objects.requireNonNull(
                            transactions.execute(
                                    s -> {
                                        var rows = media.restorationPage(after, PAGE);
                                        for (var row : rows) verify(row);
                                        return rows;
                                    }));
            if (page.size() < PAGE) return;
            var last = page.getLast();
            cursor = new Key(last.project(), last.kind(), last.document());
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

    private void verify(ProjectMediaMapper.RestorationRow row) {
        var key = new Key(row.project(), row.kind(), row.document());
        var linked = row.linked();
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
        if (row.bytes() > budget.totalBytes()
                || row.images() > budget.maxImages()
                || row.maxImageBytes() > budget.perImageBytes()) throw invalid();
        if (!"BOUND".equals(row.state())) {
            if (linked.length != 0) throw invalid();
            return;
        }
        if (key.kind() == Kind.COVER) {
            if (linked.length > 1) throw invalid();
            return;
        }
        String markdown = row.markdown();
        if (owner == null) {
            if (!row.ownerExists()) throw invalid();
        } else {
            Content proof = owner.content(key);
            if (proof == null || !proof.exists()) throw invalid();
            markdown = proof.markdown();
        }
        var expected = ProjectMediaReferences.images(key, markdown);
        if (expected.size() != linked.length) throw invalid();
        for (var image : linked) {
            if (!expected.contains(image)) throw invalid();
        }
    }

    private static ApiException invalid() {
        return new ApiException(ApiErrorCode.FILE_STORAGE_UNAVAILABLE);
    }
}
