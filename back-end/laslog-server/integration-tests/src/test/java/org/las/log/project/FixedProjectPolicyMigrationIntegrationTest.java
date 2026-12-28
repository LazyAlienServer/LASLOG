package org.las.log.project;

import static org.assertj.core.api.Assertions.*;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.time.Duration;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.las.log.LasLogApplication;
import org.las.log.api.ApiErrorCode;
import org.las.log.identity.session.TokenSnapshot;
import org.las.log.platform.entry.EntryActor;
import org.las.log.project.ProjectTaskCommands.TaskSpec;
import org.las.log.project.ProjectTaskQueries.Priority;
import org.las.log.project.ProjectTaskWrite.Request;
import org.las.log.test.PeopleFixtures;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.server.servlet.context.ServletWebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

class FixedProjectPolicyMigrationIntegrationTest extends ProjectProfileFixture {
    @Test
    void seededV89ReachesV96OnlyAfterReviewWithoutClassifyingProjectsOrRevivingCredit()
            throws Exception {
        verifyReviewedUpgrade("89");
    }

    @ParameterizedTest
    @ValueSource(strings = {"92", "93"})
    void reviewIsAtomicAndApprovedUpgradePreservesAppointmentsAndCredits(String baseline)
            throws Exception {
        verifyReviewedUpgrade(baseline);
    }

