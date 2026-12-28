package org.las.log.platform.retention;

import static org.assertj.core.api.Assertions.*;

import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.las.log.LasLogApplication;
import org.las.log.api.*;
import org.las.log.identity.access.*;
import org.las.log.identity.session.*;
import org.las.log.identity.session.infrastructure.persistence.*;
import org.las.log.platform.PlatformJournal;
import org.las.log.platform.entry.EntryActor;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.platform.notification.PlatformNotificationService;
import org.las.log.platform.notification.infrastructure.NotificationMapper;
import org.las.log.platform.retention.infrastructure.RetentionMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.*;

@SpringBootTest(classes = LasLogApplication.class)
@Testcontainers(disabledWithoutDocker = true)
class RetentionIntegrationTest {
    @Container @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("postgres:18.4-alpine");

    @Autowired JdbcClient jdbc;
    @Autowired RetentionMapper mapper;
    @Autowired EntryMapper entry;
    @Autowired NotificationMapper notices;
    @Autowired SessionCustodyMapper sessionMapper;
    @Autowired PasswordEvidenceMapper passwordMapper;
    @Autowired RevocationTaskMapper revocations;
    @Autowired JdbcSsoAccessObservationRepository observations;
    @Autowired PlatformTransactionManager transactions;
    MutableClock clock;
    SharedRetentionService retention;
    AuditExportService exports;
    PlatformNotificationService notifications;
    SessionTokenCustody sessions;
    PasswordEvidenceCustody passwords;
    EntryActor admin, member;

    @BeforeEach
    void setup() {
        // This entire database is the class's disposable container, not a shared development store.
        var tables =
                jdbc.sql(
                                "SELECT tablename FROM pg_tables WHERE schemaname='laslog' AND tablename NOT IN('platform_authority_gate','platform_responsibility_domains','visitor_resource_domains','bff_process_generation','retention_progress','activity_maintenance','activity_coverage_cutoff') ORDER BY tablename")
                        .query(String.class)
                        .list();
        new org.springframework.transaction.support.TransactionTemplate(transactions)
                .executeWithoutResult(
                        status -> {
                            // Startup maintenance takes the gate FOR SHARE before activity tables,
                            // even with sampling off.
                            assertThat(
                                            jdbc.sql(
                                                            "UPDATE laslog.platform_authority_gate SET initialized=true,revision=1")
                                                    .update())
                                    .isOne();
                            jdbc.sql(
                                            "TRUNCATE "
                                                    + tables.stream()
                                                            .map(name -> "laslog.\"" + name + "\"")
                                                            .collect(
                                                                    java.util.stream.Collectors
                                                                            .joining(",")))
                                    .update();
                            jdbc.sql(
                                            "UPDATE laslog.retention_progress SET completed_at=NULL,last_failed_at=NULL,deleted_count=0,anchored_count=0")
                                    .update();
                        });
        clock = new MutableClock();
        var keys =
                new SecurityStateProperties(
                        true,
                        "fixture",
                        Map.of("fixture", "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="));
        sessions =
                new SessionTokenCustody(
                        sessionMapper,
                        keys.cipher(),
                        transactions,
                        new org.las.log.time.TimeAuthority(
                                clock,
                                () ->
                                        java.time.Duration.between(
                                                        java.time.Instant.EPOCH, clock.instant())
                                                .toNanos()));
        sessions.start();
        passwords =
                new PasswordEvidenceCustody(
                        sessions,
                        passwordMapper,
                        new org.las.log.time.TimeAuthority(clock, () -> clock.nanos));
        var access =
                new SsoAccessObservationService(
                        subject ->
                                new SsoAccessState(
                                        "retention-epoch",
                                        SsoAccessState.Decision.ALLOWED,
                                        SsoAccessState.Reason.ACTIVE,
                                        1,
                                        clock.instant()),
                        observations,
                        "https://auth.example",
                        new org.las.log.time.TimeAuthority(clock, () -> clock.nanos),
                        null);
        admin = actor(true);
        member = actor(false);
        recent();
        retention = new SharedRetentionService(mapper, clock, transactions);
        exports =
                new AuditExportService(
                        mapper,
                        entry,
                        access,
                        sessions,
                        passwords,
                        clock,
                        "https://auth.example",
                        transactions);
        notifications =
                new PlatformNotificationService(
                        notices,
                        entry,
                        access,
                        sessions,
                        clock,
                        "https://auth.example",
                        transactions);
        org.las.log.test.PeopleFixtures.ready(jdbc, id(admin));
    }

