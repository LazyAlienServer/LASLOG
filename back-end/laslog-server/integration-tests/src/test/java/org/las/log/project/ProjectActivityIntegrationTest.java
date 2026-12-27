package org.las.log.project;

import static org.assertj.core.api.Assertions.*;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import javax.imageio.ImageIO;
import org.apache.ibatis.executor.statement.StatementHandler;
import org.apache.ibatis.plugin.*;
import org.apache.ibatis.session.SqlSessionFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.las.log.api.ApiErrorCode;
import org.las.log.authorization.ContentAccess;
import org.las.log.interaction.ContentLikes;
import org.las.log.platform.entry.EntryActor;
import org.las.log.platform.notification.PlatformNotificationService;
import org.las.log.platform.notification.infrastructure.NotificationMapper;
import org.las.log.work.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;

class ProjectActivityIntegrationTest extends ProjectProfileFixture {
    @Autowired ProjectVisibilityMapper visibility;
    @Autowired ProjectTaskMapper tasks;
    @Autowired ContentLikes likes;
    @Autowired WorkMapper works;
    @Autowired WorkLikeAccessMapper workLikes;
    @Autowired WorkAttributionMapper attribution;
    @Autowired WorkOperationMapper workOperations;
    @Autowired WorkAuditMapper workAudit;
    @Autowired SqlSessionFactory sql;
    @Autowired NotificationMapper notices;
    ProjectActivityService feed;
    WorkInteractions workInteractions;
    ProjectProgressCommands progress;
    ProjectTaskQueries progressRead;

    @BeforeEach
    void activityServices() {
        var authority = new ProjectAuthority(projects, members, visibility, time);
        var projectAccess =
                new ProjectTaskAccess(
                        entry, authority, facts, tasks, sessions, access, time, ISSUER);
        var events = new ProjectActivityEvents(activityMapper, entry);
        feed =
                new ProjectActivityService(
                        projectAccess,
                        authority,
                        members,
                        activityMapper,
                        likes,
                        cursor,
                        entry,
                        events,
                        documents(),
                        time);
        var references = references();
        progress =
                new ProjectProgressCommands(
                        tasks,
                        new ProjectTaskWrite(projectAccess, tasks, members, entry),
                        documents(),
                        events,
                        references);
        progressRead = new ProjectTaskQueries(projectAccess, tasks, cursor, references);
        var workAccess = new ContentAccess(entry, facts, sessions, access, time, ISSUER);
        var workAuthority = new WorkAuthority(works, attribution, authority, time, () -> null);
        var workCommands = new WorkCommands(workOperations, workAudit, works, entry, time);
        workInteractions =
                new WorkInteractions(
                        workAccess, workAuthority, workLikes, likes, workCommands, cursor);
    }