    private void verifyReviewedUpgrade(String baseline) throws Exception {
        boolean fromV89 = baseline.equals("89");
        boolean combined = baseline.equals("93");
        String name = "review_" + UUID.randomUUID().toString().replace("-", "");
        String user = PG.getUsername(), pass = PG.getPassword();
        try (var connection = DriverManager.getConnection(PG.getJdbcUrl(), user, pass);
                var statement = connection.createStatement()) {
            statement.execute("CREATE DATABASE " + name);
        }
        String url =
                "jdbc:postgresql://" + PG.getHost() + ":" + PG.getMappedPort(5432) + "/" + name;
        try {
            Flyway.configure().dataSource(url, user, pass).target(baseline).load().migrate();
            var old = JdbcClient.create(new DriverManagerDataSource(url, user, pass));
            UUID owner = UUID.randomUUID(),
                    admin = UUID.randomUUID(),
                    project = UUID.randomUUID(),
                    member = UUID.randomUUID(),
                    term = UUID.randomUUID(),
                    link = UUID.randomUUID(),
                    work = UUID.randomUUID(),
                    request = UUID.randomUUID(),
                    credit = UUID.randomUUID(),
                    role = UUID.randomUUID();
            for (UUID principal : List.of(owner, admin, member)) {
                old.sql(
                                "INSERT INTO laslog.platform_principals(principal_id,issuer,subject) VALUES(:u,:issuer,:s)")
                        .param("u", principal)
                        .param("issuer", ISSUER)
                        .param("s", UUID.randomUUID())
                        .update();
                old.sql(
                                "INSERT INTO laslog.platform_profiles(principal_id,entered_at,member) VALUES(:u,now(),true)")
                        .param("u", principal)
                        .update();
                if (combined) PeopleFixtures.ready(old, principal);
            }
            old.sql(
                            "INSERT INTO laslog.projects(project_id,name,visibility,created_at,updated_at) VALUES(:p,'Restored','PROJECT_PRIVATE',now(),now())")
                    .param("p", project)
                    .update();
            if (combined) {
                old.sql(
                                "UPDATE laslog.projects SET project_type='ENGINEERING',business_status='PAUSED' WHERE project_id=:p")
                        .param("p", project)
                        .update();
                seedProfileActivity(old, owner, link);
            }
            for (UUID principal : List.of(owner, admin, member))
                old.sql(
                                "INSERT INTO laslog.project_memberships(membership_id,project_id,principal_id,joined_at) VALUES(:m,:p,:u,now())")
                        .param("m", UUID.randomUUID())
                        .param("p", project)
                        .param("u", principal)
                        .update();
            old.sql(
                            "INSERT INTO laslog.project_owners(project_id,principal_id,established_at) VALUES(:p,:u,now())")
                    .param("p", project)
                    .param("u", owner)
                    .update();
            old.sql(
                            "INSERT INTO laslog.project_administrator_assignments(assignment_id,project_id,principal_id,created_at,expires_at,revision) VALUES(:a,:p,:u,least(now(),:fixture),greatest(now(),:fixture)+interval '1 day',4)")
                    .param("fixture", new ProjectCommitClock().origin.atOffset(ZoneOffset.UTC))
                    .param("a", term)
                    .param("p", project)
                    .param("u", admin)
                    .update();
            old.sql(
                            "INSERT INTO laslog.project_administrator_capabilities VALUES(:p,'project.profile.update')")
                    .param("p", project)
                    .update();
            old.sql(
                            "INSERT INTO laslog.works(work_id,owner_type,project_id,created_by_principal_id,title,state,created_at,updated_at) VALUES(:w,'PROJECT',:p,:u,'Restored work','DRAFT',now(),now())")
                    .param("w", work)
                    .param("p", project)
                    .param("u", owner)
                    .update();
            old.sql(
                            "INSERT INTO laslog.work_attribution_requests(request_id,work_id,principal_id,type,created_at,expires_at,state,revision,initiator_id,ended_at) VALUES(:r,:w,:a,'AUTHOR',now(),now()+interval '2592000 seconds','ACCEPTED',1,:o,now())")
                    .param("r", request)
                    .param("w", work)
                    .param("a", admin)
                    .param("o", owner)
                    .update();
            old.sql(
                            "INSERT INTO laslog.work_attributions(attribution_id,work_id,principal_id,type,position,accepted_at,accepted_request_id) VALUES(:c,:w,:a,'AUTHOR',0,now(),:r)")
                    .param("c", credit)
                    .param("w", work)
                    .param("a", admin)
                    .param("r", request)
                    .update();
            var termBefore =
                    old.sql(
                                    "SELECT expires_at,ended_at FROM laslog.project_administrator_assignments WHERE assignment_id=:a")
                            .param("a", term)
                            .query()
                            .singleRow();
            var activityBefore = combined ? profileActivity(old, owner) : null;
            assertThatThrownBy(() -> migrate(url, user, pass, fromV89 ? "96" : "95"))
                    .isInstanceOf(FlywayException.class)
                    .hasMessageContaining("approved current evidence digest");
            if (fromV89)
                assertThat(
                                old.sql(
                                                "SELECT version FROM public.flyway_schema_history WHERE version IN ('89','90','91','92','93','94','95','96') AND success ORDER BY installed_rank")
                                        .query(String.class)
                                        .list())
                        .containsExactly("89", "90", "91", "92", "93");
            var inspected = review(url, user, pass);
            assertThat(inspected.evidence)
                    .contains(
                            term.toString(),
                            credit.toString(),
                            "fixedAdministratorImpact",
                            "oldPermissionUnion");
            assertThat(inspected.blockers).isZero();
            old.sql(
                            "UPDATE laslog.project_administrator_assignments SET revision=5 WHERE assignment_id=:a")
                    .param("a", term)
                    .update();
            assertThatThrownBy(() -> migrate(approved(url, inspected), user, pass, "95"))
                    .isInstanceOf(FlywayException.class)
                    .hasMessageContaining("approved current evidence digest");
            assertNotActivated(old);

            UUID roleTerm = UUID.randomUUID();
            old.sql(
                            "INSERT INTO laslog.project_roles(role_id,project_id,name) VALUES(:r,:p,'Restored custom')")
                    .param("r", role)
                    .param("p", project)
                    .update();
            old.sql(
                            "INSERT INTO laslog.project_role_capabilities VALUES(:r,'project.work.publish')")
                    .param("r", role)
                    .update();
            old.sql(
                            "INSERT INTO laslog.project_role_assignments(assignment_id,project_id,principal_id,role_id,created_at) VALUES(:a,:p,:u,:r,now())")
                    .param("a", roleTerm)
                    .param("p", project)
                    .param("u", admin)
                    .param("r", role)
                    .update();
            var unresolved = review(url, user, pass);
            assertThat(unresolved.blockers).isEqualTo(1);
            assertThatThrownBy(() -> migrate(approved(url, unresolved), user, pass, "95"))
                    .isInstanceOf(FlywayException.class)
                    .hasMessageContaining("blocked by unresolved legacy grants");
            // Isolated fixture models the retained effect of an authorized pre-cutover revocation.
            old.sql(
                            "UPDATE laslog.project_role_assignments SET ended_at=now(),revision=revision+1 WHERE assignment_id=:a")
                    .param("a", roleTerm)
                    .update();

            UUID overlap = UUID.randomUUID();
            old.sql(
                            "INSERT INTO laslog.work_attribution_requests(request_id,work_id,principal_id,type,created_at,expires_at,state,initiator_id) VALUES(:r,:w,:u,'CONTRIBUTOR',now(),now()+interval '2592000 seconds','PENDING',:o)")
                    .param("r", overlap)
                    .param("w", work)
                    .param("u", admin)
                    .param("o", owner)
                    .update();
            var ambiguousCredit = review(url, user, pass);
            assertThat(ambiguousCredit.evidence).contains("PENDING_OVERLAPS_CURRENT_CREDIT");
            assertThatThrownBy(() -> migrate(approved(url, ambiguousCredit), user, pass, "95"))
                    .isInstanceOf(FlywayException.class)
                    .hasMessageContaining("blocked by unresolved legacy grants or credit");
            assertNotActivated(old);
            if (combined) assertThat(profileActivity(old, owner)).isEqualTo(activityBefore);
            old.sql(
                            "UPDATE laslog.work_attribution_requests SET state='CANCELLED',ended_at=now(),revision=revision+1 WHERE request_id=:r")
                    .param("r", overlap)
                    .update();

            var approved = review(url, user, pass);
            assertThat(approved.digest).isNotEqualTo(inspected.digest);
            Path restoredMedia =
                    combined ? Files.createTempDirectory(mediaFixtureRoot, name) : null;
            Boot<SeededTask> first;
            if (combined) {
                migrate(approved(url, approved), user, pass, "94");
                assertThat(
                                old.sql("SELECT to_regclass('laslog.project_progress') IS NULL")
                                        .query(Boolean.class)
                                        .single())
                        .isTrue();
                first =
                        boot(
                                url,
                                user,
                                pass,
                                approved.digest,
                                app -> {
                                    try (var restored =
                                            RestoredTasks.open(
                                                    app, owner, admin, member, restoredMedia)) {
                                        return restored.seed(project);
                                    }
                                });
                assertThat(
                                old.sql(
                                                "SELECT version FROM public.flyway_schema_history WHERE version IN ('93','94','95') AND success ORDER BY installed_rank")
                                        .query(String.class)
                                        .list())
                        .containsExactly("93", "94", "95");
            } else {
                first = boot(approved(url, approved), user, pass, approved.digest, app -> null);
            }
            if (fromV89) {
                assertThat(
                                old.sql(
                                                "SELECT version FROM public.flyway_schema_history WHERE version IN ('89','90','91','92','93','94','95','96') AND success ORDER BY installed_rank")
                                        .query(String.class)
                                        .list())
                        .containsExactly("89", "90", "91", "92", "93", "94", "95", "96");
                assertThat(
                                old.sql(
                                                "SELECT title,state,generated_summary,first_published_at FROM laslog.works WHERE work_id=:w")
                                        .param("w", work)
                                        .query()
                                        .singleRow())
                        .containsEntry("title", "Restored work")
                        .containsEntry("state", "DRAFT")
                        .containsEntry("generated_summary", null)
                        .containsEntry("first_published_at", null);
            }
            assertThat(
                            old.sql(
                                            "SELECT review_reference,review_digest,reviewed_project_count,reviewed_appointment_count FROM laslog.fixed_project_policy_activation")
                                    .query()
                                    .singleRow())
                    .containsEntry("review_reference", "review-case-94")
                    .containsEntry("review_digest", approved.digest)
                    .containsEntry("reviewed_project_count", 1)
                    .containsEntry("reviewed_appointment_count", 1);
            assertThat(
                            old.sql(
                                            "SELECT revision,expires_at,ended_at FROM laslog.project_administrator_assignments WHERE assignment_id=:a")
                                    .param("a", term)
                                    .query()
                                    .singleRow())
                    .containsAllEntriesOf(termBefore)
                    .containsEntry("revision", 5L);
            assertThat(
                            old.sql(
                                            "SELECT accepted_request_id,author_edit_request_id,author_edit_membership_id FROM laslog.work_attributions WHERE attribution_id=:c")
                                    .param("c", credit)
                                    .query()
                                    .singleRow())
                    .containsEntry("accepted_request_id", request)
                    .containsEntry("author_edit_request_id", null)
                    .containsEntry("author_edit_membership_id", null);
            assertThat(
                            old.sql(
                                            "SELECT ended_at IS NOT NULL FROM laslog.project_role_assignments WHERE assignment_id=:a")
                                    .param("a", roleTerm)
                                    .query(Boolean.class)
                                    .single())
                    .isTrue();
            assertThat(
                            old.sql(
                                            "SELECT project_type,business_status FROM laslog.projects WHERE project_id=:p")
                                    .param("p", project)
                                    .query()
                                    .singleRow())
                    .containsEntry("project_type", combined ? "ENGINEERING" : null)
                    .containsEntry("business_status", combined ? "PAUSED" : null);
            assertThat(
                            boot(
                                            url,
                                            user,
                                            pass,
                                            approved.digest,
                                            app -> {
                                                if (combined) {
                                                    try (var restored =
                                                            RestoredTasks.open(
                                                                    app,
                                                                    owner,
                                                                    admin,
                                                                    member,
                                                                    restoredMedia)) {
                                                        restored.verifyReplayAndPurge(
                                                                project, first.result());
                                                    }
                                                }
                                                return null;
                                            })
                                    .activatedAt())
                    .isEqualTo(first.activatedAt());
            if (combined) assertThat(profileActivity(old, owner)).isEqualTo(activityBefore);
        } finally {
            try (var connection = DriverManager.getConnection(PG.getJdbcUrl(), user, pass);
                    var statement = connection.createStatement()) {
                statement.execute("DROP DATABASE " + name + " WITH (FORCE)");
            }
        }
    }