    @Test
    void exactInboxNinetyDaysIsLogicalBeforeWorkerAndReadDoesNotExtendIt() {
        Instant anchor = clock.instant().minusSeconds(90 * 86400L).plusSeconds(1);
        UUID id = notice(anchor.minusSeconds(10), anchor, "DELIVERED", false);
        assertThat(notifications.list(member)).hasSize(1);
        notifications.read(member, id);
        retention.runBatch(1);
        assertThat(count("platform_notifications")).isOne();
        clock.advance(1);
        assertThat(notifications.list(member)).isEmpty();
        assertCode(() -> notifications.read(member, id), ApiErrorCode.RESOURCE_NOT_FOUND);
        assertThat(count("platform_notifications")).isOne();
        assertThat(retention.runBatch(1)).isPositive();
        assertThat(count("platform_notifications")).isZero();
    }

    @Test
    void readAndUnreadExpireTogetherButPendingDeliveryAndRequiredAuditSurvive() {
        Instant old = clock.instant().minusSeconds(100 * 86400L);
        notice(old, old, "DELIVERED", false);
        notice(old, old, "DELIVERED", true);
        UUID event = audit(old, clock.instant().minusSeconds(1), "PENDING_NOTICE");
        entry.publish(event, id(member), "PLATFORM_ACCESS_CHANGED", old);
        retention.reconcileStartup();
        assertThat(count("platform_notifications")).isZero();
        assertThat(
                        jdbc.sql(
                                        "SELECT state FROM laslog.platform_notification_outbox WHERE event_id=:id")
                                .param("id", event)
                                .query(String.class)
                                .single())
                .isEqualTo("PENDING");
        assertThat(auditExists(event)).isTrue();
    }

    @Test
    void unknownLegacyDeliveryStartsAtFirstObservationNotOldEventCreation() {
        Instant old = clock.instant().minusSeconds(200 * 86400L);
        UUID id = notice(old, null, "DELIVERED", false);
        retention.reconcileStartup();
        assertThat(notifications.list(member)).hasSize(1);
        assertThat(
                        jdbc.sql(
                                        "SELECT retention_anchor_at FROM laslog.platform_notifications WHERE notification_id=:id")
                                .param("id", id)
                                .query(Instant.class)
                                .single())
                .isEqualTo(clock.instant());
        assertThat(count("platform_audit_events")).isZero();
        assertThat(count("platform_notification_outbox")).isZero();
    }

    @Test
    void delayedPendingRepairRetainsNinetyDaysAfterActualDelivery() {
        Instant old = clock.instant().minusSeconds(200 * 86400L);
        UUID event = audit(old, old.plusSeconds(90 * 86400L), "DELAYED");
        entry.publish(event, id(member), "PLATFORM_ACCESS_CHANGED", old);
        retention.reconcileStartup();
        assertThat(auditExists(event)).isTrue();
        assertThat(notifications.deliverBatch(10)).isOne();
        retention.reconcileStartup();
        assertThat(notifications.list(member)).hasSize(1);
        assertThat(auditExists(event)).isFalse();
        assertThat(notifications.status(admin).delivered()).isEqualTo("1");
    }

    @Test
    void auditAndFreeReasonExpiryPreservesPermanentMinimalAdministratorHistory() {
        Instant time = clock.instant().minusSeconds(800 * 86400L);
        UUID expired = audit(time, clock.instant(), "EXPIRED"),
                future = audit(time, clock.instant().plusSeconds(1), "FUTURE");
        UUID change = UUID.randomUUID();
        jdbc.sql(
                        "INSERT INTO laslog.platform_administrator_changes VALUES(:id,'https://auth.example',:actor,:target,'https://auth.example',:subject,false,true,2,:time)")
                .param("id", change)
                .param("actor", admin.subject())
                .param("target", id(member))
                .param("subject", member.subject())
                .param("time", at(time))
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.platform_administrator_change_reasons VALUES(:id,'private expired reason',:until)")
                .param("id", change)
                .param("until", at(clock.instant()))
                .update();
        assertThatThrownBy(
                        () ->
                                jdbc.sql(
                                                "DELETE FROM laslog.platform_audit_events WHERE event_id=:id")
                                        .param("id", expired)
                                        .update())
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
        retention.runBatch(100);
        assertThat(auditExists(expired)).isFalse();
        assertThat(auditExists(future)).isTrue();
        assertThat(count("platform_administrator_change_reasons")).isZero();
        assertThat(count("platform_administrator_changes")).isOne();
    }

