package org.las.log.project;

import static org.assertj.core.api.Assertions.*;

import java.nio.file.Path;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.las.log.LasLogApplication;
import org.las.log.api.*;
import org.las.log.api.pagination.ProtectedCursor;
import org.las.log.authorization.AuthorizationSubjects;
import org.las.log.identity.access.*;
import org.las.log.identity.session.*;
import org.las.log.identity.session.infrastructure.persistence.SessionCustodyMapper;
import org.las.log.platform.entry.EntryActor;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.platform.notification.NoticeContexts;
import org.las.log.platform.notification.PlatformNotificationService;
import org.las.log.platform.notification.infrastructure.NotificationMapper;
import org.las.log.reference.PlanningReferenceMapper;
import org.las.log.reference.PlanningReferenceOwner;
import org.las.log.reference.ReferenceDocuments;
import org.las.log.reference.ReferenceKey;
import org.las.log.reference.ReferenceMapper;
import org.las.log.reference.ReferenceResolver;
import org.las.log.storage.ContentDeletionMapper;
import org.las.log.storage.ContentFileMapper;
import org.las.log.time.TimeAuthority;
import org.las.log.work.ProjectMediaStoreFixture;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.*;

/** Public production services against PostgreSQL; no project is seeded for creation. */
@SpringBootTest(classes = LasLogApplication.class)
@org.springframework.test.annotation.DirtiesContext(
        classMode = org.springframework.test.annotation.DirtiesContext.ClassMode.AFTER_CLASS)
@Testcontainers
abstract class ProjectProfileFixture {
    static final String ISSUER = "https://auth.example";

    @Container @ServiceConnection
    static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:18.4-alpine");

    @Autowired JdbcClient jdbc;
    @Autowired EntryMapper entry;
    @Autowired AuthorizationSubjects facts;
    @Autowired SessionCustodyMapper custody;
    @Autowired JdbcSsoAccessObservationRepository observations;
    @Autowired PlatformTransactionManager transactions;
    @Autowired ProjectMembershipMapper members;
    @Autowired ProjectMapper projects;
    @Autowired ProjectProfileMapper profiles;
    @Autowired ProjectCompletionMapper completionRows;
    @Autowired ReferenceMapper referenceMapper;
    @Autowired PlanningReferenceMapper planningReferences;
    @Autowired ProjectActivityMapper activityMapper;
    @Autowired ProjectNoticeMapper projectNoticeMapper;
    @Autowired NotificationMapper notificationMapper;
    @Autowired ProjectMediaMapper ownerMedia;
    @Autowired ContentFileMapper mediaCatalog;
    @Autowired ContentDeletionMapper mediaFiles;
    @TempDir static Path mediaFixtureRoot;
    Path mediaRoot;
    private ProjectMediaStoreFixture mediaFixture;
    ProjectProfileService service;
    ProjectProfileQueries profileQueries;
    ProjectCompletionOperations completionOperations;
    ProjectQueryService queries;
    ProjectMembershipService membership;
    ProtectedCursor cursor;
    SsoAccessObservationService access;
    SessionTokenCustody sessions;
    ProjectCommitClock wall;
    TimeAuthority time;
    Instant at;
    EntryActor owner, other, admin;

    @BeforeEach
    void setup() {
        wall = new ProjectCommitClock();
        time = new TimeAuthority(wall, () -> Duration.between(wall.origin, wall.current).toNanos());
        at = time.instant();
        var keys =
                new SecurityStateProperties(
                        true,
                        "fixture",
                        Map.of("fixture", "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="));
        cursor = new ProtectedCursor(keys, time);
        sessions = new SessionTokenCustody(custody, keys.cipher(), transactions, time);
        sessions.start();
        owner = actor();
        other = actor();
        admin = actor();
        jdbc.sql("UPDATE laslog.platform_authority_gate SET initialized=true").update();
        jdbc.sql(
                        "INSERT INTO laslog.platform_administrators(principal_id,active,established_at) VALUES(:u,true,:at)")
                .param("u", id(admin))
                .param("at", at.atOffset(ZoneOffset.UTC))
                .update();
        access =
                new SsoAccessObservationService(
                        s ->
                                new SsoAccessState(
                                        "profile-test",
                                        SsoAccessState.Decision.ALLOWED,
                                        SsoAccessState.Reason.ACTIVE,
                                        1,
                                        at),
                        observations,
                        ISSUER,
                        time,
                        null);
        var callerAccess =
                new ProjectProfileAccess(
                        profiles, projects, entry, facts, sessions, access, time, ISSUER);
        var completions = new ProjectCompletions(completionRows, documents(), references());
        var classificationImpact = new ProjectClassificationImpact(profiles, time);
        profileQueries = new ProjectProfileQueries(callerAccess, classificationImpact);
        completionOperations =
                new ProjectCompletionOperations(
                        callerAccess, profiles, members, projects, completions, time);
        service =
                new ProjectProfileService(
                        profiles,
                        members,
                        entry,
                        callerAccess,
                        classificationImpact,
                        time,
                        ISSUER,
                        new ProjectActivityEvents(activityMapper, entry),
                        completions);
        queries =
                new ProjectQueryService(
                        projects, entry, facts, sessions, access, time, cursor, ISSUER);
        membership =
                new ProjectMembershipService(
                        members, projects, entry, facts, sessions, access, time, cursor, ISSUER);
    }

