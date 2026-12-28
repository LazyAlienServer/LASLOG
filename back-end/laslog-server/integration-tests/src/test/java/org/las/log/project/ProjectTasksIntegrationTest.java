package org.las.log.project;

import static org.assertj.core.api.Assertions.*;
import static org.las.log.project.ProjectTaskQueries.*;

import java.io.ByteArrayInputStream;
import java.sql.DriverManager;
import java.time.Duration;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.las.log.api.*;
import org.las.log.identity.access.SsoAccessObservation;
import org.las.log.identity.access.SsoAccessState;
import org.las.log.platform.entry.EntryActor;
import org.las.log.platform.notification.NoticeContext;
import org.las.log.project.ProjectMembershipService.Receipt;
import org.las.log.project.ProjectTaskCommands.TaskSpec;
import org.las.log.project.ProjectTaskWrite.Request;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;

class ProjectTasksIntegrationTest extends ProjectProfileFixture {
    @Autowired ProjectAuthority authority;
    @Autowired ProjectTaskMapper taskMapper;
    @Autowired ProjectTaskGraphMapper graphMapper;
    ProjectTaskGraph graph;
    ProjectTaskQueries taskReads;
    ProjectTaskCommands taskWrites;
    ProjectProgressCommands progressWrites;
    ProjectMediaDocuments documents;
    ProjectTaskMedia taskMedia;

    @BeforeEach
    void taskServices() {
        var access =
                new ProjectTaskAccess(
                        entry, authority, facts, taskMapper, sessions, this.access, time, ISSUER);
        var commands = new ProjectTaskWrite(access, taskMapper, members, entry);
        var references = references();
        taskReads = new ProjectTaskQueries(access, taskMapper, cursor, references);
        graph = new ProjectTaskGraph(access, graphMapper);
        documents = documents();
        taskWrites = new ProjectTaskCommands(taskMapper, access, commands, documents, references);
        taskMedia = new ProjectTaskMedia(access, taskMapper, members, documents, time);
        progressWrites =
                new ProjectProgressCommands(
                        taskMapper,
                        commands,
                        documents,
                        new ProjectActivityEvents(activityMapper, entry),
                        references);
    }