    @Test
    void failedSharedRetentionRollsBackButRuntimeStillPurgesIndependentSecurityHistory() {
        UUID event = audit(clock.instant().minusSeconds(100), clock.instant(), "EXPIRED");
        UUID ended = login(false, false);
        jdbc.sql(
                        "CREATE FUNCTION laslog.fixture_skip_retention() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RETURN NULL; END $$")
                .update();
        jdbc.sql(
                        "CREATE TRIGGER fixture_skip_retention BEFORE DELETE ON laslog.platform_audit_events FOR EACH ROW EXECUTE FUNCTION laslog.fixture_skip_retention()")
                .update();
        try {
            assertThatThrownBy(retention::reconcileStartup).isInstanceOf(RuntimeException.class);
            assertThat(loginExists(ended)).isTrue();
            assertThatThrownBy(() -> retention.runBatch(100)).isInstanceOf(RuntimeException.class);
            assertThat(loginExists(ended)).isFalse();
            assertThat(mapper.businessStatus(clock.instant()).completedAt())
                    .isEqualTo(clock.instant());
        } finally {
            jdbc.sql("DROP TRIGGER fixture_skip_retention ON laslog.platform_audit_events")
                    .update();
            jdbc.sql("DROP FUNCTION laslog.fixture_skip_retention()").update();
        }
        assertThat(auditExists(event)).isTrue();
        assertThat(mapper.status(clock.instant()).sharedAt()).isNull();
        assertThat(mapper.status(clock.instant()).failedAt()).isNotNull();
        assertThat(count("retention_purge_context")).isZero();
        retention.runBatch(100);
        assertThat(auditExists(event)).isFalse();
    }

    @Test
    void oldGenerationEndedHistoryExpiresButCurrentGenerationActiveAndPendingSourcesStay() {
        UUID old = login(false, false),
                current = login(true, false),
                active = login(false, true),
                pending = login(false, false);
        job(pending, false, clock.instant().minusSeconds(1));
        retention.runBatch(100);
        assertThat(loginExists(old)).isFalse();
        assertThat(loginExists(current)).isTrue();
        assertThat(loginExists(active)).isTrue();
        assertThat(loginExists(pending)).isTrue();
        assertThat(mapper.status(clock.instant()).pinnedSessions()).isEqualTo(2);
    }

    @Test
    void terminalRevocationReceiptPinsParentUntilItsOwningCleanupReleasesIt() {
        UUID login = login(false, false);
        job(login, true, clock.instant().plusSeconds(1));
        retention.runBatch(100);
        assertThat(loginExists(login)).isTrue();
        assertThat(revocations.deleteSources(clock.instant(), 100)).isZero();
        clock.advance(1);
        assertThat(revocations.deleteSources(clock.instant(), 100)).isOne();
        retention.runBatch(100);
        assertThat(loginExists(login)).isFalse();
    }

    @Test
    void refreshPendingAndRecentAcceptancePinHistoryWhileOldResolvedReceiptsDeleteInBoundedOrder() {
        UUID login = login(false, false);
        UUID pending = refresh(login, "PENDING", null),
                done = refresh(login, "APPLIED", clock.instant().minusSeconds(90 * 86400L));
        retention.runBatch(1);
        assertThat(refreshExists(done)).isTrue();
        jdbc.sql(
                        "UPDATE laslog.session_token_refresh_intents SET state='UNCERTAIN',resolved_at=:time WHERE attempt_id=:id")
                .param("id", pending)
                .param("time", at(clock.instant().minusSeconds(90 * 86400L)))
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.session_refresh_result_receipts VALUES(:id,'fixture',:digest,'APPLIED',:time)")
                .param("id", done)
                .param("digest", "a".repeat(64))
                .param("time", at(clock.instant()))
                .update();
        retention.runBatch(100);
        assertThat(refreshExists(pending)).isFalse();
        assertThat(refreshExists(done)).isTrue();
        assertThat(loginExists(login)).isTrue();
        jdbc.sql(
                        "UPDATE laslog.session_refresh_result_receipts SET accepted_at=:time WHERE attempt_id=:id")
                .param("id", done)
                .param("time", at(clock.instant().minusSeconds(90 * 86400L)))
                .update();
        retention.runBatch(1);
        assertThat(refreshExists(done)).isFalse();
        assertThat(count("session_refresh_result_receipts")).isZero();
        assertThat(loginExists(login)).isFalse();
    }