    @Test
    void orderedUpgradeThroughV105PreservesLegacyEvidenceAndEnforcesReferencePurgeManifests()
            throws Exception {
        String name = "events_" + UUID.randomUUID().toString().replace("-", "");
        String user = PG.getUsername(), pass = PG.getPassword();
        try (var connection = DriverManager.getConnection(PG.getJdbcUrl(), user, pass);
                var statement = connection.createStatement()) {
            statement.execute("CREATE DATABASE " + name);
        }
        String url =
                "jdbc:postgresql://" + PG.getHost() + ":" + PG.getMappedPort(5432) + "/" + name;
        try {
            migrate(url, user, pass, "93");
            migrate(reviewedFixtureUrl(url, user, pass), user, pass, "96");
            var db = JdbcClient.create(new DriverManagerDataSource(url, user, pass));
            UUID person = UUID.randomUUID(),
                    project = UUID.randomUUID(),
                    work = UUID.randomUUID(),
                    task = UUID.randomUUID(),
                    operation = UUID.randomUUID(),
                    post = UUID.randomUUID(),
                    image = UUID.randomUUID(),
                    store = UUID.randomUUID();
            db.sql(
                            """
                            INSERT INTO laslog.platform_principals(principal_id,issuer,subject)
                            VALUES(:person,:issuer,uuidv7())
                            """)
                    .param("person", person)
                    .param("issuer", ISSUER)
                    .update();
            db.sql(
                            """
                            INSERT INTO laslog.platform_profiles(principal_id,entered_at,member)
                            VALUES(:person,now(),true)
                            """)
                    .param("person", person)
                    .update();
            db.sql(
                            """
                            INSERT INTO laslog.projects
                                (project_id,name,visibility,project_type,business_status,created_at,updated_at)
                            VALUES(:project,'Archive','PROJECT_PRIVATE','ENGINEERING','IN_PROGRESS',now(),now())
                            """)
                    .param("project", project)
                    .update();
            db.sql(
                            """
                            INSERT INTO laslog.works
                                (work_id,owner_type,project_id,created_by_principal_id,title,state,
                                 ever_published,created_at,updated_at,first_published_at)
                            VALUES(:work,'PROJECT',:project,:person,'Existing','PUBLISHED',true,now(),now(),
                                   TIMESTAMPTZ '2026-01-01T00:00:00Z')
                            """)
                    .param("work", work)
                    .param("project", project)
                    .param("person", person)
                    .update();
            db.sql(
                            """
                            INSERT INTO laslog.project_tasks
                                (project_id,task_id,creator_id,title,priority,state,deadline,created_at,updated_at)
                            VALUES(:project,:task,:person,'Existing',0,'TODO',now()+interval '1 day',now(),now())
                            """)
                    .param("project", project)
                    .param("task", task)
                    .param("person", person)
                    .update();
            db.sql(
                            """
                            INSERT INTO laslog.project_operations
                                (operation_id,actor_id,project_id,target_id,action,outcome,
                                 management_version,owner_set_version,accepted_at,retain_until,task_notification_recorded)
                            VALUES(:operation,:person,:project,:task,'PROJECT_TASK_ASSIGNED','SUCCEEDED',
                                   0,0,now(),now()+interval '2 years',true)
                            """)
                    .param("operation", operation)
                    .param("person", person)
                    .param("project", project)
                    .param("task", task)
                    .update();

            migrate(url, user, pass, "97");
            assertThat(
                            db.sql(
                                            """
                                            SELECT first_published_at=TIMESTAMPTZ '2026-01-01T00:00:00Z'
                                            FROM laslog.work_project_activity_source WHERE work_id=:work
                                            """)
                                    .param("work", work)
                                    .query(Boolean.class)
                                    .single())
                    .isTrue();
            db.sql(
                            """
                            INSERT INTO laslog.project_posts(post_id,project_id,author_id,body,published_at)
                            VALUES(:post,:project,:person,'V97 activity',now())
                            """)
                    .param("post", post)
                    .param("project", project)
                    .param("person", person)
                    .update();
            db.sql(
                            """
                            INSERT INTO laslog.project_activity_events(event_id,project_id,kind,occurred_at)
                            VALUES(uuidv7(),:project,'PROJECT_STARTED',now())
                            """)
                    .param("project", project)
                    .update();

            db.sql(
                            """
                            INSERT INTO laslog.content_likes(liked_post,liker_id,liked_at)
                            VALUES(:post,:person,now())
                            """)
                    .param("post", post)
                    .param("person", person)
                    .update();

            migrate(url, user, pass, "98");
            assertThat(
                            db.sql(
                                            """
                                            SELECT version FROM public.flyway_schema_history
                                            WHERE version IN ('72','96','97','98') ORDER BY installed_rank
                                            """)
                                    .query(String.class)
                                    .list())
                    .containsExactly("96", "97", "98");
            assertThat(
                            db.sql(
                                            """
                                            SELECT notification_recorded FROM laslog.project_operations
                                            WHERE operation_id=:operation
                                            """)
                                    .param("operation", operation)
                                    .query(Boolean.class)
                                    .single())
                    .isTrue();
            db.sql(
                            """
                            INSERT INTO laslog.project_task_deadline_notices
                                (project_id,task_id,principal_id,deadline,phase,event_id)
                            SELECT project_id,task_id,creator_id,deadline,1,uuidv7()
                            FROM laslog.project_tasks WHERE project_id=:project AND task_id=:task
                            """)
                    .param("project", project)
                    .param("task", task)
                    .update();
            var before =
                    db.sql(
                                    """
                            SELECT version, script, checksum FROM public.flyway_schema_history
                            WHERE version IS NOT NULL ORDER BY installed_rank
                            """)
                            .query()
                            .listOfRows();
            migrate(url, user, pass, "99");
            var after =
                    db.sql(
                                    """
                            SELECT version, script, checksum FROM public.flyway_schema_history
                            WHERE version IS NOT NULL ORDER BY installed_rank
                            """)
                            .query()
                            .listOfRows();
            assertThat(after).hasSize(before.size() + 1);
            assertThat(after.subList(0, before.size())).isEqualTo(before);
            assertThat(after.getLast())
                    .containsEntry("version", "99")
                    .containsEntry("script", "V99__project_private_media.sql");
            assertThat(
                            db.sql(
                                            "SELECT EXISTS(SELECT FROM laslog.project_task_deadline_notices WHERE task_id=:task)")
                                    .param("task", task)
                                    .query(Boolean.class)
                                    .single())
                    .isTrue();
            assertThatThrownBy(
                            () ->
                                    db.sql(
                                                    """
                                            INSERT INTO laslog.project_media_documents(project_id,document_kind,document_id,state)
                                            VALUES(:project,'PROJECT_POST',uuidv7(),'BOUND')
                                            """)
                                            .param("project", project)
                                            .update())
                    .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
            db.sql(
                            """
                            INSERT INTO laslog.project_media_documents(project_id,document_kind,document_id,state)
                            VALUES(:project,'PROJECT_POST',:post,'BOUND')
                            """)
                    .param("project", project)
                    .param("post", post)
                    .update();
            db.sql("INSERT INTO laslog.content_file_store(singleton,store_id) VALUES(true,:store)")
                    .param("store", store)
                    .update();
            db.sql(
                            """
                            INSERT INTO laslog.content_files(file_id,owner_kind,owner_id,store_id,size,sha256,state,created_at)
                            VALUES(:image,'PROJECT_MEDIA',:project,:store,68,repeat('a',64),'ACTIVE',now())
                            """)
                    .param("image", image)
                    .param("project", project)
                    .param("store", store)
                    .update();
            db.sql(
                            """
                            INSERT INTO laslog.project_media_images
                                (image_id,project_id,document_kind,document_id,uploader_id,upload_key,media_type,width,height,animated)
                            VALUES(:image,:project,'PROJECT_POST',:post,:person,uuidv7(),'image/png',1,1,false)
                            """)
                    .param("image", image)
                    .param("project", project)
                    .param("post", post)
                    .param("person", person)
                    .update();
            assertThatThrownBy(
                            () ->
                                    db.sql("SELECT laslog.purge_project_media(:project)")
                                            .param("project", project)
                                            .query(Integer.class)
                                            .single())
                    .hasMessageContaining("Verified project purge context required");

            db.sql(
                            """
                            INSERT INTO laslog.project_suppression_roots
                            VALUES(:project,uuidv7(),1,now(),1,uuidv7(),uuidv7())
                            """)
                    .param("project", project)
                    .update();
            db.sql("SELECT laslog.purge_suppressed_project(:project)")
                    .param("project", project)
                    .query(Integer.class)
                    .single();
            for (String table :
                    List.of(
                            "projects",
                            "works",
                            "project_posts",
                            "project_activity_events",
                            "project_media_documents",
                            "project_media_images",
                            "project_presentations",
                            "project_task_deadline_notices",
                            "project_tasks",
                            "project_operations")) {
                assertThat(
                                db.sql(
                                                "SELECT count(*) FROM laslog."
                                                        + table
                                                        + " WHERE project_id=:project")
                                        .param("project", project)
                                        .query(Long.class)
                                        .single())
                        .as(table)
                        .isZero();
            }
            assertThat(
                            db.sql(
                                            """
                            SELECT expected_size, expected_sha256 FROM laslog.content_file_deletions
                            WHERE store_id=:store AND file_id=:image
                            """)
                                    .param("store", store)
                                    .param("image", image)
                                    .query()
                                    .singleRow())
                    .containsEntry("expected_size", 68L)
                    .containsEntry("expected_sha256", "a".repeat(64));
            assertThat(
                            db.sql(
                                            "SELECT EXISTS(SELECT FROM laslog.content_files WHERE file_id=:image)")
                                    .param("image", image)
                                    .query(Boolean.class)
                                    .single())
                    .isFalse();
            assertThat(
                            db.sql(
                                            "SELECT EXISTS(SELECT FROM laslog.content_likes WHERE liked_post=:post)")
                                    .param("post", post)
                                    .query(Boolean.class)
                                    .single())
                    .isFalse();

            UUID announcement = UUID.randomUUID(), legacyRevision = UUID.randomUUID();
            String legacyBody = "Legacy :user[]{id=\"" + person + "\"}";
            db.sql(
                            """
                    INSERT INTO laslog.announcements(announcement_id,scope_kind,state,ever_published,priority,created_at,updated_at)
                    VALUES(:announcement,'PLATFORM','PUBLISHED',true,'NORMAL',now(),now())
                    """)
                    .param("announcement", announcement)
                    .update();
            db.sql(
                            """
                    INSERT INTO laslog.announcement_revisions(revision_id,announcement_id,ordinal,title,body,published_at)
                    VALUES(:revision,:announcement,1,'Legacy bulletin',:body,now())
                    """)
                    .param("revision", legacyRevision)
                    .param("announcement", announcement)
                    .param("body", legacyBody)
                    .update();
            db.sql(
                            "UPDATE laslog.announcements SET current_revision=:revision WHERE announcement_id=:announcement")
                    .param("revision", legacyRevision)
                    .param("announcement", announcement)
                    .update();
            migrate(url, user, pass, "100");
            migrate(url, user, pass, "101");
            assertThat(
                            db.sql(
                                            """
                            SELECT revision.title, revision.body, revision.search_summary IS NULL AS never_indexed
                            FROM laslog.announcements a JOIN laslog.announcement_revisions revision
                                 ON revision.announcement_id=a.announcement_id AND revision.revision_id=a.current_revision
                            WHERE a.announcement_id=:announcement
                            """)
                                    .param("announcement", announcement)
                                    .query()
                                    .singleRow())
                    .containsEntry("title", "Legacy bulletin")
                    .containsEntry("body", legacyBody)
                    .containsEntry("never_indexed", true);
            assertThat(
                            db.sql("SELECT count(*) FROM laslog.reference_documents")
                                    .query(Long.class)
                                    .single())
                    .isZero();
            assertThat(
                            db.sql("SELECT count(*) FROM laslog.reference_mention_state")
                                    .query(Long.class)
                                    .single())
                    .isZero();

            UUID priorCompletion = UUID.randomUUID();
            db.sql(
                            """
                        INSERT INTO laslog.projects(project_id,name,visibility,project_type,business_status,created_at,updated_at)
                        VALUES(:project,'Legacy completed project','PROJECT_PRIVATE','ENGINEERING','COMPLETED',now(),now())
                        """)
                    .param("project", priorCompletion)
                    .update();
            db.sql(
                            """
                        INSERT INTO laslog.project_changes(event_id,project_id,actor_id,action,reason,occurred_at,retain_until,
                                                          previous_business_status,resulting_business_status)
                        VALUES(uuidv7(),:project,:person,'PROJECT_BUSINESS_STATUS_CHANGED','Private legacy audit note',now(),
                            now()+interval '2 years','IN_PROGRESS','COMPLETED')
                        """)
                    .param("project", priorCompletion)
                    .param("person", person)
                    .update();
            db.sql(
                            """
                        INSERT INTO laslog.project_activity_events(event_id,project_id,kind,occurred_at)
                        VALUES(uuidv7(),:project,'PROJECT_COMPLETED',now())
                        """)
                    .param("project", priorCompletion)
                    .update();
            migrate(url, user, pass, "102");
            assertThat(
                            db.sql(
                                            """
                            SELECT p.business_status,c.reason,a.completion_id IS NULL AS legacy_event
                            FROM laslog.projects p JOIN laslog.project_changes c USING(project_id)
                                JOIN laslog.project_activity_events a USING(project_id)
                            WHERE p.project_id=:project AND a.kind='PROJECT_COMPLETED'
                            """)
                                    .param("project", priorCompletion)
                                    .query()
                                    .singleRow())
                    .containsEntry("business_status", "COMPLETED")
                    .containsEntry("reason", "Private legacy audit note")
                    .containsEntry("legacy_event", true);
            assertThat(
                            db.sql("SELECT count(*) FROM laslog.project_completion_occurrences")
                                    .query(Long.class)
                                    .single())
                    .isZero();

            migrate(url, user, pass, "104");
            var routineSecurity =
                    db.sql(
                                    """
                                SELECT p.oid, p.proname, p.proowner, p.proacl::text AS acl, p.prosecdef,
                                    p.proconfig::text AS configuration
                                FROM pg_catalog.pg_proc p
                                JOIN pg_catalog.pg_namespace n ON n.oid=p.pronamespace
                                WHERE n.nspname='laslog'
                                ORDER BY p.oid
                                """)
                            .query();
            var priorRoutineSecurity = routineSecurity.listOfRows();
            var baseline = proveReferencePurgeManifests(db, person, announcement, legacyRevision);
            migrate(url, user, pass, "105");
            assertThat(routineSecurity.listOfRows()).isEqualTo(priorRoutineSecurity);
            assertThat(proveReferencePurgeManifests(db, person, announcement, legacyRevision))
                    .isEqualTo(baseline);

            db.sql(
                            "UPDATE public.flyway_schema_history SET checksum=checksum # 1 WHERE version='101'")
                    .update();
            assertThatThrownBy(
                            () ->
                                    Flyway.configure()
                                            .dataSource(url, user, pass)
                                            .target("105")
                                            .load()
                                            .validate())
                    .hasMessageContaining("Migration checksum mismatch for migration version 101");
        } finally {
            try (var connection = DriverManager.getConnection(PG.getJdbcUrl(), user, pass);
                    var statement = connection.createStatement()) {
                statement.execute("DROP DATABASE " + name + " WITH (FORCE)");
            }
        }
    }

