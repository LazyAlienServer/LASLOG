package org.las.log.platform.entry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.las.log.LasLogApplication;
import org.las.log.identity.bff.BrowserSessionAccess;
import org.las.log.platform.deletion.IndependentLedgerFixture;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.platform.governance.OperationsStatusRead;
import org.las.log.storage.ContentStorageOperations;
import org.las.log.time.TimeAuthority;
import org.las.sso.client.IndependentBrowserFixture;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.*;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.*;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.*;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(
        classes = {
            LasLogApplication.class,
            PrivateContentHttpIntegrationTest.Fixture.class,
            IndependentBrowserFixture.Configuration.class,
            AdminOperationsHttpIntegrationTest.SelectedStatusFixture.class
        },
        properties = {
            "laslog.sso.public-origin=https://operations.invalid",
            "laslog.gateway.login.profile-base-uri=https://profile.invalid/",
            "laslog.activity.enabled=true",
            "laslog.sso.reconciliation.enabled=false"
        })
@TestPropertySource(locations = "classpath:/human-browser.properties")
@AutoConfigureMockMvc
@Testcontainers
class AdminOperationsHttpIntegrationTest {
    private static final String EVENTS = "/api/v1/admin/audit/events";
    private static final String STATUS = "/api/v1/admin/operations/status";
    private static final String ISSUER = "https://auth.example";
    private static final String SELECT = "X-Fixture-Select-Database";

    @Container @ServiceConnection
    static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:18.4-alpine");

    @DynamicPropertySource
    static void fixture(DynamicPropertyRegistry props) {
        IndependentLedgerFixture.configure(PG, props);
    }

    @Autowired MockMvc mvc;
    @Autowired IndependentBrowserFixture browser;
    @Autowired EntryMapper entries;
    @Autowired JdbcClient jdbc;
    @Autowired TimeAuthority time;
    @Autowired ContentStorageOperations storage;
    private final JsonMapper json = JsonMapper.builder().build();