    PlatformNotificationService inbox() {
        return new PlatformNotificationService(
                notificationMapper, entry, access, sessions, wall, ISSUER, transactions);
    }

    NoticeContexts noticeContexts(PlatformNotificationService inbox) {
        return new NoticeContexts(
                inbox, Map.of(NoticeContexts.Family.PROJECT, projectNoticeMapper), time);
    }

    ReferenceDocuments references() {
        return new ReferenceDocuments(
                referenceMapper,
                new ReferenceResolver(
                        List.of(
                                new ProjectReferenceOwner(projects, time),
                                new PlanningReferenceOwner(
                                        ReferenceKey.Kind.TASK, planningReferences, time),
                                new PlanningReferenceOwner(
                                        ReferenceKey.Kind.STAGE, planningReferences, time),
                                new PlanningReferenceOwner(
                                        ReferenceKey.Kind.MILESTONE, planningReferences, time))));
    }

    ProjectMediaStoreFixture mediaStore() {
        if (mediaFixture == null)
            mediaFixture =
                    ProjectMediaStoreFixture.open(
                            mediaRoot == null ? mediaFixtureRoot : mediaRoot,
                            mediaCatalog,
                            mediaFiles,
                            time,
                            transactions);
        return mediaFixture;
    }

    ProjectMediaDocuments documents() {
        return new ProjectMediaDocuments(
                ownerMedia, mediaStore().media(), members, entry, time, transactions);
    }

    @AfterEach
    void closeDocumentStore() throws Exception {
        if (mediaFixture != null) mediaFixture.store().close();
    }

    EntryActor actor() {
        return actor(true);
    }

    EntryActor actor(boolean member) {
        UUID principal = UUID.randomUUID(), subject = UUID.randomUUID();
        entry.ensurePrincipal(new EntryMapper.Principal(principal, ISSUER, subject, false));
        entry.insertProfile(principal, at, member);
        org.las.log.test.PeopleFixtures.ready(jdbc, principal);
        var login =
                sessions.establishInitial(
                        UUID.randomUUID().toString(),
                        ISSUER,
                        subject,
                        "sid-" + subject,
                        at.plusSeconds(172800),
                        at.plusSeconds(259200),
                        "las-sso",
                        "fixture",
                        new TokenSnapshot(
                                new TokenSnapshot.Token("access", at, at.plusSeconds(172800)),
                                null,
                                Set.of()));
        return new EntryActor(ISSUER, subject, login);
    }

    UUID id(EntryActor actor) {
        return entry.findPrincipal(ISSUER, actor.subject()).id();
    }

    static String key() {
        return UUID.randomUUID().toString();
    }

    void loseMediaInventory(ProjectMediaDocuments.Key key, UUID image) {
        new org.springframework.transaction.support.TransactionTemplate(transactions)
                .executeWithoutResult(
                        status -> {
                            jdbc.sql(
                                            "DELETE FROM laslog.project_media_images WHERE image_id=:image")
                                    .param("image", image)
                                    .update();
                            jdbc.sql(
                                            """
                    DELETE FROM laslog.project_media_documents
                    WHERE project_id=:p AND document_kind=:kind AND document_id=:doc
                    """)
                                    .param("p", key.project())
                                    .param("kind", key.kind().name())
                                    .param("doc", key.document())
                                    .update();
                            jdbc.sql("DELETE FROM laslog.content_files WHERE file_id=:image")
                                    .param("image", image)
                                    .update();
                        });
    }

    static void code(
            org.assertj.core.api.ThrowableAssert.ThrowingCallable work, ApiErrorCode expected) {
        assertThatThrownBy(work)
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).code()).isEqualTo(expected));
    }
}