    @Test
    void mediaFollowsExactOwnerAndCurrentVersionsThroughEditDeleteAndExpiry() {
        UUID project = create("ENGINEERING", "IN_PROGRESS");
        join(project, other);
        UUID task = add(owner, project, "Owner document", null, null);
        UUID different = add(owner, project, "Different document", null, null);
        UUID stage = progress(project).primaryStageId();
        var taskDoc = new ProjectMediaDocuments.Key(project, ProjectMediaDocuments.Kind.TASK, task);
        var differentDoc =
                new ProjectMediaDocuments.Key(project, ProjectMediaDocuments.Kind.TASK, different);
        var stageDoc =
                new ProjectMediaDocuments.Key(project, ProjectMediaDocuments.Kind.STAGE, stage);
        var wrongType =
                new ProjectMediaDocuments.Key(project, ProjectMediaDocuments.Kind.MILESTONE, stage);
        var stale = taskReads.detail(owner, project, task).etag();
        taskWrites.edit(
                owner,
                project,
                task,
                request(stale),
                new TaskSpec("Renamed", "trusted", Priority.NORMAL, null, null, null));
        code(() -> stageMedia(owner, taskDoc, stale), ApiErrorCode.PRECONDITION_FAILED);
        code(
                () -> stageMedia(other, taskDoc, taskReads.detail(other, project, task).etag()),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        code(
                () -> stageMedia(owner, wrongType, taskReads.progress(owner, project).etag()),
                ApiErrorCode.RESOURCE_NOT_FOUND);

        UUID inline = stageMedia(owner, taskDoc, taskReads.detail(owner, project, task).etag());
        UUID stageImage = stageMedia(owner, stageDoc, taskReads.progress(owner, project).etag());
        code(
                () -> taskMedia.readImage(owner, taskDoc, inline, ProjectMediaService.Read::image),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        code(
                () ->
                        taskWrites.edit(
                                owner,
                                project,
                                different,
                                taskGuard(owner, project, different),
                                new TaskSpec(
                                        "Different document",
                                        "![](" + taskDoc.imagePath(inline) + ")",
                                        Priority.NORMAL,
                                        null,
                                        null,
                                        null)),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        assertThat(taskReads.detail(owner, project, different).body().description()).isNull();

        taskWrites.edit(
                owner,
                project,
                task,
                taskGuard(owner, project, task),
                new TaskSpec(
                        "Renamed",
                        "![](" + taskDoc.imagePath(inline) + ")",
                        Priority.NORMAL,
                        null,
                        null,
                        null));
        progressWrites.edit(
                owner,
                project,
                stage,
                progressGuard(owner, project),
                "Stage",
                "![](" + stageDoc.imagePath(stageImage) + ")");
        assertThat(
                        taskMedia
                                .readImage(other, taskDoc, inline, ProjectMediaService.Read::image)
                                .imageId())
                .isEqualTo(inline);
        code(
                () ->
                        taskMedia.readImage(
                                other, differentDoc, inline, ProjectMediaService.Read::image),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        assertThat(
                        taskMedia
                                .readImage(
                                        other,
                                        stageDoc,
                                        stageImage,
                                        ProjectMediaService.Read::image)
                                .imageId())
                .isEqualTo(stageImage);

        taskWrites.delete(owner, project, task, taskGuard(owner, project, task));
        code(
                () -> taskMedia.readImage(owner, taskDoc, inline, ProjectMediaService.Read::image),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        assertThat(mediaCatalog.known(inline))
                .isTrue(); // The owner can disappear while the retained bytes cannot be read.
        assertThat(
                        jdbc.sql(
                                        "SELECT state FROM laslog.project_media_documents WHERE document_id=:d AND document_kind='TASK'")
                                .param("d", task)
                                .query(String.class)
                                .single())
                .isEqualTo("RELEASED");
        jdbc.sql("UPDATE laslog.project_media_images SET unreferenced_at=:old WHERE image_id=:i")
                .param("old", at.minus(7, ChronoUnit.DAYS).atOffset(ZoneOffset.UTC))
                .param("i", inline)
                .update();
        assertThat(documents.expireBatch(100)).isPositive();
        assertThat(mediaCatalog.known(inline)).isFalse();
        assertThat(
                        taskMedia
                                .readImage(
                                        other,
                                        stageDoc,
                                        stageImage,
                                        ProjectMediaService.Read::image)
                                .imageId())
                .isEqualTo(stageImage);
        jdbc.sql(
                        "INSERT INTO laslog.project_task_deadline_notices VALUES(:p,:t,:u,now(),1,gen_random_uuid())")
                .param("p", project)
                .param("t", different)
                .param("u", id(owner))
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.project_suppression_roots VALUES(:p,gen_random_uuid(),1,now(),1,gen_random_uuid(),gen_random_uuid())")
                .param("p", project)
                .update();
        assertThat(
                        jdbc.sql("SELECT laslog.purge_suppressed_project(:p)")
                                .param("p", project)
                                .query(Integer.class)
                                .single())
                .isPositive();
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM laslog.project_task_deadline_notices WHERE project_id=:p")
                                .param("p", project)
                                .query(Long.class)
                                .single())
                .isZero();
        assertThat(mediaCatalog.known(stageImage)).isFalse();
    }

    @Test
    void restoreRejectsTaskOrProgressSourceWhenItsWholeBindingIsMissing() {
        for (var kind :
                List.of(
                        ProjectMediaDocuments.Kind.TASK,
                        ProjectMediaDocuments.Kind.TASK_COMPLETION,
                        ProjectMediaDocuments.Kind.STAGE,
                        ProjectMediaDocuments.Kind.MILESTONE)) assertMissingBindingDetected(kind);
    }

    private void assertMissingBindingDetected(ProjectMediaDocuments.Kind kind) {
        UUID project =
                create(
                        kind == ProjectMediaDocuments.Kind.MILESTONE ? "LONG_TERM" : "ENGINEERING",
                        "IN_PROGRESS");
        var integrity = new ProjectMediaIntegrity(ownerMedia, transactions, List.of());
        ProjectMediaDocuments.Key document;
        UUID image;
        if (kind == ProjectMediaDocuments.Kind.TASK
                || kind == ProjectMediaDocuments.Kind.TASK_COMPLETION) {
            UUID task = add(owner, project, "Task with media", null, null);
            document = new ProjectMediaDocuments.Key(project, kind, task);
            image = stageMedia(owner, document, taskReads.detail(owner, project, task).etag());
            String text = "![](" + document.imagePath(image) + ")";
            if (kind == ProjectMediaDocuments.Kind.TASK)
                taskWrites.edit(
                        owner,
                        project,
                        task,
                        taskGuard(owner, project, task),
                        new TaskSpec("Task with media", text, Priority.NORMAL, null, null, null));
            else taskWrites.complete(owner, project, task, taskGuard(owner, project, task), text);
        } else {
            UUID stage =
                    progressWrites
                            .create(
                                    owner,
                                    project,
                                    progressGuard(owner, project),
                                    "Progress with media",
                                    null)
                            .targetId();
            document = new ProjectMediaDocuments.Key(project, kind, stage);
            image = stageMedia(owner, document, taskReads.progress(owner, project).etag());
            progressWrites.edit(
                    owner,
                    project,
                    stage,
                    progressGuard(owner, project),
                    "Progress with media",
                    "![](" + document.imagePath(image) + ")");
        }
        if (kind == ProjectMediaDocuments.Kind.TASK_COMPLETION) {
            // Earlier unlinked rows must not hide the completion binding on the next page.
            jdbc.sql(
                            """
                INSERT INTO laslog.project_media_documents(project_id,document_kind,document_id,state)
                SELECT :project,'TASK',gen_random_uuid(),'RELEASED' FROM generate_series(1,64)
                """)
                    .param("project", project)
                    .update();
            new TransactionTemplate(transactions)
                    .executeWithoutResult(
                            status -> {
                                jdbc.sql(
                                                "UPDATE laslog.content_files SET size=10000001 WHERE file_id=:image")
                                        .param("image", image)
                                        .update();
                                code(
                                        integrity::verifyDocuments,
                                        ApiErrorCode.FILE_STORAGE_UNAVAILABLE);
                                status.setRollbackOnly();
                            });
        }
        integrity.verifyDocuments();
        // Roll back each simulated loss so the next kind starts with a consistent inventory.
        new TransactionTemplate(transactions)
                .executeWithoutResult(
                        status -> {
                            loseMediaInventory(document, image);
                            code(integrity::verifyDocuments, ApiErrorCode.FILE_STORAGE_UNAVAILABLE);
                            status.setRollbackOnly();
                        });
    }

    private UUID stageMedia(EntryActor actor, ProjectMediaDocuments.Key owner, String tag) {
        byte[] png =
                Base64.getDecoder()
                        .decode(
                                "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+/l5sAAAAASUVORK5CYII=");
        return taskMedia
                .upload(
                        actor,
                        owner,
                        tag,
                        UUID.randomUUID(),
                        png.length,
                        new ByteArrayInputStream(png))
                .imageId();
    }

    @Test
    void migrationSeedsOnlyPreviouslyClassifiedEngineeringWithoutChangingLifecycle()
            throws Exception {
        String database = "task_upgrade_" + UUID.randomUUID().toString().replace("-", "");
        try (var connection =
                        DriverManager.getConnection(
                                PG.getJdbcUrl(), PG.getUsername(), PG.getPassword());
                var statement = connection.createStatement()) {
            statement.execute("CREATE DATABASE " + database);
            try {
                String url =
                        "jdbc:postgresql://"
                                + PG.getHost()
                                + ":"
                                + PG.getMappedPort(5432)
                                + "/"
                                + database;
                var source = new DriverManagerDataSource(url, PG.getUsername(), PG.getPassword());
                Flyway.configure().dataSource(source).target("93").load().migrate();
                var upgraded = JdbcClient.create(source);
                UUID engine = UUID.randomUUID(),
                        legacy = UUID.randomUUID(),
                        longTerm = UUID.randomUUID();
                upgraded.sql(
                                """
                        INSERT INTO laslog.projects(project_id,name,lifecycle,project_type,business_status,created_at,updated_at)
                        VALUES (:engine,'Old engine','ARCHIVED','ENGINEERING','COMPLETED',now(),now()),
                               (:legacy,'Unclassified','ACTIVE',NULL,NULL,now(),now()),
                               (:longTerm,'Long term','ACTIVE','LONG_TERM','PAUSED',now(),now())
                        """)
                        .param("engine", engine)
                        .param("legacy", legacy)
                        .param("longTerm", longTerm)
                        .update();
                String approved =
                        FixedProjectPolicyMigrationIntegrationTest.reviewedFixtureUrl(
                                url, PG.getUsername(), PG.getPassword());
                Flyway.configure()
                        .dataSource(approved, PG.getUsername(), PG.getPassword())
                        .load()
                        .migrate();
                assertThat(
                                upgraded.sql(
                                                "SELECT title FROM laslog.project_progress_stages WHERE project_id=:id ORDER BY position")
                                        .param("id", engine)
                                        .query(String.class)
                                        .list())
                        .containsExactly("立项", "设计", "备料", "实装", "验收", "完成");
                assertThat(
                                upgraded.sql(
                                                "SELECT lifecycle,business_status FROM laslog.projects WHERE project_id=:id")
                                        .param("id", engine)
                                        .query()
                                        .singleRow())
                        .containsEntry("lifecycle", "ARCHIVED")
                        .containsEntry("business_status", "COMPLETED");
                assertThat(
                                upgraded.sql(
                                                "SELECT project_id FROM laslog.project_progress WHERE project_id IN (:legacy,:longTerm)")
                                        .param("legacy", legacy)
                                        .param("longTerm", longTerm)
                                        .query(UUID.class)
                                        .list())
                        .containsExactly(longTerm);
                assertThat(
                                upgraded.sql(
                                                "SELECT stage_id FROM laslog.project_progress_stages WHERE project_id=:id")
                                        .param("id", longTerm)
                                        .query(UUID.class)
                                        .list())
                        .isEmpty();
            } finally {
                statement.execute("DROP DATABASE " + database + " WITH (FORCE)");
            }
        }
    }

    @Test
    void countsUngroupedTasksKeepsManualValueAndNeverAdvancesTheProject() {
        UUID p = create("ENGINEERING", "IN_PROGRESS");
        var before = progress(p);
        assertThat(before.stages())
                .extracting(StageView::title)
                .containsExactly("立项", "设计", "备料", "实装", "验收", "完成");
        assertThat(before.overallPercent()).isNull();
        assertThat(before.stages()).filteredOn(StageView::primary).hasSize(1);
        UUID stage = before.primaryStageId();
        UUID grouped = add(owner, p, "Hardware", stage, null),
                ungrouped = add(owner, p, "Manual", null, null);
        taskWrites.complete(owner, p, ungrouped, taskGuard(owner, p, ungrouped), "**Done**");
        var after = progress(p);
        assertThat(after.engineeringTasks()).isEqualTo(new Counts(2, 1, 50));
        assertThat(after.stages().getFirst().tasks()).isEqualTo(new Counts(1, 0, 0));
        assertThat(after.stages().getFirst().completedAt()).isNull();
        assertThat(profileQueries.profile(owner, p).businessStatus()).isEqualTo("IN_PROGRESS");
        code(
                () -> progressWrites.delete(owner, p, stage, progressGuard(owner, p)),
                ApiErrorCode.STATE_CONFLICT);
        progressWrites.mode(owner, p, progressGuard(owner, p), true, 73);
        assertThat(progress(p).overallPercent()).isEqualTo(73);
        progressWrites.mode(owner, p, progressGuard(owner, p), false, null);
        assertThat(progress(p))
                .satisfies(
                        v -> {
                            assertThat(v.overallPercent()).isEqualTo(50);
                            assertThat(v.manualPercent()).isEqualTo(73);
                        });
        var batch =
                new TransactionTemplate(transactions)
                        .execute(
                                tx -> {
                                    members.share(p);
                                    return taskReads.primaryForAuthorizedProjects(List.of(p));
                                });
        assertThat(batch.get(p).primary().stageId()).isEqualTo(stage);
        assertThat(batch.get(p).overallPercent()).isEqualTo(50);
        taskWrites.delete(owner, p, grouped, taskGuard(owner, p, grouped));
        progressWrites.delete(owner, p, stage, progressGuard(owner, p));
        assertThat(progress(p).stages())
                .filteredOn(StageView::primary)
                .extracting(StageView::title)
                .containsExactly("设计");
    }

    @Test
    void longTermMilestonesAreIndependentAndOneTimeClassificationSeedsEngineering() {
        UUID p = create("LONG_TERM", "PREPARING");
        assertThat(progress(p).stages()).isEmpty();
        UUID first =
                progressWrites
                        .create(owner, p, progressGuard(owner, p), "First", "**Context**")
                        .targetId();
        UUID second =
                progressWrites.create(owner, p, progressGuard(owner, p), "Second", null).targetId();
        progressWrites.move(owner, p, second, progressGuard(owner, p), 0);
        progressWrites.primary(owner, p, first, progressGuard(owner, p), true);
        progressWrites.mark(owner, p, second, progressGuard(owner, p), true);
        assertThat(progress(p).stages())
                .extracting(StageView::stageId)
                .containsExactly(second, first);
        assertThat(progress(p).stages().getFirst().completedAt()).isEqualTo(at);
        assertThat(progress(p).primaryStageId()).isEqualTo(first);
        progressWrites.mark(owner, p, second, progressGuard(owner, p), false);
        progressWrites.primary(owner, p, first, progressGuard(owner, p), false);
        assertThat(progress(p).primaryStageId()).isNull();
        assertThat(progress(p).overallPercent()).isNull();
        code(
                () -> progressWrites.mode(owner, p, progressGuard(owner, p), true, 50),
                ApiErrorCode.STATE_CONFLICT);
        UUID legacy = service.create(owner, "Legacy", null, true, key(), "fixture").projectId();
        code(() -> taskReads.progress(owner, legacy), ApiErrorCode.RESOURCE_NOT_FOUND);
        var preview = profileQueries.classificationPreview(owner, legacy);
        service.classify(
                owner,
                legacy,
                "ENGINEERING",
                "PAUSED",
                preview.impact(),
                false,
                new ProjectProfileService.Guard(0, 0, true),
                "\"v0\"",
                key(),
                "classification");
        assertThat(progress(legacy).stages())
                .extracting(StageView::title)
                .containsExactly("立项", "设计", "备料", "实装", "验收", "完成");
    }

    @Test
    void creatorAndAssigneeHaveSeparateControlsAndLeavingDoesNotResurrectAssignment() {
        UUID p = create("LONG_TERM", "IN_PROGRESS");
        join(p, other);
        UUID task = add(other, p, "Write", null, 2);
        assertThat(taskReads.detail(other, p, task).body().participants()).isEmpty();
        code(
                () -> taskWrites.complete(other, p, task, taskGuard(other, p, task), null),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        taskWrites.createItem(other, p, task, taskGuard(other, p, task), "Run check");
        UUID item = taskReads.detail(other, p, task).body().checklist().getFirst().itemId();
        code(
                () -> taskWrites.toggleItem(other, p, task, item, taskGuard(other, p, task), true),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        taskWrites.claim(other, p, task, taskGuard(other, p, task));
        taskWrites.toggleItem(other, p, task, item, taskGuard(other, p, task), true);
        assertThat(taskReads.detail(other, p, task).body().state()).isEqualTo(State.TODO);
        taskWrites.state(other, p, task, taskGuard(other, p, task), State.BLOCKED);
        var impact = membership.exitImpact(other, p);
        membership.leave(
                other,
                p,
                impact.managementVersion(),
                impact.ownerSetVersion(),
                "\"v" + impact.managementVersion() + "\"",
                true,
                key(),
                "leave");
        var after = taskReads.detail(owner, p, task).body();
        assertThat(after.participants()).isEmpty();
        assertThat(after.state()).isEqualTo(State.BLOCKED);
        assertThat(after.creatorId()).isEqualTo(id(other));
        code(() -> taskReads.detail(other, p, task), ApiErrorCode.RESOURCE_NOT_FOUND);
        join(p, other);
        assertThat(taskReads.mine(other, filter(null, false, "1", null)).total()).isZero();
        assertThat(taskReads.detail(other, p, task).body().participants()).isEmpty();
        taskWrites.claim(other, p, task, taskGuard(other, p, task));
        taskWrites.complete(other, p, task, taskGuard(other, p, task), "Done");
        assertThat(taskReads.detail(owner, p, task).body().completedBy()).isEqualTo(id(other));
        taskWrites.reopen(owner, p, task, taskGuard(owner, p, task));
        var reopened = taskReads.detail(owner, p, task).body();
        assertThat(reopened.state()).isEqualTo(State.IN_PROGRESS);
        assertThat(reopened.completedBy()).isNull();
        assertThat(reopened.completedAt()).isNull();
        assertThat(reopened.completionNote()).isNull();
    }

    @Test
    void oneCapClaimWinsAndConcurrentOpposingEdgesCannotFormACycle() throws Exception {
        UUID p = create("ENGINEERING", "IN_PROGRESS");
        join(p, other);
        UUID limited = add(owner, p, "One place", null, 1);
        var a = taskGuard(owner, p, limited);
        var b = taskGuard(other, p, limited);
        var claim =
                race(
                        () -> taskWrites.claim(owner, p, limited, a),
                        () -> taskWrites.claim(other, p, limited, b));
        assertThat(claim.stream().filter(Receipt.class::isInstance).count()).isEqualTo(1);
        assertThat(claim).contains(ApiErrorCode.PRECONDITION_FAILED);
        EntryActor loser = claim.getFirst() instanceof Receipt ? other : owner;
        code(
                () -> taskWrites.claim(loser, p, limited, taskGuard(loser, p, limited)),
                ApiErrorCode.STATE_CONFLICT);
        join(p, admin);
        appoint(p, admin);
        UUID third = add(owner, p, "C", null, null), fourth = add(admin, p, "D", null, null);
        var thirdTag = taskGuard(owner, p, third);
        var fourthTag = taskGuard(admin, p, fourth);
        var cycle =
                race(
                        () -> taskWrites.dependency(owner, p, third, fourth, thirdTag, true),
                        () -> taskWrites.dependency(admin, p, fourth, third, fourthTag, true));
        assertThat(cycle.stream().filter(Receipt.class::isInstance).count()).isEqualTo(1);
        assertThat(cycle).contains(ApiErrorCode.STATE_CONFLICT);
        UUID linked = cycle.getFirst() instanceof Receipt ? third : fourth;
        UUID deleted = linked.equals(third) ? fourth : third;
        assertThat(graph.read(owner, p, fullGraph()).graph().edges())
                .containsExactly(new ProjectTaskGraph.Edge(linked, deleted));
        var preDelete = taskGuard(owner, p, linked);
        taskWrites.complete(owner, p, deleted, taskGuard(owner, p, deleted), null);
        var deletion = taskGuard(owner, p, deleted);
        assertThat(taskWrites.delete(owner, p, deleted, deletion).targetId()).isEqualTo(deleted);
        assertThat(taskWrites.delete(owner, p, deleted, deletion).repeated()).isTrue();
        assertThat(taskReads.detail(owner, p, linked).body().dependencies()).isEmpty();
        assertThat(taskReads.detail(owner, p, linked).etag()).isNotEqualTo(preDelete.match());
    }

    @Test
    void graphScopesStayInsideCurrentProjectAndRevokedMembersLoseTheProjection() {
        UUID p = create("ENGINEERING", "IN_PROGRESS");
        UUID otherProject = create("ENGINEERING", "IN_PROGRESS");
        join(p, other);
        UUID stage = progress(p).primaryStageId();
        UUID nextStage = progress(p).stages().get(1).stageId();
        UUID first = add(owner, p, "Prepare", stage, null);
        UUID second = add(owner, p, "Build", nextStage, null);
        UUID third = add(owner, p, "Review", null, null);
        UUID unrelated = add(owner, otherProject, "Private other project", null, null);
        taskWrites.dependency(owner, p, second, first, taskGuard(owner, p, second), true);
        taskWrites.dependency(owner, p, third, second, taskGuard(owner, p, third), true);
        taskWrites.complete(owner, p, first, taskGuard(owner, p, first), "Private completion body");

        var focused = graph.read(other, p, new ProjectTaskGraph.Scope(stage, false, null, true));
        assertThat(focused.graph().nodes())
                .containsExactlyInAnyOrder(
                        new ProjectTaskGraph.Node(first, stage, "Prepare", State.COMPLETED),
                        new ProjectTaskGraph.Node(second, nextStage, "Build", State.TODO));
        assertThat(focused.graph().edges())
                .containsExactly(new ProjectTaskGraph.Edge(second, first));
        assertThat(
                        graph.read(other, p, new ProjectTaskGraph.Scope(null, false, second, true))
                                .graph()
                                .edges())
                .containsExactlyInAnyOrder(
                        new ProjectTaskGraph.Edge(second, first),
                        new ProjectTaskGraph.Edge(third, second));
        code(() -> graph.read(admin, p, fullGraph()), ApiErrorCode.RESOURCE_NOT_FOUND);
        code(
                () ->
                        graph.read(
                                other, p, new ProjectTaskGraph.Scope(null, false, unrelated, true)),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        jdbc.sql("UPDATE laslog.projects SET lifecycle='ARCHIVED' WHERE project_id=:p")
                .param("p", p)
                .update();
        assertThat(graph.read(other, p, fullGraph()).archived()).isTrue();
        jdbc.sql(
                        "UPDATE laslog.project_memberships SET ended_at=now() WHERE project_id=:p AND principal_id=:u")
                .param("p", p)
                .param("u", id(other))
                .update();
        code(() -> graph.read(other, p, fullGraph()), ApiErrorCode.RESOURCE_NOT_FOUND);
    }

    @Test
    void readWaitingOnProjectLockCannotReturnTheRevokedMembershipSnapshot() throws Exception {
        UUID p = create("ENGINEERING", "IN_PROGRESS");
        join(p, other);
        add(owner, p, "Only members may read this", null, null);
        UUID principal = id(other);
        try (var worker = Executors.newSingleThreadExecutor()) {
            var read =
                    new TransactionTemplate(transactions)
                            .execute(
                                    tx -> {
                                        int blocker =
                                                jdbc.sql("SELECT pg_backend_pid()")
                                                        .query(Integer.class)
                                                        .single();
                                        jdbc.sql(
                                                        "SELECT project_id FROM laslog.projects WHERE project_id=:p FOR UPDATE")
                                                .param("p", p)
                                                .query(UUID.class)
                                                .single();
                                        var pending =
                                                worker.submit(
                                                        () -> graph.read(other, p, fullGraph()));
                                        org.awaitility.Awaitility.await()
                                                .atMost(Duration.ofSeconds(5))
                                                .until(
                                                        () ->
                                                                jdbc.sql(
                                                                                "SELECT EXISTS(SELECT 1 FROM pg_stat_activity WHERE :pid=ANY(pg_blocking_pids(pid)))")
                                                                        .param("pid", blocker)
                                                                        .query(Boolean.class)
                                                                        .single());
                                        assertThat(
                                                        jdbc.sql(
                                                                        "UPDATE laslog.project_memberships SET ended_at=now() WHERE project_id=:p AND principal_id=:u")
                                                                .param("p", p)
                                                                .param("u", principal)
                                                                .update())
                                                .isEqualTo(1);
                                        return pending;
                                    });
            assertThatThrownBy(() -> read.get(5, TimeUnit.SECONDS))
                    .isInstanceOf(ExecutionException.class)
                    .cause()
                    .isInstanceOfSatisfying(
                            ApiException.class,
                            denied ->
                                    assertThat(denied.code())
                                            .isEqualTo(ApiErrorCode.STATE_CONFLICT));
        }
        code(() -> graph.read(other, p, fullGraph()), ApiErrorCode.RESOURCE_NOT_FOUND);
    }

    @Test
    void eitherLimitReturnsNoPartialGraphAndNarrowScopesStillWork() {
        UUID p = create("ENGINEERING", "IN_PROGRESS");
        UUID stage = progress(p).primaryStageId();
        jdbc.sql(
                        """
                INSERT INTO laslog.project_tasks(project_id,task_id,stage_id,creator_id,title,priority,state,created_at,updated_at)
                SELECT :p,gen_random_uuid(),CASE WHEN n<=41 THEN :stage ELSE NULL END,:u,'Task '||n,1,'TODO',now(),now()
                FROM generate_series(1,200) n
                """)
                .param("p", p)
                .param("stage", stage)
                .param("u", id(owner))
                .update();
        assertThat(graph.read(owner, p, fullGraph()).graph().nodes()).hasSize(200);
        jdbc.sql(
                        """
                INSERT INTO laslog.project_task_dependencies(project_id,task_id,prerequisite_id)
                SELECT a.project_id,a.task_id,b.task_id FROM laslog.project_tasks a
                JOIN laslog.project_tasks b ON a.project_id=b.project_id AND b.task_id<a.task_id
                WHERE a.project_id=:p AND a.stage_id=:stage AND b.stage_id=:stage
                """)
                .param("p", p)
                .param("stage", stage)
                .update();
        var dense = graph.read(owner, p, fullGraph());
        assertThat(dense.limitExceeded()).isEqualTo(ProjectTaskGraph.Limit.EDGES);
        assertThat(dense.graph()).isNull();

        add(owner, p, "Node above cap", null, null);
        var oversized = graph.read(owner, p, fullGraph());
        assertThat(oversized.limitExceeded()).isEqualTo(ProjectTaskGraph.Limit.NODES);
        assertThat(oversized.graph()).isNull();

        var ungrouped = graph.read(owner, p, new ProjectTaskGraph.Scope(null, true, null, true));
        assertThat(ungrouped.limitExceeded()).isNull();
        assertThat(ungrouped.graph().nodes()).hasSize(160);
        assertThat(ungrouped.graph().edges()).isEmpty();
    }

    private static ProjectTaskGraph.Scope fullGraph() {
        return new ProjectTaskGraph.Scope(null, false, null, false);
    }

    @Test
    void numberedSelfPageCountsOnlyCurrentAuthorizedAssignmentsAndArchiveReadsAreReadOnly() {
        UUID p = create("ENGINEERING", "IN_PROGRESS");
        UUID paused = create("ENGINEERING", "IN_PROGRESS");
        join(p, other);
        join(paused, other);
        UUID low = add(other, p, "Cable", null, null);
        UUID high =
                taskWrites
                        .create(
                                other,
                                p,
                                progressGuard(other, p),
                                new TaskSpec(
                                        "Circuit",
                                        "Private search term",
                                        Priority.HIGH,
                                        null,
                                        at.plusSeconds(10),
                                        null))
                        .targetId();
        UUID hidden = add(other, paused, "Hidden", null, null);
        for (var ids : List.of(List.of(p, low), List.of(p, high), List.of(paused, hidden)))
            taskWrites.claim(
                    other,
                    ids.getFirst(),
                    ids.getLast(),
                    taskGuard(other, ids.getFirst(), ids.getLast()));
        jdbc.sql("UPDATE laslog.projects SET business_status='PAUSED' WHERE project_id=:p")
                .param("p", paused)
                .update();
        var page = taskReads.mine(other, filter(null, false, "1", null));
        assertThat(page.total()).isEqualTo(2);
        assertThat(page.items()).extracting(Summary::taskId).containsExactly(high);
        assertThat(taskReads.mine(other, filter(null, false, "2", null)).items())
                .extracting(Summary::taskId)
                .containsExactly(low);
        assertThat(taskReads.mine(other, filter(null, false, "3", null)))
                .isEqualTo(new NumberedPage<>(List.of(), 2));
        assertThat(taskReads.mine(other, filter(null, false, "1", "private search term")).total())
                .isZero();
        assertThat(taskReads.mine(other, filter(BusinessStatus.PAUSED, false, "1", null)).items())
                .extracting(Summary::taskId)
                .containsExactly(hidden);
        jdbc.sql("UPDATE laslog.projects SET lifecycle='ARCHIVED' WHERE project_id=:p")
                .param("p", p)
                .update();
        assertThat(taskReads.mine(other, filter(null, false, "1", null)).total()).isZero();
        assertThat(taskReads.mine(other, filter(null, true, "1", null)).total()).isEqualTo(2);
        var readOnly = taskGuard(other, p, high);
        code(
                () -> taskWrites.state(other, p, high, readOnly, State.BLOCKED),
                ApiErrorCode.PROJECT_READ_ONLY);
        code(() -> taskReads.detail(admin, p, high), ApiErrorCode.RESOURCE_NOT_FOUND);
    }

    @Test
    void activityAndNoticeSeamsIgnoreReassignmentsAndNoOpsAndDoNotFollowForeignLinks() {
        UUID p = create("ENGINEERING", "PREPARING"), foreign = create("ENGINEERING", "PREPARING");
        join(p, other);
        UUID task = add(owner, p, "Original", null, null),
                unrelated = add(owner, foreign, "Foreign", null, null);
        assertThat(progress(p).lastActivity()).isEqualTo(at);
        wall.current = at.plusSeconds(1);
        assertThat(
                        taskWrites
                                .assign(owner, p, task, taskGuard(owner, p, task), id(other), true)
                                .notificationStatus())
                .isEqualTo("INTENT_RECORDED");
        assertThat(progress(p).lastActivity()).isEqualTo(at);
        var unchanged = new TaskSpec("Original", null, Priority.NORMAL, null, null, null);
        assertThat(
                        taskWrites
                                .edit(owner, p, task, taskGuard(owner, p, task), unchanged)
                                .notificationStatus())
                .isEqualTo("NOT_REQUIRED");
        assertThat(progress(p).lastActivity()).isEqualTo(at);
        var checked = taskGuard(owner, p, task);
        code(
                () -> taskWrites.dependency(owner, p, task, unrelated, checked, true),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        assertThat(taskReads.detail(owner, p, task).body().dependencies()).isEmpty();
        wall.current = at.plusSeconds(2);
        assertThat(taskWrites.createItem(owner, p, task, checked, "Install").notificationStatus())
                .isEqualTo("NOT_REQUIRED");
        assertThat(progress(p).lastActivity()).isEqualTo(at.plusSeconds(2));
        var completed = taskWrites.complete(other, p, task, taskGuard(other, p, task), null);
        assertThat(completed.notificationStatus()).isEqualTo("INTENT_RECORDED");
        assertThat(taskReads.detail(owner, p, task).body().checklist().getFirst().checked())
                .isFalse();
        assertThat(profileQueries.profile(owner, p).businessStatus()).isEqualTo("PREPARING");
    }

    @Test
    void requiredOutboxRollsBackAndRetryStillRequiresActiveFixedManager() {
        UUID p = create("ENGINEERING", "IN_PROGRESS");
        join(p, other);
        join(p, admin);
        UUID task = add(owner, p, "Assign", null, null);
        var checked = taskGuard(owner, p, task);
        code(
                () -> taskWrites.assign(admin, p, task, checked, id(other), true),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        appoint(p, admin);
        jdbc.sql(
                        """
                CREATE FUNCTION laslog.reject_task_notice_fixture() RETURNS trigger LANGUAGE plpgsql AS $$
                BEGIN IF NEW.kind='PROJECT_TASK_ASSIGNED' THEN RAISE EXCEPTION 'missing mandatory intent'; END IF; RETURN NEW; END $$
                """)
                .update();
        jdbc.sql(
                        "CREATE TRIGGER reject_task_notice_fixture BEFORE INSERT ON laslog.platform_notification_outbox FOR EACH ROW EXECUTE FUNCTION laslog.reject_task_notice_fixture()")
                .update();
        try {
            assertThatThrownBy(() -> taskWrites.assign(admin, p, task, checked, id(other), true))
                    .isInstanceOf(DataAccessException.class);
            assertThat(taskReads.detail(owner, p, task).etag()).isEqualTo(checked.match());
            code(
                    () -> membership.status(admin, null, checked.key()),
                    ApiErrorCode.RESOURCE_NOT_FOUND);
        } finally {
            jdbc.sql(
                            "DROP TRIGGER reject_task_notice_fixture ON laslog.platform_notification_outbox")
                    .update();
            jdbc.sql("DROP FUNCTION laslog.reject_task_notice_fixture()").update();
        }
        assertThat(taskWrites.assign(admin, p, task, checked, id(other), true).notificationStatus())
                .isEqualTo("INTENT_RECORDED");
        assertThat(taskWrites.assign(admin, p, task, checked, id(other), true).repeated()).isTrue();
        jdbc.sql(
                        "UPDATE laslog.project_administrator_assignments SET ended_at=now() WHERE project_id=:p AND principal_id=:a")
                .param("p", p)
                .param("a", id(admin))
                .update();
        code(
                () -> taskWrites.assign(admin, p, task, checked, id(other), true),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        assertThat(taskReads.detail(owner, p, task).body().participants())
                .extracting(Participant::principalId)
                .containsExactly(id(other));
    }

    @Test
    void actionHintsAndCandidateContinuationsUseCurrentMembershipWithoutVaryingTaskTag() {
        UUID p = create("ENGINEERING", "IN_PROGRESS");
        assertThat(taskReads.progressAuthority(other, p).canReadTasks()).isFalse();
        join(p, other);
        join(p, admin);
        appoint(p, admin);
        UUID task = add(other, p, "Read action hints", null, 2);
        UUID sibling = add(owner, p, "Different candidate context", null, null);
        var creator = taskReads.taskAuthority(other, p, task);
        assertThat(creator.isCreator()).isTrue();
        assertThat(creator.canEdit()).isTrue();
        assertThat(creator.canChangeState()).isFalse();
        assertThat(creator.canClaim()).isTrue();
        var first =
                taskReads.assignmentCandidates(owner, p, task, new PageParameters(1, null), null);
        assertThat(first.items()).hasSize(1);
        String continuation = first.nextCursor();
        assertThat(continuation).isNotNull();
        var continued = new PageParameters(1, continuation);
        var second = taskReads.assignmentCandidates(owner, p, task, continued, null);
        assertThat(second.items()).hasSize(1);
        assertThat(second.items().getFirst().principalId())
                .isNotEqualTo(first.items().getFirst().principalId());
        code(
                () -> taskReads.assignmentCandidates(owner, p, sibling, continued, null),
                ApiErrorCode.INVALID_REQUEST);
        code(
                () -> taskReads.assignmentCandidates(owner, p, task, continued, "elsewhere"),
                ApiErrorCode.INVALID_REQUEST);
        code(
                () -> taskReads.assignmentCandidates(admin, p, task, continued, null),
                ApiErrorCode.INVALID_REQUEST);
        code(
                () ->
                        taskReads.assignmentCandidates(
                                other, p, task, new PageParameters(20, null), null),
                ApiErrorCode.RESOURCE_NOT_FOUND);

        var confirmed = taskGuard(other, p, task);
        taskWrites.claim(other, p, task, confirmed);
        assertThat(taskReads.taskAuthority(other, p, task).canChangeState()).isTrue();
        assertThat(
                        taskReads
                                .list(
                                        other,
                                        p,
                                        new TaskFilter(
                                                null,
                                                null,
                                                null,
                                                "Read action hints",
                                                null,
                                                null,
                                                false,
                                                null,
                                                null,
                                                null,
                                                false,
                                                false,
                                                false,
                                                NumberedPageParameters.parse(null, null)))
                                .items()
                                .getFirst()
                                .actions()
                                .canChangeState())
                .isTrue();
        var beforeLabel = taskReads.detail(other, p, task).etag();
        jdbc.sql(
                        "UPDATE laslog.platform_profiles SET display_name='Current participant label',profile_updated_at=:at WHERE principal_id=:id")
                .param("at", at.atOffset(ZoneOffset.UTC))
                .param("id", id(other))
                .update();
        assertThat(taskReads.taskAuthority(other, p, task).participants())
                .singleElement()
                .satisfies(
                        label -> {
                            assertThat(label.displayName()).isEqualTo("Current participant label");
                            assertThat(label.handle()).isNotBlank();
                        });
        assertThat(taskReads.detail(other, p, task).etag()).isEqualTo(beforeLabel);
        assertThat(
                        taskReads
                                .assignmentCandidates(
                                        owner, p, task, new PageParameters(20, null), null)
                                .items())
                .extracting(ProjectTaskMapper.Candidate::principalId)
                .containsExactlyInAnyOrder(id(owner), id(admin));
        jdbc.sql("UPDATE laslog.projects SET lifecycle='ARCHIVED' WHERE project_id=:p")
                .param("p", p)
                .update();
        var archived = taskReads.progressAuthority(other, p);
        assertThat(archived.canReadTasks()).isTrue();
        assertThat(archived.canCreateTask()).isFalse();
        assertThat(taskReads.taskAuthority(other, p, task).canComplete()).isFalse();
        assertThat(taskReads.detail(other, p, task).etag()).isEqualTo(beforeLabel);
    }

    @Test
    void lazyEdgesReturnCurrentLabelsAndStatusesWithoutChangingAdjacentTaskEtag() {
        UUID p = create("ENGINEERING", "IN_PROGRESS"), foreign = create("LONG_TERM", "IN_PROGRESS");
        UUID from = add(owner, p, "Current", null, null),
                target = add(owner, p, "Initial label", null, null);
        UUID outside = add(owner, foreign, "Outside", null, null);
        taskWrites.dependency(owner, p, from, target, taskGuard(owner, p, from), true);
        String original = taskReads.detail(owner, p, from).etag();
        var page = NumberedPageParameters.parse("1", "1");
        assertThat(taskReads.edges(owner, p, from, Direction.PREREQUISITES, page).items())
                .containsExactly(new Edge(target, "Initial label", State.TODO));
        assertThat(taskReads.edges(owner, p, target, Direction.NEXT, page).items())
                .containsExactly(new Edge(from, "Current", State.TODO));
        taskWrites.edit(
                owner,
                p,
                target,
                taskGuard(owner, p, target),
                new TaskSpec("Renamed prerequisite", null, Priority.NORMAL, null, null, null));
        taskWrites.state(owner, p, target, taskGuard(owner, p, target), State.BLOCKED);
        assertThat(taskReads.edges(owner, p, from, null, page).items())
                .containsExactly(new Edge(target, "Renamed prerequisite", State.BLOCKED));
        assertThat(
                        taskReads.edges(
                                owner,
                                p,
                                from,
                                Direction.PREREQUISITES,
                                NumberedPageParameters.parse("2", "1")))
                .isEqualTo(new NumberedPage<>(List.of(), 1));
        assertThat(taskReads.detail(owner, p, from).etag()).isEqualTo(original);
        code(
                () -> taskReads.edges(owner, p, outside, Direction.NEXT, page),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        code(
                () -> taskReads.edges(other, p, from, Direction.PREREQUISITES, page),
                ApiErrorCode.RESOURCE_NOT_FOUND);
    }

    @Test
    void ownCreationAndLatestCompletionAreSeparateFromAssignmentAndRespectDueAndScope() {
        UUID p = create("ENGINEERING", "IN_PROGRESS"), foreign = create("LONG_TERM", "IN_PROGRESS");
        join(p, other);
        UUID stage = progress(p).primaryStageId();
        UUID created =
                taskWrites
                        .create(
                                other,
                                p,
                                progressGuard(other, p),
                                new TaskSpec(
                                        "Own task",
                                        null,
                                        Priority.HIGH,
                                        stage,
                                        at.minusSeconds(1),
                                        null))
                        .targetId();
        UUID unrelated = add(owner, foreign, "Hidden", null, null);
        assertThat(taskReads.mine(other, ownFilter(OwnRelation.ASSIGNED, p, Due.ANY)).total())
                .isZero();
        var createdPage = taskReads.mine(other, ownFilter(OwnRelation.CREATED, p, Due.OVERDUE));
        assertThat(createdPage.items())
                .singleElement()
                .satisfies(
                        row -> {
                            assertThat(row.taskId()).isEqualTo(created);
                            assertThat(row.projectName()).isEqualTo("Task fixture");
                            assertThat(row.stageTitle()).isEqualTo("立项");
                        });
        assertThat(taskReads.list(other, p, ownFilter(null, null, Due.OVERDUE)).total())
                .isEqualTo(1);
        assertThat(
                        taskReads
                                .mine(other, ownFilter(OwnRelation.CREATED, p, Due.NO_DEADLINE))
                                .total())
                .isZero();
        taskWrites.claim(other, p, created, taskGuard(other, p, created));
        taskWrites.complete(other, p, created, taskGuard(other, p, created), null);
        assertThat(
                        taskReads
                                .mine(
                                        other,
                                        ownFilter(OwnRelation.COMPLETED_BY_ME, p, Due.HAS_DEADLINE))
                                .items())
                .extracting(Summary::taskId)
                .containsExactly(created);
        assertThat(taskReads.mine(other, ownFilter(OwnRelation.CREATED, p, Due.OVERDUE)).total())
                .isZero();
        taskWrites.reopen(owner, p, created, taskGuard(owner, p, created));
        assertThat(
                        taskReads
                                .mine(other, ownFilter(OwnRelation.COMPLETED_BY_ME, p, Due.ANY))
                                .total())
                .isZero();
        assertThat(taskReads.mine(other, ownFilter(OwnRelation.CREATED, foreign, Due.ANY)).total())
                .isZero();
        code(() -> taskReads.detail(other, foreign, unrelated), ApiErrorCode.RESOURCE_NOT_FOUND);
    }

    @Test
    void importantTaskEventsNotifyOnlyCurrentRecipientsAndDeduplicateCreatorAndAssignee() {
        UUID p = create("ENGINEERING", "IN_PROGRESS");
        join(p, other);
        join(p, admin);
        UUID task = add(other, p, "Notification contract", null, null);
        taskWrites.assign(owner, p, task, taskGuard(owner, p, task), id(other), true);
        taskWrites.claim(admin, p, task, taskGuard(admin, p, task));
        taskWrites.edit(
                owner,
                p,
                task,
                taskGuard(owner, p, task),
                new TaskSpec("Ordinary title edit", null, Priority.NORMAL, null, null, null));
        taskWrites.edit(
                owner,
                p,
                task,
                taskGuard(owner, p, task),
                new TaskSpec(
                        "Ordinary title edit",
                        null,
                        Priority.NORMAL,
                        null,
                        at.plusSeconds(600),
                        null));
        taskWrites.state(admin, p, task, taskGuard(admin, p, task), State.BLOCKED);
        taskWrites.state(admin, p, task, taskGuard(admin, p, task), State.BLOCKED);
        taskWrites.complete(admin, p, task, taskGuard(admin, p, task), null);
        taskWrites.reopen(admin, p, task, taskGuard(admin, p, task));
        taskWrites.assign(owner, p, task, taskGuard(owner, p, task), id(other), false);
        var inbox = inbox();
        inbox.deliverBatch(100);
        var contexts = noticeContexts(inbox);
        var affected =
                inbox.list(other).stream()
                        .filter(
                                row ->
                                        row.kind().equals("PROJECT_TASK_DEADLINE_CHANGED")
                                                || row.kind().equals("PROJECT_TASK_BLOCKED"))
                        .toList();
        var detail = taskReads.detail(other, p, task).body();
        var expected =
                new NoticeContext(
                        NoticeContext.State.AVAILABLE,
                        new NoticeContext.Destination(NoticeContext.Target.PROJECT_TASK, task, p),
                        detail.title(),
                        at.plusSeconds(600));
        assertThat(affected)
                .hasSize(2)
                .allSatisfy(row -> assertThat(contexts.open(other, row.id())).isEqualTo(expected));
        var impact = membership.exitImpact(other, p);
        membership.leave(
                other,
                p,
                impact.managementVersion(),
                impact.ownerSetVersion(),
                "\"v" + impact.managementVersion() + "\"",
                true,
                key(),
                "leave");
        code(() -> taskReads.detail(other, p, task), ApiErrorCode.RESOURCE_NOT_FOUND);
        assertThat(affected)
                .allSatisfy(
                        row ->
                                assertThat(contexts.open(other, row.id()))
                                        .isEqualTo(NoticeContext.missing()));
        taskWrites.delete(owner, p, task, taskGuard(owner, p, task));
        var notices =
                jdbc.sql(
                                """
                SELECT o.kind || ':' || o.recipient_id AS recipient
                FROM laslog.platform_notification_outbox o JOIN laslog.project_changes a USING(event_id)
                WHERE a.project_id=:p AND a.target_id=:task
                """)
                        .param("p", p)
                        .param("task", task)
                        .query(String.class)
                        .list();
        assertThat(notices)
                .containsExactlyInAnyOrder(
                        "PROJECT_TASK_ASSIGNED:" + id(other),
                        "PROJECT_TASK_CLAIMED:" + id(other),
                        "PROJECT_TASK_DEADLINE_CHANGED:" + id(other),
                        "PROJECT_TASK_DEADLINE_CHANGED:" + id(admin),
                        "PROJECT_TASK_BLOCKED:" + id(other),
                        "PROJECT_TASK_COMPLETED:" + id(other),
                        "PROJECT_TASK_REOPENED:" + id(other),
                        "PROJECT_TASK_UNASSIGNED:" + id(other),
                        "PROJECT_TASK_DELETED:" + id(admin));
    }

    @Test
    void taskAudienceSkipsAuthoritativelyDeniedMemberWithoutEndingTheirAssignment() {
        UUID p = create("ENGINEERING", "IN_PROGRESS");
        join(p, other);
        join(p, admin);
        UUID task = add(owner, p, "Current assignments", null, null);
        taskWrites.assign(owner, p, task, taskGuard(owner, p, task), id(admin), true);

        // An eligible denial has side effects; a watermark-only denial is not authoritative.
        for (EntryActor target : List.of(other, admin)) {
            var denied =
                    new SsoAccessObservation(
                            ISSUER,
                            target.subject(),
                            new SsoAccessState(
                                    "profile-test",
                                    SsoAccessState.Decision.DENIED,
                                    SsoAccessState.Reason.DELETION_PENDING,
                                    2,
                                    at),
                            UUID.randomUUID(),
                            observations.issueQueryOrder(),
                            at,
                            at.plusSeconds(60),
                            false);
            var generation = observations.generation(ISSUER);
            if (target == other) observations.record(denied, generation);
            else observations.recordExpiredWatermark(denied, generation);
        }

        assertThat(
                        taskWrites
                                .assign(owner, p, task, taskGuard(owner, p, task), id(other), true)
                                .notificationStatus())
                .isEqualTo("NOT_REQUIRED");
        taskWrites.edit(
                owner,
                p,
                task,
                taskGuard(owner, p, task),
                new TaskSpec(
                        "Current assignments",
                        null,
                        Priority.NORMAL,
                        null,
                        at.plusSeconds(60),
                        null));
        assertThat(taskReads.detail(owner, p, task).body().participants())
                .extracting(Participant::principalId)
                .containsExactlyInAnyOrder(id(other), id(admin));
        assertThat(
                        jdbc.sql(
                                        """
                    SELECT o.recipient_id FROM laslog.platform_notification_outbox o
                    JOIN laslog.project_changes c USING (event_id)
                    WHERE c.project_id=:project AND c.target_id=:task
                      AND o.kind='PROJECT_TASK_DEADLINE_CHANGED'
                    """)
                                .param("project", p)
                                .param("task", task)
                                .query(UUID.class)
                                .list())
                .containsExactly(id(admin));
    }

    @Test
    void concurrentEngineeringCompletionsPromptTheOwnerOnceAcrossAllStages() throws Exception {
        UUID p = create("ENGINEERING", "IN_PROGRESS");
        join(p, other);
        join(p, admin);
        UUID stage = progress(p).primaryStageId();
        UUID grouped = add(other, p, "Grouped", stage, null);
        UUID ungrouped = add(admin, p, "Ungrouped", null, null);
        taskWrites.claim(other, p, grouped, taskGuard(other, p, grouped));
        taskWrites.claim(admin, p, ungrouped, taskGuard(admin, p, ungrouped));
        progressWrites.mode(owner, p, progressGuard(owner, p), true, 100);
        assertThat(readinessNotices(p)).isEmpty();

        var a = taskGuard(other, p, grouped);
        var b = taskGuard(admin, p, ungrouped);
        assertThat(
                        race(
                                () -> taskWrites.complete(other, p, grouped, a, null),
                                () -> taskWrites.complete(admin, p, ungrouped, b, null)))
                .allSatisfy(result -> assertThat(result).isInstanceOf(Receipt.class));
        assertThat(taskWrites.complete(other, p, grouped, a, null).repeated()).isTrue();
        taskWrites.edit(
                other,
                p,
                grouped,
                taskGuard(other, p, grouped),
                new TaskSpec("Renamed", null, Priority.NORMAL, stage, null, null));
        assertThat(readinessNotices(p)).containsExactly(p + ":" + id(owner));
        assertThat(profileQueries.profile(owner, p).businessStatus()).isEqualTo("IN_PROGRESS");
        assertThat(progress(p).stages().getFirst().completedAt()).isNull();
        var inbox = inbox();
        inbox.deliverBatch(100);
        var contexts = noticeContexts(inbox);
        assertThat(inbox.list(owner))
                .filteredOn(row -> row.kind().equals("PROJECT_READY_TO_COMPLETE"))
                .singleElement()
                .satisfies(
                        row ->
                                assertThat(contexts.open(owner, row.id()).destination())
                                        .isEqualTo(
                                                new NoticeContext.Destination(
                                                        NoticeContext.Target.PROJECT, p, null)));

        taskWrites.reopen(owner, p, grouped, taskGuard(owner, p, grouped));
        taskWrites.complete(owner, p, grouped, taskGuard(owner, p, grouped), null);
        assertThat(readinessNotices(p)).containsExactly(p + ":" + id(owner));
    }

    @Test
    void roundedHundredPercentDoesNotPromptUntilTheLastOutstandingTaskFinishes() {
        UUID p = create("ENGINEERING", "IN_PROGRESS");
        join(p, other);
        UUID last = add(other, p, "Last", null, null);
        jdbc.sql(
                        """
                INSERT INTO laslog.project_tasks(project_id,task_id,creator_id,title,priority,state,
                    created_at,updated_at,completed_at,completed_by)
                SELECT :p,gen_random_uuid(),:owner,'Finished ' || n,1,'COMPLETED',:at,:at,:at,:owner
                FROM generate_series(1,199) n
                """)
                .param("p", p)
                .param("owner", id(owner))
                .param("at", at.atOffset(ZoneOffset.UTC))
                .update();
        assertThat(progress(p).engineeringTasks()).isEqualTo(new Counts(200, 199, 100));
        taskWrites.claim(other, p, last, taskGuard(other, p, last));
        taskWrites.state(other, p, last, taskGuard(other, p, last), State.IN_PROGRESS);
        assertThat(readinessNotices(p)).isEmpty();
        taskWrites.complete(other, p, last, taskGuard(other, p, last), null);
        assertThat(readinessNotices(p)).containsExactly(p + ":" + id(owner));
    }

    @Test
    void milestoneReadinessFollowsMovesAndDeletesButDoesNotPromptForEmptyOrMarkedScopes() {
        UUID p = create("LONG_TERM", "IN_PROGRESS");
        join(p, other);
        UUID first = milestone(p, "First"), second = milestone(p, "Second");
        UUID marked = milestone(p, "Marked");
        progressWrites.mark(owner, p, marked, progressGuard(owner, p), true);
        UUID done = add(other, p, "Done", first, null);
        UUID outstanding = add(other, p, "Outstanding", first, null);
        UUID orphan = add(other, p, "Ungrouped", null, null);
        UUID onlyMarkedTask = add(other, p, "Marked scope task", marked, null);
        taskWrites.claim(other, p, done, taskGuard(other, p, done));
        taskWrites.complete(other, p, done, taskGuard(other, p, done), null);
        taskWrites.claim(other, p, onlyMarkedTask, taskGuard(other, p, onlyMarkedTask));
        taskWrites.complete(other, p, onlyMarkedTask, taskGuard(other, p, onlyMarkedTask), null);
        assertThat(readinessNotices(p)).isEmpty();

        taskWrites.edit(
                other,
                p,
                outstanding,
                taskGuard(other, p, outstanding),
                new TaskSpec("Outstanding", null, Priority.NORMAL, second, null, null));
        taskWrites.edit(
                other,
                p,
                done,
                taskGuard(other, p, done),
                new TaskSpec("Done", null, Priority.NORMAL, second, null, null));
        taskWrites.delete(other, p, orphan, taskGuard(other, p, orphan));
        taskWrites.delete(other, p, outstanding, taskGuard(other, p, outstanding));
        assertThat(readinessNotices(p))
                .containsExactlyInAnyOrder(first + ":" + id(owner), second + ":" + id(owner));

        taskWrites.reopen(other, p, done, taskGuard(other, p, done));
        taskWrites.delete(other, p, done, taskGuard(other, p, done));
        assertThat(readinessNotices(p))
                .containsExactlyInAnyOrder(first + ":" + id(owner), second + ":" + id(owner));

        var completed = new TaskSpec("Marked scope task", null, Priority.NORMAL, first, null, null);
        taskWrites.edit(other, p, onlyMarkedTask, taskGuard(other, p, onlyMarkedTask), completed);
        assertThat(readinessNotices(p))
                .containsExactlyInAnyOrder(
                        first + ":" + id(owner), second + ":" + id(owner), first + ":" + id(owner));
    }

    @Test
    void readinessIntentFailureRollsBackCompletionAndAllowsExactRetry() {
        UUID p = create("ENGINEERING", "PREPARING");
        join(p, other);
        UUID task = add(other, p, "Final task", null, null);
        taskWrites.claim(other, p, task, taskGuard(other, p, task));
        var checked = taskGuard(other, p, task);
        jdbc.sql(
                        """
                CREATE FUNCTION laslog.reject_readiness_fixture() RETURNS trigger LANGUAGE plpgsql AS $$
                BEGIN IF NEW.kind='PROJECT_READY_TO_COMPLETE' THEN RAISE EXCEPTION 'missing mandatory readiness'; END IF; RETURN NEW; END $$
                """)
                .update();
        jdbc.sql(
                        "CREATE TRIGGER reject_readiness_fixture BEFORE INSERT ON laslog.platform_notification_outbox FOR EACH ROW EXECUTE FUNCTION laslog.reject_readiness_fixture()")
                .update();
        try {
            assertThatThrownBy(() -> taskWrites.complete(other, p, task, checked, null))
                    .isInstanceOf(DataAccessException.class);
            assertThat(taskReads.detail(other, p, task).body().state()).isEqualTo(State.TODO);
            assertThat(taskReads.detail(other, p, task).etag()).isEqualTo(checked.match());
            assertThat(readinessNotices(p)).isEmpty();
            code(
                    () -> membership.status(other, null, checked.key()),
                    ApiErrorCode.RESOURCE_NOT_FOUND);
        } finally {
            jdbc.sql("DROP TRIGGER reject_readiness_fixture ON laslog.platform_notification_outbox")
                    .update();
            jdbc.sql("DROP FUNCTION laslog.reject_readiness_fixture()").update();
        }
        assertThat(taskWrites.complete(other, p, task, checked, null).notificationStatus())
                .isEqualTo("INTENT_RECORDED");
        assertThat(taskWrites.complete(other, p, task, checked, null).repeated()).isTrue();
        assertThat(readinessNotices(p)).containsExactly(p + ":" + id(owner));
    }

    @Test
    void onlyRealStageAndModeChangesAdvanceProgressActivity() {
        UUID p = create("ENGINEERING", "IN_PROGRESS");
        UUID stage = progress(p).primaryStageId();
        wall.current = at.plusSeconds(1);
        progressWrites.edit(owner, p, stage, progressGuard(owner, p), "Renamed", "Notes");
        assertThat(progress(p).lastActivity()).isEqualTo(at.plusSeconds(1));
        wall.current = at.plusSeconds(2);
        progressWrites.edit(owner, p, stage, progressGuard(owner, p), "Renamed", "Notes");
        assertThat(progress(p).lastActivity()).isEqualTo(at.plusSeconds(1));
        progressWrites.mode(owner, p, progressGuard(owner, p), true, 100);
        assertThat(progress(p).lastActivity()).isEqualTo(at.plusSeconds(2));
        wall.current = at.plusSeconds(3);
        progressWrites.mode(owner, p, progressGuard(owner, p), true, 100);
        assertThat(progress(p).lastActivity()).isEqualTo(at.plusSeconds(2));
        assertThat(readinessNotices(p)).isEmpty();
    }

    private UUID milestone(UUID project, String name) {
        return progressWrites
                .create(owner, project, progressGuard(owner, project), name, null)
                .targetId();
    }

    private List<String> readinessNotices(UUID project) {
        return jdbc.sql(
                        """
                SELECT concat(a.target_id, ':', o.recipient_id) AS recipient
                FROM laslog.platform_notification_outbox o JOIN laslog.project_changes a USING(event_id)
                WHERE a.project_id=:p AND o.kind IN ('PROJECT_READY_TO_COMPLETE','PROJECT_MILESTONE_READY_TO_COMPLETE')
                """)
                .param("p", project)
                .query(String.class)
                .list();
    }

    private static TaskFilter ownFilter(OwnRelation relation, UUID project, Due due) {
        return new TaskFilter(
                null,
                null,
                null,
                null,
                null,
                null,
                false,
                relation,
                project,
                due,
                false,
                false,
                false,
                NumberedPageParameters.parse(null, null));
    }

    private List<Object> race(Callable<Receipt> first, Callable<Receipt> second) throws Exception {
        var barrier = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var a = pool.submit(() -> attempt(barrier, first));
            var b = pool.submit(() -> attempt(barrier, second));
            return List.of(a.get(10, TimeUnit.SECONDS), b.get(10, TimeUnit.SECONDS));
        }
    }

    private static Object attempt(CyclicBarrier barrier, Callable<Receipt> act) throws Exception {
        barrier.await(5, TimeUnit.SECONDS);
        try {
            return act.call();
        } catch (ApiException failure) {
            return failure.code();
        }
    }

    private UUID create(String type, String state) {
        return service.create(owner, "Task fixture", null, type, state, true, key(), "fixture")
                .projectId();
    }

    private void join(UUID p, EntryActor actor) {
        assertThat(members.join(UUID.randomUUID(), p, id(actor), at)).isEqualTo(1);
    }

    private void appoint(UUID p, EntryActor actor) {
        jdbc.sql(
                        "INSERT INTO laslog.project_administrator_assignments(assignment_id,project_id,principal_id,created_at) VALUES(:a,:p,:u,:at)")
                .param("a", UUID.randomUUID())
                .param("p", p)
                .param("u", id(actor))
                .param("at", at.atOffset(ZoneOffset.UTC))
                .update();
    }

    private UUID add(EntryActor creator, UUID project, String title, UUID stage, Integer cap) {
        return taskWrites
                .create(
                        creator,
                        project,
                        progressGuard(creator, project),
                        new TaskSpec(title, null, Priority.NORMAL, stage, null, cap))
                .targetId();
    }

    private ProgressView progress(UUID p) {
        return taskReads.progress(owner, p).body();
    }

    private Request progressGuard(EntryActor actor, UUID p) {
        return request(taskReads.progress(actor, p).etag());
    }

    private Request taskGuard(EntryActor actor, UUID p, UUID task) {
        return request(taskReads.detail(actor, p, task).etag());
    }

    private Request request(String tag) {
        return new Request(tag, key(), "test-request");
    }

    private static TaskFilter filter(
            BusinessStatus status, boolean archive, String page, String q) {
        return new TaskFilter(
                null,
                null,
                null,
                q,
                null,
                status,
                archive,
                null,
                null,
                null,
                false,
                false,
                false,
                NumberedPageParameters.parse(page, "1"));
    }
}