    @Test
    void requiresCurrentAuthorityAndPagesOnlyPermittedOrdinaryMetadata() throws Exception {
        browser.initializeEmptyStream();
        var admin = login(true);
        var subject = login(false);
        var selected =
                (OperationsStatusRead.Snapshot)
                        mvc.perform(get(STATUS).session(admin.session()).header(SELECT, "true"))
                                .andExpect(status().isOk())
                                .andReturn()
                                .getRequest()
                                .getAttribute(SELECT);
        assertThat(selected.database().evidence()).isEqualTo("QUALIFIED_DATABASE_READ");
        assertThat(selected.application()).isNull();
        assertThat(selected.storage()).isNull();
        assertThat(selected.transfer()).isNull();
        assertThat(selected.gateway()).isNull();
        assertThat(selected.delivery()).isNull();
        assertThat(selected.reconciliation()).isNull();
        assertThat(selected.process()).isNull();
        assertThat(selected.storageVolume()).isNull();
        assertThat(selected.execution()).isNull();
        mvc.perform(get(STATUS).session(subject.session()).header(SELECT, "true"))
                .andExpect(status().isForbidden());
        var gateway = UUID.randomUUID();
        jdbc.sql(
                        """
                        INSERT INTO laslog.gateway_service_principals(gateway_id,name,state,revision,credential_generation,
                          digest_key_id,credential_digest,created_at,updated_at) VALUES
                          (:id,'PRIVATE_GATEWAY_NAME','ACTIVE',0,1,'fixture',repeat('a',64),now(),now())
                        """)
                .param("id", gateway)
                .update();
        mvc.perform(get(STATUS).session(admin.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.gateway.check.state").value("DEGRADED"))
                .andExpect(jsonPath("$.data.gateway.fresh").value("0"))
                .andExpect(jsonPath("$.data.execution.pending").value(0))
                .andExpect(jsonPath("$.data.execution.lowerBound").value(false));
        UUID connection = UUID.randomUUID();
        jdbc.sql(
                        """
                        WITH native_row AS (
                          INSERT INTO laslog.gateway_native_connections(gateway_id,native_handle,created_at)
                          VALUES (:gateway,:connection,now()) RETURNING native_handle
                        ), attempt AS (
                          INSERT INTO laslog.gateway_login_attempts(attempt_id,gateway_id,native_handle,operation_id,
                            fingerprint,exact_name,name_key,client_protocol,effective_protocol,uuid_source,declared_uuid,
                            state,routing_method,selected_mode,decision_reason,issued_at,expires_at)
                          SELECT :connection,:gateway,native_handle,gen_random_uuid(),repeat('b',64),'OpsProbe','opsprobe',
                            764,764,'CLIENT',:identity,'REGISTERED','UUID_HINT','OFFLINE',
                            'UUID_PROFILE_MISMATCH',now(),now()+interval '5 minutes'
                          FROM native_row RETURNING attempt_id,native_handle
                        ), identity_link AS (
                          INSERT INTO laslog.minecraft_identity_links(link_id,mode,identity_uuid,principal_id,created_at,state)
                          VALUES (:connection,'OFFLINE',:identity,:principal,now(),'ACTIVE') RETURNING link_id
                        )
                        INSERT INTO laslog.gateway_game_connections(connection_id,gateway_id,native_handle,attempt_id,
                          operation_id,fingerprint,mode,effective_uuid,exact_name,confirmation_requirement,state,
                          state_version,created_at,expires_at,link_id,principal_id,confirmed_at,confirmed_sso_epoch)
                        SELECT :connection,:gateway,native_handle,attempt_id,gen_random_uuid(),repeat('c',64),'OFFLINE',
                          :identity,'OpsProbe','BIND_IDENTITY','IDENTITY_CONFIRMED',2,now(),
                          now()+interval '10 minutes',link_id,:principal,now(),'human-browser'
                        FROM attempt CROSS JOIN identity_link
                        """)
                .param("connection", connection)
                .param("gateway", gateway)
                .param("identity", admin.subject())
                .param("principal", admin.principal())
                .update();
        assertThat(
                        jdbc.sql(
                                        """
                        SELECT max(laslog.queue_gateway_execution(:connection,NULL,'PRIVATE_COMMAND_REASON',
                          'CONNECTION',gen_random_uuid())) FROM generate_series(1,1002)
                        """)
                                .param("connection", connection)
                                .query(Long.class)
                                .single())
                .isEqualTo(1002L);
        storage.sample();
        var acceptedAt = time.instant().truncatedTo(ChronoUnit.MICROS).atOffset(ZoneOffset.UTC);
        jdbc.sql(
                        """
                        INSERT INTO laslog.activity_gateway_sessions(gateway_id,process_generation,generation,
                          credential_generation,watermark,freshness_token,last_sequence,last_accepted_at,previous_token)
                        VALUES (:id,:process,gen_random_uuid(),1,:acceptedAt,gen_random_uuid(),1,:acceptedAt,gen_random_uuid())
                        """)
                .param("id", gateway)
                .param("process", time.generation())
                .param("acceptedAt", acceptedAt)
                .update();
        var reporting =
                mvc.perform(get(STATUS).session(admin.session()))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.data.gateway.check.state").value("CURRENT"))
                        .andExpect(jsonPath("$.data.gateway.expected").value("1"))
                        .andExpect(jsonPath("$.data.gateway.fresh").value("1"))
                        .andExpect(jsonPath("$.data.process.startedAt").isString())
                        .andExpect(jsonPath("$.data.process.uptimeMillis").isString())
                        .andExpect(jsonPath("$.data.process.buildVersion").isString())
                        .andExpect(jsonPath("$.data.databasePool.active").isNumber())
                        .andExpect(jsonPath("$.data.databasePool.limit").isNumber())
                        .andExpect(jsonPath("$.data.storageVolume.files").value("0"))
                        .andExpect(jsonPath("$.data.storageVolume.bytes").value("0"))
                        .andExpect(jsonPath("$.data.storageVolume.freeBytes").isString())
                        .andExpect(jsonPath("$.data.transfer.uploadRejected").value("0"))
                        .andExpect(jsonPath("$.data.transfer.downloadRejected").value("0"))
                        .andExpect(jsonPath("$.data.execution.pending").value(1001))
                        .andExpect(jsonPath("$.data.execution.lowerBound").value(true));
        assertThat(reporting.andReturn().getResponse().getContentAsString())
                .doesNotContain(
                        "PRIVATE_GATEWAY_NAME",
                        "PRIVATE_COMMAND_REASON",
                        gateway.toString(),
                        "${laslogBuildVersion}",
                        "credential",
                        "outbox");
        jdbc.sql(
                        """
                UPDATE laslog.gateway_service_principals SET credential_generation=2,revision=1,
                  credential_digest=repeat('b',64),updated_at=now() WHERE gateway_id=:id
                """)
                .param("id", gateway)
                .update();
        mvc.perform(get(STATUS).session(admin.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.gateway.check.state").value("DEGRADED"))
                .andExpect(jsonPath("$.data.gateway.fresh").value("0"));
        Instant until = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        Instant from = until.minusSeconds(3600);
        String ref = UUID.randomUUID().toString();
        UUID newest =
                event(
                        admin.subject(),
                        subject.principal(),
                        "PLATFORM_SUSPEND",
                        "SUCCEEDED",
                        until.minusSeconds(10),
                        until.plusSeconds(3000),
                        ref);
        UUID older =
                event(
                        admin.subject(),
                        subject.principal(),
                        "PLATFORM_ACCESS_CHANGE_ATTEMPT",
                        "DENIED",
                        until.minusSeconds(20),
                        until.plusSeconds(3000),
                        "unsafe trace 192.0.2.21");
        UUID investigator =
                event(
                        admin.subject(),
                        subject.principal(),
                        "POLL_PROTECTED_INVESTIGATED",
                        "SUCCEEDED",
                        until.minusSeconds(1),
                        until.plusSeconds(3000),
                        ref);
        UUID ballot =
                event(
                        subject.subject(),
                        UUID.randomUUID(),
                        "POLL_BALLOT_SUBMITTED",
                        "SUCCEEDED",
                        until.minusSeconds(2),
                        until.plusSeconds(3000),
                        ref);
        UUID withdrawn =
                event(
                        admin.subject(),
                        UUID.randomUUID(),
                        "ANNOUNCEMENT_HISTORY_FILE_READ",
                        "SUCCEEDED",
                        until.minusSeconds(3),
                        until.plusSeconds(3000),
                        ref);
        UUID expired =
                event(
                        admin.subject(),
                        subject.principal(),
                        "PLATFORM_DEMOTE",
                        "SUCCEEDED",
                        until.minusSeconds(30),
                        until.minusSeconds(25),
                        ref);
        UUID work = UUID.randomUUID();
        UUID workEvent =
                event(
                        subject.subject(),
                        work,
                        "WORK_PUBLISHED",
                        "SUCCEEDED",
                        until.minusSeconds(8),
                        until.plusSeconds(3000),
                        ref);
        event(
                subject.subject(),
                work,
                "WORK_ARCHIVED",
                "SUCCEEDED",
                until,
                until.plusSeconds(3000),
                ref);

        mvc.perform(get(STATUS)).andExpect(status().isUnauthorized());
        mvc.perform(get(STATUS).session(subject.session())).andExpect(status().isForbidden());
        mvc.perform(get(STATUS).session(admin.session()))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.data.database.evidence").value("QUALIFIED_DATABASE_READ"))
                .andExpect(jsonPath("$.data.storage.state").value("CURRENT"))
                .andExpect(jsonPath("$.data.reconciliation.state").value("DISABLED"))
                .andExpect(jsonPath("$.data.transfer.downloadLimit").value(32));
        mvc.perform(window(subject, from, until)).andExpect(status().isForbidden());
        mvc.perform(get(EVENTS + "/" + newest).session(subject.session()))
                .andExpect(status().isForbidden());
        mvc.perform(window(admin, from, until).param("targetId", subject.principal().toString()))
                .andExpect(status().isBadRequest());
        mvc.perform(window(admin, from, until).param("action", "POLL_PROTECTED_INVESTIGATED"))
                .andExpect(status().isBadRequest());
        var first =
                mvc.perform(
                                target(admin, from, until, subject)
                                        .param("limit", "1")
                                        .param("module", "PLATFORM"))
                        .andExpect(status().isOk())
                        .andExpect(header().string("Cache-Control", "no-store"))
                        .andExpect(jsonPath("$.data.items[0].id").value(newest.toString()))
                        .andExpect(
                                jsonPath("$.data.items[0].actorId")
                                        .value(admin.principal().toString()))
                        .andExpect(
                                jsonPath("$.data.items[0].target.id")
                                        .value(subject.principal().toString()));
        String cursor = cursor(first);
        mvc.perform(
                        target(admin, from, until, subject)
                                .param("limit", "1")
                                .param("module", "PLATFORM")
                                .param("cursor", cursor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].id").value(older.toString()));
        mvc.perform(
                        target(admin, from, until, subject)
                                .param("limit", "1")
                                .param("module", "PLATFORM")
                                .param("outcome", "DENIED")
                                .param("cursor", cursor))
                .andExpect(status().isBadRequest());
        mvc.perform(
                        window(admin, from, until)
                                .param("actorId", subject.principal().toString())
                                .param("targetKind", "WORK")
                                .param("targetId", work.toString())
                                .param("outcome", "SUCCEEDED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(1))
                .andExpect(jsonPath("$.data.items[0].id").value(workEvent.toString()));
        var detail =
                mvc.perform(get(EVENTS + "/" + newest).session(admin.session()))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.data.event.outcome").value("SUCCEEDED"))
                        .andExpect(jsonPath("$.data.requestId").value(ref));
        assertThat(detail.andReturn().getResponse().getContentAsString())
                .doesNotContain("PRIVATE_REASON", "192.0.2.21", ISSUER, admin.subject().toString());
        mvc.perform(get(EVENTS + "/" + older).session(admin.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.requestId").doesNotExist());
        for (UUID hidden : new UUID[] {investigator, ballot, withdrawn, expired}) {
            mvc.perform(get(EVENTS + "/" + hidden).session(admin.session()))
                    .andExpect(status().isNotFound());
        }

        jdbc.sql("UPDATE laslog.platform_principals SET terminal=true WHERE principal_id=:id")
                .param("id", subject.principal())
                .update();
        mvc.perform(target(admin, from, until, subject))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items").isEmpty());
        mvc.perform(get(EVENTS + "/" + workEvent).session(admin.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.event.actorId").doesNotExist());

        // A selective filter must advance even through a full empty candidate batch.
        jdbc.sql(
                        """
                INSERT INTO laslog.platform_audit_events(event_id,actor_issuer,actor_subject,action,target_id,outcome,reason,request_id,occurred_at,retain_until)
                SELECT gen_random_uuid(),:issuer,:subject,'WORK_CONTENT_UPDATED',gen_random_uuid(),'SUCCEEDED','PRIVATE_REASON','legacy',
                       :at::timestamptz - n*interval '1 microsecond',:retain FROM generate_series(1,520) n
                """)
                .param("issuer", ISSUER)
                .param("subject", admin.subject())
                .param("at", until.minusSeconds(5).toString())
                .param("retain", OffsetDateTime.ofInstant(until.plusSeconds(3000), ZoneOffset.UTC))
                .update();
        var sparse =
                mvc.perform(
                                window(admin, from, until)
                                        .param("targetKind", "WORK")
                                        .param("targetId", work.toString()))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.data.items").isEmpty());
        mvc.perform(
                        window(admin, from, until)
                                .param("targetKind", "WORK")
                                .param("targetId", work.toString())
                                .param("cursor", cursor(sparse)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].id").value(workEvent.toString()));
        jdbc.sql("UPDATE laslog.platform_administrators SET active=false WHERE principal_id=:id")
                .param("id", admin.principal())
                .update();
        mvc.perform(get(STATUS).session(admin.session())).andExpect(status().isForbidden());
        mvc.perform(get(EVENTS + "/" + newest).session(admin.session()))
                .andExpect(status().isForbidden());
        mvc.perform(
                        target(admin, from, until, subject)
                                .param("limit", "1")
                                .param("module", "PLATFORM")
                                .param("cursor", cursor))
                .andExpect(status().isForbidden());
    }

    private String cursor(ResultActions action) throws Exception {
        String value =
                json.readTree(action.andReturn().getResponse().getContentAsString())
                        .path("data")
                        .path("nextCursor")
                        .stringValue();
        assertThat(value).isNotBlank();
        return value;
    }

    private MockHttpServletRequestBuilder window(Login actor, Instant from, Instant until) {
        return get(EVENTS)
                .session(actor.session())
                .param("fromAt", from.toString())
                .param("untilAt", until.toString());
    }

    private MockHttpServletRequestBuilder target(
            Login actor, Instant from, Instant until, Login subject) {
        return window(actor, from, until)
                .param("targetKind", "MEMBER")
                .param("targetId", subject.principal().toString());
    }

    private UUID event(
            UUID subject,
            UUID target,
            String action,
            String outcome,
            Instant at,
            Instant retain,
            String request) {
        var id = UUID.randomUUID();
        jdbc.sql(
                        """
                    INSERT INTO laslog.platform_audit_events(event_id,actor_issuer,actor_subject,action,target_id,outcome,reason,request_id,occurred_at,retain_until)
                    VALUES(:id,:issuer,:subject,:action,:target,:outcome,'PRIVATE_REASON',:request,:at,:retain)
                    """)
                .param("id", id)
                .param("issuer", ISSUER)
                .param("subject", subject)
                .param("action", action)
                .param("target", target)
                .param("outcome", outcome)
                .param("request", request)
                .param("at", OffsetDateTime.ofInstant(at, ZoneOffset.UTC))
                .param("retain", OffsetDateTime.ofInstant(retain, ZoneOffset.UTC))
                .update();
        return id;
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class SelectedStatusFixture {
        @Bean
        WebMvcConfigurer selectedOperationsRead(
                OperationsStatusRead reader, BrowserSessionAccess sessions) {
            return new WebMvcConfigurer() {
                @Override
                public void addInterceptors(InterceptorRegistry registry) {
                    registry.addInterceptor(
                                    new HandlerInterceptor() {
                                        @Override
                                        public boolean preHandle(
                                                HttpServletRequest request,
                                                HttpServletResponse response,
                                                Object handler) {
                                            if ("true".equals(request.getHeader(SELECT))) {
                                                var actor =
                                                        sessions.actor(
                                                                request,
                                                                SecurityContextHolder.getContext()
                                                                        .getAuthentication());
                                                request.setAttribute(
                                                        SELECT,
                                                        reader.read(
                                                                actor,
                                                                Set.of(
                                                                        OperationsStatusRead.Section
                                                                                .DATABASE)));
                                            }
                                            return true;
                                        }
                                    })
                            .addPathPatterns(STATUS);
                }
            };
        }
    }

    private record Login(UUID subject, UUID principal, MockHttpSession session) {}

    private Login login(boolean admin) throws Exception {
        var request = new MockHttpServletRequest();
        var subject = UUID.randomUUID();
        browser.login(request, new MockHttpServletResponse(), subject, "Operations fixture");
        var session = (MockHttpSession) request.getSession(false);
        var principal = UUID.randomUUID();
        entries.ensurePrincipal(new EntryMapper.Principal(principal, ISSUER, subject, false));
        entries.insertProfile(principal, Instant.now(), true);
        org.las.log.test.PeopleFixtures.ready(jdbc, principal);
        if (admin) {
            jdbc.sql(
                            "INSERT INTO laslog.platform_administrators(principal_id,active,established_at) VALUES(:id,true,now())")
                    .param("id", principal)
                    .update();
            jdbc.sql("UPDATE laslog.platform_authority_gate SET initialized=true").update();
        }
        return new Login(subject, principal, session);
    }
}