    private static List<Integer> proveReferencePurgeManifests(
            JdbcClient db, UUID person, UUID announcement, UUID revision) {
        UUID root = UUID.randomUUID(), work = UUID.randomUUID(), poll = UUID.randomUUID();
        UUID completion = UUID.randomUUID(), audit = UUID.randomUUID(), image = UUID.randomUUID();
        UUID suppressedWork = UUID.randomUUID();
        db.sql(
                        """
                    INSERT INTO laslog.projects
                        (project_id,name,visibility,project_type,business_status,created_at,updated_at)
                    VALUES(:root,'Reference fixture','PROJECT_PRIVATE','ENGINEERING','IN_PROGRESS',now(),now())
                    """)
                .param("root", root)
                .update();
        db.sql(
                        """
                    INSERT INTO laslog.works
                        (work_id,owner_type,owner_principal_id,created_by_principal_id,title,state,visibility,
                         created_at,updated_at,ever_published,first_published_at)
                    VALUES(:work,'PERSONAL',:person,:person,'Referenced draft','DRAFT','PRIVATE',
                               now(),now(),false,NULL),
                          (:suppressed,'PERSONAL',:person,:person,'Suppressed work','PUBLISHED','PRIVATE',
                               now(),now(),true,now())
                    """)
                .param("work", work)
                .param("suppressed", suppressedWork)
                .param("person", person)
                .update();
        db.sql(
                        """
                    INSERT INTO laslog.polls(poll_id,scope_kind,project_id,title,description,state,privacy,
                        selection_mode,max_selections,abstention,result_visibility,outcome_type,
                        visitor_admission,visitor_voting,created_at,updated_at)
                    VALUES(:poll,'PROJECT',:root,'Scoped poll','Poll body','DRAFT','PROTECTED',
                        'SINGLE_CHOICE',1,false,'AFTER_CLOSE','SURVEY',false,false,now(),now())
                    """)
                .param("poll", poll)
                .param("root", root)
                .update();

        db.sql(
                        """
                    INSERT INTO laslog.project_changes(event_id,project_id,actor_id,action,reason,occurred_at,retain_until,
                                                      previous_business_status,resulting_business_status)
                    VALUES(:audit,:root,:person,'PROJECT_BUSINESS_STATUS_CHANGED','Independent completion evidence',
                        now(),now()+interval '2 years','IN_PROGRESS','COMPLETED')
                    """)
                .param("audit", audit)
                .param("root", root)
                .param("person", person)
                .update();
        db.sql(
                        """
                    INSERT INTO laslog.project_completion_occurrences
                        (completion_id,project_id,completion_audit_id,completed_at,reopened_at,summary_markdown)
                    VALUES(:completion,:root,:audit,now(),now(),'Fixture completion')
                    """)
                .param("completion", completion)
                .param("root", root)
                .param("audit", audit)
                .update();
        db.sql(
                        """
                    INSERT INTO laslog.project_activity_events(event_id,project_id,kind,occurred_at,completion_id)
                    VALUES(uuidv7(),:root,'PROJECT_COMPLETED',now(),:completion)
                    """)
                .param("root", root)
                .param("completion", completion)
                .update();
        db.sql(
                        """
                    INSERT INTO laslog.project_media_documents(project_id,document_kind,document_id,state)
                    VALUES(:root,'PROJECT_COMPLETION',:completion,'BOUND')
                    """)
                .param("root", root)
                .param("completion", completion)
                .update();
        db.sql(
                        """
                    INSERT INTO laslog.content_files(file_id,owner_kind,owner_id,store_id,size,sha256,state,created_at)
                    SELECT :image,'PROJECT_MEDIA',:root,store_id,68,repeat('a',64),'ACTIVE',now()
                    FROM laslog.content_file_store WHERE singleton
                    """)
                .param("image", image)
                .param("root", root)
                .update();
        db.sql(
                        """
                    INSERT INTO laslog.project_media_images
                        (image_id,project_id,document_kind,document_id,uploader_id,upload_key,media_type,width,height,animated)
                    VALUES(:image,:root,'PROJECT_COMPLETION',:completion,:person,uuidv7(),'image/png',1,1,false)
                    """)
                .param("image", image)
                .param("root", root)
                .param("completion", completion)
                .param("person", person)
                .update();

        db.sql(
                        """
                    INSERT INTO laslog.reference_documents(source_field,source_id,announcement_revision)
                    VALUES('ANNOUNCEMENT_BODY',:announcement,:revision) ON CONFLICT DO NOTHING
                    """)
                .param("announcement", announcement)
                .param("revision", revision)
                .update();
        db.sql(
                        """
                    WITH source AS (
                        SELECT document_id FROM laslog.reference_documents
                        WHERE source_field='ANNOUNCEMENT_BODY' AND source_id=:announcement AND announcement_revision=:revision
                    )
                    INSERT INTO laslog.resource_references(document_id,target_kind,target_id,frozen_title)
                    SELECT source.document_id,target.kind,target.id,target.title
                    FROM source CROSS JOIN (VALUES
                        ('WORK',CAST(:work AS uuid),'Work title'),
                        ('POLL',CAST(:poll AS uuid),'Poll title'),
                        ('USER',CAST(:person AS uuid),'Surviving user')
                    ) AS target(kind,id,title)
                    ON CONFLICT DO NOTHING
                    """)
                .param("announcement", announcement)
                .param("revision", revision)
                .param("work", work)
                .param("poll", poll)
                .param("person", person)
                .update();
        db.sql(
                        """
                    WITH sources AS (
                        INSERT INTO laslog.reference_documents
                            (source_field,source_id,work_id,poll_id,source_project,completion_id)
                        VALUES('WORK_BODY',:work,:work,NULL,NULL,NULL),
                            ('POLL_DESCRIPTION',:poll,NULL,:poll,NULL,NULL),
                            ('PROJECT_COMPLETION',:completion,NULL,NULL,:root,:completion)
                        RETURNING document_id
                    )
                    INSERT INTO laslog.resource_references(document_id,target_kind,target_id)
                    SELECT document_id,'USER',:person FROM sources
                    """)
                .param("work", work)
                .param("poll", poll)
                .param("root", root)
                .param("completion", completion)
                .param("person", person)
                .update();
        db.sql(
                        """
                    INSERT INTO laslog.reference_mention_state(source_field,source_id,recipient,included,notified,work_id,poll_id)
                    VALUES('WORK_BODY',:work,:person,true,false,:work,NULL),
                        ('POLL_DESCRIPTION',:poll,:person,true,false,NULL,:poll)
                    """)
                .param("work", work)
                .param("poll", poll)
                .param("person", person)
                .update();
        assertThatThrownBy(
                        () ->
                                db.sql("SELECT laslog.purge_suppressed_project(:root)")
                                        .param("root", root)
                                        .query(Integer.class)
                                        .single())
                .hasMessageContaining("Verified PROJECT suppression root required");
        db.sql(
                        "INSERT INTO laslog.project_suppression_roots VALUES(:root,uuidv7(),1,now(),1,uuidv7(),uuidv7())")
                .param("root", root)
                .update();

        db.sql("CREATE TABLE laslog.unknown_project_purge_owner(project_id uuid NOT NULL)")
                .update();
        assertThatThrownBy(
                        () ->
                                db.sql("SELECT laslog.purge_suppressed_project(:root)")
                                        .param("root", root)
                                        .query(Integer.class)
                                        .single())
                .hasMessageContaining(
                        "Unregistered project deletion owner: unknown_project_purge_owner");
        db.sql("DROP TABLE laslog.unknown_project_purge_owner").update();
        db.sql("CREATE TABLE laslog.v101_unknown_work_owner(work_id uuid NOT NULL)").update();
        assertThatThrownBy(
                        () ->
                                db.sql("SELECT laslog.purge_work_draft(:work)")
                                        .param("work", work)
                                        .query(Integer.class)
                                        .single())
                .hasMessageContaining("Unregistered work deletion owner: v101_unknown_work_owner");
        db.sql("DROP TABLE laslog.v101_unknown_work_owner").update();
        db.sql("CREATE TABLE laslog.v101_unknown_poll_owner(poll_id uuid NOT NULL)").update();
        assertThatThrownBy(
                        () ->
                                db.sql("SELECT laslog.purge_suppressed_project(:root)")
                                        .param("root", root)
                                        .query(Integer.class)
                                        .single())
                .hasMessageContaining("Unregistered poll deletion owner: v101_unknown_poll_owner");
        db.sql("DROP TABLE laslog.v101_unknown_poll_owner").update();
        assertThat(
                        db.sql("SELECT count(*) FROM laslog.resource_references")
                                .query(Long.class)
                                .single())
                .isEqualTo(6);

        int workRows =
                db.sql("SELECT laslog.purge_work_draft(:work)")
                        .param("work", work)
                        .query(Integer.class)
                        .single();
        db.sql(
                        """
                    INSERT INTO laslog.work_suppression_roots
                    VALUES(:work,uuidv7(),1,now(),1,uuidv7(),uuidv7(),'PERSONAL')
                    """)
                .param("work", suppressedWork)
                .update();
        int suppressedWorkRows =
                db.sql("SELECT laslog.purge_suppressed_work(:work)")
                        .param("work", suppressedWork)
                        .query(Integer.class)
                        .single();
        assertThat(
                        db.sql("SELECT laslog.purge_suppressed_work(:work)")
                                .param("work", suppressedWork)
                                .query(Integer.class)
                                .single())
                .isZero();
        assertThat(
                        db.sql(
                                        """
                                    SELECT NOT EXISTS(SELECT 1 FROM laslog.works WHERE work_id=:work)
                                        AND EXISTS(SELECT 1 FROM laslog.work_deletion_tombstones WHERE work_id=:work)
                                        AND NOT EXISTS(SELECT 1 FROM laslog.work_purge_context WHERE work_id=:work)
                                    """)
                                .param("work", suppressedWork)
                                .query(Boolean.class)
                                .single())
                .isTrue();
        int projectRows =
                db.sql("SELECT laslog.purge_suppressed_project(:root)")
                        .param("root", root)
                        .query(Integer.class)
                        .single();
        assertThat(
                        db.sql("SELECT laslog.purge_suppressed_project(:root)")
                                .param("root", root)
                                .query(Integer.class)
                                .single())
                .isZero();
        assertThat(
                        db.sql(
                                        """
                                    SELECT NOT EXISTS(SELECT FROM laslog.project_media_documents WHERE project_id=:root
                                        UNION ALL SELECT FROM laslog.project_completion_occurrences WHERE project_id=:root
                                        UNION ALL SELECT FROM laslog.project_activity_events WHERE project_id=:root
                                        UNION ALL SELECT FROM laslog.project_purge_context WHERE project_id=:root
                                        UNION ALL SELECT FROM laslog.content_files WHERE file_id=:image)
                                    """)
                                .param("root", root)
                                .param("image", image)
                                .query(Boolean.class)
                                .single())
                .isTrue();
        assertThat(
                        db.sql(
                                        """
                                    SELECT expected_size,expected_sha256 FROM laslog.content_file_deletions
                                    WHERE file_id=:image
                                    """)
                                .param("image", image)
                                .query()
                                .singleRow())
                .containsEntry("expected_size", 68L)
                .containsEntry("expected_sha256", "a".repeat(64));
        assertThat(
                        db.sql("SELECT reason FROM laslog.project_changes WHERE event_id=:audit")
                                .param("audit", audit)
                                .query(String.class)
                                .single())
                .isEqualTo("Independent completion evidence");
        assertThat(
                        db.sql("SELECT source_id FROM laslog.reference_documents")
                                .query(UUID.class)
                                .list())
                .containsExactly(announcement);
        assertThat(
                        db.sql("SELECT frozen_title FROM laslog.resource_references")
                                .query(String.class)
                                .list())
                .containsExactly("Surviving user");
        assertThat(
                        db.sql("SELECT count(*) FROM laslog.reference_mention_state")
                                .query(Long.class)
                                .single())
                .isZero();
        return List.of(workRows, suppressedWorkRows, projectRows);
    }

