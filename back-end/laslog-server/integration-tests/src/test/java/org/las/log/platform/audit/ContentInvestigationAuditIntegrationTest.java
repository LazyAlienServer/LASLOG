package org.las.log.platform.audit;

import static org.assertj.core.api.Assertions.*;

import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.las.log.LasLogApplication;
import org.las.log.api.*;
import org.las.log.identity.session.LocalLoginHandle;
import org.las.log.platform.entry.EntryActor;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.time.TimeAuthority;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.*;

@SpringBootTest(classes = LasLogApplication.class)
@Testcontainers(disabledWithoutDocker = true)
class ContentInvestigationAuditIntegrationTest {
    @Container @ServiceConnection
    static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:18.4-alpine");

    @Autowired JdbcClient jdbc;
    @Autowired EntryMapper entry;
    @Autowired InvestigationAccessMapper access;
    @Autowired PlatformTransactionManager transactions;
    private static final Instant AT = Instant.parse("2028-02-29T14:00:00Z");
    private final EntryActor actor =
            new EntryActor(
                    "https://auth.example",
                    UUID.randomUUID(),
                    new LocalLoginHandle(UUID.randomUUID(), UUID.randomUUID(), "a".repeat(64)));
    private final UUID resource = UUID.randomUUID(), subject = UUID.randomUUID();

    private ContentInvestigationAudit audit() {
        return new ContentInvestigationAudit(
                access,
                entry,
                new TimeAuthority(Clock.fixed(AT, ZoneOffset.UTC), System::nanoTime),
                transactions);
    }

    @Test
    void successfulPollEvidenceSharesAnEventAndRetentionDeadlineWithThePlatformRecord() {
        var audit = audit();
        new TransactionTemplate(transactions)
                .executeWithoutResult(
                        status ->
                                audit.success(
                                        actor,
                                        UUID.randomUUID(),
                                        "POLL",
                                        resource,
                                        subject,
                                        null,
                                        "incident",
                                        "poll",
                                        AT));
        var record =
                jdbc.sql(
                                """
            SELECT a.action FROM laslog.platform_audit_events a
            JOIN laslog.poll_investigation_access i USING(event_id)
            WHERE i.poll_id=? AND i.subject_id=? AND i.actor_subject=? AND i.outcome=a.outcome
              AND a.outcome='SUCCEEDED' AND i.retain_until=a.retain_until
              AND a.retain_until='2030-02-28T14:00:00Z'
            """)
                        .params(resource, subject, actor.subject())
                        .query(String.class)
                        .single();
        assertThat(record).isEqualTo("POLL_PROTECTED_INVESTIGATED");
    }

    @Test
    void rolledBackHistoryReadLeavesOnlyTheDeniedFileAttemptWithExactRevision() {
        var audit = audit();
        var file = UUID.randomUUID();
        var denied = new ApiException(ApiErrorCode.ACCESS_DENIED);
        assertThatThrownBy(
                        () ->
                                audit.attempt(
                                        actor,
                                        "ANNOUNCEMENT",
                                        resource,
                                        subject,
                                        file,
                                        "incident",
                                        "file",
                                        () ->
                                                new TransactionTemplate(transactions)
                                                        .execute(
                                                                status -> {
                                                                    audit.success(
                                                                            actor,
                                                                            UUID.randomUUID(),
                                                                            "ANNOUNCEMENT",
                                                                            resource,
                                                                            subject,
                                                                            file,
                                                                            "incident",
                                                                            "file",
                                                                            AT);
                                                                    throw denied;
                                                                })))
                .isSameAs(denied);
        var events =
                jdbc.sql(
                                """
            SELECT a.outcome FROM laslog.platform_audit_events a
            JOIN laslog.announcement_investigation_access i USING(event_id)
            WHERE i.announcement_id=? AND i.revision_id=? AND i.file_id=? AND i.actor_subject=?
              AND a.action='ANNOUNCEMENT_HISTORY_FILE_READ' AND i.outcome=a.outcome
            """)
                        .params(resource, subject, file, actor.subject())
                        .query(String.class)
                        .list();
        assertThat(events).containsExactly("DENIED");
    }

    @Test
    void failedPlatformAuditCannotLeaveUnpairedDisclosureEvidence() {
        var audit = audit();
        assertThatThrownBy(
                        () ->
                                new TransactionTemplate(transactions)
                                        .executeWithoutResult(
                                                status ->
                                                        audit.success(
                                                                actor,
                                                                UUID.randomUUID(),
                                                                "ANNOUNCEMENT",
                                                                resource,
                                                                subject,
                                                                null,
                                                                "incident",
                                                                null,
                                                                AT)))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM laslog.announcement_investigation_access WHERE announcement_id=?")
                                .param(resource)
                                .query(Long.class)
                                .single())
                .isZero();
    }
}
