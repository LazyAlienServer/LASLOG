package org.las.log.work;

import static org.assertj.core.api.Assertions.*;

import java.util.Map;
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
        var historicalPost = seedHistoricalPost(jdbc, creator);
        UUID uncredited = UUID.randomUUID();
        jdbc.sql(
                        """
                INSERT INTO laslog.works(work_id,owner_type,project_id,created_by_principal_id,
                    title,state,created_at,updated_at)
                VALUES (:work,'PROJECT',:project,:creator,'Historical uncredited work','DRAFT',now(),now())
                """)
                .param("work", uncredited)
                .param("project", historicalPost.project())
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
        var originalReceipt = requestSnapshot(jdbc, original);
        var otherReceipt = requestSnapshot(jdbc, otherConsent);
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

        var acceptedCredit = creditSnapshot(jdbc, work);
        assertThat(acceptedCredit)
                .containsEntry("attribution_id", credit)
                .containsEntry("principal_id", existing)
                .containsEntry("accepted_request_id", original)
                .containsEntry("creator_at_creation", false)
                .containsEntry("author_edit_request_id", null)
                .containsEntry("author_edit_membership_id", null);
        var liveReceipt = requestSnapshot(jdbc, live);
        var expiredReceipt = requestSnapshot(jdbc, overdue);
        assertThat(liveReceipt).containsEntry("state", "PENDING");
        assertThat(expiredReceipt).containsEntry("state", "EXPIRED");
        assertThat(requestSnapshot(jdbc, original)).isEqualTo(originalReceipt);
        assertThat(requestSnapshot(jdbc, otherConsent)).isEqualTo(otherReceipt);
        assertNoHistoricalCredit(jdbc, uncredited);
        historicalPost.assertIdentity(jdbc);

        migrate("104");

        assertThat(creditSnapshot(jdbc, work)).isEqualTo(acceptedCredit);
        assertThat(requestSnapshot(jdbc, original)).isEqualTo(originalReceipt);
        assertThat(requestSnapshot(jdbc, otherConsent)).isEqualTo(otherReceipt);
        assertThat(requestSnapshot(jdbc, live)).isEqualTo(liveReceipt);
        assertThat(requestSnapshot(jdbc, overdue)).isEqualTo(expiredReceipt);
        assertNoHistoricalCredit(jdbc, uncredited);
        historicalPost.assertIdentity(jdbc);
        historicalPost.assertUnchangedLiteralAttachments(jdbc);
    }

    private static void migrate(String target) {
        var flyway =
                Flyway.configure()
                        .dataSource(PG.getJdbcUrl(), PG.getUsername(), PG.getPassword())
                        .target(target)
                        .load();
        flyway.migrate();
        assertThat(flyway.info().current().getVersion().getVersion()).isEqualTo(target);
    }

    private static Map<String, Object> creditSnapshot(JdbcClient jdbc, UUID work) {
        return jdbc.sql(
                        """
                SELECT attribution_id,principal_id,type,position,revision,accepted_at,accepted_request_id,
                    creator_at_creation,author_edit_request_id,author_edit_membership_id
                FROM laslog.work_attributions WHERE work_id=:work
                """)
                .param("work", work)
                .query()
                .singleRow();
    }

    private static Map<String, Object> requestSnapshot(JdbcClient jdbc, UUID request) {
        return jdbc.sql(
                        """
                SELECT request_id,work_id,principal_id,type,initiator_id,state,revision,created_at,expires_at,ended_at,
                    author_edit_basis,author_edit_for,author_edit_for_revision
                FROM laslog.work_attribution_requests WHERE request_id=:request
                """)
                .param("request", request)
                .query()
                .singleRow();
    }

    private static void assertNoHistoricalCredit(JdbcClient jdbc, UUID work) {
        assertThat(
                        jdbc.sql(
                                        "SELECT principal_id FROM laslog.work_attributions WHERE work_id=:work")
                                .param("work", work)
                                .query(UUID.class)
                                .list())
                .isEmpty();
    }

    private static HistoricalPost seedHistoricalPost(JdbcClient jdbc, UUID creator) {
        UUID project = UUID.randomUUID(), post = UUID.randomUUID(), audit = UUID.randomUUID();
        String body =
                "**Literal**\n![do not attach](/api/v1/projects/"
                        + project
                        + "/media/post/"
                        + post
                        + "/"
                        + UUID.randomUUID()
                        + "/content?disposition=inline)";
        jdbc.sql(
                        "INSERT INTO laslog.platform_profiles(principal_id,entered_at,member) VALUES(:creator,now(),true)")
                .param("creator", creator)
                .update();
        jdbc.sql(
                        """
                INSERT INTO laslog.projects(project_id,name,visibility,created_at,updated_at)
                VALUES (:project,'Historical post project','PROJECT_PRIVATE',now(),now())
                """)
                .param("project", project)
                .update();
        jdbc.sql(
                        """
                INSERT INTO laslog.project_posts(post_id,project_id,author_id,body,published_at,edited_at,revision,pinned)
                VALUES (:post,:project,:creator,:body,'2026-01-01T04:00:00Z','2026-01-01T04:01:00Z',2,true)
                """)
                .param("post", post)
                .param("project", project)
                .param("creator", creator)
                .param("body", body)
                .update();
        jdbc.sql(
                        """
                INSERT INTO laslog.content_likes(liked_post,liker_id,liked_at)
                VALUES (:post,:creator,'2026-01-01T04:02:00Z')
                """)
                .param("post", post)
                .param("creator", creator)
                .update();
        jdbc.sql(
                        """
                INSERT INTO laslog.platform_audit_events(event_id,actor_issuer,actor_subject,action,target_id,
                    outcome,reason,request_id,occurred_at,retain_until)
                VALUES (:audit,'https://test.example',:creator,'PROJECT_POST_EDITED',:post,
                    'SUCCEEDED','APPLIED','fixture-v102-post-edit','2026-01-01T04:01:00Z','2027-01-01T04:01:00Z')
                """)
                .param("audit", audit)
                .param("creator", creator)
                .param("post", post)
                .update();
        return new HistoricalPost(project, post, snapshotHistoricalPost(jdbc, post));
    }

    private static Map<String, Object> snapshotHistoricalPost(JdbcClient jdbc, UUID post) {
        return jdbc.sql(
                        """
                SELECT p.post_id,p.project_id,p.author_id,p.body,p.published_at,p.edited_at,p.revision,p.pinned,
                    l.liked_work,l.liked_post,l.liker_id,l.liked_at,
                    a.event_id,a.actor_issuer,a.actor_subject,a.action,a.target_id,a.outcome,a.reason,a.request_id,
                    a.occurred_at,a.retain_until
                FROM laslog.project_posts p
                JOIN laslog.content_likes l ON l.liked_post=p.post_id
                JOIN laslog.platform_audit_events a ON a.target_id=p.post_id AND a.action='PROJECT_POST_EDITED'
                WHERE p.post_id=:post
                """)
                .param("post", post)
                .query()
                .singleRow();
    }

    private record HistoricalPost(UUID project, UUID post, Map<String, Object> original) {
        void assertIdentity(JdbcClient jdbc) {
            assertThat(snapshotHistoricalPost(jdbc, post)).isEqualTo(original);
        }

        void assertUnchangedLiteralAttachments(JdbcClient jdbc) {
            assertThat(
                            jdbc.sql(
                                            "SELECT cardinality(image_ids) FROM laslog.project_posts WHERE post_id=:post")
                                    .param("post", post)
                                    .query(Integer.class)
                                    .single())
                    .isZero();
            assertThat(
                            jdbc.sql(
                                            """
                            SELECT document_id FROM laslog.project_media_documents
                            WHERE project_id=:project AND document_kind='PROJECT_POST' AND document_id=:post
                            """)
                                    .param("project", project)
                                    .param("post", post)
                                    .query(UUID.class)
                                    .list())
                    .isEmpty();
        }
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