    private static <T> Boot<T> boot(
            String url,
            String user,
            String pass,
            String digest,
            Function<ConfigurableApplicationContext, T> verify)
            throws Exception {
        try (var app =
                new SpringApplicationBuilder(LasLogApplication.class)
                        .run(
                                "--spring.datasource.url=" + url,
                                "--spring.datasource.username=" + user,
                                "--spring.datasource.password=" + pass,
                                "--server.address=127.0.0.1",
                                "--server.port=0",
                                "--laslog.sso.enabled=false",
                                "--laslog.onboarding.enabled=false",
                                "--management.endpoint.health.probes.enabled=true")) {
            int port = ((ServletWebServerApplicationContext) app).getWebServer().getPort();
            try (var client = HttpClient.newHttpClient()) {
                var readiness =
                        client.send(
                                HttpRequest.newBuilder(
                                                URI.create(
                                                        "http://127.0.0.1:"
                                                                + port
                                                                + "/actuator/health/readiness"))
                                        .timeout(Duration.ofSeconds(5))
                                        .GET()
                                        .build(),
                                HttpResponse.BodyHandlers.ofString());
                assertThat(readiness.statusCode()).isEqualTo(200);
                assertThat(readiness.body()).contains("\"status\":\"UP\"");
            }
            var active =
                    app.getBean(JdbcClient.class)
                            .sql(
                                    "SELECT review_digest,activated_at FROM laslog.fixed_project_policy_activation")
                            .query()
                            .singleRow();
            assertThat(active).containsEntry("review_digest", digest);
            return new Boot<>(active.get("activated_at"), verify.apply(app));
        }
    }