    @Test
    void markerLockWaitSeesACommittedPendingSourceBeforeRemovingLogin() throws Exception {
        UUID login = login(false, false);
        try (var connection = POSTGRES.createConnection("")) {
            connection.setAutoCommit(false);
            connection
                    .createStatement()
                    .executeQuery(
                            "SELECT singleton FROM laslog.bff_process_generation WHERE singleton FOR SHARE");
            try (var executor = Executors.newSingleThreadExecutor()) {
                var work = executor.submit(() -> retention.runBatch(1));
                waitFor("%purge_security_history%");
                try (var statement =
                        connection.prepareStatement(
                                "INSERT INTO laslog.token_revocation_jobs(login_id,registration_id,process_generation,key_id,nonce,ciphertext,accepted_at) VALUES(?,'las-sso',?,'fixture',?,?,?)")) {
                    statement.setObject(1, login);
                    statement.setObject(2, UUID.randomUUID());
                    statement.setBytes(3, new byte[12]);
                    statement.setBytes(4, new byte[20]);
                    statement.setObject(5, at(clock.instant()));
                    statement.executeUpdate();
                }
                connection.commit();
                work.get(10, TimeUnit.SECONDS);
            }
        }
        assertThat(loginExists(login)).isTrue();
    }

    @Test
    void ordinaryExportIncludesOnlyRetainedMetadataAndHasImmutableRequiredEvidence() {
        UUID included =
                audit(
                        clock.instant().minusSeconds(100),
                        clock.instant().plusSeconds(100),
                        "FIXTURE_EVENT");
        audit(clock.instant().minusSeconds(100), clock.instant(), "FIXTURE_EVENT");
        var file = export("FIXTURE_EVENT");
        String csv = new String(file.bytes(), java.nio.charset.StandardCharsets.UTF_8);
        assertThat(csv)
                .startsWith(AuditExportService.HEADER)
                .contains(included.toString())
                .doesNotContain(
                        "private audit reason", "ciphertext", "fixture-access", "http_session");
        assertThat(count("audit_export_receipts")).isOne();
        assertThatThrownBy(() -> jdbc.sql("DELETE FROM laslog.audit_export_receipts").update())
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
    }

    @Test
    void exportRequiresCurrentPlatformAdministratorPasswordConfirmationAndBoundedSelection() {
        recent(member);
        assertCode(
                () ->
                        exports.export(
                                member,
                                clock.instant().minusSeconds(3600),
                                clock.instant(),
                                null,
                                "reason",
                                true,
                                "member"),
                ApiErrorCode.ACCESS_DENIED);
        jdbc.sql("DELETE FROM laslog.local_password_reauthentication").update();
        assertCode(() -> export(null), ApiErrorCode.RECENT_AUTHENTICATION_REQUIRED);
        recent();
        assertCode(
                () ->
                        exports.export(
                                admin,
                                clock.instant().minusSeconds(32 * 86400L),
                                clock.instant(),
                                null,
                                "reason",
                                true,
                                "range"),
                ApiErrorCode.VALIDATION_FAILED);
        assertCode(
                () ->
                        exports.export(
                                admin,
                                clock.instant().minusSeconds(10),
                                clock.instant(),
                                null,
                                "reason",
                                false,
                                "confirm"),
                ApiErrorCode.VALIDATION_FAILED);
        jdbc.sql(
                        "INSERT INTO laslog.platform_audit_events(event_id,actor_issuer,actor_subject,action,outcome,reason,request_id,occurred_at,retain_until) SELECT gen_random_uuid(),'https://auth.example',:actor,'FIXTURE_EVENT','SUCCEEDED','PRIVATE','fixture',:time,:until FROM generate_series(1,1001)")
                .param("actor", admin.subject())
                .param("time", at(clock.instant().minusSeconds(100)))
                .param("until", at(clock.instant().plusSeconds(100)))
                .update();
        assertCode(() -> export("FIXTURE_EVENT"), ApiErrorCode.VALIDATION_FAILED);
        assertThat(count("audit_export_receipts")).isZero();
    }