    @Test
    void stagedImagesBindOnlyWithTheirExactPostAndRespectTheAggregateBudget() throws Exception {
        UUID project = createProject();
        members.join(UUID.randomUUID(), project, id(other), at);
        UUID draft = feed.reserveImages(owner, project);
        var image = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(32, 32, BufferedImage.TYPE_INT_RGB), "png", image);
        byte[] bytes = image.toByteArray();
        UUID first =
                feed.uploadImage(
                                owner,
                                project,
                                draft,
                                true,
                                null,
                                UUID.randomUUID(),
                                bytes.length,
                                new ByteArrayInputStream(bytes))
                        .imageId();
        code(
                () -> feed.imageCapacity(other, project, draft, true),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        code(
                () -> feed.readImage(other, project, draft, first, read -> read.image()),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        code(
                () ->
                        feed.uploadImage(
                                owner,
                                project,
                                draft,
                                true,
                                null,
                                UUID.randomUUID(),
                                10_000_000L,
                                new ByteArrayInputStream(bytes)),
                ApiErrorCode.FILE_LIMIT_EXCEEDED);
        UUID second =
                feed.uploadImage(
                                owner,
                                project,
                                draft,
                                true,
                                null,
                                UUID.randomUUID(),
                                bytes.length,
                                new ByteArrayInputStream(bytes))
                        .imageId();
        for (int i = 2; i < 9; i++) {
            feed.uploadImage(
                    owner,
                    project,
                    draft,
                    true,
                    null,
                    UUID.randomUUID(),
                    bytes.length,
                    new ByteArrayInputStream(bytes));
        }
        assertThat(feed.imageCapacity(owner, project, draft, true).usedImages()).isEqualTo(9);
        code(
                () ->
                        feed.uploadImage(
                                owner,
                                project,
                                draft,
                                true,
                                null,
                                UUID.randomUUID(),
                                bytes.length,
                                new ByteArrayInputStream(bytes)),
                ApiErrorCode.FILE_LIMIT_EXCEEDED);
        String body = "**Bridge** ![literal text](https://example.invalid/image.jpg)";
        var originalOrder = List.of(first, second);
        code(
                () -> feed.create(other, project, body, originalOrder, draft, key(), "test"),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        code(
                () ->
                        feed.create(
                                owner, project, body, List.of(first, first), draft, key(), "test"),
                ApiErrorCode.INVALID_REQUEST);
        String command = key();
        assertThat(
                        feed.create(owner, project, body, originalOrder, draft, command, "test")
                                .postId())
                .isEqualTo(draft);
        assertThat(
                        feed.create(owner, project, body, originalOrder, draft, command, "test")
                                .postId())
                .isEqualTo(draft);
        var prior = feed.post(owner, project, draft);
        assertThat(prior.body()).isEqualTo(body);
        assertThat(prior.imageIds()).containsExactly(first, second);
        var integrity =
                new ProjectMediaIntegrity(
                        ownerMedia,
                        transactions,
                        List.of(ProjectActivityService.imageOwner(activityMapper)));
        integrity.verifyDocuments();
        jdbc.sql(
                        "ALTER TABLE laslog.platform_audit_events ADD CONSTRAINT post_edit_rollback "
                                + "CHECK (target_id <> '"
                                + draft
                                + "' OR action <> 'PROJECT_POST_EDITED') NOT VALID")
                .update();
        try {
            assertThatThrownBy(
                            () ->
                                    feed.edit(
                                            owner,
                                            project,
                                            draft,
                                            body,
                                            List.of(second),
                                            prior.etag(),
                                            "test"))
                    .isInstanceOf(DataAccessException.class);
            assertThat(feed.post(other, project, draft))
                    .satisfies(
                            row -> {
                                assertThat(row.etag()).isEqualTo(prior.etag());
                                assertThat(row.imageIds()).containsExactly(first, second);
                            });
            integrity.verifyDocuments();
        } finally {
            jdbc.sql("ALTER TABLE laslog.platform_audit_events DROP CONSTRAINT post_edit_rollback")
                    .update();
        }
        feed.edit(owner, project, draft, body, List.of(second, first), prior.etag(), "test");
        var reordered = feed.post(owner, project, draft);
        assertThat(reordered.etag()).isNotEqualTo(prior.etag());
        assertThat(reordered.imageIds()).containsExactly(second, first);
        integrity.verifyDocuments();
        UUID visible = feed.readImage(other, project, draft, first, read -> read.image().imageId());
        assertThat(visible).isEqualTo(first);
        UUID unrelated =
                feed.create(owner, project, "Unrelated", List.of(), null, key(), "test").postId();
        jdbc.sql(
                        "UPDATE laslog.project_posts SET image_ids=ARRAY[:image]::uuid[] WHERE post_id=:post")
                .param("post", unrelated)
                .param("image", first)
                .update();
        try {
            code(integrity::verifyDocuments, ApiErrorCode.FILE_STORAGE_UNAVAILABLE);
        } finally {
            jdbc.sql("UPDATE laslog.project_posts SET image_ids='{}'::uuid[] WHERE post_id=:post")
                    .param("post", unrelated)
                    .update();
        }
        code(
                () -> feed.readImage(other, project, unrelated, first, read -> read.image()),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        code(
                () ->
                        feed.edit(
                                owner,
                                project,
                                unrelated,
                                "Foreign reference",
                                List.of(first),
                                feed.post(owner, project, unrelated).etag(),
                                "test"),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        feed.edit(owner, project, draft, "No attachment now", List.of(), reordered.etag(), "test");
        code(
                () -> feed.readImage(other, project, draft, first, read -> read.image()),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        feed.remove(owner, project, draft, feed.post(owner, project, draft).etag(), "test");
        code(() -> feed.post(other, project, draft), ApiErrorCode.RESOURCE_NOT_FOUND);
    }

    @Test
    void authorVersionsAndModerationDoNotSplitTheTimelineOrRewriteHistory() {
        UUID project = createProject();
        members.join(UUID.randomUUID(), project, id(other), at);
        String originalKey = key();
        UUID first =
                feed.create(other, project, "Original", List.of(), null, originalKey, "test")
                        .postId();
        assertThat(
                        feed.create(
                                        other,
                                        project,
                                        "Original",
                                        List.of(),
                                        null,
                                        originalKey,
                                        "test")
                                .postId())
                .isEqualTo(first);
        code(
                () -> feed.create(other, project, "Changed", List.of(), null, originalKey, "test"),
                ApiErrorCode.IDEMPOTENCY_CONFLICT);
        code(
                () ->
                        feed.create(
                                admin,
                                project,
                                "Not a project member",
                                List.of(),
                                null,
                                key(),
                                "test"),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        code(
                () -> feed.create(owner, project, "界".repeat(2001), List.of(), null, key(), "test"),
                ApiErrorCode.INVALID_REQUEST);
        var before = feed.post(owner, project, first);
        code(
                () -> feed.edit(owner, project, first, "Not my post", null, before.etag(), "test"),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        assertThat(feed.like(admin, project, first, true, "test").count()).isEqualTo("1");
        wall.current = at.plusSeconds(1);
        feed.edit(other, project, first, "Updated", null, before.etag(), "test");
        var edited = feed.post(other, project, first);
        assertThat(edited.occurredAt()).isEqualTo(before.occurredAt());
        assertThat(edited.editedAt()).isEqualTo(wall.current);
        assertThat(edited.likes().count()).isEqualTo("1");
        code(
                () -> feed.edit(other, project, first, "Stale", null, before.etag(), "test"),
                ApiErrorCode.PRECONDITION_FAILED);
        UUID second =
                feed.create(owner, project, "Replacement", List.of(), null, key(), "test").postId();
        feed.pin(owner, project, first, true, edited.etag(), "test");
        feed.pin(owner, project, second, true, feed.post(owner, project, second).etag(), "test");
        var list = feed.list(owner, project, "POST", 20, null);
        assertThat(list.pinned().id()).isEqualTo(second);
        assertThat(list.items())
                .extracting(ProjectActivityService.Activity::id)
                .containsExactly(first);
        assertThat(postNotices(first))
                .containsExactlyInAnyOrder(
                        "PROJECT_POST_LIKES", "PROJECT_POST_PINNED", "PROJECT_POST_PINNED");
        jdbc.sql(
                        "UPDATE laslog.project_memberships SET ended_at=:at WHERE project_id=:p AND principal_id=:u")
                .param("at", date(wall.current))
                .param("p", project)
                .param("u", id(other))
                .update();
        assertThat(feed.post(other, project, first).canEdit()).isFalse();
        feed.remove(owner, project, first, feed.post(owner, project, first).etag(), "test");
        code(() -> feed.post(owner, project, first), ApiErrorCode.RESOURCE_NOT_FOUND);
        assertThat(postNotices(first)).contains("PROJECT_POST_LIKES");
        assertThat(
                        jdbc.sql("SELECT count(*) FROM laslog.content_likes WHERE liked_post=:p")
                                .param("p", first)
                                .query(Long.class)
                                .single())
                .isZero();
    }

    @Test
    void publicationReusesOriginalPositionAndOneWorkLikeAcrossBothOwners() throws Exception {
        UUID project = createProject();
        UUID published = seedWork(project, "Released");
        UUID draft = seedWork(project, "Not published");
        assertThat(feed.list(owner, project, "WORK", 20, null).items()).isEmpty();
        works.state(published, "PUBLISHED", at);
        assertThat(feed.list(owner, project, "WORK", 20, null).items())
                .extracting(ProjectActivityService.Activity::id)
                .containsExactly(published);
        code(
                () -> workInteractions.desired(admin, draft, true, "test"),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        try (var threads = Executors.newFixedThreadPool(2)) {
            var start = new CountDownLatch(1);
            var first =
                    threads.submit(
                            () -> {
                                start.await();
                                return workInteractions.desired(admin, published, true, "test");
                            });
            var second =
                    threads.submit(
                            () -> {
                                start.await();
                                return workInteractions.desired(admin, published, true, "test");
                            });
            start.countDown();
            assertThat(first.get(10, TimeUnit.SECONDS).count()).isEqualTo("1");
            assertThat(second.get(10, TimeUnit.SECONDS).count()).isEqualTo("1");
        }
        var row = feed.list(admin, project, "WORK", 20, null).items().getFirst();
        assertThat(row.likes().likedByMe()).isTrue();
        assertThat(workInteractions.people(owner, published, 1, null).items())
                .extracting(ContentLikes.Person::principalId)
                .containsExactly(id(admin));
        // A project owner without confirmed work credit never receives the like notice.
        assertThat(postNotices(published)).doesNotContain("WORK_LIKES");
        works.state(published, "DRAFT", at.plusSeconds(2));
        assertThat(feed.list(owner, project, "WORK", 20, null).items()).isEmpty();
        works.state(published, "PUBLISHED", at.plusSeconds(4));
        var restored = feed.list(admin, project, "WORK", 20, null).items().getFirst();
        assertThat(restored.occurredAt()).isEqualTo(row.occurredAt());
        assertThat(restored.likes().likedByMe()).isTrue();
        assertThat(workInteractions.desired(admin, published, false, "test").count())
                .isEqualTo("0");
        assertThat(workInteractions.desired(admin, published, false, "test").count())
                .isEqualTo("0");
    }

    @Test
    void likeWindowCoalescesAndHistorySurvivesTheRecipientsLossOfScope() {
        UUID project = createProject();
        members.join(UUID.randomUUID(), project, id(other), at);
        UUID post =
                feed.create(
                                other,
                                project,
                                "A current project post",
                                List.of(),
                                null,
                                key(),
                                "test")
                        .postId();
        feed.like(other, project, post, true, "test");
        feed.like(owner, project, post, true, "test");
        feed.like(owner, project, post, false, "test");
        feed.like(owner, project, post, true, "test");
        feed.like(admin, project, post, true, "test");
        var events =
                jdbc.sql(
                                """
                SELECT a.event_id FROM laslog.platform_audit_events a
                JOIN laslog.platform_notification_outbox o USING(event_id)
                WHERE a.target_id=:post AND o.kind='PROJECT_POST_LIKES'
                """)
                        .param("post", post)
                        .query(UUID.class)
                        .list();
        assertThat(events).hasSize(1);
        UUID event = events.getFirst();
        var summary = feed.notice(other, event).summary();
        assertThat(summary.currentCount()).isEqualTo("3");
        assertThat(summary.windowCount()).isEqualTo("2");
        assertThat(summary.recentLikers())
                .extracting(ContentLikes.RecentLiker::handle)
                .containsExactlyInAnyOrder(handle(owner), handle(admin));
        code(() -> feed.notice(owner, event), ApiErrorCode.RESOURCE_NOT_FOUND);
        UUID unrelated =
                feed.create(other, project, "A separate post", List.of(), null, key(), "test")
                        .postId();
        feed.like(owner, project, unrelated, true, "test");
        assertThat(
                        jdbc.sql(
                                        """
                        SELECT count(*) FROM laslog.platform_audit_events a
                        JOIN laslog.platform_notification_outbox o USING(event_id)
                        WHERE a.target_id=:p AND o.kind='PROJECT_POST_LIKES'
                        """)
                                .param("p", unrelated)
                                .query(Long.class)
                                .single())
                .isEqualTo(1L);
        var inbox =
                new PlatformNotificationService(
                        notices, entry, access, sessions, wall, ISSUER, transactions);
        inbox.deliverBatch(100);
        var original =
                inbox.list(other).stream()
                        .filter(n -> n.eventId().equals(event))
                        .findFirst()
                        .orElseThrow();
        inbox.read(other, original.id());
        var read =
                inbox.list(other).stream()
                        .filter(n -> n.id().equals(original.id()))
                        .findFirst()
                        .orElseThrow();
        assertThat(read.readAt()).isNotNull();

        jdbc.sql("UPDATE laslog.platform_profiles SET suspended=true WHERE principal_id=:u")
                .param("u", id(admin))
                .update();
        assertThat(feed.notice(other, event).summary().recentLikers())
                .extracting(ContentLikes.RecentLiker::handle)
                .containsExactly(handle(owner));
        wall.current = at.plusSeconds(3601);
        for (int i = 0; i < 3; i++) {
            var newer = actor();
            feed.like(newer, project, post, true, "test");
        }
        var later = feed.notice(other, event).summary();
        assertThat(later.currentCount()).isEqualTo("6");
        assertThat(later.windowCount()).isEqualTo("2");
        assertThat(later.recentLikers())
                .hasSize(3)
                .extracting(ContentLikes.RecentLiker::handle)
                .doesNotContain(handle(owner), handle(other), handle(admin));
        feed.like(owner, project, post, false, "test");
        assertThat(feed.notice(other, event).summary().windowCount()).isEqualTo("1");

        jdbc.sql("UPDATE laslog.projects SET visibility='PROJECT_PRIVATE' WHERE project_id=:p")
                .param("p", project)
                .update();
        jdbc.sql(
                        "UPDATE laslog.project_memberships SET ended_at=:at WHERE project_id=:p AND principal_id=:u")
                .param("at", date(at))
                .param("p", project)
                .param("u", id(other))
                .update();
        code(() -> feed.notice(other, event), ApiErrorCode.RESOURCE_NOT_FOUND);
        assertThat(inbox.list(other)).contains(read);
    }

    private String handle(EntryActor actor) {
        return jdbc.sql(
                        "SELECT canonical_handle FROM laslog.profile_handle_claims WHERE principal_id=:u AND is_current")
                .param("u", id(actor))
                .query(String.class)
                .single();
    }

    @Test
    void suppressionHidesTheProjectAndPurgesItsNewDependentContent() {
        UUID project = createProject();
        UUID post =
                feed.create(owner, project, "Remove with project", List.of(), null, key(), "test")
                        .postId();
        feed.like(admin, project, post, true, "test");
        UUID work = seedWork(project, "Remove this too");
        works.state(work, "PUBLISHED", at);
        workInteractions.desired(admin, work, true, "test");
        jdbc.sql(
                        """
                INSERT INTO laslog.project_suppression_roots
                (project_id, ledger_id, sequence, deleted_at, scope_version, audit_id, execution_id)
                VALUES (:p, uuidv7(), 1, :at, 1, uuidv7(), uuidv7())
                """)
                .param("p", project)
                .param("at", date(at))
                .update();
        code(() -> feed.list(owner, project, "ALL", 20, null), ApiErrorCode.RESOURCE_NOT_FOUND);
        code(
                () -> workInteractions.desired(admin, work, true, "test"),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        jdbc.sql("SELECT laslog.purge_suppressed_project(:p)")
                .param("p", project)
                .query(Integer.class)
                .single();
        assertThat(
                        jdbc.sql("SELECT count(*) FROM laslog.project_posts WHERE project_id=:p")
                                .param("p", project)
                                .query(Long.class)
                                .single())
                .isZero();
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM laslog.content_likes WHERE liked_post=:p OR liked_work=:w")
                                .param("p", post)
                                .param("w", work)
                                .query(Long.class)
                                .single())
                .isZero();
    }

    @Test
    void visitorGrantMustBeCurrentAndCannotDiscloseInternalProgressFields() {
        UUID project = createProject();
        var visitor = actor(false);
        jdbc.sql("UPDATE laslog.projects SET visitor_admission=true WHERE project_id=:p")
                .param("p", project)
                .update();
        jdbc.sql(
                        """
                INSERT INTO laslog.visitor_access_assignments
                (assignment_id,principal_id,capability,scope_type,scope_id,created_at,expires_at,state)
                VALUES (uuidv7(),:u,'project.content.read','PROJECT',:p,:from,:until,'ACTIVE')
                """)
                .param("u", id(visitor))
                .param("p", project)
                .param("from", date(at.plusSeconds(2)))
                .param("until", date(at.plusSeconds(15)))
                .update();
        UUID post =
                feed.create(owner, project, "Shared update", List.of(), null, key(), "test")
                        .postId();
        UUID release = seedWork(project, "Published with parent admission");
        works.state(release, "PUBLISHED", at);
        var initial = progressRead.progress(owner, project);
        progress.mark(
                owner,
                project,
                initial.body().primaryStageId(),
                new ProjectTaskWrite.Request(initial.etag(), key(), "test"),
                true);
        code(() -> feed.list(visitor, project, "ALL", 20, null), ApiErrorCode.RESOURCE_NOT_FOUND);
        wall.current = at.plusSeconds(3);
        var shared = feed.list(visitor, project, "ALL", 20, null);
        assertThat(shared.items())
                .extracting(ProjectActivityService.Activity::type)
                .containsExactlyInAnyOrder("POST", "WORK", "EVENT");
        assertThat(shared.items())
                .filteredOn(item -> item.type().equals("EVENT"))
                .singleElement()
                .satisfies(
                        item -> {
                            assertThat(item.event()).isEqualTo("STAGE_COMPLETED");
                            assertThat(item.title()).isNull();
                            assertThat(item.progressId()).isNull();
                        });
        code(() -> feed.like(visitor, project, post, true, "test"), ApiErrorCode.ACCESS_DENIED);
        code(() -> feed.people(visitor, project, post, 20, null), ApiErrorCode.ACCESS_DENIED);
        wall.current = at.plusSeconds(15);
        code(() -> feed.list(visitor, project, "ALL", 20, null), ApiErrorCode.RESOURCE_NOT_FOUND);
    }

    @Test
    void archivedProjectPreservesAuthorizedWorkFeedWithoutReopeningWrites() {
        UUID project = createProject();
        var visitor = actor(false);
        jdbc.sql("UPDATE laslog.projects SET visitor_admission=true WHERE project_id=:p")
                .param("p", project)
                .update();
        jdbc.sql(
                        """
                        INSERT INTO laslog.visitor_access_assignments
                        (assignment_id,principal_id,capability,scope_type,scope_id,created_at,expires_at,state)
                        VALUES (uuidv7(),:u,'project.content.read','PROJECT',:p,:from,:until,'ACTIVE')
                        """)
                .param("u", id(visitor))
                .param("p", project)
                .param("from", date(at))
                .param("until", date(at.plusSeconds(15)))
                .update();
        UUID work = seedWork(project, "Published work kept in the read-only feed");
        seedWork(project, "Draft excluded from the read-only feed");
        works.state(work, "PUBLISHED", at);
        jdbc.sql("UPDATE laslog.projects SET lifecycle='ARCHIVED' WHERE project_id=:p")
                .param("p", project)
                .update();
        var page = feed.list(visitor, project, "WORK", 20, null);
        assertThat(page.items())
                .extracting(ProjectActivityService.Activity::id)
                .containsExactly(work);
        assertThat(page.readOnly()).isTrue();
        assertThat(page.canPost()).isFalse();
        code(
                () -> feed.create(owner, project, "Not published", List.of(), null, key(), "test"),
                ApiErrorCode.PROJECT_READ_ONLY);
        wall.current = at.plusSeconds(15);
        code(() -> feed.list(visitor, project, "WORK", 20, null), ApiErrorCode.RESOURCE_NOT_FOUND);
    }

    @Test
    void necessaryPinOutboxFailsAtomicallyAndApprovedStageEventsRemainSeparate() {
        UUID project = createProject();
        List<UUID> eligible = new ArrayList<>();
        eligible.add(id(owner));
        for (int i = 1; i < 32; i++) {
            var recipient = actor();
            access.current(recipient.subject());
            UUID principal = id(recipient);
            members.join(UUID.randomUUID(), project, principal, at);
            eligible.add(principal);
        }
        members.join(UUID.randomUUID(), project, id(other), at);
        UUID first = feed.create(owner, project, "First", List.of(), null, key(), "test").postId();
        UUID second =
                feed.create(owner, project, "Second", List.of(), null, key(), "test").postId();
        UUID shortWrite =
                feed.create(owner, project, "Third", List.of(), null, key(), "test").postId();
        feed.pin(owner, project, first, true, feed.post(owner, project, first).etag(), "test");
        assertThat(pinRecipients(first)).containsExactlyInAnyOrderElementsOf(eligible);
        UUID last = pinRecipients(first).getLast();
        var before = feed.post(owner, project, second);
        var thirdBefore = feed.post(owner, project, shortWrite);
        String trigger = "reject_pin_" + UUID.randomUUID().toString().replace("-", "");
        jdbc.sql(
                        "CREATE FUNCTION laslog."
                                + trigger
                                + "() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN "
                                + "IF NEW.kind='PROJECT_POST_PINNED' AND NEW.recipient_id='"
                                + last
                                + "' THEN IF EXISTS (SELECT FROM laslog.platform_audit_events WHERE event_id=NEW.event_id AND target_id='"
                                + shortWrite
                                + "') THEN RETURN NULL; END IF; RAISE EXCEPTION 'pin notice rejected'; END IF; RETURN NEW; END $$")
                .update();
        jdbc.sql(
                        "CREATE TRIGGER "
                                + trigger
                                + " BEFORE INSERT ON laslog.platform_notification_outbox "
                                + "FOR EACH ROW EXECUTE FUNCTION laslog."
                                + trigger
                                + "()")
                .update();
        try {
            assertThatThrownBy(() -> feed.pin(owner, project, second, true, before.etag(), "test"))
                    .isInstanceOf(DataAccessException.class);
            assertThat(feed.list(owner, project, "ALL", 20, null).pinned().id()).isEqualTo(first);
            assertThat(feed.post(owner, project, second).etag()).isEqualTo(before.etag());
            code(
                    () -> feed.pin(owner, project, shortWrite, true, thirdBefore.etag(), "test"),
                    ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
            assertThat(feed.post(owner, project, shortWrite).etag()).isEqualTo(thirdBefore.etag());
            assertThat(feed.list(owner, project, "ALL", 20, null).pinned().id()).isEqualTo(first);
            assertThat(pinRecipients(second)).isEmpty();
            assertThat(pinRecipients(shortWrite)).isEmpty();
        } finally {
            jdbc.sql("DROP TRIGGER " + trigger + " ON laslog.platform_notification_outbox")
                    .update();
            jdbc.sql("DROP FUNCTION laslog." + trigger + "()").update();
        }
        var initial = progressRead.progress(owner, project);
        UUID stage = initial.body().primaryStageId();
        var request = new ProjectTaskWrite.Request(initial.etag(), key(), "test");
        assertThat(progress.mark(owner, project, stage, request, true).notificationStatus())
                .isEqualTo("INTENT_RECORDED");
        assertThat(progress.mark(owner, project, stage, request, true).repeated()).isTrue();
        var events = feed.list(owner, project, "EVENT", 20, null).items();
        assertThat(events)
                .singleElement()
                .satisfies(
                        event -> {
                            assertThat(event.event()).isEqualTo("STAGE_COMPLETED");
                            assertThat(event.progressId()).isEqualTo(stage);
                            assertThat(event.author()).isNull();
                            assertThat(event.likes()).isNull();
                        });
    }

    @Test
    void keysetIsBoundAndSqlRoundTripsDoNotScalePerRow() {
        UUID project = createProject();
        for (int i = 0; i < 101; i++) {
            if (i < 34) {
                UUID work = seedWork(project, "Work " + i);
                works.state(work, "PUBLISHED", at.plusSeconds(1));
            } else if (i < 68) {
                activityMapper.insert(
                        new ProjectActivityMapper.Post(
                                UUID.randomUUID(),
                                project,
                                id(owner),
                                "Update " + i,
                                at,
                                null,
                                0,
                                false,
                                ""));
            } else {
                activityMapper.event(
                        project,
                        UUID.randomUUID(),
                        "PROJECT_COMPLETED",
                        null,
                        null,
                        at.minusSeconds(1));
            }
        }
        code(() -> feed.list(owner, project, "ALL", 101, null), ApiErrorCode.VALIDATION_FAILED);
        var first = feed.list(owner, project, "ALL", 20, null);
        String continuation = first.nextCursor();
        assertThat(continuation).isNotNull();
        code(
                () -> feed.list(other, project, "ALL", 20, continuation),
                ApiErrorCode.INVALID_REQUEST);
        code(
                () -> feed.list(owner, project, "WORK", 20, continuation),
                ApiErrorCode.INVALID_REQUEST);
        var accumulated = new ArrayList<>(first.items());
        for (String next = continuation; next != null; ) {
            var current = feed.list(owner, project, "ALL", 20, next);
            accumulated.addAll(current.items());
            next = current.nextCursor();
        }
        assertThat(accumulated)
                .extracting(ProjectActivityService.Activity::id)
                .hasSize(101)
                .doesNotHaveDuplicates();
        sql.getConfiguration().addInterceptor(new PrepareCounter());
        var measured = new ArrayList<Integer>();
        for (int limit : new int[] {1, 20, 100}) {
            for (int warmup = 0; warmup < 3; warmup++)
                feed.list(owner, project, "ALL", limit, null);
            var elapsed = new ArrayList<Long>();
            for (int sample = 0; sample < 7; sample++) {
                var count = new int[1];
                PrepareCounter.COUNTS.set(count);
                long started = System.nanoTime();
                try {
                    feed.list(owner, project, "ALL", limit, null);
                } finally {
                    PrepareCounter.COUNTS.remove();
                }
                elapsed.add(System.nanoTime() - started);
                if (sample == 0) measured.add(count[0]);
                else assertThat(count[0]).isEqualTo(measured.getLast());
            }
            elapsed.sort(Long::compare);
            System.out.printf(
                    "ACTIVITY page=%d prepares=%d p50=%.3fms max=%.3fms%n",
                    limit, measured.getLast(), elapsed.get(3) / 1e6, elapsed.getLast() / 1e6);
        }
        // Mixed pages add one set-based post-like query; they never load each post/work separately.
        assertThat(measured.get(1)).isEqualTo(measured.get(0));
        assertThat(measured.get(2)).isEqualTo(measured.get(1) + 1);
    }

    @Intercepts(
            @Signature(
                    type = StatementHandler.class,
                    method = "prepare",
                    args = {java.sql.Connection.class, Integer.class}))
    static final class PrepareCounter implements Interceptor {
        static final ThreadLocal<int[]> COUNTS = new ThreadLocal<>();

        public Object intercept(Invocation invocation) throws Throwable {
            int[] count = COUNTS.get();
            if (count != null) count[0]++;
            return invocation.proceed();
        }
    }

    UUID createProject() {
        return service.create(
                        owner,
                        "Activity fixture",
                        null,
                        "ENGINEERING",
                        "IN_PROGRESS",
                        true,
                        key(),
                        "test")
                .projectId();
    }

    UUID seedWork(UUID project, String title) {
        UUID work = UUID.randomUUID();
        works.create(
                new WorkMapper.Row(
                        work,
                        "PROJECT",
                        null,
                        project,
                        id(owner),
                        title,
                        "Summary",
                        "Private draft body",
                        "DRAFT",
                        false,
                        null,
                        false,
                        0,
                        0,
                        0,
                        at,
                        at));
        return work;
    }

    private List<UUID> pinRecipients(UUID target) {
        return jdbc.sql(
                        """
                        SELECT o.recipient_id FROM laslog.platform_notification_outbox o
                        JOIN laslog.platform_audit_events a USING(event_id)
                        WHERE a.target_id=:target AND o.kind='PROJECT_POST_PINNED' ORDER BY o.recipient_id
                        """)
                .param("target", target)
                .query(UUID.class)
                .list();
    }

    List<String> postNotices(UUID target) {
        return jdbc.sql(
                        "SELECT o.kind FROM laslog.platform_notification_outbox o JOIN laslog.platform_audit_events a USING(event_id) WHERE a.target_id=:p")
                .param("p", target)
                .query(String.class)
                .list();
    }

    private static java.time.OffsetDateTime date(Instant value) {
        return value.atOffset(ZoneOffset.UTC);
    }
}