    private static void migrate(String url, String user, String pass, String target) {
        Flyway.configure().dataSource(url, user, pass).target(target).load().migrate();
    }

    static String reviewedFixtureUrl(String url, String user, String pass) throws Exception {
        var snapshot = review(url, user, pass);
        assertThat(snapshot.blockers()).isZero();
        return approved(url, snapshot);
    }

    private static String approved(String url, Review snapshot) {
        return url
                + "?options="
                + URLEncoder.encode(
                        "-c laslog.fixed_policy_review_digest="
                                + snapshot.digest
                                + " -c laslog.fixed_policy_review_reference=review-case-94",
                        StandardCharsets.UTF_8);
    }

    private static Review review(String url, String user, String pass) throws Exception {
        String migration;
        try (var resource =
                FixedProjectPolicyMigrationIntegrationTest.class.getResourceAsStream(
                        "/db/migration/V94__fixed_project_policy.sql")) {
            migration =
                    new String(
                            java.util.Objects.requireNonNull(resource).readAllBytes(),
                            StandardCharsets.UTF_8);
        }
        var query =
                migration.substring(
                        migration.indexOf("\nWITH\n") + 1,
                        migration.indexOf("\n-- END FIXED PROJECT POLICY REVIEW QUERY"));
        try (var connection = DriverManager.getConnection(url, user, pass);
                var statement = connection.createStatement()) {
            statement.execute("BEGIN ISOLATION LEVEL REPEATABLE READ READ ONLY");
            statement.execute("SET LOCAL TIME ZONE 'UTC'");
            try (var results = statement.executeQuery(query)) {
                assertThat(results.next()).isTrue();
                return new Review(
                        results.getString("evidence"),
                        results.getString("digest"),
                        results.getInt("blocker_count"));
            }
        }
    }

