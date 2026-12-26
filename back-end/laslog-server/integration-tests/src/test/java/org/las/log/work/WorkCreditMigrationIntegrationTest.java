package org.las.log.work;

import static org.assertj.core.api.Assertions.*;

import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers
class WorkCreditMigrationIntegrationTest {
    @Container
    static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:18.4-alpine");

    @Test
    void blocksUnresolvedCreditsAndUnprocessedExpiryThenRetainsHistoricalConsent() {
        migrate("102");
        var jdbc =
                JdbcClient.create(
                        new DriverManagerDataSource(
                                PG.getJdbcUrl(), PG.getUsername(), PG.getPassword()));
        UUID work = UUID.randomUUID(),
                creator = UUID.randomUUID(),
                existing = UUID.randomUUID(),
                invitee = UUID.randomUUID(),
                credit = UUID.randomUUID(),
                duplicate = UUID.randomUUID();
        jdbc.sql(
                        "INSERT INTO laslog.platform_principals(principal_id,issuer,subject) VALUES(:creator,'https://test.example',:creator)")
                .param("creator", creator)
                .update();
        jdbc.sql(
                        """
                INSERT INTO laslog.works(work_id,owner_type,owner_principal_id,created_by_principal_id,
                    title,state,visibility,created_at,updated_at)
                VALUES(:work,'PERSONAL',:creator,:creator,'Historical work','DRAFT','PRIVATE',now(),now())
                """)
                .param("work", work)
                .param("creator", creator)
                .update();
        UUID original = invite(jdbc, work, existing, creator, "AUTHOR", "ACCEPTED", 0);
        UUID otherConsent = invite(jdbc, work, existing, creator, "CONTRIBUTOR", "ACCEPTED", 0);
        jdbc.sql(
                        """
                INSERT INTO laslog.work_attributions(attribution_id,work_id,principal_id,type,position,
                    accepted_at,accepted_request_id)
                VALUES (:credit,:work,:principal,'AUTHOR',0,now(),:original),
                       (:duplicate,:work,:principal,'CONTRIBUTOR',1,now(),:otherConsent)
                """)
                .param("credit", credit)
                .param("duplicate", duplicate)
                .param("work", work)
                .param("principal", existing)
                .param("original", original)
                .param("otherConsent", otherConsent)
                .update();
        assertThatThrownBy(() -> migrate("103"))
                .isInstanceOf(FlywayException.class)
                .hasStackTraceContaining("unresolved current work credit");
        assertThat(
                        jdbc.sql(
                                        "SELECT attribution_id FROM laslog.work_attributions WHERE work_id=:w")
                                .param("w", work)
                                .query(UUID.class)
                                .list())
                .containsExactlyInAnyOrder(credit, duplicate);
        jdbc.sql("DELETE FROM laslog.work_attributions WHERE attribution_id=:duplicate")
                .param("duplicate", duplicate)
                .update();

        UUID live = invite(jdbc, work, invitee, creator, "AUTHOR", "PENDING", 0);
        UUID overdue = invite(jdbc, work, invitee, creator, "CONTRIBUTOR", "PENDING", 31);
        assertThatThrownBy(() -> migrate("103"))
                .isInstanceOf(FlywayException.class)
                .hasStackTraceContaining("unprocessed expired invitations");
        jdbc.sql(
                        "UPDATE laslog.work_attribution_requests SET state='EXPIRED',revision=1,ended_at=now() WHERE request_id=:overdue")
                .param("overdue", overdue)
                .update();
        migrate("103");

        assertThat(
                        jdbc.sql(
                                        """
                        SELECT attribution_id,principal_id,accepted_request_id,creator_at_creation,author_edit_membership_id
                        FROM laslog.work_attributions WHERE work_id=:w
                        """)
                                .param("w", work)
                                .query()
                                .singleRow())
                .containsEntry("attribution_id", credit)
                .containsEntry("principal_id", existing)
                .containsEntry("accepted_request_id", original)
                .containsEntry("creator_at_creation", false)
                .containsEntry("author_edit_membership_id", null);
        assertThat(
                        jdbc.sql(
                                        "SELECT state FROM laslog.work_attribution_requests WHERE request_id=:id")
                                .param("id", live)
                                .query(String.class)
                                .single())
                .isEqualTo("PENDING");
        assertThat(
                        jdbc.sql(
                                        "SELECT state FROM laslog.work_attribution_requests WHERE request_id=:id")
                                .param("id", overdue)
                                .query(String.class)
                                .single())
                .isEqualTo("EXPIRED");
    }

    private static void migrate(String target) {
        Flyway.configure()
                .dataSource(PG.getJdbcUrl(), PG.getUsername(), PG.getPassword())
                .target(target)
                .load()
                .migrate();
    }

    private static UUID invite(
            JdbcClient jdbc,
            UUID work,
            UUID principal,
            UUID creator,
            String type,
            String state,
            int ageDays) {
        UUID id = UUID.randomUUID();
        jdbc.sql(
                        """
                INSERT INTO laslog.work_attribution_requests(request_id,work_id,principal_id,type,
                    created_at,expires_at,state,initiator_id,ended_at)
                SELECT :id,:work,:principal,:type,created,created+interval '2592000 seconds',:state,
                    :creator,CASE WHEN :state='PENDING' THEN NULL ELSE now() END
                FROM (SELECT now() - make_interval(days => :age) AS created) clock
                """)
                .param("id", id)
                .param("work", work)
                .param("principal", principal)
                .param("type", type)
                .param("state", state)
                .param("creator", creator)
                .param("age", ageDays)
                .update();
        return id;
    }
}
