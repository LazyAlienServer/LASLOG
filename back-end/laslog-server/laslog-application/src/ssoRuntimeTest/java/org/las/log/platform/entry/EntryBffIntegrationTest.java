package org.las.log.platform.entry;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.las.log.LasLogApplication;
import org.las.log.identity.access.*;
import org.las.log.identity.session.sdk.CustodyAuthorizedClientRepository;
import org.las.log.platform.PlatformJournal;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.sso.client.IndependentBrowserFixture;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import tools.jackson.databind.json.JsonMapper;

/** Runtime routes + real PG; fixture OIDC authentication is explicit, never a bootstrap. */
@SpringBootTest(
        classes = {
            LasLogApplication.class,
            EntryBffIntegrationTest.QueryFixture.class,
            IndependentBrowserFixture.Configuration.class,
            NotificationContextHttpIntegrationTest.Measurement.class
        },
        properties = {
            "laslog.gateway.enabled=true",
            "laslog.gateway.active-digest-key-id=gateway-fixture",
            "laslog.gateway.digest-keys.gateway-fixture=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
            "laslog.gateway.binding.enabled=true",
            "laslog.gateway.binding.active-digest-key-id=binding-fixture",
            "laslog.gateway.binding.digest-keys.binding-fixture=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
            "laslog.gateway.binding.minimum-replacement-interval=PT0.001S",
            "laslog.gateway.binding.maximum-challenges-per-connection=10",
            "laslog.gateway.login.enabled=true",
            "laslog.gateway.login.profile-base-uri=https://profile.invalid/",
            "laslog.gateway.login.profile-timeout=PT1S",
            "laslog.gateway.login.profile-validity=PT5M",
            "laslog.gateway.login.attempt-validity=PT5M",
            "laslog.gateway.login.pending-connection-validity=PT10M",
            "laslog.gateway.login.maximum-profile-concurrency=2",
            "laslog.gateway.login.maximum-open-connections=100",
            "laslog.gateway.login.maintenance-interval=PT1H",
            "laslog.gateway.login.maintenance-batch=100",
            "laslog.gateway.admission.enabled=true",
            "laslog.activity.enabled=true",
            "laslog.gateway.admission.decision-validity=PT2S",
            "laslog.gateway.admission.maximum-operations-per-connection=100",
            "laslog.gateway.execution.enabled=true",
            "laslog.gateway.execution.maximum-wait=PT0.5S",
            "laslog.gateway.execution.check-interval=PT0.01S",
            "laslog.gateway.execution.maximum-concurrent-polls=2",
            "laslog.gateway.execution.maximum-batch=10",
            "laslog.server.default-connection-address=join.example.net",
            "laslog.onboarding.enabled=true",
            "laslog.sso.enabled=true",
            "laslog.sso.public-origin=https://log.example",
            "laslog.sso.issuer=https://auth.example",
            "laslog.sso.client-id=entry-fixture",
            "laslog.sso.client-secret=fixture-only-secret",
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
            "laslog.sso.access.enabled=false", // explicit test query Bean below, production needs
            // enabled query configuration
            "laslog.sso.security-state.enabled=true",
            "laslog.sso.security-state.active-key-id=fixture",
            "laslog.sso.security-state.token-keys.fixture=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
            "laslog.sso.revocation-sync.security-epoch=entry-epoch",
            "laslog.sso.revocation-sync.client-id=entry-stream-fixture",
            "laslog.sso.revocation-sync.client-secret=entry-stream-fixture-only-secret-0000",
            "laslog.sso.backchannel.enabled=true",
            "laslog.sso.backchannel.replay-retention=PT180S",
            "laslog.sso.revocation.enabled=true",
            "laslog.sso.revocation.timeout=PT2S",
            "laslog.sso.revocation.lease=PT5S",
            "laslog.sso.revocation.max-attempts=3",
            "laslog.sso.revocation.backoff=PT2S",
            "laslog.sso.revocation.max-backoff=PT8S",
            "laslog.sso.revocation.receipt-retention=PT30S",
            "laslog.sso.revocation.failed-secret-retention=PT10S",
            "laslog.sso.revocation.cleanup-batch=10"
        })
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
class EntryBffIntegrationTest {
    @Container @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("postgres:18.4-alpine");

    static final UUID LEDGER_ID = UUID.randomUUID();

    @org.springframework.test.context.DynamicPropertySource
    static void deletionLedger(org.springframework.test.context.DynamicPropertyRegistry properties)
            throws Exception {
        if (!POSTGRES.isRunning()) POSTGRES.start();
        String base =
                "jdbc:postgresql://"
                        + POSTGRES.getHost()
                        + ":"
                        + POSTGRES.getMappedPort(5432)
                        + "/";
        try (var connection =
                java.sql.DriverManager.getConnection(
                        POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())) {
            connection.createStatement().execute("CREATE DATABASE independent_suppression");
            connection
                    .createStatement()
                    .execute(
                            "CREATE ROLE suppression_client LOGIN PASSWORD 'isolated-runtime-only'");
        }
        String sql =
                java.nio.file.Files.readString(
                                java.nio.file.Path.of("../../tools/deletion-ledger/schema.sql"))
                        .replace(":'ledger_id'", "'" + LEDGER_ID + "'")
                        .replace(":\"ledger_role\"", "\"suppression_client\"");
        try (var connection =
                java.sql.DriverManager.getConnection(
                        base + "independent_suppression",
                        POSTGRES.getUsername(),
                        POSTGRES.getPassword())) {
            connection.createStatement().execute(sql);
        }
        properties.add("laslog.server-deletion.enabled", () -> true);
        properties.add("laslog.server-deletion.ledger.id", LEDGER_ID::toString);
        properties.add("laslog.server-deletion.ledger.url", () -> base + "independent_suppression");
        properties.add("laslog.server-deletion.ledger.username", () -> "suppression_client");
        properties.add("laslog.server-deletion.ledger.password", () -> "isolated-runtime-only");
        properties.add("laslog.server-deletion.ledger.timeout-seconds", () -> 2);
    }

    @Autowired MockMvc mvc;
    @Autowired JdbcClient jdbc;
    @Autowired EntryMapper mapper;
    @Autowired CustodyAuthorizedClientRepository clients;
    @Autowired IndependentBrowserFixture browser;
    @Autowired PlatformEntryService service;
    @Autowired SsoAccessObservationService access;
    @Autowired QueryFixture query;
    @Autowired BulletinSqlTrace bulletinSql;
    @Autowired org.las.log.platform.recovery.PlatformRecoveryService recovery;
    @Autowired org.las.log.platform.recovery.infrastructure.RecoveryMapper recoveryMapper;
    @Autowired org.las.log.identity.session.SecurityStateProperties recoveryKeys;
    @Autowired org.las.log.time.TimeAuthority recoveryTime;
    @Autowired org.springframework.transaction.PlatformTransactionManager recoveryTransactions;
    org.las.log.platform.recovery.HostPlatformRecoveryService hostRecovery;
    @Autowired org.las.log.identity.session.PasswordEvidenceCustody passwords;
    @Autowired org.las.log.platform.notification.PlatformNotificationService notifications;
    @Autowired org.las.log.platform.governance.PlatformAdministratorService governance;
    @Autowired org.las.log.platform.visitor.VisitorAssignmentService visitorAssignments;

    @Autowired
    org.las.log.platform.entry.infrastructure.InvitationGrantMapper invitationGrantMapper;

    @Autowired InvitationSecrets invitationSecrets;
    @Autowired org.las.log.server.ServerManagementService servers;
    @Autowired org.las.log.server.WhitelistApplicationService applications;
    @Autowired org.las.log.server.ServerRulesAcceptanceService ruleAcceptances;
    @Autowired org.las.log.server.WhitelistReviewService reviews;
    @Autowired org.las.log.server.EntitlementGovernanceService entitlementGovernance;
    @Autowired org.las.log.server.WhitelistCooldown cooldowns;
    @Autowired org.las.log.server.BanService bans;
    @Autowired org.las.log.server.WhitelistReminderService reminders;
    @Autowired org.las.log.poll.PollMaintenance pollMaintenance;
    @Autowired org.las.log.server.ServerDeletionService deletion;
    @Autowired org.las.log.server.ServerDeletionExecutor deletionExecutor;
    @Autowired org.las.log.gateway.GatewayManagementService gateways;
    @Autowired org.las.log.gateway.binding.MinecraftBindingService minecraftBindings;
    @Autowired org.las.log.gateway.binding.MinecraftBrowserConfirmation minecraftBrowser;
    @Autowired org.las.log.gateway.login.infrastructure.GatewayLoginMapper gameMapper;
    @Autowired org.las.log.gateway.infrastructure.GatewayMapper gatewayMapper;
    @Autowired org.las.log.gateway.GatewayCredentials gatewaySecrets;
    @Autowired org.las.log.gateway.GatewayServiceIdentity gatewayIdentities;
    @Autowired org.las.log.gateway.admission.GatewayAdmissionService gatewayAdmission;
    @Autowired org.las.log.gateway.execution.GatewayExecutionService execution;
    @Autowired org.las.log.gateway.GatewayEndpointService endpointInventory;
    @Autowired org.las.log.gateway.GatewayEndpointManagement endpointManagement;
    @Autowired NotificationContextHttpIntegrationTest.Queries searchQueries;
    final JsonMapper json = JsonMapper.builder().build();

    @BeforeEach
    void reset() {
        hostRecovery =
                new org.las.log.platform.recovery.HostPlatformRecoveryService(
                        recoveryMapper,
                        mapper,
                        access,
                        recoveryKeys,
                        recoveryTime,
                        "https://auth.example",
                        recoveryTransactions);
        jdbc.sql(
                        "TRUNCATE laslog.gateway_endpoint_admission_keys,laslog.gateway_endpoints,laslog.gateway_endpoint_inventories")
                .update();
        jdbc.sql("TRUNCATE laslog.gateway_execution_subjects").update();
        jdbc.sql(
                        "TRUNCATE laslog.profile_foreground_visits,laslog.minecraft_display_defaults,"
                                + "laslog.minecraft_display_names,laslog.minecraft_binding_observations,"
                                + "laslog.minecraft_binding_activity_days")
                .update();
        // Match maintain_activity: session rows before live arrivals, including when collection is
        // off.
        jdbc.sql(
                        "TRUNCATE laslog.activity_gateway_sessions,laslog.activity_live_arrivals,laslog.gateway_endpoint_admission_keys,laslog.gateway_endpoints,laslog.gateway_endpoint_inventories,laslog.gateway_execution_ack_context,laslog.gateway_execution_commands,laslog.gateway_execution_heads,laslog.gateway_admission_decisions,laslog.gateway_admission_operation_keys,laslog.minecraft_challenge_confirmations,laslog.minecraft_binding_challenges,laslog.minecraft_identity_links,laslog.gateway_login_operations,laslog.gateway_private_purge_context,laslog.gateway_login_receipts,laslog.gateway_game_connections,laslog.gateway_native_observations,laslog.gateway_login_attempts,laslog.gateway_native_connections,laslog.gateway_server_scopes,laslog.gateway_mutation_receipts,laslog.gateway_service_principals")
                .update();
        jdbc.sql("TRUNCATE laslog.audit_export_receipts").update();
        jdbc.sql(
                        "TRUNCATE laslog.server_deletion_requests,laslog.server_deletion_changes,laslog.server_deletion_recipients,laslog.server_deletion_tombstones,laslog.server_suppression_roots,laslog.suppression_checkpoint,laslog.server_purge_context")
                .update();
        var ledgerAdmin =
                new org.springframework.jdbc.datasource.DriverManagerDataSource(
                        "jdbc:postgresql://"
                                + POSTGRES.getHost()
                                + ":"
                                + POSTGRES.getMappedPort(5432)
                                + "/independent_suppression",
                        POSTGRES.getUsername(),
                        POSTGRES.getPassword());
        try (var connection = ledgerAdmin.getConnection()) {
            connection
                    .createStatement()
                    .execute(
                            "TRUNCATE deletion_ledger.roots; UPDATE deletion_ledger.identity SET head=0");
        } catch (java.sql.SQLException unavailable) {
            throw new IllegalStateException(unavailable);
        }
        jdbc.sql("TRUNCATE laslog.server_lifecycle_changes").update();
        jdbc.sql(
                        "TRUNCATE laslog.resource_references,laslog.reference_mention_state,laslog.reference_documents,laslog.project_completion_occurrences,"
                                + "laslog.announcements,laslog.announcement_acknowledgements,laslog.announcement_draft_files,laslog.announcement_drafts,laslog.announcement_files,laslog.announcement_revision_files,laslog.announcement_revisions,laslog.polls,laslog.poll_ballot_choices,laslog.poll_ballots,laslog.poll_deidentified_audit_ballots,laslog.poll_deidentified_audit_choices,laslog.poll_deidentified_ballots,laslog.poll_deidentified_choices,laslog.poll_files,laslog.poll_options,laslog.project_task_deadline_notices,laslog.content_like_windows,laslog.content_likes,laslog.project_posts,laslog.project_activity_events,laslog.project_media_images,laslog.project_media_documents,laslog.project_presentations,laslog.work_tag_links,laslog.work_tags,laslog.project_task_assignments,laslog.project_task_checklist,laslog.project_task_dependencies,laslog.project_tasks,laslog.project_progress_stages,laslog.project_progress,laslog.work_file_uses,laslog.work_attributions,laslog.work_attribution_requests,laslog.work_files,laslog.works,laslog.minecraft_challenge_confirmations,laslog.minecraft_binding_challenges,laslog.gateway_game_connections,laslog.minecraft_identity_links,laslog.gateway_server_scopes,laslog.notification_preferences,laslog.whitelist_reminder_deliveries,laslog.whitelist_reminder_scopes,laslog.member_invitation_entitlements,laslog.member_invitation_servers,laslog.member_invitation_seals,laslog.server_appeal_receipts,laslog.server_ban_receipts,laslog.server_ban_appeals,laslog.server_bans,laslog.whitelist_renewal_outcomes,laslog.whitelist_entitlement_extensions,laslog.whitelist_cooldown_override_sources,laslog.whitelist_cooldown_overrides,"
                                + "laslog.whitelist_direct_grant_receipts,laslog.whitelist_direct_grants,laslog.whitelist_entitlement_endings,laslog.whitelist_entitlement_changes,laslog.whitelist_application_reviews,laslog.whitelist_entitlements,laslog.whitelist_submission_receipts,laslog.whitelist_applications,laslog.server_rule_acceptances,laslog.server_administrator_changes,laslog.server_administrator_assignments,laslog.server_resource_links,laslog.server_creation_receipts,laslog.server_rule_revisions,laslog.managed_servers,laslog.invitation_assignment_sources,laslog.invitation_grant_snapshots,laslog.visitor_assignment_changes,laslog.visitor_access_assignments,laslog.platform_access_changes,laslog.platform_notifications,laslog.platform_administrator_change_reasons,laslog.platform_administrator_changes,laslog.platform_host_security_audit,laslog.platform_recovery_operations,laslog.platform_host_claims,laslog.platform_notification_outbox,laslog.platform_audit_events,laslog.invitation_issue_receipts,laslog.invitation_redemptions,"
                                + "laslog.project_creation_restrictions,laslog.project_creation_restriction_events,laslog.project_visibility_events,laslog.project_deletion_requests,laslog.project_deletion_tombstones,laslog.project_suppression_roots,laslog.project_purge_context,laslog.project_retention_context,laslog.project_owner_consent_evidence,"
                                + "laslog.profile_avatars,laslog.profile_contacts,laslog.profile_handle_claims,laslog.invitation_deferred_server_consents,laslog.invitation_deferred_bundles,"
                                + "laslog.project_owner_responses,laslog.project_owner_proposals,laslog.project_role_capabilities,laslog.project_role_assignments,laslog.project_roles,laslog.project_member_invitations,laslog.project_changes,laslog.project_operations,laslog.project_operation_keys,laslog.project_trusted_deleted_subjects,laslog.project_administrator_capabilities,laslog.project_administrator_assignments,laslog.project_owners,laslog.project_memberships,laslog.projects,laslog.onboarding_invitations,laslog.platform_administrators,laslog.platform_profiles,laslog.platform_principals,"
                                + "laslog.observed_sso_access,laslog.sso_access_epoch_barrier,laslog.sso_retired_access_epochs,laslog.sso_deleted_principals,"
                                + "laslog.formal_stream_receipts,laslog.formal_stream_facts,laslog.formal_streams,laslog.independent_bcl_sid_guards,"
                                + "laslog.local_password_reauthentication,laslog.token_revocation_jobs,laslog.token_revocation_tasks,laslog.oidc_session_logout_guards,"
                                + "laslog.session_refresh_result_receipts,laslog.session_token_refresh_intents,laslog.session_authorized_clients,laslog.local_login_sessions")
                .update();
        query.reason.set(SsoAccessState.Reason.ACTIVE);
        query.failure = false;
        query.epoch = "entry-epoch";
        jdbc.sql("UPDATE laslog.platform_authority_gate SET initialized=false,revision=0").update();
        browser.initializeEmptyStream();
    }

    @Test
    void activityReadsApplyLimitsAfterAuthorizationAndPreserveScopedVisitorCounts()
            throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        recent(admin);
        var active = server(admin);
        UUID archived = UUID.randomUUID(), second = UUID.randomUUID();
        jdbc.sql(
                        "INSERT INTO laslog.managed_servers(server_id,name,state,created_at,updated_at) VALUES (:archived,'A archived','ARCHIVED',now(),now()),(:second,'Z active','ACTIVE',now(),now())")
                .param("archived", archived)
                .param("second", second)
                .update();
        var member = login();
        fixtureMember(member);
        var visitor = login();
        var visitorId = fixtureMember(visitor);
        jdbc.sql("UPDATE laslog.platform_profiles SET member=false WHERE principal_id=:id")
                .param("id", visitorId)
                .update();
        qualify(admin, visitorId, active);

        String path = "/api/v1/minecraft/activity/overview";
        mvc.perform(get(path).session(member.session).param("limit", "1"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.data.overall.status").value("NOT_CONFIGURED"))
                .andExpect(jsonPath("$.data.servers.length()").value(1))
                .andExpect(jsonPath("$.data.servers[0].serverId").value(active.toString()));
        mvc.perform(get(path).session(member.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.servers.length()").value(2));
        mvc.perform(get(path).session(visitor.session).param("limit", "100"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.overall").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.data.servers.length()").value(1))
                .andExpect(jsonPath("$.data.servers[0].serverId").value(active.toString()))
                .andExpect(
                        jsonPath("$.data.servers[0].population.roleCount")
                                .value(org.hamcrest.Matchers.nullValue()));
        for (String invalid : List.of("", "0", "01", "101", "1.2")) {
            mvc.perform(get(path).session(member.session).param("limit", invalid))
                    .andExpect(status().isBadRequest());
        }
        mvc.perform(get(path).session(member.session).param("limit", "1", "2"))
                .andExpect(status().isBadRequest());
        mvc.perform(get(path).session(member.session).param("serverId", active.toString()))
                .andExpect(status().isBadRequest());
    }

    @Test
    void activityRosterAndParticipationRecheckMemberAndArchivedScopeAndRejectInvalidSelectors()
            throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        recent(admin);
        var active = server(admin);
        var archived = UUID.randomUUID();
        jdbc.sql(
                        "INSERT INTO laslog.managed_servers(server_id,name,state,created_at,updated_at) VALUES (:id,'Archived activity','ARCHIVED',now(),now())")
                .param("id", archived)
                .update();
        var member = login();
        fixtureMember(member);
        var visitor = login();
        var visitorId = fixtureMember(visitor);
        jdbc.sql("UPDATE laslog.platform_profiles SET member=false WHERE principal_id=:id")
                .param("id", visitorId)
                .update();
        qualify(admin, visitorId, active);

        String online = "/api/v1/minecraft/activity/online";
        String participation = "/api/v1/minecraft/activity/participation";
        for (String path : List.of(online, participation)) {
            mvc.perform(get(path)).andExpect(status().isUnauthorized());
            mvc.perform(get(path).session(visitor.session)).andExpect(status().isForbidden());
            mvc.perform(get(path).session(visitor.session).param("serverId", active.toString()))
                    .andExpect(status().isForbidden());
            mvc.perform(get(path).session(member.session).param("serverId", archived.toString()))
                    .andExpect(status().isNotFound());
            mvc.perform(get(path).session(admin.session).param("serverId", archived.toString()))
                    .andExpect(status().isOk())
                    .andExpect(header().string("Cache-Control", "no-store"));
            mvc.perform(get(path).session(member.session).param("serverId", "1-1-1-1-1"))
                    .andExpect(status().isBadRequest());
            mvc.perform(
                            get(path)
                                    .session(member.session)
                                    .param("serverId", active.toString(), active.toString()))
                    .andExpect(status().isBadRequest());
        }
        mvc.perform(get(online).session(member.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("NOT_CONFIGURED"))
                .andExpect(jsonPath("$.data.items.length()").value(0))
                .andExpect(jsonPath("$.data.nextCursor").value(org.hamcrest.Matchers.nullValue()));
        mvc.perform(get(online).session(member.session).param("cursor", "wrong-scope-or-malformed"))
                .andExpect(status().isBadRequest());
        mvc.perform(get(participation).session(member.session).param("cursor", "unexpected"))
                .andExpect(status().isBadRequest());
        mvc.perform(get(participation).session(member.session).param("serverId", active.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.today").value(0))
                .andExpect(jsonPath("$.data.week").value(0))
                .andExpect(jsonPath("$.data.month").value(0))
                .andExpect(jsonPath("$.data.participants").value(0))
                .andExpect(jsonPath("$.data.seconds").value(0));
    }

    @Test
    void observedRosterPreservesCharactersAndOnlyDisclosesCurrentProfileLabels() throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        recent(admin);
        var server = server(admin);
        var member = login();
        var principal = fixtureMember(member);
        entitlementGovernance.grant(
                actor(admin),
                server,
                principal,
                null,
                "test",
                true,
                "\"v0\"",
                "activity-source",
                "grant");
        observeActivityCharacter(admin, member, server, "FirstRole");
        observeActivityCharacter(admin, member, server, "SecondRole");
        jdbc.sql(
                        "UPDATE laslog.platform_profiles SET display_name='Current name',profile_updated_at=clock_timestamp() WHERE principal_id=:id")
                .param("id", principal)
                .update();

        var viewer = login();
        fixtureMember(viewer);
        String online = "/api/v1/minecraft/activity/online";
        mvc.perform(get("/api/v1/minecraft/activity/overview").session(viewer.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.overall.status").value("COMPLETE"))
                .andExpect(jsonPath("$.data.overall.count").value(1))
                .andExpect(jsonPath("$.data.overall.roleCount").value(2));
        mvc.perform(get(online).session(viewer.session).param("serverId", server.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(2))
                .andExpect(
                        jsonPath("$.data.items[*].gameName")
                                .value(
                                        org.hamcrest.Matchers.containsInAnyOrder(
                                                "FirstRole", "SecondRole")))
                .andExpect(jsonPath("$.data.items[0].displayName").value("Current name"))
                .andExpect(jsonPath("$.data.items[0].profileId").value(principal.toString()))
                .andExpect(jsonPath("$.data.items[1].profileId").value(principal.toString()))
                .andExpect(jsonPath("$.data.items[0].relationship").value("MEMBER"))
                .andExpect(jsonPath("$.data.items[0].hasAvatar").value(false))
                .andExpect(jsonPath("$.data.items[0].minecraftId").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.data.items[0].connectionId").doesNotHaveJsonPath());

        jdbc.sql(
                        """
                        INSERT INTO laslog.activity_playtime_daily(principal_id,stat_day,scope,server_id,duration_us)
                        VALUES (:principal,(now() AT TIME ZONE 'Asia/Shanghai')::date,1,:server,2000000)
                        """)
                .param("principal", principal)
                .param("server", server)
                .update();
        mvc.perform(
                        get("/api/v1/minecraft/playtime/leaderboard")
                                .session(viewer.session)
                                .param("serverId", server.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].rank").value(1))
                .andExpect(jsonPath("$.data.items[0].seconds").value(2))
                .andExpect(jsonPath("$.data.items[0].displayName").value("Current name"));

        // Disclosure may not wait for another transaction's profile edit or expose stale labels.
        try (var connection =
                java.sql.DriverManager.getConnection(
                        POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())) {
            connection.setAutoCommit(false);
            try (var lock =
                    connection.prepareStatement(
                            "SELECT principal_id FROM laslog.platform_profiles WHERE principal_id=? FOR UPDATE")) {
                lock.setObject(1, principal);
                try (var locked = lock.executeQuery()) {
                    assertThat(locked.next()).isTrue();
                }
                mvc.perform(get(online).session(viewer.session))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.data.items.length()").value(2))
                        .andExpect(
                                jsonPath("$.data.items[0].gameName")
                                        .value(org.hamcrest.Matchers.nullValue()))
                        .andExpect(
                                jsonPath("$.data.items[0].displayName")
                                        .value(org.hamcrest.Matchers.nullValue()))
                        .andExpect(
                                jsonPath("$.data.items[0].profileId")
                                        .value(org.hamcrest.Matchers.nullValue()))
                        .andExpect(
                                jsonPath("$.data.items[0].relationship")
                                        .value(org.hamcrest.Matchers.nullValue()))
                        .andExpect(jsonPath("$.data.items[0].hasAvatar").value(false));
            } finally {
                connection.rollback();
            }
        }
    }

    private void observeActivityCharacter(Login admin, Login owner, UUID server, String name)
            throws Exception {
        var game = minecraftConnection(name);
        recent(owner);
        minecraftBrowser.confirm(actor(owner), game.token(), true, "confirm");
        var gateway = gatewayIdentities.authenticate(game.credential());
        endpointInventory.synchronize(
                gateway,
                "0",
                List.of(
                        new org.las.log.gateway.GatewayEndpointService.Discovered(
                                "game", "127.0.0.1", 25566)));
        endpointManagement.bind(
                actor(admin),
                gateway.gatewayId(),
                "game",
                server,
                "\"v0\"",
                true,
                "fixture bind",
                "bind");
        gateway = gatewayIdentities.authenticate(game.credential());
        var transfer = UUID.randomUUID();
        assertThat(
                        gatewayAdmission
                                .evaluate(
                                        gateway,
                                        game.connection(),
                                        new org.las.log.gateway.admission.GatewayAdmissionService
                                                .Request(transfer, 1, null, "game", 1L))
                                .decision())
                .isEqualTo("ALLOW");
        String activity = "/api/v1/gateway/activity/";
        var leaseResponse =
                mvc.perform(
                                post(activity + "session")
                                        .secure(true)
                                        .header("Authorization", "Bearer " + game.credential())
                                        .contentType("application/json")
                                        .content("{}"))
                        .andExpect(status().isOk())
                        .andReturn();
        var lease = json.readTree(leaseResponse.getResponse().getContentAsString()).get("data");
        mvc.perform(
                        post(activity + "heartbeat")
                                .secure(true)
                                .header("Authorization", "Bearer " + game.credential())
                                .contentType("application/json")
                                .content(
                                        json.writeValueAsString(
                                                java.util.Map.of(
                                                        "generation",
                                                                lease.get("generation")
                                                                        .stringValue(),
                                                        "freshnessToken",
                                                                lease.get("freshnessToken")
                                                                        .stringValue(),
                                                        "sequence", "1",
                                                        "active",
                                                                List.of(
                                                                        java.util.Map.of(
                                                                                "connectionId",
                                                                                game.connection(),
                                                                                "serverId",
                                                                                server,
                                                                                "transferId",
                                                                                transfer,
                                                                                "arrivalSequence",
                                                                                "1"))))))
                .andExpect(status().isOk());
    }

    @Test
    void projectPublicAudienceNeverInheritsRosterAndStableGovernanceOmitsRequestId()
            throws Exception {
        var owner = login();
        UUID ownerId = fixtureMember(owner);
        var reader = login();
        fixtureMember(reader);
        UUID project = UUID.randomUUID();
        jdbc.sql(
                        "INSERT INTO laslog.projects(project_id,name,created_at,updated_at) VALUES(:p,'BFF readable project',now(),now())")
                .param("p", project)
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.project_memberships(membership_id,project_id,principal_id,joined_at) VALUES(:m,:p,:u,now())")
                .param("m", UUID.randomUUID())
                .param("p", project)
                .param("u", ownerId)
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.project_owners(project_id,principal_id,established_at) VALUES(:p,:u,now())")
                .param("p", project)
                .param("u", ownerId)
                .update();
        String base = "/api/v1/projects/" + project;
        mvc.perform(get("/api/v1/projects").session(reader.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].projectId").value(project.toString()));
        mvc.perform(get(base + "/members").session(reader.session))
                .andExpect(status().isNotFound());
        mvc.perform(get(base + "/governance").session(reader.session))
                .andExpect(status().isNotFound());
        mvc.perform(get(base + "/authority").session(reader.session))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist("ETag"))
                .andExpect(jsonPath("$.data.memberManage").value(false));
        mvc.perform(get(base + "/governance").session(owner.session))
                .andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"v0\""))
                .andExpect(header().exists("X-Request-Id"))
                .andExpect(jsonPath("$.requestId").doesNotExist())
                .andExpect(jsonPath("$.data.ownerSetVersion").value("0"));
        mvc.perform(get(base + "/members").session(owner.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].principalId").value(ownerId.toString()));
        jdbc.sql(
                        "UPDATE laslog.projects SET visibility='PROJECT_PRIVATE',management_version=management_version+1 WHERE project_id=:p")
                .param("p", project)
                .update();
        mvc.perform(get(base + "/authority").session(reader.session))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/projects").session(reader.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(0));
    }

    @Test
    void onboardingRoutesRequireRealBffBindingAndCallbackDoesNotCreateProfile() throws Exception {
        String markerHeader = "X-Laslog-Login-Context";
        mvc.perform(get("/api/auth/session"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.authenticated").value(false))
                .andExpect(header().doesNotExist(markerHeader));
        mvc.perform(get("/api/auth/csrf").header(markerHeader, UUID.randomUUID().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.parameterName").value("_csrf"))
                .andExpect(header().doesNotExist(markerHeader));
        mvc.perform(get("/api/v1/entry-state"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().doesNotExist(markerHeader));
        var login = login();
        String marker =
                mvc.perform(get("/api/auth/session").session(login.session))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getHeader(markerHeader);
        assertThat(marker).isNotBlank();
        mvc.perform(get("/api/auth/csrf").session(login.session).header(markerHeader, marker))
                .andExpect(status().isOk())
                .andExpect(header().string(markerHeader, marker));
        mvc.perform(get("/api/auth/csrf").session(login.session))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist(markerHeader));
        mvc.perform(
                        get("/api/auth/csrf")
                                .session(login.session)
                                .header(markerHeader, UUID.randomUUID().toString()))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist(markerHeader));
        mvc.perform(
                        get("/api/auth/csrf")
                                .session(login.session)
                                .header(markerHeader, marker, marker))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist(markerHeader));
        mvc.perform(
                        get("/api/auth/csrf")
                                .session(login.session)
                                .header(markerHeader, marker)
                                .header("Origin", "https://evil.example"))
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist(markerHeader));
        mvc.perform(get("/api/v1/entry-state").session(login.session))
                .andExpect(status().isOk())
                .andExpect(header().string(markerHeader, marker))
                .andExpect(jsonPath("$.data.relationship").value("UNENTERED"))
                .andExpect(jsonPath("$.data.initialization.state").value("NOT_APPLICABLE"))
                .andExpect(jsonPath("$.data.initialization.missing").isEmpty())
                .andExpect(header().string("Cache-Control", "no-store"));
        assertThat(
                        jdbc.sql("SELECT count(*) FROM laslog.platform_profiles")
                                .query(Long.class)
                                .single())
                .isZero();
        assertThat(
                        jdbc.sql("SELECT service_access_epoch FROM laslog.local_login_sessions")
                                .query(String.class)
                                .single())
                .isEqualTo("entry-epoch");
        mvc.perform(get("/api/v1/members").session(login.session))
                .andExpect(status().isForbidden());
    }

    @Test
    void runtimeIssuanceInspectConfirmationAndRedemptionUseStrictBusinessEnvelope()
            throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        var issued =
                mvc.perform(
                                post("/api/v1/admin/invitations")
                                        .session(admin.session)
                                        .header("Origin", "https://log.example")
                                        .header("X-CSRF-TOKEN", proof(admin.session))
                                        .header("Idempotency-Key", "issue-once-key")
                                        .contentType("application/json")
                                        .content("{\"kind\":\"MEMBER_INVITATION\"}"))
                        .andExpect(status().isOk())
                        .andReturn();
        String token =
                json.readTree(issued.getResponse().getContentAsString())
                        .get("data")
                        .get("token")
                        .stringValue();
        var user = login();
        String body = "{\"token\":\"" + token + "\"}";
        mvc.perform(
                        post("/api/v1/invitations/inspect")
                                .session(user.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(user.session))
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.kind").value("MEMBER_INVITATION"));
        mvc.perform(
                        post("/api/v1/invitations/redeem")
                                .session(user.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(user.session))
                                .contentType("application/json")
                                .content("{\"token\":\"" + token + "\",\"confirmed\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.relationship").value("MEMBER"));
        mvc.perform(get("/api/v1/entry-state").session(user.session))
                .andExpect(jsonPath("$.data.administrator").value(false));
        var repeated =
                mvc.perform(
                                post("/api/v1/admin/invitations")
                                        .session(admin.session)
                                        .header("Origin", "https://log.example")
                                        .header("X-CSRF-TOKEN", proof(admin.session))
                                        .header("Idempotency-Key", "issue-once-key")
                                        .contentType("application/json")
                                        .content("{\"kind\":\"MEMBER_INVITATION\"}"))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.data.repeated").value(true))
                        .andReturn();
        assertThat(
                        json.readTree(repeated.getResponse().getContentAsString())
                                .get("data")
                                .get("token")
                                .isNull())
                .isTrue();
    }

    @Test
    void invitationCommandsRejectCsrfForeignOriginUnknownFieldsAndRoleClaims() throws Exception {
        var login = login();
        mvc.perform(
                        post("/api/v1/invitations/redeem")
                                .session(login.session)
                                .header("Origin", "https://log.example")
                                .contentType("application/json")
                                .content("{}"))
                .andExpect(status().isForbidden());
        mvc.perform(
                        post("/api/v1/invitations/redeem")
                                .session(login.session)
                                .header("Origin", "https://evil.example")
                                .header("X-CSRF-TOKEN", proof(login.session))
                                .contentType("application/json")
                                .content("{}"))
                .andExpect(status().isForbidden());
        mvc.perform(
                        post("/api/v1/admin/invitations")
                                .session(login.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(login.session))
                                .header("Idempotency-Key", "role-claim-key")
                                .contentType("application/json")
                                .content("{\"kind\":\"BASIC_VISITOR\",\"administrator\":true}"))
                .andExpect(status().isBadRequest());
        mvc.perform(
                        post("/api/v1/admin/invitations")
                                .session(login.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(login.session))
                                .header("Idempotency-Key", "unentered-key")
                                .contentType("application/json")
                                .content("{\"kind\":\"BASIC_VISITOR\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void verifiedSsoDenialEndsLocalLoginButQueryFailureDoesNotInventDenial() throws Exception {
        var login = login();
        query.reason.set(SsoAccessState.Reason.ACCOUNT_FROZEN);
        jdbc.sql(
                        "UPDATE laslog.observed_sso_access SET query_started_at=query_started_at-interval '61 seconds',valid_until=valid_until-interval '61 seconds'")
                .update();
        mvc.perform(get("/api/auth/recent-password").session(login.session))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("SSO_ACCESS_DENIED"));
        assertThat(login.session.isInvalid()).isTrue();
        query.reason.set(SsoAccessState.Reason.ACTIVE);
        var next = login();
        query.failure = true;
        jdbc.sql(
                        "UPDATE laslog.observed_sso_access SET query_started_at=query_started_at-interval '61 seconds',valid_until=valid_until-interval '61 seconds'")
                .update();
        mvc.perform(get("/api/auth/recent-password").session(next.session))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error.code").value("SSO_STATE_UNAVAILABLE"));
        assertThat(next.session.isInvalid()).isFalse();
    }

    @Test
    void oldLoginCannotAdoptDifferentEpochAfterRecovery() throws Exception {
        var login = login();
        UUID subject = UUID.fromString(login.auth.getName());
        query.epoch = "new-epoch";
        assertThatThrownBy(() -> access.refresh(subject))
                .isInstanceOf(SsoStateUnavailableException.class);
        var generation =
                jdbc.sql(
                                "SELECT generation FROM laslog.sso_access_epoch_barrier WHERE issuer='https://auth.example' AND blocked")
                        .query(UUID.class)
                        .single();
        assertThat(access.reconcileEpoch(subject, generation, "new-epoch").state().stateEpoch())
                .isEqualTo("new-epoch");
        mvc.perform(get("/api/v1/entry-state").session(login.session))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("SESSION_EXPIRED"));
        assertThat(login.session.isInvalid()).isTrue();
    }

    @Test
    void localSessionAndLogoutRemainAvailableDuringQualificationOutage() throws Exception {
        var login = login();
        query.failure = true;
        jdbc.sql(
                        "UPDATE laslog.observed_sso_access SET query_started_at=query_started_at-interval '61 seconds',valid_until=valid_until-interval '61 seconds'")
                .update();
        mvc.perform(get("/api/auth/session").session(login.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.authenticated").value(true));
        mvc.perform(get("/api/auth/recent-password").session(login.session))
                .andExpect(status().isServiceUnavailable());
        assertThat(login.session.isInvalid()).isFalse();
        mvc.perform(
                        post("/api/auth/logout")
                                .session(login.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(login.session)))
                .andExpect(status().isSeeOther());
        assertThat(login.session.isInvalid()).isTrue();
    }

    @Test
    void hostClaimRoutesRequirePasswordExplicitConfirmationAndHostEvidenceBeforeAdmin()
            throws Exception {
        var user = login();
        var issued = hostRecovery.issue("BOOTSTRAP", "fixture-host");
        String body = "{\"token\":\"" + issued.token() + "\",\"confirmed\":true}";
        mvc.perform(
                        post("/api/v1/host-claims/bind")
                                .session(user.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(user.session))
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("RECENT_AUTHENTICATION_REQUIRED"));
        var handle = clients.currentLogin(user.auth, user.request);
        var attempt = passwords.begin(handle, "/workspace");
        passwords.bind(handle, attempt.id(), "fixture-state");
        passwords.complete(
                handle,
                attempt.id(),
                "fixture-state",
                "https://auth.example",
                UUID.fromString(user.auth.getName()),
                handle.independent().sid(),
                Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS));
        mvc.perform(
                        post("/api/v1/host-claims/bind")
                                .session(user.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(user.session))
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.state").value("BOUND"))
                .andExpect(header().string("Cache-Control", "no-store"));
        mvc.perform(
                        post("/api/v1/host-claims/" + issued.claimId() + "/activate")
                                .session(user.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(user.session))
                                .contentType("application/json")
                                .content("{\"confirmed\":true}"))
                .andExpect(status().isConflict());
        hostRecovery.confirmHost(
                issued.claimId(),
                "https://auth.example",
                UUID.fromString(user.auth.getName()),
                "fixture-host",
                evidence -> "fixture-os-receipt");
        mvc.perform(
                        post("/api/v1/host-claims/" + issued.claimId() + "/activate")
                                .session(user.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(user.session))
                                .contentType("application/json")
                                .content("{\"confirmed\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.state").value("CLOSED"));
        mvc.perform(get("/api/v1/entry-state").session(user.session))
                .andExpect(jsonPath("$.data.administrator").value(true));
    }

    @Test
    void hostIssuanceConfirmationAndRecoveryBusinessAccessHaveNoWebPermit() throws Exception {
        var user = login();
        mvc.perform(
                        post("/api/v1/host-claims/issue")
                                .session(user.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(user.session)))
                .andExpect(status().isForbidden());
        mvc.perform(
                        post("/api/v1/host-claims/" + UUID.randomUUID() + "/confirm")
                                .session(user.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(user.session)))
                .andExpect(status().isForbidden());
        mvc.perform(
                        post("/api/v1/host-claims/bind")
                                .session(user.session)
                                .header("Origin", "https://log.example")
                                .contentType("application/json")
                                .content("{}"))
                .andExpect(status().isForbidden());
        mvc.perform(
                        post("/api/v1/host-claims/bind")
                                .session(user.session)
                                .header("Origin", "https://evil.example")
                                .header("X-CSRF-TOKEN", proof(user.session))
                                .contentType("application/json")
                                .content("{}"))
                .andExpect(status().isForbidden());
        mvc.perform(
                        post("/api/v1/host-claims/bind")
                                .session(user.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(user.session))
                                .contentType("application/json")
                                .content("{\"confirmed\":true,\"administrator\":true}"))
                .andExpect(status().isBadRequest());
        mvc.perform(
                        get("/api/v1/recovery/" + UUID.randomUUID() + "/administrators")
                                .session(user.session))
                .andExpect(status().isForbidden());
    }

    @Test
    void recoveryRouteDenialEndsBrowserRatherThanLeavingBoundIdentityUsable() throws Exception {
        var user = login();
        var issued = hostRecovery.issue("BOOTSTRAP", "fixture-host");
        var handle = clients.currentLogin(user.auth, user.request);
        var attempt = passwords.begin(handle, "/workspace");
        passwords.bind(handle, attempt.id(), "fixture-state");
        passwords.complete(
                handle,
                attempt.id(),
                "fixture-state",
                "https://auth.example",
                UUID.fromString(user.auth.getName()),
                handle.independent().sid(),
                Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS));
        recovery.bind(
                new EntryActor(
                        "https://auth.example", UUID.fromString(user.auth.getName()), handle),
                issued.token());
        query.reason.set(SsoAccessState.Reason.ACCOUNT_FROZEN);
        jdbc.sql(
                        "UPDATE laslog.observed_sso_access SET query_started_at=query_started_at-interval '61 seconds',valid_until=valid_until-interval '61 seconds'")
                .update();
        mvc.perform(get("/api/v1/host-claims/" + issued.claimId()).session(user.session))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("SSO_ACCESS_DENIED"));
        assertThat(user.session.isInvalid()).isTrue();
    }

    @Test
    void ordinaryAdministratorRoutesRequirePasswordConfirmationAndExpectedRevision()
            throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        var target = login();
        UUID id = fixtureMember(target);
        mvc.perform(get("/api/v1/admin/administrators").session(target.session))
                .andExpect(status().isForbidden());
        var detail =
                mvc.perform(
                                get("/api/v1/admin/administrators/targets/" + id)
                                        .session(admin.session))
                        .andExpect(status().isOk())
                        .andExpect(header().string("Cache-Control", "no-store"))
                        .andReturn();
        String revision =
                json.readTree(detail.getResponse().getContentAsString())
                        .get("data")
                        .get("revision")
                        .stringValue();
        String body =
                "{\"active\":true,\"reason\":\"independent admin\",\"confirmed\":true,\"expectedRevision\":\""
                        + revision
                        + "\"}";
        mvc.perform(
                        post("/api/v1/admin/administrators/" + id + "/assignment")
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("RECENT_AUTHENTICATION_REQUIRED"));
        var handle = clients.currentLogin(admin.auth, admin.request);
        var attempt = passwords.begin(handle, "/workspace");
        passwords.bind(handle, attempt.id(), "fixture-state");
        passwords.complete(
                handle,
                attempt.id(),
                "fixture-state",
                "https://auth.example",
                UUID.fromString(admin.auth.getName()),
                handle.independent().sid(),
                Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS));
        mvc.perform(
                        post("/api/v1/admin/administrators/" + id + "/assignment")
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.changed").value(true));
        mvc.perform(
                        post("/api/v1/admin/administrators/" + id + "/assignment")
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isPreconditionFailed())
                .andExpect(jsonPath("$.error.code").value("VERSION_CONFLICT"));
        mvc.perform(get("/api/v1/entry-state").session(target.session))
                .andExpect(jsonPath("$.data.administrator").value(true));
    }

    @Test
    void administratorMutationRejectsOriginCsrfUnknownOrMissingActionFields() throws Exception {
        var user = login();
        fixtureAdmin(user);
        String path = "/api/v1/admin/administrators/" + UUID.randomUUID() + "/assignment";
        mvc.perform(
                        post(path)
                                .session(user.session)
                                .header("Origin", "https://log.example")
                                .contentType("application/json")
                                .content("{}"))
                .andExpect(status().isForbidden());
        mvc.perform(
                        post(path)
                                .session(user.session)
                                .header("Origin", "https://evil.example")
                                .header("X-CSRF-TOKEN", proof(user.session))
                                .contentType("application/json")
                                .content("{}"))
                .andExpect(status().isForbidden());
        for (String body :
                new String[] {
                    "{\"confirmed\":true,\"reason\":\"missing action\",\"expectedRevision\":\"0\"}",
                    "{\"confirmed\":true,\"active\":false,\"administrator\":true}"
                })
            mvc.perform(
                            post(path)
                                    .session(user.session)
                                    .header("Origin", "https://log.example")
                                    .header("X-CSRF-TOKEN", proof(user.session))
                                    .contentType("application/json")
                                    .content(body))
                    .andExpect(status().isBadRequest());
    }

    @Test
    void ordinaryAuditExportReturnsCsvOnlyAfterRequiredEvidenceAndKeepsStatusAggregate()
            throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        recent(admin);
        UUID event = UUID.randomUUID();
        Instant now = Instant.now();
        mapper.audit(
                new PlatformJournal.Audit(
                        event,
                        "https://auth.example",
                        UUID.fromString(admin.auth.getName()),
                        "RETENTION_FIXTURE",
                        null,
                        "SUCCEEDED",
                        "private reason never exported",
                        null,
                        null,
                        "fixture",
                        now.minusSeconds(60),
                        now.plusSeconds(3600)));
        var result =
                mvc.perform(
                                post("/api/v1/admin/audit/export")
                                        .session(admin.session)
                                        .header("Origin", "https://log.example")
                                        .header("X-CSRF-TOKEN", proof(admin.session))
                                        .contentType("application/json")
                                        .content(exportBody(now)))
                        .andExpect(status().isOk())
                        .andExpect(
                                header().string(
                                                "Content-Type",
                                                org.hamcrest.Matchers.startsWith("text/csv")))
                        .andExpect(header().string("Cache-Control", "no-store"))
                        .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                        .andExpect(header().exists("X-Export-Id"))
                        .andExpect(
                                header().string(
                                                "Content-Disposition",
                                                "attachment; filename=\"laslog-audit.csv\""))
                        .andReturn();
        String csv = result.getResponse().getContentAsString();
        assertThat(csv)
                .startsWith(org.las.log.platform.retention.AuditExportService.HEADER)
                .contains(event.toString())
                .doesNotContain(
                        "private reason never exported",
                        "fixture-access",
                        "ciphertext",
                        "requestId");
        assertThat(
                        jdbc.sql("SELECT row_count FROM laslog.audit_export_receipts")
                                .query(Integer.class)
                                .single())
                .isOne();
        var status =
                mvc.perform(get("/api/v1/admin/retention/status").session(admin.session))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.data.policyVersion").value("w07-p1"))
                        .andExpect(jsonPath("$.data.notificationDays").value(90))
                        .andExpect(jsonPath("$.data.business.endedYears").value(2))
                        .andExpect(jsonPath("$.data.business.completedAt").isString())
                        .andExpect(jsonPath("$.data.sharedCompletedAt").isString())
                        .andReturn();
        assertThat(status.getResponse().getContentAsString())
                .doesNotContain("actorSubject", "ciphertext", "private reason");
    }

    @Test
    void auditExportRejectsMissingProofForeignOriginCoercionUnknownFieldsAndNonadministrators()
            throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        recent(admin);
        String body = exportBody(Instant.now()), path = "/api/v1/admin/audit/export";
        mvc.perform(
                        post(path)
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isForbidden());
        mvc.perform(
                        post(path)
                                .session(admin.session)
                                .header("Origin", "https://evil.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isForbidden());
        for (String invalid :
                List.of(
                        body.replace("\"confirmed\":true", "\"confirmed\":\"true\""),
                        body.replace("\"reason\":\"review ordinary metadata\"", "\"reason\":7"),
                        body.replace(
                                "\"confirmed\":true", "\"confirmed\":true,\"includeTokens\":true"),
                        body.replace("Z\"", "+08:00\"")))
            mvc.perform(
                            post(path)
                                    .session(admin.session)
                                    .header("Origin", "https://log.example")
                                    .header("X-CSRF-TOKEN", proof(admin.session))
                                    .contentType("application/json")
                                    .content(invalid))
                    .andExpect(status().isBadRequest())
                    .andExpect(header().doesNotExist("X-Export-Id"));
        var member = login();
        fixtureMember(member);
        recent(member);
        mvc.perform(get("/api/v1/admin/retention/status").session(member.session))
                .andExpect(status().isForbidden());
        mvc.perform(
                        post(path)
                                .session(member.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(member.session))
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist("Content-Disposition"));
    }

    @Test
    void auditExportRequiresPasswordAndNeverExportsLogicallyExpiredRowsBeforeWorker()
            throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        Instant now = Instant.now();
        UUID expired = UUID.randomUUID();
        mapper.audit(
                new PlatformJournal.Audit(
                        expired,
                        "https://auth.example",
                        UUID.fromString(admin.auth.getName()),
                        "RETENTION_FIXTURE",
                        null,
                        "SUCCEEDED",
                        "expired",
                        null,
                        null,
                        "fixture",
                        now.minusSeconds(60),
                        now.minusSeconds(1)));
        String body = exportBody(now);
        mvc.perform(
                        post("/api/v1/admin/audit/export")
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("RECENT_AUTHENTICATION_REQUIRED"));
        recent(admin);
        var result =
                mvc.perform(
                                post("/api/v1/admin/audit/export")
                                        .session(admin.session)
                                        .header("Origin", "https://log.example")
                                        .header("X-CSRF-TOKEN", proof(admin.session))
                                        .contentType("application/json")
                                        .content(body))
                        .andExpect(status().isOk())
                        .andReturn();
        assertThat(result.getResponse().getContentAsString())
                .isEqualTo(org.las.log.platform.retention.AuditExportService.HEADER);
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM laslog.platform_audit_events WHERE event_id=:id")
                                .param("id", expired)
                                .query(Long.class)
                                .single())
                .isOne();
        assertThat(
                        jdbc.sql("SELECT row_count FROM laslog.audit_export_receipts")
                                .query(Integer.class)
                                .single())
                .isZero();
    }

    private String exportBody(Instant time) {
        return "{\"fromAt\":\""
                + time.minusSeconds(3600).truncatedTo(java.time.temporal.ChronoUnit.MICROS)
                + "\",\"untilAt\":\""
                + time.minusSeconds(1).truncatedTo(java.time.temporal.ChronoUnit.MICROS)
                + "\",\"action\":\"RETENTION_FIXTURE\",\"reason\":\"review ordinary metadata\",\"confirmed\":true}";
    }

    @Test
    void businessTextExpiredApplicationChangesStrongRepresentationBeforePhysicalWorker()
            throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        recent(admin);
        var member = login();
        UUID principal = fixtureMember(member),
                server = applicationServer(admin, member),
                app = UUID.randomUUID();
        jdbc.sql(
                        "INSERT INTO laslog.whitelist_applications(application_id,principal_id,server_id,acceptance_id,rules_id,rules_version,statement,source,submitted_at,state,revision,ended_at,end_reason) SELECT :app,principal_id,server_id,acceptance_id,rules_id,rules_version,'private old statement','MEMBER_SELF',now()-interval '3 years 1 day','WITHDRAWN',1,now()-interval '3 years','VOLUNTARY_WITHDRAWAL' FROM laslog.server_rule_acceptances WHERE principal_id=:principal AND server_id=:server")
                .param("app", app)
                .param("principal", principal)
                .param("server", server)
                .update();
        String path = "/api/v1/servers/" + server + "/applications/" + app;
        var response =
                mvc.perform(get(path).session(member.session).header("If-None-Match", "\"v1\""))
                        .andExpect(status().isOk())
                        .andExpect(header().string("ETag", "\"v1-text1\""))
                        .andExpect(jsonPath("$.statement").doesNotExist())
                        .andExpect(jsonPath("$.revision").value("1"))
                        .andExpect(jsonPath("$.expiredTextFields[0]").value("statement"))
                        .andReturn();
        assertThat(response.getResponse().getContentAsString())
                .doesNotContain("private old statement", "requestId");
        assertThat(
                        jdbc.sql("SELECT statement_erased FROM laslog.whitelist_applications")
                                .query(Boolean.class)
                                .single())
                .isFalse();
        mvc.perform(get(path).session(member.session).header("If-None-Match", "\"v1-text1\""))
                .andExpect(status().isNotModified());
        mvc.perform(
                        post(path + "/withdraw")
                                .session(member.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(member.session))
                                .header("If-Match", "\"v1\"")
                                .contentType("application/json")
                                .content("{\"confirmed\":true}"))
                .andExpect(status().isPreconditionFailed());
        mvc.perform(
                        post(path + "/withdraw")
                                .session(member.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(member.session))
                                .header("If-Match", "\"v1-text1\"")
                                .contentType("application/json")
                                .content("{\"confirmed\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.statement").doesNotExist());
        mvc.perform(get(path + "/review-preview").session(admin.session))
                .andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"v1-text1\""))
                .andExpect(jsonPath("$.application.statement").doesNotExist());
        var other = login();
        fixtureMember(other);
        mvc.perform(get(path).session(other.session)).andExpect(status().isNotFound());
    }

    @Test
    void businessTextExpiredDirectGrantAndAppealKeepFactAndActorMetadataOnly() throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        recent(admin);
        UUID server = server(admin);
        var member = login();
        UUID principal = fixtureMember(member),
                creator =
                        mapper.findPrincipal(
                                        "https://auth.example",
                                        UUID.fromString(admin.auth.getName()))
                                .id(),
                source = UUID.randomUUID(),
                ban = UUID.randomUUID(),
                appeal = UUID.randomUUID();
        jdbc.sql(
                        "WITH e AS(INSERT INTO laslog.whitelist_entitlements(entitlement_id,principal_id,server_id,source,eligibility,created_at,expires_at,state,revision,ended_at) VALUES(:id,:principal,:server,'DIRECT_GRANT','MEMBER',now()-interval '4 years',now()-interval '3 years','EXPIRED',1,now()-interval '3 years') RETURNING *) INSERT INTO laslog.whitelist_direct_grants(entitlement_id,principal_id,server_id,grantor_principal_id,reason,self_grant,granted_at) SELECT entitlement_id,principal_id,server_id,:actor,'old private grant',false,created_at FROM e")
                .param("id", source)
                .param("principal", principal)
                .param("server", server)
                .param("actor", creator)
                .update();
        mvc.perform(
                        get("/api/v1/servers/" + server + "/entitlements/" + source + "/me")
                                .session(member.session)
                                .header("If-None-Match", "\"v1\""))
                .andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"v1-text1\""))
                .andExpect(jsonPath("$.grant.reason").doesNotExist())
                .andExpect(jsonPath("$.grant.grantorPrincipalId").value(creator.toString()))
                .andExpect(jsonPath("$.state").value("EXPIRED"));
        jdbc.sql(
                        "INSERT INTO laslog.server_bans(ban_id,principal_id,server_id,creator_id,reason,created_at,expires_at,state,revision,ended_at,email_status) VALUES(:id,:principal,:server,:actor,'old private ban',now()-interval '4 years',now()-interval '3 years','EXPIRED',1,now()-interval '3 years','CHANNEL_UNAVAILABLE')")
                .param("id", ban)
                .param("principal", principal)
                .param("server", server)
                .param("actor", creator)
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.server_ban_appeals(appeal_id,ban_id,principal_id,server_id,statement,submitted_at,state,revision,ended_at) VALUES(:id,:ban,:principal,:server,'old private appeal',now()-interval '4 years','MOOT',1,now()-interval '3 years')")
                .param("id", appeal)
                .param("ban", ban)
                .param("principal", principal)
                .param("server", server)
                .update();
        mvc.perform(get("/api/v1/servers/" + server + "/bans/" + ban).session(admin.session))
                .andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"v1-text1\""))
                .andExpect(jsonPath("$.reason").doesNotExist())
                .andExpect(jsonPath("$.creatorId").value(creator.toString()));
        mvc.perform(
                        get("/api/v1/servers/" + server + "/appeals/" + appeal + "/me")
                                .session(member.session))
                .andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"v1-text1\""))
                .andExpect(jsonPath("$.statement").doesNotExist())
                .andExpect(jsonPath("$.state").value("MOOT"));
    }

    @Test
    void deletionHttpPinsBothVersionsAndProtectiveActionsNeedNoAdditionalPassword()
            throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        recent(admin);
        UUID server = server(admin);
        String archiveImpact = "/api/v1/servers/" + server + "/archive-impact";
        var member = login();
        fixtureMember(member);
        mvc.perform(get(archiveImpact).session(member.session)).andExpect(status().isForbidden());
        mvc.perform(get(archiveImpact).session(admin.session))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.data.action").value("SERVER_ARCHIVE"))
                .andExpect(jsonPath("$.data.effects[1].count").value(0));
        mvc.perform(get("/api/v1/servers/" + server + "/deletion-impact").session(admin.session))
                .andExpect(status().isConflict());
        String path = "/api/v1/servers/" + server + "/deletion";
        mvc.perform(
                        post("/api/v1/servers/" + server + "/archive")
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .header("If-Match", "\"v0\"")
                                .contentType("application/json")
                                .content("{\"reason\":\"retire\",\"confirmed\":true}"))
                .andExpect(status().isOk());
        mvc.perform(get(path + "-impact").session(admin.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.versions[0]").value("1"))
                .andExpect(
                        jsonPath("$.data.effects[2].code")
                                .value("SERVER_DELETE_REVOKES_LINKED_INVITES"))
                .andExpect(jsonPath("$.data.effects[4].kind").value("UNKNOWN"));
        var view = deletion.view(actor(admin), server);
        mvc.perform(
                        post(path)
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .header("If-Match", "\"v1\"")
                                .contentType("application/json")
                                .content(deletionBody(view, "REQUEST")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.state").value("WAITING"));
        jdbc.sql("DELETE FROM laslog.local_password_reauthentication").update();
        view = deletion.view(actor(admin), server);
        mvc.perform(
                        post(path)
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .header("If-Match", "\"v2\"")
                                .contentType("application/json")
                                .content(deletionBody(view, "HOLD")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.state").value("HELD"));
        view = deletion.view(actor(admin), server);
        mvc.perform(
                        post(path)
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .header("If-Match", "\"v3\"")
                                .contentType("application/json")
                                .content(deletionBody(view, "UNHOLD")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("RECENT_AUTHENTICATION_REQUIRED"));
        mvc.perform(
                        post(path)
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .header("If-Match", "\"v3\"")
                                .contentType("application/json")
                                .content(deletionBody(view, "CANCEL")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.state").value("CANCELLED"));
    }

    @Test
    void deletionHttpRejectsScopeClaimsCoercionCsrfOriginAndNonplatformReaders() throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        recent(admin);
        UUID server = server(admin);
        String path = "/api/v1/servers/" + server + "/deletion",
                body = deletionBody(deletion.view(actor(admin), server), "REQUEST");
        mvc.perform(
                        post(path)
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isForbidden());
        mvc.perform(
                        post(path)
                                .session(admin.session)
                                .header("Origin", "https://evil.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isForbidden());
        for (String invalid :
                List.of(
                        body.replace("\"confirmed\":true", "\"confirmed\":\"true\""),
                        body.replace(
                                "\"expectedRequestRevision\":\"0\"",
                                "\"expectedRequestRevision\":0"),
                        body.replace(
                                "\"confirmed\":true", "\"confirmed\":true,\"executeNow\":true")))
            mvc.perform(
                            post(path)
                                    .session(admin.session)
                                    .header("Origin", "https://log.example")
                                    .header("X-CSRF-TOKEN", proof(admin.session))
                                    .header("If-Match", "\"v0\"")
                                    .contentType("application/json")
                                    .content(invalid))
                    .andExpect(status().isBadRequest());
        var member = login();
        fixtureMember(member);
        mvc.perform(get(path).session(member.session)).andExpect(status().isForbidden());
        mvc.perform(get(path + "-history").session(member.session))
                .andExpect(status().isForbidden());
    }

    @Test
    void deletionHttpExecutesAgainstIndependentDatabaseAndFormerContentBecomesUnavailable()
            throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        recent(admin);
        UUID server = server(admin);
        servers.rules(actor(admin), server, "private deleted rule text", true, "\"v0\"", "publish");
        mvc.perform(
                        post("/api/v1/servers/" + server + "/archive")
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .header("If-Match", "\"v1\"")
                                .contentType("application/json")
                                .content("{\"reason\":\"retire\",\"confirmed\":true}"))
                .andExpect(status().isOk());
        var view = deletion.view(actor(admin), server);
        deletion.change(
                actor(admin),
                server,
                "REQUEST",
                view.requestId(),
                view.revision(),
                "erase",
                true,
                "\"v2\"",
                "request");
        jdbc.sql(
                        "UPDATE laslog.server_deletion_requests SET requested_at=requested_at-interval '31 days',due_at=due_at-interval '31 days' WHERE server_id=:id")
                .param("id", server)
                .update();
        assertThat(deletionExecutor.runBatch(1)).isOne();
        mvc.perform(get("/api/v1/servers/" + server).session(admin.session))
                .andExpect(status().isNotFound());
        var result =
                mvc.perform(get("/api/v1/servers/" + server + "/deletion").session(admin.session))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.data.state").value("DELETED"))
                        .andReturn();
        assertThat(result.getResponse().getContentAsString())
                .doesNotContain("private deleted rule text", "Managed", "fixture-access");
    }

    private String deletionBody(org.las.log.server.ServerDeletionService.View view, String action) {
        return "{\"serverId\":\""
                + view.serverId()
                + "\",\"action\":\""
                + action
                + "\",\"requestId\":"
                + (view.requestId() == null ? "null" : "\"" + view.requestId() + "\"")
                + ",\"expectedRequestRevision\":\""
                + view.revision()
                + "\",\"reason\":\"governed reason\",\"confirmed\":true}";
    }

    @Test
    void preferenceHttpIsOwnerOnlyStableVersionedAndNeedsNoPassword() throws Exception {
        var user = login();
        fixtureMember(user);
        String path = "/api/v1/me/notification-preferences";
        var initial =
                mvc.perform(get(path).session(user.session))
                        .andExpect(status().isOk())
                        .andExpect(header().string("ETag", "\"v0\""))
                        .andExpect(header().string("Cache-Control", "no-store"))
                        .andExpect(jsonPath("$.data.whitelistRemindersEnabled").value(true))
                        .andExpect(jsonPath("$.requestId").doesNotExist())
                        .andReturn();
        var repeat =
                mvc.perform(get(path).session(user.session)).andExpect(status().isOk()).andReturn();
        assertThat(initial.getResponse().getContentAsString())
                .isEqualTo(repeat.getResponse().getContentAsString());
        String body = "{\"whitelistRemindersEnabled\":false,\"confirmed\":true}";
        mvc.perform(
                        put(path)
                                .session(user.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(user.session))
                                .header("If-Match", "\"v0\"")
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"v1\""))
                .andExpect(jsonPath("$.data.whitelistRemindersEnabled").value(false));
        mvc.perform(
                        put(path)
                                .session(user.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(user.session))
                                .header("If-Match", "\"v1\"")
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"v1\""));
        var other = login();
        fixtureMember(other);
        mvc.perform(get(path).session(other.session))
                .andExpect(jsonPath("$.data.whitelistRemindersEnabled").value(true))
                .andExpect(header().string("ETag", "\"v0\""));
    }

    @Test
    void preferenceHttpRejectsCoercionUnknownOwnerClaimsCsrfOriginAndStaleVersions()
            throws Exception {
        var user = login();
        fixtureMember(user);
        String path = "/api/v1/me/notification-preferences",
                body = "{\"whitelistRemindersEnabled\":false,\"confirmed\":true}";
        mvc.perform(
                        put(path)
                                .session(user.session)
                                .header("Origin", "https://log.example")
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isForbidden());
        mvc.perform(
                        put(path)
                                .session(user.session)
                                .header("Origin", "https://evil.example")
                                .header("X-CSRF-TOKEN", proof(user.session))
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isForbidden());
        for (String invalid :
                List.of(
                        "{\"whitelistRemindersEnabled\":\"false\",\"confirmed\":true}",
                        "{\"whitelistRemindersEnabled\":0,\"confirmed\":true}",
                        "{\"whitelistRemindersEnabled\":false}",
                        body.replace("true", "\"true\""),
                        body.replace("true", "true,\"principalId\":\"" + UUID.randomUUID() + "\"")))
            mvc.perform(
                            put(path)
                                    .session(user.session)
                                    .header("Origin", "https://log.example")
                                    .header("X-CSRF-TOKEN", proof(user.session))
                                    .header("If-Match", "\"v0\"")
                                    .contentType("application/json")
                                    .content(invalid))
                    .andExpect(status().isBadRequest());
        mvc.perform(
                        put(path)
                                .session(user.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(user.session))
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isPreconditionRequired());
        mvc.perform(
                        put(path)
                                .session(user.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(user.session))
                                .header("If-Match", "\"v9\"")
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isPreconditionFailed());
    }

    @Test
    void preferenceHttpRequiresEnteredNonsuspendedLocalAccountDuringQualificationOutage()
            throws Exception {
        String path = "/api/v1/me/notification-preferences";
        var unentered = login();
        mvc.perform(get(path).session(unentered.session)).andExpect(status().isForbidden());
        var user = login();
        UUID principal = fixtureMember(user);
        jdbc.sql("UPDATE laslog.platform_profiles SET suspended=true WHERE principal_id=:id")
                .param("id", principal)
                .update();
        mvc.perform(get(path).session(user.session))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("PLATFORM_ACCESS_SUSPENDED"));
        jdbc.sql("UPDATE laslog.platform_profiles SET suspended=false WHERE principal_id=:id")
                .param("id", principal)
                .update();
        query.failure = true;
        jdbc.sql(
                        "UPDATE laslog.observed_sso_access SET query_started_at=query_started_at-interval '61 seconds',valid_until=valid_until-interval '61 seconds'")
                .update();
        mvc.perform(get(path).session(user.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.whitelistRemindersEnabled").value(true));
        assertThat(
                        jdbc.sql("SELECT count(*) FROM laslog.notification_preferences")
                                .query(Long.class)
                                .single())
                .isZero();
    }

    @Test
    void reminderHttpIncludesOnlyOwnHistoricalSafeScopeDeadlineAndDoesNotExecuteOrRead()
            throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        recent(admin);
        UUID server = server(admin);
        var user = login();
        UUID principal = fixtureMember(user);
        Instant until =
                Instant.now()
                        .plusSeconds(2 * 86400L)
                        .truncatedTo(java.time.temporal.ChronoUnit.MICROS);
        entitlementGovernance.grant(
                actor(admin),
                server,
                principal,
                until,
                "private reminder source reason",
                true,
                "\"v0\"",
                "reminder-http-source",
                "grant");
        assertThat(reminders.deliverBatch(100)).isOne();
        var response =
                mvc.perform(get("/api/v1/me/notifications").session(user.session))
                        .andExpect(status().isOk())
                        .andExpect(
                                jsonPath("$.data[0].kind").value("WHITELIST_SUPPORT_EXPIRING_7D"))
                        .andExpect(jsonPath("$.data[0].reminder.serverId").value(server.toString()))
                        .andExpect(jsonPath("$.data[0].reminder.stageDays").value(7))
                        .andExpect(jsonPath("$.data[0].readAt").doesNotExist())
                        .andReturn();
        assertThat(response.getResponse().getContentAsString())
                .doesNotContain("private reminder source reason", "Managed", "allowed");
        var other = login();
        fixtureMember(other);
        mvc.perform(get("/api/v1/me/notifications").session(other.session))
                .andExpect(jsonPath("$.data.length()").value(0));
        assertThat(reminders.deliverBatch(100)).isZero();
    }

    @Test
    void contentPagesKeepOptionsWithTheirPollAndDoNotExposeDraftOrWithdrawnText() throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        jdbc.sql(
                        """
            INSERT INTO laslog.polls(poll_id,scope_kind,title,description,state,privacy,selection_mode,max_selections,
                abstention,result_visibility,outcome_type,visitor_admission,visitor_voting,created_at,updated_at)
            SELECT gen_random_uuid(),'PLATFORM','poll-'||i,'ballot','DRAFT','NAMED','SINGLE_CHOICE',1,
                false,'LIVE','DECISION',false,false,now(),now() FROM generate_series(1,3) g(i)
            """)
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.poll_options SELECT poll_id,gen_random_uuid(),title||':'||i,i FROM laslog.polls CROSS JOIN generate_series(1,2) g(i) ORDER BY i DESC")
                .update();
        jdbc.sql("UPDATE laslog.polls SET state='OPEN',ever_opened=true,opened_at=now(),version=1")
                .update();
        jdbc.sql(
                        """
            INSERT INTO laslog.announcements(announcement_id,scope_kind,priority,created_at,updated_at)
            SELECT gen_random_uuid(),'PLATFORM','NORMAL',now(),now() FROM generate_series(1,3)
            """)
                .update();
        jdbc.sql(
                        """
            INSERT INTO laslog.announcement_revisions(revision_id,announcement_id,ordinal,title,body,published_at)
            SELECT gen_random_uuid(),announcement_id,1,announcement_id::text,'published',now() FROM laslog.announcements
            """)
                .update();
        jdbc.sql(
                        "UPDATE laslog.announcements a SET state='PUBLISHED',ever_published=true,current_revision=r.revision_id FROM laslog.announcement_revisions r WHERE r.announcement_id=a.announcement_id")
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.announcement_drafts SELECT announcement_id,'private','unreleased',revision_id,now() FROM laslog.announcement_revisions")
                .update();
        var withdrawn =
                jdbc.sql(
                                """
            UPDATE laslog.announcements SET state='WITHDRAWN',withdrawn_at=now(),withdrawal_audit_id=gen_random_uuid(),withdrawal_explanation='removed'
            WHERE announcement_id=(SELECT announcement_id FROM laslog.announcements ORDER BY announcement_id LIMIT 1)
            RETURNING announcement_id
            """)
                        .query(UUID.class)
                        .single();
        var announcements =
                mvc.perform(
                                get("/api/v1/announcements")
                                        .param("scopeKind", "PLATFORM")
                                        .session(admin.session))
                        .andExpect(status().isOk())
                        .andExpect(
                                jsonPath("$.data.items[0].announcementId")
                                        .value(withdrawn.toString()))
                        .andExpect(jsonPath("$.data.items[0].title").doesNotExist())
                        .andExpect(jsonPath("$.data.items[0].body").doesNotExist())
                        .andExpect(jsonPath("$.data.items[0].revisionId").doesNotExist())
                        .andExpect(jsonPath("$.data.items[1].body").value("published"))
                        .andReturn();
        assertThat(announcements.getResponse().getContentAsString())
                .doesNotContain("unreleased", "private");
        for (var path : List.of("/api/v1/polls", "/api/v1/me/pending-decisions")) {
            var seen = new java.util.HashSet<String>();
            String cursor = null;
            for (int page = 1; page <= 2; page++) {
                var query = get(path).session(admin.session).param("limit", "2");
                if (path.equals("/api/v1/polls")) query.param("scopeKind", "PLATFORM");
                if (cursor != null) query.param("cursor", cursor);
                var response =
                        mvc.perform(query).andExpect(status().isOk()).andReturn().getResponse();
                var data = json.readTree(response.getContentAsString()).get("data");
                assertThat(data.get("items").size()).isEqualTo(page == 1 ? 2 : 1);
                for (var item : data.get("items")) {
                    var title = item.get("poll").get("title").stringValue();
                    assertThat(seen.add(title)).isTrue();
                    assertThat(item.get("options").get(0).get("label").stringValue())
                            .isEqualTo(title + ":1");
                    assertThat(item.get("options").get(1).get("label").stringValue())
                            .isEqualTo(title + ":2");
                }
                if (page == 1) {
                    cursor = data.get("nextCursor").stringValue();
                    assertThat(cursor).isNotBlank();
                } else assertThat(data.get("nextCursor").isNull()).isTrue();
            }
            assertThat(seen).containsExactlyInAnyOrder("poll-1", "poll-2", "poll-3");
        }
    }

    @Test
    void bulletinCentersPageMixedScopesAfterAuthorizationWithConstantQueryVolume()
            throws Exception {
        var reader = login();
        var member = fixtureMember(reader);
        var admin = login();
        fixtureAdmin(admin);
        var server = UUID.randomUUID();
        var project = UUID.randomUUID();
        var hidden = UUID.randomUUID();
        jdbc.sql(
                        "INSERT INTO laslog.managed_servers(server_id,name,created_at,updated_at) VALUES(:id,'Field server',now(),now())")
                .param("id", server)
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.projects(project_id,name,visibility,created_at,updated_at) VALUES(:visible,'Field project','PROJECT_PRIVATE',now(),now()),(:hidden,'Hidden project','PROJECT_PRIVATE',now(),now())")
                .param("visible", project)
                .param("hidden", hidden)
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.project_memberships(membership_id,project_id,principal_id,joined_at) VALUES(gen_random_uuid(),:p,:u,now())")
                .param("p", project)
                .param("u", member)
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.project_administrator_assignments(assignment_id,project_id,principal_id,created_at) VALUES(gen_random_uuid(),:p,:u,now())")
                .param("p", project)
                .param("u", member)
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.server_administrator_assignments(assignment_id,server_id,principal_id,created_at,state) VALUES(gen_random_uuid(),:s,:u,now(),'ACTIVE')")
                .param("s", server)
                .param("u", member)
                .update();

        seedCenter("PLATFORM", null, "Visible 0 platform", 1, false);
        seedCenter("SERVER", server, "Visible 1 server", 1, false);
        seedCenter("PROJECT", project, "Visible 2 project", 20, false);
        seedCenter("PROJECT", hidden, "A hidden", 27, false);
        for (String domain : List.of("announcements", "polls")) {
            String path = "/api/v1/" + domain;
            mvc.perform(
                            get(path + "/browse")
                                    .session(reader.session)
                                    .param("page", "1")
                                    .param("sort", "TITLE_ASC"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.total").value(22))
                    .andExpect(jsonPath("$.data.items.length()").value(20))
                    .andExpect(jsonPath("$.data.items[0].scopeKind").value("PLATFORM"))
                    .andExpect(jsonPath("$.data.items[1].scopeId").value(server.toString()))
                    .andExpect(jsonPath("$.data.items[2].scopeId").value(project.toString()))
                    .andExpect(jsonPath("$.data.items[2].scopeName").value("Field project"))
                    .andExpect(jsonPath("$.data.items[0].body").doesNotHaveJsonPath())
                    .andExpect(jsonPath("$.data.items[0].description").doesNotHaveJsonPath())
                    .andExpect(jsonPath("$.data.items[0].resultVisibility").doesNotHaveJsonPath())
                    .andExpect(jsonPath("$.data.items[0].principalId").doesNotHaveJsonPath());
            mvc.perform(
                            get(path + "/browse")
                                    .session(reader.session)
                                    .param("page", "2")
                                    .param("sort", "TITLE_ASC"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.total").value(22))
                    .andExpect(jsonPath("$.data.items.length()").value(2));
            mvc.perform(get(path + "/browse").session(reader.session).param("page", "3"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.total").value(22))
                    .andExpect(jsonPath("$.data.items").isEmpty());
            mvc.perform(
                            get(path + "/browse")
                                    .session(reader.session)
                                    .param("scopeKind", "PROJECT")
                                    .param("scopeId", hidden.toString()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.total").value(0));
            mvc.perform(
                            get(path + "/browse")
                                    .session(reader.session)
                                    .param("scopeKind", "PROJECT")
                                    .param("q", "visible"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.total").value(20));
            mvc.perform(get(path + "/browse").session(reader.session).param("q", "unlisted body"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.total").value(0));
            mvc.perform(get(path + "/browse").session(reader.session).param("page", "01"))
                    .andExpect(status().isUnprocessableContent())
                    .andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"));
            mvc.perform(
                            get(path + "/manageable")
                                    .session(admin.session)
                                    .param("scopeKind", "PROJECT"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.total").value(0));

            for (String view : List.of("browse", "manageable")) {
                int small = measuredCenter(path, view, reader, 1, 1);
                int full = measuredCenter(path, view, reader, 20, 20);
                assertThat(full).isEqualTo(small);
                System.out.printf(
                        "%s/%s MyBatis statements: 1 row=%d, 20 rows=%d (3 center statements)%n",
                        domain, view, small, full);
            }
        }

        var tx =
                new org.springframework.transaction.support.TransactionTemplate(
                        recoveryTransactions);
        tx.setPropagationBehavior(
                org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        bulletinSql.trace.set(
                new BulletinSqlTrace.Trace(
                        () ->
                                tx.executeWithoutResult(
                                        ignored ->
                                                jdbc.sql(
                                                                "UPDATE laslog.project_administrator_assignments SET ended_at=now() WHERE project_id=:p AND principal_id=:u")
                                                        .param("p", project)
                                                        .param("u", member)
                                                        .update())));
        try {
            mvc.perform(get("/api/v1/announcements/manageable").session(reader.session))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.data").doesNotHaveJsonPath());
        } finally {
            bulletinSql.trace.remove();
        }
        for (String domain : List.of("announcements", "polls")) {
            mvc.perform(get("/api/v1/" + domain + "/manageable").session(reader.session))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.total").value(1))
                    .andExpect(jsonPath("$.data.items[0].scopeId").value(server.toString()));
            mvc.perform(
                            get("/api/v1/" + domain + "/creation-scope")
                                    .session(reader.session)
                                    .param("scopeKind", "PROJECT")
                                    .param("scopeId", project.toString()))
                    .andExpect(status().isNotFound());
        }
    }

    private void seedCenter(String kind, UUID scope, String title, int count, boolean admitted) {
        jdbc.sql(
                        """
                WITH drafted AS (
                    INSERT INTO laslog.announcements(announcement_id,scope_kind,server_id,project_id,priority,requires_ack,visitor_admission,created_at,updated_at)
                    SELECT gen_random_uuid(),:kind,CASE WHEN :kind='SERVER' THEN CAST(:scope AS uuid) END,
                        CASE WHEN :kind='PROJECT' THEN CAST(:scope AS uuid) END,'IMPORTANT',true,:admitted,now(),now()
                    FROM generate_series(1,:count) RETURNING announcement_id
                )
                INSERT INTO laslog.announcement_revisions(revision_id,announcement_id,ordinal,title,body,published_at)
                SELECT gen_random_uuid(),announcement_id,1,:title||' '||row_number() OVER (ORDER BY announcement_id),
                    'unlisted body',now() FROM drafted
                """)
                .param("kind", kind)
                .param("scope", scope)
                .param("count", count)
                .param("title", title)
                .param("admitted", admitted)
                .update();
        jdbc.sql(
                        """
                UPDATE laslog.announcements a SET state='PUBLISHED',ever_published=true,current_revision=r.revision_id
                FROM laslog.announcement_revisions r WHERE r.announcement_id=a.announcement_id AND a.state='DRAFT'
                """)
                .update();
        jdbc.sql(
                        """
                INSERT INTO laslog.polls(poll_id,scope_kind,server_id,project_id,title,description,state,privacy,selection_mode,
                    max_selections,abstention,result_visibility,outcome_type,visitor_admission,visitor_voting,created_at,updated_at)
                SELECT gen_random_uuid(),:kind,CASE WHEN :kind='SERVER' THEN CAST(:scope AS uuid) END,
                    CASE WHEN :kind='PROJECT' THEN CAST(:scope AS uuid) END,:title||' '||i,'unlisted body',
                    'DRAFT','PROTECTED','SINGLE_CHOICE',1,false,'AFTER_CLOSE','SURVEY',:admitted,false,now(),now()
                FROM generate_series(1,:count) g(i)
                """)
                .param("kind", kind)
                .param("scope", scope)
                .param("title", title)
                .param("count", count)
                .param("admitted", admitted)
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.poll_options SELECT poll_id,gen_random_uuid(),'Yes',1 FROM laslog.polls WHERE state='DRAFT'")
                .update();
        jdbc.sql(
                        "UPDATE laslog.polls SET state='OPEN',ever_opened=true,opened_at=now(),version=1 WHERE state='DRAFT'")
                .update();
    }

    private int measuredCenter(String path, String view, Login reader, int limit, int rows)
            throws Exception {
        var trace = new BulletinSqlTrace.Trace(null);
        bulletinSql.trace.set(trace);
        try {
            mvc.perform(
                            get(path + "/" + view)
                                    .session(reader.session)
                                    .param("limit", Integer.toString(limit)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.items.length()").value(rows));
            assertThat(trace.centers).isEqualTo(3);
            return trace.statements;
        } finally {
            bulletinSql.trace.remove();
        }
    }

    @Test
    void bulletinCenterFiltersApplyEffectiveStateAndDisclosedPriorityBeforePaging()
            throws Exception {
        var reader = login();
        fixtureMember(reader);
        var admin = login();
        fixtureAdmin(admin);
        var privateProject = UUID.randomUUID();
        jdbc.sql(
                        """
                INSERT INTO laslog.projects(project_id,name,visibility,created_at,updated_at)
                VALUES(:id,'Hidden list root','PROJECT_PRIVATE',now(),now())
                """)
                .param("id", privateProject)
                .update();
        seedCenter("PLATFORM", null, "Public expired", 1, false);
        seedCenter("PLATFORM", null, "Public withdrawn", 1, false);
        seedCenter("PLATFORM", null, "Public issued", 2, false);
        seedCenter("PROJECT", privateProject, "Private issued", 4, false);
        jdbc.sql(
                        """
                UPDATE laslog.announcements a SET expires_at=now()-interval '1 hour'
                FROM laslog.announcement_revisions r
                WHERE a.current_revision=r.revision_id AND r.title LIKE 'Public expired%'
                """)
                .update();
        jdbc.sql(
                        """
                UPDATE laslog.announcements a
                SET state='WITHDRAWN',withdrawn_at=now(),withdrawal_audit_id=gen_random_uuid(),withdrawal_explanation='not current'
                FROM laslog.announcement_revisions r
                WHERE a.current_revision=r.revision_id AND r.title LIKE 'Public withdrawn%'
                """)
                .update();
        jdbc.sql(
                        "UPDATE laslog.polls SET deadline=now()-interval '1 hour' WHERE title LIKE 'Public expired%' OR title LIKE 'Private issued%'")
                .update();

        var announcements = "/api/v1/announcements";
        mvc.perform(
                        get(announcements + "/browse")
                                .session(reader.session)
                                .param("state", "PUBLISHED")
                                .param("priority", "IMPORTANT")
                                .param("q", "issued")
                                .param("limit", "1")
                                .param("sort", "TITLE_ASC"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(2))
                .andExpect(jsonPath("$.data.items[0].title").value("Public issued 1"));
        mvc.perform(
                        get(announcements + "/manageable")
                                .session(admin.session)
                                .param("state", "ARCHIVED")
                                .param("priority", "IMPORTANT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.items[0].title").value("Public expired 1"));
        mvc.perform(
                        get(announcements + "/browse")
                                .session(reader.session)
                                .param("state", "WITHDRAWN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.items[0].title").doesNotExist())
                .andExpect(jsonPath("$.data.items[0].priority").doesNotExist());
        mvc.perform(
                        get(announcements + "/browse")
                                .session(reader.session)
                                .param("state", "WITHDRAWN")
                                .param("priority", "IMPORTANT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(0));

        var polls = "/api/v1/polls";
        mvc.perform(get(polls + "/browse").session(reader.session).param("state", "CLOSED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.items[0].title").value("Public expired 1"));
        mvc.perform(
                        get(polls + "/manageable")
                                .session(admin.session)
                                .param("state", "OPEN")
                                .param("q", "issued"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(2));
        for (String view : List.of("/browse", "/manageable")) {
            mvc.perform(get(announcements + view).session(admin.session).param("state", "OPEN"))
                    .andExpect(status().isUnprocessableContent())
                    .andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"));
            mvc.perform(get(announcements + view).session(admin.session).param("priority", "LOW"))
                    .andExpect(status().isUnprocessableContent())
                    .andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"));
            mvc.perform(get(polls + view).session(admin.session).param("state", "PUBLISHED"))
                    .andExpect(status().isUnprocessableContent())
                    .andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"));
            mvc.perform(get(polls + view).session(admin.session).param("priority", "IMPORTANT"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value("INVALID_REQUEST"));
        }
    }

    @Test
    void bulletinGuestGrantsDoNotBypassAdmissionOrParentRestriction() throws Exception {
        var guest = login();
        UUID guestId = UUID.randomUUID();
        mapper.ensurePrincipal(
                new EntryMapper.Principal(
                        guestId,
                        "https://auth.example",
                        UUID.fromString(guest.auth.getName()),
                        false));
        mapper.insertProfile(guestId, Instant.now(), false);
        org.las.log.test.PeopleFixtures.ready(jdbc, guestId);
        var server = UUID.randomUUID();
        var project = UUID.randomUUID();
        jdbc.sql(
                        "INSERT INTO laslog.managed_servers(server_id,name,created_at,updated_at) VALUES(:id,'Guest server',now(),now())")
                .param("id", server)
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.projects(project_id,name,visibility,visitor_admission,created_at,updated_at) VALUES(:id,'Restricted project','PROJECT_PRIVATE',true,now(),now())")
                .param("id", project)
                .update();
        seedCenter("SERVER", server, "Server outreach", 1, true);
        seedCenter("SERVER", server, "Members only", 1, false);
        seedCenter("PROJECT", project, "Project outreach", 1, true);
        jdbc.sql(
                        "INSERT INTO laslog.visitor_access_assignments(assignment_id,principal_id,capability,scope_type,scope_id,created_at,state) VALUES(gen_random_uuid(),:u,'project.content.read','PROJECT',:p,now(),'ACTIVE'),(gen_random_uuid(),:u,'server.content.read','SERVER',:s,now(),'ACTIVE')")
                .param("u", guestId)
                .param("p", project)
                .param("s", server)
                .update();
        for (String domain : List.of("announcements", "polls")) {
            mvc.perform(get("/api/v1/" + domain + "/browse").session(guest.session))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.total").value(2));
            mvc.perform(get("/api/v1/" + domain + "/manageable").session(guest.session))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.total").value(0));
        }
        jdbc.sql(
                        "UPDATE laslog.projects SET suspension_imposed=true,suspension_until=now()+interval '1 hour' WHERE project_id=:p")
                .param("p", project)
                .update();
        for (String domain : List.of("announcements", "polls")) {
            mvc.perform(get("/api/v1/" + domain + "/browse").session(guest.session))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.total").value(1))
                    .andExpect(jsonPath("$.data.items[0].scopeId").value(server.toString()));
        }
        jdbc.sql(
                        "UPDATE laslog.visitor_access_assignments SET state='REVOKED',ended_at=now() WHERE principal_id=:u AND scope_id=:s")
                .param("u", guestId)
                .param("s", server)
                .update();
        mvc.perform(get("/api/v1/announcements/browse").session(guest.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(0));
        mvc.perform(get("/api/v1/polls/browse").session(guest.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(0));
    }

    @Test
    void pollAfterVoteDisclosureAndCountsIgnoreWithdrawnBallotsEvenForAdministrators()
            throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        var other = login();
        var otherId = fixtureMember(other);
        var poll = UUID.randomUUID();
        var first = UUID.randomUUID();
        var second = UUID.randomUUID();
        jdbc.sql(
                        """
                INSERT INTO laslog.polls(poll_id,scope_kind,title,description,state,privacy,selection_mode,max_selections,
                    abstention,result_visibility,outcome_type,visitor_admission,visitor_voting,created_at,updated_at)
                VALUES(:id,'PLATFORM','Two choices','hidden body','DRAFT','PROTECTED','MULTIPLE_CHOICE',2,
                    true,'AFTER_VOTE','SURVEY',false,false,now(),now())
                """)
                .param("id", poll)
                .update();
        jdbc.sql("INSERT INTO laslog.poll_options VALUES(:id,:a,'One',1),(:id,:b,'Two',2)")
                .param("id", poll)
                .param("a", first)
                .param("b", second)
                .update();
        jdbc.sql(
                        "UPDATE laslog.polls SET state='OPEN',ever_opened=true,opened_at=now() WHERE poll_id=:id")
                .param("id", poll)
                .update();

        String path = "/api/v1/polls/" + poll;
        castCenterBallot(other, path, "[\"" + first + "\",\"" + second + "\"]", false);
        mvc.perform(get(path + "/results").session(admin.session))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.data").doesNotHaveJsonPath());
        castCenterBallot(admin, path, "[\"" + first + "\"]", false);
        mvc.perform(get(path + "/results").session(admin.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.participation").value(2));
        castCenterBallot(admin, path, "[]", true);
        mvc.perform(get(path + "/results").session(admin.session))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.data").doesNotHaveJsonPath());
        var aggregate =
                mvc.perform(get(path + "/results").session(other.session))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.data.participation").value(1))
                        .andExpect(
                                jsonPath("$.data.options[*].total")
                                        .value(org.hamcrest.Matchers.contains(1, 1)))
                        .andReturn();
        assertThat(aggregate.getResponse().getContentAsString())
                .doesNotContain(otherId.toString(), "AFTER_VOTE", "PROTECTED");
        mvc.perform(get(path + "/ballots/named").session(other.session))
                .andExpect(status().isNotFound());
    }

    @Test
    void overduePollCommandsKeepDeadlineAndCloseEvidenceBeforeOrAfterMaintenance()
            throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        var reader = login();
        UUID subject = fixtureMember(reader);
        String csrf = proof(admin.session());
        var due = Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS).minusSeconds(60);
        for (String action : List.of("ARCHIVE", "CANCEL")) {
            for (String order : List.of("command-first", "worker-first", "concurrent")) {
                UUID poll = overduePoll(subject, due);
                String path = "/api/v1/polls/" + poll;
                var detail =
                        mvc.perform(get(path).session(admin.session))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.data.effectiveState").value("CLOSED"))
                                .andExpect(jsonPath("$.data.poll.closedAt").value(due.toString()))
                                .andExpect(jsonPath("$.data.poll.version").value(1))
                                .andReturn()
                                .getResponse();
                castOverduePollCommand(
                                admin,
                                csrf,
                                path,
                                detail.getHeader("ETag"),
                                "EXTEND",
                                due.plusSeconds(600),
                                UUID.randomUUID().toString())
                        .andExpect(status().isConflict());
                if (order.equals("worker-first")) {
                    assertThat(pollMaintenance.reconcileOverdue(20)).isOne();
                    mvc.perform(get(path).session(admin.session))
                            .andExpect(header().string("ETag", detail.getHeader("ETag")));
                }

                String key = UUID.randomUUID().toString();
                String tag = detail.getHeader("ETag");
                MockHttpServletResponse receipt;
                try (var executor = java.util.concurrent.Executors.newSingleThreadExecutor()) {
                    var worker =
                            order.equals("concurrent")
                                    ? executor.submit(() -> pollMaintenance.reconcileOverdue(20))
                                    : null;
                    receipt =
                            castOverduePollCommand(admin, csrf, path, tag, action, null, key)
                                    .andExpect(status().isOk())
                                    .andExpect(jsonPath("$.data.version").value("2"))
                                    .andReturn()
                                    .getResponse();
                    if (worker != null)
                        assertThat(worker.get(10, java.util.concurrent.TimeUnit.SECONDS))
                                .isBetween(0, 1);
                }
                castOverduePollCommand(admin, csrf, path, tag, action, null, key)
                        .andExpect(status().isOk())
                        .andExpect(
                                jsonPath("$.data.operationId")
                                        .value(
                                                json.readTree(receipt.getContentAsString())
                                                        .path("data")
                                                        .path("operationId")
                                                        .stringValue()));
                assertThat(pollMaintenance.reconcileOverdue(20)).isZero();
                mvc.perform(get(path).session(reader.session))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.data.poll.closedAt").value(due.toString()))
                        .andExpect(jsonPath("$.data.poll.archived").value(action.equals("ARCHIVE")))
                        .andExpect(
                                jsonPath("$.data.effectiveState")
                                        .value(action.equals("ARCHIVE") ? "CLOSED" : "CANCELLED"));
                assertThat(
                                jdbc.sql(
                                                """
                                                SELECT count(*) FROM laslog.poll_changes c
                                                JOIN laslog.platform_audit_events a USING(event_id)
                                                JOIN laslog.platform_notification_outbox n USING(event_id)
                                                WHERE c.poll_id=:poll AND c.action='POLL_DEADLINE_CLOSED'
                                                  AND a.actor_kind='SYSTEM' AND n.kind='POLL_CLOSE'
                                                """)
                                        .param("poll", poll)
                                        .query(Long.class)
                                        .single())
                        .isOne();
                assertThat(
                                jdbc.sql(
                                                "SELECT association_until FROM laslog.poll_ballots WHERE poll_id=:poll")
                                        .param("poll", poll)
                                        .query(java.time.OffsetDateTime.class)
                                        .single()
                                        .toInstant())
                        .isEqualTo(due.atOffset(java.time.ZoneOffset.UTC).plusYears(2).toInstant());
            }
        }
    }

    @Test
    void failedOverdueArchiveRollsBackClosureAuditAndCanBeRetried() throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        UUID subject = fixtureMember(login());
        String csrf = proof(admin.session());
        UUID poll = overduePoll(subject, Instant.now().minusSeconds(60));
        String path = "/api/v1/polls/" + poll;
        String tag =
                mvc.perform(get(path).session(admin.session))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getHeader("ETag");
        String key = UUID.randomUUID().toString();
        jdbc.sql(
                        """
                        CREATE FUNCTION laslog.fixture_reject_archive_audit() RETURNS trigger
                        LANGUAGE plpgsql AS $$ BEGIN RETURN NULL; END; $$
                        """)
                .update();
        jdbc.sql(
                        """
                        CREATE TRIGGER fixture_reject_archive_audit BEFORE INSERT ON laslog.poll_changes
                        FOR EACH ROW WHEN (NEW.action='POLL_ARCHIVE')
                        EXECUTE FUNCTION laslog.fixture_reject_archive_audit()
                        """)
                .update();
        try {
            castOverduePollCommand(admin, csrf, path, tag, "ARCHIVE", null, key)
                    .andExpect(status().isServiceUnavailable());
            assertThat(
                            jdbc.sql("SELECT state FROM laslog.polls WHERE poll_id=:id")
                                    .param("id", poll)
                                    .query(String.class)
                                    .single())
                    .isEqualTo("OPEN");
            assertThat(
                            jdbc.sql("SELECT count(*) FROM laslog.poll_changes WHERE poll_id=:id")
                                    .param("id", poll)
                                    .query(Long.class)
                                    .single())
                    .isZero();
        } finally {
            jdbc.sql("DROP TRIGGER fixture_reject_archive_audit ON laslog.poll_changes").update();
            jdbc.sql("DROP FUNCTION laslog.fixture_reject_archive_audit()").update();
        }
        castOverduePollCommand(admin, csrf, path, tag, "ARCHIVE", null, key)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.version").value("2"));
    }

    private UUID overduePoll(UUID voter, Instant due) {
        UUID poll = UUID.randomUUID();
        var deadline = due.atOffset(java.time.ZoneOffset.UTC);
        jdbc.sql(
                        """
                        INSERT INTO laslog.polls
                          (poll_id,scope_kind,title,description,state,ever_opened,privacy,selection_mode,
                           max_selections,abstention,result_visibility,outcome_type,visitor_admission,
                           visitor_voting,created_at,updated_at,opened_at,deadline)
                        VALUES (:id,'PLATFORM','Timed poll','Question','OPEN',true,'PROTECTED',
                                'SINGLE_CHOICE',1,true,'AFTER_CLOSE','SURVEY',false,false,
                                :opened,:opened,:opened,:deadline)
                        """)
                .param("id", poll)
                .param("opened", deadline.minusHours(1))
                .param("deadline", deadline)
                .update();
        jdbc.sql(
                        """
                        INSERT INTO laslog.poll_ballots
                          (ballot_id,poll_id,principal_id,state,abstention,accepted_at)
                        VALUES (uuidv7(),:id,:voter,'CURRENT',true,:accepted)
                        """)
                .param("id", poll)
                .param("voter", voter)
                .param("accepted", deadline.minusMinutes(1))
                .update();
        return poll;
    }

    private org.springframework.test.web.servlet.ResultActions castOverduePollCommand(
            Login admin,
            String csrf,
            String path,
            String tag,
            String action,
            Instant targetDeadline,
            String key)
            throws Exception {
        var body =
                json.createObjectNode()
                        .put("version", "1")
                        .put("action", action)
                        .put("reason", "Confirmed schedule change")
                        .put("confirmed", true);
        if (targetDeadline == null) body.putNull("deadline");
        else body.put("deadline", targetDeadline.toString());
        return mvc.perform(
                post(path + "/commands")
                        .session(admin.session)
                        .header("Origin", "https://log.example")
                        .header("X-CSRF-TOKEN", csrf)
                        .header("If-Match", tag)
                        .header("Idempotency-Key", key)
                        .contentType("application/json")
                        .content(json.writeValueAsString(body)));
    }

    private void castCenterBallot(Login login, String path, String choices, boolean withdraw)
            throws Exception {
        mvc.perform(
                        post(path + "/ballots")
                                .session(login.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(login.session))
                                .header("Idempotency-Key", UUID.randomUUID().toString())
                                .contentType("application/json")
                                .content(
                                        "{\"optionIds\":"
                                                + choices
                                                + ",\"abstention\":false,\"withdraw\":"
                                                + withdraw
                                                + ",\"confirmed\":true}"))
                .andExpect(status().isOk());
    }

    @Test
    void serverOverviewContentKeepsScopeAndEffectivePublicationBoundaries() throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        recent(admin);
        UUID server = server(admin), other = server(admin);
        jdbc.sql(
                        """
                        INSERT INTO laslog.announcements(announcement_id,scope_kind,server_id,priority,created_at,updated_at)
                        SELECT gen_random_uuid(),'SERVER',scope,'NORMAL',now(),now()
                        FROM (VALUES (CAST(:server AS uuid)), (CAST(:other AS uuid))) AS scopes(scope)
                        CROSS JOIN generate_series(1,4)
                        """)
                .param("server", server)
                .param("other", other)
                .update();
        jdbc.sql(
                        """
                        INSERT INTO laslog.announcement_revisions(revision_id,announcement_id,ordinal,title,body,published_at)
                        SELECT gen_random_uuid(),announcement_id,1,server_id::text,'published',now()
                        FROM laslog.announcements
                        """)
                .update();
        jdbc.sql(
                        """
                        UPDATE laslog.announcements a
                        SET state='PUBLISHED',ever_published=true,current_revision=r.revision_id
                        FROM laslog.announcement_revisions r WHERE r.announcement_id=a.announcement_id
                        """)
                .update();
        jdbc.sql(
                        """
                        INSERT INTO laslog.polls(poll_id,scope_kind,server_id,title,description,state,privacy,selection_mode,max_selections,
                            abstention,result_visibility,outcome_type,visitor_admission,visitor_voting,created_at,updated_at)
                        SELECT gen_random_uuid(),'SERVER',scope,title,'ballot','DRAFT','PROTECTED','SINGLE_CHOICE',1,
                            false,'LIVE','SURVEY',false,false,now(),now()
                        FROM (VALUES (CAST(:server AS uuid),'welcome'), (CAST(:server AS uuid),'expired'),
                                     (CAST(:server AS uuid),'draft'), (CAST(:other AS uuid),'other')) AS fixture(scope,title)
                        """)
                .param("server", server)
                .param("other", other)
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.poll_options SELECT poll_id,gen_random_uuid(),'Yes',1 FROM laslog.polls")
                .update();
        jdbc.sql(
                        """
                        UPDATE laslog.polls SET state='OPEN',ever_opened=true,opened_at=now()-interval '1 hour',
                            deadline=CASE WHEN title='expired' THEN now()-interval '1 minute' END,version=1
                        WHERE title <> 'draft'
                        """)
                .update();
        for (var path : List.of("/api/v1/announcements", "/api/v1/polls")) {
            var request =
                    get(path)
                            .session(admin.session)
                            .param("scopeKind", "SERVER")
                            .param("scopeId", server.toString())
                            .param("view", "SERVER_OVERVIEW");
            var response =
                    mvc.perform(request).andExpect(status().isOk()).andReturn().getResponse();
            var data = json.readTree(response.getContentAsString()).get("data");
            assertThat(data.get("nextCursor").isNull()).isTrue();
            if (path.endsWith("announcements")) {
                assertThat(data.get("items").size()).isEqualTo(3);
                for (var item : data.get("items"))
                    assertThat(item.get("title").stringValue()).isEqualTo(server.toString());
            } else {
                assertThat(data.get("items").size()).isOne();
                assertThat(data.get("items").get(0).get("poll").get("title").stringValue())
                        .isEqualTo("welcome");
            }
            mvc.perform(request.param("limit", "1")).andExpect(status().isBadRequest());
        }
    }

    @Test
    void homeOverviewKeepsIdentityScopeAndOmitsPrivateContactAndUnrequestedSections()
            throws Exception {
        var user = login();
        mvc.perform(
                        get("/api/v1/overview/home")
                                .session(user.session)
                                .param("sections", "PROFILE,SERVERS"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.entry.relationship").value("UNENTERED"))
                .andExpect(jsonPath("$.data.sections.PROFILE.status").value("RESTRICTED"))
                .andExpect(jsonPath("$.data.sections.SERVERS.items").isEmpty())
                .andExpect(jsonPath("$.data.sections.MANAGEMENT").doesNotExist());
        fixtureMember(user);
        mvc.perform(get("/api/v1/overview/home").session(user.session))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.data.sections.PROFILE.status").value("DATA"))
                .andExpect(jsonPath("$.data.sections.PROFILE.items[0].hasAvatar").value(false))
                .andExpect(jsonPath("$.data.sections.PROFILE.items[0].qq").doesNotExist())
                .andExpect(jsonPath("$.data.sections.MANAGEMENT.status").value("EMPTY"))
                .andExpect(jsonPath("$.data.sections.ANNOUNCEMENTS.status").value("EMPTY"));
        var admin = login();
        fixtureAdmin(admin);
        mvc.perform(
                        get("/api/v1/overview/home")
                                .session(admin.session)
                                .param("sections", "MANAGEMENT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.sections.MANAGEMENT.items[0].title").value("PLATFORM"))
                .andExpect(jsonPath("$.data.sections.PROFILE").doesNotExist());
        for (var invalid : List.of("", "PROFILE,", "QQ", "SERVERS,SERVERS", "WORKS,admin"))
            mvc.perform(
                            get("/api/v1/overview/home")
                                    .session(admin.session)
                                    .param("sections", invalid))
                    .andExpect(status().isBadRequest());
        mvc.perform(
                        get("/api/v1/overview/home")
                                .session(admin.session)
                                .param("subject", user.auth.getName()))
                .andExpect(status().isBadRequest());
        jdbc.sql("UPDATE laslog.platform_profiles SET suspended=true WHERE principal_id=?")
                .param(
                        mapper.findPrincipal(
                                        "https://auth.example",
                                        UUID.fromString(user.auth.getName()))
                                .id())
                .update();
        mvc.perform(get("/api/v1/overview/home").session(user.session))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.data").doesNotExist());
    }

    @Test
    void workspacePutsTheCurrentOwnedDefaultFirstWithoutBorrowingNames() throws Exception {
        var user = login();
        UUID principal = fixtureMember(user);
        UUID foreignPrincipal = fixtureMember(login());
        Instant firstBound = Instant.now().minusSeconds(60);
        UUID first = UUID.randomUUID(), firstIdentity = UUID.randomUUID();
        UUID older = UUID.randomUUID(), olderIdentity = UUID.randomUUID();
        UUID unnamed = UUID.randomUUID(), unnamedIdentity = UUID.randomUUID();
        UUID newest = UUID.randomUUID(), newestIdentity = UUID.randomUUID();
        UUID foreign = UUID.randomUUID();
        displayTestLink(first, firstIdentity, principal, "PREMIUM", firstBound);
        displayTestLink(older, olderIdentity, principal, "PREMIUM", firstBound.plusSeconds(1));
        displayTestLink(unnamed, unnamedIdentity, principal, "OFFLINE", firstBound.plusSeconds(2));
        displayTestLink(newest, newestIdentity, principal, "PREMIUM", firstBound.plusSeconds(3));
        displayTestLink(foreign, UUID.randomUUID(), foreignPrincipal, "PREMIUM", firstBound);
        jdbc.sql(
                        """
                        INSERT INTO laslog.minecraft_display_names(link_id,game_name,confirmed_at)
                        VALUES (:first,'OriginalBuilder',now()),(:newest,'NewBuilder',now()),
                               (:foreign,'OtherOwner',now())
                        """)
                .param("first", first)
                .param("newest", newest)
                .param("foreign", foreign)
                .update();

        var overview =
                get("/api/v1/overview/home").session(user.session).param("sections", "IDENTITIES");
        String items = "$.data.sections.IDENTITIES.items";
        mvc.perform(overview)
                .andExpect(status().isOk())
                .andExpect(jsonPath(items + ".length()").value(3))
                .andExpect(jsonPath(items + "[0].id").value(firstIdentity.toString()))
                .andExpect(jsonPath(items + "[0].gameName").value("OriginalBuilder"))
                .andExpect(jsonPath(items + "[0].defaultDisplay").value(true))
                .andExpect(jsonPath(items + "[1].id").value(newestIdentity.toString()))
                .andExpect(jsonPath(items + "[1].gameName").value("NewBuilder"))
                .andExpect(jsonPath(items + "[2].id").value(unnamedIdentity.toString()))
                .andExpect(jsonPath(items + "[2].title").value("OFFLINE"))
                .andExpect(jsonPath(items + "[2].gameName").doesNotExist());

        jdbc.sql("DELETE FROM laslog.minecraft_display_names WHERE link_id=:link")
                .param("link", first)
                .update();
        mvc.perform(overview)
                .andExpect(status().isOk())
                .andExpect(jsonPath(items + "[0].id").value(firstIdentity.toString()))
                .andExpect(jsonPath(items + "[0].defaultDisplay").value(true))
                .andExpect(jsonPath(items + "[0].gameName").doesNotExist());

        jdbc.sql(
                        "UPDATE laslog.minecraft_identity_links SET state='RELEASED',ended_at=now() WHERE link_id=:link")
                .param("link", first)
                .update();
        for (UUID invalid : List.of(first, foreign)) {
            jdbc.sql(
                            "UPDATE laslog.minecraft_display_defaults SET link_id=:link WHERE principal_id=:owner")
                    .param("link", invalid)
                    .param("owner", principal)
                    .update();
            mvc.perform(overview)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath(items + ".length()").value(3))
                    .andExpect(jsonPath(items + "[0].id").value(newestIdentity.toString()))
                    .andExpect(jsonPath(items + "[1].id").value(unnamedIdentity.toString()))
                    .andExpect(jsonPath(items + "[2].id").value(olderIdentity.toString()))
                    .andExpect(jsonPath(items + "[0].defaultDisplay").value(false))
                    .andExpect(jsonPath(items + "[1].defaultDisplay").value(false))
                    .andExpect(jsonPath(items + "[2].defaultDisplay").value(false));
        }
    }

    @Test
    void searchNeedsCsrfAndUsesOnlyAuthorizedPreviewFieldsAndLiteralRelevance() throws Exception {
        var reader = login();
        var principal = fixtureMember(reader);
        jdbc.sql(
                        """
                        INSERT INTO laslog.managed_servers(server_id,name,summary,state,created_at,updated_at)
                        SELECT gen_random_uuid(),name,summary,state,now(),now()
                        FROM (VALUES
                          ('Central Station',NULL,'ACTIVE'),
                          ('Central Station Skylines',NULL,'ACTIVE'),
                          ('A Station for Central',NULL,'ACTIVE'),
                          ('Central West','Near the Station','ACTIVE'),
                          ('South Terminal','Central and Station','ACTIVE'),
                          ('Central Station archived',NULL,'ARCHIVED'),
                          ('Central only',NULL,'ACTIVE')
                        ) fixture(name,summary,state)
                        """)
                .update();
        jdbc.sql(
                        "UPDATE laslog.platform_profiles SET bio='Central Station private field',profile_updated_at=now() WHERE principal_id=:id")
                .param("id", principal)
                .update();
        String path = "/api/v1/overview/search";
        String payload = "{\"q\":\"Central Station\"}";
        String proof = proof(reader.session);
        mvc.perform(
                        post(path)
                                .session(reader.session)
                                .header("Origin", "https://log.example")
                                .contentType("application/json")
                                .content(payload))
                .andExpect(status().isForbidden());
        mvc.perform(
                        post(path + "?sections=PEOPLE")
                                .session(reader.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof)
                                .contentType("application/json")
                                .content(payload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.sections.PEOPLE.status").value("EMPTY"));
        long wide;
        String selective = path + "?sections=SERVERS,PEOPLE";
        searchQueries.start();
        try {
            mvc.perform(
                            post(selective)
                                    .session(reader.session)
                                    .header("Origin", "https://log.example")
                                    .header("X-CSRF-TOKEN", proof)
                                    .contentType("application/json")
                                    .content(payload))
                    .andExpect(
                            result ->
                                    assertThat(result.getResponse().getStatus())
                                            .as(
                                                    "Search status after mapper statements %s",
                                                    searchQueries.current())
                                            .isEqualTo(200))
                    .andExpect(header().string("Cache-Control", "no-store"))
                    .andExpect(jsonPath("$.data.sections.SERVERS.status").value("DATA"))
                    .andExpect(jsonPath("$.data.sections.SERVERS.items.length()").value(3))
                    .andExpect(
                            jsonPath("$.data.sections.SERVERS.items[0].title")
                                    .value("Central Station"))
                    .andExpect(
                            jsonPath("$.data.sections.SERVERS.items[1].title")
                                    .value("Central Station Skylines"))
                    .andExpect(
                            jsonPath("$.data.sections.SERVERS.items[2].title")
                                    .value("A Station for Central"))
                    .andExpect(jsonPath("$.data.sections.SERVERS.hasMore").value(true))
                    .andExpect(jsonPath("$.data.sections.SERVERS.total").doesNotExist())
                    .andExpect(jsonPath("$.data.sections.PEOPLE.status").value("EMPTY"))
                    .andExpect(jsonPath("$.data.sections.WORKS").doesNotExist());
            wide =
                    searchQueries.current().stream()
                            .filter(id -> id.contains(".ServerMapper."))
                            .count();
        } finally {
            searchQueries.stop();
        }
        searchQueries.start();
        try {
            mvc.perform(
                            post(selective)
                                    .session(reader.session)
                                    .header("Origin", "https://log.example")
                                    .header("X-CSRF-TOKEN", proof)
                                    .contentType("application/json")
                                    .content("{\"q\":\"Skylines\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.sections.SERVERS.items.length()").value(1))
                    .andExpect(jsonPath("$.data.sections.SERVERS.hasMore").value(false));
            assertThat(
                            searchQueries.current().stream()
                                    .filter(id -> id.contains(".ServerMapper."))
                                    .count())
                    .isEqualTo(wide)
                    .isBetween(1L, 4L);
        } finally {
            searchQueries.stop();
        }
        for (String uri :
                List.of(
                        path + "?sections=SERVERS,SERVERS",
                        path + "?sections=",
                        path + "?sections=SERVERS&sections=WORKS",
                        path + "?q=Station",
                        path + "?sections=QQ")) {
            mvc.perform(
                            post(uri)
                                    .session(reader.session)
                                    .header("Origin", "https://log.example")
                                    .header("X-CSRF-TOKEN", proof)
                                    .contentType("application/json")
                                    .content(payload))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.data").doesNotExist());
        }
        mvc.perform(
                        post(path)
                                .session(reader.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof)
                                .contentType("application/json")
                                .content("{\"q\":\"duplicate\",\"q\":\"Central Station\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data").doesNotExist());

        jdbc.sql("UPDATE laslog.platform_profiles SET suspended=true WHERE principal_id=:id")
                .param("id", principal)
                .update();
        mvc.perform(
                        post(path + "?sections=SERVERS,PEOPLE")
                                .session(reader.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof)
                                .contentType("application/json")
                                .content(payload))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.data").doesNotExist());
    }

    @Test
    void projectSearchAppliesCurrentScopeBeforeLookAheadAndKeepsTaskLinksOwnerBound()
            throws Exception {
        var viewer = login();
        UUID viewerId = fixtureMember(viewer);
        UUID creator = fixtureMember(login());
        UUID first =
                seedSearchProject(
                        "Signal Office", "Lantern aftercare", "ACTIVE", "PROJECT_PRIVATE", 1);
        UUID firstMembership = joinSearchProject(first, viewerId);
        UUID firstTask = UUID.randomUUID();
        seedSearchTask(
                first, firstTask, creator, "Lantern Task Clarify", "visible only in detail", 1);
        jdbc.sql(
                        """
                INSERT INTO laslog.project_administrator_assignments
                    (assignment_id,project_id,principal_id,created_at,expires_at)
                VALUES (gen_random_uuid(),:p,:viewer,now()-interval '1 hour',now()+interval '1 hour')
                """)
                .param("p", first)
                .param("viewer", viewerId)
                .update();
        String proof = proof(viewer.session);
        String sections = "/api/v1/overview/search?sections=PROJECTS,TASKS";
        String keyword = "{\"q\":\"Lantern\"}";
        long firstWindow = projectSearchStatements(viewer, proof, sections, keyword, 1, 1, false);
        projectSearch(viewer, proof, sections, keyword)
                .andExpect(
                        jsonPath("$.data.sections.PROJECTS.items[0].snippet")
                                .value("Lantern aftercare"))
                .andExpect(
                        jsonPath("$.data.sections.TASKS.items[0].projectId")
                                .value(first.toString()))
                .andExpect(
                        jsonPath("$.data.sections.TASKS.items[0].id").value(firstTask.toString()))
                .andExpect(
                        jsonPath("$.data.sections.TASKS.items[0].description")
                                .doesNotHaveJsonPath());

        UUID archive = seedSearchProject("Lantern Archive", null, "ARCHIVED", "MEMBER_VISIBLE", 3);
        UUID publicOnly = seedSearchProject("Lantern Open", null, "ACTIVE", "MEMBER_VISIBLE", 4);
        UUID recent = seedSearchProject("Lantern New", null, "ACTIVE", "PROJECT_PRIVATE", 5);
        UUID latest = seedSearchProject("Lantern Statics", null, "ACTIVE", "MEMBER_VISIBLE", 6);
        for (UUID memberProject : List.of(archive, recent, latest))
            joinSearchProject(memberProject, viewerId);
        var archiveTask = UUID.randomUUID();
        var publicTask = UUID.randomUUID();
        var latestTask = UUID.randomUUID();
        seedSearchTask(archive, archiveTask, creator, "Lantern Archive Job", null, 3);
        seedSearchTask(publicOnly, publicTask, creator, "Lantern", "nonmember task alias", 4);
        seedSearchTask(recent, UUID.randomUUID(), creator, "Maintenance shift", null, 5);
        seedSearchTask(latest, latestTask, creator, "Lantern fourth", null, 6);
        for (int n = 0; n < 5; n++) {
            var hidden =
                    seedSearchProject(
                            "Lantern",
                            "confidential canopy alias",
                            n == 0 ? "ARCHIVED" : "ACTIVE",
                            "PROJECT_PRIVATE",
                            20 + n);
            seedSearchTask(
                    hidden,
                    n == 0 ? firstTask : UUID.randomUUID(),
                    creator,
                    "Lantern",
                    "hidden body alias",
                    20 + n);
        }
        long populatedWindow =
                projectSearchStatements(viewer, proof, sections, keyword, 3, 3, true);
        assertThat(populatedWindow).isEqualTo(firstWindow).isBetween(1L, 6L);
        UUID matchedServer = UUID.randomUUID();
        jdbc.sql(
                        """
                INSERT INTO laslog.managed_servers(server_id,name,state,created_at,updated_at)
                VALUES(:server,'Lantern Station','ACTIVE',now(),now())
                """)
                .param("server", matchedServer)
                .update();
        seedCenter("PLATFORM", null, "Lantern Notice", 1, false);
        jdbc.sql(
                        """
                INSERT INTO laslog.works(work_id,owner_type,owner_principal_id,created_by_principal_id,
                  title,state,ever_published,first_published_at,visibility,created_at,updated_at)
                SELECT gen_random_uuid(),'PERSONAL',:creator,:creator,'Lantern Work '||n,
                  'PUBLISHED',true,now(),'MEMBER_VISIBLE',now()-n*interval '1 second',now()
                FROM generate_series(1,4) fixture(n)
                """)
                .param("creator", creator)
                .update();
        final int maxGlobalSearchPrepares = 74;
        String preview =
                performWithinSqlBudget(
                                "full member search",
                                maxGlobalSearchPrepares,
                                post("/api/v1/overview/search")
                                        .session(viewer.session)
                                        .header("Origin", "https://log.example")
                                        .header("X-CSRF-TOKEN", proof)
                                        .contentType("application/json")
                                        .content(keyword))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.data.sections.length()").value(6))
                        .andExpect(
                                jsonPath(
                                        "$.data.sections.PROJECTS.items[*].id",
                                        org.hamcrest.Matchers.contains(
                                                latest.toString(),
                                                recent.toString(),
                                                publicOnly.toString())))
                        .andExpect(
                                jsonPath(
                                        "$.data.sections.TASKS.items[*].id",
                                        org.hamcrest.Matchers.contains(
                                                latestTask.toString(),
                                                archiveTask.toString(),
                                                firstTask.toString())))
                        .andExpect(jsonPath("$.data.sections.TASKS.total").doesNotExist())
                        .andExpect(jsonPath("$.data.sections.WORKS.items.length()").value(3))
                        .andExpect(jsonPath("$.data.sections.WORKS.hasMore").value(true))
                        .andExpect(
                                jsonPath("$.data.sections.ANNOUNCEMENTS.items[0].title")
                                        .value("Lantern Notice 1"))
                        .andExpect(
                                jsonPath("$.data.sections.SERVERS.items[0].id")
                                        .value(matchedServer.toString()))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        assertThat(preview)
                .doesNotContain(
                        "confidential canopy alias",
                        "nonmember task alias",
                        "hidden body alias",
                        "visible only in detail",
                        publicTask.toString());
        projectSearch(viewer, proof, sections, "{\"q\":\"confidential canopy alias\"}")
                .andExpect(jsonPath("$.data.sections.PROJECTS.status").value("EMPTY"))
                .andExpect(jsonPath("$.data.sections.TASKS.status").value("EMPTY"));
        projectSearch(viewer, proof, sections, "{\"q\":\"Lantern Archive\"}")
                .andExpect(
                        jsonPath("$.data.sections.PROJECTS.items[0].lifecycle").value("ARCHIVED"))
                .andExpect(
                        jsonPath("$.data.sections.TASKS.items[0].id")
                                .value(archiveTask.toString()));
        mvc.perform(
                        get("/api/v1/projects/tasks")
                                .session(viewer.session)
                                .param("q", "Lantern")
                                .param("page", "1")
                                .param("limit", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(4))
                .andExpect(jsonPath("$.data.items[0].taskId").value(latestTask.toString()));

        String detail = "/api/v1/projects/" + first + "/tasks/" + firstTask;
        mvc.perform(get(detail).session(viewer.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.projectId").value(first.toString()))
                .andExpect(jsonPath("$.data.taskId").value(firstTask.toString()));
        mvc.perform(
                        get("/api/v1/projects/" + recent + "/tasks/" + firstTask)
                                .session(viewer.session))
                .andExpect(status().isNotFound());
        mvc.perform(
                        get("/api/v1/projects/" + publicOnly + "/tasks/" + publicTask)
                                .session(viewer.session))
                .andExpect(status().isNotFound());

        jdbc.sql("UPDATE laslog.project_memberships SET ended_at=now() WHERE membership_id=:m")
                .param("m", firstMembership)
                .update();
        projectSearch(viewer, proof, sections, keyword)
                .andExpect(jsonPath("$.data.sections.TASKS.items.length()").value(3))
                .andExpect(jsonPath("$.data.sections.TASKS.hasMore").value(false))
                .andExpect(
                        jsonPath(
                                "$.data.sections.TASKS.items[*].id",
                                org.hamcrest.Matchers.not(
                                        org.hamcrest.Matchers.hasItem(firstTask.toString()))));
        projectSearch(viewer, proof, sections, "{\"q\":\"Lantern aftercare\"}")
                .andExpect(jsonPath("$.data.sections.PROJECTS.status").value("EMPTY"));
        mvc.perform(get(detail).session(viewer.session)).andExpect(status().isNotFound());
    }

    private org.springframework.test.web.servlet.ResultActions projectSearch(
            Login login, String csrf, String path, String payload) throws Exception {
        return mvc.perform(
                        post(path)
                                .session(login.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", csrf)
                                .contentType("application/json")
                                .content(payload))
                .andExpect(status().isOk());
    }

    private long projectSearchStatements(
            Login viewer,
            String csrf,
            String sections,
            String phrase,
            int projects,
            int tasks,
            boolean more)
            throws Exception {
        searchQueries.start();
        try {
            projectSearch(viewer, csrf, sections, phrase)
                    .andExpect(jsonPath("$.data.sections.PROJECTS.items.length()").value(projects))
                    .andExpect(jsonPath("$.data.sections.TASKS.items.length()").value(tasks))
                    .andExpect(jsonPath("$.data.sections.PROJECTS.hasMore").value(more))
                    .andExpect(jsonPath("$.data.sections.TASKS.hasMore").value(more));
            return searchQueries.current().stream()
                    .filter(
                            id ->
                                    id.contains(".ProjectMapper.")
                                            || id.contains(".ProjectTaskMapper."))
                    .count();
        } finally {
            searchQueries.stop();
        }
    }

    private UUID seedSearchProject(
            String name, String summary, String lifecycle, String visibility, int order) {
        UUID id = UUID.randomUUID();
        jdbc.sql(
                        """
                INSERT INTO laslog.projects
                    (project_id,name,summary,lifecycle,visibility,project_type,business_status,created_at,updated_at)
                VALUES (:id,:name,:summary,:lifecycle,:visibility,'ENGINEERING','IN_PROGRESS',
                    TIMESTAMPTZ '2020-01-01 00:00Z', TIMESTAMPTZ '2020-01-01 00:00Z' + :ordering * INTERVAL '1 second')
                """)
                .param("id", id)
                .param("name", name)
                .param("summary", summary)
                .param("lifecycle", lifecycle)
                .param("visibility", visibility)
                .param("ordering", order)
                .update();
        return id;
    }

    private UUID joinSearchProject(UUID project, UUID user) {
        UUID membership = UUID.randomUUID();
        jdbc.sql(
                        """
                INSERT INTO laslog.project_memberships(membership_id,project_id,principal_id,joined_at)
                VALUES (:membership,:project,:user,now())
                """)
                .param("membership", membership)
                .param("project", project)
                .param("user", user)
                .update();
        return membership;
    }

    private void seedSearchTask(
            UUID project, UUID task, UUID creator, String title, String description, int order) {
        jdbc.sql(
                        """
                INSERT INTO laslog.project_tasks
                    (project_id,task_id,creator_id,title,description,priority,state,created_at,updated_at)
                VALUES (:project,:task,:creator,:title,:description,1,'TODO',
                    TIMESTAMPTZ '2020-01-01 00:00Z', TIMESTAMPTZ '2020-01-01 00:00Z' + :ordering * INTERVAL '1 second')
                """)
                .param("project", project)
                .param("task", task)
                .param("creator", creator)
                .param("title", title)
                .param("description", description)
                .param("ordering", order)
                .update();
    }

    @Test
    void homeActionsOptInCombinesCurrentOwnTaskSummaryAndSixIndependentBusinessWindows()
            throws Exception {
        var caller = login();
        var other = login();
        UUID person = fixtureMember(caller), stranger = fixtureMember(other);
        UUID project = UUID.randomUUID(), membership = UUID.randomUUID(), task = UUID.randomUUID();
        jdbc.sql(
                        """
                INSERT INTO laslog.projects(project_id,name,visibility,project_type,business_status,created_at,updated_at)
                VALUES (:p,'Scope','PROJECT_PRIVATE','ENGINEERING','PREPARING',now(),now())
                """)
                .param("p", project)
                .update();
        jdbc.sql("INSERT INTO laslog.project_memberships VALUES(:m,:p,:person,now(),NULL)")
                .param("m", membership)
                .param("p", project)
                .param("person", person)
                .update();
        jdbc.sql(
                        """
                INSERT INTO laslog.project_tasks(project_id,task_id,creator_id,title,description,priority,state,deadline,created_at,updated_at)
                VALUES(:p,:task,:stranger,'Current own item','Never in preview',1,'BLOCKED',now()+interval '1 hour',now(),now())
                """)
                .param("p", project)
                .param("task", task)
                .param("stranger", stranger)
                .update();
        jdbc.sql("INSERT INTO laslog.project_task_assignments VALUES(:p,:task,:m)")
                .param("p", project)
                .param("task", task)
                .param("m", membership)
                .update();
        jdbc.sql(
                        """
                        INSERT INTO laslog.works(work_id,owner_type,owner_principal_id,
                          created_by_principal_id,title,state,ever_published,visibility,created_at,updated_at)
                        VALUES(gen_random_uuid(),'PERSONAL',:person,:person,'Private owned work',
                          'PUBLISHED',true,'PRIVATE',now(),now())
                        """)
                .param("person", person)
                .update();
        jdbc.sql(
                        """
                        WITH works AS (
                          INSERT INTO laslog.works(work_id,owner_type,project_id,created_by_principal_id,
                            title,state,ever_published,created_at,updated_at)
                          SELECT gen_random_uuid(),'PROJECT',:p,:person,kind||' project work',kind,true,now(),now()
                          FROM (VALUES ('PUBLISHED'),('ARCHIVED')) state(kind) RETURNING work_id
                        ), credits AS (
                          INSERT INTO laslog.work_attribution_requests(request_id,work_id,principal_id,type,
                            created_at,expires_at,state,initiator_id,ended_at)
                          SELECT gen_random_uuid(),work_id,:person,'CONTRIBUTOR',now(),
                            now()+interval '30 days','ACCEPTED',:stranger,now()
                          FROM works RETURNING request_id,work_id
                        )
                        INSERT INTO laslog.work_attributions(attribution_id,work_id,principal_id,type,
                          position,accepted_at,accepted_request_id)
                        SELECT gen_random_uuid(),work_id,:person,'CONTRIBUTOR',0,now(),request_id FROM credits
                        """)
                .param("p", project)
                .param("person", person)
                .param("stranger", stranger)
                .update();
        String home = "/api/v1/overview/home";
        mvc.perform(get(home).session(caller.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.sections.PROFILE.status").value("DATA"))
                .andExpect(jsonPath("$.data.sections.PROFILE.summary.projects").value(1))
                .andExpect(jsonPath("$.data.sections.PROFILE.summary.works").value(2))
                .andExpect(
                        jsonPath("$.data.sections.PROJECTS.items[0].id").value(project.toString()))
                .andExpect(
                        jsonPath(
                                        "$.data.sections.PROJECTS.items[0].project.progress.engineeringTasks.total")
                                .value(1))
                .andExpect(
                        jsonPath(
                                        "$.data.sections.PROJECTS.items[0].project.progress.engineeringTasks.completed")
                                .value(0))
                .andExpect(jsonPath("$.data.actions").doesNotExist());
        String profile = "/api/v1/profiles/" + person;
        mvc.perform(get(profile + "/community-summary").session(caller.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totals.projects").value(1))
                .andExpect(jsonPath("$.data.totals.personalWorks").value(1))
                .andExpect(jsonPath("$.data.totals.participatingWorks").value(1))
                .andExpect(jsonPath("$.data.projects[0].projectId").value(project.toString()));
        mvc.perform(get(profile + "/community-summary").session(other.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totals.projects").value(0))
                .andExpect(jsonPath("$.data.totals.personalWorks").value(0))
                .andExpect(jsonPath("$.data.totals.participatingWorks").value(0))
                .andExpect(jsonPath("$.data.works").isEmpty())
                .andExpect(jsonPath("$.data.projects").isEmpty());
        mvc.perform(get(profile + "/projects").session(other.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items").isEmpty());
        mvc.perform(get(home).session(caller.session).param("sections", "PROFILE,ACTIONS"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.data.sections.PROFILE.status").value("DATA"))
                .andExpect(jsonPath("$.data.sections.MANAGEMENT").doesNotExist())
                .andExpect(jsonPath("$.data.actions.business.groups.length()").value(6))
                .andExpect(jsonPath("$.data.actions.taskStatus").value("DATA"))
                .andExpect(jsonPath("$.data.actions.tasks.total").value(1))
                .andExpect(jsonPath("$.data.actions.tasks.dueSoon").value(1))
                .andExpect(jsonPath("$.data.actions.tasks.overdue").value(0))
                .andExpect(
                        jsonPath("$.data.actions.tasks.items[0].projectId")
                                .value(project.toString()))
                .andExpect(jsonPath("$.data.actions.tasks.items[0].taskId").value(task.toString()))
                .andExpect(jsonPath("$.data.actions.tasks.items[0].projectName").value("Scope"))
                .andExpect(jsonPath("$.data.actions.tasks.items[0].state").value("BLOCKED"))
                .andExpect(
                        jsonPath("$.data.actions.tasks.items[0].hasUnfinishedPrerequisite")
                                .value(false))
                .andExpect(jsonPath("$.data.actions.tasks.items[0].prerequisiteId").doesNotExist())
                .andExpect(jsonPath("$.data.actions.tasks.items[0].description").doesNotExist());
        final int maxFullHomePrepares = 182;
        performWithinSqlBudget(
                        "full member Home",
                        maxFullHomePrepares,
                        get(home)
                                .session(caller.session)
                                .param(
                                        "sections",
                                        "PROFILE,IDENTITIES,SERVERS,PROJECTS,WORKS,ANNOUNCEMENTS,MANAGEMENT,ACTIONS"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.sections.length()").value(7))
                .andExpect(jsonPath("$.data.sections.PROFILE.summary.works").value(2))
                .andExpect(
                        jsonPath("$.data.sections.PROJECTS.items[0].id").value(project.toString()))
                .andExpect(
                        jsonPath("$.data.sections.WORKS.items[*].title")
                                .value(
                                        org.hamcrest.Matchers.containsInAnyOrder(
                                                "Private owned work", "PUBLISHED project work")))
                .andExpect(jsonPath("$.data.actions.business.groups.length()").value(6))
                .andExpect(jsonPath("$.data.actions.tasks.items[0].taskId").value(task.toString()));
        mvc.perform(get(home).session(caller.session).param("sections", "PROFILE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.actions").doesNotExist());
        mvc.perform(get(home).session(other.session).param("sections", "ACTIONS"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.sections").isEmpty())
                .andExpect(jsonPath("$.data.actions.taskStatus").value("EMPTY"))
                .andExpect(jsonPath("$.data.actions.tasks.total").value(0));
        jdbc.sql("UPDATE laslog.project_memberships SET ended_at=now() WHERE membership_id=:m")
                .param("m", membership)
                .update();
        mvc.perform(get(home).session(caller.session).param("sections", "PROFILE,ACTIONS"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.sections.PROFILE.summary.works").value(1))
                .andExpect(jsonPath("$.data.actions.tasks.total").value(0))
                .andExpect(jsonPath("$.data.actions.tasks.items").isEmpty());
        mvc.perform(get(profile + "/community-summary").session(caller.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totals.personalWorks").value(1))
                .andExpect(jsonPath("$.data.totals.participatingWorks").value(0));
    }

    @Test
    void ownNotificationRoutesRequireCurrentRecipientAndReadOnlyOnExplicitPost() throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        UUID principal =
                mapper.findPrincipal("https://auth.example", UUID.fromString(admin.auth.getName()))
                        .id();
        UUID event = UUID.randomUUID();
        Instant now = Instant.now();
        mapper.audit(
                new PlatformJournal.Audit(
                        event,
                        "https://auth.example",
                        UUID.fromString(admin.auth.getName()),
                        "FIXTURE",
                        null,
                        "SUCCEEDED",
                        "FIXTURE",
                        null,
                        null,
                        "fixture",
                        now,
                        now.plusSeconds(3600)));
        mapper.publish(event, principal, "PLATFORM_ADMINISTRATOR_CHANGED", now);
        notifications.deliverBatch(10);
        var result =
                mvc.perform(get("/api/v1/me/notifications").session(admin.session))
                        .andExpect(status().isOk())
                        .andExpect(header().string("Cache-Control", "no-store"))
                        .andExpect(jsonPath("$.data[0].readAt").doesNotExist())
                        .andReturn();
        String notice =
                json.readTree(result.getResponse().getContentAsString())
                        .get("data")
                        .get(0)
                        .get("id")
                        .stringValue();
        mvc.perform(get("/api/v1/me/notifications/unread-count").session(admin.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value("1"));
        mvc.perform(
                        post("/api/v1/me/notifications/read-all")
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .contentType("application/json")
                                .content("{\"confirmed\":true}"))
                .andExpect(status().isForbidden());
        mvc.perform(
                        post("/api/v1/me/notifications/" + notice + "/read")
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .contentType("application/json")
                                .content("{\"confirmed\":true}"))
                .andExpect(status().isForbidden());
        mvc.perform(
                        post("/api/v1/me/notifications/" + notice + "/read")
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .contentType("application/json")
                                .content("{\"confirmed\":true}"))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/me/notifications").session(admin.session))
                .andExpect(jsonPath("$.data[0].readAt").isString());
        mvc.perform(
                        post("/api/v1/me/notifications/read-all")
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .contentType("application/json")
                                .content("{\"confirmed\":true}"))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/me/notifications/unread-count").session(admin.session))
                .andExpect(jsonPath("$.data").value("0"));
        mvc.perform(get("/api/v1/admin/notifications/status").session(admin.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.pending").value("0"));
        mvc.perform(get("/api/v1/admin/notifications/diagnostics").session(admin.session))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.data.lastRun.outcome").value("OK"))
                .andExpect(jsonPath("$.data.groups").isEmpty());
        var other = login();
        mvc.perform(get("/api/v1/me/notifications").session(other.session))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/admin/notifications/diagnostics").session(other.session))
                .andExpect(status().isForbidden());
    }

    @Test
    void numberedCommunityDirectoryCountsOnlyVisibleMatchesBeforePaging() throws Exception {
        var uri = "/api/v1/people";
        var viewer = login();
        fixtureMember(viewer);
        var visitor = login();
        var visitorId = fixtureMember(visitor);
        directoryName(visitorId, "List match later");
        jdbc.sql("UPDATE laslog.platform_profiles SET member=false WHERE principal_id=:id")
                .param("id", visitorId)
                .update();
        var first = fixtureDirectoryPerson("https://auth.example", "List match");
        var second = fixtureDirectoryPerson("https://auth.example", "List match");
        var firstLink = UUID.randomUUID();
        var visitorLink = UUID.randomUUID();
        var linkedAt = Instant.now().minusSeconds(600);
        displayTestLink(firstLink, UUID.randomUUID(), first, "PREMIUM", linkedAt);
        displayTestLink(visitorLink, UUID.randomUUID(), visitorId, "PREMIUM", linkedAt);
        jdbc.sql(
                        """
                        INSERT INTO laslog.minecraft_display_names(link_id, game_name, confirmed_at)
                        VALUES (:first, 'Builder_1', now()), (:visitor, 'PrivateVisitor', now())
                        """)
                .param("first", firstLink)
                .param("visitor", visitorLink)
                .update();
        jdbc.sql(
                        """
                        INSERT INTO laslog.profile_foreground_visits(principal_id, visited_at)
                        VALUES (:first, now() - interval '9 days'), (:visitor, now())
                        """)
                .param("first", first)
                .param("visitor", visitorId)
                .update();
        String lastActiveDate =
                jdbc.sql(
                                """
                                SELECT (visited_at AT TIME ZONE 'Asia/Shanghai')::date::text
                                FROM laslog.profile_foreground_visits WHERE principal_id=:id
                                """)
                        .param("id", first)
                        .query(String.class)
                        .single();
        jdbc.sql(
                        "INSERT INTO laslog.platform_administrators(principal_id,active,established_at) VALUES(:id,true,now())")
                .param("id", first)
                .update();
        var suspended = fixtureDirectoryPerson("https://auth.example", "List match");
        jdbc.sql("UPDATE laslog.platform_profiles SET suspended=true WHERE principal_id=:id")
                .param("id", suspended)
                .update();
        var pending = fixtureDirectoryPerson("https://auth.example", "List match");
        jdbc.sql("DELETE FROM laslog.profile_contacts WHERE principal_id=:id")
                .param("id", pending)
                .update();
        var suppressed = fixtureDirectoryPerson("https://auth.example", "List match");
        jdbc.sql("UPDATE laslog.platform_principals SET terminal=true WHERE principal_id=:id")
                .param("id", suppressed)
                .update();
        fixtureDirectoryPerson("https://other.example", "List match");
        awaitCommunityProfile(viewer, uri + "?page=1");

        var members =
                java.util.stream.Stream.of(first.toString(), second.toString()).sorted().toList();
        for (int page = 1; page <= 3; page++) {
            var expected = page <= 2 ? members.get(page - 1) : visitorId.toString();
            var result =
                    mvc.perform(
                                    get(uri).session(viewer.session)
                                            .param("q", "list MATCH")
                                            .param("sort", "NAME_ASC")
                                            .param("page", Integer.toString(page))
                                            .param("limit", "1"))
                            .andExpect(status().isOk())
                            .andExpect(header().string("Cache-Control", "no-store"))
                            .andExpect(jsonPath("$.data.total").value(3))
                            .andExpect(jsonPath("$.data.items.length()").value(1))
                            .andExpect(jsonPath("$.data.items[0].principalId").value(expected))
                            .andExpect(
                                    jsonPath("$.data.items[0].administrator")
                                            .value(expected.equals(first.toString())))
                            .andExpect(jsonPath("$.data.items[0].qq").doesNotHaveJsonPath())
                            .andExpect(jsonPath("$.data.items[0].bio").doesNotHaveJsonPath())
                            .andExpect(
                                    jsonPath("$.data.items[0].minecraftAccounts")
                                            .doesNotHaveJsonPath())
                            .andExpect(jsonPath("$.data.nextCursor").doesNotHaveJsonPath())
                            .andExpect(jsonPath("$.data.totalPages").doesNotHaveJsonPath());
            if (expected.equals(first.toString())) {
                result.andExpect(
                                jsonPath("$.data.items[0].activity.defaultGameName")
                                        .value("Builder_1"))
                        .andExpect(
                                jsonPath("$.data.items[0].activity.lastActive.unit").value("DATE"))
                        .andExpect(
                                jsonPath("$.data.items[0].activity.lastActive.date")
                                        .value(lastActiveDate))
                        .andExpect(
                                jsonPath("$.data.items[0].activity.lastActive.amount")
                                        .doesNotHaveJsonPath());
            } else {
                result.andExpect(jsonPath("$.data.items[0].activity").doesNotHaveJsonPath());
            }
        }
        mvc.perform(
                        get(uri).session(viewer.session)
                                .param("q", "List match")
                                .param("relationship", "MEMBER")
                                .param("page", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(2));
        mvc.perform(
                        get(uri).session(viewer.session)
                                .param("q", "List match")
                                .param("relationship", "VISITOR")
                                .param("page", "2147483647")
                                .param("limit", "100"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.items").isEmpty());
        mvc.perform(get(uri).session(viewer.session).param("page", "1").param("q", "@not-listed"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(0))
                .andExpect(jsonPath("$.data.items").isEmpty());
        mvc.perform(get(uri).session(viewer.session).param("limit", "1").param("q", "List match"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.nextCursor").isString())
                .andExpect(jsonPath("$.data.total").doesNotHaveJsonPath());
        mvc.perform(get(uri).session(visitor.session).param("page", "1"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.data").doesNotHaveJsonPath());
        mvc.perform(get(uri).param("page", "1")).andExpect(status().isUnauthorized());
        jdbc.sql(
                        """
                DELETE FROM laslog.profile_contacts
                WHERE principal_id=(SELECT p.principal_id FROM laslog.platform_principals p WHERE subject=:subject)
                """)
                .param("subject", UUID.fromString(viewer.auth.getName()))
                .update();
        mvc.perform(get(uri).session(viewer.session).param("page", "1"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("PROFILE_INITIALIZATION_REQUIRED"));
    }

    @Test
    void numberedCommunityDirectoryRejectsMixedDuplicateAndMalformedParameters() throws Exception {
        var viewer = login();
        fixtureMember(viewer);
        var uri = "/api/v1/people";
        mvc.perform(get(uri).session(viewer.session).param("page", "1").param("cursor", ""))
                .andExpect(status().isBadRequest());
        mvc.perform(get(uri).session(viewer.session).param("page", "1", "2"))
                .andExpect(status().isBadRequest());
        mvc.perform(get(uri).session(viewer.session).param("sort", "NAME_ASC"))
                .andExpect(status().isBadRequest());
        for (String malformed : List.of("", "0", "01", "+1", "2147483648")) {
            mvc.perform(get(uri).session(viewer.session).param("page", malformed))
                    .andExpect(status().isUnprocessableEntity());
        }
        mvc.perform(get(uri).session(viewer.session).param("page", "1").param("limit", "101"))
                .andExpect(status().isUnprocessableEntity());
    }

    private UUID fixtureDirectoryPerson(String issuer, String name) {
        var id = UUID.randomUUID();
        mapper.ensurePrincipal(new EntryMapper.Principal(id, issuer, UUID.randomUUID(), false));
        mapper.insertProfile(id, Instant.now(), true);
        org.las.log.test.PeopleFixtures.ready(jdbc, id);
        directoryName(id, name);
        return id;
    }

    private void directoryName(UUID id, String name) {
        jdbc.sql(
                        "UPDATE laslog.platform_profiles SET display_name=:name, profile_updated_at=now() WHERE principal_id=:id")
                .param("name", name)
                .param("id", id)
                .update();
    }

    @Test
    void managedMemberUsesExactLocalTargetAndRemainsSeparateFromCommunityDisclosure()
            throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        UUID administrator =
                mapper.findPrincipal("https://auth.example", UUID.fromString(admin.auth.getName()))
                        .id();
        var viewer = login();
        fixtureMember(viewer);
        var target = login();
        UUID id = fixtureMember(target);
        String exact = "/api/v1/admin/people/" + id;
        mvc.perform(get(exact)).andExpect(status().isUnauthorized());
        mvc.perform(get(exact).session(viewer.session)).andExpect(status().isForbidden());
        mvc.perform(get(exact + "/games").session(viewer.session))
                .andExpect(status().isForbidden());
        mvc.perform(get(exact + "?principalId=" + administrator).session(admin.session))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/admin/people/" + target.auth.getName()).session(admin.session))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/admin/people/me").session(admin.session))
                .andExpect(jsonPath("$.data.person.principalId").value(administrator.toString()))
                .andExpect(jsonPath("$.data.platformAppointment").value(true));
        var before =
                mvc.perform(get(exact).session(admin.session))
                        .andExpect(status().isOk())
                        .andExpect(header().string("Cache-Control", "no-store"))
                        .andExpect(jsonPath("$.data.person.principalId").value(id.toString()))
                        .andExpect(jsonPath("$.data.person.relationship").value("MEMBER"))
                        .andExpect(jsonPath("$.data.person.suspended").value(false))
                        .andExpect(jsonPath("$.data.person.qq").doesNotHaveJsonPath())
                        .andExpect(jsonPath("$.data.person.bio").doesNotHaveJsonPath())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        assertThat(before).doesNotContain(target.auth.getName(), "https://auth.example");
        awaitCommunityProfile(viewer, "/api/v1/profiles/" + id);
        recent(admin);
        var suspension = governance.accessImpact(actor(admin), id, "SUSPEND");
        mvc.perform(
                        post("/api/v1/admin/platform-access/" + id)
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .contentType("application/json")
                                .content(accessBody(suspension)))
                .andExpect(status().isOk());
        mvc.perform(get(exact).session(admin.session))
                .andExpect(jsonPath("$.data.person.suspended").value(true))
                .andExpect(jsonPath("$.data.person.relationship").value("MEMBER"));
        mvc.perform(get("/api/v1/profiles/" + id).session(viewer.session))
                .andExpect(status().isNotFound());
        mvc.perform(get(exact + "/games").session(admin.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items").isEmpty());
        mvc.perform(get(exact + "/connections").session(admin.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items").isEmpty());
    }

    @Test
    void managedMemberWindowsCannotSwapTargetsAndOnlyReadAuthorizedDomainFacts() throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        UUID id = fixtureMember(login());
        UUID other = fixtureMember(login());
        String path = "/api/v1/admin/people/" + id;
        var game = UUID.randomUUID();
        jdbc.sql(
                        """
                INSERT INTO laslog.minecraft_identity_links
                    (link_id,mode,identity_uuid,principal_id,created_at,state)
                VALUES(gen_random_uuid(),'PREMIUM',:game,:id,now(),'ACTIVE'),
                    (gen_random_uuid(),'OFFLINE',gen_random_uuid(),:id,now()-interval '1 second','ACTIVE')
                """)
                .param("game", game)
                .param("id", id)
                .update();
        var page =
                mvc.perform(get(path + "/games").param("limit", "1").session(admin.session))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.data.items[0].mode").value("PREMIUM"))
                        .andExpect(jsonPath("$.data.items[0].identityUuid").doesNotHaveJsonPath())
                        .andExpect(jsonPath("$.data.items[0].linkRef").doesNotHaveJsonPath())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        assertThat(page).doesNotContain(game.toString());
        String cursor = json.readTree(page).path("data").path("nextCursor").stringValue();
        mvc.perform(
                        get("/api/v1/admin/people/" + other + "/games")
                                .param("limit", "1")
                                .param("cursor", cursor)
                                .session(admin.session))
                .andExpect(status().isBadRequest());
        mvc.perform(
                        get(path + "/connections")
                                .param("limit", "1")
                                .param("cursor", cursor)
                                .session(admin.session))
                .andExpect(status().isBadRequest());
        mvc.perform(
                        get(path + "/games")
                                .param("limit", "1")
                                .param("cursor", cursor)
                                .session(admin.session))
                .andExpect(jsonPath("$.data.items[0].mode").value("OFFLINE"));

        UUID project = UUID.randomUUID();
        jdbc.sql(
                        """
                INSERT INTO laslog.projects(project_id,name,summary,visibility,created_at,updated_at)
                VALUES(:id,'Bounded project','Private project text','PROJECT_PRIVATE',now(),now())
                """)
                .param("id", project)
                .update();
        jdbc.sql(
                        """
                INSERT INTO laslog.project_memberships(membership_id,project_id,principal_id,joined_at)
                VALUES(gen_random_uuid(),:project,:person,now())
                """)
                .param("project", project)
                .param("person", id)
                .update();
        jdbc.sql(
                        """
                INSERT INTO laslog.project_owners(project_id,principal_id,established_at)
                VALUES(:project,:person,now())
                """)
                .param("project", project)
                .param("person", id)
                .update();
        mvc.perform(get(path + "/projects").session(admin.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].projectId").value(project.toString()))
                .andExpect(jsonPath("$.data.items[0].owner").value(true))
                .andExpect(jsonPath("$.data.items[0].participant").value(true))
                .andExpect(jsonPath("$.data.items[0].summary").doesNotHaveJsonPath());
        UUID work = UUID.randomUUID();
        UUID privateWork = UUID.randomUUID();
        jdbc.sql(
                        """
                INSERT INTO laslog.works(work_id,owner_type,owner_principal_id,created_by_principal_id,
                   title,body,state,ever_published,visibility,created_at,updated_at)
                VALUES(:work,'PERSONAL',:person,:person,'Current published work','Private work body',
                       'PUBLISHED',true,'MEMBER_VISIBLE',now(),now()),
                      (:private,'PERSONAL',:person,:person,'Private draft','Private work body',
                       'DRAFT',false,'PRIVATE',now(),now())
                """)
                .param("work", work)
                .param("private", privateWork)
                .param("person", id)
                .update();
        jdbc.sql(
                        """
                INSERT INTO laslog.work_changes(event_id,work_id,owner_type,owner_id,actor_id,action,
                    outcome,state_before,state_after,occurred_at,retain_until)
                VALUES(gen_random_uuid(),:work,'PERSONAL',:person,:person,'WORK_PUBLISHED',
                  'SUCCEEDED','DRAFT','PUBLISHED',now(),now()+interval '1 day')
                """)
                .param("work", work)
                .param("person", other)
                .update();
        mvc.perform(get(path + "/works").session(admin.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items").isEmpty());
        mvc.perform(get("/api/v1/admin/people/" + other + "/works").session(admin.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].workId").value(work.toString()))
                .andExpect(jsonPath("$.data.items[0].publishedBy").value(true))
                .andExpect(jsonPath("$.data.items[0].body").doesNotHaveJsonPath());

        jdbc.sql("UPDATE laslog.platform_principals SET terminal=true WHERE principal_id=:id")
                .param("id", id)
                .update();
        mvc.perform(get(path).session(admin.session)).andExpect(status().isNotFound());
        mvc.perform(get(path + "/games").session(admin.session)).andExpect(status().isNotFound());
    }

    @Test
    void
            platformSuspensionBlocksProtectedUseKeepsLogoutAvailableAndRestoresWithoutChangingMembership()
                    throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        recent(admin);
        var target = login();
        UUID id = fixtureMember(target);
        var preview = governance.accessImpact(actor(admin), id, "SUSPEND");
        String body = accessBody(preview);
        mvc.perform(
                        post("/api/v1/admin/platform-access/" + id)
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.suspended").value(true));
        for (String path :
                new String[] {
                    "/api/auth/session",
                    "/api/auth/recent-password",
                    "/api/v1/entry-state",
                    "/api/v1/me/notifications"
                })
            mvc.perform(get(path).session(target.session))
                    .andExpect(status().isForbidden())
                    .andExpect(header().doesNotExist("X-Laslog-Login-Context"))
                    .andExpect(jsonPath("$.error.code").value("PLATFORM_ACCESS_SUSPENDED"));
        assertThat(target.session.isInvalid()).isFalse();
        mvc.perform(get("/api/auth/csrf").session(target.session))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist("X-Laslog-Login-Context"));
        var restoration = governance.accessImpact(actor(admin), id, "RESTORE_ACCESS");
        mvc.perform(
                        post("/api/v1/admin/platform-access/" + id)
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .contentType("application/json")
                                .content(accessBody(restoration)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.member").value(true));
        mvc.perform(get("/api/auth/session").session(target.session)).andExpect(status().isOk());
        mvc.perform(get("/api/v1/entry-state").session(target.session))
                .andExpect(jsonPath("$.data.relationship").value("MEMBER"));
        governance.changeAccess(
                actor(admin),
                id,
                "SUSPEND",
                "suspend again",
                true,
                governance.accessImpact(actor(admin), id, "SUSPEND").revision(),
                governance.accessImpact(actor(admin), id, "SUSPEND").impactDigest(),
                "suspend");
        mvc.perform(
                        post("/api/auth/logout")
                                .session(target.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(target.session)))
                .andExpect(status().isSeeOther());
        assertThat(target.session.isInvalid()).isTrue();
    }

    @Test
    void demotionPreviewDoesNotMutateAndExplicitPostChecksPasswordOriginFieldsAndDigest()
            throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        var target = login();
        UUID id = fixtureMember(target);
        mvc.perform(
                        get("/api/v1/admin/platform-access/" + id + "/impact")
                                .param("action", "DEMOTE")
                                .session(target.session))
                .andExpect(status().isForbidden());
        var result =
                mvc.perform(
                                get("/api/v1/admin/platform-access/" + id + "/impact")
                                        .param("action", "DEMOTE")
                                        .session(admin.session))
                        .andExpect(status().isOk())
                        .andExpect(header().string("Cache-Control", "no-store"))
                        .andExpect(jsonPath("$.data.impacts[0].effect").value("END_MEMBERSHIP"))
                        .andReturn();
        assertThat(mapper.profile(id).member()).isTrue();
        var preview = governance.accessImpact(actor(admin), id, "DEMOTE");
        String body = accessBody(preview);
        mvc.perform(
                        post("/api/v1/admin/platform-access/" + id)
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("RECENT_AUTHENTICATION_REQUIRED"));
        recent(admin);
        mvc.perform(
                        post("/api/v1/admin/platform-access/" + id)
                                .session(admin.session)
                                .header("Origin", "https://evil.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isForbidden());
        mvc.perform(
                        post("/api/v1/admin/platform-access/" + id)
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isForbidden());
        mvc.perform(
                        post("/api/v1/admin/platform-access/" + id)
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .contentType("application/json")
                                .content(
                                        body.replace(
                                                "\"confirmed\":true",
                                                "\"confirmed\":true,\"administrator\":true")))
                .andExpect(status().isBadRequest());
        mvc.perform(
                        post("/api/v1/admin/platform-access/" + id)
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .contentType("application/json")
                                .content(body.replace(preview.impactDigest(), "a".repeat(64))))
                .andExpect(status().isPreconditionFailed());
        mvc.perform(
                        post("/api/v1/admin/platform-access/" + id)
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.member").value(false));
        mvc.perform(get("/api/v1/entry-state").session(target.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.relationship").value("VISITOR"));
        assertThat(result.getResponse().getContentAsString())
                .doesNotContain("fixture-access", "fixture-secret");
    }

    @Test
    void lastAdministratorImpactMayBeInspectedButMutationCannotRemoveUsability() throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        recent(admin);
        UUID id =
                mapper.findPrincipal("https://auth.example", UUID.fromString(admin.auth.getName()))
                        .id();
        var preview = governance.accessImpact(actor(admin), id, "SUSPEND");
        mvc.perform(
                        post("/api/v1/admin/platform-access/" + id)
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .contentType("application/json")
                                .content(accessBody(preview)))
                .andExpect(status().isConflict());
        assertThat(mapper.profile(id).suspended()).isFalse();
        assertThat(admin.session.isInvalid()).isFalse();
    }

    @Test
    void ownProfileVisitorEditUsesStableStrongEtagAndNeverChangesSsoIdentityOrEntry()
            throws Exception {
        var user = login();
        UUID id = fixtureMember(user);
        jdbc.sql("UPDATE laslog.platform_profiles SET member=false WHERE principal_id=:id")
                .param("id", id)
                .update();
        var first =
                mvc.perform(get("/api/v1/me/profile").session(user.session))
                        .andExpect(status().isOk())
                        .andExpect(header().string("ETag", "\"v0\""))
                        .andExpect(header().string("Cache-Control", "no-store"))
                        .andExpect(header().exists("X-Request-Id"))
                        .andExpect(jsonPath("$.requestId").doesNotExist())
                        .andExpect(
                                jsonPath("$.data.displayName")
                                        .value(org.hamcrest.Matchers.nullValue()))
                        .andExpect(jsonPath("$.data.bio").doesNotExist())
                        .andReturn();
        var again =
                mvc.perform(get("/api/v1/me/profile").session(user.session))
                        .andExpect(status().isOk())
                        .andReturn();
        assertThat(again.getResponse().getContentAsString())
                .isEqualTo(first.getResponse().getContentAsString());
        mvc.perform(
                        put("/api/v1/me/profile")
                                .session(user.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(user.session))
                                .header("If-Match", "\"v0\"")
                                .contentType("application/json")
                                .content(
                                        "{\"displayName\":\"LASLOG 名字\",\"bio\":\"本人简介\",\"confirmed\":true}"))
                .andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"v1\""))
                .andExpect(jsonPath("$.data.displayName").value("LASLOG 名字"))
                .andExpect(jsonPath("$.data.revision").value("1"))
                .andExpect(jsonPath("$.requestId").doesNotExist());
        mvc.perform(get("/api/auth/session").session(user.session))
                .andExpect(jsonPath("$.user.username").value("Fixture"));
        mvc.perform(get("/api/v1/entry-state").session(user.session))
                .andExpect(jsonPath("$.data.relationship").value("VISITOR"))
                .andExpect(jsonPath("$.data.administrator").value(false));
        mvc.perform(
                        put("/api/v1/me/profile")
                                .session(user.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(user.session))
                                .header("If-Match", "\"v1\"")
                                .contentType("application/json")
                                .content("{\"displayName\":null,\"bio\":null,\"confirmed\":true}"))
                .andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"v2\""))
                .andExpect(jsonPath("$.data.displayName").value(org.hamcrest.Matchers.nullValue()));
    }

    @Test
    void invitationHistoryProtectsCredentialsAndKeepsEstablishedRelationshipOnRevoke()
            throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        var member = login();
        fixtureMember(member);
        var guest = login();
        String base = "/api/v1/admin/invitations";
        mvc.perform(get(base)).andExpect(status().isUnauthorized());
        mvc.perform(get(base).session(member.session)).andExpect(status().isForbidden());
        mvc.perform(get(base).param("token", "not-a-query-field").session(admin.session))
                .andExpect(status().isBadRequest());
        var scoped = issueHistoryFixture(admin, "history-first", "BASIC_VISITOR", 2);
        var recent = issueHistoryFixture(admin, "history-second", "MEMBER_INVITATION", 1);
        String id = scoped.get("invitationId").stringValue();
        String token = scoped.get("token").stringValue();
        String other = recent.get("invitationId").stringValue();
        String creator =
                mapper.findPrincipal("https://auth.example", UUID.fromString(admin.auth.getName()))
                        .id()
                        .toString();
        var first =
                mvc.perform(
                                get(base)
                                        .param("limit", "1")
                                        .param("issuerPrincipalId", creator)
                                        .session(admin.session))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.data.items[0].invitationId").value(other))
                        .andExpect(jsonPath("$.data.items[0].token").doesNotExist())
                        .andReturn()
                        .getResponse();
        assertThat(first.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(first.getContentAsString())
                .doesNotContain(token, "tokenDigest", "keyId", "idempotencyKey");
        String cursor =
                json.readTree(first.getContentAsString())
                        .get("data")
                        .get("nextCursor")
                        .stringValue();
        mvc.perform(
                        get(base)
                                .param("limit", "1")
                                .param("issuerPrincipalId", creator)
                                .param("cursor", cursor)
                                .session(admin.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].invitationId").value(id));
        mvc.perform(
                        get(base)
                                .param("limit", "1")
                                .param("kind", "BASIC_VISITOR")
                                .param("cursor", cursor)
                                .session(admin.session))
                .andExpect(status().isBadRequest());
        mvc.perform(
                        get(base)
                                .param("kind", "BASIC_VISITOR")
                                .param("createdFrom", "2000-01-01T00:00:00Z")
                                .param("createdBefore", "2099-01-01T00:00:00Z")
                                .session(admin.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(1));
        String redemption = base + "/" + id + "/redemptions";
        mvc.perform(get(redemption).session(member.session)).andExpect(status().isForbidden());
        mvc.perform(
                        post("/api/v1/invitations/redeem")
                                .session(guest.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(guest.session))
                                .contentType("application/json")
                                .content("{\"token\":\"" + token + "\",\"confirmed\":true}"))
                .andExpect(status().isOk());
        String guestId =
                mapper.findPrincipal("https://auth.example", UUID.fromString(guest.auth.getName()))
                        .id()
                        .toString();
        mvc.perform(get(redemption).session(admin.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].recipientPrincipalId").value(guestId))
                .andExpect(jsonPath("$.data.items[0].activationState").value("NONE"));
        mvc.perform(
                        post(base + "/" + id + "/revoke")
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session)))
                .andExpect(status().isNoContent());
        var revoked =
                mvc.perform(get(redemption).session(admin.session))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.data.invitation.state").value("REVOKED"))
                        .andExpect(
                                jsonPath("$.data.invitation.revokedByPrincipalId").value(creator))
                        .andExpect(jsonPath("$.data.items[0].relationship").value("VISITOR"))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        assertThat(revoked)
                .doesNotContain(token, "tokenDigest", guest.auth.getName(), "qq", "packageDigest");
        mvc.perform(get("/api/v1/entry-state").session(guest.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.relationship").value("VISITOR"));
        mvc.perform(get(base).param("state", "REVOKED").session(admin.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].invitationId").value(id));
    }

    private tools.jackson.databind.JsonNode issueHistoryFixture(
            Login admin, String key, String kind, int maximum) throws Exception {
        var response =
                mvc.perform(
                                post("/api/v1/admin/invitations")
                                        .session(admin.session)
                                        .header("Origin", "https://log.example")
                                        .header("X-CSRF-TOKEN", proof(admin.session))
                                        .header("Idempotency-Key", key)
                                        .contentType("application/json")
                                        .content(
                                                "{\"kind\":\""
                                                        + kind
                                                        + "\",\"lifetimeDays\":7,\"maxRedemptions\":"
                                                        + maximum
                                                        + "}"))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse();
        return json.readTree(response.getContentAsString()).get("data");
    }

    @Test
    void visitorHistoryFiltersScopeStateAndDeadlineWithoutMistakingOverlapForAdmission()
            throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        var member = login();
        UUID owner = fixtureMember(member),
                scope = UUID.randomUUID(),
                otherScope = UUID.randomUUID();
        var duplicate = UUID.randomUUID();
        var now = java.time.OffsetDateTime.now(java.time.ZoneOffset.UTC);
        for (var values :
                List.of(
                        new Object[] {duplicate, scope, now.plusDays(1)},
                        new Object[] {UUID.randomUUID(), scope, now.plusDays(3)},
                        new Object[] {UUID.randomUUID(), scope, now.minusDays(1)},
                        new Object[] {UUID.randomUUID(), otherScope, now.plusDays(1)})) {
            jdbc.sql(
                            """
                    INSERT INTO laslog.visitor_access_assignments(assignment_id,principal_id,capability,scope_type,scope_id,created_at,expires_at,state)
                    VALUES (:id,:p,'poll.read','POLL',:scope,:created,:expires,'ACTIVE')
                    """)
                    .param("id", values[0])
                    .param("p", owner)
                    .param("scope", values[1])
                    .param("created", now.minusDays(2))
                    .param("expires", values[2])
                    .update();
        }
        String path = "/api/v1/admin/visitor-assignments";
        mvc.perform(get(path).session(member.session)).andExpect(status().isForbidden());
        mvc.perform(get(path).session(admin.session).param("scopeId", scope.toString()))
                .andExpect(status().isBadRequest());
        var body =
                mvc.perform(
                                get(path)
                                        .session(admin.session)
                                        .param("principalId", owner.toString())
                                        .param("scopeType", "POLL")
                                        .param("scopeId", scope.toString())
                                        .param("capability", "poll.read")
                                        .param("state", "ACTIVE")
                                        .param("term", "FINITE")
                                        .param(
                                                "expiresBefore",
                                                Instant.now().plusSeconds(172800).toString()))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.data.items.length()").value(1))
                        .andExpect(
                                jsonPath("$.data.items[0].assignmentId")
                                        .value(duplicate.toString()))
                        .andExpect(jsonPath("$.data.items[0].otherActiveSources").value(1))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        assertThat(body)
                .doesNotContain(member.auth.getName(), "issuer", "subject", "reason", "ALLOW");
        mvc.perform(
                        get(path)
                                .session(admin.session)
                                .param("scopeType", "POLL")
                                .param("scopeId", scope.toString())
                                .param("state", "EXPIRED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(1));
    }

    @Test
    void profileMutationRequiresCurrentEtagOriginCsrfAndStrictOwnFields() throws Exception {
        var user = login();
        fixtureMember(user);
        String valid = "{\"displayName\":\"name\",\"bio\":null,\"confirmed\":true}";
        mvc.perform(
                        put("/api/v1/me/profile")
                                .session(user.session)
                                .header("Origin", "https://log.example")
                                .header("If-Match", "\"v0\"")
                                .contentType("application/json")
                                .content(valid))
                .andExpect(status().isForbidden());
        mvc.perform(
                        put("/api/v1/me/profile")
                                .session(user.session)
                                .header("Origin", "https://evil.example")
                                .header("X-CSRF-TOKEN", proof(user.session))
                                .header("If-Match", "\"v0\"")
                                .contentType("application/json")
                                .content(valid))
                .andExpect(status().isForbidden());
        mvc.perform(
                        put("/api/v1/me/profile")
                                .session(user.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(user.session))
                                .contentType("application/json")
                                .content(valid))
                .andExpect(status().isPreconditionRequired());
        for (String expected : new String[] {"\"v1\"", "W/\"v0\"", "*"})
            mvc.perform(
                            put("/api/v1/me/profile")
                                    .session(user.session)
                                    .header("Origin", "https://log.example")
                                    .header("X-CSRF-TOKEN", proof(user.session))
                                    .header("If-Match", expected)
                                    .contentType("application/json")
                                    .content(valid))
                    .andExpect(status().isPreconditionFailed())
                    .andExpect(jsonPath("$.error.code").value("VERSION_CONFLICT"));
        for (String body :
                new String[] {
                    "{\"displayName\":\"name\",\"confirmed\":true}",
                    "{\"displayName\":null,\"bio\":null}",
                    "{\"displayName\":5,\"bio\":null,\"confirmed\":true}",
                    "{\"displayName\":null,\"bio\":null,\"confirmed\":null}",
                    "{\"displayName\":null,\"bio\":null,\"confirmed\":true,\"principalId\":\""
                            + UUID.randomUUID()
                            + "\"}"
                })
            mvc.perform(
                            put("/api/v1/me/profile")
                                    .session(user.session)
                                    .header("Origin", "https://log.example")
                                    .header("X-CSRF-TOKEN", proof(user.session))
                                    .header("If-Match", "\"v0\"")
                                    .contentType("application/json")
                                    .content(body))
                    .andExpect(status().isBadRequest());
        mvc.perform(
                        put("/api/v1/me/profile")
                                .session(user.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(user.session))
                                .header("If-Match", "\"v0\"")
                                .contentType("application/json")
                                .content(
                                        "{\"displayName\":\""
                                                + "x".repeat(65)
                                                + "\",\"bio\":null,\"confirmed\":true}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"));
        mvc.perform(get("/api/v1/me/profile").session(user.session))
                .andExpect(header().string("ETag", "\"v0\""));
    }

    @Test
    void profileRouteDoesNotCreateUnenteredAccountAndRejectsSuspendedOrUnavailableTargets()
            throws Exception {
        var unentered = login();
        mvc.perform(get("/api/v1/me/profile").session(unentered.session))
                .andExpect(status().isForbidden());
        assertThat(
                        jdbc.sql("SELECT count(*) FROM laslog.platform_profiles")
                                .query(Long.class)
                                .single())
                .isZero();
        var user = login();
        UUID id = fixtureMember(user);
        var viewer = login();
        fixtureMember(viewer);
        awaitCommunityProfile(viewer, "/api/v1/profiles/" + id);
        mvc.perform(get("/api/v1/profiles/" + id).session(viewer.session))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist("ETag"))
                .andExpect(jsonPath("$.data.qq").value("123456"));
        mvc.perform(get("/api/v1/people").session(viewer.session))
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath(
                                "$.data.items[*].principalId",
                                org.hamcrest.Matchers.hasItem(id.toString())));
        jdbc.sql("UPDATE laslog.platform_profiles SET suspended=true WHERE principal_id=:id")
                .param("id", id)
                .update();
        mvc.perform(get("/api/v1/me/profile").session(user.session))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("PLATFORM_ACCESS_SUSPENDED"));
        assertThat(user.session.isInvalid()).isFalse();
        mvc.perform(get("/api/auth/csrf").session(user.session)).andExpect(status().isOk());
        for (UUID target : List.of(id, UUID.randomUUID())) {
            mvc.perform(get("/api/v1/profiles/" + target).session(unentered.session))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error.code").value("ACCESS_DENIED"));
            mvc.perform(get("/api/v1/profiles/" + target).session(viewer.session))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("RESOURCE_NOT_FOUND"));
        }
    }

    @Test
    void profileActivityRejectsUnauthorizedViewersAndEmbargoesPrivateFields() throws Exception {
        var target = login();
        UUID principal = fixtureMember(target);
        String profile = "/api/v1/profiles/" + principal;
        var viewer = login();
        UUID viewerId = fixtureMember(viewer);
        var pending = login();
        mapper.ensurePrincipal(
                new EntryMapper.Principal(
                        UUID.randomUUID(),
                        "https://auth.example",
                        UUID.fromString(pending.auth.getName()),
                        false));
        mapper.insertProfile(
                mapper.findPrincipal(
                                "https://auth.example", UUID.fromString(pending.auth.getName()))
                        .id(),
                Instant.now(),
                true);
        var visit = "/api/v1/me/foreground-visit";
        mvc.perform(get(profile)).andExpect(status().isUnauthorized());
        mvc.perform(post(visit).session(target.session).header("Origin", "https://log.example"))
                .andExpect(status().isForbidden());
        mvc.perform(
                        post(visit)
                                .session(pending.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(pending.session)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("PROFILE_INITIALIZATION_REQUIRED"));

        String csrf = proof(target.session);
        mvc.perform(
                        post(visit + "?page=/private")
                                .session(target.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", csrf))
                .andExpect(status().isBadRequest());
        mvc.perform(
                        post(visit)
                                .session(target.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", csrf)
                                .content("{}"))
                .andExpect(status().isBadRequest());
        awaitCommunityProfile(viewer, profile);
        mvc.perform(get(profile).session(viewer.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.activity").doesNotExist());

        try (var tasks = java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor()) {
            var requests =
                    java.util.stream.IntStream.range(0, 3)
                            .mapToObj(
                                    i ->
                                            tasks.submit(
                                                    () ->
                                                            mvc.perform(
                                                                            post(visit)
                                                                                    .session(
                                                                                            target.session)
                                                                                    .header(
                                                                                            "Origin",
                                                                                            "https://log.example")
                                                                                    .header(
                                                                                            "X-CSRF-TOKEN",
                                                                                            csrf))
                                                                    .andExpect(
                                                                            status().isNoContent())))
                            .toList();
            for (var request : requests) request.get();
        }
        var stamp =
                jdbc.sql(
                                "SELECT visited_at FROM laslog.profile_foreground_visits WHERE principal_id=:id")
                        .param("id", principal)
                        .query(java.time.OffsetDateTime.class)
                        .single();
        mvc.perform(
                        post(visit)
                                .session(target.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", csrf))
                .andExpect(status().isNoContent());
        assertThat(
                        jdbc.sql(
                                        "SELECT visited_at FROM laslog.profile_foreground_visits WHERE principal_id=:id")
                                .param("id", principal)
                                .query(java.time.OffsetDateTime.class)
                                .single())
                .isEqualTo(stamp);
        mvc.perform(get(profile).session(viewer.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.activity.lastActive.unit").value("MINUTE"))
                .andExpect(jsonPath("$.data.activity.lastActive.amount").value(0))
                .andExpect(jsonPath("$.data.activity.playtimeSeconds").doesNotExist());
        jdbc.sql(
                        "UPDATE laslog.profile_foreground_visits SET visited_at=visited_at-interval '6 days' WHERE principal_id=:id")
                .param("id", principal)
                .update();
        mvc.perform(get(profile).session(viewer.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.activity.lastActive.unit").value("DAY"))
                .andExpect(jsonPath("$.data.activity.lastActive.amount").value(6));
        jdbc.sql(
                        "UPDATE laslog.profile_foreground_visits SET visited_at=visited_at-interval '1 day' WHERE principal_id=:id")
                .param("id", principal)
                .update();
        mvc.perform(get(profile).session(viewer.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.activity.lastActive.unit").value("DATE"))
                .andExpect(
                        jsonPath("$.data.activity.lastActive.date")
                                .value(
                                        stamp.minusDays(7)
                                                .atZoneSameInstant(
                                                        java.time.ZoneId.of("Asia/Shanghai"))
                                                .toLocalDate()
                                                .toString()))
                .andExpect(jsonPath("$.data.activity.lastActive.amount").doesNotExist());
        mvc.perform(
                        post(visit)
                                .session(target.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", csrf))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/people").session(viewer.session))
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath(
                                "$.data.items[*].activity.lastActive.amount",
                                org.hamcrest.Matchers.hasItem(0)))
                .andExpect(jsonPath("$.data.items[*].qq").isEmpty());
        jdbc.sql("UPDATE laslog.platform_profiles SET member=false WHERE principal_id=:id")
                .param("id", viewerId)
                .update();
        mvc.perform(get(profile).session(viewer.session)).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/people").session(viewer.session))
                .andExpect(status().isForbidden());
        mvc.perform(
                        post(visit)
                                .session(viewer.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(viewer.session)))
                .andExpect(status().isNoContent());
    }

    @Test
    void managementOverviewHonorsSelectionExactScopeAndRevocation() throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        recent(admin);
        UUID managed = server(admin);
        server(admin);
        var scoped = login();
        UUID holder = fixtureMember(scoped);
        var appointment =
                servers.assign(
                        actor(admin),
                        managed,
                        holder,
                        null,
                        "scoped overview",
                        true,
                        "\"v0\"",
                        "assign");
        var projectOwner = login();
        UUID owner = fixtureMember(projectOwner);
        UUID project = UUID.randomUUID();
        jdbc.sql(
                        "INSERT INTO laslog.projects(project_id,name,created_at,updated_at) VALUES(:p,'Managed project',now(),now())")
                .param("p", project)
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.project_memberships(membership_id,project_id,principal_id,joined_at) VALUES(:m,:p,:u,now())")
                .param("m", UUID.randomUUID())
                .param("p", project)
                .param("u", owner)
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.project_owners(project_id,principal_id,established_at) VALUES(:p,:u,now())")
                .param("p", project)
                .param("u", owner)
                .update();
        var visitor = login();
        UUID visitorId = fixtureMember(visitor);
        jdbc.sql("UPDATE laslog.platform_profiles SET member=false WHERE principal_id=:id")
                .param("id", visitorId)
                .update();
        String base = "/api/v1/overview/management";
        mvc.perform(get(base)).andExpect(status().isUnauthorized());
        mvc.perform(get(base).session(projectOwner.session)).andExpect(status().isForbidden());
        mvc.perform(get(base).session(visitor.session)).andExpect(status().isForbidden());
        for (String query :
                List.of(
                        "sections=TOTALS,TOTALS",
                        "sections=TOTALS&sections=PENDING",
                        "sections=TOTALS,",
                        "sections=",
                        "sections=UNKNOWN",
                        "sections=TOTALS&serverId=" + managed))
            mvc.perform(get(java.net.URI.create(base + "?" + query)).session(admin.session))
                    .andExpect(status().isBadRequest());
        mvc.perform(get(base).param("sections", "TOTALS,PENDING").session(admin.session))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(header().doesNotExist("ETag"))
                .andExpect(jsonPath("$.data.scope").value("PLATFORM"))
                .andExpect(jsonPath("$.data.sections.length()").value(2))
                .andExpect(jsonPath("$.data.sections.TOTALS.data.managedServers").value(2))
                .andExpect(jsonPath("$.data.sections.TOTALS.data.members").value(3))
                .andExpect(jsonPath("$.data.sections.TOTALS.data.visitors").value(1))
                .andExpect(jsonPath("$.data.sections.TOTALS.data.projects").value(1))
                .andExpect(jsonPath("$.data.sections.PENDING.data.applications").value(0))
                .andExpect(jsonPath("$.data.sections.PENDING.data.appeals").value(0));
        var restricted =
                mvc.perform(get(base).session(scoped.session))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.data.scope").value("SERVER"))
                        .andExpect(jsonPath("$.data.sections.TOTALS.data.managedServers").value(1))
                        .andExpect(jsonPath("$.data.sections.TOTALS.data.length()").value(1))
                        .andExpect(
                                jsonPath("$.data.sections.OPERATIONS.status").value("RESTRICTED"))
                        .andExpect(jsonPath("$.data.sections.STORAGE.status").value("RESTRICTED"))
                        .andExpect(
                                jsonPath("$.data.sections.GOVERNANCE.status").value("RESTRICTED"))
                        .andExpect(
                                jsonPath("$.data.sections.ACTIONS.data[*]")
                                        .value(
                                                org.hamcrest.Matchers.hasItems(
                                                        "SERVERS", "APPLICATIONS", "APPEALS")))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        assertThat(restricted)
                .doesNotContain(holder.toString(), owner.toString(), "MEMBERS", "PROJECTS");
        servers.revoke(
                actor(admin),
                managed,
                appointment.assignmentId(),
                "revoke overview scope",
                true,
                "\"v1\"",
                "revoke");
        mvc.perform(get(base).session(scoped.session)).andExpect(status().isForbidden());
    }

    @Test
    void managementOverviewShowsBoundedOrdinaryRecordsAndCurrentLocalEvidence() throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        UUID subject = UUID.fromString(admin.auth.getName());
        Instant now = Instant.now();
        var visible = new ArrayList<UUID>();
        for (int i = 0; i < 6; i++) {
            UUID event = UUID.randomUUID();
            visible.add(event);
            mapper.audit(
                    new PlatformJournal.Audit(
                            event,
                            "https://auth.example",
                            subject,
                            "PROJECT_ARCHIVED",
                            UUID.randomUUID(),
                            "SUCCEEDED",
                            "private governance reason",
                            null,
                            null,
                            "private-request",
                            now.minusSeconds(600 + i),
                            now.plusSeconds(3600)));
        }
        for (String hidden : List.of("NETWORK_SOURCE_INVESTIGATED", "RETENTION_EXPIRED")) {
            mapper.audit(
                    new PlatformJournal.Audit(
                            UUID.randomUUID(),
                            "https://auth.example",
                            subject,
                            hidden,
                            null,
                            "SUCCEEDED",
                            "private governance reason",
                            null,
                            null,
                            "private-request",
                            now.minusSeconds(300),
                            hidden.equals("RETENTION_EXPIRED")
                                    ? now.minusSeconds(60)
                                    : now.plusSeconds(3600)));
        }
        final int maxPlatformManagementPrepares = 67;
        var shown =
                performWithinSqlBudget(
                                "full platform management",
                                maxPlatformManagementPrepares,
                                get("/api/v1/overview/management").session(admin.session))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.data.scope").value("PLATFORM"))
                        .andExpect(jsonPath("$.data.sections.length()").value(6))
                        .andExpect(jsonPath("$.data.sections.GOVERNANCE.data.limited").value(false))
                        .andExpect(
                                jsonPath("$.data.sections.GOVERNANCE.data.items.length()").value(5))
                        .andExpect(
                                jsonPath("$.data.sections.GOVERNANCE.data.items[0].id")
                                        .value(visible.getFirst().toString()))
                        .andExpect(
                                jsonPath("$.data.sections.GOVERNANCE.data.items[4].id")
                                        .value(visible.get(4).toString()))
                        .andExpect(
                                jsonPath("$.data.sections.GOVERNANCE.data.items[0].module")
                                        .value("PROJECT"))
                        .andExpect(
                                jsonPath("$.data.sections.OPERATIONS.data.application.observedAt")
                                        .isString())
                        .andExpect(
                                jsonPath("$.data.sections.OPERATIONS.data.gateway.evidence")
                                        .value("NO_EXPECTED_REPORTERS"))
                        .andExpect(
                                jsonPath("$.data.sections.OPERATIONS.data.delivery.evidence")
                                        .isString())
                        .andExpect(
                                jsonPath("$.data.sections.OPERATIONS.data.process").doesNotExist())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        assertThat(shown)
                .doesNotContain(
                        visible.getLast().toString(),
                        subject.toString(),
                        "actorId",
                        "targetId",
                        "private governance reason",
                        "private-request",
                        "NETWORK_SOURCE_INVESTIGATED",
                        "RETENTION_EXPIRED");
    }

    @Test
    void crossServerQueuesRequireCurrentSessionAndExactManagementAuthority() throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        recent(admin);
        UUID managed = server(admin), foreign = server(admin);
        var scoped = login();
        UUID holder = fixtureMember(scoped);
        servers.assign(
                actor(admin), managed, holder, null, "scoped queue", true, "\"v0\"", "assign");
        String base = "/api/v1/manage/servers";
        mvc.perform(get(base)).andExpect(status().isUnauthorized());
        mvc.perform(get(base).session(scoped.session))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(header().doesNotExist("ETag"))
                .andExpect(jsonPath("$.data.items.length()").value(1))
                .andExpect(jsonPath("$.data.items[0].serverId").value(managed.toString()))
                .andExpect(jsonPath("$.data.items[0].administrators").value(1))
                .andExpect(jsonPath("$.data.items[0].recheckAt").doesNotExist());
        for (String child : List.of("applications", "appeals", "bans", "entitlements")) {
            mvc.perform(
                            get(base + "/" + child)
                                    .session(scoped.session)
                                    .param("serverId", foreign.toString()))
                    .andExpect(status().isNotFound());
            mvc.perform(get(base + "/" + child).session(scoped.session))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.items").isEmpty());
        }
        mvc.perform(get(base + "/administrators").session(scoped.session))
                .andExpect(status().isForbidden());
        mvc.perform(
                        get(base + "/administrators")
                                .session(admin.session)
                                .param("serverId", managed.toString())
                                .param("principalId", holder.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(1))
                .andExpect(jsonPath("$.data.items[0].person.principalId").value(holder.toString()))
                .andExpect(jsonPath("$.data.items[0].subject").doesNotExist());
        for (String malformed :
                List.of(
                        "?limit=101",
                        "?kind=RENEWAL",
                        "?serverId=",
                        "?limit=1&limit=2",
                        "?cursor=not-a-continuation",
                        "?principalId=" + holder))
            mvc.perform(get(java.net.URI.create(base + malformed)).session(admin.session))
                    .andExpect(status().isBadRequest());
    }

    @Test
    void defaultMinecraftDisplayOnlyAcceptsAnExactOwnedLiveBinding() throws Exception {
        var user = login();
        UUID principal = fixtureMember(user);
        var other = login();
        UUID otherPrincipal = fixtureMember(other);
        UUID first = UUID.randomUUID(), selected = UUID.randomUUID(), foreign = UUID.randomUUID();
        UUID selectedIdentity = UUID.randomUUID();
        var at = Instant.now().minusSeconds(600);
        displayTestLink(first, UUID.randomUUID(), principal, "OFFLINE", at);
        displayTestLink(selected, selectedIdentity, principal, "PREMIUM", at.plusSeconds(1));
        displayTestLink(foreign, UUID.randomUUID(), otherPrincipal, "OFFLINE", at);
        String base = "/api/v1/me/minecraft-identities";
        String change = base + "/default";
        String csrf = proof(user.session);
        mvc.perform(get(base).session(user.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[1].linkRef").value(first.toString()))
                .andExpect(jsonPath("$.data.items[1].defaultDisplay").value(true));
        mvc.perform(
                        put(change)
                                .session(user.session)
                                .header("Origin", "https://log.example")
                                .contentType("application/json")
                                .content("{\"linkRef\":\"" + selected + "\"}"))
                .andExpect(status().isForbidden());
        for (UUID missing : List.of(foreign, selectedIdentity)) {
            mvc.perform(
                            put(change)
                                    .session(user.session)
                                    .header("Origin", "https://log.example")
                                    .header("X-CSRF-TOKEN", csrf)
                                    .contentType("application/json")
                                    .content("{\"linkRef\":\"" + missing + "\"}"))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error.code").value("STATE_CONFLICT"));
        }
        mvc.perform(
                        put(change)
                                .session(user.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", csrf)
                                .contentType("application/json")
                                .content("{\"linkRef\":\"" + selected + "\"}"))
                .andExpect(status().isNoContent());
        mvc.perform(get(base).session(user.session))
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath("$.data.items[0].identityUuid").value(selectedIdentity.toString()))
                .andExpect(jsonPath("$.data.items[0].defaultDisplay").value(true));
        awaitCommunityProfile(other, "/api/v1/profiles/" + principal);
        var publicly =
                mvc.perform(get("/api/v1/profiles/" + principal).session(other.session))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.data.minecraftAccounts[0].mode").value("PREMIUM"))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        assertThat(publicly)
                .doesNotContain(
                        selected.toString(), selectedIdentity.toString(), "linkedAt", "serverId");

        // Simulate the exact link invalidation committed by the owner domain, then rebind its UUID.
        jdbc.sql(
                        "UPDATE laslog.minecraft_identity_links SET state='RELEASED',ended_at=now() WHERE link_id=:id")
                .param("id", selected)
                .update();
        UUID rebound = UUID.randomUUID();
        displayTestLink(rebound, selectedIdentity, principal, "PREMIUM", at.plusSeconds(2));
        mvc.perform(
                        put(change)
                                .session(user.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", csrf)
                                .contentType("application/json")
                                .content("{\"linkRef\":\"" + selected + "\"}"))
                .andExpect(status().isConflict());
        mvc.perform(get(base).session(user.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].linkRef").value(rebound.toString()))
                .andExpect(jsonPath("$.data.items[0].defaultDisplay").value(false))
                .andExpect(jsonPath("$.data.items[0].lastObservedAt").doesNotExist())
                .andExpect(jsonPath("$.data.items[1].linkRef").value(first.toString()))
                .andExpect(jsonPath("$.data.items[1].defaultDisplay").value(true));
    }

    private void awaitCommunityProfile(Login viewer, String path) {
        org.awaitility.Awaitility.await()
                .atMost(java.time.Duration.ofSeconds(20))
                .until(
                        () ->
                                mvc.perform(get(path).session(viewer.session))
                                                .andReturn()
                                                .getResponse()
                                                .getStatus()
                                        == 200);
    }

    private void displayTestLink(
            UUID link, UUID identity, UUID principal, String mode, Instant at) {
        jdbc.sql(
                        "INSERT INTO laslog.minecraft_identity_links(link_id,mode,identity_uuid,principal_id,created_at,state)"
                                + " VALUES(:link,:mode,:uuid,:principal,:at,'ACTIVE')")
                .param("link", link)
                .param("mode", mode)
                .param("uuid", identity)
                .param("principal", principal)
                .param("at", at.atOffset(java.time.ZoneOffset.UTC))
                .update();
    }

    @Test
    void visitorCatalogAndKnownTargetExposeOnlyCheckedMetadataWithAbsentDomainsUnavailable()
            throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        var visitor = login();
        UUID id = fixtureMember(visitor);
        mvc.perform(get("/api/v1/visitor-capabilities").session(visitor.session))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/visitor-capabilities").session(admin.session))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.data.length()").value(7))
                .andExpect(jsonPath("$.data[0].ownerAvailable").value(false));
        mvc.perform(get("/api/v1/admin/visitor-assignments/targets/" + id).session(admin.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.principalId").value(id.toString()))
                .andExpect(jsonPath("$.data.assignments.length()").value(0));
        mvc.perform(get("/api/v1/me/visitor-assignments").session(visitor.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(0));
        var unentered = login();
        mvc.perform(get("/api/v1/me/visitor-assignments").session(unentered.session))
                .andExpect(status().isForbidden());
    }

    @Test
    void visitorGrantPostRequiresPasswordStrictFieldsAndCannotInventAnUnimplementedResource()
            throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        var visitor = login();
        UUID id = fixtureMember(visitor);
        String body =
                "{\"principalId\":\""
                        + id
                        + "\",\"capability\":\"server.content.read\",\"scopeId\":\""
                        + UUID.randomUUID()
                        + "\",\"expiresAt\":null,\"reason\":\"fixture reason\",\"confirmed\":true,\"expectedRevision\":\"0\"}";
        mvc.perform(
                        post("/api/v1/admin/visitor-assignments")
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isForbidden());
        mvc.perform(
                        post("/api/v1/admin/visitor-assignments")
                                .session(admin.session)
                                .header("Origin", "https://evil.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isForbidden());
        mvc.perform(
                        post("/api/v1/admin/visitor-assignments")
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("RECENT_AUTHENTICATION_REQUIRED"));
        recent(admin);
        mvc.perform(
                        post("/api/v1/admin/visitor-assignments")
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error.code").value("AUTHORIZATION_STATE_UNAVAILABLE"));
        for (String invalid :
                new String[] {
                    body.replace("\"expiresAt\":null,", ""),
                    body.replace("\"expectedRevision\":\"0\"", "\"expectedRevision\":0"),
                    body.replace(
                            "\"confirmed\":true", "\"confirmed\":true,\"visitorAdmitted\":true"),
                    body.replace(
                            "\"expiresAt\":null", "\"expiresAt\":\"2026-10-14T00:00:00+08:00\"")
                })
            mvc.perform(
                            post("/api/v1/admin/visitor-assignments")
                                    .session(admin.session)
                                    .header("Origin", "https://log.example")
                                    .header("X-CSRF-TOKEN", proof(admin.session))
                                    .contentType("application/json")
                                    .content(invalid))
                    .andExpect(status().isBadRequest());
        assertThat(
                        jdbc.sql("SELECT count(*) FROM laslog.visitor_access_assignments")
                                .query(Long.class)
                                .single())
                .isZero();
    }

    @Test
    void scopedInvitationIssueRequiresExplicitSnapshotConfirmationPasswordAndActualOwner()
            throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        String body =
                "{\"kind\":\"SCOPED_VISITOR\",\"grants\":[{\"capability\":\"server.content.read\",\"scopeId\":\""
                        + UUID.randomUUID()
                        + "\",\"expiresAt\":null}],\"confirmed\":true}";
        mvc.perform(
                        post("/api/v1/admin/invitations")
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .header("Idempotency-Key", "scoped-bff-key")
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("RECENT_AUTHENTICATION_REQUIRED"));
        recent(admin);
        mvc.perform(
                        post("/api/v1/admin/invitations")
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .header("Idempotency-Key", "scoped-bff-key")
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error.code").value("AUTHORIZATION_STATE_UNAVAILABLE"));
        for (String invalid :
                new String[] {
                    body.replace("\"confirmed\":true", "\"confirmed\":false"),
                    body.replace("\"expiresAt\":null", "\"expiresAt\":1"),
                    body.replace("\"capability\":\"server.content.read\"", "\"capability\":1"),
                    body.replace("\"kind\":\"SCOPED_VISITOR\"", "\"kind\":\"MEMBER_INVITATION\""),
                    body.replace(
                            "\"confirmed\":true", "\"confirmed\":true,\"maxRedemptions\":\"1\"")
                })
            mvc.perform(
                            post("/api/v1/admin/invitations")
                                    .session(admin.session)
                                    .header("Origin", "https://log.example")
                                    .header("X-CSRF-TOKEN", proof(admin.session))
                                    .header("Idempotency-Key", "invalid-scoped-key")
                                    .contentType("application/json")
                                    .content(invalid))
                    .andExpect(status().isBadRequest());
        assertThat(
                        jdbc.sql("SELECT count(*) FROM laslog.onboarding_invitations")
                                .query(Long.class)
                                .single())
                .isZero();
        assertThat(
                        jdbc.sql("SELECT count(*) FROM laslog.invitation_grant_snapshots")
                                .query(Long.class)
                                .single())
                .isZero();
    }

    @Test
    void
            scopedInspectionShowsImmutableMetadataButMissingPollRedemptionCannotCreateProfileOrConsumeCapacity()
                    throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        UUID issuer =
                mapper.findPrincipal("https://auth.example", UUID.fromString(admin.auth.getName()))
                        .id();
        UUID id = UUID.randomUUID();
        var secret = invitationSecrets.issue(id);
        Instant now = Instant.now();
        mapper.insertInvitation(
                new EntryMapper.Invitation(
                        id,
                        issuer,
                        "SCOPED_VISITOR",
                        null,
                        2,
                        0,
                        now,
                        now.plusSeconds(600),
                        "ACTIVE",
                        null,
                        secret.keyId(),
                        secret.digest()));
        invitationGrantMapper.snapshot(
                new org.las.log.platform.entry.infrastructure.InvitationGrantMapper.Snapshot(
                        id, 0, "poll.read", "POLL", UUID.randomUUID(), null));
        invitationGrantMapper.seal(id);
        var user = login();
        String inspect = "{\"token\":\"" + secret.token() + "\"}";
        var result =
                mvc.perform(
                                post("/api/v1/invitations/inspect")
                                        .session(user.session)
                                        .header("Origin", "https://log.example")
                                        .header("X-CSRF-TOKEN", proof(user.session))
                                        .contentType("application/json")
                                        .content(inspect))
                        .andExpect(status().isOk())
                        .andExpect(header().string("Cache-Control", "no-store"))
                        .andExpect(jsonPath("$.data.kind").value("SCOPED_VISITOR"))
                        .andExpect(jsonPath("$.data.grants[0].capability").value("poll.read"))
                        .andExpect(jsonPath("$.data.grants[0].scopeType").value("POLL"))
                        .andReturn();
        assertThat(result.getResponse().getContentAsString())
                .doesNotContain(secret.token(), admin.auth.getName());
        mvc.perform(
                        post("/api/v1/invitations/redeem")
                                .session(user.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(user.session))
                                .contentType("application/json")
                                .content(
                                        "{\"token\":\""
                                                + secret.token()
                                                + "\",\"confirmed\":true}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("RESOURCE_NOT_FOUND"));
        assertThat(mapper.invitation(id).redeemed()).isZero();
        assertThat(
                        mapper.findPrincipal(
                                "https://auth.example", UUID.fromString(user.auth.getName())))
                .isNull();
        assertThat(
                        jdbc.sql("SELECT count(*) FROM laslog.invitation_assignment_sources")
                                .query(Long.class)
                                .single())
                .isZero();
    }

    @Test
    void authorizationCatalogAndOwnCandidateRequireOnboardingAndNeverGrantFromIdentityClaims()
            throws Exception {
        mvc.perform(get("/api/v1/authorization/capabilities")).andExpect(status().isUnauthorized());
        var user = login();
        mvc.perform(get("/api/v1/authorization/capabilities").session(user.session))
                .andExpect(status().isForbidden());
        fixtureMember(user);
        mvc.perform(get("/api/v1/authorization/capabilities").session(user.session))
                .andExpect(status().isOk());
        mvc.perform(
                        post("/api/v1/me/authorization/explain")
                                .session(user.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(user.session))
                                .contentType("application/json")
                                .content(
                                        "{\"capability\":\"profile.self.read\",\"resourceType\":\"SELF\",\"resourceId\":null}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.decision").value("CANDIDATE"))
                .andExpect(jsonPath("$.data.sources[0]").value("BASELINE"))
                .andExpect(jsonPath("$.data.allowed").doesNotExist());
        mvc.perform(
                        post("/api/v1/me/authorization/explain")
                                .session(user.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(user.session))
                                .contentType("application/json")
                                .content(
                                        "{\"capability\":\"platform.invitation.manage\",\"resourceType\":\"PLATFORM\",\"resourceId\":null}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.decision").value("DENIED"));
    }

    @Test
    void authorizationExplanationRejectsCsrfOriginUnknownFieldsKeysAndTypedReferenceCoercion()
            throws Exception {
        var user = login();
        fixtureMember(user);
        String body =
                "{\"capability\":\"profile.self.read\",\"resourceType\":\"SELF\",\"resourceId\":null}";
        mvc.perform(
                        post("/api/v1/me/authorization/explain")
                                .session(user.session)
                                .header("Origin", "https://log.example")
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isForbidden());
        mvc.perform(
                        post("/api/v1/me/authorization/explain")
                                .session(user.session)
                                .header("Origin", "https://other.example")
                                .header("X-CSRF-TOKEN", proof(user.session))
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isForbidden());
        for (String invalid :
                List.of(
                        body.replace("\"SELF\"", "1"),
                        body.replace("\"resourceId\":null", "\"resourceId\":false"),
                        body.replace("\"resourceId\":null", "\"resourceId\":null,\"allowed\":true"),
                        body.replace("profile.self.read", "platform.*")))
            mvc.perform(
                            post("/api/v1/me/authorization/explain")
                                    .session(user.session)
                                    .header("Origin", "https://log.example")
                                    .header("X-CSRF-TOKEN", proof(user.session))
                                    .contentType("application/json")
                                    .content(invalid))
                    .andExpect(status().isBadRequest());
        assertThat(
                        jdbc.sql("SELECT count(*) FROM laslog.platform_administrators")
                                .query(Long.class)
                                .single())
                .isZero();
    }

    @Test
    void administratorExplanationUsesKnownTargetAndReturnsNoOtherPrivateTextOrSessionEvidence()
            throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        var user = login();
        UUID id = fixtureMember(user);
        jdbc.sql(
                        "UPDATE laslog.platform_profiles SET display_name='private-label',bio='private-text',profile_updated_at=now() WHERE principal_id=:id")
                .param("id", id)
                .update();
        String body =
                "{\"principalId\":\""
                        + id
                        + "\",\"capability\":\"profile.self.update\",\"resourceType\":\"SELF\",\"resourceId\":null}";
        mvc.perform(
                        post("/api/v1/admin/authorization/explain")
                                .session(user.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(user.session))
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isForbidden());
        var result =
                mvc.perform(
                                post("/api/v1/admin/authorization/explain")
                                        .session(admin.session)
                                        .header("Origin", "https://log.example")
                                        .header("X-CSRF-TOKEN", proof(admin.session))
                                        .contentType("application/json")
                                        .content(body))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.data.scopeId").value(id.toString()))
                        .andReturn();
        assertThat(result.getResponse().getContentAsString())
                .doesNotContain(
                        "private-label",
                        "private-text",
                        "authTime",
                        "fixture-access",
                        "\"subject\"",
                        "stateEpoch");
        mvc.perform(
                        post("/api/v1/admin/authorization/explain")
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .contentType("application/json")
                                .content(body.replace(id.toString(), UUID.randomUUID().toString())))
                .andExpect(status().isNotFound());
    }

    @Test
    void
            resourceExplanationUnavailableNeverPretendsOwnerOrGameAdmissionAndScopedIssuanceStillRequiresPassword()
                    throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        String body =
                "{\"capability\":\"server.content.read\",\"resourceType\":\"SERVER\",\"resourceId\":\""
                        + UUID.randomUUID()
                        + "\"}";
        mvc.perform(
                        post("/api/v1/me/authorization/explain")
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.decision").value("UNAVAILABLE"))
                .andExpect(jsonPath("$.data.reason").value("RESOURCE_DOMAIN_UNAVAILABLE"))
                .andExpect(jsonPath("$.data.scopeId").isEmpty());
        mvc.perform(
                        post("/api/v1/admin/invitations")
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .header("Idempotency-Key", "catalog-not-assurance")
                                .contentType("application/json")
                                .content(
                                        "{\"kind\":\"SCOPED_VISITOR\",\"grants\":[{\"capability\":\"poll.read\",\"scopeId\":\""
                                                + UUID.randomUUID()
                                                + "\",\"expiresAt\":null}],\"confirmed\":true}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("RECENT_AUTHENTICATION_REQUIRED"));
    }

    @Test
    void suspendedRequesterCannotReuseCatalogOrExplanationRoute() throws Exception {
        var user = login();
        UUID id = fixtureMember(user);
        jdbc.sql("UPDATE laslog.platform_profiles SET suspended=true WHERE principal_id=:id")
                .param("id", id)
                .update();
        mvc.perform(get("/api/v1/authorization/capabilities").session(user.session))
                .andExpect(status().isForbidden());
        mvc.perform(
                        post("/api/v1/me/authorization/explain")
                                .session(user.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(user.session))
                                .contentType("application/json")
                                .content(
                                        "{\"capability\":\"profile.self.read\",\"resourceType\":\"SELF\",\"resourceId\":null}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void serverCreateRequiresPasswordAndProducesStablePausedDetailWithExplicitCasEdits()
            throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        String body = "{\"name\":\"Managed\",\"summary\":null,\"confirmed\":true}";
        mvc.perform(
                        post("/api/v1/servers")
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .header("Idempotency-Key", "server-bff-key")
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("RECENT_AUTHENTICATION_REQUIRED"));
        mvc.perform(
                        post("/api/auth/reauthenticate")
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .param("_csrf", proof(admin.session))
                                .param("returnTo", "/servers"))
                .andExpect(status().isSeeOther());
        assertThat(
                        jdbc.sql("SELECT return_path FROM laslog.local_password_reauthentication")
                                .query(String.class)
                                .single())
                .isEqualTo("/servers");
        recent(admin);
        UUID id = server(admin);
        String path = "/api/v1/servers/" + id;
        var first =
                mvc.perform(get(path).session(admin.session))
                        .andExpect(status().isOk())
                        .andExpect(header().string("ETag", "\"v0\""))
                        .andExpect(header().string("Cache-Control", "no-store"))
                        .andExpect(jsonPath("$.intake").value("PAUSED"))
                        .andExpect(jsonPath("$.requestId").doesNotExist())
                        .andReturn();
        var again =
                mvc.perform(get(path).session(admin.session))
                        .andExpect(status().isOk())
                        .andReturn();
        assertThat(first.getResponse().getContentAsString())
                .isEqualTo(again.getResponse().getContentAsString());
        jdbc.sql("DELETE FROM laslog.local_password_reauthentication").update();
        mvc.perform(
                        put(path)
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .header("If-Match", "\"v0\"")
                                .contentType("application/json")
                                .content(
                                        "{\"name\":\"Edited\",\"summary\":\"summary\",\"confirmed\":true}"))
                .andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"v1\""))
                .andExpect(jsonPath("$.name").value("Edited"));
        mvc.perform(
                        post(path + "/rules")
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .header("If-Match", "\"v1\"")
                                .contentType("application/json")
                                .content("{\"text\":\"plain rules\",\"confirmed\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rulesVersion").value("1"))
                .andExpect(header().string("ETag", "\"v2\""));
        mvc.perform(
                        put(path + "/resources")
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .header("If-Match", "\"v2\"")
                                .contentType("application/json")
                                .content(
                                        "{\"links\":[{\"label\":\"docs\",\"url\":\"https://example.org/docs\"}],\"confirmed\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.links[0].label").value("docs"));
        assertThat(
                        jdbc.sql("SELECT count(*) FROM laslog.server_administrator_assignments")
                                .query(Long.class)
                                .single())
                .isZero();
    }

    @Test
    void serverCommandsRejectCsrfOriginTypeCoercionUnknownClaimsAndMissingOrStaleEtag()
            throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        recent(admin);
        UUID id = server(admin);
        String path = "/api/v1/servers/" + id;
        String body = "{\"name\":\"Edited\",\"summary\":null,\"confirmed\":true}";
        mvc.perform(
                        put(path)
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("If-Match", "\"v0\"")
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isForbidden());
        mvc.perform(
                        put(path)
                                .session(admin.session)
                                .header("Origin", "https://evil.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .header("If-Match", "\"v0\"")
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isForbidden());
        mvc.perform(
                        put(path)
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isPreconditionRequired());
        for (String version : List.of("\"v1\"", "W/\"v0\"", "*"))
            mvc.perform(
                            put(path)
                                    .session(admin.session)
                                    .header("Origin", "https://log.example")
                                    .header("X-CSRF-TOKEN", proof(admin.session))
                                    .header("If-Match", version)
                                    .contentType("application/json")
                                    .content(body))
                    .andExpect(status().isPreconditionFailed());
        for (String invalid :
                List.of(
                        body.replace("\"Edited\"", "5"),
                        body.replace("\"summary\":null,", ""),
                        body.replace("true", "\"true\""),
                        body.replace(
                                "\"confirmed\":true", "\"confirmed\":true,\"administrator\":true")))
            mvc.perform(
                            put(path)
                                    .session(admin.session)
                                    .header("Origin", "https://log.example")
                                    .header("X-CSRF-TOKEN", proof(admin.session))
                                    .header("If-Match", "\"v0\"")
                                    .contentType("application/json")
                                    .content(invalid))
                    .andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/servers/1-1-1-1-1").session(admin.session))
                .andExpect(status().isBadRequest());
        mvc.perform(
                        post(path + "/archive")
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session)))
                .andExpect(status().isBadRequest());
        mvc.perform(
                        delete(path)
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session)))
                .andExpect(status().isForbidden());
    }

    @Test
    void serverPresentationHttpProtectsTheEffectiveAddressAndRejectsAmbiguousWrites()
            throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        recent(admin);
        UUID id = server(admin);
        var visitor = login();
        UUID principal = fixtureMember(visitor);
        jdbc.sql("UPDATE laslog.platform_profiles SET member=false WHERE principal_id=?")
                .param(principal)
                .update();
        String root = "/api/v1/servers/" + id;
        String path = root + "/presentation";
        mvc.perform(get(path).session(visitor.session)).andExpect(status().isNotFound());
        qualify(admin, principal, id);
        mvc.perform(get(path).session(visitor.session).header("If-None-Match", "\"v0\""))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist("ETag"))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.data.connectionAddress").value("join.example.net"))
                .andExpect(jsonPath("$.data.connectionAddressOverride").doesNotExist());
        var managed =
                mvc.perform(get(root).session(admin.session))
                        .andExpect(status().isOk())
                        .andExpect(header().string("ETag", "\"v0\""))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        assertThat(managed).doesNotContain("join.example.net");
        String body =
                """
                {"connectionAddressOverride":"custom.example.net:25566","displayFields":[{"label":"Mode","value":"Survival"}],"confirmed":true}
                """;
        for (String malformed :
                List.of(
                        body.replace("custom.example.net:25566", ""),
                        body.replace("custom.example.net:25566", "https://example.net"),
                        body.replace("custom.example.net:25566", "example.net:65536"),
                        body.replace("custom.example.net:25566", "example.net:0"),
                        body.replace("custom.example.net:25566", "x".repeat(64) + ".net"),
                        body.replace("custom.example.net:25566", "192.0.002.1"),
                        body.replace("custom.example.net:25566", "[::ffff:192.0.002.1]"),
                        body.replace("custom.example.net:25566", "[fe80::1%eth0]"),
                        body.replace("Survival", "one\\u2028two"),
                        body.replace(
                                "\"confirmed\":true", "\"confirmed\":false,\"confirmed\":true"),
                        body.replace("}]", "},{\"label\":\" mode \",\"value\":\"duplicate\"}]"),
                        body.replace(
                                "{\"label\":\"Mode\",\"value\":\"Survival\"}",
                                java.util.stream.IntStream.range(0, 7)
                                        .mapToObj(i -> "{\"label\":\"F" + i + "\",\"value\":\"v\"}")
                                        .collect(java.util.stream.Collectors.joining(",")))))
            mvc.perform(
                            put(path)
                                    .session(admin.session)
                                    .header("Origin", "https://log.example")
                                    .header("X-CSRF-TOKEN", proof(admin.session))
                                    .header("If-Match", "\"v0\"")
                                    .contentType("application/json")
                                    .content(malformed))
                    .andExpect(status().isBadRequest());
        mvc.perform(
                        put(path)
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isForbidden());
        mvc.perform(
                        put(path)
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isPreconditionRequired());
        mvc.perform(
                        put(path)
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .header("If-Match", "\"v0\"")
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"v1\""))
                .andExpect(jsonPath("$.presentation.displayFields[0].label").value("Mode"));
        mvc.perform(get(path).session(visitor.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.connectionAddress").value("custom.example.net:25566"))
                .andExpect(jsonPath("$.data.displayFields[0].value").value("Survival"))
                .andExpect(jsonPath("$.data.administrators").doesNotExist());
    }

    @Test
    void serverAdministratorCanEditOnlyItsScopeWithoutPasswordAndCannotAppointPeers()
            throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        recent(admin);
        UUID id = server(admin), other = server(admin);
        var user = login();
        UUID principal = fixtureMember(user);
        servers.assign(
                actor(admin), id, principal, null, "explicit role", true, "\"v0\"", "assign");
        String path = "/api/v1/servers/" + id;
        mvc.perform(get("/api/v1/servers").session(user.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.platformAdministrator").value(false))
                .andExpect(jsonPath("$.data.items.length()").value(1))
                .andExpect(jsonPath("$.data.items[0].source").value("SCOPED_ASSIGNMENT"));
        mvc.perform(get("/api/v1/servers/" + other).session(user.session))
                .andExpect(status().isNotFound());
        mvc.perform(
                        put(path)
                                .session(user.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(user.session))
                                .header("If-Match", "\"v1\"")
                                .contentType("application/json")
                                .content(
                                        "{\"name\":\"Scoped\",\"summary\":null,\"confirmed\":true}"))
                .andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"v2\""));
        mvc.perform(
                        post(path + "/administrators")
                                .session(user.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(user.session))
                                .header("If-Match", "\"v2\"")
                                .contentType("application/json")
                                .content(
                                        "{\"principalId\":\""
                                                + principal
                                                + "\",\"expiresAt\":null,\"reason\":\"peer\",\"confirmed\":true}"))
                .andExpect(status().isForbidden());
        mvc.perform(get(path + "/administrators").session(user.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].principalId").value(principal.toString()));
    }

    @Test
    void serverRoleRoutesPinKnownMemberPasswordVersionAndTerminalRevocation() throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        recent(admin);
        UUID id = server(admin);
        var user = login();
        UUID principal = fixtureMember(user);
        String path = "/api/v1/servers/" + id;
        String body =
                "{\"principalId\":\""
                        + principal
                        + "\",\"expiresAt\":null,\"reason\":\"appointment\",\"confirmed\":true}";
        for (String invalid :
                List.of(
                        body.replace("\"expiresAt\":null,", ""),
                        body.replace(
                                "\"expiresAt\":null",
                                "\"expiresAt\":\"2027-01-01T00:00:00+08:00\""),
                        body.replace(
                                "\"confirmed\":true",
                                "\"confirmed\":true,\"scopeId\":\"" + id + "\"")))
            mvc.perform(
                            post(path + "/administrators")
                                    .session(admin.session)
                                    .header("Origin", "https://log.example")
                                    .header("X-CSRF-TOKEN", proof(admin.session))
                                    .header("If-Match", "\"v0\"")
                                    .contentType("application/json")
                                    .content(invalid))
                    .andExpect(status().isBadRequest());
        var created =
                mvc.perform(
                                post(path + "/administrators")
                                        .session(admin.session)
                                        .header("Origin", "https://log.example")
                                        .header("X-CSRF-TOKEN", proof(admin.session))
                                        .header("If-Match", "\"v0\"")
                                        .contentType("application/json")
                                        .content(body))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.data.state").value("ACTIVE"))
                        .andReturn();
        String assignment =
                json.readTree(created.getResponse().getContentAsString())
                        .get("data")
                        .get("assignmentId")
                        .stringValue();
        mvc.perform(
                        post(path + "/administrators/" + assignment + "/revoke")
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .header("If-Match", "\"v1\"")
                                .contentType("application/json")
                                .content("{\"reason\":\"remove\",\"confirmed\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.state").value("REVOKED"));
        mvc.perform(get(path).session(user.session)).andExpect(status().isNotFound());
        notifications.deliverBatch(100);
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM laslog.platform_notifications WHERE kind='SERVER_ADMINISTRATOR_CHANGED'")
                                .query(Long.class)
                                .single())
                .isPositive();
    }

    @Test
    void serverExplanationUsesActualScopeAndDemotionRemovesItBeforeNextRequest() throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        recent(admin);
        UUID id = server(admin);
        var user = login();
        UUID principal = fixtureMember(user);
        servers.assign(actor(admin), id, principal, null, "scope", true, "\"v0\"", "assign");
        String body =
                "{\"capability\":\"server.rules.manage\",\"resourceType\":\"SERVER\",\"resourceId\":\""
                        + id
                        + "\"}";
        mvc.perform(
                        post("/api/v1/me/authorization/explain")
                                .session(user.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(user.session))
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.decision").value("CANDIDATE"))
                .andExpect(jsonPath("$.data.sources[0]").value("SCOPED_ASSIGNMENT"));
        mvc.perform(
                        post("/api/v1/me/authorization/explain")
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.sources[0]").value("SYSTEM_ROLE"));
        var preview = governance.accessImpact(actor(admin), principal, "DEMOTE");
        assertThat(preview.impacts())
                .anySatisfy(impact -> assertThat(impact.domain()).isEqualTo("servers"));
        mvc.perform(
                        post("/api/v1/admin/platform-access/" + principal)
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .contentType("application/json")
                                .content(accessBody(preview)))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/servers").session(user.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(0));
        mvc.perform(get("/api/v1/servers/" + id).session(user.session))
                .andExpect(status().isNotFound());
    }

    @Test
    void participantMemberPreviewHasStableEtagAndExplicitOwnAcceptanceWithoutPassword()
            throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        recent(admin);
        UUID id = server(admin);
        servers.rules(actor(admin), id, "Plain participant rules", true, "\"v0\"", "publish");
        var member = login();
        UUID principal = fixtureMember(member);
        String base = "/api/v1/servers/" + id;
        mvc.perform(get("/api/v1/servers/available").session(member.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].serverId").value(id.toString()))
                .andExpect(jsonPath("$.data.qualificationOwnerAvailable").value(true));
        mvc.perform(get("/api/v1/me/server-access").session(member.session))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.data.items[0].serverId").value(id.toString()))
                .andExpect(jsonPath("$.data.items[0].rulesAccepted").value(false))
                .andExpect(jsonPath("$.data.items[0].status").value("PAUSED"))
                .andExpect(jsonPath("$.data.items[0].supportSet").doesNotExist())
                .andExpect(jsonPath("$.data.items[0].principalId").doesNotExist());
        var first =
                mvc.perform(get(base + "/preview").session(member.session))
                        .andExpect(status().isOk())
                        .andExpect(header().string("ETag", "\"v1\""))
                        .andExpect(jsonPath("$.rules").value("Plain participant rules"))
                        .andExpect(jsonPath("$.requestId").doesNotExist())
                        .andReturn();
        mvc.perform(get(base).session(member.session)).andExpect(status().isNotFound());
        var state =
                mvc.perform(get(base + "/rule-acceptance").session(member.session))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.data.acceptedAt").doesNotExist())
                        .andReturn();
        String rules =
                json.readTree(state.getResponse().getContentAsString())
                        .get("data")
                        .get("rulesId")
                        .stringValue();
        String body = "{\"rulesId\":\"" + rules + "\",\"rulesVersion\":\"1\",\"confirmed\":true}";
        var accepted =
                mvc.perform(
                                post(base + "/rule-acceptance")
                                        .session(member.session)
                                        .header("Origin", "https://log.example")
                                        .header("X-CSRF-TOKEN", proof(member.session))
                                        .header("If-Match", "\"v1\"")
                                        .contentType("application/json")
                                        .content(body))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.data.acceptedAt").isString())
                        .andReturn();
        String acceptedAt =
                json.readTree(accepted.getResponse().getContentAsString())
                        .get("data")
                        .get("acceptedAt")
                        .stringValue();
        mvc.perform(
                        post(base + "/rule-acceptance")
                                .session(member.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(member.session))
                                .header("If-Match", "\"v1\"")
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.acceptedAt").value(acceptedAt));
        var after =
                mvc.perform(get(base + "/preview").session(member.session))
                        .andExpect(status().isOk())
                        .andExpect(header().string("ETag", "\"v1\""))
                        .andReturn();
        assertThat(after.getResponse().getContentAsString())
                .isEqualTo(first.getResponse().getContentAsString());
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM laslog.server_rule_acceptances WHERE principal_id=:id")
                                .param("id", principal)
                                .query(Long.class)
                                .single())
                .isOne();
        notifications.deliverBatch(100);
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM laslog.platform_notifications WHERE recipient_id=:id AND kind='SERVER_RULES_ACCEPTED'")
                                .param("id", principal)
                                .query(Long.class)
                                .single())
                .isOne();
    }

    @Test
    void participantAcceptanceRejectsOriginCsrfTypedCoercionExtraActorAndMissingOrStaleEtag()
            throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        recent(admin);
        UUID id = server(admin);
        servers.rules(actor(admin), id, "Rules", true, "\"v0\"", "publish");
        var member = login();
        fixtureMember(member);
        String base = "/api/v1/servers/" + id;
        String rules =
                jdbc.sql("SELECT current_rules_id FROM laslog.managed_servers WHERE server_id=:id")
                        .param("id", id)
                        .query(UUID.class)
                        .single()
                        .toString();
        String body = "{\"rulesId\":\"" + rules + "\",\"rulesVersion\":\"1\",\"confirmed\":true}";
        mvc.perform(
                        post(base + "/rule-acceptance")
                                .session(member.session)
                                .header("Origin", "https://log.example")
                                .header("If-Match", "\"v1\"")
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isForbidden());
        mvc.perform(
                        post(base + "/rule-acceptance")
                                .session(member.session)
                                .header("Origin", "https://evil.example")
                                .header("X-CSRF-TOKEN", proof(member.session))
                                .header("If-Match", "\"v1\"")
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isForbidden());
        mvc.perform(
                        post(base + "/rule-acceptance")
                                .session(member.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(member.session))
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isPreconditionRequired());
        for (String version : List.of("\"v0\"", "*", "W/\"v1\""))
            mvc.perform(
                            post(base + "/rule-acceptance")
                                    .session(member.session)
                                    .header("Origin", "https://log.example")
                                    .header("X-CSRF-TOKEN", proof(member.session))
                                    .header("If-Match", version)
                                    .contentType("application/json")
                                    .content(body))
                    .andExpect(status().isPreconditionFailed());
        for (String invalid :
                List.of(
                        body.replace("\"1\"", "1"),
                        body.replace("true", "\"true\""),
                        body.replace(
                                "\"confirmed\":true",
                                "\"confirmed\":true,\"principalId\":\"" + UUID.randomUUID() + "\""),
                        body.replace(rules, "1-1-1-1-1"),
                        body.replace("\"rulesVersion\":\"1\",", "")))
            mvc.perform(
                            post(base + "/rule-acceptance")
                                    .session(member.session)
                                    .header("Origin", "https://log.example")
                                    .header("X-CSRF-TOKEN", proof(member.session))
                                    .header("If-Match", "\"v1\"")
                                    .contentType("application/json")
                                    .content(invalid))
                    .andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/servers/1-1-1-1-1/preview").session(member.session))
                .andExpect(status().isBadRequest());
        assertThat(
                        jdbc.sql("SELECT count(*) FROM laslog.server_rule_acceptances")
                                .query(Long.class)
                                .single())
                .isZero();
    }

    @Test
    void participantPreviewRefusesUnenteredVisitorSuspendedAndAnotherPersonsAcceptancePath()
            throws Exception {
        mvc.perform(get("/oauth2/authorization/las-sso").param("returnTo", "/server-rules"))
                .andExpect(status().is3xxRedirection());
        var admin = login();
        fixtureAdmin(admin);
        recent(admin);
        UUID id = server(admin);
        servers.rules(actor(admin), id, "Rules", true, "\"v0\"", "publish");
        String base = "/api/v1/servers/" + id;
        var unentered = login();
        mvc.perform(get("/api/v1/servers/available").session(unentered.session))
                .andExpect(status().isForbidden());
        var visitor = login();
        UUID principal = fixtureMember(visitor);
        jdbc.sql("UPDATE laslog.platform_profiles SET member=false WHERE principal_id=:id")
                .param("id", principal)
                .update();
        mvc.perform(get("/api/v1/servers/available").session(visitor.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(0));
        mvc.perform(get(base + "/preview").session(visitor.session))
                .andExpect(status().isNotFound());
        var member = login();
        UUID memberId = fixtureMember(member);
        jdbc.sql("UPDATE laslog.platform_profiles SET suspended=true WHERE principal_id=:id")
                .param("id", memberId)
                .update();
        mvc.perform(get(base + "/rule-acceptance").session(member.session))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("PLATFORM_ACCESS_SUSPENDED"));
        mvc.perform(get(base + "/rule-acceptance/" + memberId).session(admin.session))
                .andExpect(status().isForbidden());
    }

    @Test
    void participantReplacementRulesKeepHistoricalAcknowledgementAndExplainOnlySelfConsentPath()
            throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        recent(admin);
        UUID id = server(admin);
        servers.rules(actor(admin), id, "First", true, "\"v0\"", "publish");
        var member = login();
        fixtureMember(member);
        String base = "/api/v1/servers/" + id;
        String rules =
                jdbc.sql("SELECT current_rules_id FROM laslog.managed_servers WHERE server_id=:id")
                        .param("id", id)
                        .query(UUID.class)
                        .single()
                        .toString();
        String body = "{\"rulesId\":\"" + rules + "\",\"rulesVersion\":\"1\",\"confirmed\":true}";
        mvc.perform(
                        post(base + "/rule-acceptance")
                                .session(member.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(member.session))
                                .header("If-Match", "\"v1\"")
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isOk());
        servers.rules(actor(admin), id, "Second", true, "\"v1\"", "replace");
        mvc.perform(get(base + "/rule-acceptance").session(member.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.rulesVersion").value("2"))
                .andExpect(jsonPath("$.data.acceptedAt").doesNotExist());
        mvc.perform(
                        post(base + "/rule-acceptance")
                                .session(member.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(member.session))
                                .header("If-Match", "\"v2\"")
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isConflict());
        mvc.perform(
                        post("/api/v1/me/authorization/explain")
                                .session(member.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(member.session))
                                .contentType("application/json")
                                .content(
                                        "{\"capability\":\"server.rules.self.accept\",\"resourceType\":\"SERVER\",\"resourceId\":\""
                                                + id
                                                + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.decision").value("CANDIDATE"))
                .andExpect(jsonPath("$.data.sources[0]").value("BASELINE"));
        assertThat(
                        jdbc.sql("SELECT count(*) FROM laslog.server_rule_acceptances")
                                .query(Long.class)
                                .single())
                .isOne();
        assertThat(
                        jdbc.sql("SELECT count(*) FROM laslog.visitor_access_assignments")
                                .query(Long.class)
                                .single())
                .isZero();
    }

    @Test
    void memberApplicationRoutesUseCurrentRulesKeyServerEtagAndPrivateApplicationDetail()
            throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        recent(admin);
        var member = login();
        fixtureMember(member);
        UUID id = applicationServer(admin, member);
        String base = "/api/v1/servers/" + id + "/applications";
        String body = applicationBody(id, "plain application");
        var created =
                mvc.perform(
                                post(base)
                                        .session(member.session)
                                        .header("Origin", "https://log.example")
                                        .header("X-CSRF-TOKEN", proof(member.session))
                                        .header("If-Match", "\"v2\"")
                                        .header("Idempotency-Key", "bff-application-key")
                                        .contentType("application/json")
                                        .content(body))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.data.repeated").value(false))
                        .andReturn();
        String application =
                json.readTree(created.getResponse().getContentAsString())
                        .get("data")
                        .get("applicationId")
                        .stringValue();
        mvc.perform(get(base + "/me").session(member.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.pendingApplicationId").value(application));
        mvc.perform(get(base + "/" + application).session(member.session))
                .andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"v0\""))
                .andExpect(jsonPath("$.statement").value("plain application"))
                .andExpect(jsonPath("$.requestId").doesNotExist());
        var other = login();
        fixtureMember(other);
        mvc.perform(get(base + "/" + application).session(other.session))
                .andExpect(status().isNotFound());
        mvc.perform(
                        post(base)
                                .session(member.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(member.session))
                                .header("If-Match", "\"v2\"")
                                .header("Idempotency-Key", "bff-application-key")
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.applicationId").value(application))
                .andExpect(jsonPath("$.data.repeated").value(true));
    }

    @Test
    void applicationStrictBodyOriginCsrfAndRequiredEtagCannotForgeApplicantOrRules()
            throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        recent(admin);
        var member = login();
        fixtureMember(member);
        UUID id = applicationServer(admin, member);
        String base = "/api/v1/servers/" + id + "/applications";
        String body = applicationBody(id, "reason");
        mvc.perform(
                        post(base)
                                .session(member.session)
                                .header("Origin", "https://log.example")
                                .header("If-Match", "\"v2\"")
                                .header("Idempotency-Key", "csrf-application-key")
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isForbidden());
        mvc.perform(
                        post(base)
                                .session(member.session)
                                .header("Origin", "https://evil.example")
                                .header("X-CSRF-TOKEN", proof(member.session))
                                .header("If-Match", "\"v2\"")
                                .header("Idempotency-Key", "origin-application-key")
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isForbidden());
        mvc.perform(
                        post(base)
                                .session(member.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(member.session))
                                .header("Idempotency-Key", "missing-application-key")
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isPreconditionRequired());
        for (String invalid :
                List.of(
                        body.replace("\"reason\"", "12"),
                        body.replace("\"rulesVersion\":\"1\"", "\"rulesVersion\":1"),
                        body.replace(
                                "\"confirmed\":true",
                                "\"confirmed\":true,\"principalId\":\"" + UUID.randomUUID() + "\""),
                        body.replace(
                                "\"confirmed\":true",
                                "\"confirmed\":true,\"minecraftUuid\":\""
                                        + UUID.randomUUID()
                                        + "\"")))
            mvc.perform(
                            post(base)
                                    .session(member.session)
                                    .header("Origin", "https://log.example")
                                    .header("X-CSRF-TOKEN", proof(member.session))
                                    .header("If-Match", "\"v2\"")
                                    .header("Idempotency-Key", UUID.randomUUID().toString())
                                    .contentType("application/json")
                                    .content(invalid))
                    .andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/servers/1-1-1-1-1/applications/me").session(member.session))
                .andExpect(status().isBadRequest());
        mvc.perform(
                        post(base + "/" + UUID.randomUUID() + "/approve")
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session)))
                .andExpect(status().isForbidden());
    }

    @Test
    void pausedApplicationRefusalAndOwnerWithdrawalHaveDistinctCooldownAndTerminalState()
            throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        recent(admin);
        var member = login();
        fixtureMember(member);
        UUID id = applicationServer(admin, member);
        String base = "/api/v1/servers/" + id + "/applications";
        var row =
                jdbc.sql("SELECT current_rules_id FROM laslog.managed_servers WHERE server_id=:id")
                        .param("id", id)
                        .query(UUID.class)
                        .single();
        var submitted =
                applications.submit(
                        actor(member),
                        id,
                        "reason",
                        row,
                        "1",
                        true,
                        "\"v2\"",
                        "withdraw-bff-key",
                        "submit");
        servers.intake(actor(admin), id, "PAUSED", "pause", true, "\"v2\"", "pause");
        var other = login();
        fixtureMember(other);
        var acceptance = ruleAcceptances.own(actor(member), id);
        ruleAcceptances.accept(
                actor(other), id, acceptance.rulesId(), "1", true, "\"v3\"", "accept");
        mvc.perform(
                        post(base)
                                .session(other.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(other.session))
                                .header("If-Match", "\"v3\"")
                                .header("Idempotency-Key", "paused-bff-key")
                                .contentType("application/json")
                                .content(applicationBody(id, "reason")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("APPLICATION_INTAKE_PAUSED"));
        mvc.perform(
                        post(base + "/" + submitted.applicationId() + "/withdraw")
                                .session(member.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(member.session))
                                .header("If-Match", "\"v0\"")
                                .contentType("application/json")
                                .content("{\"confirmed\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.state").value("WITHDRAWN"));
        mvc.perform(get(base + "/me").session(member.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.cooldownUntil").isString());
    }

    @Test
    void scopedAdministratorIntakeUsesServerVersionReasonAndCannotOpenWithoutRules()
            throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        recent(admin);
        UUID id = server(admin);
        var scoped = login();
        UUID principal = fixtureMember(scoped);
        servers.assign(actor(admin), id, principal, null, "scope", true, "\"v0\"", "scope");
        String path = "/api/v1/servers/" + id + "/intake";
        mvc.perform(
                        put(path)
                                .session(scoped.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(scoped.session))
                                .header("If-Match", "\"v1\"")
                                .contentType("application/json")
                                .content(
                                        "{\"intake\":\"OPEN\",\"reason\":\"ready\",\"confirmed\":true}"))
                .andExpect(status().isConflict());
        servers.rules(actor(admin), id, "Rules", true, "\"v1\"", "rules");
        mvc.perform(
                        put(path)
                                .session(scoped.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(scoped.session))
                                .header("If-Match", "\"v2\"")
                                .contentType("application/json")
                                .content(
                                        "{\"intake\":\"OPEN\",\"reason\":\"ready\",\"confirmed\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.intake").value("OPEN"))
                .andExpect(header().string("ETag", "\"v3\""));
        mvc.perform(
                        put(path)
                                .session(scoped.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(scoped.session))
                                .header("If-Match", "\"v3\"")
                                .contentType("application/json")
                                .content("{\"intake\":\"PAUSED\",\"confirmed\":true}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void demotionClosesPendingMemberApplicationAndPreservesOnlyOwnerHistoryWithoutRevival()
            throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        recent(admin);
        var member = login();
        UUID principal = fixtureMember(member);
        UUID id = applicationServer(admin, member);
        UUID rules =
                jdbc.sql("SELECT current_rules_id FROM laslog.managed_servers WHERE server_id=:id")
                        .param("id", id)
                        .query(UUID.class)
                        .single();
        var submitted =
                applications.submit(
                        actor(member),
                        id,
                        "reason",
                        rules,
                        "1",
                        true,
                        "\"v2\"",
                        "demote-bff-key",
                        "submit");
        var preview = governance.accessImpact(actor(admin), principal, "DEMOTE");
        assertThat(preview.impacts())
                .anySatisfy(impact -> assertThat(impact.domain()).isEqualTo("server-applications"));
        mvc.perform(
                        post("/api/v1/admin/platform-access/" + principal)
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .contentType("application/json")
                                .content(accessBody(preview)))
                .andExpect(status().isOk());
        mvc.perform(
                        get("/api/v1/servers/" + id + "/applications/" + submitted.applicationId())
                                .session(member.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("CLOSED"))
                .andExpect(jsonPath("$.endReason").value("MEMBERSHIP_REMOVAL"));
        mvc.perform(get("/api/v1/servers/" + id + "/applications/me").session(member.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.cooldownUntil").doesNotExist());
    }

    @Test
    void scopedReviewerApprovesWithCheckedEtagAndOwnHistoryShowsIndependentEntitlement()
            throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        recent(admin);
        var member = login();
        fixtureMember(member);
        UUID server = applicationServer(admin, member);
        UUID app = submitted(member, server);
        var reviewer = login();
        UUID reviewerId = fixtureMember(reviewer);
        servers.assign(actor(admin), server, reviewerId, null, "scope", true, "\"v2\"", "scope");
        String base = "/api/v1/servers/" + server;
        mvc.perform(get(base + "/applications/review-queue").session(reviewer.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].applicationId").value(app.toString()))
                .andExpect(jsonPath("$.data[0].selfReview").value(false));
        mvc.perform(
                        get(base + "/applications/" + app + "/review-preview")
                                .session(reviewer.session))
                .andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"v0\""))
                .andExpect(jsonPath("$.acceptedRules").value("Rules"));
        mvc.perform(
                        post(base + "/applications/" + app + "/review")
                                .session(reviewer.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(reviewer.session))
                                .header("If-Match", "\"v0\"")
                                .contentType("application/json")
                                .content(reviewBody("APPROVE", null)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.application.state").value("APPROVED"))
                .andExpect(
                        jsonPath("$.data.application.review.reviewerPrincipalId")
                                .value(reviewerId.toString()));
        mvc.perform(get(base + "/entitlements/me").session(member.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].source").value("APPLICATION_APPROVAL"))
                .andExpect(jsonPath("$.data[0].state").value("ACTIVE"))
                .andExpect(jsonPath("$.data[0].allowed").doesNotExist());
        mvc.perform(get(base + "/applications/" + app).session(member.session))
                .andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"v1\""))
                .andExpect(jsonPath("$.review.entitlementId").isString());
    }

    @Test
    void reviewRoutesRejectCsrfOriginUnknownFieldsTypeCoercionAndMissingVersion() throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        recent(admin);
        var member = login();
        fixtureMember(member);
        UUID server = applicationServer(admin, member), app = submitted(member, server);
        String path = "/api/v1/servers/" + server + "/applications/" + app + "/review";
        String body = reviewBody("APPROVE", null);
        mvc.perform(
                        post(path)
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isForbidden());
        mvc.perform(
                        post(path)
                                .session(admin.session)
                                .header("Origin", "https://evil.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isForbidden());
        mvc.perform(
                        post(path)
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isPreconditionRequired());
        for (String invalid :
                List.of(
                        body.replace("\"APPROVE\"", "1"),
                        body.replace("\"note\":null", "\"note\":5"),
                        body.replace(
                                "\"expiresAt\":null",
                                "\"expiresAt\":\"2027-01-01T00:00:00+08:00\""),
                        body.replace(
                                "\"confirmed\":true", "\"confirmed\":true,\"actor\":\"admin\"")))
            mvc.perform(
                            post(path)
                                    .session(admin.session)
                                    .header("Origin", "https://log.example")
                                    .header("X-CSRF-TOKEN", proof(admin.session))
                                    .header("If-Match", "\"v0\"")
                                    .contentType("application/json")
                                    .content(invalid))
                    .andExpect(status().isBadRequest());
        mvc.perform(
                        get("/api/v1/servers/"
                                        + server
                                        + "/applications/"
                                        + app
                                        + "/review-preview")
                                .session(member.session))
                .andExpect(status().isNotFound());
        UUID other = server(admin);
        mvc.perform(
                        get("/api/v1/servers/" + other + "/applications/" + app + "/review-preview")
                                .session(admin.session))
                .andExpect(status().isNotFound());
    }

    @Test
    void pausedReviewRejectionRequiresReasonAndAlreadyTerminalReviewDoesNotOverwrite()
            throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        recent(admin);
        var member = login();
        fixtureMember(member);
        UUID server = applicationServer(admin, member), app = submitted(member, server);
        servers.intake(actor(admin), server, "PAUSED", "pause", true, "\"v2\"", "pause");
        String path = "/api/v1/servers/" + server + "/applications/" + app + "/review";
        mvc.perform(
                        post(path)
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .header("If-Match", "\"v0\"")
                                .contentType("application/json")
                                .content(reviewBody("REJECT", null)))
                .andExpect(status().isBadRequest());
        mvc.perform(
                        post(path)
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .header("If-Match", "\"v0\"")
                                .contentType("application/json")
                                .content(reviewBody("REJECT", "not ready")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.application.state").value("REJECTED"));
        mvc.perform(
                        post(path)
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .header("If-Match", "\"v0\"")
                                .contentType("application/json")
                                .content(reviewBody("APPROVE", null)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.alreadyProcessed").value(true))
                .andExpect(jsonPath("$.data.application.review.note").value("not ready"));
        mvc.perform(get("/api/v1/servers/" + server + "/applications/me").session(member.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.cooldownUntil").isString());
        UUID selfServer = applicationServer(admin, admin), selfApp = submitted(admin, selfServer);
        mvc.perform(
                        post("/api/v1/servers/"
                                        + selfServer
                                        + "/applications/"
                                        + selfApp
                                        + "/review")
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .header("If-Match", "\"v0\"")
                                .contentType("application/json")
                                .content(reviewBody("APPROVE", null)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void approvedOutcomeRemainsImmutableWhenMemberEntitlementEndsAndOtherInboxesStayPrivate()
            throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        recent(admin);
        var member = login();
        UUID principal = fixtureMember(member);
        UUID server = applicationServer(admin, member), app = submitted(member, server);
        reviews.decide(
                actor(admin),
                server,
                app,
                "APPROVE",
                "original note",
                null,
                true,
                "\"v0\"",
                "approve");
        var other = login();
        fixtureMember(other);
        String base = "/api/v1/servers/" + server;
        mvc.perform(get(base + "/entitlements/me").session(other.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(0));
        var impact = governance.accessImpact(actor(admin), principal, "DEMOTE");
        governance.changeAccess(
                actor(admin),
                principal,
                "DEMOTE",
                "remove",
                true,
                impact.revision(),
                impact.impactDigest(),
                "demote");
        mvc.perform(get(base + "/entitlements/me").session(member.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].state").value("MEMBERSHIP_REMOVAL"));
        mvc.perform(get(base + "/applications/" + app).session(member.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("APPROVED"))
                .andExpect(jsonPath("$.review.note").value("original note"));
        mvc.perform(get(base + "/entitlements/" + principal).session(admin.session))
                .andExpect(status().isNotFound());
    }

    @Test
    void directGrantRoutesUseScopedAuthorityAndStoreActualSourceWithoutApplicationOrPassword()
            throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        recent(admin);
        UUID server = server(admin);
        var scoped = login();
        UUID scopedId = fixtureMember(scoped);
        servers.assign(actor(admin), server, scopedId, null, "scope", true, "\"v0\"", "scope");
        var member = login();
        UUID principal = fixtureMember(member);
        String base = "/api/v1/servers/" + server + "/entitlements";
        mvc.perform(get(base + "/targets/" + principal).session(scoped.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.member").value(true))
                .andExpect(jsonPath("$.data.serverRevision").value("1"));
        var response =
                mvc.perform(
                                post(base)
                                        .session(scoped.session)
                                        .header("Origin", "https://log.example")
                                        .header("X-CSRF-TOKEN", proof(scoped.session))
                                        .header("If-Match", "\"v1\"")
                                        .header("Idempotency-Key", "direct-bff-key")
                                        .contentType("application/json")
                                        .content(directBody(principal)))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.data.repeated").value(false))
                        .andReturn();
        String id =
                json.readTree(response.getResponse().getContentAsString())
                        .get("data")
                        .get("entitlementId")
                        .stringValue();
        mvc.perform(get(base + "/" + id).session(scoped.session))
                .andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"v0\""))
                .andExpect(jsonPath("$.source").value("DIRECT_GRANT"))
                .andExpect(jsonPath("$.applicationId").doesNotExist())
                .andExpect(jsonPath("$.grant.grantorPrincipalId").value(scopedId.toString()))
                .andExpect(jsonPath("$.allowed").doesNotExist());
        mvc.perform(get(base + "/" + id + "/me").session(member.session))
                .andExpect(status().isOk());
        mvc.perform(get(base + "/targets/" + principal).session(member.session))
                .andExpect(status().isNotFound());
        assertThat(
                        jdbc.sql("SELECT count(*) FROM laslog.whitelist_applications")
                                .query(Long.class)
                                .single())
                .isZero();
    }

    @Test
    void entitlementRoutesRequireStrictBodiesCanonicalReferencesCsrfOriginAndVersions()
            throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        recent(admin);
        UUID server = server(admin);
        var member = login();
        UUID principal = fixtureMember(member);
        String base = "/api/v1/servers/" + server + "/entitlements", body = directBody(principal);
        mvc.perform(
                        post(base)
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isForbidden());
        mvc.perform(
                        post(base)
                                .session(admin.session)
                                .header("Origin", "https://evil.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isForbidden());
        mvc.perform(
                        post(base)
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .header("Idempotency-Key", "missing-direct-version")
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isPreconditionRequired());
        for (String invalid :
                List.of(
                        body.replace("\"reason\":\"reason\"", "\"reason\":5"),
                        body.replace(
                                "\"expiresAt\":null",
                                "\"expiresAt\":\"2027-01-01T00:00:00+08:00\""),
                        body.replace(
                                "\"confirmed\":true", "\"confirmed\":true,\"actor\":\"admin\""),
                        body.replace(principal.toString(), "1-1-1-1-1")))
            mvc.perform(
                            post(base)
                                    .session(admin.session)
                                    .header("Origin", "https://log.example")
                                    .header("X-CSRF-TOKEN", proof(admin.session))
                                    .header("If-Match", "\"v0\"")
                                    .header("Idempotency-Key", UUID.randomUUID().toString())
                                    .contentType("application/json")
                                    .content(invalid))
                    .andExpect(status().isBadRequest());
        mvc.perform(get(base + "/targets/1-1-1-1-1").session(admin.session))
                .andExpect(status().isBadRequest());
        var grant =
                entitlementGovernance.grant(
                        actor(admin),
                        server,
                        principal,
                        null,
                        "reason",
                        true,
                        "\"v0\"",
                        "strict-end-bff-key",
                        "grant");
        mvc.perform(
                        post(base + "/" + grant.entitlementId() + "/surrender")
                                .session(member.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(member.session))
                                .header("If-Match", "\"v0\"")
                                .contentType("application/json")
                                .content(
                                        "{\"confirmed\":true,\"principalId\":\""
                                                + principal
                                                + "\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void removalRequiresRecentOriginalLoginPasswordAndReportsUnavailableEmailOnly()
            throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        recent(admin);
        UUID server = server(admin);
        var member = login();
        UUID principal = fixtureMember(member);
        var grant =
                entitlementGovernance.grant(
                        actor(admin),
                        server,
                        principal,
                        null,
                        "reason",
                        true,
                        "\"v0\"",
                        "remove-bff-key",
                        "grant");
        String base = "/api/v1/servers/" + server + "/entitlements/" + grant.entitlementId();
        jdbc.sql("DELETE FROM laslog.local_password_reauthentication").update();
        mvc.perform(
                        post(base + "/remove")
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .header("If-Match", "\"v0\"")
                                .contentType("application/json")
                                .content("{\"reason\":\"correction\",\"confirmed\":true}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("RECENT_AUTHENTICATION_REQUIRED"));
        recent(admin);
        mvc.perform(
                        post(base + "/remove")
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .header("If-Match", "\"v0\"")
                                .contentType("application/json")
                                .content("{\"reason\":\"correction\",\"confirmed\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.state").value("ADMINISTRATIVE_REMOVAL"))
                .andExpect(jsonPath("$.data.ending.emailStatus").value("CHANNEL_UNAVAILABLE"));
        mvc.perform(get(base + "/me").session(member.session))
                .andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"v1\""))
                .andExpect(jsonPath("$.ending.reason").value("correction"));
        mvc.perform(get("/api/v1/servers/" + server + "/applications/me").session(member.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.cooldownUntil").isString());
    }

    @Test
    void ownSurrenderCannotTargetOtherHolderOrServerAndAddsNoCooldown() throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        recent(admin);
        UUID server = server(admin), otherServer = server(admin);
        var member = login();
        UUID principal = fixtureMember(member);
        var other = login();
        fixtureMember(other);
        var grant =
                entitlementGovernance.grant(
                        actor(admin),
                        server,
                        principal,
                        null,
                        "reason",
                        true,
                        "\"v0\"",
                        "surrender-bff-key",
                        "grant");
        String base = "/api/v1/servers/" + server + "/entitlements/" + grant.entitlementId();
        mvc.perform(get(base + "/me").session(other.session)).andExpect(status().isNotFound());
        mvc.perform(
                        get("/api/v1/servers/"
                                        + otherServer
                                        + "/entitlements/"
                                        + grant.entitlementId()
                                        + "/me")
                                .session(member.session))
                .andExpect(status().isNotFound());
        mvc.perform(
                        post(base + "/surrender")
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .header("If-Match", "\"v0\"")
                                .contentType("application/json")
                                .content("{\"confirmed\":true}"))
                .andExpect(status().isNotFound());
        mvc.perform(
                        post(base + "/surrender")
                                .session(member.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(member.session))
                                .header("If-Match", "\"v0\"")
                                .contentType("application/json")
                                .content("{\"confirmed\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.state").value("VOLUNTARY_SURRENDER"))
                .andExpect(jsonPath("$.data.ending.reason").doesNotExist());
        mvc.perform(get("/api/v1/servers/" + server + "/applications/me").session(member.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.cooldownUntil").doesNotExist());
    }

    @Test
    void directExtensionUsesEntitlementEtagNoAdditionalPasswordAndPrivateHistory()
            throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        recent(admin);
        UUID server = server(admin);
        var member = login();
        UUID principal = fixtureMember(member);
        var grant =
                entitlementGovernance.grant(
                        actor(admin),
                        server,
                        principal,
                        Instant.now().plusSeconds(3600),
                        "original",
                        true,
                        "\"v0\"",
                        "extend-bff-key",
                        "grant");
        jdbc.sql("DELETE FROM laslog.local_password_reauthentication").update();
        String base = "/api/v1/servers/" + server + "/entitlements/" + grant.entitlementId();
        mvc.perform(
                        post(base + "/extend")
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .header("If-Match", "\"v0\"")
                                .contentType("application/json")
                                .content(
                                        "{\"expiresAt\":null,\"reason\":\"indefinite\",\"confirmed\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.revision").value("1"))
                .andExpect(jsonPath("$.data.expiresAt").doesNotExist())
                .andExpect(jsonPath("$.data.grant.reason").value("original"));
        mvc.perform(get(base + "/extensions/me").session(member.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].reason").value("indefinite"))
                .andExpect(jsonPath("$.data[0].revision").value("1"));
        var other = login();
        fixtureMember(other);
        mvc.perform(get(base + "/extensions/me").session(other.session))
                .andExpect(status().isNotFound());
        mvc.perform(get(base + "/extensions").session(member.session))
                .andExpect(status().isNotFound());
        mvc.perform(get(base + "/me").session(member.session))
                .andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"v1\""));
    }

    @Test
    void extensionRoutesRejectUnknownFieldsCoercionOffsetMissingVersionCsrfAndOrigin()
            throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        recent(admin);
        UUID server = server(admin);
        var member = login();
        UUID principal = fixtureMember(member);
        var grant =
                entitlementGovernance.grant(
                        actor(admin),
                        server,
                        principal,
                        Instant.now().plusSeconds(3600),
                        "reason",
                        true,
                        "\"v0\"",
                        "extension-strict-key",
                        "grant");
        String
                path =
                        "/api/v1/servers/"
                                + server
                                + "/entitlements/"
                                + grant.entitlementId()
                                + "/extend",
                body = "{\"expiresAt\":null,\"reason\":\"reason\",\"confirmed\":true}";
        mvc.perform(
                        post(path)
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isForbidden());
        mvc.perform(
                        post(path)
                                .session(admin.session)
                                .header("Origin", "https://evil.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isForbidden());
        mvc.perform(
                        post(path)
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isPreconditionRequired());
        for (String invalid :
                List.of(
                        body.replace("\"reason\":\"reason\"", "\"reason\":3"),
                        body.replace(
                                "\"expiresAt\":null",
                                "\"expiresAt\":\"2027-01-01T00:00:00+08:00\""),
                        body.replace(
                                "\"confirmed\":true", "\"confirmed\":true,\"actor\":\"admin\"")))
            mvc.perform(
                            post(path)
                                    .session(admin.session)
                                    .header("Origin", "https://log.example")
                                    .header("X-CSRF-TOKEN", proof(admin.session))
                                    .header("If-Match", "\"v0\"")
                                    .contentType("application/json")
                                    .content(invalid))
                    .andExpect(status().isBadRequest());
    }

    @Test
    void cooldownSnapshotAndExactEndingRequirePlatformPasswordAndDoNotAlterOriginalOutcome()
            throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        recent(admin);
        var member = login();
        UUID principal = fixtureMember(member);
        UUID server = applicationServer(admin, member), app = submitted(member, server);
        applications.withdraw(actor(member), server, app, true, "\"v0\"", "withdraw");
        String base = "/api/v1/admin/servers/" + server + "/cooldowns/targets/" + principal;
        var checked = cooldowns.inspect(actor(admin), server, principal);
        mvc.perform(get(base).session(admin.session))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist("ETag"))
                .andExpect(jsonPath("$.data.serverRevision").value("2"))
                .andExpect(jsonPath("$.data.sources[0].kind").value("WITHDRAWAL"))
                .andExpect(jsonPath("$.data.sources[0].sourceId").value(app.toString()))
                .andExpect(jsonPath("$.data.allowed").doesNotExist());
        mvc.perform(get(base).session(member.session)).andExpect(status().isNotFound());
        String body =
                "{\"reason\":\"explicit reason\",\"confirmed\":true,\"expectedImpactDigest\":\""
                        + checked.impactDigest()
                        + "\"}";
        jdbc.sql("DELETE FROM laslog.local_password_reauthentication").update();
        mvc.perform(
                        post(base + "/end")
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .header("If-Match", "\"v2\"")
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("RECENT_AUTHENTICATION_REQUIRED"));
        recent(admin);
        mvc.perform(
                        post(base + "/end")
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .header("If-Match", "\"v2\"")
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.endedSources").value(1));
        mvc.perform(get("/api/v1/servers/" + server + "/applications/me").session(member.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.cooldownUntil").doesNotExist());
        mvc.perform(
                        get("/api/v1/servers/" + server + "/applications/" + app)
                                .session(member.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("WITHDRAWN"));
    }

    @Test
    void cooldownGovernanceRejectsCanonicalPrivacyStrictBodyAndChangedDigestVersion()
            throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        recent(admin);
        var member = login();
        UUID principal = fixtureMember(member);
        UUID server = applicationServer(admin, member), app = submitted(member, server);
        applications.withdraw(actor(member), server, app, true, "\"v0\"", "withdraw");
        String
                path =
                        "/api/v1/admin/servers/"
                                + server
                                + "/cooldowns/targets/"
                                + principal
                                + "/end",
                body =
                        "{\"reason\":\"reason\",\"confirmed\":true,\"expectedImpactDigest\":\""
                                + "a".repeat(64)
                                + "\"}";
        mvc.perform(
                        post(path)
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isForbidden());
        mvc.perform(
                        post(path)
                                .session(admin.session)
                                .header("Origin", "https://evil.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isForbidden());
        mvc.perform(
                        post(path)
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isPreconditionRequired());
        mvc.perform(
                        post(path)
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .header("If-Match", "\"v2\"")
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isConflict());
        for (String invalid :
                List.of(
                        body.replace("\"reason\":\"reason\"", "\"reason\":5"),
                        body.replace("\"confirmed\":true", "\"confirmed\":true,\"sources\":[]")))
            mvc.perform(
                            post(path)
                                    .session(admin.session)
                                    .header("Origin", "https://log.example")
                                    .header("X-CSRF-TOKEN", proof(admin.session))
                                    .header("If-Match", "\"v2\"")
                                    .contentType("application/json")
                                    .content(invalid))
                    .andExpect(status().isBadRequest());
        mvc.perform(
                        get("/api/v1/admin/servers/" + server + "/cooldowns/targets/1-1-1-1-1")
                                .session(admin.session))
                .andExpect(status().isBadRequest());
    }

    @Test
    void renewalSubmitAndScopedReviewExtendSameEntitlementWithCurrentRulesAndOriginalVersion()
            throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        recent(admin);
        var member = login();
        UUID principal = fixtureMember(member);
        UUID server = applicationServer(admin, member);
        var grant =
                entitlementGovernance.grant(
                        actor(admin),
                        server,
                        principal,
                        Instant.now().plusSeconds(3600),
                        "original",
                        true,
                        "\"v2\"",
                        "renew-bff-grant",
                        "grant");
        String base = "/api/v1/servers/" + server;
        var rule = ruleAcceptances.own(actor(member), server);
        String body =
                "{\"statement\":\"renew reason\",\"rulesId\":\""
                        + rule.rulesId()
                        + "\",\"rulesVersion\":\"1\",\"expectedEntitlementRevision\":\"0\",\"confirmed\":true}";
        mvc.perform(get(base + "/applications/me").session(member.session))
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath("$.data.renewalCandidates[0].entitlementId")
                                .value(grant.entitlementId().toString()))
                .andExpect(jsonPath("$.data.renewalCandidates[0].revision").value("0"));
        var result =
                mvc.perform(
                                post(base + "/entitlements/" + grant.entitlementId() + "/renewals")
                                        .session(member.session)
                                        .header("Origin", "https://log.example")
                                        .header("X-CSRF-TOKEN", proof(member.session))
                                        .header("If-Match", "\"v3\"")
                                        .header("Idempotency-Key", "renew-bff-submit")
                                        .contentType("application/json")
                                        .content(body))
                        .andExpect(status().isOk())
                        .andReturn();
        String app =
                json.readTree(result.getResponse().getContentAsString())
                        .get("data")
                        .get("applicationId")
                        .stringValue();
        mvc.perform(get(base + "/applications/" + app + "/review-preview").session(admin.session))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist("ETag"))
                .andExpect(jsonPath("$.data.renewalOriginal.revision").value("0"));
        mvc.perform(
                        post(base + "/applications/" + app + "/review")
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .header("If-Match", "\"v0\"")
                                .contentType("application/json")
                                .content(
                                        reviewBody("APPROVE", null)
                                                .replace(
                                                        "\"confirmed\":true",
                                                        "\"confirmed\":true,\"expectedEntitlementRevision\":\"0\"")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.application.renewalOutcome.mode").value("EXTENDED"))
                .andExpect(
                        jsonPath("$.data.application.review.entitlementId")
                                .value(grant.entitlementId().toString()));
        mvc.perform(
                        get(base + "/entitlements/" + grant.entitlementId() + "/me")
                                .session(member.session))
                .andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"v1\""))
                .andExpect(jsonPath("$.source").value("DIRECT_GRANT"));
    }

    @Test
    void renewalStrictBodiesRequireCsrfOriginVersionTextAndExactOriginalOwnership()
            throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        recent(admin);
        var member = login();
        UUID principal = fixtureMember(member);
        UUID server = applicationServer(admin, member);
        var grant =
                entitlementGovernance.grant(
                        actor(admin),
                        server,
                        principal,
                        Instant.now().plusSeconds(3600),
                        "reason",
                        true,
                        "\"v2\"",
                        "renew-strict-grant",
                        "grant");
        var rule = ruleAcceptances.own(actor(member), server);
        String
                path =
                        "/api/v1/servers/"
                                + server
                                + "/entitlements/"
                                + grant.entitlementId()
                                + "/renewals",
                body =
                        "{\"statement\":\"reason\",\"rulesId\":\""
                                + rule.rulesId()
                                + "\",\"rulesVersion\":\"1\",\"expectedEntitlementRevision\":\"0\",\"confirmed\":true}";
        mvc.perform(
                        post(path)
                                .session(member.session)
                                .header("Origin", "https://log.example")
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isForbidden());
        mvc.perform(
                        post(path)
                                .session(member.session)
                                .header("Origin", "https://evil.example")
                                .header("X-CSRF-TOKEN", proof(member.session))
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isForbidden());
        mvc.perform(
                        post(path)
                                .session(member.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(member.session))
                                .header("Idempotency-Key", "renew-no-version")
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isPreconditionRequired());
        for (String invalid :
                List.of(
                        body.replace(
                                "\"expectedEntitlementRevision\":\"0\"",
                                "\"expectedEntitlementRevision\":0"),
                        body.replace("\"statement\":\"reason\"", "\"statement\":7"),
                        body.replace(
                                "\"confirmed\":true",
                                "\"confirmed\":true,\"principalId\":\"" + principal + "\"")))
            mvc.perform(
                            post(path)
                                    .session(member.session)
                                    .header("Origin", "https://log.example")
                                    .header("X-CSRF-TOKEN", proof(member.session))
                                    .header("If-Match", "\"v3\"")
                                    .header("Idempotency-Key", UUID.randomUUID().toString())
                                    .contentType("application/json")
                                    .content(invalid))
                    .andExpect(status().isBadRequest());
        var other = login();
        fixtureMember(other);
        mvc.perform(
                        post(path)
                                .session(other.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(other.session))
                                .header("If-Match", "\"v3\"")
                                .header("Idempotency-Key", "renew-other-holder")
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isNotFound());
    }

    @Test
    void renewalWithdrawalAndManualEntitlementEndingHaveDifferentImmutableTerminalReasons()
            throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        recent(admin);
        var member = login();
        UUID principal = fixtureMember(member);
        UUID server = applicationServer(admin, member);
        var grant =
                entitlementGovernance.grant(
                        actor(admin),
                        server,
                        principal,
                        Instant.now().plusSeconds(3600),
                        "reason",
                        true,
                        "\"v2\"",
                        "renew-close-bff-grant",
                        "grant");
        var rule = ruleAcceptances.own(actor(member), server);
        var app =
                applications.renew(
                        actor(member),
                        server,
                        grant.entitlementId(),
                        "reason",
                        rule.rulesId(),
                        "1",
                        "0",
                        true,
                        "\"v3\"",
                        "renew-close-bff-app",
                        "renew");
        entitlementGovernance.surrender(
                actor(member), server, grant.entitlementId(), true, "\"v0\"", "surrender");
        String base = "/api/v1/servers/" + server;
        mvc.perform(get(base + "/applications/" + app.applicationId()).session(member.session))
                .andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"v1\""))
                .andExpect(jsonPath("$.state").value("CLOSED"))
                .andExpect(jsonPath("$.endReason").value("ENTITLEMENT_ENDED"))
                .andExpect(
                        jsonPath("$.renewal.entitlementId").value(grant.entitlementId().toString()))
                .andExpect(jsonPath("$.renewalOutcome").doesNotExist());
        mvc.perform(get(base + "/applications/me").session(member.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.cooldownUntil").doesNotExist());
    }

    @Test
    void renewalReviewRequiresOriginalRevisionAndDoesNotExposeAnotherHoldersDetail()
            throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        recent(admin);
        var member = login();
        UUID principal = fixtureMember(member);
        UUID server = applicationServer(admin, member);
        var grant =
                entitlementGovernance.grant(
                        actor(admin),
                        server,
                        principal,
                        Instant.now().plusSeconds(3600),
                        "reason",
                        true,
                        "\"v2\"",
                        "renew-review-bff-grant",
                        "grant");
        var rule = ruleAcceptances.own(actor(member), server);
        var app =
                applications.renew(
                        actor(member),
                        server,
                        grant.entitlementId(),
                        "reason",
                        rule.rulesId(),
                        "1",
                        "0",
                        true,
                        "\"v3\"",
                        "renew-review-bff-app",
                        "renew");
        String path = "/api/v1/servers/" + server + "/applications/" + app.applicationId();
        mvc.perform(
                        post(path + "/review")
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .header("If-Match", "\"v0\"")
                                .contentType("application/json")
                                .content(reviewBody("APPROVE", null)))
                .andExpect(status().isBadRequest());
        mvc.perform(
                        post(path + "/review")
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .header("If-Match", "\"v0\"")
                                .contentType("application/json")
                                .content(
                                        reviewBody("APPROVE", null)
                                                .replace(
                                                        "\"confirmed\":true",
                                                        "\"confirmed\":true,\"expectedEntitlementRevision\":\"1\"")))
                .andExpect(status().isPreconditionFailed());
        var other = login();
        fixtureMember(other);
        mvc.perform(get(path).session(other.session)).andExpect(status().isNotFound());
        mvc.perform(get(path + "/review-preview").session(member.session))
                .andExpect(status().isNotFound());
    }

    @Test
    void scopedBanCreationNeedsNoExtraPasswordAndSystemRejectsOnlyExactPendingApplication()
            throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        recent(admin);
        var member = login();
        UUID principal = fixtureMember(member);
        UUID server = applicationServer(admin, member), app = submitted(member, server);
        var scoped = login();
        UUID scopeId = fixtureMember(scoped);
        servers.assign(actor(admin), server, scopeId, null, "scope", true, "\"v2\"", "scope");
        String base = "/api/v1/servers/" + server;
        mvc.perform(get(base + "/bans/targets/" + principal).session(scoped.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.serverRevision").value("3"));
        String impact = base + "/bans/targets/" + principal + "/impact";
        mvc.perform(get(impact)).andExpect(status().isUnauthorized());
        mvc.perform(get(impact).session(member.session)).andExpect(status().isNotFound());
        mvc.perform(get(impact).session(scoped.session).param("principalId", scopeId.toString()))
                .andExpect(status().isBadRequest());
        var effects =
                mvc.perform(get(impact).session(scoped.session))
                        .andExpect(status().isOk())
                        .andExpect(header().string("Cache-Control", "no-store"))
                        .andExpect(jsonPath("$.data.targetId").value(principal.toString()))
                        .andExpect(jsonPath("$.data.effects[1].count").value(1))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        assertThat(effects)
                .doesNotContain(member.auth.getName(), "subject", "connectionId", "reason");
        mvc.perform(get(base + "/applications/" + app).session(member.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("SUBMITTED"));
        var result =
                mvc.perform(
                                post(base + "/bans")
                                        .session(scoped.session)
                                        .header("Origin", "https://log.example")
                                        .header("X-CSRF-TOKEN", proof(scoped.session))
                                        .header("If-Match", "\"v3\"")
                                        .header("Idempotency-Key", "ban-create-bff-key")
                                        .contentType("application/json")
                                        .content(banBody(principal)))
                        .andExpect(status().isOk())
                        .andReturn();
        String ban =
                json.readTree(result.getResponse().getContentAsString())
                        .get("data")
                        .get("id")
                        .stringValue();
        mvc.perform(get(base + "/bans/" + ban).session(scoped.session))
                .andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"v0\""))
                .andExpect(jsonPath("$.emailStatus").value("CHANNEL_UNAVAILABLE"));
        mvc.perform(get(base + "/applications/" + app).session(member.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.review.actorKind").value("SYSTEM"))
                .andExpect(jsonPath("$.review.reviewerPrincipalId").doesNotExist())
                .andExpect(jsonPath("$.review.banId").value(ban));
        mvc.perform(get(base + "/bans/me").session(member.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].banId").value(ban));
    }

    @Test
    void banRoutesRequireStrictTypesCanonicalRefsProofOriginAndCheckedVersion() throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        recent(admin);
        UUID server = server(admin);
        var member = login();
        UUID principal = fixtureMember(member);
        String path = "/api/v1/servers/" + server + "/bans", body = banBody(principal);
        mvc.perform(
                        post(path)
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isForbidden());
        mvc.perform(
                        post(path)
                                .session(admin.session)
                                .header("Origin", "https://evil.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isForbidden());
        mvc.perform(
                        post(path)
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .header("Idempotency-Key", "ban-missing-version")
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isPreconditionRequired());
        for (String invalid :
                List.of(
                        body.replace("\"reason\":\"reason\"", "\"reason\":3"),
                        body.replace(
                                "\"expiresAt\":null",
                                "\"expiresAt\":\"2027-01-01T00:00:00+08:00\""),
                        body.replace(
                                "\"confirmed\":true", "\"confirmed\":true,\"actor\":\"admin\"")))
            mvc.perform(
                            post(path)
                                    .session(admin.session)
                                    .header("Origin", "https://log.example")
                                    .header("X-CSRF-TOKEN", proof(admin.session))
                                    .header("If-Match", "\"v0\"")
                                    .header("Idempotency-Key", UUID.randomUUID().toString())
                                    .contentType("application/json")
                                    .content(invalid))
                    .andExpect(status().isBadRequest());
        mvc.perform(get(path + "/targets/1-1-1-1-1").session(admin.session))
                .andExpect(status().isBadRequest());
    }

    @Test
    void ownAppealAndAcceptanceUseExactBanAppealVersionsAndPasswordWithoutGrantingEntitlement()
            throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        recent(admin);
        UUID server = server(admin);
        var member = login();
        UUID principal = fixtureMember(member);
        UUID ban =
                bans.create(
                                actor(admin),
                                server,
                                principal,
                                "reason",
                                null,
                                true,
                                "\"v0\"",
                                "ban-accept-bff-key")
                        .id();
        String base = "/api/v1/servers/" + server;
        var result =
                mvc.perform(
                                post(base + "/bans/" + ban + "/appeals")
                                        .session(member.session)
                                        .header("Origin", "https://log.example")
                                        .header("X-CSRF-TOKEN", proof(member.session))
                                        .header("If-Match", "\"v0\"")
                                        .header("Idempotency-Key", "appeal-accept-bff-key")
                                        .contentType("application/json")
                                        .content(
                                                "{\"statement\":\"appeal reason\",\"confirmed\":true}"))
                        .andExpect(status().isOk())
                        .andReturn();
        String appeal =
                json.readTree(result.getResponse().getContentAsString())
                        .get("data")
                        .get("id")
                        .stringValue();
        jdbc.sql("DELETE FROM laslog.local_password_reauthentication").update();
        String review =
                "{\"decision\":\"ACCEPT\",\"note\":null,\"expectedBanRevision\":\"0\",\"confirmed\":true}";
        mvc.perform(
                        post(base + "/appeals/" + appeal + "/review")
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .header("If-Match", "\"v0\"")
                                .contentType("application/json")
                                .content(review))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("RECENT_AUTHENTICATION_REQUIRED"));
        recent(admin);
        mvc.perform(
                        post(base + "/appeals/" + appeal + "/review")
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .header("If-Match", "\"v0\"")
                                .contentType("application/json")
                                .content(review))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.state").value("ACCEPTED"));
        mvc.perform(get(base + "/bans/" + ban).session(admin.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("APPEAL_ACCEPTED"));
        assertThat(
                        jdbc.sql("SELECT count(*) FROM laslog.whitelist_entitlements")
                                .query(Long.class)
                                .single())
                .isZero();
    }

    @Test
    void bansAndAppealsRemainPrivateWhileLiveRestrictionBlocksInitialAndDirectGrant()
            throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        recent(admin);
        var member = login();
        UUID principal = fixtureMember(member);
        UUID server = applicationServer(admin, member);
        UUID ban =
                bans.create(
                                actor(admin),
                                server,
                                principal,
                                "reason",
                                null,
                                true,
                                "\"v2\"",
                                "ban-private-bff-key")
                        .id();
        var appeal =
                bans.submitAppeal(
                        actor(member),
                        server,
                        ban,
                        "reason",
                        true,
                        "\"v0\"",
                        "appeal-private-bff-key");
        String base = "/api/v1/servers/" + server;
        var other = login();
        fixtureMember(other);
        mvc.perform(get(base + "/bans/" + ban + "/appeals/me").session(other.session))
                .andExpect(status().isNotFound());
        mvc.perform(get(base + "/appeals/" + appeal.id() + "/me").session(other.session))
                .andExpect(status().isNotFound());
        mvc.perform(get(base + "/bans/" + ban).session(member.session))
                .andExpect(status().isNotFound());
        mvc.perform(
                        post(base + "/applications")
                                .session(member.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(member.session))
                                .header("If-Match", "\"v4\"")
                                .header("Idempotency-Key", "banned-initial-bff")
                                .contentType("application/json")
                                .content(applicationBody(server, "reason")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("SERVER_BANNED"));
        mvc.perform(
                        post(base + "/entitlements")
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .header("If-Match", "\"v4\"")
                                .header("Idempotency-Key", "banned-grant-bff")
                                .contentType("application/json")
                                .content(directBody(principal)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("SERVER_BANNED"));
    }

    @Test
    void actualServerVisitorOwnerSeparatesQualificationFromContentAndWhitelisting()
            throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        recent(admin);
        UUID server = server(admin);
        servers.rules(actor(admin), server, "Rules", true, "\"v0\"", "rules");
        servers.intake(actor(admin), server, "OPEN", "ready", true, "\"v1\"", "intake");
        var visitor = login();
        UUID principal = fixtureMember(visitor);
        jdbc.sql("UPDATE laslog.platform_profiles SET member=false WHERE principal_id=:id")
                .param("id", principal)
                .update();
        String base = "/api/v1/servers/" + server;
        mvc.perform(get("/api/v1/visitor-capabilities").session(admin.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].ownerAvailable").value(false))
                .andExpect(jsonPath("$.data[6].ownerAvailable").value(true));
        mvc.perform(get(base + "/preview").session(visitor.session))
                .andExpect(status().isNotFound());
        qualify(admin, principal, server);
        mvc.perform(get(base + "/preview").session(visitor.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rules").value("Rules"));
        mvc.perform(get(base + "/applications/me").session(visitor.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(0));
        var current = ruleAcceptances.own(actor(visitor), server);
        ruleAcceptances.accept(
                actor(visitor),
                server,
                current.rulesId(),
                current.rulesVersion(),
                true,
                "\"v2\"",
                "accept");
        var result =
                mvc.perform(
                                post(base + "/applications")
                                        .session(visitor.session)
                                        .header("Origin", "https://log.example")
                                        .header("X-CSRF-TOKEN", proof(visitor.session))
                                        .header("If-Match", "\"v2\"")
                                        .header("Idempotency-Key", "visitor-http-submit")
                                        .contentType("application/json")
                                        .content(applicationBody(server, "visitor reason")))
                        .andExpect(status().isOk())
                        .andReturn();
        String application =
                json.readTree(result.getResponse().getContentAsString())
                        .get("data")
                        .get("applicationId")
                        .stringValue();
        mvc.perform(get(base + "/applications/" + application).session(visitor.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.source").value("VISITOR_SELF"));
        assertThat(
                        jdbc.sql("SELECT count(*) FROM laslog.whitelist_entitlements")
                                .query(Long.class)
                                .single())
                .isZero();
        String explain =
                "{\"capability\":\"server.whitelist.apply\",\"resourceType\":\"SERVER\",\"resourceId\":\""
                        + server
                        + "\"}";
        mvc.perform(
                        post("/api/v1/me/authorization/explain")
                                .session(visitor.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(visitor.session))
                                .contentType("application/json")
                                .content(explain))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.sources[0]").value("VISITOR_ASSIGNMENT"));
    }

    @Test
    void visitorDirectGrantHttpKeepsOriginAfterPromotionAndRevocationIsAtomic() throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        recent(admin);
        UUID server = server(admin);
        var visitor = login();
        UUID principal = fixtureMember(visitor);
        jdbc.sql("UPDATE laslog.platform_profiles SET member=false WHERE principal_id=:id")
                .param("id", principal)
                .update();
        var assignment = qualify(admin, principal, server);
        String base = "/api/v1/servers/" + server;
        mvc.perform(get(base + "/entitlements/targets/" + principal).session(admin.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.visitorQualified").value(true));
        var result =
                mvc.perform(
                                post(base + "/entitlements")
                                        .session(admin.session)
                                        .header("Origin", "https://log.example")
                                        .header("X-CSRF-TOKEN", proof(admin.session))
                                        .header("If-Match", "\"v0\"")
                                        .header("Idempotency-Key", "visitor-http-grant")
                                        .contentType("application/json")
                                        .content(directBody(principal)))
                        .andExpect(status().isOk())
                        .andReturn();
        String entitlement =
                json.readTree(result.getResponse().getContentAsString())
                        .get("data")
                        .get("entitlementId")
                        .stringValue();
        mapper.promote(principal);
        mvc.perform(get(base + "/entitlements/" + entitlement + "/me").session(visitor.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.eligibility").value("VISITOR"));
        visitorAssignments.revoke(
                actor(admin),
                assignment.id(),
                "end",
                true,
                visitorAssignments.target(actor(admin), principal).revision(),
                "revoke");
        mvc.perform(get(base + "/entitlements/" + entitlement + "/me").session(visitor.session))
                .andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"v1\""))
                .andExpect(jsonPath("$.state").value("VISITOR_ACCESS_ENDED"));
        assertThat(mapper.profile(principal).member()).isTrue();
    }

    @Test
    void visitorQualificationLossClosesOwnPendingHistoryWithoutCooldownOrPrivacyLeak()
            throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        recent(admin);
        var visitor = login();
        UUID principal = fixtureMember(visitor);
        UUID server = applicationServer(admin, visitor);
        jdbc.sql("UPDATE laslog.platform_profiles SET member=false WHERE principal_id=:id")
                .param("id", principal)
                .update();
        var assignment = qualify(admin, principal, server);
        UUID app = submitted(visitor, server);
        visitorAssignments.revoke(
                actor(admin),
                assignment.id(),
                "end",
                true,
                visitorAssignments.target(actor(admin), principal).revision(),
                "revoke");
        String base = "/api/v1/servers/" + server;
        mvc.perform(get(base + "/applications/" + app).session(visitor.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("CLOSED"))
                .andExpect(jsonPath("$.endReason").value("VISITOR_ACCESS_ENDED"));
        mvc.perform(get(base + "/applications/me").session(visitor.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.cooldownUntil").doesNotExist());
        var other = login();
        fixtureMember(other);
        mvc.perform(get(base + "/applications/" + app).session(other.session))
                .andExpect(status().isNotFound());
    }

    private org.las.log.platform.visitor.VisitorAssignment qualify(
            Login admin, UUID principal, UUID server) {
        return visitorAssignments.create(
                actor(admin),
                principal,
                "server.access.qualify",
                server,
                null,
                "independent",
                true,
                visitorAssignments.target(actor(admin), principal).revision(),
                "qualification");
    }

    private String banBody(UUID principal) {
        return "{\"principalId\":\""
                + principal
                + "\",\"reason\":\"reason\",\"expiresAt\":null,\"confirmed\":true}";
    }

    @Test
    void attachedMemberSigningHttpRequiresPasswordStrictRowsAndInspectedVersion() throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        recent(admin);
        UUID server = server(admin);
        servers.rules(actor(admin), server, "Member rules", true, "\"v0\"", "publish");
        String body = memberInvitationBody(server, "1");
        jdbc.sql("DELETE FROM laslog.local_password_reauthentication").update();
        mvc.perform(
                        post("/api/v1/admin/invitations")
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .header("Idempotency-Key", "attached-no-pwd")
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("RECENT_AUTHENTICATION_REQUIRED"));
        recent(admin);
        for (String invalid :
                List.of(
                        body.replace(
                                "\"expectedServerRevision\":\"1\"", "\"expectedServerRevision\":1"),
                        body.replace("\"confirmed\":true", "\"confirmed\":\"true\""),
                        body.replace(
                                "\"expiresAt\":null",
                                "\"expiresAt\":null,\"capability\":\"server.administrator.manage\"")))
            mvc.perform(
                            post("/api/v1/admin/invitations")
                                    .session(admin.session)
                                    .header("Origin", "https://log.example")
                                    .header("X-CSRF-TOKEN", proof(admin.session))
                                    .header("Idempotency-Key", UUID.randomUUID().toString())
                                    .contentType("application/json")
                                    .content(invalid))
                    .andExpect(status().isBadRequest());
        mvc.perform(
                        post("/api/v1/admin/invitations")
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .header("Idempotency-Key", "attached-stale-sign")
                                .contentType("application/json")
                                .content(memberInvitationBody(server, "0")))
                .andExpect(status().isPreconditionFailed());
    }

    @Test
    void unenteredAttachedMemberHttpUsesPurposeBoundRulesAndWholeExplicitRedemption()
            throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        recent(admin);
        UUID server = server(admin);
        servers.rules(
                actor(admin), server, "Current member invitation rules", true, "\"v0\"", "publish");
        var signed =
                mvc.perform(
                                post("/api/v1/admin/invitations")
                                        .session(admin.session)
                                        .header("Origin", "https://log.example")
                                        .header("X-CSRF-TOKEN", proof(admin.session))
                                        .header("Idempotency-Key", "attached-http-sign")
                                        .contentType("application/json")
                                        .content(memberInvitationBody(server, "1")))
                        .andExpect(status().isOk())
                        .andReturn();
        String token =
                json.readTree(signed.getResponse().getContentAsString())
                        .get("data")
                        .get("token")
                        .stringValue();
        var prospect = login();
        mvc.perform(get("/api/v1/servers/" + server + "/preview").session(prospect.session))
                .andExpect(status().isForbidden());
        var inspected =
                mvc.perform(
                                post("/api/v1/invitations/inspect")
                                        .session(prospect.session)
                                        .header("Origin", "https://log.example")
                                        .header("X-CSRF-TOKEN", proof(prospect.session))
                                        .contentType("application/json")
                                        .content("{\"token\":\"" + token + "\"}"))
                        .andExpect(status().isOk())
                        .andExpect(
                                jsonPath("$.data.memberServers[0].rules")
                                        .value("Current member invitation rules"))
                        .andExpect(jsonPath("$.data.memberServers[0].usable").value(true))
                        .andReturn();
        String rules =
                json.readTree(inspected.getResponse().getContentAsString())
                        .get("data")
                        .get("memberServers")
                        .get(0)
                        .get("rulesId")
                        .stringValue();
        mvc.perform(
                        post("/api/v1/invitations/redeem")
                                .session(prospect.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(prospect.session))
                                .contentType("application/json")
                                .content("{\"token\":\"" + token + "\",\"confirmed\":true}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("CURRENT_RULES_ACCEPTANCE_REQUIRED"));
        mvc.perform(get("/api/v1/entry-state").session(prospect.session))
                .andExpect(jsonPath("$.data.relationship").value("UNENTERED"));
        mvc.perform(
                        post("/api/v1/invitations/redeem")
                                .session(prospect.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(prospect.session))
                                .contentType("application/json")
                                .content(memberRedemptionBody(token, server, rules, "1")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.relationship").value("MEMBER"))
                .andExpect(jsonPath("$.data.deferredState").value("PENDING"))
                .andExpect(jsonPath("$.data.entitlementIds.length()").value(0));
        var receiptPath =
                "/api/v1/me/invitation-redemptions/"
                        + json.readTree(signed.getResponse().getContentAsString())
                                .get("data")
                                .get("invitationId")
                                .stringValue();
        mvc.perform(get(receiptPath).session(prospect.session))
                .andExpect(jsonPath("$.data.state").value("PENDING"));
        String etag =
                mvc.perform(get("/api/v1/me/profile").session(prospect.session))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getHeader("ETag");
        mvc.perform(
                        put("/api/v1/me/profile/initialization")
                                .session(prospect.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(prospect.session))
                                .header("If-Match", etag)
                                .contentType("application/json")
                                .content(
                                        "{\"confirmed\":true,\"handle\":\"memberinit\",\"qq\":\"54321\"}"))
                .andExpect(status().isOk());
        var receipt =
                mvc.perform(get(receiptPath).session(prospect.session))
                        .andExpect(jsonPath("$.data.state").value("APPLIED"))
                        .andReturn();
        String entitlement =
                json.readTree(receipt.getResponse().getContentAsString())
                        .get("data")
                        .get("entitlementIds")
                        .get(0)
                        .stringValue();
        var detail =
                mvc.perform(
                                get("/api/v1/servers/"
                                                + server
                                                + "/entitlements/"
                                                + entitlement
                                                + "/me")
                                        .session(prospect.session))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.source").value("MEMBER_INVITATION"))
                        .andExpect(jsonPath("$.invitation.rulesVersion").value("1"))
                        .andExpect(jsonPath("$.grant").doesNotExist())
                        .andReturn();
        assertThat(detail.getResponse().getContentAsString())
                .doesNotContain(token, "fixture-access");
    }

    @Test
    void attachedConsentHttpRejectsCoercionClaimsOriginAndRulesChangedWithoutPartialEntry()
            throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        recent(admin);
        UUID server = server(admin);
        servers.rules(actor(admin), server, "First rules", true, "\"v0\"", "publish");
        var signed =
                service.issue(
                        actor(admin),
                        new PlatformEntryService.IssueCommand(
                                "MEMBER_INVITATION",
                                null,
                                1,
                                7,
                                List.of(),
                                List.of(new MemberInvitationOwner.Grant(server, null, "1")),
                                "reason"),
                        "attached-consent-sign",
                        "sign");
        var prospect = login();
        String
                rules =
                        service.inspect(actor(prospect), signed.token(), "inspect")
                                .memberServers()
                                .getFirst()
                                .rulesId()
                                .toString(),
                body = memberRedemptionBody(signed.token(), server, rules, "1");
        mvc.perform(
                        post("/api/v1/invitations/redeem")
                                .session(prospect.session)
                                .header("Origin", "https://evil.example")
                                .header("X-CSRF-TOKEN", proof(prospect.session))
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isForbidden());
        for (String invalid :
                List.of(
                        body.replace("\"confirmed\":true", "\"confirmed\":true,\"qq\":null"),
                        body.replace("\"rulesVersion\":\"1\"", "\"rulesVersion\":1"),
                        body.replace(
                                "\"serverRevision\":\"1\"",
                                "\"serverRevision\":\"1\",\"allowed\":true")))
            mvc.perform(
                            post("/api/v1/invitations/redeem")
                                    .session(prospect.session)
                                    .header("Origin", "https://log.example")
                                    .header("X-CSRF-TOKEN", proof(prospect.session))
                                    .contentType("application/json")
                                    .content(invalid))
                    .andExpect(status().isBadRequest());
        servers.rules(actor(admin), server, "Replacement rules", true, "\"v1\"", "replace");
        mvc.perform(
                        post("/api/v1/invitations/redeem")
                                .session(prospect.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(prospect.session))
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isPreconditionFailed());
        mvc.perform(get("/api/v1/entry-state").session(prospect.session))
                .andExpect(jsonPath("$.data.relationship").value("UNENTERED"));
        assertThat(mapper.invitation(signed.invitationId()).redeemed()).isZero();
    }

    @Test
    void attachedMemberHttpPreservesVisitorSourceAndHistoricalReplayAfterEnding() throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        recent(admin);
        UUID server = server(admin);
        servers.rules(actor(admin), server, "Rules", true, "\"v0\"", "publish");
        var visitor = login();
        UUID principal = fixtureMember(visitor);
        jdbc.sql("UPDATE laslog.platform_profiles SET member=false WHERE principal_id=:id")
                .param("id", principal)
                .update();
        org.las.log.test.PeopleFixtures.ready(jdbc, principal);
        jdbc.sql(
                        "INSERT INTO laslog.profile_contacts(principal_id,qq) VALUES(:id,'54321') ON CONFLICT DO NOTHING")
                .param("id", principal)
                .update();
        qualify(admin, principal, server);
        var old =
                entitlementGovernance.grant(
                        actor(admin),
                        server,
                        principal,
                        null,
                        "visitor old",
                        true,
                        "\"v1\"",
                        "attached-existing-visitor",
                        "grant");
        var signed =
                service.issue(
                        actor(admin),
                        new PlatformEntryService.IssueCommand(
                                "MEMBER_INVITATION",
                                principal,
                                1,
                                7,
                                List.of(),
                                List.of(new MemberInvitationOwner.Grant(server, null, "2")),
                                "reason"),
                        "attached-existing-sign",
                        "sign");
        var offer =
                service.inspect(actor(visitor), signed.token(), "inspect")
                        .memberServers()
                        .getFirst();
        var result =
                service.redeem(
                        actor(visitor),
                        signed.token(),
                        true,
                        List.of(
                                new MemberInvitationOwner.Consent(
                                        server,
                                        offer.rulesId(),
                                        offer.rulesVersion(),
                                        offer.serverRevision())),
                        "redeem");
        UUID added = result.entitlementIds().getFirst();
        assertThat(
                        entitlementGovernance
                                .own(actor(visitor), server, old.entitlementId())
                                .eligibility())
                .isEqualTo("VISITOR");
        mvc.perform(
                        get("/api/v1/servers/" + server + "/entitlements/support/me")
                                .session(visitor.session))
                .andExpect(jsonPath("$.data.sourceIds.length()").value(2));
        entitlementGovernance.surrender(actor(visitor), server, added, true, "\"v0\"", "surrender");
        mvc.perform(
                        post("/api/v1/invitations/redeem")
                                .session(visitor.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(visitor.session))
                                .contentType("application/json")
                                .content(
                                        "{\"token\":\""
                                                + signed.token()
                                                + "\",\"confirmed\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.repeated").value(true))
                .andExpect(jsonPath("$.data.entitlementIds[0]").value(added.toString()));
        mvc.perform(
                        get("/api/v1/servers/" + server + "/entitlements/" + added + "/me")
                                .session(visitor.session))
                .andExpect(jsonPath("$.state").value("VOLUNTARY_SURRENDER"));
    }

    private String memberInvitationBody(UUID server, String revision) {
        return "{\"kind\":\"MEMBER_INVITATION\",\"maxRedemptions\":1,\"lifetimeDays\":7,\"serverEntitlements\":[{\"serverId\":\""
                + server
                + "\",\"expiresAt\":null,\"expectedServerRevision\":\""
                + revision
                + "\"}],\"reason\":\"reason\",\"confirmed\":true}";
    }

    private String memberRedemptionBody(String token, UUID server, String rules, String revision) {
        return "{\"token\":\""
                + token
                + "\",\"confirmed\":true,\"serverConsents\":[{\"serverId\":\""
                + server
                + "\",\"rulesId\":\""
                + rules
                + "\",\"rulesVersion\":\"1\",\"serverRevision\":\""
                + revision
                + "\"}]}";
    }

    @Test
    void multipleGrantHttpAddsIndependentSourcesAndOwnSummaryIsPrivateNotAnAllow()
            throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        recent(admin);
        UUID server = server(admin);
        var member = login();
        UUID principal = fixtureMember(member);
        String base = "/api/v1/servers/" + server;
        var first =
                entitlementGovernance.grant(
                        actor(admin),
                        server,
                        principal,
                        null,
                        "first",
                        true,
                        "\"v0\"",
                        "multiple-http-first",
                        "grant");
        var second =
                entitlementGovernance.grant(
                        actor(admin),
                        server,
                        principal,
                        null,
                        "second",
                        true,
                        "\"v1\"",
                        "multiple-http-second",
                        "grant");
        mvc.perform(get(base + "/entitlements/support/me").session(member.session))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(header().doesNotExist("ETag"))
                .andExpect(jsonPath("$.data.sourceIds.length()").value(2))
                .andExpect(jsonPath("$.data.allowed").doesNotExist())
                .andExpect(jsonPath("$.data.effectiveUntil").doesNotExist());
        mvc.perform(get(base + "/entitlements/targets/" + principal).session(admin.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.support.sourceIds.length()").value(2));
        var other = login();
        fixtureMember(other);
        mvc.perform(get(base + "/entitlements/support/me").session(other.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.sourceIds.length()").value(0));
        assertThat(first.entitlementId()).isNotEqualTo(second.entitlementId());
    }

    @Test
    void endingOneHttpSourceKeepsOtherSupportAndPluralRenewalCandidates() throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        recent(admin);
        var member = login();
        UUID principal = fixtureMember(member), server = applicationServer(admin, member);
        String base = "/api/v1/servers/" + server;
        var expiry = Instant.now().plusSeconds(7 * 86400L);
        var first =
                entitlementGovernance.grant(
                        actor(admin),
                        server,
                        principal,
                        expiry,
                        "first",
                        true,
                        "\"v2\"",
                        "multiple-end-first",
                        "grant");
        var second =
                entitlementGovernance.grant(
                        actor(admin),
                        server,
                        principal,
                        expiry.plusSeconds(86400),
                        "second",
                        true,
                        "\"v3\"",
                        "multiple-end-second",
                        "grant");
        mvc.perform(get(base + "/applications/me").session(member.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.activeEntitlementIds.length()").value(2))
                .andExpect(jsonPath("$.data.renewalCandidates.length()").value(2))
                .andExpect(jsonPath("$.data.activeEntitlementId").doesNotExist());
        mvc.perform(
                        post(base + "/entitlements/" + first.entitlementId() + "/remove")
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .header("If-Match", "\"v0\"")
                                .contentType("application/json")
                                .content("{\"reason\":\"exact source only\",\"confirmed\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.state").value("ADMINISTRATIVE_REMOVAL"));
        mvc.perform(get(base + "/entitlements/support/me").session(member.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.sourceIds.length()").value(1))
                .andExpect(
                        jsonPath("$.data.sourceIds[0]").value(second.entitlementId().toString()));
        mvc.perform(
                        get(base + "/entitlements/" + second.entitlementId() + "/me")
                                .session(member.session))
                .andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"v0\""));
    }

    @Test
    void projectedAuthorityCannotBeSubmittedAsGrantAndSuspensionStillBlocksSummary()
            throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        recent(admin);
        UUID server = server(admin);
        var member = login();
        UUID principal = fixtureMember(member);
        String base = "/api/v1/servers/" + server;
        mvc.perform(
                        post(base + "/entitlements")
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .header("If-Match", "\"v0\"")
                                .header("Idempotency-Key", "multiple-claim-denied")
                                .contentType("application/json")
                                .content(
                                        directBody(principal)
                                                .replace(
                                                        "\"confirmed\":true",
                                                        "\"confirmed\":true,\"support\":{\"allowed\":true}")))
                .andExpect(status().isBadRequest());
        jdbc.sql("UPDATE laslog.platform_profiles SET suspended=true WHERE principal_id=:id")
                .param("id", principal)
                .update();
        mvc.perform(get(base + "/entitlements/support/me").session(member.session))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("PLATFORM_ACCESS_SUSPENDED"));
    }

    @Test
    void archiveRestoreHttpRequiresPasswordOriginProofStrictBodyAndCheckedVersion()
            throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        recent(admin);
        UUID server = server(admin);
        String base = "/api/v1/servers/" + server,
                body = "{\"reason\":\"archive reason\",\"confirmed\":true}";
        mvc.perform(
                        post(base + "/archive")
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("If-Match", "\"v0\"")
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isForbidden());
        mvc.perform(
                        post(base + "/archive")
                                .session(admin.session)
                                .header("Origin", "https://evil.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .header("If-Match", "\"v0\"")
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isForbidden());
        for (String invalid :
                List.of(
                        body.replace("true", "\"true\""),
                        body.replace("\"archive reason\"", "3"),
                        body.replace(
                                "\"confirmed\":true", "\"confirmed\":true,\"state\":\"ARCHIVED\"")))
            mvc.perform(
                            post(base + "/archive")
                                    .session(admin.session)
                                    .header("Origin", "https://log.example")
                                    .header("X-CSRF-TOKEN", proof(admin.session))
                                    .header("If-Match", "\"v0\"")
                                    .contentType("application/json")
                                    .content(invalid))
                    .andExpect(status().isBadRequest());
        mvc.perform(
                        post(base + "/archive")
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isPreconditionRequired());
        jdbc.sql("DELETE FROM laslog.local_password_reauthentication").update();
        mvc.perform(
                        post(base + "/archive")
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .header("If-Match", "\"v0\"")
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("RECENT_AUTHENTICATION_REQUIRED"));
    }

    @Test
    void archiveHttpAtomicallyClosesPendingAndRestoreKeepsPausedPrivateHistory() throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        recent(admin);
        var member = login();
        fixtureMember(member);
        UUID server = applicationServer(admin, member), app = submitted(member, server);
        String base = "/api/v1/servers/" + server,
                body = "{\"reason\":\"retire for maintenance\",\"confirmed\":true}";
        mvc.perform(
                        post(base + "/archive")
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .header("If-Match", "\"v2\"")
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.state").value("ARCHIVED"))
                .andExpect(jsonPath("$.data.closedApplications").value(1))
                .andExpect(jsonPath("$.data.emailStatus").value("CHANNEL_UNAVAILABLE"))
                .andExpect(jsonPath("$.data.gameAck").doesNotExist());
        mvc.perform(get(base + "/applications/" + app).session(member.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.endReason").value("SERVER_ARCHIVED"));
        mvc.perform(get(base + "/applications/me").session(member.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.cooldownUntil").doesNotExist());
        mvc.perform(get(base + "/lifecycle-history").session(member.session))
                .andExpect(status().isNotFound());
        mvc.perform(get(base + "/lifecycle-history").session(admin.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].reason").value("retire for maintenance"));
        jdbc.sql("DELETE FROM laslog.local_password_reauthentication").update();
        mvc.perform(
                        post(base + "/restore")
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .header("If-Match", "\"v3\"")
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isForbidden());
        recent(admin);
        mvc.perform(
                        post(base + "/restore")
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .header("If-Match", "\"v3\"")
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.state").value("ACTIVE"))
                .andExpect(jsonPath("$.data.intake").value("PAUSED"));
        mvc.perform(get(base + "/applications/" + app).session(member.session))
                .andExpect(jsonPath("$.state").value("CLOSED"));
    }

    @Test
    void archivedScopedAdminCanReadAndGovernBansButCannotRestoreOrGrant() throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        recent(admin);
        UUID server = server(admin);
        var scoped = login();
        UUID principal = fixtureMember(scoped);
        servers.assign(actor(admin), server, principal, null, "scope", true, "\"v0\"", "assign");
        String base = "/api/v1/servers/" + server,
                body = "{\"reason\":\"reason\",\"confirmed\":true}";
        mvc.perform(
                        post(base + "/archive")
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .header("If-Match", "\"v1\"")
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isOk());
        mvc.perform(get(base).session(scoped.session))
                .andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"v2\""))
                .andExpect(jsonPath("$.state").value("ARCHIVED"));
        mvc.perform(get(base + "/lifecycle-history").session(scoped.session))
                .andExpect(status().isOk());
        recent(scoped);
        mvc.perform(
                        post(base + "/restore")
                                .session(scoped.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(scoped.session))
                                .header("If-Match", "\"v2\"")
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isForbidden());
        var target = login();
        UUID targetId = fixtureMember(target);
        mvc.perform(
                        post(base + "/bans")
                                .session(scoped.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(scoped.session))
                                .header("If-Match", "\"v2\"")
                                .header("Idempotency-Key", "archived-http-ban")
                                .contentType("application/json")
                                .content(banBody(targetId)))
                .andExpect(status().isOk());
        mvc.perform(
                        post(base + "/entitlements")
                                .session(scoped.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(scoped.session))
                                .header("If-Match", "\"v3\"")
                                .header("Idempotency-Key", "archived-http-grant")
                                .contentType("application/json")
                                .content(directBody(targetId)))
                .andExpect(status().isNotFound());
    }

    @Test
    void lifecycleExplanationOnlyOffersPlatformSourceAndStaleArchiveCannotReplayAfterRestore()
            throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        recent(admin);
        UUID server = server(admin);
        String base = "/api/v1/servers/" + server,
                body = "{\"reason\":\"reason\",\"confirmed\":true}",
                explain =
                        "{\"capability\":\"server.lifecycle.archive\",\"resourceType\":\"SERVER\",\"resourceId\":\""
                                + server
                                + "\"}";
        mvc.perform(
                        post("/api/v1/me/authorization/explain")
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .contentType("application/json")
                                .content(explain))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.sources[0]").value("SYSTEM_ROLE"))
                .andExpect(jsonPath("$.data.remainingChecks").isArray());
        for (String action : List.of("archive", "restore")) {
            String version = action.equals("archive") ? "\"v0\"" : "\"v1\"";
            mvc.perform(
                            post(base + "/" + action)
                                    .session(admin.session)
                                    .header("Origin", "https://log.example")
                                    .header("X-CSRF-TOKEN", proof(admin.session))
                                    .header("If-Match", version)
                                    .contentType("application/json")
                                    .content(body))
                    .andExpect(status().isOk());
        }
        mvc.perform(
                        post(base + "/archive")
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .header("If-Match", "\"v0\"")
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isPreconditionFailed());
        mvc.perform(get(base).session(admin.session))
                .andExpect(jsonPath("$.state").value("ACTIVE"));
    }

    @Test
    void serviceRequestsDoNotRotateOrEndExistingHumanBrowserSession() throws Exception {
        var human = login();
        fixtureAdmin(human);
        recent(human);
        UUID server = server(human);
        var credential =
                gateways.create(
                        actor(human),
                        "Proxy",
                        List.of(server),
                        "test",
                        true,
                        "gateway-isolation-key",
                        "create");
        proof(human.session);
        var before = java.util.Collections.list(human.session.getAttributeNames());
        String beforeId = human.session.getId();
        mvc.perform(get("/api/v1/gateway/service").session(human.session).secure(true))
                .andExpect(status().isUnauthorized());
        mvc.perform(
                        get("/api/v1/gateway/service")
                                .session(human.session)
                                .secure(true)
                                .header("Authorization", "Bearer " + credential.credential()))
                .andExpect(status().isOk());
        assertThat(human.session.isInvalid()).isFalse();
        assertThat(java.util.Collections.list(human.session.getAttributeNames()))
                .containsAll(before);
        var saved =
                (org.springframework.security.core.context.SecurityContext)
                        human.session.getAttribute("SPRING_SECURITY_CONTEXT");
        assertThat(saved.getAuthentication()).isSameAs(human.auth);
        assertThat(human.session.getId()).isEqualTo(beforeId);
        proof(human.session);
    }

    @Test
    void gatewayCredentialHttpLifecycleUsesHumanGovernanceAndIsolatesServiceIdentity()
            throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        recent(admin);
        UUID server = server(admin);
        String body = gatewayBody(server), base = "/api/v1/admin/gateways";
        var issued =
                mvc.perform(
                                post(base)
                                        .session(admin.session)
                                        .header("Origin", "https://log.example")
                                        .header("X-CSRF-TOKEN", proof(admin.session))
                                        .header("Idempotency-Key", "gateway-http-create")
                                        .contentType("application/json")
                                        .content(body))
                        .andExpect(status().isOk())
                        .andExpect(header().string("Cache-Control", "no-store"))
                        .andReturn();
        var data = json.readTree(issued.getResponse().getContentAsString()).get("data");
        String id = data.get("gatewayId").stringValue(),
                secret = data.get("credential").stringValue();
        mvc.perform(get(base + "/" + id).session(admin.session))
                .andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"v0\""))
                .andExpect(jsonPath("$.credential").doesNotExist())
                .andExpect(jsonPath("$.credentialDigest").doesNotExist());
        mvc.perform(get("/api/v1/gateway/service").session(admin.session).secure(true))
                .andExpect(status().isUnauthorized());
        mvc.perform(
                        get("/api/v1/gateway/service")
                                .session(admin.session)
                                .secure(true)
                                .header("Authorization", "Bearer " + secret))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.gatewayId").value(id));
        mvc.perform(get(base).secure(true).header("Authorization", "Bearer " + secret))
                .andExpect(status().isUnauthorized());
        mvc.perform(
                        post(base)
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .header("Idempotency-Key", "gateway-http-create")
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.repeated").value(true))
                .andExpect(jsonPath("$.data.credential").doesNotExist());
        var rotated =
                mvc.perform(
                                post(base + "/" + id + "/credentials/rotate")
                                        .session(admin.session)
                                        .header("Origin", "https://log.example")
                                        .header("X-CSRF-TOKEN", proof(admin.session))
                                        .header("If-Match", "\"v0\"")
                                        .header("Idempotency-Key", "gateway-http-rotate")
                                        .contentType("application/json")
                                        .content("{\"reason\":\"rotate\",\"confirmed\":true}"))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.data.credentialGeneration").value("2"))
                        .andReturn();
        String replacement =
                json.readTree(rotated.getResponse().getContentAsString())
                        .get("data")
                        .get("credential")
                        .stringValue();
        mvc.perform(
                        get("/api/v1/gateway/service")
                                .secure(true)
                                .header("Authorization", "Bearer " + secret))
                .andExpect(status().isUnauthorized());
        mvc.perform(
                        get("/api/v1/gateway/service")
                                .secure(true)
                                .header("Authorization", "Bearer " + replacement))
                .andExpect(status().isOk());
        mvc.perform(
                        post(base + "/" + id + "/revoke")
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .header("If-Match", "\"v1\"")
                                .header("Idempotency-Key", "gateway-http-revoke")
                                .contentType("application/json")
                                .content("{\"reason\":\"retire\",\"confirmed\":true}"))
                .andExpect(status().isOk());
        mvc.perform(
                        get("/api/v1/gateway/service")
                                .secure(true)
                                .header("Authorization", "Bearer " + replacement))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void gatewayManagementHttpRequiresPasswordOriginProofStrictBodyAndCurrentPlatformRole()
            throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        recent(admin);
        UUID server = server(admin);
        String body = gatewayBody(server), base = "/api/v1/admin/gateways";
        mvc.perform(
                        post(base)
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("Idempotency-Key", "gateway-no-proof")
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isForbidden());
        mvc.perform(
                        post(base)
                                .session(admin.session)
                                .header("Origin", "https://evil.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .header("Idempotency-Key", "gateway-bad-origin")
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isForbidden());
        for (String invalid :
                List.of(
                        body.replace("\"confirmed\":true", "\"confirmed\":\"true\""),
                        body.replace(
                                "\"confirmed\":true",
                                "\"confirmed\":true,\"gatewayId\":\"forged\""),
                        body.replace("\"name\":\"Proxy\"", "\"name\":3")))
            mvc.perform(
                            post(base)
                                    .session(admin.session)
                                    .header("Origin", "https://log.example")
                                    .header("X-CSRF-TOKEN", proof(admin.session))
                                    .header("Idempotency-Key", UUID.randomUUID().toString())
                                    .contentType("application/json")
                                    .content(invalid))
                    .andExpect(status().isBadRequest());
        jdbc.sql("DELETE FROM laslog.local_password_reauthentication").update();
        mvc.perform(
                        post(base)
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .header("Idempotency-Key", "gateway-no-password")
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("RECENT_AUTHENTICATION_REQUIRED"));
        recent(admin);
        var scoped = login();
        UUID principal = fixtureMember(scoped);
        recent(scoped);
        servers.assign(actor(admin), server, principal, null, "scope", true, "\"v0\"", "assign");
        mvc.perform(
                        post(base)
                                .session(scoped.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(scoped.session))
                                .header("Idempotency-Key", "gateway-scoped-denied")
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("ACCESS_DENIED"));
        mvc.perform(get(base).session(scoped.session)).andExpect(status().isForbidden());
        assertThat(
                        jdbc.sql("SELECT count(*) FROM laslog.gateway_service_principals")
                                .query(Long.class)
                                .single())
                .isZero();
    }

    @Test
    void gatewayScopeHttpUsesExactVersionAndNeverReissuesCredential() throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        recent(admin);
        UUID one = server(admin), two = server(admin);
        String base = "/api/v1/admin/gateways";
        var issued =
                mvc.perform(
                                post(base)
                                        .session(admin.session)
                                        .header("Origin", "https://log.example")
                                        .header("X-CSRF-TOKEN", proof(admin.session))
                                        .header("Idempotency-Key", "gateway-scope-create")
                                        .contentType("application/json")
                                        .content(gatewayBody(one)))
                        .andExpect(status().isOk())
                        .andReturn();
        var data = json.readTree(issued.getResponse().getContentAsString()).get("data");
        String id = data.get("gatewayId").stringValue(),
                secret = data.get("credential").stringValue(),
                body =
                        "{\"serverIds\":[\""
                                + two
                                + "\"],\"reason\":\"move scope\",\"confirmed\":true}";
        mvc.perform(
                        put(base + "/" + id + "/servers")
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .header("Idempotency-Key", "gateway-scope-no-version")
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isPreconditionRequired());
        mvc.perform(
                        put(base + "/" + id + "/servers")
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .header("If-Match", "\"v0\"")
                                .header("Idempotency-Key", "gateway-http-scope")
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.revision").value("1"))
                .andExpect(jsonPath("$.data.credential").doesNotExist());
        mvc.perform(
                        get("/api/v1/gateway/service")
                                .secure(true)
                                .header("Authorization", "Bearer " + secret))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.serverIds[0]").value(two.toString()));
        mvc.perform(
                        put(base + "/" + id + "/servers")
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .header("If-Match", "\"v0\"")
                                .header("Idempotency-Key", "gateway-scope-stale")
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isPreconditionFailed());
    }

    @Test
    void minecraftConfirmationHttpUsesCurrentBrowserOwnerAndDoesNotConsumeOnOpenOrInspect()
            throws Exception {
        var human = login();
        fixtureMember(human);
        var game = minecraftConnection("HttpBind");
        String token = game.token();
        String inspected = "{\"token\":\"" + token + "\"}";
        mvc.perform(
                        post("/api/v1/minecraft/challenges/inspect")
                                .session(human.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(human.session))
                                .contentType("application/json")
                                .content(inspected))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.exactName").value("HttpBind"))
                .andExpect(jsonPath("$.data.mode").value("OFFLINE"))
                .andExpect(header().string("Cache-Control", "no-store"));
        assertThat(
                        jdbc.sql("SELECT count(*) FROM laslog.minecraft_identity_links")
                                .query(Long.class)
                                .single())
                .isZero();
        mvc.perform(
                        post("/api/v1/minecraft/challenges/confirm")
                                .session(human.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(human.session))
                                .contentType("application/json")
                                .content("{\"token\":\"" + token + "\",\"confirmed\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.connectionState").value("IDENTITY_CONFIRMED"))
                .andExpect(jsonPath("$.data.bindingStatus").value("CREATED"));
        mvc.perform(
                        get("/api/v1/gateway/connections/" + game.connection())
                                .secure(true)
                                .header("Authorization", "Bearer " + game.credential())
                                .header("X-Operation-Id", UUID.randomUUID().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.state").value("IDENTITY_CONFIRMED"))
                .andExpect(jsonPath("$.data.offlineSessionReady").value(true));
        assertThat(
                        jdbc.sql("SELECT count(*) FROM laslog.whitelist_entitlements")
                                .query(Long.class)
                                .single())
                .isZero();
    }

    @Test
    void minecraftBrowserHttpRejectsOriginProofUnenteredForgedClaimsAndDifferentOwner()
            throws Exception {
        var human = login();
        fixtureMember(human);
        var game = minecraftConnection("HttpPrivacy");
        String token = game.token(), body = "{\"token\":\"" + token + "\",\"confirmed\":true}";
        mvc.perform(
                        post("/api/v1/minecraft/challenges/confirm")
                                .session(human.session)
                                .header("Origin", "https://log.example")
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isForbidden());
        mvc.perform(
                        post("/api/v1/minecraft/challenges/confirm")
                                .session(human.session)
                                .header("Origin", "https://evil.example")
                                .header("X-CSRF-TOKEN", proof(human.session))
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isForbidden());
        for (String invalid :
                List.of(
                        body.replace("true", "\"true\""),
                        body.replace(
                                "\"confirmed\":true",
                                "\"confirmed\":true,\"principalId\":\"forged\""),
                        body + " {}",
                        body.replace(
                                "\"confirmed\":true", "\"confirmed\":false,\"confirmed\":true")))
            mvc.perform(
                            post("/api/v1/minecraft/challenges/confirm")
                                    .session(human.session)
                                    .header("Origin", "https://log.example")
                                    .header("X-CSRF-TOKEN", proof(human.session))
                                    .contentType("application/json")
                                    .content(invalid))
                    .andExpect(status().isBadRequest());
        var prospect = login();
        mvc.perform(
                        post("/api/v1/minecraft/challenges/inspect")
                                .session(prospect.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(prospect.session))
                                .contentType("application/json")
                                .content("{\"token\":\"" + token + "\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("ONBOARDING_REQUIRED"));
        minecraftBrowser.confirm(actor(human), token, true, "direct");
        var next = minecraftConnection("HttpPrivacy");
        var other = login();
        fixtureMember(other);
        var refused =
                mvc.perform(
                                post("/api/v1/minecraft/challenges/confirm")
                                        .session(other.session)
                                        .header("Origin", "https://log.example")
                                        .header("X-CSRF-TOKEN", proof(other.session))
                                        .contentType("application/json")
                                        .content(
                                                "{\"token\":\""
                                                        + next.token()
                                                        + "\",\"confirmed\":true}"))
                        .andExpect(status().isConflict())
                        .andExpect(jsonPath("$.error.code").value("IDENTITY_UNAVAILABLE"))
                        .andReturn();
        assertThat(refused.getResponse().getContentAsString())
                .doesNotContain(human.auth.getName(), token);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {true, false})
    void endingHttpReportsPendingUntilOwningExecutionReceiptWithoutChangingStableDetail(boolean own)
            throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        recent(admin);
        UUID server = server(admin);
        var member = login();
        UUID principal = fixtureMember(member);
        var other = login();
        fixtureMember(other);
        var source =
                entitlementGovernance.grant(
                        actor(admin),
                        server,
                        principal,
                        null,
                        "reason",
                        true,
                        "\"v0\"",
                        "execution-http-source",
                        "grant");
        var game = minecraftConnection("ExecHttp");
        minecraftBrowser.confirm(actor(member), game.token(), true, "confirm");
        var proof = gatewayIdentities.authenticate(game.credential());
        gatewayMapper.addScope(proof.gatewayId(), server);
        assertThat(
                        gatewayAdmission
                                .evaluate(
                                        proof,
                                        game.connection(),
                                        new org.las.log.gateway.admission.GatewayAdmissionService
                                                .Request(UUID.randomUUID(), 1, server))
                                .decision())
                .isEqualTo("ALLOW");
        String base = "/api/v1/servers/" + server + "/entitlements/" + source.entitlementId();
        var owner = own ? member : admin;
        mvc.perform(
                        post(base + (own ? "/surrender" : "/remove"))
                                .session(owner.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(owner.session))
                                .header("If-Match", "\"v0\"")
                                .contentType("application/json")
                                .content(
                                        own
                                                ? "{\"confirmed\":true}"
                                                : "{\"reason\":\"correction\",\"confirmed\":true}"))
                .andExpect(status().isAccepted())
                .andExpect(header().string("X-Game-Execution", "ENFORCEMENT_PENDING"))
                .andExpect(
                        jsonPath("$.data.state")
                                .value(own ? "VOLUNTARY_SURRENDER" : "ADMINISTRATIVE_REMOVAL"));
        String route = base + "/execution" + (own ? "/me" : "");
        mvc.perform(get(route).session(owner.session))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist("ETag"))
                .andExpect(jsonPath("$.data.state").value("ENFORCEMENT_PENDING"));
        mvc.perform(get(base + "/execution/me").session(other.session))
                .andExpect(status().isNotFound());
        var before =
                mvc.perform(get(base + "/me").session(member.session))
                        .andExpect(header().string("ETag", "\"v1\""))
                        .andReturn()
                        .getResponse();
        var command =
                execution
                        .poll(proof, 0, 10, new java.util.concurrent.atomic.AtomicBoolean())
                        .commands()
                        .getFirst();
        execution.acknowledge(
                proof,
                command.commandId(),
                new org.las.log.gateway.execution.GatewayExecutionService.Ack(
                        game.connection(),
                        command.nativeHandle(),
                        command.executionVersion(),
                        "FENCED",
                        null,
                        null,
                        true));
        mvc.perform(get(route).session(owner.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.state").value("APPLIED"));
        var after =
                mvc.perform(get(base + "/me").session(member.session))
                        .andExpect(header().string("ETag", "\"v1\""))
                        .andReturn()
                        .getResponse();
        assertThat(after.getContentAsString()).isEqualTo(before.getContentAsString());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(
            strings = {"BAN", "ARCHIVE", "DEMOTE", "SUSPEND", "VISITOR", "SCOPES", "LINK", "SSO"})
    void gameReductionSourcesReportPendingAndGuardStatusUntilPhysicalAcknowledgment(
            String reduction) throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        recent(admin);
        UUID server = server(admin);
        var member = login();
        UUID principal = fixtureMember(member);
        var outsider = login();
        fixtureMember(outsider);
        UUID assignment = null;
        if (reduction.equals("VISITOR")) {
            jdbc.sql("UPDATE laslog.platform_profiles SET member=false WHERE principal_id=:id")
                    .param("id", principal)
                    .update();
            assignment = qualify(admin, principal, server).id();
        }
        var source =
                entitlementGovernance.grant(
                        actor(admin),
                        server,
                        principal,
                        null,
                        "source",
                        true,
                        "\"v0\"",
                        "all-source-http",
                        "grant");
        var game = minecraftConnection("AllSources");
        minecraftBrowser.confirm(actor(member), game.token(), true, "confirm");
        var gateway = gatewayIdentities.authenticate(game.credential());
        gatewayMapper.addScope(gateway.gatewayId(), server);
        assertThat(
                        gatewayAdmission
                                .evaluate(
                                        gateway,
                                        game.connection(),
                                        new org.las.log.gateway.admission.GatewayAdmissionService
                                                .Request(UUID.randomUUID(), 1, server))
                                .decision())
                .isEqualTo("ALLOW");
        String route;
        String origin = "https://log.example", csrf = proof(admin.session);
        switch (reduction) {
            case "BAN" -> {
                var response =
                        mvc.perform(
                                        post("/api/v1/servers/" + server + "/bans")
                                                .session(admin.session)
                                                .header("Origin", origin)
                                                .header("X-CSRF-TOKEN", csrf)
                                                .header("If-Match", "\"v1\"")
                                                .header("Idempotency-Key", "all-source-ban")
                                                .contentType("application/json")
                                                .content(
                                                        "{\"principalId\":\""
                                                                + principal
                                                                + "\",\"reason\":\"ban\",\"expiresAt\":null,\"confirmed\":true}"))
                                .andExpect(status().isAccepted())
                                .andExpect(
                                        header().string("X-Game-Execution", "ENFORCEMENT_PENDING"))
                                .andReturn();
                String id =
                        json.readTree(response.getResponse().getContentAsString())
                                .get("data")
                                .get("id")
                                .stringValue();
                route = "/api/v1/servers/" + server + "/bans/" + id + "/execution";
                mvc.perform(get(route + "/me").session(member.session)).andExpect(status().isOk());
                mvc.perform(get(route + "/me").session(outsider.session))
                        .andExpect(status().isNotFound());
            }
            case "ARCHIVE" -> {
                mvc.perform(
                                post("/api/v1/servers/" + server + "/archive")
                                        .session(admin.session)
                                        .header("Origin", origin)
                                        .header("X-CSRF-TOKEN", csrf)
                                        .header("If-Match", "\"v1\"")
                                        .contentType("application/json")
                                        .content("{\"reason\":\"archive\",\"confirmed\":true}"))
                        .andExpect(status().isAccepted())
                        .andExpect(header().string("X-Game-Execution", "ENFORCEMENT_PENDING"));
                route = "/api/v1/servers/" + server + "/execution";
            }
            case "DEMOTE", "SUSPEND" -> {
                var impact = governance.accessImpact(actor(admin), principal, reduction);
                mvc.perform(
                                post("/api/v1/admin/platform-access/" + principal)
                                        .session(admin.session)
                                        .header("Origin", origin)
                                        .header("X-CSRF-TOKEN", csrf)
                                        .contentType("application/json")
                                        .content(accessBody(impact)))
                        .andExpect(status().isAccepted())
                        .andExpect(header().string("X-Game-Execution", "ENFORCEMENT_PENDING"));
                route = "/api/v1/admin/platform-access/" + principal + "/execution";
            }
            case "VISITOR" -> {
                var revision = visitorAssignments.target(actor(admin), principal).revision();
                mvc.perform(
                                post("/api/v1/admin/visitor-assignments/" + assignment + "/revoke")
                                        .session(admin.session)
                                        .header("Origin", origin)
                                        .header("X-CSRF-TOKEN", csrf)
                                        .contentType("application/json")
                                        .content(
                                                "{\"reason\":\"end\",\"confirmed\":true,\"expectedRevision\":\""
                                                        + revision
                                                        + "\"}"))
                        .andExpect(status().isAccepted())
                        .andExpect(header().string("X-Game-Execution", "ENFORCEMENT_PENDING"));
                route = "/api/v1/admin/visitor-assignments/" + assignment + "/execution";
                mvc.perform(
                                get("/api/v1/me/visitor-assignments/" + assignment + "/execution")
                                        .session(member.session))
                        .andExpect(status().isOk());
            }
            case "SCOPES" -> {
                UUID keep = server(admin);
                gatewayMapper.addScope(gateway.gatewayId(), keep);
                mvc.perform(
                                put("/api/v1/admin/gateways/" + gateway.gatewayId() + "/servers")
                                        .session(admin.session)
                                        .header("Origin", origin)
                                        .header("X-CSRF-TOKEN", csrf)
                                        .header("If-Match", "\"v0\"")
                                        .header("Idempotency-Key", "all-source-scope")
                                        .contentType("application/json")
                                        .content(
                                                "{\"serverIds\":[\""
                                                        + keep
                                                        + "\"],\"reason\":\"remove scope\",\"confirmed\":true}"))
                        .andExpect(status().isAccepted())
                        .andExpect(header().string("X-Game-Execution", "ENFORCEMENT_PENDING"));
                gateway = gatewayIdentities.authenticate(game.credential());
                route = "/api/v1/admin/gateways/" + gateway.gatewayId() + "/execution";
            }
            case "LINK" -> {
                jdbc.sql(
                                "UPDATE laslog.minecraft_identity_links SET state='RELEASED',ended_at=clock_timestamp() WHERE principal_id=:id AND state='ACTIVE'")
                        .param("id", principal)
                        .update();
                route = "/api/v1/admin/platform-access/" + principal + "/execution";
            }
            case "SSO" -> {
                var p = mapper.findPrincipal(actor(member).issuer(), actor(member).subject());
                jdbc.sql(
                                "SELECT laslog.invalidate_minecraft_principal(:issuer,:subject,clock_timestamp(),false)")
                        .param("issuer", p.issuer())
                        .param("subject", p.subject())
                        .query(Object.class)
                        .single();
                route = "/api/v1/admin/platform-access/" + principal + "/execution";
            }
            default -> throw new AssertionError();
        }
        mvc.perform(get(route).session(admin.session))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(header().doesNotExist("ETag"))
                .andExpect(jsonPath("$.data.state").value("ENFORCEMENT_PENDING"));
        mvc.perform(get(route).session(outsider.session)).andExpect(status().is4xxClientError());
        var commands =
                execution
                        .poll(gateway, 0, 10, new java.util.concurrent.atomic.AtomicBoolean())
                        .commands();
        assertThat(commands).isNotEmpty();
        var handle = gameMapper.connection(game.connection()).handle();
        jdbc.sql(
                        "INSERT INTO laslog.gateway_native_observations(observation_id,gateway_id,native_handle,sequence,kind,outcome,received_at) VALUES(:id,:gateway,:handle,2,'CLOSED','OFFLINE_ESTABLISHED',clock_timestamp())")
                .param("id", UUID.randomUUID())
                .param("gateway", gateway.gatewayId())
                .param("handle", handle)
                .update();
        mvc.perform(get(route).session(admin.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.state").value("APPLIED"));
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM laslog.gateway_execution_subjects WHERE principal_id=:p")
                                .param("p", principal)
                                .query(Long.class)
                                .single())
                .isOne();
    }

    @Test
    void revokedGatewayKeepsExecutionPendingEvenThoughItsOldCredentialCannotCollectCommands()
            throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        recent(admin);
        UUID server = server(admin);
        var member = login();
        UUID principal = fixtureMember(member);
        entitlementGovernance.grant(
                actor(admin),
                server,
                principal,
                null,
                "source",
                true,
                "\"v0\"",
                "revoked-gateway-source",
                "grant");
        var game = minecraftConnection("RevokeGateway");
        minecraftBrowser.confirm(actor(member), game.token(), true, "confirm");
        var gateway = gatewayIdentities.authenticate(game.credential());
        gatewayMapper.addScope(gateway.gatewayId(), server);
        gatewayAdmission.evaluate(
                gateway,
                game.connection(),
                new org.las.log.gateway.admission.GatewayAdmissionService.Request(
                        UUID.randomUUID(), 1, server));
        mvc.perform(
                        post("/api/v1/admin/gateways/" + gateway.gatewayId() + "/revoke")
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .header("If-Match", "\"v0\"")
                                .header("Idempotency-Key", "revoke-active-gateway")
                                .contentType("application/json")
                                .content("{\"reason\":\"retire gateway\",\"confirmed\":true}"))
                .andExpect(status().isAccepted())
                .andExpect(header().string("X-Game-Execution", "ENFORCEMENT_PENDING"));
        mvc.perform(
                        get("/api/v1/gateway/execution-commands?waitMillis=0&limit=10")
                                .secure(true)
                                .header("Authorization", "Bearer " + game.credential()))
                .andExpect(status().isUnauthorized());
        mvc.perform(
                        get("/api/v1/admin/gateways/" + gateway.gatewayId() + "/execution")
                                .session(admin.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.state").value("ENFORCEMENT_PENDING"));
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM laslog.gateway_execution_commands WHERE state='APPLIED'")
                                .query(Long.class)
                                .single())
                .isZero();
    }

    private record MinecraftFixture(UUID connection, String token, String credential) {}

    @Test
    void emptyGatewayDiscoversEndpointsAndAdminBindingDerivesScopeWithPasswordVersionOriginGuards()
            throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        recent(admin);
        UUID target = server(admin);
        var created =
                mvc.perform(
                                post("/api/v1/admin/gateways")
                                        .session(admin.session)
                                        .header("Origin", "https://log.example")
                                        .header("X-CSRF-TOKEN", proof(admin.session))
                                        .header("Idempotency-Key", "empty-discovery-gateway")
                                        .contentType("application/json")
                                        .content(
                                                "{\"name\":\"Auto proxy\",\"reason\":\"register\",\"confirmed\":true}"))
                        .andExpect(status().isOk())
                        .andReturn();
        var data = json.readTree(created.getResponse().getContentAsString()).get("data");
        String gateway = data.get("gatewayId").stringValue(),
                token = data.get("credential").stringValue();
        assertThat(gatewayMapper.scopes(UUID.fromString(gateway))).isEmpty();
        mvc.perform(
                        put("/api/v1/gateway/endpoints")
                                .secure(true)
                                .header("Authorization", "Bearer " + token)
                                .contentType("application/json")
                                .content(
                                        "{\"expectedRevision\":\"0\",\"endpoints\":[{\"serverName\":\"game\",\"address\":\"127.0.0.1\",\"port\":25566},{\"serverName\":\"unbound\",\"address\":\"127.0.0.2\",\"port\":25567}]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.endpoints[0].serverId").doesNotExist());
        String path = "/api/v1/admin/gateways/" + gateway + "/endpoints/game/binding",
                body =
                        "{\"serverId\":\""
                                + target
                                + "\",\"reason\":\"bind game\",\"confirmed\":true}";
        mvc.perform(
                        put(path)
                                .session(admin.session)
                                .header("Origin", "https://evil.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .header("If-Match", "\"v0\"")
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isForbidden());
        var member = login();
        fixtureMember(member);
        recent(member);
        mvc.perform(
                        put(path)
                                .session(member.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(member.session))
                                .header("If-Match", "\"v0\"")
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isForbidden());
        mvc.perform(
                        put(path)
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .header("If-Match", "\"v0\"")
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.serverId").value(target.toString()));
        assertThat(gatewayMapper.scopes(UUID.fromString(gateway))).containsExactly(target);
        String reverse = "/api/v1/admin/servers/" + target + "/gateway-bindings";
        UUID otherTarget = server(admin);
        var visible =
                mvc.perform(get(reverse).session(admin.session))
                        .andExpect(status().isOk())
                        .andExpect(header().string("Cache-Control", "no-store"))
                        .andReturn();
        assertThat(json.readTree(visible.getResponse().getContentAsString()).get("data"))
                .isEqualTo(
                        json.readTree(
                                """
                        {"serverId":"%s","hasMore":false,"items":[
                          {"gatewayId":"%s","gatewayName":"Auto proxy","endpointName":"game","present":true,"revision":"1"}
                        ]}
                        """
                                        .formatted(target, gateway)));
        mvc.perform(
                        get("/api/v1/admin/servers/" + otherTarget + "/gateway-bindings")
                                .session(admin.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items").isEmpty());
        mvc.perform(
                        get("/api/v1/admin/servers/" + UUID.randomUUID() + "/gateway-bindings")
                                .session(admin.session))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.data").doesNotExist());
        mvc.perform(get(reverse).param("endpoint", "game").session(admin.session))
                .andExpect(status().isBadRequest());
        UUID scopedPrincipal =
                mapper.findPrincipal(actor(member).issuer(), actor(member).subject()).id();
        servers.assign(
                actor(admin),
                target,
                scopedPrincipal,
                null,
                "scope",
                true,
                "\"v0\"",
                "assign-binding-reader");
        mvc.perform(get("/api/v1/servers/" + target).session(member.session))
                .andExpect(status().isOk());
        var visitor = login();
        UUID visitorId = fixtureMember(visitor);
        jdbc.sql("UPDATE laslog.platform_profiles SET member=false WHERE principal_id=:id")
                .param("id", visitorId)
                .update();
        qualify(admin, visitorId, target);
        for (Login denied : List.of(member, visitor)) {
            mvc.perform(get(reverse).session(denied.session))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.data").doesNotExist());
        }
        var successor = login();
        fixtureAdmin(successor);
        mvc.perform(get(reverse).session(successor.session)).andExpect(status().isOk());
        recent(successor);
        UUID former = mapper.findPrincipal(actor(admin).issuer(), actor(admin).subject()).id();
        var authority =
                mvc.perform(
                                get("/api/v1/admin/administrators/targets/" + former)
                                        .session(successor.session))
                        .andExpect(status().isOk())
                        .andReturn();
        String revision =
                json.readTree(authority.getResponse().getContentAsString())
                        .path("data")
                        .path("revision")
                        .stringValue();
        mvc.perform(
                        post("/api/v1/admin/administrators/" + former + "/assignment")
                                .session(successor.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(successor.session))
                                .contentType("application/json")
                                .content(
                                        """
                                {"active":false,"reason":"withdraw fixture role","confirmed":true,"expectedRevision":"%s"}
                                """
                                                .formatted(revision)))
                .andExpect(status().isOk());
        mvc.perform(get(reverse).session(admin.session))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.data").doesNotExist());
        admin = successor;
        mvc.perform(
                        put(path)
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .header("If-Match", "\"v0\"")
                                .contentType("application/json")
                                .content(body))
                .andExpect(status().isPreconditionFailed());
        mvc.perform(
                        put(path)
                                .session(admin.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(admin.session))
                                .header("If-Match", "\"v1\"")
                                .contentType("application/json")
                                .content(
                                        "{\"serverId\":null,\"reason\":\"unbind\",\"confirmed\":true}"))
                .andExpect(status().isOk());
        assertThat(gatewayMapper.scopes(UUID.fromString(gateway))).isEmpty();
        mvc.perform(get(reverse).session(admin.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items").isEmpty());
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM laslog.gateway_endpoint_binding_changes WHERE gateway_id=:g")
                                .param("g", UUID.fromString(gateway))
                                .query(Long.class)
                                .single())
                .isEqualTo(2);
    }

    private MinecraftFixture minecraftConnection(String name) {
        Instant time = Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
        UUID gateway = UUID.randomUUID(),
                handle = UUID.randomUUID(),
                attempt = org.las.log.api.BusinessIds.at(time),
                connection = org.las.log.api.BusinessIds.at(time);
        var secret = gatewaySecrets.issue(gateway);
        gatewayMapper.insert(
                new org.las.log.gateway.infrastructure.GatewayMapper.Row(
                        gateway,
                        "Minecraft HTTP fixture",
                        "ACTIVE",
                        0,
                        1,
                        secret.keyId(),
                        secret.digest(),
                        time,
                        time,
                        null));
        gameMapper.ensureNative(gateway, handle, time);
        var row =
                new org.las.log.gateway.login.infrastructure.GatewayLoginMapper.Attempt(
                        attempt,
                        gateway,
                        handle,
                        UUID.randomUUID(),
                        "a".repeat(64),
                        name,
                        name.toLowerCase(java.util.Locale.ROOT),
                        764,
                        764,
                        "CLIENT",
                        UUID.randomUUID(),
                        "ROUTING",
                        "UUID_HINT",
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        time,
                        time.plusSeconds(300));
        gameMapper.insertAttempt(row);
        gameMapper.decide(
                new org.las.log.gateway.login.infrastructure.GatewayLoginMapper.Attempt(
                        row.id(),
                        row.gateway(),
                        row.handle(),
                        row.operation(),
                        row.fingerprint(),
                        row.name(),
                        row.nameKey(),
                        row.clientProtocol(),
                        row.effectiveProtocol(),
                        row.source(),
                        row.declared(),
                        "DECIDED",
                        row.method(),
                        "OFFLINE",
                        null,
                        "UUID_PROFILE_MISMATCH",
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        row.issuedAt(),
                        row.expiresAt()));
        gameMapper.established(attempt);
        UUID identity = org.las.log.gateway.login.GatewayLoginService.offline(name);
        gameMapper.insertObservation(
                new org.las.log.gateway.login.infrastructure.GatewayLoginMapper.Observation(
                        org.las.log.api.BusinessIds.at(time),
                        gateway,
                        handle,
                        1,
                        "RESULT",
                        "OFFLINE_ESTABLISHED",
                        "OFFLINE",
                        identity,
                        name,
                        null,
                        time));
        var existing =
                jdbc.sql(
                                "SELECT EXISTS(SELECT 1 FROM laslog.minecraft_identity_links WHERE mode='OFFLINE' AND identity_uuid=:uuid AND state='ACTIVE')")
                        .param("uuid", identity)
                        .query(Boolean.class)
                        .single();
        gameMapper.insertConnection(
                new org.las.log.gateway.login.infrastructure.GatewayLoginMapper.Connection(
                        connection,
                        gateway,
                        handle,
                        attempt,
                        UUID.randomUUID(),
                        "b".repeat(64),
                        "OFFLINE",
                        identity,
                        name,
                        existing ? "CONFIRM_OFFLINE_CONNECTION" : "BIND_IDENTITY",
                        "AWAITING_CONFIRMATION",
                        1,
                        time,
                        time.plusSeconds(600),
                        null));
        gameMapper.registered(attempt);
        var offer =
                minecraftBindings.issue(
                        gatewayIdentities.authenticate(secret.token()),
                        connection,
                        new org.las.log.gateway.binding.BindingProtocol.IssueRequest(
                                UUID.randomUUID(), null));
        return new MinecraftFixture(
                connection, offer.confirmationUrl().split("#token=", 2)[1], secret.token());
    }

    @Test
    void
            multipleEndpointsKeepDerivedScopeUntilLastBindingEndsAndRebindingNeverMovesWhitelistHistory()
                    throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        recent(admin);
        UUID target = server(admin), other = server(admin);
        var issued =
                gateways.create(
                        actor(admin),
                        "Endpoint proxy",
                        List.of(),
                        "register",
                        true,
                        "multi-endpoint-gateway",
                        "create");
        var proof = gatewayIdentities.authenticate(issued.credential());
        endpointInventory.synchronize(
                proof,
                "0",
                List.of(
                        new org.las.log.gateway.GatewayEndpointService.Discovered(
                                "a", "127.0.0.1", 25566),
                        new org.las.log.gateway.GatewayEndpointService.Discovered(
                                "b", "127.0.0.1", 25567)));
        endpointManagement.bind(
                actor(admin), issued.gatewayId(), "a", target, "\"v0\"", true, "bind a", "bind");
        endpointManagement.bind(
                actor(admin), issued.gatewayId(), "b", target, "\"v0\"", true, "bind b", "bind");
        assertThat(gatewayMapper.scopes(issued.gatewayId())).containsExactly(target);
        endpointManagement.bind(
                actor(admin), issued.gatewayId(), "a", other, "\"v1\"", true, "move a", "bind");
        assertThat(gatewayMapper.scopes(issued.gatewayId()))
                .containsExactlyInAnyOrder(target, other);
        endpointManagement.bind(
                actor(admin), issued.gatewayId(), "b", null, "\"v1\"", true, "remove b", "bind");
        assertThat(gatewayMapper.scopes(issued.gatewayId())).containsExactly(other);
        assertThat(
                        jdbc.sql("SELECT count(*) FROM laslog.whitelist_entitlements")
                                .query(Long.class)
                                .single())
                .isZero();
        var fresh = gatewayIdentities.authenticate(issued.credential());
        var inventory = endpointInventory.read(fresh);
        endpointInventory.synchronize(fresh, inventory.revision(), List.of());
        assertThat(endpointManagement.list(actor(admin), issued.gatewayId()).endpoints())
                .allMatch(row -> !row.present());
        assertThat(gatewayMapper.scopes(issued.gatewayId())).containsExactly(other);
        assertThatThrownBy(
                        () ->
                                gateways.scopes(
                                        actor(admin),
                                        issued.gatewayId(),
                                        List.of(target),
                                        "bypass",
                                        true,
                                        "\"v4\"",
                                        "endpoint-scope-bypass",
                                        "test"))
                .isInstanceOf(org.las.log.api.ApiException.class);
    }

    @Test
    void skippedEndpointHistoryWriteRollsBackBindingScopeAndAudit() throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        recent(admin);
        UUID target = server(admin);
        var issued =
                gateways.create(
                        actor(admin),
                        "Rollback proxy",
                        List.of(),
                        "register",
                        true,
                        "rollback-endpoint-gateway",
                        "create");
        endpointInventory.synchronize(
                gatewayIdentities.authenticate(issued.credential()),
                "0",
                List.of(
                        new org.las.log.gateway.GatewayEndpointService.Discovered(
                                "game", "127.0.0.1", 25566)));
        jdbc.sql(
                        "CREATE FUNCTION laslog.fixture_skip_binding() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RETURN NULL;END $$")
                .update();
        jdbc.sql(
                        "CREATE TRIGGER fixture_skip_binding BEFORE INSERT ON laslog.gateway_endpoint_binding_changes FOR EACH ROW EXECUTE FUNCTION laslog.fixture_skip_binding()")
                .update();
        try {
            assertThatThrownBy(
                            () ->
                                    endpointManagement.bind(
                                            actor(admin),
                                            issued.gatewayId(),
                                            "game",
                                            target,
                                            "\"v0\"",
                                            true,
                                            "bind",
                                            "test"))
                    .isInstanceOf(org.las.log.api.ApiException.class);
        } finally {
            jdbc.sql("DROP TRIGGER fixture_skip_binding ON laslog.gateway_endpoint_binding_changes")
                    .update();
            jdbc.sql("DROP FUNCTION laslog.fixture_skip_binding()").update();
        }
        var row = endpointManagement.list(actor(admin), issued.gatewayId()).endpoints().getFirst();
        assertThat(row.serverId()).isNull();
        assertThat(row.revision()).isEqualTo("0");
        assertThat(gatewayMapper.scopes(issued.gatewayId())).isEmpty();
        assertThat(gatewayMapper.get(issued.gatewayId()).revision()).isZero();
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM laslog.platform_audit_events WHERE target_id=:id AND action='GATEWAY_ENDPOINT_BOUND'")
                                .param("id", issued.gatewayId())
                                .query(Long.class)
                                .single())
                .isZero();
    }

    @Test
    void ownSecurityHttpValidatesCurrentAuthorityStrictQueriesAndUnknownCustodyAsUnavailable()
            throws Exception {
        var login = login();
        fixtureMember(login);
        mvc.perform(get("/api/v1/me/browser-sessions").session(login.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.requestId").isString())
                .andExpect(jsonPath("$.data.currentSession.current").value(true))
                .andExpect(jsonPath("$.data.currentSession.loginId").doesNotExist());
        mvc.perform(get("/api/v1/me/browser-sessions?limit=-1").session(login.session))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"));
        mvc.perform(get("/api/v1/me/browser-sessions?limit=1&limit=2").session(login.session))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/me/browser-sessions?unknown=true").session(login.session))
                .andExpect(status().isBadRequest());
        jdbc.sql("ALTER TABLE laslog.local_login_sessions RENAME TO fixture_unavailable_sessions")
                .update();
        try {
            mvc.perform(get("/api/v1/me/browser-sessions").session(login.session))
                    .andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.error.code").value("AUTHENTICATION_STATE_UNAVAILABLE"));
        } finally {
            jdbc.sql(
                            "ALTER TABLE laslog.fixture_unavailable_sessions RENAME TO local_login_sessions")
                    .update();
        }
    }

    private String gatewayBody(UUID server) {
        return "{\"name\":\"Proxy\",\"serverIds\":[\""
                + server
                + "\"],\"reason\":\"new gateway\",\"confirmed\":true}";
    }

    private String directBody(UUID principal) {
        return "{\"principalId\":\""
                + principal
                + "\",\"expiresAt\":null,\"reason\":\"reason\",\"confirmed\":true}";
    }

    private UUID submitted(Login member, UUID server) {
        UUID rules =
                jdbc.sql("SELECT current_rules_id FROM laslog.managed_servers WHERE server_id=:id")
                        .param("id", server)
                        .query(UUID.class)
                        .single();
        return applications
                .submit(
                        actor(member),
                        server,
                        "reason",
                        rules,
                        "1",
                        true,
                        "\"v2\"",
                        UUID.randomUUID().toString(),
                        "fixture-submit")
                .applicationId();
    }

    private String reviewBody(String decision, String note) {
        return "{\"decision\":\""
                + decision
                + "\",\"note\":"
                + (note == null ? "null" : "\"" + note + "\"")
                + ",\"expiresAt\":null,\"confirmed\":true}";
    }

    private UUID applicationServer(Login admin, Login member) {
        UUID id = server(admin);
        servers.rules(actor(admin), id, "Rules", true, "\"v0\"", "publish");
        servers.intake(actor(admin), id, "OPEN", "ready", true, "\"v1\"", "open");
        var current = ruleAcceptances.own(actor(member), id);
        ruleAcceptances.accept(
                actor(member),
                id,
                current.rulesId(),
                current.rulesVersion(),
                true,
                "\"v2\"",
                "accept");
        return id;
    }

    private String applicationBody(UUID id, String statement) {
        UUID rules =
                jdbc.sql("SELECT current_rules_id FROM laslog.managed_servers WHERE server_id=:id")
                        .param("id", id)
                        .query(UUID.class)
                        .single();
        return "{\"statement\":\""
                + statement
                + "\",\"rulesId\":\""
                + rules
                + "\",\"rulesVersion\":\"1\",\"confirmed\":true}";
    }

    private UUID server(Login admin) {
        return servers.create(
                        actor(admin),
                        "Managed",
                        null,
                        true,
                        UUID.randomUUID().toString(),
                        "fixture-create")
                .serverId();
    }

    private EntryActor actor(Login login) {
        return new EntryActor(
                "https://auth.example",
                UUID.fromString(login.auth.getName()),
                clients.currentLogin(login.auth, login.request));
    }

    private void recent(Login login) {
        var handle = clients.currentLogin(login.auth, login.request);
        var attempt = passwords.begin(handle, "/workspace");
        String state = UUID.randomUUID().toString();
        passwords.bind(handle, attempt.id(), state);
        passwords.complete(
                handle,
                attempt.id(),
                state,
                "https://auth.example",
                UUID.fromString(login.auth.getName()),
                handle.independent().sid(),
                Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS));
    }

    @Test
    void workPageMatchesEachCoverWithoutDroppingUncoveredWorks() throws Exception {
        var admin = login();
        var owner = fixtureMember(admin);
        var project = UUID.randomUUID();
        jdbc.sql(
                        "INSERT INTO laslog.projects(project_id,name,created_at,updated_at) VALUES(:p,'Team',now(),now())")
                .param("p", project)
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.project_memberships(membership_id,project_id,principal_id,joined_at) VALUES(gen_random_uuid(),:p,:u,now())")
                .param("p", project)
                .param("u", owner)
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.project_owners(project_id,principal_id,established_at) VALUES(:p,:u,now())")
                .param("p", project)
                .param("u", owner)
                .update();
        jdbc.sql(
                        """
            INSERT INTO laslog.works(work_id,owner_type,project_id,created_by_principal_id,title,state,ever_published,created_at,updated_at)
            SELECT gen_random_uuid(),'PROJECT',:p,:u,'work-'||i,'PUBLISHED',true,now()+i*interval '1 second',now()+i*interval '1 second' FROM generate_series(1,20) g(i)
            """)
                .param("p", project)
                .param("u", owner)
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.content_file_store(store_id) VALUES(gen_random_uuid()) ON CONFLICT DO NOTHING")
                .update();
        jdbc.sql(
                        """
            INSERT INTO laslog.work_files(file_id,work_id,uploader_principal_id,store_id,display_name,size,sha256,state,created_at,image_media_type,image_width,image_height)
            SELECT gen_random_uuid(),w.work_id,:u,s.store_id,w.title||'.png',10,repeat('b',64),'ACTIVE',now(),'image/png',10,10
            FROM laslog.works w CROSS JOIN laslog.content_file_store s
            """)
                .param("u", owner)
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.work_file_uses SELECT work_id,file_id,'COVER' FROM laslog.work_files")
                .update();
        jdbc.sql(
                        "DELETE FROM laslog.work_file_uses WHERE work_id=(SELECT work_id FROM laslog.works WHERE title='work-19')")
                .update();
        var expected =
                jdbc.sql(
                                "SELECT f.file_id FROM laslog.work_files f JOIN laslog.works w USING (work_id) WHERE w.title='work-20'")
                        .query(UUID.class)
                        .single();
        var third =
                jdbc.sql(
                                "SELECT f.file_id FROM laslog.work_files f JOIN laslog.works w USING (work_id) WHERE w.title='work-18'")
                        .query(UUID.class)
                        .single();
        mvc.perform(
                        get("/api/v1/works")
                                .session(admin.session)
                                .param("ownerType", "PROJECT")
                                .param("ownerId", project.toString())
                                .param("limit", "3"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(3))
                .andExpect(jsonPath("$.data.items[0].coverFileId").value(expected.toString()))
                .andExpect(jsonPath("$.data.items[1].title").value("work-19"))
                .andExpect(
                        jsonPath("$.data.items[1].coverFileId")
                                .value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.data.items[2].coverFileId").value(third.toString()))
                .andExpect(jsonPath("$.data.nextCursor").isNotEmpty());
    }

    @Test
    void personalActionsFollowTheCurrentTargetAndBindContinuationToTheLoginAndGroup()
            throws Exception {
        var user = login();
        var other = login();
        var path = "/api/v1/me/action-items";
        mvc.perform(get(path).session(user.session)).andExpect(status().isForbidden());
        var me = fixtureMember(user);
        var owner = fixtureMember(other);
        var candidate = fixtureMember(login());
        var p = UUID.randomUUID();
        jdbc.sql(
                        "INSERT INTO laslog.projects(project_id,name,created_at,updated_at) VALUES(:p,'Private project',now(),now())")
                .param("p", p)
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.project_memberships(membership_id,project_id,principal_id,joined_at) VALUES(gen_random_uuid(),:p,:u,now()),(gen_random_uuid(),:p,:candidate,now())")
                .param("p", p)
                .param("u", owner)
                .param("candidate", candidate)
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.project_owners(project_id,principal_id,established_at) VALUES(:p,:u,now())")
                .param("p", p)
                .param("u", owner)
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.project_owner_proposals(proposal_id,project_id,proposer_id,candidate_id,owner_set_version,state,created_at) SELECT gen_random_uuid(),project_id,:owner,:candidate,owner_set_version,'PENDING',now() FROM laslog.projects WHERE project_id=:p")
                .param("p", p)
                .param("owner", owner)
                .param("candidate", candidate)
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.project_member_invitations(invitation_id,project_id,target_id,issuer_id,issued_at,expires_at,state) VALUES(gen_random_uuid(),:p,:me,:u,now(),now()+interval '7 days','PENDING')")
                .param("p", p)
                .param("me", me)
                .param("u", owner)
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.works(work_id,owner_type,owner_principal_id,created_by_principal_id,title,state,ever_published,visibility,created_at,updated_at) SELECT gen_random_uuid(),'PERSONAL',:owner,:owner,'art-'||i,'PUBLISHED',true,'MEMBER_VISIBLE',now(),now() FROM generate_series(1,3) g(i)")
                .param("owner", owner)
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.work_attribution_requests(request_id,work_id,principal_id,type,created_at,expires_at,state,initiator_id) SELECT gen_random_uuid(),work_id,:me,'AUTHOR',now()-age,now()-age+interval '30 days','PENDING',:owner FROM laslog.works CROSS JOIN LATERAL (SELECT CASE WHEN title='art-3' THEN interval '31 days' ELSE interval '0' END AS age) r")
                .param("me", me)
                .param("owner", owner)
                .update();
        final int maxAllActionItemsPrepares = 59;
        var first =
                performWithinSqlBudget(
                                "all personal action groups",
                                maxAllActionItemsPrepares,
                                get(path).session(user.session).param("limit", "1"))
                        .andExpect(status().isOk())
                        .andExpect(header().string("Cache-Control", "no-store"))
                        .andExpect(jsonPath("$.data.groups.length()").value(6))
                        .andExpect(jsonPath("$.data.principalId").value(me.toString()))
                        .andExpect(
                                jsonPath(
                                                "$.data.groups[?(@.kind == 'PROJECT_INVITATION')].items[0].contextId")
                                        .value(org.hamcrest.Matchers.contains(p.toString())))
                        .andExpect(
                                jsonPath("$.data.groups[?(@.kind == 'OWNER_PROPOSAL')].items[*]")
                                        .isEmpty())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        assertThat(first).doesNotContain("Private project", "art-", owner.toString());
        var credit =
                com.jayway.jsonpath.JsonPath.<java.util.List<String>>read(
                                first, "$.data.groups[?(@.kind == 'WORK_CREDIT')].nextCursor")
                        .getFirst();
        var firstId =
                com.jayway.jsonpath.JsonPath.<java.util.List<String>>read(
                                first,
                                "$.data.groups[?(@.kind == 'WORK_CREDIT')].items[0].resourceId")
                        .getFirst();
        mvc.perform(
                        get(path)
                                .session(user.session)
                                .param("kind", "WORK_CREDIT")
                                .param("limit", "1")
                                .param("cursor", credit))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.groups[0].items.length()").value(1))
                .andExpect(
                        jsonPath("$.data.groups[0].items[0].resourceId")
                                .value(org.hamcrest.Matchers.not(firstId)))
                .andExpect(jsonPath("$.data.groups[0].nextCursor").doesNotExist());
        for (var invalid :
                java.util.List.of(
                        get(path)
                                .session(user.session)
                                .param("kind", "OWNER_PROPOSAL")
                                .param("limit", "1")
                                .param("cursor", credit),
                        get(path)
                                .session(other.session)
                                .param("kind", "WORK_CREDIT")
                                .param("limit", "1")
                                .param("cursor", credit),
                        get(path)
                                .session(user.session)
                                .param("kind", "WORK_CREDIT")
                                .param("limit", "2")
                                .param("cursor", credit),
                        get(path).session(user.session).param("cursor", credit),
                        get(path).session(user.session).param("kind", "UNKNOWN"),
                        get(path).session(user.session).param("kind", "WORK_CREDIT", "WORK_CREDIT"),
                        get(path).session(user.session).param("principalId", owner.toString())))
            mvc.perform(invalid)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.data").doesNotExist());
        mvc.perform(get(path).session(other.session))
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath(
                                        "$.data.groups[?(@.kind == 'PROJECT_INVITATION' || @.kind == 'WORK_CREDIT')].items[*]")
                                .isEmpty())
                .andExpect(
                        jsonPath("$.data.groups[?(@.kind == 'OWNER_PROPOSAL')].items[0].title")
                                .value(org.hamcrest.Matchers.contains("Private project")));
        jdbc.sql(
                        "UPDATE laslog.project_member_invitations SET state='DECLINED',ended_at=now() WHERE target_id=:me")
                .param("me", me)
                .update();
        mvc.perform(get(path).session(user.session).param("kind", "PROJECT_INVITATION"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.groups[0].status").value("EMPTY"));
        jdbc.sql("UPDATE laslog.platform_profiles SET suspended=true WHERE principal_id=:me")
                .param("me", me)
                .update();
        mvc.perform(get(path).session(user.session))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.data").doesNotExist());
    }

    @Test
    void personalCreditsKeepOwnerAndPrivateScopeAcrossBothKindsOfContinuation() throws Exception {
        var user = login();
        var me = fixtureMember(user);
        var owner = fixtureMember(login());
        var project = UUID.randomUUID();
        jdbc.sql(
                        "INSERT INTO laslog.projects(project_id,name,created_at,updated_at) VALUES(:project,'Not a public project',now(),now())")
                .param("project", project)
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.works(work_id,owner_type,owner_principal_id,created_by_principal_id,title,state,ever_published,visibility,created_at,updated_at) VALUES(gen_random_uuid(),'PERSONAL',:owner,:owner,'Private title','PUBLISHED',true,'MEMBER_VISIBLE',now(),now())")
                .param("owner", owner)
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.works(work_id,owner_type,project_id,created_by_principal_id,title,state,ever_published,created_at,updated_at) VALUES(gen_random_uuid(),'PROJECT',:project,:owner,'Private project title','PUBLISHED',true,now(),now())")
                .param("project", project)
                .param("owner", owner)
                .update();
        jdbc.sql(
                        """
                INSERT INTO laslog.work_attribution_requests(request_id,work_id,principal_id,type,created_at,expires_at,state,initiator_id,ended_at)
                SELECT gen_random_uuid(),work_id,recipient,type,created,created+interval '30 days',v.state,:owner,CASE WHEN v.state='ACCEPTED' THEN now() END
                FROM laslog.works CROSS JOIN (VALUES (CAST(:me AS uuid),'AUTHOR','PENDING'),(CAST(:me AS uuid),'CONTRIBUTOR','ACCEPTED'),(CAST(:owner AS uuid),'CONTRIBUTOR','ACCEPTED')) v(recipient,type,state)
                CROSS JOIN LATERAL (SELECT now()-CASE WHEN owner_type='PERSONAL' THEN interval '2 days' ELSE interval '1 day' END AS created) d
                """)
                .param("me", me)
                .param("owner", owner)
                .update();
        jdbc.sql(
                        """
                INSERT INTO laslog.work_attributions(attribution_id,work_id,principal_id,type,position,accepted_at,accepted_request_id)
                SELECT gen_random_uuid(),work_id,principal_id,type,CASE WHEN principal_id=:me THEN 0 ELSE 1 END,created_at,request_id
                FROM laslog.work_attribution_requests WHERE state='ACCEPTED'
                """)
                .param("me", me)
                .update();
        for (boolean requests : List.of(true, false)) {
            var path =
                    requests
                            ? "/api/v1/me/work-attribution-requests"
                            : "/api/v1/me/work-attributions";
            var first =
                    mvc.perform(get(path).session(user.session).param("limit", "1"))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.data.items[0].owner.type").value("PERSONAL"))
                            .andExpect(jsonPath("$.data.items[0].owner.id").value(owner.toString()))
                            .andExpect(
                                    jsonPath("$.data.items[0].effectiveState")
                                            .value(requests ? "PENDING" : "CURRENT"))
                            .andReturn()
                            .getResponse()
                            .getContentAsString();
            assertThat(first).doesNotContain("Private title", "Not a public project");
            var cursor = json.readTree(first).get("data").get("nextCursor").stringValue();
            var second =
                    mvc.perform(
                                    get(path)
                                            .session(user.session)
                                            .param("limit", "1")
                                            .param("cursor", cursor))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.data.items[0].owner.type").value("PROJECT"))
                            .andExpect(
                                    jsonPath("$.data.items[0].owner.id").value(project.toString()))
                            .andExpect(
                                    jsonPath("$.data.items[0].type")
                                            .value(requests ? "AUTHOR" : "CONTRIBUTOR"))
                            .andExpect(jsonPath("$.data.nextCursor").doesNotExist())
                            .andReturn()
                            .getResponse()
                            .getContentAsString();
            assertThat(second).doesNotContain("Private project title", "Not a public project");
            if (!requests) {
                var work =
                        json.readTree(second)
                                .get("data")
                                .get("items")
                                .get(0)
                                .get("workId")
                                .stringValue();
                mvc.perform(
                                get(path)
                                        .session(user.session)
                                        .param("workId", work)
                                        .param("type", "CONTRIBUTOR"))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.data.items.length()").value(1))
                        .andExpect(
                                jsonPath("$.data.items[0].attributionId")
                                        .value(
                                                json.readTree(second)
                                                        .get("data")
                                                        .get("items")
                                                        .get(0)
                                                        .get("attributionId")
                                                        .stringValue()));
                mvc.perform(
                                get(path)
                                        .session(user.session)
                                        .param("workId", work)
                                        .param("type", "AUTHOR"))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.data.items").isEmpty());
            }
        }
    }

    @Test
    void pendingDecisionsExcludeOnlyMyCurrentBallots() throws Exception {
        var reader = login();
        var me = fixtureMember(reader);
        var other = fixtureMember(login());
        jdbc.sql(
                        """
            INSERT INTO laslog.polls(poll_id,scope_kind,title,description,state,privacy,selection_mode,max_selections,
                abstention,result_visibility,outcome_type,visitor_admission,visitor_voting,created_at,updated_at)
            SELECT gen_random_uuid(),'PLATFORM','poll-'||i,'ballot','DRAFT','NAMED','SINGLE_CHOICE',1,
                false,'LIVE','DECISION',false,false,now(),now() FROM generate_series(1,3) g(i)
            """)
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.poll_options SELECT poll_id,gen_random_uuid(),title||':'||i,i FROM laslog.polls CROSS JOIN generate_series(1,2) g(i) ORDER BY i DESC")
                .update();
        jdbc.sql("UPDATE laslog.polls SET state='OPEN',ever_opened=true,opened_at=now(),version=1")
                .update();

        new org.springframework.transaction.support.TransactionTemplate(recoveryTransactions)
                .executeWithoutResult(
                        ignored -> {
                            jdbc.sql(
                                            """
            INSERT INTO laslog.poll_ballots(ballot_id,poll_id,principal_id,state,abstention,accepted_at)
            SELECT gen_random_uuid(),poll_id,CASE WHEN title='poll-1' THEN :other ELSE :me END,'CURRENT',false,now() FROM laslog.polls
            """)
                                    .param("other", other)
                                    .param("me", me)
                                    .update();
                            jdbc.sql(
                                            "INSERT INTO laslog.poll_ballot_choices SELECT b.ballot_id,b.poll_id,o.option_id FROM laslog.poll_ballots b JOIN laslog.poll_options o USING (poll_id) WHERE o.label LIKE '%:1'")
                                    .update();
                        });
        jdbc.sql(
                        "UPDATE laslog.poll_ballots SET state='WITHDRAWN',ended_at=now() WHERE poll_id=(SELECT poll_id FROM laslog.polls WHERE title='poll-2')")
                .update();
        mvc.perform(
                        get("/api/v1/me/action-items")
                                .session(reader.session)
                                .param("kind", "POLL_VOTE"))
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath("$.data.groups[0].items[*].title")
                                .value(
                                        org.hamcrest.Matchers.containsInAnyOrder(
                                                "poll-1", "poll-2")))
                .andExpect(jsonPath("$.data.groups[0].items[0].description").doesNotExist());
        String pending = "/api/v1/me/pending-decisions";
        final int maxMemberPendingPrepares = 15;
        performWithinSqlBudget(
                        "member pending decisions",
                        maxMemberPendingPrepares,
                        get(pending).session(reader.session))
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath("$.data.items[*].poll.title")
                                .value(
                                        org.hamcrest.Matchers.containsInAnyOrder(
                                                "poll-1", "poll-2")));

        var visitor = login();
        var readOnly = login();
        UUID guest = fixtureMember(visitor), denied = fixtureMember(readOnly);
        jdbc.sql(
                        "UPDATE laslog.platform_profiles SET member=false WHERE principal_id IN (:guest,:denied)")
                .param("guest", guest)
                .param("denied", denied)
                .update();
        seedPendingVisitorDecisions(guest, denied);
        final int maxMixedVisitorPendingPrepares = 57;
        performWithinSqlBudget(
                        "mixed visitor pending decisions",
                        maxMixedVisitorPendingPrepares,
                        get(pending).session(visitor.session).param("limit", "3"))
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath("$.data.items[*].poll.title")
                                .value(
                                        org.hamcrest.Matchers.contains(
                                                "Visitor poll 1", "Visitor poll 5")))
                .andExpect(jsonPath("$.data.nextCursor").doesNotExist());
        final int maxReadOnlyVisitorPendingPrepares = 49;
        performWithinSqlBudget(
                        "read-only visitor pending decisions",
                        maxReadOnlyVisitorPendingPrepares,
                        get(pending).session(readOnly.session).param("limit", "3"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items").isEmpty())
                .andExpect(jsonPath("$.data.nextCursor").doesNotExist());
    }

    private void seedPendingVisitorDecisions(UUID guest, UUID readOnly) {
        // #2 lacks the poll-read prerequisite, #3 has an expired vote grant, and #4 is hidden.
        // #5 has a withdrawn ballot and #6 a current ballot; only #1 and #5 are actionable.
        UUID project =
                seedSearchProject("Visitor poll scope", null, "ACTIVE", "PROJECT_PRIVATE", 1);
        jdbc.sql("UPDATE laslog.projects SET visitor_admission=true WHERE project_id=:project")
                .param("project", project)
                .update();
        UUID server = UUID.randomUUID();
        jdbc.sql(
                        """
                INSERT INTO laslog.managed_servers(server_id,name,state,created_at,updated_at)
                VALUES(:server,'Visitor poll scope','ACTIVE',now(),now())
                """)
                .param("server", server)
                .update();
        jdbc.sql(
                        """
                INSERT INTO laslog.polls (poll_id,scope_kind,project_id,server_id,title,description,state,
                  privacy,selection_mode,max_selections,abstention,result_visibility,outcome_type,
                  visitor_admission,visitor_voting,created_at,updated_at)
                SELECT ('01000000-0000-4000-8000-' || lpad(n::text,12,'0'))::uuid,
                  CASE WHEN n=2 THEN 'PROJECT' WHEN n>=5 THEN 'SERVER' ELSE 'PLATFORM' END,
                  CASE WHEN n=2 THEN CAST(:project AS uuid) END,
                  CASE WHEN n>=5 THEN CAST(:server AS uuid) END,
                  'Visitor poll '||n,'Fixture detail','DRAFT','NAMED','SINGLE_CHOICE',1,true,'LIVE',
                  'DECISION',n<>4,n<>4,now(),now()
                FROM generate_series(1,6) fixture(n)
                """)
                .param("project", project)
                .param("server", server)
                .update();
        jdbc.sql(
                        """
                INSERT INTO laslog.poll_options(poll_id,option_id,label,position)
                SELECT poll_id,gen_random_uuid(),'Yes',1 FROM laslog.polls
                WHERE state='DRAFT' AND title LIKE 'Visitor poll %'
                """)
                .update();
        jdbc.sql(
                        """
                UPDATE laslog.polls SET state='OPEN',ever_opened=true,opened_at=now(),version=1,
                  deadline=now()+interval '1 day'
                WHERE state='DRAFT' AND title LIKE 'Visitor poll %'
                """)
                .update();
        jdbc.sql(
                        """
                INSERT INTO laslog.visitor_access_assignments
                  (assignment_id,principal_id,capability,scope_type,scope_id,created_at,expires_at,state)
                SELECT gen_random_uuid(),principal,'project.content.read','PROJECT',:project,
                  now(),now()+interval '1 day','ACTIVE'
                FROM (VALUES (CAST(:guest AS uuid)), (CAST(:readOnly AS uuid))) subjects(principal)
                UNION ALL
                SELECT gen_random_uuid(),principal,'poll.read','POLL',poll_id,
                  now(),now()+interval '1 day','ACTIVE'
                FROM laslog.polls CROSS JOIN
                  (VALUES (CAST(:guest AS uuid)), (CAST(:readOnly AS uuid))) subjects(principal)
                WHERE visitor_admission AND project_id IS NULL
                UNION ALL
                SELECT gen_random_uuid(),:guest,'poll.vote','POLL',poll_id,now()-interval '2 days',
                  CASE WHEN title='Visitor poll 3' THEN now()-interval '1 day'
                    ELSE now()+interval '1 day' END,'ACTIVE'
                FROM laslog.polls WHERE visitor_admission
                """)
                .param("guest", guest)
                .param("readOnly", readOnly)
                .param("project", project)
                .update();
        jdbc.sql(
                        """
                INSERT INTO laslog.poll_ballots(ballot_id,poll_id,principal_id,state,abstention,accepted_at)
                SELECT gen_random_uuid(),poll_id,:guest,'CURRENT',true,now()
                FROM laslog.polls WHERE title IN ('Visitor poll 5','Visitor poll 6')
                """)
                .param("guest", guest)
                .update();
        jdbc.sql(
                        """
                UPDATE laslog.poll_ballots SET state='WITHDRAWN',ended_at=now()
                WHERE poll_id=(SELECT poll_id FROM laslog.polls WHERE title='Visitor poll 5')
                """)
                .update();
    }

    @Test
    void acknowledgementAudienceExcludesSuspendedAndCannotBeReadByOrdinaryMembers()
            throws Exception {
        var admin = login();
        fixtureAdmin(admin);
        var reader = login();
        var ordinary = fixtureMember(reader);
        var blocked = fixtureMember(login());
        jdbc.sql("UPDATE laslog.platform_profiles SET suspended=true WHERE principal_id=:id")
                .param("id", blocked)
                .update();
        var announcement = UUID.randomUUID();
        jdbc.sql(
                        "INSERT INTO laslog.announcements(announcement_id,scope_kind,priority,requires_ack,created_at,updated_at) VALUES(:id,'PLATFORM','IMPORTANT',true,now(),now())")
                .param("id", announcement)
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.announcement_revisions(revision_id,announcement_id,ordinal,title,body,published_at) VALUES(gen_random_uuid(),:id,1,'Changes','Please confirm',now())")
                .param("id", announcement)
                .update();
        jdbc.sql(
                        "UPDATE laslog.announcements a SET state='PUBLISHED',ever_published=true,current_revision=r.revision_id FROM laslog.announcement_revisions r WHERE r.announcement_id=a.announcement_id")
                .update();
        mvc.perform(
                        get("/api/v1/me/action-items")
                                .session(reader.session)
                                .param("kind", "ANNOUNCEMENT_ACK"))
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath("$.data.groups[0].items[0].resourceId")
                                .value(announcement.toString()))
                .andExpect(jsonPath("$.data.groups[0].items[0].body").doesNotExist());
        jdbc.sql(
                        "INSERT INTO laslog.announcement_acknowledgements(announcement_id,revision_id,principal_id,acknowledged_at) SELECT announcement_id,revision_id,:id,now() FROM laslog.announcement_revisions")
                .param("id", ordinary)
                .update();
        mvc.perform(
                        get("/api/v1/me/action-items")
                                .session(reader.session)
                                .param("kind", "ANNOUNCEMENT_ACK"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.groups[0].status").value("EMPTY"));
        var path = "/api/v1/announcements/" + announcement + "/acknowledgements";
        mvc.perform(get(path).session(reader.session)).andExpect(status().isNotFound());
        mvc.perform(get(path + "/summary").session(reader.session))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.data").doesNotHaveJsonPath());
        mvc.perform(get("/api/v1/announcements/browse").session(reader.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].confirmation").doesNotExist());
        mvc.perform(get(path + "/summary").session(admin.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.eligible").value(2))
                .andExpect(jsonPath("$.data.confirmed").value(1))
                .andExpect(jsonPath("$.data.pending").value(1));
        mvc.perform(get(path).session(admin.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(2))
                .andExpect(
                        jsonPath("$.data.items[?(@.acknowledged == true)].principalId")
                                .value(org.hamcrest.Matchers.contains(ordinary.toString())))
                .andExpect(
                        jsonPath("$.data.items[*].principalId")
                                .value(
                                        org.hamcrest.Matchers.not(
                                                org.hamcrest.Matchers.hasItem(
                                                        blocked.toString()))));
        var page =
                mvc.perform(get(path).param("limit", "1").session(admin.session))
                        .andExpect(status().isOk())
                        .andReturn();
        String oldCursor =
                json.readTree(page.getResponse().getContentAsString())
                        .get("data")
                        .get("nextCursor")
                        .stringValue();
        var revision = UUID.randomUUID();
        jdbc.sql(
                        "INSERT INTO laslog.announcement_revisions VALUES(:rev,:id,2,'New changes','Read again',now(),NULL,NULL)")
                .param("rev", revision)
                .param("id", announcement)
                .update();
        jdbc.sql(
                        "UPDATE laslog.announcements SET current_revision=:rev,version=version+1 WHERE announcement_id=:id")
                .param("rev", revision)
                .param("id", announcement)
                .update();
        mvc.perform(get(path).param("limit", "1").param("cursor", oldCursor).session(admin.session))
                .andExpect(status().isBadRequest());
        mvc.perform(get(path + "/summary").session(admin.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.revisionId").value(revision.toString()))
                .andExpect(jsonPath("$.data.confirmed").value(0))
                .andExpect(jsonPath("$.data.pending").value(2));
        mvc.perform(get("/api/v1/announcements/manageable").session(admin.session))
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath("$.data.items[0].confirmation.revisionId")
                                .value(revision.toString()))
                .andExpect(jsonPath("$.data.items[0].confirmation.confirmed").value(0))
                .andExpect(jsonPath("$.data.items[0].confirmation.eligible").value(2));
        mvc.perform(get(path + "/self").session(reader.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.acknowledged").value(false));
    }

    @Autowired org.las.log.platform.profile.AvatarBudget avatarBudget;
    @Autowired org.las.log.platform.profile.infrastructure.ProfileMapper avatarProfiles;
    @Autowired org.las.log.platform.profile.ScopedAvatarQuery scopedAvatars;

    @Test
    void scopedAvatarRequiresBothAVisibleResourceAndCurrentRelationship() throws Exception {
        var viewer = login();
        var viewerId = fixtureMember(viewer);
        var caller = actor(viewer);
        var owner = fixtureMember(login());
        var work = UUID.randomUUID();
        jdbc.sql(
                        "INSERT INTO laslog.works(work_id,owner_type,owner_principal_id,created_by_principal_id,title,state,ever_published,visibility,created_at,updated_at) VALUES(:work,'PERSONAL',:owner,:owner,'example','PUBLISHED',true,'MEMBER_VISIBLE',now(),now())")
                .param("work", work)
                .param("owner", owner)
                .update();
        var thumbnail =
                org.las.log.platform.profile.ScopedAvatarFixture.prepare(
                        avatarBudget,
                        avatarProfiles,
                        mapper,
                        jdbc,
                        recoveryTransactions,
                        owner,
                        viewerId);
        try (var lease = avatarBudget.acquireRead(caller.subject(), true)) {
            assertThat(scopedAvatars.work(caller, work, owner, lease)).isEqualTo(thumbnail);
        }
        mvc.perform(
                        get("/api/v1/works/" + work + "/people/" + viewerId + "/avatar")
                                .session(viewer.session))
                .andExpect(status().isNotFound());
        jdbc.sql(
                        "UPDATE laslog.works SET visibility='PRIVATE',version=version+1 WHERE work_id=:work")
                .param("work", work)
                .update();
        mvc.perform(
                        get("/api/v1/works/" + work + "/people/" + owner + "/avatar")
                                .session(viewer.session))
                .andExpect(status().isNotFound());
        jdbc.sql(
                        """
            INSERT INTO laslog.polls(poll_id,scope_kind,title,description,state,privacy,selection_mode,max_selections,
                abstention,result_visibility,outcome_type,visitor_admission,visitor_voting,created_at,updated_at)
            SELECT gen_random_uuid(),'PLATFORM','poll-'||i,'ballot','DRAFT','NAMED','SINGLE_CHOICE',1,
                false,'LIVE','DECISION',false,false,now(),now() FROM generate_series(1,1) g(i)
            """)
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.poll_options SELECT poll_id,gen_random_uuid(),title||':'||i,i FROM laslog.polls CROSS JOIN generate_series(1,2) g(i) ORDER BY i DESC")
                .update();
        jdbc.sql("UPDATE laslog.polls SET state='OPEN',ever_opened=true,opened_at=now(),version=1")
                .update();

        var poll = jdbc.sql("SELECT poll_id FROM laslog.polls").query(UUID.class).single();
        new org.springframework.transaction.support.TransactionTemplate(recoveryTransactions)
                .executeWithoutResult(
                        ignored -> {
                            jdbc.sql(
                                            "INSERT INTO laslog.poll_ballots(ballot_id,poll_id,principal_id,state,abstention,accepted_at) VALUES(gen_random_uuid(),:poll,:owner,'CURRENT',false,now())")
                                    .param("poll", poll)
                                    .param("owner", owner)
                                    .update();
                            jdbc.sql(
                                            "INSERT INTO laslog.poll_ballot_choices SELECT b.ballot_id,b.poll_id,o.option_id FROM laslog.poll_ballots b JOIN laslog.poll_options o USING(poll_id) WHERE o.label LIKE '%:1'")
                                    .update();
                        });
        var named = "/api/v1/polls/" + poll + "/ballots/named/people/";
        mvc.perform(get(named + owner + "/avatar").session(viewer.session))
                .andExpect(status().isNotFound());
        jdbc.sql(
                        "UPDATE laslog.polls SET state='CLOSED',closed_at=now(),version=2 WHERE poll_id=:poll")
                .param("poll", poll)
                .update();
        try (var lease = avatarBudget.acquireRead(caller.subject(), true)) {
            assertThat(scopedAvatars.namedBallot(caller, poll, owner, lease)).isEqualTo(thumbnail);
        }
        mvc.perform(get(named + viewerId + "/avatar").session(viewer.session))
                .andExpect(status().isNotFound());
    }

    private UUID fixtureMember(Login login) {
        UUID id = UUID.randomUUID();
        mapper.ensurePrincipal(
                new EntryMapper.Principal(
                        id, "https://auth.example", UUID.fromString(login.auth.getName()), false));
        mapper.insertProfile(id, Instant.now(), true);
        org.las.log.test.PeopleFixtures.ready(jdbc, id);
        return id;
    }

    private String accessBody(
            org.las.log.platform.governance.PlatformAdministratorService.AccessImpact preview) {
        return "{\"action\":\""
                + preview.action()
                + "\",\"reason\":\"explicit fixture reason\",\"confirmed\":true,\"expectedRevision\":\""
                + preview.revision()
                + "\",\"expectedImpactDigest\":\""
                + preview.impactDigest()
                + "\"}";
    }

    private Login login() throws Exception {
        var request = new MockHttpServletRequest();
        var auth =
                browser.login(request, new MockHttpServletResponse(), UUID.randomUUID(), "Fixture");
        return new Login((MockHttpSession) request.getSession(false), auth, request);
    }

    private void fixtureAdmin(Login login) {
        UUID id = fixtureMember(login);
        jdbc.sql(
                        "INSERT INTO laslog.platform_administrators(principal_id,active,established_at) VALUES(:id,true,now())")
                .param("id", id)
                .update();
        jdbc.sql("UPDATE laslog.platform_authority_gate SET initialized=true").update();
    }

    private org.springframework.test.web.servlet.ResultActions performWithinSqlBudget(
            String scenario,
            int maximum,
            org.springframework.test.web.servlet.RequestBuilder request)
            throws Exception {
        var trace = new BulletinSqlTrace.Trace(null);
        org.springframework.test.web.servlet.ResultActions result;
        bulletinSql.trace.set(trace);
        try {
            result = mvc.perform(request);
        } finally {
            bulletinSql.trace.remove();
        }
        // It must exercise the instrumented database path, not just meet the upper bound.
        assertThat(trace.statements)
                .as("%s prepared SQL statements", scenario)
                .isBetween(1, maximum);
        return result;
    }

    private String proof(MockHttpSession session) throws Exception {
        var result =
                mvc.perform(get("/api/auth/csrf").session(session))
                        .andExpect(status().isOk())
                        .andReturn();
        return json.readTree(result.getResponse().getContentAsString()).get("token").stringValue();
    }

    record Login(
            MockHttpSession session,
            OAuth2AuthenticationToken auth,
            MockHttpServletRequest request) {}

    @org.apache.ibatis.plugin.Intercepts({
        @org.apache.ibatis.plugin.Signature(
                type = org.apache.ibatis.executor.statement.StatementHandler.class,
                method = "prepare",
                args = {java.sql.Connection.class, Integer.class}),
        @org.apache.ibatis.plugin.Signature(
                type = org.apache.ibatis.executor.statement.StatementHandler.class,
                method = "query",
                args = {java.sql.Statement.class, org.apache.ibatis.session.ResultHandler.class})
    })
    static final class BulletinSqlTrace implements org.apache.ibatis.plugin.Interceptor {
        static final class Trace {
            final Runnable afterProjection;
            int statements;
            int centers;
            boolean changed;

            Trace(Runnable afterProjection) {
                this.afterProjection = afterProjection;
            }
        }

        final ThreadLocal<Trace> trace = new ThreadLocal<>();

        @Override
        public Object intercept(org.apache.ibatis.plugin.Invocation invocation) throws Throwable {
            var active = trace.get();
            if (active == null) return invocation.proceed();
            var handler =
                    (org.apache.ibatis.executor.statement.StatementHandler) invocation.getTarget();
            String sql = handler.getBoundSql().getSql().stripLeading();
            boolean projection = sql.startsWith("WITH candidates AS");
            Object result = invocation.proceed();
            if (invocation.getMethod().getName().equals("prepare")
                    && result instanceof java.sql.PreparedStatement) {
                active.statements++;
                if (projection || sql.startsWith("WITH picked AS MATERIALIZED")) active.centers++;
            }
            if (projection
                    && invocation.getMethod().getName().equals("query")
                    && active.afterProjection != null
                    && !active.changed) {
                active.changed = true;
                active.afterProjection.run();
            }
            return result;
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class QueryFixture {
        @Bean
        BulletinSqlTrace bulletinSqlTrace() {
            return new BulletinSqlTrace();
        }

        final AtomicReference<SsoAccessState.Reason> reason =
                new AtomicReference<>(SsoAccessState.Reason.ACTIVE);
        final AtomicInteger version = new AtomicInteger(1);
        volatile boolean failure;
        volatile String epoch = "entry-epoch";

        @Bean
        SsoAccessProperties queryPolicy() {
            return new SsoAccessProperties(
                    true,
                    "https://auth.example",
                    java.net.URI.create("https://auth.example"),
                    "fixture-query",
                    "fixture-secret",
                    java.time.Duration.ofSeconds(2));
        }

        @Bean
        SsoAccessObservationService testAccess(JdbcSsoAccessObservationRepository repository) {
            return new SsoAccessObservationService(
                    subject -> {
                        if (failure) throw new SsoStateUnavailableException();
                        var value = reason.get();
                        return new SsoAccessState(
                                epoch,
                                value == SsoAccessState.Reason.ACTIVE
                                        ? SsoAccessState.Decision.ALLOWED
                                        : SsoAccessState.Decision.DENIED,
                                value,
                                version.incrementAndGet(),
                                Instant.now());
                    },
                    repository,
                    "https://auth.example",
                    new org.las.log.time.TimeAuthority(
                            java.time.Clock.systemUTC(), System::nanoTime),
                    null);
        }
    }
}
