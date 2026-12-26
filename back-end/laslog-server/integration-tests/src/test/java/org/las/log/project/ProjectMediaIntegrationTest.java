package org.las.log.project;

import static org.assertj.core.api.Assertions.*;
import static org.las.log.project.ProjectMediaService.Purpose.*;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.*;
import java.util.*;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.las.log.api.*;
import org.las.log.platform.entry.BrowserLoginAuthority;
import org.las.log.work.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;

class ProjectMediaIntegrationTest extends ProjectProfileFixture {
    private static final byte[] PNG = image();
    @TempDir static Path root;
    @Autowired ProjectMediaMapper ownerMedia;
    @Autowired ProjectVisibilityMapper visibility;
    @Autowired ContentFileMapper catalog;
    @Autowired WorkFileMapper files;
    @Autowired WorkMapper works;
    @Autowired ProjectTaskMapper taskMapper;
    @Autowired ProjectRosterMapper rosterMapper;
    ContentFileStore store;
    ContentFileMaintenance maintenance;
    ProjectMediaService media;
    ProjectRosterService roster;

    @BeforeEach
    void openStore() {
        var scratch = ProjectMediaStoreFixture.open(root, catalog, files, time, transactions);
        store = scratch.store();
        maintenance = scratch.maintenance();
        var authority = new ProjectAuthority(projects, members, visibility, time);
        var documents =
                new ProjectMediaDocuments(
                        ownerMedia, scratch.media(), members, entry, time, transactions);
        var taskAccess =
                new ProjectTaskAccess(
                        entry, authority, facts, taskMapper, sessions, access, time, ISSUER);
        media =
                new ProjectMediaService(
                        ownerMedia,
                        projects,
                        members,
                        authority,
                        entry,
                        facts,
                        new BrowserLoginAuthority(entry, sessions, access, ISSUER),
                        time,
                        documents,
                        references());
        roster =
                new ProjectRosterService(
                        taskAccess,
                        authority,
                        membership,
                        taskMapper,
                        rosterMapper,
                        new WorkRosterCredits(works),
                        cursor,
                        documents,
                        time);
    }

    @AfterEach
    void closeStore() throws Exception {
        if (store != null) store.close();
    }