    @Test
    void requiredExportEvidenceZeroRowsReturnsNoFileAndNoSuccessAudit() {
        audit(clock.instant().minusSeconds(100), clock.instant().plusSeconds(100), "FIXTURE_EVENT");
        jdbc.sql(
                        "CREATE FUNCTION laslog.fixture_skip_export() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RETURN NULL; END $$")
                .update();
        jdbc.sql(
                        "CREATE TRIGGER fixture_skip_export BEFORE INSERT ON laslog.audit_export_receipts FOR EACH ROW EXECUTE FUNCTION laslog.fixture_skip_export()")
                .update();
        try {
            assertCode(() -> export("FIXTURE_EVENT"), ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        } finally {
            jdbc.sql("DROP TRIGGER fixture_skip_export ON laslog.audit_export_receipts").update();
            jdbc.sql("DROP FUNCTION laslog.fixture_skip_export()").update();
        }
        assertThat(count("audit_export_receipts")).isZero();
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM laslog.platform_audit_events WHERE action='AUDIT_EXPORT'")
                                .query(Long.class)
                                .single())
                .isZero();
    }

    @Test
    void auditExpiryDuringFinalExportSqlRollsBackBufferedPublication() throws Exception {
        audit(clock.instant().minusSeconds(100), clock.instant().plusSeconds(1), "FIXTURE_EVENT");
        waitDuringExport(2);
        assertThat(count("audit_export_receipts")).isZero();
    }

    @Test
    void passwordExpiryDuringFinalExportSqlIsNotSatisfiedByFileGeneration() throws Exception {
        clock.advance(899);
        audit(
                clock.instant().minusSeconds(100),
                clock.instant().plusSeconds(1000),
                "FIXTURE_EVENT");
        waitDuringExport(2);
        assertThat(count("audit_export_receipts")).isZero();
    }

    @Test
    void csvProjectionEscapesSpreadsheetFormulasWithoutCopyingFreeText() {
        var row =
                new RetentionMapper.Event(
                        UUID.randomUUID(),
                        clock.instant(),
                        "SYSTEM",
                        " \t=1+1",
                        null,
                        "FIXTURE",
                        null,
                        "SUCCEEDED",
                        clock.instant().plusSeconds(100));
        String csv =
                new String(
                        AuditExportService.csv(List.of(row)),
                        java.nio.charset.StandardCharsets.UTF_8);
        assertThat(csv).contains("\"' \t=1+1\"");
    }

    @Test
    void clockReversalDuringDeleteRollsBackInsteadOfErasingBeforeCurrentExpiry() throws Exception {
        UUID event = audit(clock.instant().minusSeconds(100), clock.instant(), "EXPIRED");
        jdbc.sql(
                        "CREATE FUNCTION laslog.fixture_wait_retention() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN PERFORM pg_advisory_xact_lock(170036); RETURN OLD; END $$")
                .update();
        jdbc.sql(
                        "CREATE TRIGGER fixture_wait_retention AFTER DELETE ON laslog.platform_audit_events FOR EACH ROW EXECUTE FUNCTION laslog.fixture_wait_retention()")
                .update();
        try (var connection = POSTGRES.createConnection("")) {
            connection.setAutoCommit(false);
            connection.createStatement().executeQuery("SELECT pg_advisory_xact_lock(170036)");
            try (var executor = Executors.newSingleThreadExecutor()) {
                var cleanup = executor.submit(() -> retention.runBatch(1));
                try {
                    waitFor("%purge_shared_history%");
                    clock.advance(-1);
                } finally {
                    connection.commit();
                }
                assertThatThrownBy(() -> cleanup.get(10, TimeUnit.SECONDS))
                        .hasCauseInstanceOf(IllegalStateException.class);
            }
        } finally {
            jdbc.sql("DROP TRIGGER fixture_wait_retention ON laslog.platform_audit_events")
                    .update();
            jdbc.sql("DROP FUNCTION laslog.fixture_wait_retention()").update();
        }
        assertThat(auditExists(event)).isTrue();
        assertThat(mapper.status(clock.instant()).sharedAt()).isNull();
    }

