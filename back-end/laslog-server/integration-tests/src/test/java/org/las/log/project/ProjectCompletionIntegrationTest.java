package org.las.log.project;

import static org.assertj.core.api.Assertions.*;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.NumberedPageParameters;
import org.las.log.api.ResourceVersion;
import org.las.log.platform.notification.NoticeContext;
import org.las.log.project.ProjectCompletions.Input;
import org.las.log.project.ProjectProfileService.Guard;
import org.las.log.reference.ReferenceBacklinks;
import org.las.log.reference.ReferenceKey;
import org.las.log.reference.ReferenceProjection;
import org.las.log.reference.ReferenceResolver;
import org.springframework.dao.DataAccessException;
import org.springframework.transaction.support.TransactionTemplate;

class ProjectCompletionIntegrationTest extends ProjectProfileFixture {
    private static final NumberedPageParameters FIRST = NumberedPageParameters.parse(null, null);

    @Test
    void earlyCompletionReopenAndNewCompletionKeepSeparatePublicHistory() {
        UUID project = create(), foreign = create();
        assertThat(members.join(UUID.randomUUID(), project, id(other), at)).isOne();
        access.current(other.subject());
        jdbc.sql(
                        "UPDATE laslog.projects SET visibility='PROJECT_PRIVATE' WHERE project_id=:project")
                .param("project", project)
                .update();
        var checked = guard(project);
        String key = key();
        var receipt =
                change(
                        project,
                        "COMPLETED",
                        null,
                        new Input("**First result**", null),
                        checked,
                        key);
        assertThat(
                        change(
                                project,
                                "COMPLETED",
                                null,
                                new Input("**First result**", null),
                                checked,
                                key))
                .satisfies(
                        replay -> {
                            assertThat(replay.repeated()).isTrue();
                            assertThat(replay.operationId()).isEqualTo(receipt.operationId());
                        });
        code(
                () ->
                        change(
                                project,
                                "COMPLETED",
                                null,
                                new Input("Altered result", null),
                                checked,
                                key),
                ApiErrorCode.IDEMPOTENCY_CONFLICT);
        var first =
                completionOperations.completionHistory(owner, project, FIRST).items().getFirst();
        assertThat(first.completedAt()).isEqualTo(at);
        assertThat(first.reopenedAt()).isNull();
        code(
                () -> completionOperations.completion(owner, foreign, first.completionId()),
                ApiErrorCode.RESOURCE_NOT_FOUND);

        var inbox = inbox();
        inbox.deliverBatch(100);
        var notice =
                inbox.list(other).stream()
                        .filter(row -> row.kind().equals("PROJECT_COMPLETED"))
                        .findFirst()
                        .orElseThrow();
        var contexts = noticeContexts(inbox);
        var view =
                new NoticeContext(
                        NoticeContext.State.AVAILABLE,
                        new NoticeContext.Destination(NoticeContext.Target.PROJECT, project, null),
                        profileQueries.profile(other, project).name(),
                        null);
        assertThat(
                        completionOperations
                                .completion(other, project, first.completionId())
                                .summaryMarkdown())
                .isEqualTo("**First result**");
        assertThat(contexts.open(other, notice.id())).isEqualTo(view);

        wall.current = at.plusSeconds(1);
        change(project, "IN_PROGRESS", null, null, guard(project), key());
        assertThat(contexts.open(other, notice.id())).isEqualTo(view);
        assertThat(completionOperations.completion(owner, project, first.completionId()))
                .satisfies(
                        document -> {
                            assertThat(document.summaryMarkdown()).isEqualTo("**First result**");
                            assertThat(document.reopenedAt()).isEqualTo(at.plusSeconds(1));
                        });
        wall.current = at.plusSeconds(2);
        var legacy = guard(project);
        String legacyKey = key();
        change(project, "COMPLETED", "**only an audit note**", null, legacy, legacyKey);
        assertThat(
                        change(
                                        project,
                                        "COMPLETED",
                                        "**only an audit note**",
                                        null,
                                        legacy,
                                        legacyKey)
                                .repeated())
                .isTrue();
        var history = completionOperations.completionHistory(owner, project, FIRST);
        assertThat(history.total()).isEqualTo(2);
        assertThat(history.items().getFirst().completionId()).isNotEqualTo(first.completionId());
        assertThat(
                        completionOperations
                                .completion(
                                        owner, project, history.items().getFirst().completionId())
                                .summaryMarkdown())
                .isNull();
        var impact = membership.exitImpact(other, project);
        membership.leave(
                other,
                project,
                impact.managementVersion(),
                impact.ownerSetVersion(),
                "\"v" + impact.managementVersion() + "\"",
                true,
                key(),
                "leave");
        code(
                () -> completionOperations.completion(other, project, first.completionId()),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        assertThat(contexts.open(other, notice.id())).isEqualTo(NoticeContext.missing());
    }

    @Test
    void concurrentUploadRecoveryAdoptsOneExactOccurrenceAndVerifiesItsRestoredBinding()
            throws Exception {
        UUID project = create(), foreign = create(), uploadKey = UUID.randomUUID();
        var checked = guard(project);
        assertThat(
                        completionOperations
                                .completionUpload(
                                        owner, project, checked, tag(checked), null, uploadKey)
                                .available())
                .isFalse();
        byte[] image = png();
        var reading = new CountDownLatch(1);
        var finish = new CountDownLatch(1);
        var gated =
                new FilterInputStream(new ByteArrayInputStream(image)) {
                    @Override
                    public int read(byte[] bytes, int offset, int length) throws IOException {
                        reading.countDown();
                        try {
                            if (!finish.await(10, TimeUnit.SECONDS))
                                throw new IOException("Upload not released");
                        } catch (InterruptedException interrupted) {
                            Thread.currentThread().interrupt();
                            throw new IOException(interrupted);
                        }
                        return super.read(bytes, offset, length);
                    }
                };
        ProjectCompletions.Upload staged;
        try (var workers = Executors.newSingleThreadExecutor()) {
            var first =
                    workers.submit(
                            () ->
                                    completionOperations.stageCompletionImage(
                                            owner,
                                            project,
                                            checked,
                                            tag(checked),
                                            null,
                                            uploadKey,
                                            image.length,
                                            gated));
            try {
                assertThat(reading.await(5, TimeUnit.SECONDS)).isTrue();
                code(
                        () ->
                                completionOperations.stageCompletionImage(
                                        owner,
                                        project,
                                        checked,
                                        tag(checked),
                                        null,
                                        uploadKey,
                                        image.length,
                                        new ByteArrayInputStream(image)),
                        ApiErrorCode.FILE_UPLOAD_IN_PROGRESS);
            } finally {
                finish.countDown();
            }
            staged = first.get(10, TimeUnit.SECONDS);
        }
        assertThat(
                        completionOperations.completionUpload(
                                owner, project, checked, tag(checked), null, uploadKey))
                .isEqualTo(staged);
        code(
                () ->
                        completionOperations.completionImage(
                                owner,
                                project,
                                staged.attemptId(),
                                staged.imageId(),
                                read -> read.image()),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        var otherScope = guard(foreign);
        code(
                () ->
                        change(
                                foreign,
                                "COMPLETED",
                                null,
                                new Input(null, staged.attemptId()),
                                otherScope,
                                key()),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        assertThat(profileQueries.profile(owner, foreign).businessStatus()).isEqualTo("PREPARING");

        String markdown =
                "![Result](/api/v1/projects/"
                        + project
                        + "/media/completion/"
                        + staged.attemptId()
                        + "/"
                        + staged.imageId()
                        + "/content?disposition=inline)";
        change(project, "COMPLETED", null, new Input(markdown, staged.attemptId()), checked, key());
        assertThat(
                        completionOperations
                                .completion(owner, project, staged.attemptId())
                                .summaryMarkdown())
                .isEqualTo(markdown);
        assertThat(
                        completionOperations.<UUID>completionImage(
                                owner,
                                project,
                                staged.attemptId(),
                                staged.imageId(),
                                read -> read.image().imageId()))
                .isEqualTo(staged.imageId());
        change(project, "IN_PROGRESS", null, null, guard(project), key());
        assertThat(
                        completionOperations.<UUID>completionImage(
                                owner,
                                project,
                                staged.attemptId(),
                                staged.imageId(),
                                read -> read.image().imageId()))
                .isEqualTo(staged.imageId());

        var media =
                new ProjectMediaIntegrity(
                        ownerMedia,
                        transactions,
                        List.of(new ProjectCompletions(completionRows, documents(), references())));
        media.verifyDocuments();
        new TransactionTemplate(transactions)
                .executeWithoutResult(
                        status -> {
                            assertThat(
                                            jdbc.sql(
                                                            """
                    UPDATE laslog.project_media_documents SET state='RELEASED'
                    WHERE project_id=:project AND document_kind='PROJECT_COMPLETION' AND document_id=:occurrence
                    """)
                                                    .param("project", project)
                                                    .param("occurrence", staged.attemptId())
                                                    .update())
                                    .isEqualTo(1);
                            code(media::verifyDocuments, ApiErrorCode.FILE_STORAGE_UNAVAILABLE);
                            status.setRollbackOnly();
                        });
        media.verifyDocuments();
    }

    @Test
    void pickerRequiresCompletionAuthorityAndOmitsUnreadableTargetsWithoutCreatingAnOccurrence() {
        UUID project = create();
        var reader = actor();
        UUID hidden =
                service.create(
                                reader,
                                "Private target",
                                null,
                                "LONG_TERM",
                                "PREPARING",
                                true,
                                key(),
                                "fixture")
                        .projectId();
        privateProject(hidden);
        assertThat(members.join(UUID.randomUUID(), project, id(reader), at)).isEqualTo(1);
        var target = new ReferenceKey(ReferenceKey.Kind.PROJECT, project);
        var protectedTarget = new ReferenceKey(ReferenceKey.Kind.PROJECT, hidden);
        code(
                () ->
                        completionOperations.qualifyCompletionTargets(
                                reader, project, List.of(target)),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        assertThat(
                        completionOperations.qualifyCompletionTargets(
                                owner, project, List.of(target, protectedTarget)))
                .extracting(ReferenceProjection::id)
                .containsExactly(project);
        code(
                () ->
                        change(
                                project,
                                "COMPLETED",
                                null,
                                new Input(":project[]{id=\"" + hidden + "\"}", null),
                                guard(project),
                                key()),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        assertThat(profileQueries.profile(owner, project).businessStatus()).isEqualTo("PREPARING");
        assertThat(completionOperations.completionHistory(owner, project, FIRST).total()).isZero();
        assertThat(completionOperations.completionHistory(reader, hidden, FIRST).total()).isZero();
        change(project, "COMPLETED", null, null, guard(project), key());
        code(
                () ->
                        completionOperations.qualifyCompletionTargets(
                                owner, project, List.of(target)),
                ApiErrorCode.STATE_CONFLICT);
    }

    @Test
    void backlinksCountOnlyCurrentlyReadableExactOccurrencesAcrossPages() {
        UUID targetProject = create(),
                first = create(),
                second = create(),
                privateProject = create();
        var target = new ReferenceKey(ReferenceKey.Kind.PROJECT, targetProject);
        var firstOccurrence = referenceFrom(first, targetProject);
        var secondOccurrence = referenceFrom(second, targetProject);
        var privateOccurrence = referenceFrom(privateProject, targetProject);
        privateProject(privateProject);
        var graph =
                new ReferenceBacklinks(
                        new ReferenceResolver(List.of(new ProjectReferenceOwner(projects, time))),
                        List.of(new ProjectCompletionBacklinks(completionRows, projects, time)));
        var tx = new TransactionTemplate(transactions);
        var reader = facts.ownWithReadiness(ISSUER, other.subject());
        var expected =
                Stream.of(firstOccurrence, secondOccurrence)
                        .sorted(Comparator.comparing(UUID::toString))
                        .toList();

        var page = tx.execute(status -> graph.read(reader, target, null, null, 1));
        assertThat(page.items())
                .extracting(ReferenceBacklinks.Link::id)
                .containsExactly(expected.getFirst());
        assertThat(page.next().id()).isEqualTo(expected.getFirst());
        var next = tx.execute(status -> graph.read(reader, target, null, page.next(), 1));
        assertThat(next.items())
                .extracting(ReferenceBacklinks.Link::id)
                .containsExactly(expected.getLast());
        assertThat(next.next()).isNull();
        code(
                () -> completionOperations.completion(other, privateProject, privateOccurrence),
                ApiErrorCode.RESOURCE_NOT_FOUND);

        UUID revoked = next.items().getFirst().projectId();
        privateProject(revoked);
        var changed = tx.execute(status -> graph.read(reader, target, null, page.next(), 1));
        assertThat(changed.items()).isEmpty();
        assertThat(changed.next()).isNull();
        code(
                () -> completionOperations.completion(other, revoked, expected.getLast()),
                ApiErrorCode.RESOURCE_NOT_FOUND);
    }

    private UUID referenceFrom(UUID project, UUID target) {
        String markdown = ":project[]{id=\"" + target + "\"}";
        change(project, "COMPLETED", null, new Input(markdown, null), guard(project), key());
        var occurrence =
                completionOperations
                        .completionHistory(owner, project, FIRST)
                        .items()
                        .getFirst()
                        .completionId();
        assertThat(completionOperations.completion(owner, project, occurrence).resources())
                .extracting(ReferenceProjection::id)
                .containsExactly(target);
        return occurrence;
    }

    private void privateProject(UUID project) {
        jdbc.sql(
                        "UPDATE laslog.projects SET visibility='PROJECT_PRIVATE' WHERE project_id=:project")
                .param("project", project)
                .update();
    }

    @Test
    void failedMandatoryCompletionIntentRollsBackStatusRecordAndReplayKey() {
        UUID project = create();
        assertThat(members.join(UUID.randomUUID(), project, id(other), at)).isEqualTo(1);
        var checked = guard(project);
        String original = key();
        var structured = new Input("Only after acceptance", null);
        jdbc.sql(
                        """
                CREATE FUNCTION laslog.fixture_reject_v102_notice() RETURNS trigger LANGUAGE plpgsql AS $$
                BEGIN
                    IF NEW.kind='PROJECT_COMPLETED' AND EXISTS (
                        SELECT 1 FROM laslog.project_completion_occurrences
                        WHERE completion_audit_id=NEW.event_id AND project_id=TG_ARGV[0]::uuid
                    ) THEN RAISE EXCEPTION 'required completion notice failed'; END IF;
                    RETURN NEW;
                END; $$
                """)
                .update();
        try {
            jdbc.sql(
                            "CREATE TRIGGER fixture_reject_v102_notice BEFORE INSERT ON laslog.platform_notification_outbox "
                                    + "FOR EACH ROW EXECUTE FUNCTION laslog.fixture_reject_v102_notice('"
                                    + project
                                    + "')")
                    .update();
            assertThatThrownBy(
                            () -> change(project, "COMPLETED", null, structured, checked, original))
                    .isInstanceOf(DataAccessException.class);
            assertThat(profileQueries.profile(owner, project).businessStatus())
                    .isEqualTo("PREPARING");
            assertThat(completionOperations.completionHistory(owner, project, FIRST).total())
                    .isZero();
        } finally {
            jdbc.sql(
                            "DROP TRIGGER IF EXISTS fixture_reject_v102_notice ON laslog.platform_notification_outbox")
                    .update();
            jdbc.sql("DROP FUNCTION laslog.fixture_reject_v102_notice()").update();
        }
        var accepted = change(project, "COMPLETED", null, structured, checked, original);
        assertThat(accepted.repeated()).isFalse();
        assertThat(accepted.notificationStatus()).isEqualTo("INTENT_RECORDED");
        assertThat(completionOperations.completionHistory(owner, project, FIRST).total())
                .isEqualTo(1);
    }

    private UUID create() {
        return service.create(
                        owner,
                        "Completion fixture",
                        null,
                        "ENGINEERING",
                        "PREPARING",
                        true,
                        key(),
                        "fixture")
                .projectId();
    }

    private Guard guard(UUID project) {
        var scope = queries.authority(owner, project);
        return new Guard(
                Long.parseLong(scope.managementVersion()),
                Long.parseLong(scope.ownerSetVersion()),
                true);
    }

    private ProjectMembershipService.Receipt change(
            UUID project, String state, String note, Input input, Guard checked, String key) {
        return service.changeBusinessStatus(
                owner, project, state, note, input, checked, tag(checked), key, "fixture");
    }

    private static String tag(Guard checked) {
        return new ResourceVersion(checked.managementVersion()).etag();
    }

    private static byte[] png() throws IOException {
        var bytes = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB), "png", bytes);
        return bytes.toByteArray();
    }
}
