package org.las.log.identity.bff;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.sun.net.httpserver.HttpServer;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import java.util.concurrent.atomic.*;
import org.junit.jupiter.api.*;
import org.las.log.LasLogApplication;
import org.las.log.identity.access.*;
import org.las.sso.client.IndependentBrowserFixture;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.*;
import org.springframework.test.context.*;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.*;

/** Real bounded query HTTP + PG + BFF; OIDC/admin facts are explicit test fixtures. */
@SpringBootTest(
        classes = {LasLogApplication.class, IndependentBrowserFixture.Configuration.class},
        properties = {
            "laslog.onboarding.enabled=true",
            "laslog.sso.enabled=true",
            "laslog.sso.public-origin=https://log.example",
            "laslog.sso.issuer=https://auth.example",
            "laslog.sso.client-id=poll-fixture",
            "laslog.sso.client-secret=fixture-only",
            "laslog.sso.authorization-uri=https://auth.example/authorize",
            "laslog.sso.token-uri=https://auth.example/token",
            "laslog.sso.jwk-set-uri=https://auth.example/jwks",
            "laslog.sso.end-session-uri=https://auth.example/logout",
            "laslog.sso.revocation-uri=https://auth.example/revoke",
            "laslog.sso.scopes=openid",
            "laslog.sso.http-timeout=PT2S",
            "laslog.sso.logout-state-ttl=PT60S",
            "laslog.sso.worker-interval=PT5M",
            "laslog.sso.worker-batch=2",
            "laslog.sso.security-state.enabled=true",
            "laslog.sso.security-state.active-key-id=fixture",
            "laslog.sso.security-state.token-keys.fixture=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
            "laslog.sso.revocation-sync.security-epoch=poll-bff-epoch",
            "laslog.sso.revocation-sync.client-id=poll-stream-fixture",
            "laslog.sso.revocation-sync.client-secret=poll-stream-fixture-only-secret-0000",
            "laslog.sso.backchannel.enabled=true",
            "laslog.sso.backchannel.replay-retention=PT1200S",
            "laslog.sso.revocation.enabled=true",
            "laslog.sso.revocation.timeout=PT2S",
            "laslog.sso.revocation.lease=PT5S",
            "laslog.sso.revocation.max-attempts=3",
            "laslog.sso.revocation.backoff=PT2S",
            "laslog.sso.revocation.max-backoff=PT8S",
            "laslog.sso.revocation.receipt-retention=PT30S",
            "laslog.sso.revocation.failed-secret-retention=PT10S",
            "laslog.sso.revocation.cleanup-batch=10",
            "laslog.sso.access.enabled=true",
            "laslog.sso.access.issuer=https://auth.example",
            "laslog.sso.access.client-id=query-fixture",
            "laslog.sso.access.client-secret=fixture-only",
            "laslog.sso.access.timeout=PT2S",
            "laslog.sso.reconciliation.enabled=true",
            "laslog.sso.reconciliation.max-active=100",
            "laslog.sso.reconciliation.max-known=1000",
            "laslog.sso.reconciliation.active-interval=PT15S",
            "laslog.sso.reconciliation.inactive-interval=PT20H",
            "laslog.sso.reconciliation.tick-interval=PT1S",
            "laslog.sso.reconciliation.active-workers=12",
            "laslog.sso.reconciliation.inactive-workers=1",
            "laslog.sso.reconciliation.active-queries-per-second=8",
            "laslog.sso.reconciliation.inactive-queries-per-second=1",
            "laslog.sso.reconciliation.foreground-queries-per-second=3",
            "laslog.sso.reconciliation.max-query-concurrency=16",
            "laslog.sso.reconciliation.application-reserve=PT1S",
            "laslog.sso.reconciliation.margin=PT4S",
            "laslog.sso.reconciliation.lease=PT10S",
            "laslog.sso.reconciliation.backoff=PT1S",
            "laslog.sso.reconciliation.max-backoff=PT30S"
        })
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class SsoReconciliationBffIntegrationTest {
    @DynamicPropertySource
    static void suppression(DynamicPropertyRegistry values) {
        org.las.log.platform.deletion.IndependentLedgerFixture.configure(POSTGRES, values);
    }

    @Container @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("postgres:18.4-alpine");

    static final HttpServer QUERY;
    static final AtomicInteger HTTP_STATUS = new AtomicInteger(200), CALLS = new AtomicInteger();

    static {
        try {
            QUERY = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            QUERY.createContext(
                    "/internal/v1/principals/",
                    exchange -> {
                        CALLS.incrementAndGet();
                        String subject = exchange.getRequestURI().getPath().split("/")[4];
                        int status = HTTP_STATUS.get();
                        if (status == 429) exchange.getResponseHeaders().set("Retry-After", "5");
                        byte[] body =
                                ("{\"issuer\":\"https://auth.example\",\"subject\":\""
                                                + subject
                                                + "\",\"decision\":\"ALLOWED\",\"reason\":\"ACTIVE\",\"stateEpoch\":\"poll-bff-epoch\",\"stateVersion\":1,\"changedAt\":\"2026-10-13T00:00:00Z\"}")
                                        .getBytes(StandardCharsets.UTF_8);
                        exchange.getResponseHeaders().set("Content-Type", "application/json");
                        exchange.sendResponseHeaders(status, body.length);
                        try (var output = exchange.getResponseBody()) {
                            output.write(body);
                        }
                    });
            QUERY.start();
        } catch (Exception failure) {
            throw new ExceptionInInitializerError(failure);
        }
    }

    @DynamicPropertySource
    static void query(DynamicPropertyRegistry values) {
        values.add(
                "laslog.sso.access.query-base-uri",
                () -> "http://127.0.0.1:" + QUERY.getAddress().getPort());
    }

    @Autowired JdbcClient jdbc;
    @Autowired MockMvc mvc;
    @Autowired SsoReconciliationService polling;
    @Autowired SsoReconciliationScheduler scheduler;
    @Autowired SsoAccessObservationService access;
    @Autowired IndependentBrowserFixture browser;

    @BeforeEach
    void reset() throws Exception {
        scheduler.stop();
        Thread.sleep(1100);
        HTTP_STATUS.set(200);
        CALLS.set(0);
        String projectTables =
                "laslog.resource_references,laslog.reference_mention_state,laslog.reference_documents,laslog.project_completion_occurrences,"
                        + "laslog.announcements,laslog.announcement_acknowledgements,laslog.announcement_draft_files,laslog.announcement_drafts,laslog.announcement_files,laslog.announcement_revision_files,laslog.announcement_revisions,laslog.polls,laslog.poll_ballot_choices,laslog.poll_ballots,laslog.poll_deidentified_audit_ballots,laslog.poll_deidentified_audit_choices,laslog.poll_deidentified_ballots,laslog.poll_deidentified_choices,laslog.poll_files,laslog.poll_options,laslog.project_task_deadline_notices,laslog.content_like_windows,laslog.content_likes,laslog.project_posts,laslog.project_activity_events,laslog.project_media_images,laslog.project_media_documents,laslog.project_presentations,laslog.work_tag_links,laslog.work_tags,laslog.project_task_assignments,laslog.project_task_checklist,laslog.project_task_dependencies,laslog.project_tasks,laslog.project_progress_stages,laslog.project_progress,laslog.work_file_uses,laslog.work_attributions,laslog.work_attribution_requests,laslog.work_files,laslog.works,laslog.projects,laslog.project_memberships,laslog.project_owners,laslog.project_administrator_capabilities,laslog.project_administrator_assignments,laslog.project_roles,laslog.project_role_capabilities,laslog.project_role_assignments,laslog.project_member_invitations,laslog.project_changes,laslog.project_operation_keys,laslog.project_operations,laslog.project_trusted_deleted_subjects,laslog.project_owner_proposals,laslog.project_owner_responses,laslog.project_creation_restrictions,laslog.project_creation_restriction_events,laslog.project_visibility_events,laslog.project_deletion_requests,laslog.project_deletion_tombstones,laslog.project_suppression_roots,laslog.project_purge_context,laslog.project_retention_context,laslog.project_owner_consent_evidence,";
        jdbc.sql(
                        "TRUNCATE "
                                + projectTables
                                + "laslog.minecraft_challenge_confirmations,laslog.minecraft_binding_challenges,laslog.gateway_game_connections,laslog.minecraft_identity_links,laslog.gateway_server_scopes,laslog.notification_preferences,laslog.whitelist_reminder_deliveries,laslog.whitelist_reminder_scopes,laslog.member_invitation_entitlements,laslog.member_invitation_servers,laslog.member_invitation_seals,laslog.server_appeal_receipts,laslog.server_ban_receipts,laslog.server_ban_appeals,laslog.server_bans,laslog.whitelist_renewal_outcomes,laslog.whitelist_entitlement_extensions,laslog.whitelist_cooldown_override_sources,laslog.whitelist_cooldown_overrides,"
                                + "laslog.profile_avatars,laslog.profile_contacts,laslog.profile_handle_claims,laslog.invitation_deferred_server_consents,laslog.invitation_deferred_bundles,"
                                + "laslog.whitelist_direct_grant_receipts,laslog.whitelist_direct_grants,laslog.whitelist_entitlement_endings,laslog.whitelist_entitlement_changes,laslog.whitelist_application_reviews,laslog.whitelist_entitlements,laslog.whitelist_submission_receipts,laslog.whitelist_applications,laslog.server_rule_acceptances,laslog.server_administrator_changes,laslog.server_administrator_assignments,laslog.server_resource_links,laslog.server_creation_receipts,laslog.server_rule_revisions,laslog.managed_servers,laslog.sso_reconciliation_tasks,laslog.sso_query_cooldowns,laslog.platform_notifications,laslog.platform_notification_outbox,laslog.platform_audit_events,laslog.platform_recovery_operations,laslog.platform_host_claims,laslog.platform_host_security_audit,laslog.platform_administrators,laslog.platform_profiles,laslog.platform_principals,laslog.onboarding_invitations,laslog.invitation_redemptions,laslog.invitation_issue_receipts,laslog.invitation_assignment_sources,laslog.invitation_grant_snapshots,laslog.visitor_access_assignments,laslog.visitor_assignment_changes,laslog.local_password_reauthentication,laslog.session_authorized_clients,laslog.session_token_refresh_intents,laslog.local_login_sessions,laslog.session_refresh_result_receipts,laslog.token_revocation_jobs,laslog.token_revocation_tasks,laslog.oidc_session_logout_guards,laslog.observed_sso_access,laslog.sso_access_epoch_barrier,laslog.sso_retired_access_epochs,laslog.sso_deleted_principals,laslog.sso_login_subject_fences,laslog.sso_login_security_revisions")
                .update();
        jdbc.sql(
                        "TRUNCATE laslog.formal_stream_receipts,laslog.formal_stream_facts,laslog.formal_streams,laslog.independent_bcl_sid_guards")
                .update();
        jdbc.sql(
                        "UPDATE laslog.sso_reconciliation_workers SET last_discovered_at=NULL,capacity_exceeded=false")
                .update();
        browser.initializeEmptyStream();
    }

    @AfterEach
    void stopWorkers() {
        scheduler.stop();
    }

    @AfterAll
    static void stop() {
        QUERY.stop(0);
    }

    @Test
    void aggregateStatusRequiresCurrentOrdinaryAdministratorAndNeverDisclosesSubjects()
            throws Exception {
        mvc.perform(get("/api/v1/admin/sso-reconciliation/status"))
                .andExpect(status().isUnauthorized());
        UUID visitorSubject = UUID.randomUUID(), adminSubject = UUID.randomUUID();
        var visitor = login(visitorSubject, false);
        mvc.perform(get("/api/v1/admin/sso-reconciliation/status").session(visitor))
                .andExpect(status().isForbidden());
        var admin = login(adminSubject, true);
        polling.discover();
        var result =
                mvc.perform(get("/api/v1/admin/sso-reconciliation/status").session(admin))
                        .andExpect(status().isOk())
                        .andExpect(header().string("Cache-Control", "no-store"))
                        .andExpect(jsonPath("$.data.active").value("0"))
                        .andExpect(jsonPath("$.data.inactive").value("2"))
                        .andExpect(jsonPath("$.data.capacityExceeded").value(false))
                        .andReturn();
        assertThat(result.getResponse().getContentAsString())
                .doesNotContain(
                        visitorSubject.toString(),
                        adminSubject.toString(),
                        "actor_subject",
                        "\"subject\"",
                        "\"allowed\"");
        mvc.perform(post("/api/v1/admin/sso-reconciliation/status").session(admin))
                .andExpect(status().isForbidden());
    }

    @Test
    void suspendedAdministratorCannotReadOperationalStatus() throws Exception {
        var admin = login(UUID.randomUUID(), true);
        jdbc.sql("UPDATE laslog.platform_profiles SET suspended=true").update();
        mvc.perform(get("/api/v1/admin/sso-reconciliation/status").session(admin))
                .andExpect(status().isForbidden());
    }

    // The genuine Retry-After also lives in process memory, so exercise it after the healthy runs.
    @Test
    @Order(Integer.MAX_VALUE)
    void real429CooldownIsSharedByBackgroundAndForegroundAndRemainsUnavailability()
            throws Exception {
        UUID subject = UUID.randomUUID();
        jdbc.sql(
                        "INSERT INTO laslog.platform_principals VALUES(:id,'https://auth.example',:subject,false)")
                .param("id", UUID.randomUUID())
                .param("subject", subject)
                .update();
        polling.discover();
        // A deliberately due fixture must not depend on PostgreSQL and JVM clock equality at the
        // microsecond boundary.
        jdbc.sql("UPDATE laslog.sso_reconciliation_tasks SET next_at=:due")
                .param("due", Instant.now().minusSeconds(1).atOffset(ZoneOffset.UTC))
                .update();
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM laslog.sso_reconciliation_tasks WHERE NOT active AND state='READY'")
                                .query(Long.class)
                                .single())
                .isOne();
        HTTP_STATUS.set(429);
        assertThat(polling.runOne(false)).isTrue();
        int before = CALLS.get();
        assertThat(polling.status().rateLimited()).isTrue();
        assertThat(polling.status().unavailable()).isEqualTo("1");
        assertThatThrownBy(() -> access.refresh(UUID.randomUUID()))
                .isInstanceOfSatisfying(
                        SsoStateUnavailableException.class,
                        error ->
                                assertThat(error.kind())
                                        .isEqualTo(SsoStateUnavailableException.Kind.RATE_LIMITED));
        assertThat(CALLS).hasValue(before);
        assertThat(
                        jdbc.sql("SELECT count(*) FROM laslog.sso_login_subject_fences")
                                .query(Long.class)
                                .single())
                .isZero();
    }

    @Test
    void
            realHttpDispatcherRefreshesHundredActiveAmongThousandKnownWithinSixtySecondsAndMakesInactiveProgress()
                    throws Exception {
        seedGameCohort();
        Instant started = Instant.now();
        polling.discover();
        UUID inactive =
                jdbc.sql(
                                "SELECT subject FROM laslog.sso_reconciliation_tasks WHERE NOT active ORDER BY subject LIMIT 1")
                        .query(UUID.class)
                        .single();
        jdbc.sql("UPDATE laslog.sso_reconciliation_tasks SET next_at=now() WHERE subject=:subject")
                .param("subject", inactive)
                .update();
        scheduler.start();
        org.awaitility.Awaitility.await()
                .atMost(Duration.ofSeconds(55))
                .until(
                        () ->
                                jdbc.sql(
                                                        "SELECT count(*) FROM laslog.sso_reconciliation_tasks WHERE active AND last_succeeded_at IS NOT NULL")
                                                .query(Long.class)
                                                .single()
                                        == 100);
        Duration elapsed = Duration.between(started, Instant.now());
        assertThat(elapsed).isLessThan(Duration.ofSeconds(60));
        assertThat(
                        jdbc.sql(
                                        "SELECT last_succeeded_at IS NOT NULL FROM laslog.sso_reconciliation_tasks WHERE subject=:subject")
                                .param("subject", inactive)
                                .query(Boolean.class)
                                .single())
                .isTrue();
        assertThat(polling.status().capacityExceeded()).isFalse();
        assertThat(polling.status().overdueActive()).isEqualTo("0");
        System.out.println(
                "W06-B local HTTP/PG fixture:100 active/1000 known refreshed in "
                        + elapsed.toMillis()
                        + "ms; no deployed SSO/game capacity claim");
    }

    private void seedGameCohort() {
        // C2 browser logins are not active polling sources. Confirmed native connections are.
        UUID gateway = UUID.randomUUID();
        assertThat(
                        jdbc.sql(
                                        """
                INSERT INTO laslog.gateway_service_principals
                (gateway_id,name,state,revision,credential_generation,digest_key_id,credential_digest,created_at,updated_at)
                VALUES (:gateway,'Reconciliation fixture','ACTIVE',0,1,'fixture',repeat('a',64),now(),now())
                """)
                                .param("gateway", gateway)
                                .update())
                .isOne();
        assertThat(
                        jdbc.sql(
                                        """
                INSERT INTO laslog.platform_principals (principal_id,issuer,subject,terminal)
                SELECT gen_random_uuid(),'https://auth.example',gen_random_uuid(),false FROM generate_series(1,1000)
                """)
                                .update())
                .isEqualTo(1000);
        assertThat(
                        jdbc.sql(
                                        """
                WITH cohort AS (
                    SELECT principal_id,subject,'Poll'||row_number() OVER (ORDER BY principal_id) AS player
                    FROM laslog.platform_principals WHERE issuer='https://auth.example' ORDER BY principal_id LIMIT 100
                ), native_rows AS (
                    INSERT INTO laslog.gateway_native_connections (gateway_id,native_handle,created_at)
                    SELECT :gateway,principal_id,now() FROM cohort RETURNING native_handle
                ), attempts AS (
                    INSERT INTO laslog.gateway_login_attempts (attempt_id,gateway_id,native_handle,operation_id,
                        fingerprint,exact_name,name_key,client_protocol,effective_protocol,uuid_source,declared_uuid,
                        state,routing_method,selected_mode,decision_reason,issued_at,expires_at)
                    SELECT c.principal_id,:gateway,n.native_handle,gen_random_uuid(),repeat('b',64),c.player,
                        lower(c.player),764,764,'CLIENT',c.subject,'REGISTERED','UUID_HINT','OFFLINE',
                        'UUID_PROFILE_MISMATCH',now(),now()+interval '5 minutes'
                    FROM cohort c JOIN native_rows n ON n.native_handle=c.principal_id RETURNING attempt_id
                ), links AS (
                    INSERT INTO laslog.minecraft_identity_links (link_id,mode,identity_uuid,principal_id,created_at,state)
                    SELECT principal_id,'OFFLINE',subject,principal_id,now(),'ACTIVE' FROM cohort RETURNING link_id
                )
                INSERT INTO laslog.gateway_game_connections (connection_id,gateway_id,native_handle,attempt_id,
                    operation_id,fingerprint,mode,effective_uuid,exact_name,confirmation_requirement,state,state_version,
                    created_at,expires_at,link_id,principal_id,confirmed_at,confirmed_sso_epoch)
                SELECT c.principal_id,:gateway,c.principal_id,a.attempt_id,gen_random_uuid(),repeat('c',64),'OFFLINE',
                    c.subject,c.player,'BIND_IDENTITY','IDENTITY_CONFIRMED',2,now(),now()+interval '10 minutes',
                    l.link_id,c.principal_id,now(),'poll-bff-epoch'
                FROM cohort c JOIN attempts a ON a.attempt_id=c.principal_id JOIN links l ON l.link_id=c.principal_id
                """)
                                .param("gateway", gateway)
                                .update())
                .isEqualTo(100);
    }

    private MockHttpSession login(UUID subject, boolean admin) throws Exception {
        var request = new MockHttpServletRequest();
        browser.login(request, new MockHttpServletResponse(), subject, "Reconciliation fixture");
        if (admin) {
            UUID id = UUID.randomUUID();
            jdbc.sql(
                            "INSERT INTO laslog.platform_principals VALUES(:id,'https://auth.example',:subject,false)")
                    .param("id", id)
                    .param("subject", subject)
                    .update();
            jdbc.sql(
                            "INSERT INTO laslog.platform_profiles(principal_id,entered_at,member) VALUES(:id,now(),true)")
                    .param("id", id)
                    .update();
            org.las.log.test.PeopleFixtures.ready(jdbc, id);
            jdbc.sql("INSERT INTO laslog.platform_administrators VALUES(:id,true,now())")
                    .param("id", id)
                    .update();
        }
        return (MockHttpSession) request.getSession(false);
    }
}
