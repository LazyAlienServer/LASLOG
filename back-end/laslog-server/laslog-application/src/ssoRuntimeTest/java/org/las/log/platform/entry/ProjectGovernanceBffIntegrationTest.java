package org.las.log.platform.entry;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.las.log.LasLogApplication;
import org.las.log.identity.access.*;
import org.las.log.identity.session.sdk.CustodyAuthorizedClientRepository;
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

/** Public BFF controllers + actual PostgreSQL/custody; synthetic login, not real SSO acceptance. */
@SpringBootTest(
        classes = {
            LasLogApplication.class,
            ProjectGovernanceBffIntegrationTest.QueryFixture.class,
            IndependentBrowserFixture.Configuration.class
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
            "laslog.gateway.admission.decision-validity=PT2S",
            "laslog.gateway.admission.maximum-operations-per-connection=100",
            "laslog.gateway.execution.enabled=true",
            "laslog.gateway.execution.maximum-wait=PT0.5S",
            "laslog.gateway.execution.check-interval=PT0.01S",
            "laslog.gateway.execution.maximum-concurrent-polls=2",
            "laslog.gateway.execution.maximum-batch=10",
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
            "laslog.sso.revocation-sync.client-id=governance-stream-fixture",
            "laslog.sso.revocation-sync.client-secret=governance-stream-fixture-only-secret-0000",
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
@Testcontainers
class ProjectGovernanceBffIntegrationTest {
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
    @Autowired org.las.log.identity.session.PasswordEvidenceCustody passwords;
    @Autowired org.las.log.platform.notification.PlatformNotificationService notifications;
    final JsonMapper json = JsonMapper.builder().build();
    Login owner, recipient, stranger;
    UUID ownerId, recipientId, project, foreign;

    @BeforeEach
    void seed() throws Exception {
        owner = login();
        recipient = login();
        stranger = login();
        ownerId = member(owner);
        recipientId = member(recipient);
        member(stranger);
        jdbc.sql("UPDATE laslog.platform_authority_gate SET initialized=true").update();
        project = createProject(ownerId);
        foreign = createProject(member(login()));
    }

    @Test
    void taskRoutesRequireLiveMembershipAndCheckExactEtagsCsrfAndNumberedPages() throws Exception {
        mvc.perform(get(base() + "/progress").session(owner.session))
                .andExpect(status().isNotFound());
        jdbc.sql(
                        "UPDATE laslog.projects SET project_type='ENGINEERING',business_status='IN_PROGRESS' WHERE project_id=:p")
                .param("p", project)
                .update();
        join(recipientId);
        mvc.perform(get(base() + "/progress/authority").session(recipient.session))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist("ETag"))
                .andExpect(jsonPath("$.data.canReadTasks").value(true))
                .andExpect(jsonPath("$.data.canCreateTask").value(true))
                .andExpect(jsonPath("$.data.canManageStages").value(false));
        String collection = base() + "/tasks";
        var progress =
                mvc.perform(get(base() + "/progress").session(recipient.session))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.data.stages[0].title").value("立项"))
                        .andReturn()
                        .getResponse()
                        .getHeader("ETag");
        String create = "{\"title\":\"Wire task\",\"priority\":\"HIGH\",\"confirmed\":true}";
        mvc.perform(
                        post(collection)
                                .session(recipient.session)
                                .header("Origin", "https://log.example")
                                .header("If-Match", progress)
                                .header("Idempotency-Key", UUID.randomUUID().toString())
                                .contentType("application/json")
                                .content(create))
                .andExpect(status().isForbidden());
        mvc.perform(command(recipient, collection, create, UUID.randomUUID().toString(), null))
                .andExpect(status().isPreconditionRequired());
        String key = UUID.randomUUID().toString();
        var receipt =
                data(
                        mvc.perform(command(recipient, collection, create, key, progress))
                                .andExpect(status().isOk())
                                .andExpect(
                                        jsonPath("$.data.notificationStatus").value("NOT_REQUIRED"))
                                .andReturn());
        String task = collection + "/" + receipt.path("targetId").stringValue();
        mvc.perform(
                        get("/api/v1/me/project-operations/by-key")
                                .session(recipient.session)
                                .header("Idempotency-Key", key))
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath("$.data.operationId")
                                .value(receipt.path("operationId").stringValue()))
                .andExpect(jsonPath("$.data.notificationStatus").value("NOT_REQUIRED"));
        mvc.perform(get(task).session(stranger.session)).andExpect(status().isNotFound());
        mvc.perform(get(collection).session(stranger.session)).andExpect(status().isNotFound());
        mvc.perform(get(task + "/authority").session(recipient.session))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist("ETag"))
                .andExpect(jsonPath("$.data.isCreator").value(true))
                .andExpect(jsonPath("$.data.canComplete").value(false));
        mvc.perform(get(task + "/authority").session(stranger.session))
                .andExpect(status().isNotFound());
        mvc.perform(get(task + "/assignment-candidates?limit=1").session(owner.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].handle").isString())
                .andExpect(jsonPath("$.data.nextCursor").isString());
        mvc.perform(get(task + "/assignment-candidates").session(recipient.session))
                .andExpect(status().isNotFound());
        mvc.perform(get(task + "/authority/dependencies?direction=NEXT").session(recipient.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(0));
        mvc.perform(get(task + "/authority/dependencies?direction=NEXT").session(stranger.session))
                .andExpect(status().isNotFound());
        String review =
                collection + "?completion=OUTSTANDING&assignment=UNASSIGNED&grouping=UNGROUPED";
        mvc.perform(get(review).session(recipient.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1));
        mvc.perform(get(review).session(stranger.session)).andExpect(status().isNotFound());
        mvc.perform(get(collection + "?completion=COMPLETED").session(recipient.session))
                .andExpect(status().isBadRequest());
        mvc.perform(get(review + "&assignment=UNASSIGNED").session(recipient.session))
                .andExpect(status().isBadRequest());
        String initial =
                mvc.perform(get(task).session(recipient.session))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.data.state").value("TODO"))
                        .andReturn()
                        .getResponse()
                        .getHeader("ETag");
        mvc.perform(
                        command(
                                recipient,
                                task + "/state",
                                "{\"confirmed\":true,\"state\":\"BLOCKED\"}",
                                UUID.randomUUID().toString(),
                                initial))
                .andExpect(status().isNotFound());
        mvc.perform(
                        command(
                                recipient,
                                task + "/claim",
                                "{\"confirmed\":true}",
                                UUID.randomUUID().toString(),
                                initial))
                .andExpect(status().isOk());
        mvc.perform(
                        command(
                                recipient,
                                task + "/state",
                                "{\"confirmed\":true,\"state\":\"BLOCKED\"}",
                                UUID.randomUUID().toString(),
                                initial))
                .andExpect(status().isPreconditionFailed())
                .andExpect(jsonPath("$.error.code").value("VERSION_CONFLICT"));
        mvc.perform(
                        get("/api/v1/me/tasks?page=1&limit=1&relation=CREATED&due=NO_DEADLINE&projectId="
                                        + project)
                                .session(recipient.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.items[0].title").value("Wire task"))
                .andExpect(jsonPath("$.data.nextCursor").doesNotExist());
        mvc.perform(get(collection + "?due=NO_DEADLINE").session(recipient.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].actions.canComplete").value(true));
        mvc.perform(get(review).session(recipient.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(0));
        mvc.perform(get(collection + "?grouping=UNGROUPED").session(recipient.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1));
        mvc.perform(get(collection + "?page=2&limit=1").session(recipient.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.items").isEmpty());
        mvc.perform(get(collection + "?page=1&cursor=unexpected").session(recipient.session))
                .andExpect(status().isBadRequest());
        mvc.perform(get(collection + "/graph").session(recipient.session))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.data.graph.nodes[0].title").value("Wire task"))
                .andExpect(jsonPath("$.data.graph.nodes[0].state").value("TODO"))
                .andExpect(jsonPath("$.data.graph.nodes[0].description").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.data.graph.edges").isEmpty());
        mvc.perform(get(collection + "/graph").session(stranger.session))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.data").doesNotHaveJsonPath());
        mvc.perform(get(collection + "/graph?neighbors=true").session(recipient.session))
                .andExpect(status().isBadRequest());
    }

    @Test
    void collaborationRosterKeepsIndependentRoleTaskAndCreditBoundaries() throws Exception {
        jdbc.sql(
                        "UPDATE laslog.projects SET visibility='MEMBER_VISIBLE',project_type='ENGINEERING',business_status='IN_PROGRESS' WHERE project_id=:p")
                .param("p", project)
                .update();
        join(recipientId);
        UUID assigned = rosterTask("Outstanding", null);
        UUID completed = rosterTask("Actually completed", recipientId);
        UUID completedByOwner = rosterTask("Completed by owner", ownerId);
        for (UUID task : java.util.List.of(assigned, completed, completedByOwner))
            jdbc.sql(
                            """
                            INSERT INTO laslog.project_task_assignments
                            SELECT project_id,:t,membership_id FROM laslog.project_memberships
                            WHERE project_id=:p AND principal_id=:u AND ended_at IS NULL
                            """)
                    .param("t", task)
                    .param("p", project)
                    .param("u", recipientId)
                    .update();
        rosterWork(project, "PUBLISHED", "AUTHOR", "ACCEPTED");
        rosterWork(project, "PUBLISHED", "CONTRIBUTOR", "ACCEPTED");
        rosterWork(project, "PUBLISHED", "AUTHOR", "PENDING");
        rosterWork(project, "DRAFT", "AUTHOR", "ACCEPTED");
        rosterWork(project, "PUBLISHED", null, null);
        rosterWork(foreign, "PUBLISHED", "AUTHOR", "ACCEPTED");

        String roster = base() + "/collaboration-roster";
        var first =
                data(
                        mvc.perform(get(roster + "?limit=1").session(recipient.session))
                                .andExpect(status().isOk())
                                .andExpect(header().string("Cache-Control", "no-store"))
                                .andExpect(jsonPath("$.data.counts.total").value(2))
                                .andExpect(jsonPath("$.data.items[0].role").value("OWNER"))
                                .andReturn());
        String next = first.path("nextCursor").stringValue();
        assertThat(next).isNotBlank();
        mvc.perform(
                        get(roster)
                                .param("limit", "1")
                                .param("cursor", next)
                                .session(recipient.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.counts.total").value(2))
                .andExpect(jsonPath("$.data.items[0].principalId").value(recipientId.toString()))
                .andExpect(jsonPath("$.data.items[0].assignedTasks").value(1))
                .andExpect(jsonPath("$.data.items[0].completedTasks").value(1))
                .andExpect(jsonPath("$.data.items[0].creditedWorks").value(2));
        mvc.perform(
                        get(roster)
                                .param("limit", "1")
                                .param("role", "MEMBER")
                                .param("cursor", next)
                                .session(recipient.session))
                .andExpect(status().isBadRequest());
        mvc.perform(get(base() + "/members").session(recipient.session))
                .andExpect(status().isNotFound());
        mvc.perform(get(roster).param("role", "MEMBER").session(stranger.session))
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath("$.data.items[0].assignedTasks")
                                .value(org.hamcrest.Matchers.nullValue()))
                .andExpect(
                        jsonPath("$.data.items[0].completedTasks")
                                .value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.data.items[0].creditedWorks").value(2));
        String tasks = base() + "/tasks";
        mvc.perform(get(tasks).param("assignee", recipientId.toString()).session(stranger.session))
                .andExpect(status().isNotFound());
        mvc.perform(get(tasks).param("assignee", recipientId.toString()).session(recipient.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.items[0].taskId").value(assigned.toString()));
        mvc.perform(
                        get(tasks)
                                .param("completedBy", recipientId.toString())
                                .session(recipient.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.items[0].taskId").value(completed.toString()));
        jdbc.sql(
                        "UPDATE laslog.project_tasks SET state='IN_PROGRESS',completed_at=NULL,completed_by=NULL WHERE project_id=:p AND task_id=:t")
                .param("p", project)
                .param("t", completed)
                .update();
        mvc.perform(get(roster).param("role", "MEMBER").session(recipient.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].assignedTasks").value(2))
                .andExpect(jsonPath("$.data.items[0].completedTasks").value(0));
        mvc.perform(
                        get(tasks)
                                .param("completedBy", recipientId.toString())
                                .session(recipient.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(0));
        var visitor = login();
        jdbc.sql("UPDATE laslog.platform_profiles SET member=false WHERE principal_id=:u")
                .param("u", member(visitor))
                .update();
        mvc.perform(get(roster).session(visitor.session)).andExpect(status().isNotFound());
    }

    @Test
    void exactInvitationQualificationExcludesMembersAndPendingWithoutIssuing() throws Exception {
        UUID available = member(login());
        String targets = base() + "/member-targets";
        mvc.perform(
                        get(targets)
                                .param("principals", recipientId + "," + available + "," + ownerId)
                                .session(owner.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(2));
        mvc.perform(
                        get(targets)
                                .param("principals", available.toString())
                                .session(stranger.session))
                .andExpect(status().isNotFound());
        mvc.perform(
                        get(targets)
                                .param("principals", available.toString())
                                .param("q", "@")
                                .session(owner.session))
                .andExpect(status().isBadRequest());
        issue("single-after-qualification-" + UUID.randomUUID());
        mvc.perform(
                        get(targets)
                                .param("principals", recipientId + "," + available + "," + ownerId)
                                .session(owner.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(1))
                .andExpect(jsonPath("$.data.items[0].principalId").value(available.toString()))
                .andExpect(jsonPath("$.data.nextCursor").value(org.hamcrest.Matchers.nullValue()));
    }

    @Test
    void privateInviteeBriefClosesOnTerminalStateWithoutGrantingProjectRead() throws Exception {
        jdbc.sql(
                        "UPDATE laslog.projects SET name='Invitee safe name',summary='Hand-entered project summary',visibility='PROJECT_PRIVATE',project_type='ENGINEERING',business_status='PREPARING' WHERE project_id=:p")
                .param("p", project)
                .update();
        String id = issue("safe-brief-" + UUID.randomUUID()).path("targetId").stringValue();
        String inspect = "/api/v1/me/project-invitations/" + id;
        String brief = inspect + "/brief";
        var data =
                data(
                        mvc.perform(get(brief).session(recipient.session))
                                .andExpect(status().isOk())
                                .andExpect(header().string("Cache-Control", "no-store"))
                                .andExpect(header().doesNotExist("ETag"))
                                .andExpect(jsonPath("$.data.name").value("Invitee safe name"))
                                .andExpect(
                                        jsonPath("$.data.summary")
                                                .value("Hand-entered project summary"))
                                .andExpect(jsonPath("$.data.memberCount").value(1))
                                .andReturn());
        fields(
                data,
                "invitationId",
                "projectId",
                "invitationRevision",
                "issuedAt",
                "expiresAt",
                "name",
                "projectType",
                "businessStatus",
                "summary",
                "memberCount",
                "owners",
                "moreOwners",
                "inviter",
                "coverId");
        assertThat(data.path("coverId").isNull()).isTrue();
        fields(data.path("owners").get(0), "displayName", "handle");
        fields(data.path("inviter"), "displayName", "handle");
        mvc.perform(get(brief).session(stranger.session)).andExpect(status().isNotFound());
        mvc.perform(get(brief).session(owner.session)).andExpect(status().isNotFound());
        mvc.perform(get(base() + "/collaboration-roster").session(recipient.session))
                .andExpect(status().isNotFound());
        mvc.perform(
                        command(
                                recipient,
                                inspect + "/response",
                                "{\"response\":\"DECLINE\",\"expectedInvitationVersion\":\"0\",\"confirmed\":true}",
                                UUID.randomUUID().toString(),
                                null))
                .andExpect(status().isOk());
        mvc.perform(get(brief).session(recipient.session)).andExpect(status().isNotFound());
        mvc.perform(get(inspect).session(recipient.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.state").value("DECLINED"))
                .andExpect(jsonPath("$.data.summary").doesNotExist());
        var expired = UUID.randomUUID();
        jdbc.sql(
                        """
                        INSERT INTO laslog.project_member_invitations
                        VALUES (:i,:p,:target,:issuer,now()-interval '8 days',now()-interval '1 day','PENDING',0,NULL)
                        """)
                .param("i", expired)
                .param("p", project)
                .param("target", recipientId)
                .param("issuer", ownerId)
                .update();
        mvc.perform(
                        get("/api/v1/me/project-invitations/" + expired + "/brief")
                                .session(recipient.session))
                .andExpect(status().isNotFound());
    }

    @Test
    void dailyAuditOnlyIncludesApprovedTaskAndStageActionsWithoutReasons() throws Exception {
        join(recipientId);
        UUID term = UUID.randomUUID();
        jdbc.sql(
                        "INSERT INTO laslog.project_administrator_assignments(assignment_id,project_id,principal_id,created_at) VALUES(:a,:p,:u,now())")
                .param("a", term)
                .param("p", project)
                .param("u", recipientId)
                .update();
        for (String action :
                java.util.List.of(
                        "PROJECT_TASK_EDITED", "PROJECT_PROGRESS_STAGE_EDITED",
                        "PROJECT_TASK_FUTURE_PROTECTED", "PROJECT_ADMINISTRATOR_REVOKED",
                        "PROJECT_VISIBILITY_CHANGED", "PROJECT_PROFILE_CHANGED"))
            jdbc.sql(
                            """
                            INSERT INTO laslog.project_changes
                            VALUES(uuidv7(),:p,:u,:a,uuidv7(),'Private operator reason',now(),now()+interval '1 day')
                            """)
                    .param("p", project)
                    .param("u", ownerId)
                    .param("a", action)
                    .update();
        var daily =
                data(
                        mvc.perform(get(base() + "/audit").session(recipient.session))
                                .andExpect(status().isOk())
                                .andReturn());
        assertThat(daily.path("items").size()).isEqualTo(2);
        assertThat(daily.toString())
                .contains("PROJECT_TASK_EDITED", "PROJECT_PROGRESS_STAGE_EDITED")
                .doesNotContain(
                        "Private operator reason",
                        "PROJECT_TASK_FUTURE_PROTECTED",
                        "PROJECT_ADMINISTRATOR_REVOKED",
                        "PROJECT_VISIBILITY_CHANGED",
                        "PROJECT_PROFILE_CHANGED");
        var owners =
                data(
                        mvc.perform(get(base() + "/audit").session(owner.session))
                                .andExpect(status().isOk())
                                .andReturn());
        assertThat(owners.toString())
                .contains("Private operator reason", "PROJECT_VISIBILITY_CHANGED");
        jdbc.sql(
                        "UPDATE laslog.project_administrator_assignments SET ended_at=now(),revision=revision+1 WHERE assignment_id=:a")
                .param("a", term)
                .update();
        mvc.perform(get(base() + "/audit").session(recipient.session))
                .andExpect(status().isNotFound());
    }

    private UUID rosterTask(String title, UUID completedBy) {
        var task = UUID.randomUUID();
        jdbc.sql(
                        """
                        INSERT INTO laslog.project_tasks
                            (project_id,task_id,creator_id,title,priority,state,completed_at,completed_by,created_at,updated_at)
                        VALUES(:p,:t,:creator,:title,1,CASE WHEN :done THEN 'COMPLETED' ELSE 'TODO' END,
                               CASE WHEN :done THEN now() END,:completer,now(),now())
                        """)
                .param("p", project)
                .param("t", task)
                .param("creator", ownerId)
                .param("title", title)
                .param("done", completedBy != null)
                .param("completer", completedBy, java.sql.Types.OTHER)
                .update();
        return task;
    }

    private void rosterWork(UUID scope, String state, String type, String requestState) {
        var work = UUID.randomUUID();
        jdbc.sql(
                        """
                        INSERT INTO laslog.works
                            (work_id,owner_type,project_id,created_by_principal_id,title,state,ever_published,created_at,updated_at)
                        VALUES(:w,'PROJECT',:p,:u,'Roster fixture work',:state,:published,now(),now())
                        """)
                .param("w", work)
                .param("p", scope)
                .param("u", recipientId)
                .param("state", state)
                .param("published", state.equals("PUBLISHED"))
                .update();
        if (type == null) return;
        UUID request = UUID.randomUUID();
        jdbc.sql(
                        """
                        INSERT INTO laslog.work_attribution_requests
                            (request_id,work_id,principal_id,type,created_at,expires_at,state,initiator_id,ended_at)
                        VALUES(:r,:w,:u,:type,now(),now()+interval '2592000 seconds',:state,:inviter,
                               CASE WHEN :state='ACCEPTED' THEN now() END)
                        """)
                .param("r", request)
                .param("w", work)
                .param("u", recipientId)
                .param("type", type)
                .param("state", requestState)
                .param("inviter", ownerId)
                .update();
        if (requestState.equals("ACCEPTED"))
            jdbc.sql(
                            """
                            INSERT INTO laslog.work_attributions
                                (attribution_id,work_id,principal_id,type,position,accepted_at,accepted_request_id)
                            VALUES(uuidv7(),:w,:u,:type,0,now(),:r)
                            """)
                    .param("w", work)
                    .param("u", recipientId)
                    .param("type", type)
                    .param("r", request)
                    .update();
    }

    @Test
    void invitationRecipientIsLocalPrincipalAndNeitherDtoLeaksGovernanceVersions()
            throws Exception {
        var issued = issue("issue-" + UUID.randomUUID());
        receipt(issued);
        String id = issued.path("targetId").stringValue();
        var invitation =
                data(
                        mvc.perform(
                                        get("/api/v1/me/project-invitations/" + id)
                                                .session(recipient.session))
                                .andExpect(status().isOk())
                                .andExpect(header().doesNotExist("ETag"))
                                .andReturn());
        fields(
                invitation,
                "invitationId",
                "projectId",
                "principalId",
                "issuerId",
                "issuedAt",
                "expiresAt",
                "state",
                "revision",
                "endedAt");
        assertThat(invitation.path("principalId").stringValue())
                .isEqualTo(recipientId.toString())
                .isNotEqualTo(recipient.auth.getName());
        mvc.perform(get(base() + "/governance").session(recipient.session))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/me/project-invitations/" + id).session(stranger.session))
                .andExpect(status().isNotFound());
        mvc.perform(
                        get("/api/v1/projects/" + foreign + "/member-invitations/" + id)
                                .session(owner.session))
                .andExpect(status().isNotFound());
        receipt(
                data(
                        mvc.perform(
                                        command(
                                                recipient,
                                                "/api/v1/me/project-invitations/"
                                                        + id
                                                        + "/response",
                                                "{\"response\":\"ACCEPT\",\"expectedInvitationVersion\":\"0\",\"confirmed\":true}",
                                                UUID.randomUUID().toString(),
                                                null))
                                .andExpect(status().isOk())
                                .andReturn()));
        mvc.perform(get(base() + "/authority").session(recipient.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.relationship").value("MEMBER"))
                .andExpect(jsonPath("$.data.owner").value(false))
                .andExpect(jsonPath("$.data.memberManage").value(false));
        mvc.perform(get(base() + "/members").session(recipient.session))
                .andExpect(status().isNotFound());
    }

    @Test
    void unknownOutcomeLookupIsActorOnlyHeaderOnlyAndExactRetryKeepsOriginalReceipt()
            throws Exception {
        String key = "unknown-" + UUID.randomUUID();
        var original = issue(key);
        var found =
                data(
                        mvc.perform(
                                        get("/api/v1/me/project-operations/by-key")
                                                .session(owner.session)
                                                .header("Idempotency-Key", key))
                                .andExpect(status().isOk())
                                .andReturn());
        receipt(found);
        assertThat(found.path("operationId").stringValue())
                .isEqualTo(original.path("operationId").stringValue());
        assertThat(found.path("repeated").booleanValue()).isTrue();
        mvc.perform(
                        get("/api/v1/me/project-operations/by-key")
                                .session(recipient.session)
                                .header("Idempotency-Key", key))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/me/project-operations/by-key?key=" + key).session(owner.session))
                .andExpect(status().isBadRequest());
        mvc.perform(
                        get("/api/v1/me/project-operations/by-key")
                                .session(owner.session)
                                .header("Idempotency-Key", key, key))
                .andExpect(status().isBadRequest());
        var replay =
                data(
                        mvc.perform(
                                        command(
                                                owner,
                                                base() + "/member-invitations",
                                                issueBody("0"),
                                                key,
                                                "\"v0\""))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.data.repeated").value(true))
                                .andReturn());
        assertThat(replay.path("operationId").stringValue())
                .isEqualTo(original.path("operationId").stringValue());
        mvc.perform(command(owner, base() + "/member-invitations", issueBody("1"), key, "\"v1\""))
                .andExpect(status().isConflict());
    }

    @Test
    void strictBodyHeaderAndChildVersionsRejectUninspectedCommands() throws Exception {
        String path = base() + "/member-invitations", valid = issueBody("0");
        mvc.perform(
                        post(path)
                                .session(owner.session)
                                .header("Origin", "https://log.example")
                                .contentType("application/json")
                                .content(valid))
                .andExpect(status().isForbidden());
        mvc.perform(
                        post(path)
                                .session(owner.session)
                                .header("Origin", "https://evil.example")
                                .header("X-CSRF-TOKEN", proof(owner.session))
                                .header("Idempotency-Key", UUID.randomUUID().toString())
                                .header("If-Match", "\"v0\"")
                                .contentType("application/json")
                                .content(valid))
                .andExpect(status().isForbidden());
        mvc.perform(command(owner, path, valid, UUID.randomUUID().toString(), null))
                .andExpect(status().isPreconditionRequired());
        for (String bad :
                List.of(
                        valid.replace("\"confirmed\":true", "\"confirmed\":\"true\""),
                        valid.replace(
                                "\"expectedManagementVersion\":\"0\"",
                                "\"expectedManagementVersion\":0"),
                        valid.replace(
                                "\"confirmed\":true",
                                "\"confirmed\":true,\"scopeId\":\"" + foreign + "\"")))
            mvc.perform(command(owner, path, bad, UUID.randomUUID().toString(), "\"v0\""))
                    .andExpect(status().isBadRequest());
        mvc.perform(
                        command(owner, path, valid, UUID.randomUUID().toString(), "\"v0\"")
                                .header("If-Match", "\"v0\""))
                .andExpect(status().isBadRequest());
        String id = issue(UUID.randomUUID().toString()).path("targetId").stringValue();
        mvc.perform(command(owner, path, valid, UUID.randomUUID().toString(), "\"v0\""))
                .andExpect(status().isPreconditionFailed());
        String response = "/api/v1/me/project-invitations/" + id + "/response";
        mvc.perform(
                        command(
                                recipient,
                                response,
                                "{\"response\":\"ACCEPT\",\"confirmed\":true}",
                                UUID.randomUUID().toString(),
                                null))
                .andExpect(status().isPreconditionRequired());
        mvc.perform(
                        command(
                                recipient,
                                response,
                                "{\"response\":\"ACCEPT\",\"expectedInvitationVersion\":\"1\",\"confirmed\":true}",
                                UUID.randomUUID().toString(),
                                null))
                .andExpect(status().isPreconditionFailed());
        mvc.perform(get("/api/v1/me/project-invitations/" + id).session(recipient.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.state").value("PENDING"));
    }

    @Test
    void ownerApprovalRequiresThisLoginPasswordAndProjectAdministratorCannotEscalate()
            throws Exception {
        join(recipientId);
        String id =
                data(mvc.perform(
                                        command(
                                                owner,
                                                base() + "/owner-proposals",
                                                "{\"candidatePrincipalId\":\""
                                                        + recipientId
                                                        + "\","
                                                        + guard()
                                                        + "}",
                                                UUID.randomUUID().toString(),
                                                etag()))
                                .andExpect(status().isOk())
                                .andReturn())
                        .path("targetId")
                        .stringValue();
        String approval = "{\"response\":\"APPROVE\",\"proposalVersion\":\"0\"," + guard() + "}";
        mvc.perform(
                        command(
                                owner,
                                base() + "/owner-proposals/" + id + "/response",
                                approval,
                                UUID.randomUUID().toString(),
                                "\"v0\""))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("RECENT_AUTHENTICATION_REQUIRED"));
        recent(owner);
        mvc.perform(
                        command(
                                owner,
                                base() + "/owner-proposals/" + id + "/response",
                                approval,
                                UUID.randomUUID().toString(),
                                "\"v0\""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.outcome").value("APPROVED"));
        mvc.perform(get(base() + "/owners").session(recipient.session)).andExpect(status().isOk());
        // Fresh aggregate: this target is a project administrator, never an owner.
        project = createProject(ownerId);
        join(recipientId);
        UUID target = member(login());
        join(target);
        mvc.perform(
                        command(
                                owner,
                                base() + "/administrator-assignments",
                                "{\"principalId\":\""
                                        + recipientId
                                        + "\",\"expiresAt\":null,"
                                        + guard()
                                        + "}",
                                UUID.randomUUID().toString(),
                                etag()))
                .andExpect(status().isOk());
        mvc.perform(
                        command(
                                recipient,
                                base() + "/administrator-assignments",
                                "{\"principalId\":\""
                                        + target
                                        + "\",\"expiresAt\":null,"
                                        + guard()
                                        + "}",
                                UUID.randomUUID().toString(),
                                etag()))
                .andExpect(status().isNotFound());
        mvc.perform(get(base() + "/members").session(recipient.session)).andExpect(status().isOk());
        mvc.perform(get(base() + "/administrator-role").session(owner.session))
                .andExpect(status().isForbidden());
        mvc.perform(
                        get("/api/v1/projects/" + foreign + "/administrator-assignments")
                                .session(recipient.session))
                .andExpect(status().isNotFound());
    }

    @Test
    void retainedOrdinaryRoleReceiptRemainsAvailableToItsActorOnly() throws Exception {
        UUID operation = UUID.randomUUID();
        UUID historicalRole = UUID.randomUUID();
        String operationKey = "retired-role-" + UUID.randomUUID();
        jdbc.sql(
                        """
                        INSERT INTO laslog.project_operations(operation_id,actor_id,project_id,target_id,
                            action,outcome,management_version,owner_set_version,accepted_at,retain_until)
                        VALUES(:operation,:actor,:project,:role,'PROJECT_ROLE_CREATED','SUCCEEDED',1,0,now(),now()+interval '2 years')
                        """)
                .param("operation", operation)
                .param("actor", ownerId)
                .param("project", project)
                .param("role", historicalRole)
                .update();
        jdbc.sql(
                        """
                        INSERT INTO laslog.project_operation_keys(actor_id,idempotency_key,operation_id,fingerprint,created_at,expires_at)
                        VALUES(:actor,:key,:operation,repeat('a',64),now(),now()+interval '1 day')
                        """)
                .param("actor", ownerId)
                .param("key", operationKey)
                .param("operation", operation)
                .update();
        String lookup = "/api/v1/me/project-operations/by-key";
        mvc.perform(get(lookup).session(owner.session).header("Idempotency-Key", operationKey))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.operationId").value(operation.toString()))
                .andExpect(jsonPath("$.data.action").value("PROJECT_ROLE_CREATED"))
                .andExpect(jsonPath("$.data.repeated").value(true));
        mvc.perform(get(lookup).session(recipient.session).header("Idempotency-Key", operationKey))
                .andExpect(status().isNotFound());
    }

    @Test
    void administratorAppointmentStatementFailureReturnsUnavailableWithoutConsumingTheKey()
            throws Exception {
        join(recipientId);
        String path = base() + "/administrator-assignments";
        String body =
                "{\"principalId\":\"" + recipientId + "\",\"expiresAt\":null," + guard() + "}";
        String key = "role-write-" + UUID.randomUUID();
        String version = etag();
        String fault = "role_intent_" + UUID.randomUUID().toString().replace("-", "");
        String outbox = "laslog.platform_notification_outbox";
        jdbc.sql(
                        "CREATE FUNCTION laslog."
                                + fault
                                + "() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN "
                                + "RAISE EXCEPTION 'required role intent failure'; END $$")
                .update();
        try {
            jdbc.sql(
                            "CREATE TRIGGER "
                                    + fault
                                    + " BEFORE INSERT ON "
                                    + outbox
                                    + " FOR EACH ROW "
                                    + "WHEN (NEW.kind='PROJECT_ROLE_CHANGED' AND NEW.recipient_id='"
                                    + ownerId
                                    + "'::uuid) "
                                    + "EXECUTE FUNCTION laslog."
                                    + fault
                                    + "()")
                    .update();
            mvc.perform(command(owner, path, body, key, version))
                    .andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.error.code").value("AUTHORIZATION_STATE_UNAVAILABLE"));
        } finally {
            jdbc.sql("DROP TRIGGER IF EXISTS " + fault + " ON " + outbox).update();
            jdbc.sql("DROP FUNCTION laslog." + fault + "()").update();
        }

        mvc.perform(
                        get("/api/v1/me/project-operations/by-key")
                                .session(owner.session)
                                .header("Idempotency-Key", key))
                .andExpect(status().isNotFound());
        mvc.perform(command(owner, path, body, key, version))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.repeated").value(false));
    }

    @Test
    void projectIntentSurvivesPersistentInboxDeliveryFailureAndExplicitRetryDeliversOnlyOnce()
            throws Exception {
        jdbc.sql(
                        "INSERT INTO laslog.platform_administrators(principal_id,active,established_at) VALUES(:p,true,now())")
                .param("p", recipientId)
                .update();
        String key = "delivery-failure-" + UUID.randomUUID();
        var original = issue(key);
        String invitation = original.path("targetId").stringValue();
        String fault = "project_delivery_" + UUID.randomUUID().toString().replace("-", "");
        jdbc.sql(
                        "CREATE FUNCTION laslog."
                                + fault
                                + "() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN IF NEW.kind='INVITATION_ISSUED' AND NEW.recipient_id='"
                                + recipientId
                                + "'::uuid THEN RAISE EXCEPTION 'isolated inbox delivery unavailable'; END IF; RETURN NEW; END $$")
                .update();
        jdbc.sql(
                        "CREATE TRIGGER "
                                + fault
                                + " BEFORE INSERT ON laslog.platform_notifications FOR EACH ROW EXECUTE FUNCTION laslog."
                                + fault
                                + "()")
                .update();
        try {
            for (int attempt = 0; attempt < 2; attempt++) {
                assertThatThrownBy(() -> notifications.deliverBatch(100))
                        .isInstanceOf(org.springframework.dao.DataAccessException.class);
                var pending =
                        data(
                                mvc.perform(
                                                get("/api/v1/admin/notifications/status")
                                                        .session(recipient.session))
                                        .andExpect(status().isOk())
                                        .andReturn());
                assertThat(new java.math.BigInteger(pending.path("pending").stringValue()))
                        .isPositive();
                assertThat(pending.path("oldestPendingAt").isString()).isTrue();
                var receipt =
                        data(
                                mvc.perform(
                                                get("/api/v1/me/project-operations/by-key")
                                                        .session(owner.session)
                                                        .header("Idempotency-Key", key))
                                        .andExpect(status().isOk())
                                        .andReturn());
                assertThat(receipt.path("operationId").stringValue())
                        .isEqualTo(original.path("operationId").stringValue());
                mvc.perform(
                                get("/api/v1/me/project-invitations/" + invitation)
                                        .session(recipient.session))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.data.state").value("PENDING"));
                mvc.perform(get("/api/v1/me/notifications").session(recipient.session))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.data").isEmpty());
            }
        } finally {
            jdbc.sql("DROP TRIGGER " + fault + " ON laslog.platform_notifications").update();
            jdbc.sql("DROP FUNCTION laslog." + fault + "()").update();
        }
        notifications.deliverBatch(100);
        var delivered =
                data(
                        mvc.perform(get("/api/v1/me/notifications").session(recipient.session))
                                .andExpect(status().isOk())
                                .andReturn());
        var noticeIds = new java.util.ArrayList<String>();
        for (var notice : delivered)
            if (notice.path("kind").stringValue().equals("INVITATION_ISSUED"))
                noticeIds.add(notice.path("id").stringValue());
        assertThat(noticeIds).hasSize(1);
        String notice = noticeIds.getFirst();
        notifications.deliverBatch(100);
        var retried =
                data(
                        mvc.perform(get("/api/v1/me/notifications").session(recipient.session))
                                .andExpect(status().isOk())
                                .andReturn());
        assertThat(retried).isEqualTo(delivered);
        mvc.perform(
                        post("/api/v1/me/notifications/" + notice + "/read")
                                .session(recipient.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(recipient.session))
                                .contentType("application/json")
                                .content("{\"confirmed\":true}"))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/me/notifications").session(recipient.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].readAt").isString());
    }

    @Test
    void separateEquallyAuthorizedProjectsRemainVisibleInOnePublicListSnapshot() throws Exception {
        UUID sibling = createProject(ownerId);
        jdbc.sql(
                        "UPDATE laslog.projects SET created_at='2026-11-05T00:00:00Z' WHERE project_id IN(:first,:second)")
                .param("first", project)
                .param("second", sibling)
                .update();
        var listed =
                data(
                        mvc.perform(
                                        get("/api/v1/projects?relationship=MANAGEABLE&limit=20")
                                                .session(owner.session))
                                .andExpect(status().isOk())
                                .andReturn());
        var identifiers = new java.util.ArrayList<String>();
        for (var row : listed.path("items")) identifiers.add(row.path("projectId").stringValue());
        assertThat(identifiers).containsExactlyInAnyOrder(project.toString(), sibling.toString());
        mvc.perform(get(base() + "/governance").session(owner.session)).andExpect(status().isOk());
        mvc.perform(get("/api/v1/projects/" + sibling + "/governance").session(owner.session))
                .andExpect(status().isOk());
    }

    @Test
    void
            projectAuditExplanationDistinguishesOwnerFromInheritedReviewAndNeverGrantsRoutinePlatformMutation()
                    throws Exception {
        jdbc.sql(
                        "INSERT INTO laslog.platform_administrators(principal_id,active,established_at) VALUES(:p,true,now())")
                .param("p", recipientId)
                .update();
        var ownerAudit = explain(owner, "project.audit.read", project);
        candidate(ownerAudit, "PROJECT_READ", "SCOPED_ASSIGNMENT");
        mvc.perform(get(base() + "/audit").session(owner.session)).andExpect(status().isOk());
        var inherited = explain(recipient, "project.audit.read", project);
        candidate(inherited, "PROJECT_READ", "SYSTEM_ROLE");
        mvc.perform(get(base() + "/audit").session(recipient.session)).andExpect(status().isOk());
        for (String key :
                List.of(
                        "project.owner.manage",
                        "project.administrator.manage",
                        "project.lifecycle.archive")) {
            candidate(explain(owner, key, project), "PROJECT_OWNER", "SCOPED_ASSIGNMENT");
            var denied = explain(recipient, key, project);
            assertThat(denied.path("decision").stringValue()).isEqualTo("DENIED");
            assertThat(denied.path("evaluatedPath").stringValue()).isEqualTo("PROJECT_OWNER");
            assertThat(denied.path("sources").isEmpty()).isTrue();
        }
        var detached = explain(recipient, "project.member.manage", project);
        candidate(detached, "PROJECT_ADMIN", "SYSTEM_ROLE");
        mvc.perform(
                        command(
                                recipient,
                                base() + "/member-invitations",
                                issueBody("0"),
                                UUID.randomUUID().toString(),
                                "\"v0\""))
                .andExpect(status().isNotFound());
        mvc.perform(
                        command(
                                recipient,
                                base() + "/archive",
                                "{" + guard() + "}",
                                UUID.randomUUID().toString(),
                                etag()))
                .andExpect(status().isNotFound());
        var unrelated = explain(stranger, "project.audit.read", project);
        assertThat(unrelated.path("decision").stringValue()).isEqualTo("DENIED");
        assertThat(unrelated.path("scopeId").isNull()).isTrue();
        mvc.perform(get(base() + "/audit").session(stranger.session))
                .andExpect(status().isNotFound());
    }

    @Test
    void ownerAndInterventionImpactsStaySeparateAndCannotAuthorizeAStaleArchive() throws Exception {
        jdbc.sql(
                        """
                INSERT INTO laslog.platform_administrators(principal_id,active,established_at)
                VALUES(:p,true,now())
                """)
                .param("p", recipientId)
                .update();
        var intervention = "/api/v1/platform/projects/" + project + "/interventions";
        mvc.perform(get(base() + "/archive-impact").session(stranger.session))
                .andExpect(status().isNotFound());
        mvc.perform(get(base() + "/deletion-impact").session(recipient.session))
                .andExpect(status().isNotFound());
        mvc.perform(get(base() + "/deletion-impact").session(owner.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.action").value("PROJECT_DELETE"))
                .andExpect(jsonPath("$.data.effects[3].kind").value("UNKNOWN"));
        mvc.perform(get(intervention + "/deletion-impact").session(recipient.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.action").value("PROJECT_DELETE_INTERVENTION"));
        mvc.perform(get(intervention + "/archive-impact").session(recipient.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.action").value("PROJECT_ARCHIVE_INTERVENTION"));
        mvc.perform(get(base() + "/archive-impact").session(owner.session))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.data.effects[1].kind").value("PRESERVED"));

        String original = etag(), payload = "{" + guard() + "}";
        mvc.perform(
                        command(
                                owner,
                                base() + "/archive",
                                payload,
                                UUID.randomUUID().toString(),
                                original))
                .andExpect(status().isOk());
        mvc.perform(get(base() + "/archive-impact").session(owner.session))
                .andExpect(status().isConflict());
        mvc.perform(
                        command(
                                owner,
                                base() + "/archive",
                                payload,
                                UUID.randomUUID().toString(),
                                original))
                .andExpect(status().isPreconditionFailed());
    }

    @Test
    void
            finiteAppointmentCandidateHasResourceScopeDependenciesAndRevocationInvalidatesTheNextRealCommand()
                    throws Exception {
        join(recipientId);
        Instant deadline =
                Instant.now().plusSeconds(30).truncatedTo(java.time.temporal.ChronoUnit.MICROS);
        String appointment =
                data(mvc.perform(
                                        command(
                                                owner,
                                                base() + "/administrator-assignments",
                                                "{\"principalId\":\""
                                                        + recipientId
                                                        + "\",\"expiresAt\":\""
                                                        + deadline
                                                        + "\","
                                                        + guard()
                                                        + "}",
                                                UUID.randomUUID().toString(),
                                                etag()))
                                .andExpect(status().isOk())
                                .andReturn())
                        .path("targetId")
                        .stringValue();
        for (String capability : List.of("project.member.manage", "project.profile.update")) {
            var inspection = explain(recipient, capability, project);
            candidate(inspection, "PROJECT_ADMIN", "SCOPED_ASSIGNMENT");
            assertThat(Instant.parse(inspection.path("recheckAt").stringValue()))
                    .isAfter(Instant.now())
                    .isBeforeOrEqualTo(deadline);
            var dependencyKinds = new java.util.HashSet<String>();
            for (var dependency : inspection.path("dependencies")) {
                dependencyKinds.add(dependency.path("kind").stringValue());
                assertThat(dependency.path("revision").stringValue()).matches("0|[1-9][0-9]*");
            }
            assertThat(dependencyKinds).contains("RESOURCE", "SCOPE");
            var checks = new java.util.ArrayList<String>();
            for (var check : inspection.path("remainingChecks")) checks.add(check.stringValue());
            assertThat(checks)
                    .contains(
                            "CURRENT_STATE_ON_EXECUTION",
                            "OPERATION_VALIDATION",
                            "CONFIRMATION_VERSION_AUDIT");
        }
        mvc.perform(get(base() + "/members").session(recipient.session)).andExpect(status().isOk());
        String staleIssue = issueBody(governance().path("managementVersion").stringValue()),
                staleMatch = etag();
        var assigned =
                mvc.perform(
                                get(base() + "/administrator-assignments/" + appointment)
                                        .session(owner.session))
                        .andExpect(status().isOk())
                        .andReturn();
        mvc.perform(
                        delete(base() + "/administrator-assignments/" + appointment)
                                .session(owner.session)
                                .header("Origin", "https://log.example")
                                .header("X-CSRF-TOKEN", proof(owner.session))
                                .header("Idempotency-Key", UUID.randomUUID().toString())
                                .header("If-Match", assigned.getResponse().getHeader("ETag"))
                                .contentType("application/json")
                                .content("{" + guard() + "}"))
                .andExpect(status().isOk());
        for (String capability : List.of("project.member.manage", "project.profile.update"))
            assertThat(explain(recipient, capability, project).path("decision").stringValue())
                    .isEqualTo("DENIED");
        mvc.perform(get(base() + "/members").session(recipient.session))
                .andExpect(status().isNotFound());
        mvc.perform(
                        command(
                                recipient,
                                base() + "/member-invitations",
                                staleIssue,
                                UUID.randomUUID().toString(),
                                staleMatch))
                .andExpect(status().isNotFound());
        assertThat(
                        explain(recipient, "project.profile.update", foreign)
                                .path("decision")
                                .stringValue())
                .isEqualTo("DENIED");
    }

    private tools.jackson.databind.JsonNode explain(Login actor, String capability, UUID scope)
            throws Exception {
        return data(
                mvc.perform(
                                post("/api/v1/me/authorization/explain")
                                        .session(actor.session)
                                        .header("Origin", "https://log.example")
                                        .header("X-CSRF-TOKEN", proof(actor.session))
                                        .contentType("application/json")
                                        .content(
                                                "{\"capability\":\""
                                                        + capability
                                                        + "\",\"resourceType\":\"PROJECT\",\"resourceId\":\""
                                                        + scope
                                                        + "\"}"))
                        .andExpect(status().isOk())
                        .andReturn());
    }

    private void candidate(
            tools.jackson.databind.JsonNode explanation, String path, String source) {
        assertThat(explanation.path("decision").stringValue()).isEqualTo("CANDIDATE");
        assertThat(explanation.path("evaluatedPath").stringValue()).isEqualTo(path);
        assertThat(explanation.path("scopeType").stringValue()).isEqualTo("PROJECT");
        assertThat(explanation.path("scopeId").stringValue()).isEqualTo(project.toString());
        var sources = new java.util.ArrayList<String>();
        for (var value : explanation.path("sources")) sources.add(value.stringValue());
        assertThat(sources).containsExactly(source);
    }

    private String base() {
        return "/api/v1/projects/" + project;
    }

    private String issueBody(String version) {
        return "{\"principalId\":\""
                + recipientId
                + "\",\"expectedManagementVersion\":\""
                + version
                + "\",\"expectedOwnerSetVersion\":\"0\",\"confirmed\":true}";
    }

    private tools.jackson.databind.JsonNode issue(String key) throws Exception {
        return data(
                mvc.perform(
                                command(
                                        owner,
                                        base() + "/member-invitations",
                                        issueBody("0"),
                                        key,
                                        "\"v0\""))
                        .andExpect(status().isOk())
                        .andReturn());
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder command(
            Login actor, String path, String body, String key, String match) throws Exception {
        var r =
                post(path)
                        .session(actor.session)
                        .header("Origin", "https://log.example")
                        .header("X-CSRF-TOKEN", proof(actor.session))
                        .header("Idempotency-Key", key)
                        .contentType("application/json")
                        .content(body);
        if (match != null) r.header("If-Match", match);
        return r;
    }

    private tools.jackson.databind.JsonNode data(org.springframework.test.web.servlet.MvcResult r)
            throws Exception {
        return json.readTree(r.getResponse().getContentAsString()).path("data");
    }

    private tools.jackson.databind.JsonNode governance() throws Exception {
        return data(
                mvc.perform(get(base() + "/governance").session(owner.session))
                        .andExpect(status().isOk())
                        .andReturn());
    }

    private String guard() throws Exception {
        var g = governance();
        return "\"managementVersion\":\""
                + g.path("managementVersion").stringValue()
                + "\",\"ownerSetVersion\":\""
                + g.path("ownerSetVersion").stringValue()
                + "\",\"confirmed\":true";
    }

    private String etag() throws Exception {
        return "\"v" + governance().path("managementVersion").stringValue() + "\"";
    }

    private UUID member(Login login) {
        UUID id = UUID.randomUUID();
        mapper.ensurePrincipal(
                new EntryMapper.Principal(
                        id, "https://auth.example", UUID.fromString(login.auth.getName()), false));
        mapper.insertProfile(id, Instant.now(), true);
        org.las.log.test.PeopleFixtures.ready(jdbc, id);
        return id;
    }

    private UUID createProject(UUID owner) {
        UUID id = UUID.randomUUID();
        jdbc.sql(
                        "INSERT INTO laslog.projects(project_id,name,visibility,created_at,updated_at) VALUES(:p,:name,'PROJECT_PRIVATE',now(),now())")
                .param("p", id)
                .param(
                        "name",
                        owner.equals(ownerId)
                                ? "BFF owned governance project"
                                : "BFF foreign governance project")
                .update();
        UUID saved = project;
        project = id;
        join(owner);
        project = saved;
        jdbc.sql(
                        "INSERT INTO laslog.project_owners(project_id,principal_id,established_at) VALUES(:p,:u,now())")
                .param("p", id)
                .param("u", owner)
                .update();
        return id;
    }

    private void join(UUID principal) {
        jdbc.sql(
                        "INSERT INTO laslog.project_memberships(membership_id,project_id,principal_id,joined_at) VALUES(:m,:p,:u,now())")
                .param("m", UUID.randomUUID())
                .param("p", project)
                .param("u", principal)
                .update();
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

    private static void fields(tools.jackson.databind.JsonNode node, String... expected) {
        var names = new java.util.HashSet<String>();
        node.propertyNames().forEach(names::add);
        assertThat(names).containsExactlyInAnyOrder(expected);
    }

    private static void receipt(tools.jackson.databind.JsonNode node) {
        fields(
                node,
                "operationId",
                "projectId",
                "action",
                "targetId",
                "outcome",
                "acceptedAt",
                "repeated",
                "notificationStatus");
        assertThat(node.path("notificationStatus").stringValue()).isEqualTo("INTENT_RECORDED");
    }

    private String proof(MockHttpSession session) throws Exception {
        var r =
                mvc.perform(get("/api/auth/csrf").session(session))
                        .andExpect(status().isOk())
                        .andReturn();
        return json.readTree(r.getResponse().getContentAsString()).path("token").stringValue();
    }

    record Login(
            MockHttpSession session,
            OAuth2AuthenticationToken auth,
            MockHttpServletRequest request) {}

    private Login login() throws Exception {
        var request = new MockHttpServletRequest();
        var auth =
                browser.login(request, new MockHttpServletResponse(), UUID.randomUUID(), "Fixture");
        return new Login((MockHttpSession) request.getSession(false), auth, request);
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class QueryFixture {
        final AtomicReference<SsoAccessState.Reason> reason =
                new AtomicReference<>(SsoAccessState.Reason.ACTIVE);
        final AtomicInteger version = new AtomicInteger(1);
        volatile boolean failure;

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
                                "entry-epoch",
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