    private static void assertNotActivated(JdbcClient old) {
        assertThat(
                        old.sql(
                                        """
                                SELECT to_regclass('laslog.fixed_project_policy_activation') IS NULL
                                   AND to_regclass('laslog.project_progress') IS NULL
                                   AND NOT EXISTS (
                                      SELECT FROM public.flyway_schema_history
                                      WHERE version IN ('94','95'))
                                """)
                                .query(Boolean.class)
                                .single())
                .isTrue();
    }

    private static void seedProfileActivity(JdbcClient db, UUID principal, UUID link) {
        db.sql(
                        """
                        INSERT INTO laslog.minecraft_identity_links
                            (link_id,mode,identity_uuid,principal_id,created_at,state)
                        VALUES(:l,'OFFLINE',:identity,:p,now(),'ACTIVE')
                        """)
                .param("l", link)
                .param("p", principal)
                .param("identity", UUID.randomUUID())
                .update();
        db.sql("INSERT INTO laslog.minecraft_display_names VALUES (:l,'RestoredPlayer',now())")
                .param("l", link)
                .update();
        db.sql(
                        "INSERT INTO laslog.minecraft_binding_activity_days VALUES (:l,DATE '2025-02-01',1230000,NULL)")
                .param("l", link)
                .update();
        db.sql("INSERT INTO laslog.profile_foreground_visits VALUES (:p,now())")
                .param("p", principal)
                .update();
    }