    @Test
    void
            actualOlderBusinessDumpDoesNotReviveKnownExpiredInboxAuditOrEndedHistoryAfterReconciliation()
                    throws Exception {
        Instant old = clock.instant().minusSeconds(100 * 86400L);
        notice(old, old, "DELIVERED", false);
        UUID ended = login(false, false);
        var dump =
                POSTGRES.execInContainer(
                        "pg_dump",
                        "-U",
                        POSTGRES.getUsername(),
                        "-d",
                        POSTGRES.getDatabaseName(),
                        "--schema=laslog",
                        "--no-owner",
                        "--no-privileges",
                        "--inserts");
        assertThat(dump.getExitCode()).isZero();
        String sql =
                dump.getStdout()
                        .lines()
                        .filter(line -> !line.startsWith("\\"))
                        .collect(java.util.stream.Collectors.joining("\n"));
        retention.reconcileStartup();
        assertThat(count("platform_notifications")).isZero();
        String database = "retention_restore_" + UUID.randomUUID().toString().replace("-", "");
        jdbc.sql("CREATE DATABASE " + database).update();
        try {
            String url =
                    "jdbc:postgresql://"
                            + POSTGRES.getHost()
                            + ":"
                            + POSTGRES.getMappedPort(5432)
                            + "/"
                            + database;
            var source =
                    new org.springframework.jdbc.datasource.DriverManagerDataSource(
                            url, POSTGRES.getUsername(), POSTGRES.getPassword());
            try (var connection = source.getConnection()) {
                connection.createStatement().execute(sql);
            }
            var restored = JdbcClient.create(source);
            assertThat(
                            restored.sql("SELECT count(*) FROM laslog.platform_notifications")
                                    .query(Long.class)
                                    .single())
                    .isOne();
            var factory = new org.mybatis.spring.SqlSessionFactoryBean();
            factory.setDataSource(source);
            var configuration = new org.apache.ibatis.session.Configuration();
            configuration
                    .getTypeHandlerRegistry()
                    .register(UUID.class, org.las.log.persistence.mybatis.UuidTypeHandler.class);
            configuration
                    .getTypeHandlerRegistry()
                    .register(
                            Instant.class,
                            org.las.log.persistence.mybatis.UtcInstantTypeHandler.class);
            configuration.setLocalCacheScope(org.apache.ibatis.session.LocalCacheScope.STATEMENT);
            factory.setConfiguration(configuration);
            factory.setMapperLocations(
                    new org.springframework.core.io.support.PathMatchingResourcePatternResolver()
                            .getResources("classpath*:mybatis/**/*.xml"));
            var template = new org.mybatis.spring.SqlSessionTemplate(factory.getObject());
            var recovery =
                    new SharedRetentionService(
                            template.getMapper(RetentionMapper.class),
                            clock,
                            new org.springframework.jdbc.support.JdbcTransactionManager(source));
            recovery.reconcileStartup();
            recovery.reconcileStartup();
            assertThat(
                            restored.sql("SELECT count(*) FROM laslog.platform_notifications")
                                    .query(Long.class)
                                    .single())
                    .isZero();
            assertThat(
                            restored.sql("SELECT count(*) FROM laslog.platform_notification_outbox")
                                    .query(Long.class)
                                    .single())
                    .isZero();
            assertThat(
                            restored.sql("SELECT count(*) FROM laslog.platform_audit_events")
                                    .query(Long.class)
                                    .single())
                    .isZero();
            assertThat(
                            restored.sql(
                                            "SELECT count(*) FROM laslog.local_login_sessions WHERE login_id=:id")
                                    .param("id", ended)
                                    .query(Long.class)
                                    .single())
                    .isZero();
            assertThat(
                            restored.sql("SELECT count(*) FROM laslog.platform_profiles")
                                    .query(Long.class)
                                    .single())
                    .isEqualTo(2);
        } finally {
            jdbc.sql("DROP DATABASE " + database + " WITH (FORCE)").update();
        }
    }

    private AuditExportService.File export(String action) {
        return exports.export(
                admin,
                clock.instant().minusSeconds(3600),
                clock.instant(),
                action,
                "export investigation metadata",
                true,
                "export");
    }

    private void waitDuringExport(long seconds) throws Exception {
        jdbc.sql(
                        "CREATE FUNCTION laslog.fixture_wait_export() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN PERFORM pg_advisory_xact_lock(170035); RETURN NEW; END $$")
                .update();
        jdbc.sql(
                        "CREATE TRIGGER fixture_wait_export AFTER INSERT ON laslog.platform_audit_events FOR EACH ROW WHEN(NEW.action='AUDIT_EXPORT') EXECUTE FUNCTION laslog.fixture_wait_export()")
                .update();
        try (var connection = POSTGRES.createConnection("")) {
            connection.setAutoCommit(false);
            connection.createStatement().executeQuery("SELECT pg_advisory_xact_lock(170035)");
            try (var executor = Executors.newSingleThreadExecutor()) {
                var file = executor.submit(() -> export("FIXTURE_EVENT"));
                try {
                    waitFor("%INSERT INTO laslog.platform_audit_events%");
                    clock.advance(seconds);
                } finally {
                    connection.commit();
                }
                assertThatThrownBy(() -> file.get(10, TimeUnit.SECONDS))
                        .hasCauseInstanceOf(ApiException.class);
            }
        } finally {
            jdbc.sql("DROP TRIGGER fixture_wait_export ON laslog.platform_audit_events").update();
            jdbc.sql("DROP FUNCTION laslog.fixture_wait_export()").update();
        }
    }