    @Test
    void exactProjectAndPurposeWithCurrentReferenceAndVersion() throws Exception {
        UUID project = create("Manual *plaintext*"), wrong = create(null), key = UUID.randomUUID();
        assertThat(media.read(other, project).summary()).isEqualTo("Manual *plaintext*");
        assertThat(media.read(other, project).description()).isNull();
        assertThat(media.editAuthority(other, project).canEditDescription()).isFalse();
        code(() -> uploadAsOther(project, key), ApiErrorCode.RESOURCE_NOT_FOUND);
        UUID image = upload(project, DESCRIPTION, key);
        assertThat(media.uploaded(owner, project, DESCRIPTION, key).imageId()).isEqualTo(image);
        assertThat(media.uploaded(owner, wrong, DESCRIPTION, key).available()).isFalse();
        missing(other, project, DESCRIPTION, image);
        var initial = guard(project);
        code(
                () ->
                        media.cover(
                                owner,
                                project,
                                image,
                                initial,
                                tag(initial),
                                key(),
                                "wrong-purpose"),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        code(() -> describe(wrong, markdown(project, image)), ApiErrorCode.RESOURCE_NOT_FOUND);
        String keyForSave = key();
        var accepted =
                media.describe(
                        owner,
                        project,
                        markdown(project, image),
                        initial,
                        tag(initial),
                        keyForSave,
                        "write");
        assertThat(membership.status(owner, null, keyForSave).operationId())
                .isEqualTo(accepted.operationId());
        assertThat(
                        media.describe(
                                        owner,
                                        project,
                                        markdown(project, image),
                                        initial,
                                        tag(initial),
                                        keyForSave,
                                        "replay")
                                .repeated())
                .isTrue();
        code(
                () ->
                        media.describe(
                                owner, project, "stale", initial, tag(initial), key(), "stale"),
                ApiErrorCode.PRECONDITION_FAILED);
        var observed =
                media.readImage(
                        other, project, DESCRIPTION, image, ProjectMediaService.Read::image);
        assertThat(observed.mediaType()).isEqualTo("image/png");
        assertThat(media.read(other, project).description()).isEqualTo(markdown(project, image));
        assertThat(service.profile(other, project).summary()).isEqualTo("Manual *plaintext*");
        missing(other, wrong, DESCRIPTION, image);
        missing(other, project, COVER, image);
        jdbc.sql("UPDATE laslog.projects SET visibility='PROJECT_PRIVATE' WHERE project_id=:p")
                .param("p", project)
                .update();
        missing(other, project, DESCRIPTION, image);
        assertThat(
                        media.readImage(
                                owner,
                                project,
                                DESCRIPTION,
                                image,
                                ProjectMediaService.Read::image))
                .isEqualTo(observed);
        var object = ProjectMediaStoreFixture.object(root, image);
        var unavailable = root.resolve(image + ".unavailable");
        Files.move(object, unavailable);
        try {
            try (var lease =
                    media.readImage(
                            owner,
                            project,
                            DESCRIPTION,
                            image,
                            read ->
                                    store.pinRead(
                                            image, read.image().size(), read.image().sha256()))) {
                assertThatThrownBy(lease::open).isInstanceOf(IOException.class);
            }
            code(
                    () ->
                            media.readImage(
                                    other,
                                    project,
                                    DESCRIPTION,
                                    image,
                                    read ->
                                            fail(
                                                    "A denied parent must never request a private byte lease")),
                    ApiErrorCode.RESOURCE_NOT_FOUND);
        } finally {
            Files.move(unavailable, object);
        }
    }

    @Test
    void reReferenceBeforeDeadlineAndPhysicalDeleteWaitsForPin() throws Exception {
        UUID project = create(null), attempt = UUID.randomUUID();
        UUID image = upload(project, DESCRIPTION, attempt);
        stamp(image, at.minus(Duration.ofDays(7)).plusNanos(1000));
        describe(project, markdown(project, image));
        assertThat(service.profile(owner, project).summary()).isNull();
        assertThat(queries.list(owner, "MINE", 100, null).items())
                .filteredOn(row -> row.projectId().equals(project))
                .extracting(ProjectQueryService.Summary::summary)
                .containsExactly("Project overview");
        var row =
                media.readImage(
                        owner, project, DESCRIPTION, image, ProjectMediaService.Read::image);
        try (var pin = store.pinRead(image, row.size(), row.sha256())) {
            describe(project, null);
            missing(owner, project, DESCRIPTION, image);
            stamp(image, at.minus(Duration.ofDays(7)));
            code(
                    () -> describe(project, markdown(project, image)),
                    ApiErrorCode.RESOURCE_NOT_FOUND);
            assertThat(media.uploaded(owner, project, DESCRIPTION, attempt).available()).isFalse();
            assertThat(media.expireBatch(100)).isPositive();
            assertThat(catalog.known(image)).isFalse();
            maintenance.cleanup();
            assertThat(hasDeletion(image)).isTrue();
            try (var stream = pin.open()) {
                assertThat(stream.readAllBytes()).isEqualTo(PNG);
            }
        }
        wall.current = at.plusSeconds(61);
        maintenance.cleanup();
        assertThat(hasDeletion(image)).isFalse();
        assertThat(upload(project, DESCRIPTION, attempt)).isNotEqualTo(image);
    }

    @Test
    void exactCapacityRejectsNewStagingAndBadImagesDoNotConsumeIt() {
        UUID project = create(null);
        byte[] malformed = {1, 2, 3};
        code(
                () ->
                        media.upload(
                                owner,
                                project,
                                DESCRIPTION,
                                UUID.randomUUID(),
                                malformed.length,
                                new ByteArrayInputStream(malformed)),
                ApiErrorCode.IMAGE_NOT_DISPLAYABLE);
        code(
                () ->
                        media.upload(
                                owner,
                                project,
                                DESCRIPTION,
                                UUID.randomUUID(),
                                10_000_001,
                                new ByteArrayInputStream(PNG)),
                ApiErrorCode.FILE_LIMIT_EXCEEDED);
        var current = upload(project, DESCRIPTION, UUID.randomUUID());
        assertThat(ownerMedia.bytes(project, "DESCRIPTION", project)).isEqualTo(PNG.length);
        jdbc.sql(
                        """
            INSERT INTO laslog.content_files(file_id,owner_kind,owner_id,store_id,size,sha256,state,created_at)
            SELECT gen_random_uuid(),'PROJECT_MEDIA',owner_id,store_id,CASE WHEN n=5 THEN :last ELSE 10000000 END,sha256,'ACTIVE',created_at
            FROM laslog.content_files CROSS JOIN generate_series(1,5) n WHERE file_id=:existing
            """)
                .param("existing", current)
                .param("last", 10_000_000 - 2 * PNG.length)
                .update();
        jdbc.sql(
                        """
            INSERT INTO laslog.project_media_images(image_id,project_id,document_kind,document_id,uploader_id,upload_key,media_type,width,height,animated,unreferenced_at)
            SELECT file_id,owner_id,'DESCRIPTION',owner_id,:u,gen_random_uuid(),'image/png',1,1,false,created_at
            FROM laslog.content_files WHERE owner_id=:p AND file_id<>:existing
            """)
                .param("existing", current)
                .param("p", project)
                .param("u", id(owner))
                .update();
        upload(project, DESCRIPTION, UUID.randomUUID());
        assertThat(ownerMedia.bytes(project, "DESCRIPTION", project)).isEqualTo(50_000_000);
        new ProjectMediaIntegrity(ownerMedia, transactions, List.of()).verifyDocuments();
        code(
                () -> upload(project, DESCRIPTION, UUID.randomUUID()),
                ApiErrorCode.FILE_LIMIT_EXCEEDED);
        assertThat(upload(project, COVER, UUID.randomUUID())).isNotNull();
    }

    @Test
    void suppressingAnUploaderErasesLookupWithoutDroppingTheProjectReference() {
        UUID project = create(null), attempt = UUID.randomUUID();
        UUID image = upload(project, DESCRIPTION, attempt);
        describe(project, markdown(project, image));
        jdbc.sql(
                        """
            INSERT INTO laslog.project_trusted_deleted_subjects(issuer,subject,deleted_at,first_eligible_at,audit_id)
            VALUES(:issuer,:subject,:at,:at,gen_random_uuid())
            """)
                .param("issuer", owner.issuer())
                .param("subject", owner.subject())
                .param("at", at.atOffset(ZoneOffset.UTC))
                .update();
        assertThat(ownerMedia.upload(project, "DESCRIPTION", project, id(owner), attempt)).isNull();
        new ProjectMediaIntegrity(ownerMedia, transactions, List.of()).verifyDocuments();
        assertThat(
                        media.readImage(
                                        other,
                                        project,
                                        DESCRIPTION,
                                        image,
                                        ProjectMediaService.Read::image)
                                .imageId())
                .isEqualTo(image);
    }

    @Test
    void unclassifiedDailyManagerCanSetCoverUntilTheAppointmentEnds() {
        UUID project = create(null), appointment = UUID.randomUUID();
        jdbc.sql(
                        """
            INSERT INTO laslog.project_memberships(membership_id,project_id,principal_id,joined_at)
            VALUES(gen_random_uuid(),:p,:u,:at)
            """)
                .param("p", project)
                .param("u", id(other))
                .param("at", at.atOffset(ZoneOffset.UTC))
                .update();
        jdbc.sql(
                        """
            INSERT INTO laslog.project_administrator_assignments(assignment_id,project_id,principal_id,created_at,expires_at)
            VALUES(:id,:p,:u,:at,:end)
            """)
                .param("id", appointment)
                .param("p", project)
                .param("u", id(other))
                .param("at", at.atOffset(ZoneOffset.UTC))
                .param("end", at.plusSeconds(60).atOffset(ZoneOffset.UTC))
                .update();
        assertThat(service.profile(owner, project).projectType()).isNull();
        assertThat(media.editAuthority(admin, project).canEditCover()).isFalse();
        assertThat(media.editAuthority(other, project).canEditCover()).isTrue();
        assertThat(media.editAuthority(other, project).canEditDescription()).isTrue();
        UUID image =
                media.upload(
                                other,
                                project,
                                COVER,
                                UUID.randomUUID(),
                                PNG.length,
                                new ByteArrayInputStream(PNG))
                        .imageId();
        var checked = guard(project);
        media.cover(other, project, image, checked, tag(checked), key(), "daily-manager");
        assertThat(media.read(owner, project).coverId()).isEqualTo(image);
        wall.current = at.plusSeconds(60);
        var expired = media.editAuthority(other, project);
        assertThat(expired.canEditCover()).isFalse();
        assertThat(expired.canEditDescription()).isFalse();
        var latest = guard(project);
        code(
                () -> media.cover(other, project, null, latest, tag(latest), key(), "expired"),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        assertThat(media.read(owner, project).coverId()).isEqualTo(image);
    }

    @Test
    void inviteeCoverRequiresExactPendingRecipientRevisionAndCurrentAttachment() {
        UUID project = create(null);
        jdbc.sql("UPDATE laslog.projects SET visibility='PROJECT_PRIVATE' WHERE project_id=:p")
                .param("p", project)
                .update();
        describe(project, "## Private project body\nDo not derive an invitation summary.");
        UUID before = upload(project, COVER, UUID.randomUUID());
        cover(project, before);
        var current = media.read(owner, project);
        UUID invite =
                membership
                        .issue(
                                owner,
                                project,
                                id(other),
                                current.version(),
                                current.ownerSetVersion(),
                                "\"v" + current.version() + "\"",
                                true,
                                key(),
                                "invite")
                        .targetId();
        assertThat(roster.inviteeBrief(other, invite).summary()).isNull();
        assertThat(roster.inviteeBrief(other, invite).coverId()).isEqualTo(before);
        missing(other, project, COVER, before);
        assertThat(
                        roster.inviteeCover(
                                        other, invite, "0", before, ProjectMediaService.Read::image)
                                .imageId())
                .isEqualTo(before);
        code(
                () ->
                        roster.inviteeCover(
                                owner, invite, "0", before, ProjectMediaService.Read::image),
                ApiErrorCode.INVITATION_UNAVAILABLE);
        code(
                () ->
                        roster.inviteeCover(
                                other, invite, "1", before, ProjectMediaService.Read::image),
                ApiErrorCode.INVITATION_UNAVAILABLE);
        UUID after = upload(project, COVER, UUID.randomUUID());
        cover(project, after);
        code(
                () ->
                        roster.inviteeCover(
                                other, invite, "0", before, ProjectMediaService.Read::image),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        assertThat(
                        roster.inviteeCover(
                                        other, invite, "0", after, ProjectMediaService.Read::image)
                                .imageId())
                .isEqualTo(after);
        membership.respond(other, invite, "DECLINE", "0", true, key(), "decline");
        code(
                () ->
                        roster.inviteeCover(
                                other, invite, "0", after, ProjectMediaService.Read::image),
                ApiErrorCode.INVITATION_UNAVAILABLE);
    }

    @Test
    void restoreRejectsByteInventoryWhenItsCurrentOwnerTextDisagrees() {
        UUID project = create(null), image = upload(project, DESCRIPTION, UUID.randomUUID());
        String bound = markdown(project, image);
        describe(project, bound);
        var integrity = new ProjectMediaIntegrity(ownerMedia, transactions, List.of());
        integrity.verifyDocuments();

        jdbc.sql(
                        "UPDATE laslog.project_presentations SET description='Mismatched restored text' WHERE project_id=:project")
                .param("project", project)
                .update();
        code(integrity::verifyDocuments, ApiErrorCode.FILE_STORAGE_UNAVAILABLE);

        jdbc.sql(
                        "UPDATE laslog.project_presentations SET description=:body WHERE project_id=:project")
                .param("body", bound)
                .param("project", project)
                .update();
        integrity.verifyDocuments();
        assertThat(
                        media.readImage(
                                        other,
                                        project,
                                        DESCRIPTION,
                                        image,
                                        ProjectMediaService.Read::image)
                                .imageId())
                .isEqualTo(image);
    }

    @Test
    void restoreRejectsDescriptionWhenItsEntireMediaInventoryIsMissing() {
        UUID project = create(null);
        UUID image = upload(project, DESCRIPTION, UUID.randomUUID());
        String body = markdown(project, image);
        describe(project, body);
        var integrity = new ProjectMediaIntegrity(ownerMedia, transactions, List.of());
        integrity.verifyDocuments();

        new TransactionTemplate(transactions)
                .executeWithoutResult(
                        status -> {
                            loseMediaInventory(
                                    ProjectMediaDocuments.Key.root(
                                            project, ProjectMediaDocuments.Kind.DESCRIPTION),
                                    image);
                            assertThat(catalog.known(image)).isFalse();
                            assertThat(media.read(owner, project).description()).isEqualTo(body);
                            code(integrity::verifyDocuments, ApiErrorCode.FILE_STORAGE_UNAVAILABLE);
                            status.setRollbackOnly();
                        });
    }

    @Test
    void restoreAcceptsMissingBindingsForEmptyAndNonMediaDescriptions() {
        UUID historical = create(null), prose = create(null);
        UUID image = upload(historical, DESCRIPTION, UUID.randomUUID());
        describe(historical, markdown(historical, image));
        describe(historical, null);
        loseMediaInventory(
                ProjectMediaDocuments.Key.root(historical, ProjectMediaDocuments.Kind.DESCRIPTION),
                image);
        describe(prose, "Example only:\n\n```markdown\n" + markdown(prose, image) + "\n```");
        var integrity = new ProjectMediaIntegrity(ownerMedia, transactions, List.of());
        integrity.verifyDocuments();
        assertThat(media.read(owner, historical).description()).isNull();
        assertThat(media.read(owner, prose).description()).contains("Example only:");
    }

    @Test
    void coverReplacementAndSuppressedPurgeAreAtomic() {
        UUID project = create(null),
                before = upload(project, COVER, UUID.randomUUID()),
                after = upload(project, COVER, UUID.randomUUID());
        cover(project, before);
        cover(project, after);
        assertThat(media.read(other, project).coverId()).isEqualTo(after);
        missing(other, project, COVER, before);
        UUID linked = upload(project, DESCRIPTION, UUID.randomUUID());
        describe(project, markdown(project, linked));
        UUID draft = upload(project, DESCRIPTION, UUID.randomUUID());
        UUID post = UUID.randomUUID(), activity = UUID.randomUUID();
        jdbc.sql(
                        "INSERT INTO laslog.project_posts(post_id,project_id,author_id,body,published_at) VALUES(:id,:p,:u,'post',now())")
                .param("id", post)
                .param("p", project)
                .param("u", id(owner))
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.project_activity_events(event_id,project_id,kind,occurred_at) VALUES(:id,:p,'PROJECT_STARTED',now())")
                .param("id", activity)
                .param("p", project)
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.project_suppression_roots VALUES(:p,gen_random_uuid(),1,now(),1,gen_random_uuid(),gen_random_uuid())")
                .param("p", project)
                .update();
        var tx = new TransactionTemplate(transactions);
        tx.executeWithoutResult(
                status -> {
                    purge(project);
                    assertThat(hasDeletion(draft)).isTrue();
                    status.setRollbackOnly();
                });
        assertThat(catalog.known(draft)).isTrue();
        assertThat(hasDeletion(draft)).isFalse();
        assertThat(
                        jdbc.sql("SELECT count(*) FROM laslog.project_posts WHERE post_id=:id")
                                .param("id", post)
                                .query(Long.class)
                                .single())
                .isEqualTo(1L);
        purge(project);
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM laslog.project_activity_events WHERE event_id=:id")
                                .param("id", activity)
                                .query(Long.class)
                                .single())
                .isZero();
        assertThat(
                        jdbc.sql("SELECT count(*) FROM laslog.project_posts WHERE post_id=:id")
                                .param("id", post)
                                .query(Long.class)
                                .single())
                .isZero();
        for (UUID image : List.of(before, after, linked, draft)) {
            assertThat(catalog.known(image)).isFalse();
            assertThat(hasDeletion(image)).isTrue();
        }
        missing(owner, project, COVER, after);
        assertThat(ownerMedia.article(project)).isNull();
        new ProjectMediaIntegrity(ownerMedia, transactions, List.of()).verifyDocuments();
    }

    private static byte[] image() {
        var raster = new BufferedImage(32, 18, BufferedImage.TYPE_INT_RGB);
        raster.setRGB(0, 0, 0x123456);
        var output = new ByteArrayOutputStream();
        try {
            ImageIO.write(raster, "png", output);
            return output.toByteArray();
        } catch (IOException failure) {
            throw new AssertionError(failure);
        }
    }

    private void purge(UUID project) {
        assertThat(
                        jdbc.sql("SELECT laslog.purge_suppressed_project(:p)")
                                .param("p", project)
                                .query(Integer.class)
                                .single())
                .isPositive();
    }

    private boolean hasDeletion(UUID image) {
        return jdbc.sql(
                        "SELECT EXISTS(SELECT 1 FROM laslog.content_file_deletions WHERE file_id=:i)")
                .param("i", image)
                .query(Boolean.class)
                .single();
    }

    private void stamp(UUID image, Instant value) {
        jdbc.sql("UPDATE laslog.project_media_images SET unreferenced_at=:at WHERE image_id=:i")
                .param("at", value.atOffset(ZoneOffset.UTC))
                .param("i", image)
                .update();
    }

    private UUID create(String summary) {
        return service.create(owner, "Private media project", summary, true, key(), "project")
                .projectId();
    }

    private ProjectProfileService.Guard guard(UUID project) {
        var value = media.read(owner, project);
        return new ProjectProfileService.Guard(
                Long.parseLong(value.version()), Long.parseLong(value.ownerSetVersion()), true);
    }

    private static String tag(ProjectProfileService.Guard guard) {
        return new ResourceVersion(guard.managementVersion()).etag();
    }

    private void describe(UUID project, String description) {
        var guard = guard(project);
        media.describe(owner, project, description, guard, tag(guard), key(), "description");
    }

    private void cover(UUID project, UUID image) {
        var guard = guard(project);
        media.cover(owner, project, image, guard, tag(guard), key(), "cover");
    }

    private UUID upload(UUID project, ProjectMediaService.Purpose purpose, UUID key) {
        return media.upload(owner, project, purpose, key, PNG.length, new ByteArrayInputStream(PNG))
                .imageId();
    }

    private void uploadAsOther(UUID project, UUID key) {
        media.upload(other, project, DESCRIPTION, key, PNG.length, new ByteArrayInputStream(PNG));
    }

    private void missing(
            org.las.log.platform.entry.EntryActor actor,
            UUID project,
            ProjectMediaService.Purpose purpose,
            UUID id) {
        code(
                () -> media.readImage(actor, project, purpose, id, ProjectMediaService.Read::image),
                ApiErrorCode.RESOURCE_NOT_FOUND);
    }

    private static String markdown(UUID project, UUID image) {
        return "## Project overview\n\n![diagram](/api/v1/projects/"
                + project
                + "/media/description/"
                + image
                + "/content?disposition=inline)";
    }
}
