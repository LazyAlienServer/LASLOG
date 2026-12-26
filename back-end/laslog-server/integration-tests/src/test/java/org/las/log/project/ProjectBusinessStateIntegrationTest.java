package org.las.log.project;

import static org.assertj.core.api.Assertions.*;

import java.sql.DriverManager;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.Test;
import org.las.log.api.*;
import org.las.log.platform.entry.EntryActor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

class ProjectBusinessStateIntegrationTest extends ProjectProfileFixture {
    @Test
    void upgradeLeavesExistingProjectAndAuthorityUnclassified() throws Exception {
        String database = "project_state_" + UUID.randomUUID().toString().replace("-", "");
        String user = PG.getUsername(), password = PG.getPassword();
        try (var connection = DriverManager.getConnection(PG.getJdbcUrl(), user, password);
                var statement = connection.createStatement()) {
            statement.execute("CREATE DATABASE " + database);
        }
        String url =
                "jdbc:postgresql://" + PG.getHost() + ":" + PG.getMappedPort(5432) + "/" + database;
        try {
            var target = MigrationVersion.fromVersion("92");
            var previous =
                    Arrays.stream(
                                    Flyway.configure()
                                            .dataSource(url, user, password)
                                            .load()
                                            .info()
                                            .all())
                            .map(MigrationInfo::getVersion)
                            .filter(version -> version != null && version.compareTo(target) < 0)
                            .max(Comparator.naturalOrder())
                            .orElseThrow();
            Flyway.configure().dataSource(url, user, password).target(previous).load().migrate();
            var old = JdbcClient.create(new DriverManagerDataSource(url, user, password));
            UUID project = UUID.randomUUID(), principal = UUID.randomUUID();
            old.sql(
                            "INSERT INTO laslog.platform_principals(principal_id,issuer,subject) VALUES(:id,:issuer,:subject)")
                    .param("id", principal)
                    .param("issuer", ISSUER)
                    .param("subject", UUID.randomUUID())
                    .update();
            old.sql(
                            "INSERT INTO laslog.platform_profiles(principal_id,entered_at,member) VALUES(:id,now(),true)")
                    .param("id", principal)
                    .update();
            old.sql(
                            """
                    INSERT INTO laslog.projects(project_id,name,lifecycle,visibility,visitor_admission,management_version,owner_set_version,created_at,updated_at)
                    VALUES(:p,'Existing project','ARCHIVED','PROJECT_PRIVATE',false,7,3,now(),now())
                    """)
                    .param("p", project)
                    .update();
            old.sql(
                            "INSERT INTO laslog.project_administrator_capabilities VALUES(:p,'project.profile.update')")
                    .param("p", project)
                    .update();
            old.sql(
                            """
                    INSERT INTO laslog.project_administrator_assignments(assignment_id,project_id,principal_id,created_at,expires_at,revision)
                    VALUES(:a,:p,:u,now(),now()+interval '1 day',4)
                    """)
                    .param("a", UUID.randomUUID())
                    .param("p", project)
                    .param("u", principal)
                    .update();
            Flyway.configure().dataSource(url, user, password).target(target).load().migrate();
            assertThat(
                            old.sql(
                                            """
                    SELECT name,lifecycle,visibility,management_version,owner_set_version,project_type,business_status
                    FROM laslog.projects WHERE project_id=:p
                    """)
                                    .param("p", project)
                                    .query()
                                    .singleRow())
                    .containsEntry("name", "Existing project")
                    .containsEntry("lifecycle", "ARCHIVED")
                    .containsEntry("visibility", "PROJECT_PRIVATE")
                    .containsEntry("management_version", 7L)
                    .containsEntry("owner_set_version", 3L)
                    .containsEntry("project_type", null)
                    .containsEntry("business_status", null);
            assertThat(
                            old.sql(
                                            "SELECT capability FROM laslog.project_administrator_capabilities WHERE project_id=:p")
                                    .param("p", project)
                                    .query(String.class)
                                    .list())
                    .containsExactly("project.profile.update");
            assertThat(
                            old.sql(
                                            "SELECT revision FROM laslog.project_administrator_assignments WHERE project_id=:p")
                                    .param("p", project)
                                    .query(Long.class)
                                    .single())
                    .isEqualTo(4);
            assertThatThrownBy(
                            () ->
                                    old.sql(
                                                    "UPDATE laslog.projects SET project_type='ENGINEERING' WHERE project_id=:p")
                                            .param("p", project)
                                            .update())
                    .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
        } finally {
            try (var connection = DriverManager.getConnection(PG.getJdbcUrl(), user, password);
                    var statement = connection.createStatement()) {
                statement.execute("DROP DATABASE " + database + " WITH (FORCE)");
            }
        }
    }