    private UUID notice(Instant created, Instant anchor, String state, boolean read) {
        UUID event = audit(created, created.plusSeconds(90 * 86400L), "NOTICE");
        entry.publish(event, id(member), "PLATFORM_ACCESS_CHANGED", created);
        UUID notice = UUID.randomUUID();
        notices.insert(
                new NotificationMapper.Notice(
                        notice, event, "PLATFORM_ACCESS_CHANGED", created, null),
                id(member));
        if (state.equals("DELIVERED")) notices.deliver(event, id(member));
        if (anchor != null) notices.anchor(event, id(member), anchor);
        if (read)
            jdbc.sql(
                            "UPDATE laslog.platform_notifications SET read_at=:time WHERE notification_id=:id")
                    .param("time", at(created.plusSeconds(1)))
                    .param("id", notice)
                    .update();
        return notice;
    }

    private UUID audit(Instant time, Instant retain, String action) {
        UUID id = UUID.randomUUID();
        entry.audit(
                new PlatformJournal.Audit(
                        id,
                        "https://auth.example",
                        admin.subject(),
                        action,
                        null,
                        "SUCCEEDED",
                        "private audit reason",
                        null,
                        null,
                        "fixture",
                        time,
                        retain));
        return id;
    }

    private UUID login(boolean current, boolean active) {
        UUID id = UUID.randomUUID(),
                generation =
                        current
                                ? jdbc.sql("SELECT generation FROM laslog.bff_process_generation")
                                        .query(UUID.class)
                                        .single()
                                : UUID.randomUUID();
        Instant ended = clock.instant().minusSeconds(90 * 86400L);
        jdbc.sql(
                        "INSERT INTO laslog.local_login_sessions(login_id,process_generation,issuer,subject,http_session_digest,created_at,idle_expires_at,absolute_expires_at,state,ended_at) VALUES(:id,:generation,'https://auth.example',:subject,:digest,:created,:idle,:absolute,:state,:ended)")
                .param("id", id)
                .param("generation", generation)
                .param("subject", UUID.randomUUID())
                .param("digest", id.toString().replace("-", "").repeat(2))
                .param("created", at(ended.minusSeconds(100)))
                .param("idle", at(ended.minusSeconds(50)))
                .param("absolute", at(ended.plusSeconds(100)))
                .param("state", active ? "ACTIVE" : "ENDED")
                .param("ended", active ? null : at(ended), java.sql.Types.TIMESTAMP_WITH_TIMEZONE)
                .update();
        return id;
    }

    private UUID refresh(UUID login, String state, Instant resolved) {
        UUID id = UUID.randomUUID();
        jdbc.sql(
                        "INSERT INTO laslog.session_token_refresh_intents VALUES(:id,:login,'las-sso',:generation,0,:state,:started,:resolved)")
                .param("id", id)
                .param("login", login)
                .param("generation", UUID.randomUUID())
                .param("state", state)
                .param("started", at(clock.instant().minusSeconds(91 * 86400L)))
                .param(
                        "resolved",
                        resolved == null ? null : at(resolved),
                        java.sql.Types.TIMESTAMP_WITH_TIMEZONE)
                .update();
        return id;
    }

    private void job(UUID login, boolean terminal, Instant retain) {
        jdbc.sql(
                        "INSERT INTO laslog.token_revocation_jobs(login_id,registration_id,process_generation,key_id,nonce,ciphertext,state,accepted_at,completed_at,retain_until) VALUES(:login,'las-sso',:generation,:key,:nonce,:cipher,:state,:time,:completed,:retain)")
                .param("login", login)
                .param("generation", UUID.randomUUID())
                .param("key", terminal ? null : "fixture", java.sql.Types.VARCHAR)
                .param("nonce", terminal ? null : new byte[12], java.sql.Types.BINARY)
                .param("cipher", terminal ? null : new byte[20], java.sql.Types.BINARY)
                .param("state", terminal ? "ACKNOWLEDGED" : "PENDING")
                .param("time", at(clock.instant().minusSeconds(100)))
                .param(
                        "completed",
                        terminal ? at(clock.instant().minusSeconds(99)) : null,
                        java.sql.Types.TIMESTAMP_WITH_TIMEZONE)
                .param(
                        "retain",
                        terminal ? at(retain) : null,
                        java.sql.Types.TIMESTAMP_WITH_TIMEZONE)
                .update();
    }