    private static Map<String, Object> profileActivity(JdbcClient db, UUID principal) {
        return db.sql(
                        """
                        SELECT d.link_id,n.game_name,n.confirmed_at,a.stat_day,a.duration_us,v.visited_at
                        FROM laslog.minecraft_display_defaults d
                        JOIN laslog.minecraft_display_names n USING(link_id)
                        JOIN laslog.minecraft_binding_activity_days a USING(link_id)
                        JOIN laslog.profile_foreground_visits v USING(principal_id)
                        WHERE principal_id=:p
                        """)
                .param("p", principal)
                .query()
                .singleRow();
    }

    private record RestoredTasks(
            ProjectTasksIntegrationTest fixture,
            EntryActor owner,
            EntryActor manager,
            EntryActor member)
            implements AutoCloseable {
        static RestoredTasks open(
                ConfigurableApplicationContext app,
                UUID owner,
                UUID manager,
                UUID member,
                Path mediaRoot) {
            var fixture = new ProjectTasksIntegrationTest();
            fixture.mediaRoot = mediaRoot;
            app.getAutowireCapableBeanFactory().autowireBean(fixture);
            fixture.setup();
            fixture.taskServices();
            return new RestoredTasks(
                    fixture,
                    login(fixture, owner),
                    login(fixture, manager),
                    login(fixture, member));
        }

        @Override
        public void close() {
            fixture.mediaStore().store().close();
        }

        private static EntryActor login(ProjectTasksIntegrationTest fixture, UUID principal) {
            UUID subject =
                    fixture.jdbc
                            .sql(
                                    "SELECT subject FROM laslog.platform_principals WHERE principal_id=:p")
                            .param("p", principal)
                            .query(UUID.class)
                            .single();
            var login =
                    fixture.sessions.establishInitial(
                            key(),
                            ISSUER,
                            subject,
                            "restored-" + key(),
                            fixture.at.plusSeconds(172800),
                            fixture.at.plusSeconds(259200),
                            "las-sso",
                            "fixture",
                            new TokenSnapshot(
                                    new TokenSnapshot.Token(
                                            "access", fixture.at, fixture.at.plusSeconds(172800)),
                                    null,
                                    Set.of()));
            return new EntryActor(ISSUER, subject, login);
        }

        SeededTask seed(UUID project) {
            var query = fixture.taskReads;
            var write = fixture.taskWrites;
            assertThat(query.progressAuthority(owner, project).canManageStages()).isTrue();
            assertThat(query.progressAuthority(manager, project).canManageStages()).isTrue();
            assertThat(query.progressAuthority(member, project).canManageStages()).isFalse();
            assertThat(query.progressAuthority(member, project).canCreateTask()).isTrue();
            var progress = query.progress(manager, project);
            assertThat(progress.body().stages()).hasSize(6);
            assertThat(progress.body().primaryStageId()).isNotNull();
            UUID task =
                    write.create(
                                    manager,
                                    project,
                                    new Request(progress.etag(), key(), key()),
                                    new TaskSpec(
                                            "Restored wiring",
                                            null,
                                            Priority.NORMAL,
                                            progress.body().primaryStageId(),
                                            null,
                                            null))
                            .targetId();
            var request = new Request(query.detail(manager, project, task).etag(), key(), key());
            UUID assignee = fixture.id(member);
            code(
                    () -> write.assign(member, project, task, request, assignee, true),
                    ApiErrorCode.RESOURCE_NOT_FOUND);
            var assignment = write.assign(manager, project, task, request, assignee, true);
            assertThat(assignment.notificationStatus()).isEqualTo("INTENT_RECORDED");
            return new SeededTask(task, request, assignment.operationId());
        }

        void verifyReplayAndPurge(UUID project, SeededTask seed) {
            var query = fixture.taskReads;
            var write = fixture.taskWrites;
            UUID assignee = fixture.id(member);
            assertThat(query.detail(member, project, seed.task()).body().participants())
                    .containsExactly(new ProjectTaskQueries.Participant(assignee, true));
            var self = query.taskAuthority(member, project, seed.task());
            assertThat(self.canComplete()).isTrue();
            assertThat(self.canManageAssignments()).isFalse();
            var replay =
                    write.assign(manager, project, seed.task(), seed.request(), assignee, true);
            assertThat(replay.repeated()).isTrue();
            assertThat(replay.operationId()).isEqualTo(seed.operation());
            assertThat(
                            fixture.membership
                                    .status(manager, null, seed.request().key())
                                    .notificationStatus())
                    .isEqualTo("INTENT_RECORDED");
            var db = fixture.jdbc;
            assertThat(
                            db.sql(
                                            """
                                            SELECT n.recipient_id
                                            FROM laslog.platform_notification_outbox n
                                            JOIN laslog.platform_audit_events a USING(event_id)
                                            WHERE a.request_id=:request AND a.target_id=:task
                                              AND n.kind='PROJECT_TASK_ASSIGNED'
                                            """)
                                    .param("request", seed.request().requestId())
                                    .param("task", seed.task())
                                    .query(UUID.class)
                                    .list())
                    .containsExactly(assignee);
            // The worker's independent-ledger regression exercises creation of this verified root.
            assertThatThrownBy(
                            () ->
                                    db.sql("SELECT laslog.purge_suppressed_project(:p)")
                                            .param("p", project)
                                            .query(Integer.class)
                                            .single())
                    .hasMessageContaining("Verified PROJECT suppression root required");
            db.sql(
                            "INSERT INTO laslog.project_suppression_roots VALUES (:p,uuidv7(),1,now(),1,uuidv7(),uuidv7())")
                    .param("p", project)
                    .update();
            db.sql("SELECT laslog.purge_suppressed_project(:p)")
                    .param("p", project)
                    .query(Integer.class)
                    .single();
            for (String table :
                    List.of(
                            "projects",
                            "project_progress",
                            "project_progress_stages",
                            "project_tasks",
                            "project_task_assignments",
                            "project_operations")) {
                assertThat(
                                db.sql(
                                                "SELECT count(*) FROM laslog."
                                                        + table
                                                        + " WHERE project_id=:p")
                                        .param("p", project)
                                        .query(Long.class)
                                        .single())
                        .as(table)
                        .isZero();
            }
            code(
                    () -> fixture.membership.status(manager, null, seed.request().key()),
                    ApiErrorCode.RESOURCE_NOT_FOUND);
        }
    }

    private record SeededTask(UUID task, Request request, UUID operation) {}

    private record Boot<T>(Object activatedAt, T result) {}

    private record Review(String evidence, String digest, int blockers) {}
}