    @Test
    void ownerAcknowledgesCurrentImpactBeforeFixedAdministratorAuthorityCanApply() {
        UUID project = service.create(owner, "Legacy", null, true, key(), "legacy").projectId();
        appoint(project, other, at.plusSeconds(40));
        assertThat(profileQueries.profile(other, project).projectType()).isNull();
        assertThat(queries.authority(other, project).businessStatusManage()).isFalse();
        code(
                () -> profileQueries.classificationPreview(other, project),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        code(
                () -> profileQueries.classificationPreview(admin, project),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        var preview = profileQueries.classificationPreview(owner, project);
        assertThat(preview.affectedTerms())
                .containsExactly(
                        new ProjectProfileQueries.AffectedTerm(at, at.plusSeconds(40), true));
        var checked = guard(project);
        code(
                () -> classify(project, preview.impact(), false, checked, key()),
                ApiErrorCode.INVALID_REQUEST);
        appoint(project, admin, null);
        code(
                () -> classify(project, preview.impact(), true, checked, key()),
                ApiErrorCode.PRECONDITION_FAILED);
        assertThat(profileQueries.profile(owner, project).businessStatus()).isNull();
        var current = profileQueries.classificationPreview(owner, project);
        String original = key();
        var saved = classify(project, current.impact(), true, checked, original);
        assertThat(classify(project, current.impact(), true, checked, original).operationId())
                .isEqualTo(saved.operationId());
        assertThat(profileQueries.profile(other, project).projectType()).isEqualTo("LONG_TERM");
        assertThat(queries.authority(other, project).businessStatusManage()).isTrue();
        assertThat(queries.authority(other, project).profileUpdate()).isTrue();
        assertThat(change(other, project, "PAUSED", null, guard(project), key()).action())
                .isEqualTo("PROJECT_BUSINESS_STATUS_CHANGED");
        wall.current = at.plusSeconds(40);
        code(
                () -> change(other, project, "PREPARING", null, guard(project), key()),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        assertThat(profileQueries.profile(owner, project).businessStatus()).isEqualTo("PAUSED");
        code(
                () -> profileQueries.classificationPreview(owner, project),
                ApiErrorCode.STATE_CONFLICT);
        assertThat(
                        jdbc.sql(
                                        """
                SELECT c.classification_impact_acknowledged, c.classification_impact,
                       c.classified_type, c.resulting_business_status, a.action AS central_action,
                       o.kind AS notice_kind
                FROM laslog.project_changes c JOIN laslog.platform_audit_events a USING(event_id)
                JOIN laslog.platform_notification_outbox o USING(event_id)
                WHERE c.project_id=:p AND c.action='PROJECT_CLASSIFIED'
                """)
                                .param("p", project)
                                .query()
                                .singleRow())
                .containsEntry("classification_impact_acknowledged", true)
                .containsEntry("classification_impact", current.impact())
                .containsEntry("classified_type", "LONG_TERM")
                .containsEntry("resulting_business_status", "IN_PROGRESS")
                .containsEntry("central_action", "PROJECT_CLASSIFIED")
                .containsEntry("notice_kind", "PROJECT_CLASSIFIED");
    }

    @Test
    void expiredPreviewAndChangedOwnerSetCannotBeCommitted() {
        UUID project =
                service.create(owner, "Review required", null, true, key(), "legacy").projectId();
        appoint(project, other, at.plusSeconds(5));
        var preview = profileQueries.classificationPreview(owner, project);
        var previous = guard(project);
        wall.current = at.plusSeconds(5);
        code(
                () -> classify(project, preview.impact(), true, previous, key()),
                ApiErrorCode.PRECONDITION_FAILED);
        assertThat(profileQueries.classificationPreview(owner, project).affectedTerms()).isEmpty();
        var afterExpiry = profileQueries.classificationPreview(owner, project);
        jdbc.sql(
                        "UPDATE laslog.projects SET owner_set_version=owner_set_version+1 WHERE project_id=:p")
                .param("p", project)
                .update();
        code(
                () -> classify(project, afterExpiry.impact(), false, previous, key()),
                ApiErrorCode.PRECONDITION_FAILED);
        assertThat(profileQueries.profile(owner, project).projectType()).isNull();
        var fresh = profileQueries.classificationPreview(owner, project);
        classify(project, fresh.impact(), false, guard(project), key());
        assertThat(queries.authority(other, project).businessStatusManage()).isFalse();
    }

    @Test
    void staleConcurrentWriterLosesAndOriginalKeyReplaysExactly() throws Exception {
        UUID project = create("Race", "ENGINEERING", "PREPARING");
        var checked = guard(project);
        String firstKey = key(), secondKey = key();
        try (var executor = Executors.newFixedThreadPool(2)) {
            var start = new CountDownLatch(1);
            var first = executor.submit(() -> compete(start, project, checked, "PAUSED", firstKey));
            var second =
                    executor.submit(
                            () -> compete(start, project, checked, "IN_PROGRESS", secondKey));
            start.countDown();
            var a = first.get(8, TimeUnit.SECONDS);
            var b = second.get(8, TimeUnit.SECONDS);
            assertThat(List.of(a, b)).contains(ApiErrorCode.PRECONDITION_FAILED);
            var accepted = (ProjectMembershipService.Receipt) (a instanceof ApiErrorCode ? b : a);
            assertThat(accepted.action()).isEqualTo("PROJECT_BUSINESS_STATUS_CHANGED");
            String status = a == accepted ? "PAUSED" : "IN_PROGRESS";
            String winner = a == accepted ? firstKey : secondKey;
            String loser = a == accepted ? secondKey : firstKey;
            var replay = change(owner, project, status, null, checked, winner);
            assertThat(replay.repeated()).isTrue();
            assertThat(replay.operationId()).isEqualTo(accepted.operationId());
            code(
                    () -> change(owner, project, "COMPLETED", null, checked, winner),
                    ApiErrorCode.IDEMPOTENCY_CONFLICT);
            code(
                    () -> change(owner, project, "COMPLETED", null, checked, loser),
                    ApiErrorCode.PRECONDITION_FAILED);
            assertThat(profileQueries.profile(owner, project).revision()).isEqualTo("1");
        }
    }

    @Test
    void statusTransitionsAndFiltersDoNotModifyLifecycleOrRevealPrivateProjects() {
        code(() -> create("Invalid start", "ENGINEERING", "PAUSED"), ApiErrorCode.INVALID_REQUEST);
        UUID open = create("Open", "ENGINEERING", "IN_PROGRESS");
        UUID hidden = create("Private", "ENGINEERING", "PREPARING");
        UUID legacy =
                service.create(owner, "No classification yet", null, true, key(), "legacy")
                        .projectId();
        jdbc.sql("UPDATE laslog.projects SET visibility='PROJECT_PRIVATE' WHERE project_id=:p")
                .param("p", hidden)
                .update();
        code(
                () -> change(admin, open, "PREPARING", null, guard(open), key()),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        code(
                () -> change(other, open, "PREPARING", null, guard(open), key()),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        for (String status : List.of("PREPARING", "PAUSED", "IN_PROGRESS", "PAUSED", "PREPARING"))
            change(owner, open, status, null, guard(open), key());
        code(
                () -> change(owner, open, "PAUSED", "Not a completion note", guard(open), key()),
                ApiErrorCode.INVALID_REQUEST);
        change(owner, open, "COMPLETED", "Released deliverable", guard(open), key());
        assertThat(queries.governance(owner, open).lifecycle()).isEqualTo("ACTIVE");
        assertThat(profileQueries.profile(other, open).businessStatus()).isEqualTo("COMPLETED");
        code(
                () -> change(owner, open, "PAUSED", null, guard(open), key()),
                ApiErrorCode.STATE_CONFLICT);
        change(owner, open, "IN_PROGRESS", null, guard(open), key());
        assertThat(queries.list(other, "READABLE", "ENGINEERING", null, 100, null).items())
                .extracting(ProjectQueryService.Summary::projectId)
                .containsExactly(open);
        assertThat(queries.list(owner, "MINE", null, "UNCLASSIFIED", 100, null).items())
                .extracting(ProjectQueryService.Summary::projectId)
                .containsExactly(legacy);
        var page = queries.list(owner, "MINE", "ENGINEERING", null, 1, null);
        assertThat(page.nextCursor()).isNotNull();
        code(
                () -> queries.list(owner, "MINE", null, "IN_PROGRESS", 1, page.nextCursor()),
                ApiErrorCode.INVALID_REQUEST);
        jdbc.sql("UPDATE laslog.projects SET suspension_imposed=true WHERE project_id=:p")
                .param("p", open)
                .update();
        code(
                () -> change(owner, open, "PAUSED", null, guard(open), key()),
                ApiErrorCode.PROJECT_READ_ONLY);
        assertThat(profileQueries.profile(owner, open).businessStatus()).isEqualTo("IN_PROGRESS");
    }

    @Test
    void requiredOutboxFailureLeavesBothStatusAndOriginalKeyUnchanged() {
        UUID project = create("Atomic completion", "ENGINEERING", "IN_PROGRESS");
        var checked = guard(project);
        String operation = key(),
                trigger = "project_state_" + UUID.randomUUID().toString().replace("-", "");
        jdbc.sql(
                        "CREATE FUNCTION laslog."
                                + trigger
                                + "() RETURNS trigger LANGUAGE plpgsql AS $$ "
                                + "BEGIN IF NEW.kind='PROJECT_COMPLETED' THEN RAISE EXCEPTION 'project state notice unavailable'; END IF; RETURN NEW; END $$")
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
            assertThatThrownBy(
                            () ->
                                    change(
                                            owner,
                                            project,
                                            "COMPLETED",
                                            "Deliverable verified",
                                            checked,
                                            operation))
                    .isInstanceOf(org.springframework.dao.DataAccessException.class);
            var profile = profileQueries.profile(owner, project);
            assertThat(profile.businessStatus()).isEqualTo("IN_PROGRESS");
            assertThat(profile.revision()).isEqualTo("0");
            code(() -> membership.status(owner, null, operation), ApiErrorCode.RESOURCE_NOT_FOUND);
            assertThat(
                            jdbc.sql(
                                            """
                    SELECT count(*) FROM laslog.project_changes
                    WHERE project_id=:p AND action='PROJECT_BUSINESS_STATUS_CHANGED'
                    """)
                                    .param("p", project)
                                    .query(Long.class)
                                    .single())
                    .isZero();
        } finally {
            jdbc.sql("DROP TRIGGER " + trigger + " ON laslog.platform_notification_outbox")
                    .update();
            jdbc.sql("DROP FUNCTION laslog." + trigger + "()").update();
        }
        assertThat(
                        change(
                                        owner,
                                        project,
                                        "COMPLETED",
                                        "Deliverable verified",
                                        checked,
                                        operation)
                                .repeated())
                .isFalse();
        assertThat(profileQueries.profile(owner, project).businessStatus()).isEqualTo("COMPLETED");
    }

    private Object compete(
            CountDownLatch start,
            UUID project,
            ProjectProfileService.Guard checked,
            String status,
            String operationKey)
            throws InterruptedException {
        start.await();
        try {
            return change(owner, project, status, null, checked, operationKey);
        } catch (ApiException rejected) {
            return rejected.code();
        }
    }

    private void appoint(UUID project, EntryActor actor, Instant until) {
        var time = at.atOffset(ZoneOffset.UTC);
        jdbc.sql(
                        "INSERT INTO laslog.project_memberships(membership_id,project_id,principal_id,joined_at) VALUES(:m,:p,:u,:at)")
                .param("m", UUID.randomUUID())
                .param("p", project)
                .param("u", id(actor))
                .param("at", time)
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.project_administrator_assignments(assignment_id,project_id,principal_id,created_at,expires_at) VALUES(:a,:p,:u,:at,:until)")
                .param("a", UUID.randomUUID())
                .param("p", project)
                .param("u", id(actor))
                .param("at", time)
                .param("until", until == null ? null : until.atOffset(ZoneOffset.UTC))
                .update();
    }

    private UUID create(String name, String type, String status) {
        return service.create(owner, name, null, type, status, true, key(), "create-state")
                .projectId();
    }

    private ProjectProfileService.Guard guard(UUID project) {
        var scope = queries.authority(owner, project);
        return new ProjectProfileService.Guard(
                Long.parseLong(scope.managementVersion()),
                Long.parseLong(scope.ownerSetVersion()),
                true);
    }

    private ProjectMembershipService.Receipt classify(
            UUID project,
            String impact,
            boolean acknowledge,
            ProjectProfileService.Guard checked,
            String key) {
        return service.classify(
                owner,
                project,
                "LONG_TERM",
                "IN_PROGRESS",
                impact,
                acknowledge,
                checked,
                new ResourceVersion(checked.managementVersion()).etag(),
                key,
                "classify");
    }

    private ProjectMembershipService.Receipt change(
            EntryActor actor,
            UUID project,
            String status,
            String note,
            ProjectProfileService.Guard checked,
            String key) {
        return service.changeBusinessStatus(
                actor,
                project,
                status,
                note,
                null,
                checked,
                new ResourceVersion(checked.managementVersion()).etag(),
                key,
                "status");
    }
}