    private EntryActor actor(boolean administrator) {
        UUID subject = UUID.randomUUID();
        var handle =
                sessions.establishInitial(
                        UUID.randomUUID().toString(),
                        "https://auth.example",
                        subject,
                        "sid-" + subject,
                        clock.instant().plusSeconds(7200),
                        clock.instant().plusSeconds(14400),
                        "las-sso",
                        "fixture",
                        new TokenSnapshot(
                                new TokenSnapshot.Token(
                                        "fixture-access",
                                        clock.instant(),
                                        clock.instant().plusSeconds(7200)),
                                null,
                                Set.of()));
        UUID principal = UUID.randomUUID();
        entry.ensurePrincipal(
                new EntryMapper.Principal(principal, "https://auth.example", subject, false));
        entry.insertProfile(principal, clock.instant(), true);
        if (administrator)
            jdbc.sql("INSERT INTO laslog.platform_administrators VALUES(:id,true,:time)")
                    .param("id", principal)
                    .param("time", at(clock.instant()))
                    .update();
        return new EntryActor("https://auth.example", subject, handle);
    }

    private void recent() {
        recent(admin);
    }

    private void recent(EntryActor actor) {
        var attempt = passwords.begin(actor.login(), "/workspace");
        passwords.bind(actor.login(), attempt.id(), "fixture-state");
        passwords.complete(
                actor.login(),
                attempt.id(),
                "fixture-state",
                actor.issuer(),
                actor.subject(),
                "sid-" + actor.subject(),
                clock.instant().truncatedTo(java.time.temporal.ChronoUnit.SECONDS));
    }

    private UUID id(EntryActor actor) {
        return entry.findPrincipal(actor.issuer(), actor.subject()).id();
    }

    private static OffsetDateTime at(Instant value) {
        return value.atOffset(ZoneOffset.UTC);
    }

    private long count(String table) {
        return jdbc.sql("SELECT count(*) FROM laslog." + table).query(Long.class).single();
    }

    private boolean auditExists(UUID id) {
        return jdbc.sql(
                        "SELECT EXISTS(SELECT 1 FROM laslog.platform_audit_events WHERE event_id=:id)")
                .param("id", id)
                .query(Boolean.class)
                .single();
    }

    private boolean loginExists(UUID id) {
        return jdbc.sql(
                        "SELECT EXISTS(SELECT 1 FROM laslog.local_login_sessions WHERE login_id=:id)")
                .param("id", id)
                .query(Boolean.class)
                .single();
    }

    private boolean refreshExists(UUID id) {
        return jdbc.sql(
                        "SELECT EXISTS(SELECT 1 FROM laslog.session_token_refresh_intents WHERE attempt_id=:id)")
                .param("id", id)
                .query(Boolean.class)
                .single();
    }

    private void waitFor(String query) {
        org.awaitility.Awaitility.await()
                .atMost(Duration.ofSeconds(8))
                .until(
                        () ->
                                jdbc.sql(
                                                "SELECT EXISTS(SELECT 1 FROM pg_stat_activity WHERE wait_event_type='Lock' AND query LIKE :query)")
                                        .param("query", query)
                                        .query(Boolean.class)
                                        .single());
    }

    private static void assertCode(
            org.assertj.core.api.ThrowableAssert.ThrowingCallable work, ApiErrorCode code) {
        assertThatThrownBy(work)
                .isInstanceOf(ApiException.class)
                .satisfies(error -> assertThat(((ApiException) error).code()).isEqualTo(code));
    }

    private static final class MutableClock extends Clock {
        Instant time = Instant.parse("2026-10-21T12:00:00.123456Z");
        long nanos;

        void advance(long seconds) {
            time = time.plusSeconds(seconds);
            nanos += seconds * 1_000_000_000L;
        }

        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        public Clock withZone(ZoneId zone) {
            return this;
        }

        public Instant instant() {
            return time;
        }
    }
}
