package org.las.log.gateway.admission;

import static org.assertj.core.api.Assertions.*;

import java.net.*;
import java.net.http.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import org.junit.jupiter.api.*;
import org.las.log.LasLogApplication;
import org.las.log.api.*;
import org.las.log.gateway.*;
import org.las.log.gateway.binding.infrastructure.MinecraftBindingMapper;
import org.las.log.gateway.infrastructure.GatewayMapper;
import org.las.log.gateway.login.GatewayLoginCleanup;
import org.las.log.gateway.login.GatewayLoginService;
import org.las.log.gateway.login.GatewayNativeTermination;
import org.las.log.gateway.login.infrastructure.GatewayLoginMapper;
import org.las.log.identity.access.*;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.server.infrastructure.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.*;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.*;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Actual authenticated HTTP/PG/current source projection. Identity and grants are explicit test
 * fixtures.
 */
@SpringBootTest(
        classes = {LasLogApplication.class, GatewayAdmissionIntegrationTest.Fixture.class},
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
            "laslog.gateway.enabled=true",
            "laslog.gateway.active-digest-key-id=fixture",
            "laslog.gateway.digest-keys.fixture=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
            "laslog.gateway.development-loopback-http=true",
            "laslog.gateway.login.enabled=true",
            "laslog.gateway.login.profile-base-uri=https://profile.invalid/",
            "laslog.gateway.login.profile-timeout=PT1S",
            "laslog.gateway.login.profile-validity=PT5M",
            "laslog.gateway.login.attempt-validity=PT5M",
            "laslog.gateway.login.pending-connection-validity=PT10M",
            "laslog.gateway.login.maximum-profile-concurrency=2",
            "laslog.gateway.login.maximum-open-connections=16",
            "laslog.gateway.login.maintenance-interval=PT1H",
            "laslog.gateway.login.maintenance-batch=100",
            "laslog.sso.public-origin=https://log.example",
            "laslog.gateway.binding.enabled=true",
            "laslog.gateway.binding.active-digest-key-id=fixture",
            "laslog.gateway.binding.digest-keys.fixture=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
            "laslog.gateway.binding.minimum-replacement-interval=PT0.001S",
            "laslog.gateway.binding.maximum-challenges-per-connection=10",
            "laslog.gateway.admission.enabled=true",
            "laslog.gateway.admission.decision-validity=PT2S",
            "laslog.gateway.admission.maximum-operations-per-connection=100",
            "laslog.gateway.execution.enabled=true",
            "laslog.gateway.execution.maximum-wait=PT0.5S",
            "laslog.gateway.execution.check-interval=PT0.01S",
            "laslog.gateway.execution.maximum-concurrent-polls=2",
            "laslog.gateway.execution.maximum-batch=10"
        })
@Testcontainers(disabledWithoutDocker = true)
@org.springframework.test.annotation.DirtiesContext(
        classMode =
                org.springframework.test.annotation.DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class GatewayAdmissionIntegrationTest {
    @Container @ServiceConnection
    static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:18.4-alpine");

    @Autowired JdbcClient jdbc;
    @Autowired GatewayAdmissionService service;
    @Autowired GatewayLoginService lifecycle;
    @Autowired GatewayNativeTermination termination;
    @Autowired GatewayLoginCleanup cleanup;
    @Autowired GatewayLoginMapper login;
    @Autowired MinecraftBindingMapper links;
    @Autowired org.las.log.gateway.execution.GameExecutionQuery executions;
    @Autowired GatewayMapper gateways;
    @Autowired GatewayCredentials credentials;
    @Autowired GatewayServiceIdentity identities;
    @Autowired EntryMapper entry;
    @Autowired ServerMapper servers;
    @Autowired WhitelistReviewMapper entitlements;
    @Autowired BanMapper bans;
    @Autowired SsoAccessObservationService access;
    @Autowired MutableClock clock;
    @Autowired Fixture fixture;
    @Autowired PlatformTransactionManager transactions;
    @Autowired org.las.log.gateway.execution.GatewayExecutionService execution;
    @Autowired org.las.log.gateway.GatewayEndpointService endpointService;
    @Autowired org.las.log.gateway.infrastructure.GatewayEndpointMapper endpointMapper;
    @Autowired org.las.log.platform.governance.infrastructure.GovernanceMapper governance;
    @Autowired org.las.log.authorization.AuthorizationSubjects facts;
    @Autowired WhitelistApplicationMapper applications;
    @Autowired EntitlementGovernanceMapper endings;
    @LocalServerPort int port;
    UUID principal, subject, gateway, target, other;
    String credential;
    GatewayServiceIdentity.Proof proof;
    Instant time;
    HttpClient http;
    final JsonMapper json = JsonMapper.builder().build();

    @BeforeEach
    void setup() {
        jdbc.sql(
                        "TRUNCATE laslog.gateway_endpoint_admission_keys,laslog.gateway_endpoints,laslog.gateway_endpoint_inventories")
                .update();
        time = clock.instant();
        fixture.unavailable.set(false);
        fixture.denied.set(false);
        // Match maintain_activity: session rows before live arrivals, including when collection is
        // off.
        jdbc.sql(
                        "TRUNCATE laslog.activity_gateway_sessions,laslog.activity_live_arrivals,laslog.gateway_endpoint_admission_keys,laslog.gateway_endpoints,laslog.gateway_endpoint_inventories,laslog.gateway_execution_ack_context,laslog.gateway_execution_commands,laslog.gateway_execution_heads,laslog.gateway_admission_decisions,laslog.gateway_admission_operation_keys,laslog.minecraft_challenge_confirmations,laslog.minecraft_binding_challenges,laslog.minecraft_identity_links,laslog.gateway_game_connections,laslog.gateway_native_observations,laslog.gateway_login_attempts,laslog.gateway_login_operations,laslog.gateway_login_receipts,laslog.gateway_private_purge_context,laslog.gateway_native_connections,laslog.gateway_server_scopes,laslog.gateway_mutation_receipts,laslog.gateway_service_principals,laslog.minecraft_name_routes,laslog.minecraft_retry_windows,laslog.gateway_login_clock")
                .update();
        jdbc.sql("INSERT INTO laslog.gateway_login_clock VALUES(true,'1970-01-01T00:00:00Z')")
                .update();
        jdbc.sql("UPDATE laslog.platform_authority_gate SET initialized=true").update();
        principal = UUID.randomUUID();
        subject = UUID.randomUUID();
        entry.ensurePrincipal(
                new EntryMapper.Principal(principal, "https://auth.example", subject, false));
        entry.insertProfile(principal, time, true);
        target = server();
        other = server();
        gateway = UUID.randomUUID();
        var secret = credentials.issue(gateway);
        credential = secret.token();
        gateways.insert(
                new GatewayMapper.Row(
                        gateway,
                        "Admission fixture",
                        "ACTIVE",
                        0,
                        1,
                        secret.keyId(),
                        secret.digest(),
                        time,
                        time,
                        null));
        gateways.addScope(gateway, target);
        gateways.addScope(gateway, other);
        proof = identities.authenticate(credential);
        http =
                HttpClient.newBuilder()
                        .connectTimeout(Duration.ofSeconds(2))
                        .followRedirects(HttpClient.Redirect.NEVER)
                        .build();
    }

    @AfterEach
    void stop() {
        http.shutdownNow();
    }

    @Test
    void endpointDiscoveryResolvesOnlyBoundCurrentOwnedTargetAndNeverInheritsLegacyUuidScope()
            throws Exception {
        var inventory =
                endpointService.synchronize(
                        proof,
                        "0",
                        List.of(
                                new org.las.log.gateway.GatewayEndpointService.Discovered(
                                        "game", "127.0.0.1", 25566)));
        assertThat(inventory.endpoints()).hasSize(1);
        assertThat(inventory.endpoints().getFirst().serverId()).isNull();
        UUID connection = connection(true, "UUID_HINT");
        grant(target, null, "MEMBER");
        var input = new GatewayAdmissionService.Request(UUID.randomUUID(), 1, null, "game", 0L);
        assertThat(post(connection, input).statusCode()).isEqualTo(404);
        var row = endpointMapper.get(gateway, "game");
        endpointMapper.update(
                new org.las.log.gateway.infrastructure.GatewayEndpointMapper.Endpoint(
                        row.id(),
                        gateway,
                        "game",
                        row.address(),
                        row.port(),
                        true,
                        1,
                        target,
                        row.updatedAt()));
        var valid = new GatewayAdmissionService.Request(UUID.randomUUID(), 1, null, "game", 1L);
        var response = post(connection, valid);
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        assertThat(data(response).get("targetServerId").stringValue()).isEqualTo(target.toString());
        assertThat(data(response).get("targetServerName").stringValue()).isEqualTo("game");
        assertThat(data(post(connection, valid))).isEqualTo(data(response));
        assertThat(post(connection, request(2, target)).statusCode()).isEqualTo(400);
        assertThat(
                        post(
                                        connection,
                                        new GatewayAdmissionService.Request(
                                                UUID.randomUUID(), 2, null, "game", 0L))
                                .statusCode())
                .isEqualTo(412);
        endpointService.synchronize(proof, inventory.revision(), List.of());
        assertThat(post(connection, valid).statusCode()).isEqualTo(404);
        assertThat(commandReasons()).contains("ENDPOINT_CHANGED");
    }

    @Test
    void
            inventoryCasRejectsStaleSnapshotsAndMalformedOwnershipAndReappearancePreservesEndpointIdentity() {
        var first =
                endpointService.synchronize(
                        proof,
                        "0",
                        List.of(
                                new org.las.log.gateway.GatewayEndpointService.Discovered(
                                        "game", "localhost", 25566)));
        var endpoint = first.endpoints().getFirst();
        assertThatThrownBy(() -> endpointService.synchronize(proof, "0", List.of()))
                .isInstanceOf(ApiException.class);
        assertThat(
                        endpointService
                                .synchronize(
                                        proof,
                                        first.revision(),
                                        List.of(
                                                new org.las.log.gateway.GatewayEndpointService
                                                        .Discovered("game", "localhost", 25566)))
                                .revision())
                .isEqualTo(first.revision());
        var absent = endpointService.synchronize(proof, first.revision(), List.of());
        var back =
                endpointService.synchronize(
                        proof,
                        absent.revision(),
                        List.of(
                                new org.las.log.gateway.GatewayEndpointService.Discovered(
                                        "game", "localhost", 25567)));
        assertThat(back.endpoints().getFirst().endpointId()).isEqualTo(endpoint.endpointId());
        assertThat(back.endpoints().getFirst().revision()).isEqualTo("2");
        assertThatThrownBy(
                        () ->
                                endpointService.synchronize(
                                        proof,
                                        back.revision(),
                                        List.of(
                                                new org.las.log.gateway.GatewayEndpointService
                                                        .Discovered("../bad", "localhost", 25566))))
                .isInstanceOf(ApiException.class);
        assertThatThrownBy(
                        () ->
                                endpointService.synchronize(
                                        proof,
                                        back.revision(),
                                        List.of(
                                                new org.las.log.gateway.GatewayEndpointService
                                                        .Discovered("game", "localhost", 25566),
                                                new org.las.log.gateway.GatewayEndpointService
                                                        .Discovered("game", "localhost", 25567))))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void confirmedOfflineConnectionAdmitsDirectlyAndEachTargetGetsItsOwnCurrentDecision()
            throws Exception {
        UUID connection = connection(true, "UUID_HINT"), grant = grant(target, null, "MEMBER");
        var request = request(1, target);
        var response = post(connection, request);
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        var allowed = data(response);
        assertThat(allowed.get("decision").stringValue()).isEqualTo("ALLOW");
        assertThat(allowed.toString()).doesNotContain("joinPass", subject.toString());
        assertThat(lifecycle.read(proof, connection, UUID.randomUUID()).offlineSessionReady())
                .isTrue();
        var denied = data(post(connection, request(2, other)));
        assertThat(denied.get("reasonCode").stringValue()).isEqualTo("WHITELIST_REQUIRED");
        assertThat(login.connection(connection).state()).isEqualTo("IDENTITY_CONFIRMED");
        assertThat(entitlements.entitlement(grant).state()).isEqualTo("ACTIVE");
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM information_schema.tables WHERE table_schema='laslog' AND table_name LIKE '%join_pass%'")
                                .query(Long.class)
                                .single())
                .isZero();
    }

    @Test
    void confirmedConnectionCanTransferAfterPendingDeadlineButUnconfirmedConnectionExpires()
            throws Exception {
        UUID confirmed = connection(true, "UUID_HINT"), pending = connection(false, "UUID_HINT");
        grant(target, null, "MEMBER");
        grant(other, null, "MEMBER");
        assertThat(data(post(confirmed, request(1, target))).get("decision").stringValue())
                .isEqualTo("ALLOW");

        clock.advance(Duration.ofMinutes(10));
        cleanup.maintain(100);
        assertThat(lifecycle.read(proof, pending, UUID.randomUUID()).state()).isEqualTo("ENDED");
        var retained = lifecycle.read(proof, confirmed, UUID.randomUUID());
        assertThat(retained.state()).isEqualTo("IDENTITY_CONFIRMED");
        assertThat(retained.expiresAt()).isEqualTo(time.plus(Duration.ofMinutes(10)));
        assertThat(data(poll(0)).get("commands").size()).isZero();
        var transfer = post(confirmed, request(2, other));
        assertThat(transfer.statusCode()).as(transfer.body()).isEqualTo(200);
        assertThat(data(transfer).get("decision").stringValue()).isEqualTo("ALLOW");
    }

    @Test
    void unconfirmedConnectionCannotUseEntitlementAsIdentityConfirmation() throws Exception {
        UUID connection = connection(false, "UUID_HINT");
        grant(target, null, "MEMBER");
        assertThat(data(post(connection, request(1, target))).get("reasonCode").stringValue())
                .isEqualTo("IDENTITY_CONFIRMATION_REQUIRED");
        assertThat(lifecycle.read(proof, connection, UUID.randomUUID()).offlineSessionReady())
                .isFalse();
    }

    @Test
    void exactReplayNeverExtendsDeadlineAndAChangedBodyOrOlderSequenceCannotReuseIt()
            throws Exception {
        UUID connection = connection(true, "UUID_HINT");
        grant(target, null, "MEMBER");
        var request = request(1, target);
        var first = data(post(connection, request));
        clock.advance(Duration.ofMillis(100));
        assertThat(data(post(connection, request))).isEqualTo(first);
        assertThat(
                        post(
                                        connection,
                                        new GatewayAdmissionService.Request(
                                                request.transferId(), 1, other))
                                .statusCode())
                .isEqualTo(409);
        assertThat(post(connection, request(2, other)).statusCode()).isEqualTo(200);
        assertThat(post(connection, request).statusCode()).isEqualTo(409);
    }

    @Test
    void expiredAllowIsNotRefreshedButNewTransferReevaluates() throws Exception {
        UUID connection = connection(true, "UUID_HINT");
        grant(target, null, "MEMBER");
        var request = request(1, target);
        assertThat(post(connection, request).statusCode()).isEqualTo(200);
        clock.advance(Duration.ofSeconds(2));
        var response = post(connection, request);
        assertThat(code(response)).isEqualTo("ADMISSION_NO_LONGER_VALID");
        assertThat(data(post(connection, request(2, target))).get("decision").stringValue())
                .isEqualTo("ALLOW");
    }

    @Test
    void sourceExpiryCapsDecisionAndStoredActiveButExpiredSourceCannotAllow() throws Exception {
        UUID connection = connection(true, "UUID_HINT");
        grant(target, time.plusSeconds(1), "MEMBER");
        var request = request(1, target);
        assertThat(data(post(connection, request)).get("expiresAt").stringValue())
                .isEqualTo(time.plusSeconds(1).toString());
        clock.advance(Duration.ofSeconds(1));
        assertThat(code(post(connection, request))).isEqualTo("ADMISSION_NO_LONGER_VALID");
        assertThat(data(post(connection, request(2, target))).get("reasonCode").stringValue())
                .isEqualTo("WHITELIST_REQUIRED");
    }

    @Test
    void banArchiveAndSourceReductionInvalidateAllowReplay() throws Exception {
        UUID connection = connection(true, "UUID_HINT");
        grant(target, null, "MEMBER");
        var request = request(1, target);
        post(connection, request);
        UUID moderator = UUID.randomUUID();
        entry.ensurePrincipal(
                new EntryMapper.Principal(
                        moderator, "https://auth.example", UUID.randomUUID(), false));
        entry.insertProfile(moderator, time, true);
        bans.insertBan(
                new BanMapper.Ban(
                        UUID.randomUUID(),
                        principal,
                        target,
                        moderator,
                        "fixture ban",
                        time,
                        null,
                        "ACTIVE",
                        0,
                        null,
                        null,
                        null,
                        "CHANNEL_UNAVAILABLE"));
        assertThat(code(post(connection, request))).isEqualTo("ADMISSION_NO_LONGER_VALID");
        assertThat(data(post(connection, request(2, target))).get("reasonCode").stringValue())
                .isEqualTo("SERVER_BANNED");
        jdbc.sql(
                        "UPDATE laslog.managed_servers SET state='ARCHIVED',revision=revision+1 WHERE server_id=:id")
                .param("id", target)
                .update();
        assertThat(data(post(connection, request(3, target))).get("reasonCode").stringValue())
                .isEqualTo("SERVER_INACTIVE");
    }

    @Test
    void multipleIndependentSourcesPreserveAccessAfterOnlyOneEnds() throws Exception {
        UUID connection = connection(true, "UUID_HINT");
        grant(target, time.plusSeconds(1), "MEMBER");
        grant(target, null, "MEMBER");
        post(connection, request(1, target));
        clock.advance(Duration.ofSeconds(1));
        assertThat(data(post(connection, request(2, target))).get("decision").stringValue())
                .isEqualTo("ALLOW");
    }

    @Test
    void visitorSourceRequiresCurrentQualificationAndItsExpiryCannotBeBypassed() throws Exception {
        jdbc.sql(
                        "UPDATE laslog.platform_profiles SET member=false,revision=revision+1 WHERE principal_id=:id")
                .param("id", principal)
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.visitor_access_assignments VALUES(:id,:p,'server.access.qualify','SERVER',:s,:time,:until,'ACTIVE',0,NULL)")
                .param("id", UUID.randomUUID())
                .param("p", principal)
                .param("s", target)
                .param("time", time.atOffset(ZoneOffset.UTC))
                .param("until", time.plusSeconds(1).atOffset(ZoneOffset.UTC))
                .update();
        grant(target, null, "VISITOR");
        UUID connection = connection(true, "UUID_HINT");
        assertThat(data(post(connection, request(1, target))).get("decision").stringValue())
                .isEqualTo("ALLOW");
        clock.advance(Duration.ofSeconds(1));
        assertThat(data(post(connection, request(2, target))).get("reasonCode").stringValue())
                .isEqualTo("VISITOR_ACCESS_ENDED");
    }

    @Test
    void currentGatewayScopeAndExactRecordOwnerAreRequiredBeforeReplay() throws Exception {
        UUID connection = connection(true, "UUID_HINT");
        grant(target, null, "MEMBER");
        var request = request(1, target);
        post(connection, request);
        new TransactionTemplate(transactions)
                .execute(
                        status -> {
                            entry.exclusiveGate();
                            gateways.clearScopes(gateway);
                            gateways.advance(gateway, clock.instant());
                            return null;
                        });
        assertThat(post(connection, request).statusCode()).isEqualTo(403);
        UUID second = UUID.randomUUID();
        var secret = credentials.issue(second);
        gateways.insert(
                new GatewayMapper.Row(
                        second,
                        "Other fixture",
                        "ACTIVE",
                        0,
                        1,
                        secret.keyId(),
                        secret.digest(),
                        time,
                        time,
                        null));
        String previous = credential;
        credential = secret.token();
        try {
            assertThat(post(connection, request).statusCode()).isEqualTo(404);
        } finally {
            credential = previous;
        }
    }

    @Test
    void nativeCloseLinkReleaseAndTrustedSsoDenialNeverReuseConfirmedAuthority() throws Exception {
        UUID connection = connection(true, "UUID_HINT");
        grant(target, null, "MEMBER");
        var request = request(1, target);
        post(connection, request);
        var row = login.connection(connection);
        termination.endNative(
                proof,
                row.handle(),
                new org.las.log.gateway.login.LoginProtocol.NativeEndRequest(
                        UUID.randomUUID(), "NATIVE_CHANNEL_CLOSED", null, null, null, null));
        assertThat(post(connection, request).statusCode()).isEqualTo(409);
        UUID fresh = connection(true, "UUID_HINT");
        fixture.denied.set(true);
        access.refresh(subject);
        assertThat(login.connection(fresh).state()).isEqualTo("ENDED");
        assertThat(post(fresh, request(1, target)).statusCode()).isEqualTo(409);
    }

    @Test
    void missingCurrentSsoEvidenceFailsUnavailableWithoutInventingDenial() throws Exception {
        UUID connection = connection(true, "UUID_HINT");
        grant(target, null, "MEMBER");
        clock.advance(Duration.ofSeconds(60));
        fixture.unavailable.set(true);
        assertThat(post(connection, request(1, target)).statusCode()).isEqualTo(503);
        assertThat(login.connection(connection).state()).isEqualTo("IDENTITY_CONFIRMED");
        assertThat(count("gateway_admission_operation_keys")).isZero();
    }

    @Test
    void releasedLinkCannotReuseAFormerOwnersConfirmationOrAllow() throws Exception {
        UUID connection = connection(true, "UUID_HINT");
        grant(target, null, "MEMBER");
        var request = request(1, target);
        post(connection, request);
        jdbc.sql(
                        "UPDATE laslog.minecraft_identity_links SET state='RELEASED',ended_at=:time WHERE principal_id=:id AND state='ACTIVE'")
                .param("time", time.atOffset(ZoneOffset.UTC))
                .param("id", principal)
                .update();
        assertThat(code(post(connection, request))).isEqualTo("IDENTITY_UNAVAILABLE");
        assertThat(post(connection, request(2, target)).statusCode()).isEqualTo(409);
        assertThat(count("gateway_admission_decisions")).isOne();
    }

    @Test
    void strictHttpRefusesPassIdentityFieldsCoercionAndMismatchedKeys() throws Exception {
        UUID connection = connection(true, "UUID_HINT");
        var request = request(1, target);
        String body = json.writeValueAsString(request);
        for (String invalid :
                List.of(
                        body.replace("\"transferSequence\":1", "\"transferSequence\":\"1\""),
                        body.replace("\"transferSequence\":1", "\"transferSequence\":1.0"),
                        body.replace(
                                "\"targetServerId\":",
                                "\"joinPass\":\"old-ticket\",\"targetServerId\":"),
                        body + " {}"))
            assertThat(raw(connection, invalid, request.transferId().toString()).statusCode())
                    .isEqualTo(400);
        assertThat(raw(connection, body, UUID.randomUUID().toString()).statusCode()).isEqualTo(400);
        assertThat(count("gateway_admission_operation_keys")).isZero();
    }

    @Test
    void concurrentExactHttpRequestsCommitOneImmutableDecision() throws Exception {
        UUID connection = connection(true, "UUID_HINT");
        grant(target, null, "MEMBER");
        var request = request(1, target);
        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            Callable<JsonNode> work =
                    () -> {
                        start.await();
                        var response = post(connection, request);
                        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
                        return data(response);
                    };
            var one = pool.submit(work);
            var two = pool.submit(work);
            start.countDown();
            assertThat(one.get(8, TimeUnit.SECONDS)).isEqualTo(two.get(8, TimeUnit.SECONDS));
        }
        assertThat(count("gateway_admission_decisions")).isOne();
        assertThatThrownBy(
                        () ->
                                jdbc.sql(
                                                "UPDATE laslog.gateway_admission_decisions SET expires_at=expires_at+interval '1 second'")
                                        .update())
                .isInstanceOf(RuntimeException.class);
    }

    @Test
    void finalSqlWaitPastDecisionDeadlineRollsBackBothReceiptAndNonreuseKey() throws Exception {
        UUID connection = connection(true, "UUID_HINT");
        grant(target, null, "MEMBER");
        var request = request(1, target);
        jdbc.sql(
                        "CREATE FUNCTION laslog.fixture_admission_wait() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN PERFORM pg_advisory_xact_lock(190040); RETURN NEW; END $$")
                .update();
        jdbc.sql(
                        "CREATE TRIGGER fixture_admission_wait AFTER INSERT ON laslog.gateway_admission_decisions FOR EACH ROW EXECUTE FUNCTION laslog.fixture_admission_wait()")
                .update();
        try (var c = PG.createConnection("")) {
            c.setAutoCommit(false);
            c.createStatement().executeQuery("SELECT pg_advisory_xact_lock(190040)");
            try (var pool = Executors.newSingleThreadExecutor()) {
                var pending =
                        pool.submit(
                                () -> {
                                    try {
                                        service.evaluate(proof, connection, request);
                                        return (ApiErrorCode) null;
                                    } catch (ApiException refused) {
                                        return refused.code();
                                    }
                                });
                try {
                    org.awaitility.Awaitility.await()
                            .atMost(Duration.ofSeconds(5))
                            .until(
                                    () ->
                                            jdbc.sql(
                                                            "SELECT EXISTS(SELECT 1 FROM pg_stat_activity WHERE wait_event_type='Lock' AND query LIKE '%INSERT INTO laslog.gateway_admission_decisions%')")
                                                    .query(Boolean.class)
                                                    .single());
                    clock.advance(Duration.ofSeconds(2));
                } finally {
                    c.commit();
                }
                assertThat(pending.get(8, TimeUnit.SECONDS))
                        .isEqualTo(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
            }
        } finally {
            jdbc.sql("DROP TRIGGER fixture_admission_wait ON laslog.gateway_admission_decisions")
                    .update();
            jdbc.sql("DROP FUNCTION laslog.fixture_admission_wait()").update();
        }
        assertThat(count("gateway_admission_decisions")).isZero();
        assertThat(count("gateway_admission_operation_keys")).isZero();
        clock.advance(Duration.ofMillis(-1));
        assertThat(data(post(connection, request)).get("decision").stringValue())
                .isEqualTo("ALLOW");
    }

    @Test
    void silentlySkippedDecisionInsertCannotReturnAllow() throws Exception {
        UUID connection = connection(true, "UUID_HINT");
        grant(target, null, "MEMBER");
        jdbc.sql(
                        "CREATE FUNCTION laslog.fixture_skip_admission() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RETURN NULL; END $$")
                .update();
        jdbc.sql(
                        "CREATE TRIGGER fixture_skip_admission BEFORE INSERT ON laslog.gateway_admission_decisions FOR EACH ROW EXECUTE FUNCTION laslog.fixture_skip_admission()")
                .update();
        try {
            assertThat(post(connection, request(1, target)).statusCode()).isEqualTo(503);
        } finally {
            jdbc.sql("DROP TRIGGER fixture_skip_admission ON laslog.gateway_admission_decisions")
                    .update();
            jdbc.sql("DROP FUNCTION laslog.fixture_skip_admission()").update();
        }
        assertThat(count("gateway_admission_operation_keys")).isZero();
    }

    @Test
    void controlledNinetyDayConnectionPurgeErasesDecisionDetailsButKeepsKeyFence()
            throws Exception {
        UUID connection = connection(true, "UUID_HINT");
        grant(target, null, "MEMBER");
        var request = request(1, target);
        post(connection, request);
        var row = login.connection(connection);
        termination.endNative(
                proof,
                row.handle(),
                new org.las.log.gateway.login.LoginProtocol.NativeEndRequest(
                        UUID.randomUUID(), "NATIVE_CHANNEL_CLOSED", null, null, null, null));
        assertThatThrownBy(
                        () -> jdbc.sql("DELETE FROM laslog.gateway_admission_decisions").update())
                .isInstanceOf(RuntimeException.class);
        clock.advance(Duration.ofDays(90));
        cleanup.maintain(100);
        assertThat(count("gateway_admission_decisions")).isZero();
        assertThat(count("gateway_admission_operation_keys")).isOne();
        assertThat(login.connection(connection)).isNull();
    }

    @Test
    void rootPurgeExplicitlyOwnsAdmissionDetailsAndPreservesGlobalOperationTombstones()
            throws Exception {
        UUID connection = connection(true, "UUID_HINT");
        grant(target, null, "MEMBER");
        post(connection, request(1, target));
        jdbc.sql("INSERT INTO laslog.server_suppression_roots VALUES(:s,:l,1,:time,1,:a,:e)")
                .param("s", target)
                .param("l", UUID.randomUUID())
                .param("time", time.atOffset(ZoneOffset.UTC))
                .param("a", UUID.randomUUID())
                .param("e", UUID.randomUUID())
                .update();
        jdbc.sql(
                        """
                INSERT INTO laslog.activity_playtime_daily(principal_id,stat_day,scope,server_id,duration_us)
                VALUES (:p,CURRENT_DATE,0,NULL,120000000),(:p,CURRENT_DATE,1,:s,60000000),(:p,CURRENT_DATE,1,:other,60000000)
                """)
                .param("p", principal)
                .param("s", target)
                .param("other", other)
                .update();
        jdbc.sql("SELECT laslog.purge_suppressed_server(:s)")
                .param("s", target)
                .query(Integer.class)
                .single();
        assertThat(count("gateway_admission_decisions")).isZero();
        assertThat(count("gateway_admission_operation_keys")).isOne();
        assertThat(servers.get(other)).isNotNull();
        assertThat(gateways.get(gateway).revision()).isOne();
        // Purging a server twice must retain server-free player history and the other server's
        // samples.
        assertThat(
                        jdbc.sql(
                                        "SELECT duration_us FROM laslog.activity_playtime_daily WHERE principal_id=:p AND scope=0")
                                .param("p", principal)
                                .query(Long.class)
                                .single())
                .isEqualTo(120_000_000L);
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM laslog.activity_playtime_daily WHERE principal_id=:p AND server_id=:s")
                                .param("p", principal)
                                .param("s", target)
                                .query(Long.class)
                                .single())
                .isZero();
        assertThat(
                        jdbc.sql("SELECT laslog.purge_suppressed_server(:s)")
                                .param("s", target)
                                .query(Integer.class)
                                .single())
                .isZero();
        assertThat(
                        jdbc.sql(
                                        "SELECT duration_us FROM laslog.activity_playtime_daily WHERE principal_id=:p AND server_id=:s")
                                .param("p", principal)
                                .param("s", other)
                                .query(Long.class)
                                .single())
                .isEqualTo(60_000_000L);
    }

    @Test
    void committedSourceReductionWinsAgainstAnAdmissionWaitingForThePlatformGate()
            throws Exception {
        UUID connection = connection(true, "UUID_HINT"), source = grant(target, null, "MEMBER");
        try (var c = PG.createConnection("")) {
            c.setAutoCommit(false);
            c.createStatement()
                    .executeQuery(
                            "SELECT singleton FROM laslog.platform_authority_gate WHERE singleton FOR UPDATE");
            try (var pool = Executors.newSingleThreadExecutor()) {
                var pending = pool.submit(() -> post(connection, request(1, target)));
                try {
                    org.awaitility.Awaitility.await()
                            .atMost(Duration.ofSeconds(5))
                            .until(
                                    () ->
                                            jdbc.sql(
                                                            "SELECT EXISTS(SELECT 1 FROM pg_stat_activity WHERE wait_event_type='Lock' AND query LIKE '%platform_authority_gate%')")
                                                    .query(Boolean.class)
                                                    .single());
                    try (var statement =
                            c.prepareStatement(
                                    "UPDATE laslog.whitelist_entitlements SET state='EXPIRED',revision=revision+1,ended_at=? WHERE entitlement_id=?")) {
                        statement.setObject(1, time.atOffset(ZoneOffset.UTC));
                        statement.setObject(2, source);
                        assertThat(statement.executeUpdate()).isOne();
                    }
                } finally {
                    c.commit();
                }
                var response = pending.get(8, TimeUnit.SECONDS);
                assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
                assertThat(data(response).get("reasonCode").stringValue())
                        .isEqualTo("WHITELIST_REQUIRED");
            }
        }
    }

    @Test
    void legacyGenerationIsRecheckedButUuidHintIgnoresContraryCompatibilityState()
            throws Exception {
        UUID legacy = connection(true, "LEGACY_NAME");
        grant(target, null, "MEMBER");
        var request = request(1, target);
        assertThat(data(post(legacy, request)).get("decision").stringValue()).isEqualTo("ALLOW");
        jdbc.sql(
                        "UPDATE laslog.minecraft_name_routes SET generation=2,selected_mode='PREMIUM' WHERE name_key='admissionuser'")
                .update();
        assertThat(post(legacy, request).statusCode()).isEqualTo(409);
        UUID modern = connection(true, "UUID_HINT");
        assertThat(data(post(modern, request(1, target))).get("decision").stringValue())
                .isEqualTo("ALLOW");
    }

    @Test
    void confirmedPremiumUsesTheSameDirectPolicyWithoutAnOfflineSessionOrPass() throws Exception {
        UUID connection = connection(true, "UUID_HINT", "PREMIUM");
        grant(target, null, "MEMBER");
        assertThat(data(post(connection, request(1, target))).get("decision").stringValue())
                .isEqualTo("ALLOW");
        assertThat(lifecycle.read(proof, connection, UUID.randomUUID()).offlineSessionReady())
                .isFalse();
    }

    @Test
    void actualV39UpgradePreservesExistingGatewayAndProfileWithoutTicketOrSessionSeeds()
            throws Exception {
        String database = "admission_upgrade_" + UUID.randomUUID().toString().replace("-", "");
        try (var c = PG.createConnection("")) {
            c.createStatement().execute("CREATE DATABASE " + database);
        }
        String url =
                "jdbc:postgresql://" + PG.getHost() + ":" + PG.getMappedPort(5432) + "/" + database;
        try {
            org.flywaydb.core.Flyway.configure()
                    .dataSource(url, PG.getUsername(), PG.getPassword())
                    .target("39")
                    .load()
                    .migrate();
            var fixture =
                    JdbcClient.create(
                            new org.springframework.jdbc.datasource.DriverManagerDataSource(
                                    url, PG.getUsername(), PG.getPassword()));
            UUID id = UUID.randomUUID();
            fixture.sql(
                            "INSERT INTO laslog.gateway_service_principals VALUES(:id,'preserved','ACTIVE',0,1,'fixture',repeat('a',64),now(),now(),NULL)")
                    .param("id", id)
                    .update();
            org.flywaydb.core.Flyway.configure()
                    .dataSource(url, PG.getUsername(), PG.getPassword())
                    .target("40")
                    .load()
                    .migrate();
            assertThat(
                            fixture.sql(
                                            "SELECT credential_digest FROM laslog.gateway_service_principals WHERE gateway_id=:id")
                                    .param("id", id)
                                    .query(String.class)
                                    .single())
                    .isEqualTo("a".repeat(64));
            for (String table :
                    List.of(
                            "gateway_admission_decisions",
                            "gateway_admission_operation_keys",
                            "minecraft_identity_links"))
                assertThat(
                                fixture.sql("SELECT count(*) FROM laslog." + table)
                                        .query(Long.class)
                                        .single())
                        .isZero();
            assertThat(
                            fixture.sql(
                                            "SELECT count(*) FROM information_schema.tables WHERE table_schema='laslog' AND table_name IN('minecraft_join_passes','minecraft_offline_sessions')")
                                    .query(Long.class)
                                    .single())
                    .isZero();
        } finally {
            try (var c = PG.createConnection("")) {
                c.createStatement().execute("DROP DATABASE " + database + " WITH (FORCE)");
            }
        }
    }

    @Test
    void scopedEndTargetEvidenceRejectsAnOldExecutionFloorAndAnExpiredObservation()
            throws Exception {
        UUID connection = connection(true, "UUID_HINT");
        UUID support = grant(target, null, "MEMBER");
        var admission = post(connection, request(1, target));
        assertThat(admission.statusCode()).as(admission.body()).isEqualTo(200);
        var decision = data(admission);
        assertThat(decision.get("decision").stringValue()).isEqualTo("ALLOW");

        var targets = new org.las.log.gateway.login.ScopedEndTargets(login, clock);
        var confirmed = targets.readConfirmed(connection);
        long before = Long.parseLong(decision.get("executionVersion").stringValue());
        assertThat(targets.currentForClaim(connection, confirmed.version(), before)).isTrue();

        endSource(support);
        var command = data(poll(0)).get("commands").get(0);
        assertThat(command.get("connectionId").stringValue()).isEqualTo(connection.toString());
        long after = Long.parseLong(command.get("executionVersion").stringValue());
        assertThat(after).isGreaterThan(before);
        assertThat(targets.readConfirmed(connection)).isEqualTo(confirmed);
        assertThat(targets.currentForClaim(connection, confirmed.version(), before)).isFalse();
        assertThat(targets.currentForClaim(connection, confirmed.version(), after)).isTrue();

        Instant expiry = access.current(subject).validUntil();
        clock.advance(Duration.between(clock.instant(), expiry));
        assertThat(targets.currentForClaim(connection, confirmed.version(), after)).isFalse();
    }

    @Test
    void executionReductionAndCommandCommitTogetherWithNonrenewingReplayAndFreshVersion()
            throws Exception {
        UUID c = connection(true, "UUID_HINT"), source = grant(target, null, "MEMBER");
        var request = request(1, target);
        assertThat(data(post(c, request)).get("executionVersion").stringValue()).isEqualTo("0");
        endSource(source);
        var poll = poll(0);
        assertThat(poll.statusCode()).as(poll.body()).isEqualTo(200);
        assertThat(poll.headers().firstValue("Cache-Control").orElse("")).contains("no-store");
        var command = data(poll).get("commands").get(0);
        assertThat(command.get("connectionId").stringValue()).isEqualTo(c.toString());
        assertThat(command.get("executionVersion").stringValue()).isEqualTo("1");
        assertThat(data(poll(0))).isEqualTo(data(poll));
        assertThat(code(post(c, request))).isEqualTo("ADMISSION_NO_LONGER_VALID");
        grant(target, null, "MEMBER");
        assertThat(data(post(c, request(2, target))).get("executionVersion").stringValue())
                .isEqualTo("1");
        assertThat(execution.status("ENTITLEMENT", source).state())
                .isEqualTo("ENFORCEMENT_PENDING");
        var ack = ackBody(command, "FENCED", null, null, true);
        var first = ack(command, ack);
        assertThat(first.statusCode()).as(first.body()).isEqualTo(200);
        assertThat(data(ack(command, ack))).isEqualTo(data(first));
        assertThat(data(poll(0)).get("commands").size()).isZero();
        assertThat(execution.status("ENTITLEMENT", source).state()).isEqualTo("APPLIED");
        assertThatThrownBy(
                        () ->
                                jdbc.sql(
                                                "UPDATE laslog.gateway_execution_commands SET state='PENDING'")
                                        .update())
                .isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> jdbc.sql("DELETE FROM laslog.gateway_execution_commands").update())
                .isInstanceOf(RuntimeException.class);
    }

    @Test
    void executionNeverQueuesFalseLastSupportDisconnectAndFailedQueueRollsBackReduction()
            throws Exception {
        UUID c = connection(true, "UUID_HINT"),
                one = grant(target, null, "MEMBER"),
                two = grant(target, null, "MEMBER");
        post(c, request(1, target));
        endSource(one);
        assertThat(count("gateway_execution_commands")).isZero();
        jdbc.sql(
                        "CREATE FUNCTION laslog.fixture_skip_execution() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RETURN NULL;END $$")
                .update();
        jdbc.sql(
                        "CREATE TRIGGER fixture_skip_execution BEFORE INSERT ON laslog.gateway_execution_commands FOR EACH ROW EXECUTE FUNCTION laslog.fixture_skip_execution()")
                .update();
        try {
            assertThatThrownBy(() -> endSource(two)).isInstanceOf(RuntimeException.class);
        } finally {
            jdbc.sql("DROP TRIGGER fixture_skip_execution ON laslog.gateway_execution_commands")
                    .update();
            jdbc.sql("DROP FUNCTION laslog.fixture_skip_execution()").update();
        }
        assertThat(entitlements.entitlement(two).state()).isEqualTo("ACTIVE");
        assertThat(count("gateway_execution_commands")).isZero();
        endSource(two);
        assertThat(count("gateway_execution_commands")).isOne();
    }

    @Test
    void executionAckRejectsUnsettledOldActiveWrongReferencesAndConflictingReplay()
            throws Exception {
        UUID c = connection(true, "UUID_HINT"), source = grant(target, null, "MEMBER");
        post(c, request(1, target));
        endSource(source);
        var command = data(poll(0)).get("commands").get(0);
        assertThat(ack(command, ackBody(command, "FENCED", null, null, false)).statusCode())
                .isEqualTo(400);
        assertThat(ack(command, ackBody(command, "FENCED", target, "0", true)).statusCode())
                .isEqualTo(409);
        var wrong =
                (tools.jackson.databind.node.ObjectNode)
                        ackBody(command, "FENCED", null, null, true);
        wrong.put("nativeHandle", UUID.randomUUID().toString());
        assertThat(ack(command, wrong).statusCode()).isEqualTo(409);
        assertThat(ack(command, ackBody(command, "PHYSICAL_CLOSED", null, null, true)).statusCode())
                .isEqualTo(409);
        assertThat(ack(command, ackBody(command, "FENCED", other, "0", true)).statusCode())
                .isEqualTo(200);
        assertThat(ack(command, ackBody(command, "FENCED", null, null, true)).statusCode())
                .isEqualTo(409);
        assertThat(count("gateway_execution_ack_context")).isZero();
    }

    @Test
    void executionGlobalEndRequiresIndependentPhysicalCloseAndLostAckIsReconciled()
            throws Exception {
        UUID c = connection(true, "UUID_HINT");
        grant(target, null, "MEMBER");
        post(c, request(1, target));
        termination.endConnection(
                proof,
                c,
                new org.las.log.gateway.login.LoginProtocol.EndRequest(
                        UUID.randomUUID(),
                        login.connection(c).handle(),
                        "SERVER_CONNECTION_ENDED"));
        var command = data(poll(0)).get("commands").get(0);
        assertThat(command.get("action").stringValue()).isEqualTo("END_CONNECTION");
        assertThat(ack(command, ackBody(command, "FENCED", null, null, true)).statusCode())
                .isEqualTo(409);
        assertThat(ack(command, ackBody(command, "PHYSICAL_CLOSED", null, null, true)).statusCode())
                .isEqualTo(409);
        var handle = login.connection(c).handle();
        termination.endNative(
                proof,
                handle,
                new org.las.log.gateway.login.LoginProtocol.NativeEndRequest(
                        UUID.randomUUID(),
                        "NATIVE_FACT_ENDED",
                        2L,
                        "CLOSED",
                        "OFFLINE_ESTABLISHED",
                        "CHANNEL_INACTIVE"));
        assertThat(data(poll(0)).get("commands").size()).isZero();
        assertThat(
                        data(ack(command, ackBody(command, "PHYSICAL_CLOSED", null, null, true)))
                                .get("outcome")
                                .stringValue())
                .isEqualTo("NATIVE_CLOSED");
    }

    @Test
    void executionRepeatedScopeRemovalAfterRestorationAdvancesFloorAgain() throws Exception {
        UUID c = connection(true, "UUID_HINT");
        grant(target, null, "MEMBER");
        post(c, request(1, target));
        gateways.clearScopes(gateway);
        var command = data(poll(0)).get("commands").get(0);
        assertThat(ack(command, ackBody(command, "FENCED", null, null, true)).statusCode())
                .isEqualTo(200);
        gateways.addScope(gateway, target);
        assertThat(data(post(c, request(2, target))).get("executionVersion").stringValue())
                .isEqualTo("1");
        gateways.clearScopes(gateway);
        var next = data(poll(0)).get("commands").get(0);
        assertThat(next.get("executionVersion").stringValue()).isEqualTo("2");
        assertThat(next.get("commandId")).isNotEqualTo(command.get("commandId"));
    }

    @Test
    void executionRootPurgePreservesPendingCommandAndNativeReferences() throws Exception {
        UUID c = connection(true, "UUID_HINT");
        grant(target, null, "MEMBER");
        post(c, request(1, target));
        jdbc.sql("INSERT INTO laslog.server_suppression_roots VALUES(:s,:l,1,:time,1,:a,:e)")
                .param("s", target)
                .param("l", UUID.randomUUID())
                .param("time", time.atOffset(ZoneOffset.UTC))
                .param("a", UUID.randomUUID())
                .param("e", UUID.randomUUID())
                .update();
        jdbc.sql("SELECT laslog.purge_suppressed_server(:s)")
                .param("s", target)
                .query(Integer.class)
                .single();
        assertThat(count("gateway_admission_decisions")).isZero();
        assertThat(count("gateway_execution_commands")).isOne();
        proof = identities.authenticate(credential);
        var command = data(poll(0)).get("commands").get(0);
        assertThat(command.get("reasonCode").stringValue()).isEqualTo("SERVER_DELETED");
        assertThat(ack(command, ackBody(command, "FENCED", null, null, true)).statusCode())
                .isEqualTo(200);
    }

    @Test
    void executionLongPollReleasesTransactionAllowsReductionAndRechecksCurrentCredential()
            throws Exception {
        UUID c = connection(true, "UUID_HINT"), source = grant(target, null, "MEMBER");
        post(c, request(1, target));
        try (var pool = Executors.newSingleThreadExecutor()) {
            var pending = pool.submit(() -> poll(500));
            Thread.sleep(100);
            assertThat(
                            jdbc.sql(
                                            "SELECT count(*) FROM pg_stat_activity WHERE state='idle in transaction' AND clock_timestamp()-xact_start>interval '50 milliseconds'")
                                    .query(Long.class)
                                    .single())
                    .isZero();
            endSource(source);
            assertThat(data(pending.get(3, TimeUnit.SECONDS)).get("commands").size()).isOne();
        }
        var command = data(poll(0)).get("commands").get(0);
        ack(command, ackBody(command, "FENCED", null, null, true));
        try (var pool = Executors.newSingleThreadExecutor()) {
            var pending = pool.submit(() -> poll(500));
            Thread.sleep(100);
            gateways.revoke(gateway, clock.instant());
            assertThat(pending.get(3, TimeUnit.SECONDS).statusCode()).isEqualTo(401);
        }
    }

    @Test
    void executionBanArchiveMembershipVisitorAndLinkSourcesPublishExactCommands() throws Exception {
        UUID c = connection(true, "UUID_HINT");
        grant(target, null, "MEMBER");
        post(c, request(1, target));
        UUID moderator = UUID.randomUUID();
        entry.ensurePrincipal(
                new EntryMapper.Principal(
                        moderator, "https://auth.example", UUID.randomUUID(), false));
        entry.insertProfile(moderator, time, true);
        bans.insertBan(
                new BanMapper.Ban(
                        UUID.randomUUID(),
                        principal,
                        target,
                        moderator,
                        "fixture ban",
                        time,
                        null,
                        "ACTIVE",
                        0,
                        null,
                        null,
                        null,
                        "CHANNEL_UNAVAILABLE"));
        assertThat(commandReasons()).contains("SERVER_BANNED");
        jdbc.sql(
                        "UPDATE laslog.managed_servers SET state='ARCHIVED',revision=revision+1 WHERE server_id=:id")
                .param("id", target)
                .update();
        assertThat(commandReasons()).contains("SERVER_INACTIVE");
        jdbc.sql(
                        "UPDATE laslog.platform_profiles SET member=false,revision=revision+1 WHERE principal_id=:id")
                .param("id", principal)
                .update();
        assertThat(commandReasons()).contains("MEMBERSHIP_SUPPORT_ENDED");
        jdbc.sql(
                        "UPDATE laslog.managed_servers SET state='ACTIVE',revision=revision+1 WHERE server_id=:id")
                .param("id", other)
                .update();
        UUID assignment = UUID.randomUUID();
        jdbc.sql(
                        "INSERT INTO laslog.visitor_access_assignments VALUES(:id,:p,'server.access.qualify','SERVER',:s,:time,NULL,'ACTIVE',0,NULL)")
                .param("id", assignment)
                .param("p", principal)
                .param("s", other)
                .param("time", time.atOffset(ZoneOffset.UTC))
                .update();
        grant(other, null, "VISITOR");
        assertThat(data(post(c, request(2, other))).get("decision").stringValue())
                .isEqualTo("ALLOW");
        jdbc.sql(
                        "UPDATE laslog.visitor_access_assignments SET state='REVOKED',revision=revision+1,ended_at=:time WHERE assignment_id=:id")
                .param("time", time.atOffset(ZoneOffset.UTC))
                .param("id", assignment)
                .update();
        assertThat(commandReasons()).contains("VISITOR_ACCESS_ENDED");
        jdbc.sql(
                        "UPDATE laslog.minecraft_identity_links SET state='RELEASED',ended_at=:time WHERE principal_id=:id AND state='ACTIVE'")
                .param("time", time.atOffset(ZoneOffset.UTC))
                .param("id", principal)
                .update();
        assertThat(commandReasons()).contains("IDENTITY_LINK_ENDED");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {true, false})
    void executionSsoAndSuspensionEndConfirmedOwnerWithoutInventingPhysicalEvidence(boolean sso)
            throws Exception {
        UUID c = connection(true, "UUID_HINT");
        if (sso) {
            fixture.denied.set(true);
            access.refresh(subject);
        } else
            jdbc.sql(
                            "UPDATE laslog.platform_profiles SET suspended=true,revision=revision+1 WHERE principal_id=:id")
                    .param("id", principal)
                    .update();
        assertThat(login.connection(c).state()).isEqualTo("ENDED");
        assertThat(commandReasons()).containsExactly("SERVER_CONNECTION_ENDED");
        assertThat(count("gateway_native_observations")).isOne();
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM laslog.gateway_execution_commands WHERE state='APPLIED'")
                                .query(Long.class)
                                .single())
                .isZero();
    }

    @Test
    void executionConcurrentSecurityEndingsDoNotUpgradeSharedPlatformLocks() throws Exception {
        UUID one = connection(true, "UUID_HINT"), two = connection(true, "UUID_HINT");
        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            Callable<Void> first =
                    () -> {
                        start.await();
                        termination.endConnection(
                                proof,
                                one,
                                new org.las.log.gateway.login.LoginProtocol.EndRequest(
                                        UUID.randomUUID(),
                                        login.connection(one).handle(),
                                        "SERVER_CONNECTION_ENDED"));
                        return null;
                    };
            Callable<Void> second =
                    () -> {
                        start.await();
                        termination.endConnection(
                                proof,
                                two,
                                new org.las.log.gateway.login.LoginProtocol.EndRequest(
                                        UUID.randomUUID(),
                                        login.connection(two).handle(),
                                        "SERVER_CONNECTION_ENDED"));
                        return null;
                    };
            var a = pool.submit(first);
            var b = pool.submit(second);
            start.countDown();
            a.get(3, TimeUnit.SECONDS);
            b.get(3, TimeUnit.SECONDS);
        }
        assertThat(count("gateway_execution_commands")).isEqualTo(2);
    }

    @Test
    void executionMissingAckWriteCannotReturnAppliedAndRollbackRemovesPrivateContext()
            throws Exception {
        UUID c = connection(true, "UUID_HINT"), source = grant(target, null, "MEMBER");
        post(c, request(1, target));
        endSource(source);
        var command = data(poll(0)).get("commands").get(0);
        jdbc.sql(
                        "CREATE FUNCTION laslog.fixture_skip_ack() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RETURN NULL;END $$")
                .update();
        jdbc.sql(
                        "CREATE TRIGGER fixture_skip_ack BEFORE UPDATE ON laslog.gateway_execution_commands FOR EACH ROW EXECUTE FUNCTION laslog.fixture_skip_ack()")
                .update();
        try {
            assertThat(ack(command, ackBody(command, "FENCED", null, null, true)).statusCode())
                    .isEqualTo(503);
        } finally {
            jdbc.sql("DROP TRIGGER fixture_skip_ack ON laslog.gateway_execution_commands").update();
            jdbc.sql("DROP FUNCTION laslog.fixture_skip_ack()").update();
        }
        assertThat(count("gateway_execution_ack_context")).isZero();
        assertThat(data(poll(0)).get("commands").size()).isOne();
    }

    @Test
    void executionAcceptedPhysicalSignalSettlesPendingBeforeNinetyDayPrivatePurge()
            throws Exception {
        UUID c = connection(true, "UUID_HINT"), source = grant(target, null, "MEMBER");
        post(c, request(1, target));
        endSource(source);
        var handle = login.connection(c).handle();
        termination.endNative(
                proof,
                handle,
                new org.las.log.gateway.login.LoginProtocol.NativeEndRequest(
                        UUID.randomUUID(), "NATIVE_CHANNEL_CLOSED", null, null, null, null));
        assertThat(execution.status("ENTITLEMENT", source).state()).isEqualTo("APPLIED");
        clock.advance(Duration.ofDays(90));
        cleanup.maintain(100);
        assertThat(login.connection(c)).isNull();
        assertThat(count("gateway_native_observations")).isZero();
        assertThat(count("gateway_execution_commands")).isOne();
        assertThat(execution.status("ENTITLEMENT", source).state()).isEqualTo("APPLIED");
        var owner =
                org.las.log.gateway.execution.GameExecutionStatus.from(
                        executions.forPrincipal(principal));
        assertThat(owner.state()).isEqualTo("APPLIED");
        assertThat(owner.appliedCommands()).isEqualTo("1");
        assertThatThrownBy(
                        () ->
                                jdbc.sql(
                                                "DELETE FROM laslog.gateway_execution_subjects WHERE connection_id=:id")
                                        .param("id", c)
                                        .update())
                .isInstanceOf(RuntimeException.class);
    }

    private org.las.log.server.WhitelistEntitlementLifecycle expiryLifecycle() {
        return new org.las.log.server.WhitelistEntitlementLifecycle(
                entitlements,
                servers,
                entry,
                governance,
                facts,
                clock,
                transactions,
                new org.las.log.server.WhitelistApplicationLifecycle(
                        applications, servers, entry, governance, facts, clock),
                endings);
    }

    private void settleEarlierFixtureExpiry() {
        for (int i = 0; i < 20; i++) if (expiryLifecycle().expireBatch(100) == 0) return;
        throw new AssertionError("Earlier fixture expiry did not drain");
    }

    @Test
    void naturalExpiryOnlyQueuesWhenLastIndependentSourceEndsAndNeverInventsPhysicalClose()
            throws Exception {
        settleEarlierFixtureExpiry();
        UUID c = connection(true, "UUID_HINT"),
                first = grant(target, time.plusSeconds(1), "MEMBER"),
                last = grant(target, time.plusSeconds(3), "MEMBER");
        post(c, request(1, target));
        var expiry = expiryLifecycle();
        assertThat(expiry.expireBatch(1)).isZero();
        clock.advance(Duration.ofSeconds(1));
        assertThat(expiry.expireBatch(1)).isOne();
        assertThat(entitlements.entitlement(first).state()).isEqualTo("EXPIRED");
        assertThat(entitlements.entitlement(last).state()).isEqualTo("ACTIVE");
        assertThat(count("gateway_execution_commands")).isZero();
        clock.advance(Duration.ofSeconds(2));
        assertThat(expiry.expireBatch(1)).isOne();
        var command = data(poll(0)).get("commands").get(0);
        assertThat(command.get("connectionId").stringValue()).isEqualTo(c.toString());
        assertThat(command.get("targetServerId").stringValue()).isEqualTo(target.toString());
        assertThat(execution.status("ENTITLEMENT", last).state()).isEqualTo("ENFORCEMENT_PENDING");
        assertThat(termination.physicalClosure(proof, login.connection(c).handle()).state())
                .isEqualTo("UNKNOWN");
        assertThat(expiry.expireBatch(1)).isZero();
    }

    @Test
    void skippedNaturalExpiryCommandRollsBackSourceHistoryAndCanBeRetriedByNextTick()
            throws Exception {
        settleEarlierFixtureExpiry();
        UUID c = connection(true, "UUID_HINT"),
                source = grant(target, time.plusSeconds(1), "MEMBER");
        post(c, request(1, target));
        clock.advance(Duration.ofSeconds(1));
        long before = count("whitelist_entitlement_changes");
        jdbc.sql(
                        "CREATE FUNCTION laslog.fixture_skip_expiry_command() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RETURN NULL;END $$")
                .update();
        jdbc.sql(
                        "CREATE TRIGGER fixture_skip_expiry_command BEFORE INSERT ON laslog.gateway_execution_commands FOR EACH ROW EXECUTE FUNCTION laslog.fixture_skip_expiry_command()")
                .update();
        try {
            assertThatThrownBy(() -> expiryLifecycle().expireBatch(1))
                    .isInstanceOf(RuntimeException.class);
        } finally {
            jdbc.sql(
                            "DROP TRIGGER fixture_skip_expiry_command ON laslog.gateway_execution_commands")
                    .update();
            jdbc.sql("DROP FUNCTION laslog.fixture_skip_expiry_command()").update();
        }
        assertThat(entitlements.entitlement(source).state()).isEqualTo("ACTIVE");
        assertThat(count("whitelist_entitlement_changes")).isEqualTo(before);
        assertThat(expiryLifecycle().expireBatch(1)).isOne();
        assertThat(count("gateway_execution_commands")).isOne();
    }

    @Test
    void dueSourcesBeyondBatchLimitDrainWithoutReopeningOrExtendingOriginalDeadlines()
            throws Exception {
        settleEarlierFixtureExpiry();
        UUID c = connection(true, "UUID_HINT");
        var ids = new ArrayList<UUID>();
        for (int i = 0; i < 5; i++) ids.add(grant(target, time.plusSeconds(1), "MEMBER"));
        post(c, request(1, target));
        clock.advance(Duration.ofSeconds(1));
        var expiry = expiryLifecycle();
        for (int i = 0; i < 5; i++) assertThat(expiry.expireBatch(1)).isOne();
        assertThat(expiry.expireBatch(1)).isZero();
        for (UUID id : ids) {
            var source = entitlements.entitlement(id);
            assertThat(source.state()).isEqualTo("EXPIRED");
            assertThat(source.expiresAt()).isEqualTo(time.plusSeconds(1));
        }
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM laslog.gateway_execution_commands WHERE connection_id=:id AND state='PENDING'")
                                .param("id", c)
                                .query(Long.class)
                                .single())
                .isEqualTo(5);
    }

    @Test
    void pendingExecutionStaysWithItsHolderAndTarget() throws Exception {
        UUID connection = connection(true, "UUID_HINT");
        UUID source = grant(target, null, "MEMBER");
        post(connection, request(1, target));
        endSource(source);

        assertThat(executions.forPrincipalOnServer(principal, target).pending()).isOne();
        assertThat(executions.forServer(target).pending()).isOne();
        assertThat(executions.forPrincipalOnServer(principal, UUID.randomUUID()).pending())
                .isZero();
        assertThat(executions.forPrincipalOnServer(UUID.randomUUID(), target).pending()).isZero();
        assertThat(executions.forBan(source).pending()).isZero();
    }

    @Test
    void executionUnknownHistoricalOwnerRefusesSubjectStatusInsteadOfReportingClean()
            throws Exception {
        UUID c = connection(true, "UUID_HINT"), source = grant(target, null, "MEMBER");
        post(c, request(1, target));
        endSource(source);
        jdbc.sql("TRUNCATE laslog.gateway_execution_subjects").update();
        assertThatThrownBy(
                        () ->
                                org.las.log.gateway.execution.GameExecutionStatus.from(
                                        executions.forPrincipal(principal)))
                .isInstanceOf(ApiException.class)
                .satisfies(
                        failure ->
                                assertThat(((ApiException) failure).code())
                                        .isEqualTo(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE));
        assertThat(
                        org.las.log.gateway.execution.GameExecutionStatus.from(
                                        executions.forGateway(gateway))
                                .state())
                .isEqualTo("ENFORCEMENT_PENDING");
        assertThat(
                        org.las.log.gateway.execution.GameExecutionStatus.forMutation(
                                        executions.forPrincipal(principal))
                                .state())
                .isEqualTo("ENFORCEMENT_PENDING");
    }

    @Test
    void exactPhysicalCloseAfterBusinessEndReconcilesAndSurvivesReceiptExpiryAndDetailPurge()
            throws Exception {
        UUID c = connection(true, "UUID_HINT");
        var handle = login.connection(c).handle();
        assertThat(termination.physicalClosure(proof, handle).state()).isEqualTo("UNKNOWN");
        jdbc.sql(
                        "CREATE FUNCTION laslog.fixture_execution_future_utc() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN NEW.created_at=clock_timestamp()+interval '1 day';RETURN NEW;END $$")
                .update();
        jdbc.sql(
                        "CREATE TRIGGER fixture_execution_future_utc BEFORE INSERT ON laslog.gateway_execution_commands FOR EACH ROW EXECUTE FUNCTION laslog.fixture_execution_future_utc()")
                .update();
        try {
            termination.endConnection(
                    proof,
                    c,
                    new org.las.log.gateway.login.LoginProtocol.EndRequest(
                            UUID.randomUUID(), handle, "NATIVE_CHANNEL_CLOSED"));
        } finally {
            jdbc.sql(
                            "DROP TRIGGER fixture_execution_future_utc ON laslog.gateway_execution_commands")
                    .update();
            jdbc.sql("DROP FUNCTION laslog.fixture_execution_future_utc()").update();
        }
        assertThat(termination.physicalClosure(proof, handle).state()).isEqualTo("UNKNOWN");
        assertThat(data(poll(0)).get("commands").size()).isOne();
        clock.advance(Duration.ofMillis(-1));
        termination.endNative(
                proof,
                handle,
                new org.las.log.gateway.login.LoginProtocol.NativeEndRequest(
                        UUID.randomUUID(), "NATIVE_CHANNEL_CLOSED", null, null, null, null));
        var closure = termination.physicalClosure(proof, handle);
        assertThat(closure.state()).isEqualTo("PHYSICAL_CLOSED");
        assertThat(closure.acceptedAt()).isEqualTo(clock.instant());
        assertThat(
                        jdbc.sql(
                                        "SELECT state='APPLIED' AND outcome='NATIVE_CLOSED' AND applied_at<created_at FROM laslog.gateway_execution_commands WHERE connection_id=:id")
                                .param("id", c)
                                .query(Boolean.class)
                                .single())
                .isTrue();
        assertThat(data(poll(0)).get("commands").size()).isZero();
        clock.advance(Duration.ofDays(91));
        cleanup.maintain(100);
        assertThat(login.connection(c)).isNull();
        assertThat(termination.physicalClosure(proof, handle).state()).isEqualTo("PHYSICAL_CLOSED");
        UUID second = UUID.randomUUID();
        var key = credentials.issue(second);
        gateways.insert(
                new GatewayMapper.Row(
                        second,
                        "Other",
                        "ACTIVE",
                        0,
                        1,
                        key.keyId(),
                        key.digest(),
                        clock.instant(),
                        clock.instant(),
                        null));
        assertThat(
                        termination
                                .physicalClosure(identities.authenticate(key.token()), handle)
                                .state())
                .isEqualTo("UNKNOWN");
    }

    @Test
    void actualV42UpgradeDoesNotPromoteLegacyReasonOnlyBusinessEndIntoPhysicalEvidence()
            throws Exception {
        String database = "physical_upgrade_" + UUID.randomUUID().toString().replace("-", "");
        try (var c = PG.createConnection("")) {
            c.createStatement().execute("CREATE DATABASE " + database);
        }
        String url =
                "jdbc:postgresql://" + PG.getHost() + ":" + PG.getMappedPort(5432) + "/" + database;
        try {
            org.flywaydb.core.Flyway.configure()
                    .dataSource(url, PG.getUsername(), PG.getPassword())
                    .target("42")
                    .load()
                    .migrate();
            var fixture =
                    JdbcClient.create(
                            new org.springframework.jdbc.datasource.DriverManagerDataSource(
                                    url, PG.getUsername(), PG.getPassword()));
            UUID owner = UUID.randomUUID(), handle = UUID.randomUUID();
            fixture.sql(
                            "INSERT INTO laslog.gateway_service_principals VALUES(:id,'legacy','ACTIVE',0,1,'fixture',repeat('a',64),now(),now(),NULL)")
                    .param("id", owner)
                    .update();
            fixture.sql(
                            "INSERT INTO laslog.gateway_native_connections VALUES(:g,:h,now(),now(),'NATIVE_CHANNEL_CLOSED')")
                    .param("g", owner)
                    .param("h", handle)
                    .update();
            org.flywaydb.core.Flyway.configure()
                    .dataSource(url, PG.getUsername(), PG.getPassword())
                    .load()
                    .migrate();
            assertThat(
                            fixture.sql("SELECT count(*) FROM laslog.gateway_physical_closures")
                                    .query(Long.class)
                                    .single())
                    .isZero();
        } finally {
            try (var c = PG.createConnection("")) {
                c.createStatement().execute("DROP DATABASE " + database + " WITH (FORCE)");
            }
        }
    }

    @Test
    void actualV41UpgradeKeepsUnattributedPendingWorkAndNeverInventsSubjectOwnership()
            throws Exception {
        String database =
                "execution_owner_upgrade_" + UUID.randomUUID().toString().replace("-", "");
        try (var c = PG.createConnection("")) {
            c.createStatement().execute("CREATE DATABASE " + database);
        }
        String url =
                "jdbc:postgresql://" + PG.getHost() + ":" + PG.getMappedPort(5432) + "/" + database;
        try {
            org.flywaydb.core.Flyway.configure()
                    .dataSource(url, PG.getUsername(), PG.getPassword())
                    .target("41")
                    .load()
                    .migrate();
            var fixture =
                    JdbcClient.create(
                            new org.springframework.jdbc.datasource.DriverManagerDataSource(
                                    url, PG.getUsername(), PG.getPassword()));
            fixture.sql(
                            "INSERT INTO laslog.gateway_execution_commands(command_id,gateway_id,connection_id,native_handle,target_id,execution_version,action,reason_code,source_type,source_id,created_at,state) VALUES(:command,:gateway,:connection,:handle,NULL,1,'END_CONNECTION','SERVER_CONNECTION_ENDED','CONNECTION',:connection,now(),'PENDING')")
                    .param("command", UUID.randomUUID())
                    .param("gateway", UUID.randomUUID())
                    .param("connection", UUID.randomUUID())
                    .param("handle", UUID.randomUUID())
                    .update();
            org.flywaydb.core.Flyway.configure()
                    .dataSource(url, PG.getUsername(), PG.getPassword())
                    .load()
                    .migrate();
            assertThat(
                            fixture.sql("SELECT count(*) FROM laslog.gateway_execution_subjects")
                                    .query(Long.class)
                                    .single())
                    .isZero();
            assertThat(
                            fixture.sql(
                                            "SELECT count(*) FROM laslog.gateway_execution_commands WHERE state='PENDING'")
                                    .query(Long.class)
                                    .single())
                    .isOne();
        } finally {
            try (var c = PG.createConnection("")) {
                c.createStatement().execute("DROP DATABASE " + database + " WITH (FORCE)");
            }
        }
    }

    @Test
    void actualV40UpgradePreservesGatewayAndAddsZeroDefaultWithoutFakeExecutionAcks()
            throws Exception {
        String database = "execution_upgrade_" + UUID.randomUUID().toString().replace("-", "");
        try (var c = PG.createConnection("")) {
            c.createStatement().execute("CREATE DATABASE " + database);
        }
        String url =
                "jdbc:postgresql://" + PG.getHost() + ":" + PG.getMappedPort(5432) + "/" + database;
        try {
            org.flywaydb.core.Flyway.configure()
                    .dataSource(url, PG.getUsername(), PG.getPassword())
                    .target("40")
                    .load()
                    .migrate();
            var fixture =
                    JdbcClient.create(
                            new org.springframework.jdbc.datasource.DriverManagerDataSource(
                                    url, PG.getUsername(), PG.getPassword()));
            UUID id = UUID.randomUUID();
            fixture.sql(
                            "INSERT INTO laslog.gateway_service_principals VALUES(:id,'preserved','ACTIVE',0,1,'fixture',repeat('a',64),now(),now(),NULL)")
                    .param("id", id)
                    .update();
            org.flywaydb.core.Flyway.configure()
                    .dataSource(url, PG.getUsername(), PG.getPassword())
                    .load()
                    .migrate();
            assertThat(
                            fixture.sql(
                                            "SELECT credential_digest FROM laslog.gateway_service_principals WHERE gateway_id=:id")
                                    .param("id", id)
                                    .query(String.class)
                                    .single())
                    .isEqualTo("a".repeat(64));
            assertThat(
                            fixture.sql("SELECT count(*) FROM laslog.gateway_execution_commands")
                                    .query(Long.class)
                                    .single())
                    .isZero();
            assertThat(
                            fixture.sql(
                                            "SELECT column_default FROM information_schema.columns WHERE table_schema='laslog' AND table_name='gateway_admission_decisions' AND column_name='execution_version'")
                                    .query(String.class)
                                    .single())
                    .isEqualTo("0");
        } finally {
            try (var c = PG.createConnection("")) {
                c.createStatement().execute("DROP DATABASE " + database + " WITH (FORCE)");
            }
        }
    }

    @Autowired org.las.log.time.TimeProofMapper timeProofMapper;
    @Autowired org.las.log.gateway.binding.MinecraftBindingService bindingService;

    @Test
    void restartFenceRejectsOldAllowButPreservesConfirmedConnectionAndAllowsFreshDecision()
            throws Exception {
        UUID c = connection(true, "UUID_HINT");
        grant(target, null, "MEMBER");
        var request = request(1, target);
        var first = post(c, request);
        assertThat(first.statusCode()).isEqualTo(200);
        var before = login.connection(c);
        var high =
                jdbc.sql("SELECT high_water_at FROM laslog.gateway_login_clock")
                        .query(Instant.class)
                        .single();
        long commands = count("gateway_execution_commands");
        var wall = Clock.fixed(clock.instant(), ZoneOffset.UTC);
        var restartedTime = new org.las.log.time.TimeAuthority(wall, () -> 0L);
        var restartedProofs =
                new org.las.log.time.GatewayTimeProofs(
                        restartedTime, timeProofMapper, transactions);
        restartedProofs.start();
        var policy =
                new org.las.log.gateway.login.GatewayLoginProperties(
                        true,
                        URI.create("https://profile.invalid/"),
                        Duration.ofSeconds(1),
                        Duration.ofMinutes(5),
                        Duration.ofMinutes(5),
                        Duration.ofMinutes(10),
                        2,
                        16,
                        false,
                        Duration.ofHours(1),
                        100);
        try (var profiles =
                new org.las.log.gateway.login.OfficialNameProfiles(policy, restartedTime)) {
            var next =
                    new GatewayLoginService(
                            login,
                            identities,
                            profiles,
                            policy,
                            restartedTime,
                            links,
                            restartedProofs);
            next.accountAccess(access);
            var newBinding =
                    new org.las.log.gateway.binding.MinecraftBindingService(
                            links,
                            login,
                            gateways,
                            identities,
                            next,
                            new org.las.log.gateway.binding.MinecraftBindingProperties(
                                    true,
                                    "fixture",
                                    java.util.Map.of(
                                            "fixture",
                                            "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="),
                                    Duration.ofMillis(1),
                                    10),
                            URI.create("https://log.example"));
            var evaluator =
                    new GatewayAdmissionService(
                            admissionMapper,
                            identities,
                            gateways,
                            login,
                            next,
                            newBinding,
                            links,
                            entry,
                            servers,
                            supports,
                            bans,
                            access,
                            admissionPolicy,
                            executionMapper,
                            endpointMapper);
            assertThatThrownBy(() -> evaluator.evaluate(proof, c, request))
                    .isInstanceOf(ApiException.class)
                    .satisfies(
                            failure ->
                                    assertThat(((ApiException) failure).code())
                                            .isEqualTo(ApiErrorCode.ADMISSION_NO_LONGER_VALID));
            assertThat(evaluator.evaluate(proof, c, request(2, target)).decision())
                    .isEqualTo("ALLOW");
        }
        assertThat(login.connection(c)).isEqualTo(before);
        assertThat(count("gateway_execution_commands")).isEqualTo(commands);
        assertThat(
                        jdbc.sql("SELECT high_water_at FROM laslog.gateway_login_clock")
                                .query(Instant.class)
                                .single())
                .isEqualTo(high);
    }

    @Autowired org.las.log.gateway.admission.infrastructure.GatewayAdmissionMapper admissionMapper;
    @Autowired org.las.log.server.infrastructure.WhitelistSupportMapper supports;
    @Autowired org.las.log.gateway.admission.GatewayAdmissionProperties admissionPolicy;
    @Autowired org.las.log.gateway.execution.infrastructure.GatewayExecutionMapper executionMapper;

    private List<String> commandReasons() {
        return jdbc.sql(
                        "SELECT reason_code FROM laslog.gateway_execution_commands ORDER BY command_order")
                .query(String.class)
                .list();
    }

    private void endSource(UUID source) {
        jdbc.sql(
                        "UPDATE laslog.whitelist_entitlements SET state='EXPIRED',revision=revision+1,ended_at=:time WHERE entitlement_id=:id")
                .param("time", time.atOffset(ZoneOffset.UTC))
                .param("id", source)
                .update();
    }

    private HttpResponse<String> poll(int wait) throws Exception {
        return http.send(
                HttpRequest.newBuilder(
                                URI.create(
                                        "http://127.0.0.1:"
                                                + port
                                                + "/api/v1/gateway/execution-commands?waitMillis="
                                                + wait
                                                + "&limit=10"))
                        .timeout(Duration.ofSeconds(3))
                        .header("Authorization", "Bearer " + credential)
                        .GET()
                        .build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private JsonNode ackBody(
            JsonNode command, String outcome, UUID active, String version, boolean settled) {
        var node = json.createObjectNode();
        for (String field : List.of("connectionId", "nativeHandle", "executionVersion"))
            node.set(field, command.get(field));
        node.put("outcome", outcome);
        if (active == null) node.putNull("activeTargetServerId");
        else node.put("activeTargetServerId", active.toString());
        if (version == null) node.putNull("activeExecutionVersion");
        else node.put("activeExecutionVersion", version);
        node.put("oldTransfersSettled", settled);
        return node;
    }

    private HttpResponse<String> ack(JsonNode command, JsonNode body) throws Exception {
        return http.send(
                HttpRequest.newBuilder(
                                URI.create(
                                        "http://127.0.0.1:"
                                                + port
                                                + "/api/v1/gateway/execution-commands/"
                                                + command.get("commandId").stringValue()
                                                + "/ack"))
                        .timeout(Duration.ofSeconds(3))
                        .header("Authorization", "Bearer " + credential)
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)))
                        .build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private UUID server() {
        UUID id = UUID.randomUUID();
        servers.insert(
                new ServerMapper.Row(
                        id, "Admission target", null, "ACTIVE", "PAUSED", 0, null, 0, time, time));
        return id;
    }

    private UUID grant(UUID server, Instant until, String eligibility) {
        UUID id = UUID.randomUUID();
        new TransactionTemplate(transactions)
                .execute(
                        status -> {
                            entitlements.insertEntitlement(
                                    new WhitelistReviewMapper.Entitlement(
                                            id,
                                            principal,
                                            server,
                                            null,
                                            "DIRECT_GRANT",
                                            eligibility,
                                            time,
                                            until,
                                            "ACTIVE",
                                            0,
                                            null));
                            jdbc.sql(
                                            "INSERT INTO laslog.whitelist_direct_grants VALUES(:id,:p,:s,:p,'fixture grant',true,:time)")
                                    .param("id", id)
                                    .param("p", principal)
                                    .param("s", server)
                                    .param("time", time.atOffset(ZoneOffset.UTC))
                                    .update();
                            return null;
                        });
        return id;
    }

    private UUID connection(boolean confirmed, String branch) {
        return connection(confirmed, branch, "OFFLINE");
    }

    private UUID connection(boolean confirmed, String branch, String mode) {
        UUID handle = UUID.randomUUID(),
                attempt = BusinessIds.at(time),
                id = BusinessIds.at(time),
                identity =
                        mode.equals("OFFLINE")
                                ? GatewayLoginService.offline("AdmissionUser")
                                : UUID.randomUUID();
        login.ensureNative(gateway, handle, time);
        Long route = branch.equals("LEGACY_NAME") ? 1L : null;
        if (route != null)
            jdbc.sql("INSERT INTO laslog.minecraft_name_routes VALUES('admissionuser',:mode,1)")
                    .param("mode", mode)
                    .update();
        boolean hint = branch.equals("UUID_HINT");
        var row =
                new GatewayLoginMapper.Attempt(
                        attempt,
                        gateway,
                        handle,
                        UUID.randomUUID(),
                        "a".repeat(64),
                        "AdmissionUser",
                        "admissionuser",
                        hint ? 764 : 758,
                        hint ? 764 : 758,
                        hint ? "CLIENT" : "ABSENT",
                        hint ? UUID.randomUUID() : null,
                        "ROUTING",
                        branch,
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
        login.insertAttempt(row);
        login.decide(
                new GatewayLoginMapper.Attempt(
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
                        branch,
                        mode,
                        mode.equals("PREMIUM") ? identity : null,
                        "UUID_PROFILE_MISMATCH",
                        route,
                        null,
                        null,
                        null,
                        null,
                        null,
                        row.issuedAt(),
                        row.expiresAt()));
        login.established(attempt);
        login.insertObservation(
                new GatewayLoginMapper.Observation(
                        BusinessIds.at(time),
                        gateway,
                        handle,
                        1,
                        "RESULT",
                        mode.equals("PREMIUM") ? "SESSION_VERIFIED" : "OFFLINE_ESTABLISHED",
                        mode,
                        identity,
                        "AdmissionUser",
                        null,
                        time));
        login.insertConnection(
                new GatewayLoginMapper.Connection(
                        id,
                        gateway,
                        handle,
                        attempt,
                        UUID.randomUUID(),
                        "b".repeat(64),
                        mode,
                        identity,
                        "AdmissionUser",
                        "BIND_IDENTITY",
                        "AWAITING_CONFIRMATION",
                        1,
                        time,
                        time.plusSeconds(600),
                        null));
        login.registered(attempt);
        if (confirmed) {
            var observation = access.current(subject);
            var link = links.active(mode, identity);
            if (link == null) {
                link =
                        new MinecraftBindingMapper.Link(
                                BusinessIds.at(time),
                                mode,
                                identity,
                                principal,
                                time,
                                null,
                                "ACTIVE");
                links.insertLink(link);
            }
            links.confirmConnection(
                    id, link.id(), principal, route, observation.state().stateEpoch(), time);
        }
        return id;
    }

    private GatewayAdmissionService.Request request(long sequence, UUID server) {
        return new GatewayAdmissionService.Request(UUID.randomUUID(), sequence, server);
    }

    private HttpResponse<String> post(UUID id, GatewayAdmissionService.Request request)
            throws Exception {
        var body = json.createObjectNode();
        body.put("transferId", request.transferId().toString());
        body.put("transferSequence", request.transferSequence());
        if (request.targetServerName() == null)
            body.put("targetServerId", request.targetServerId().toString());
        else {
            body.put("targetServerName", request.targetServerName());
            body.put("endpointRevision", request.endpointRevision().toString());
        }
        return raw(id, json.writeValueAsString(body), request.transferId().toString());
    }

    private HttpResponse<String> raw(UUID id, String body, String key) throws Exception {
        return http.send(
                HttpRequest.newBuilder(
                                URI.create(
                                        "http://127.0.0.1:"
                                                + port
                                                + "/api/v1/gateway/connections/"
                                                + id
                                                + "/admissions"))
                        .timeout(Duration.ofSeconds(5))
                        .header("Authorization", "Bearer " + credential)
                        .header("Content-Type", "application/json")
                        .header("Idempotency-Key", key)
                        .POST(HttpRequest.BodyPublishers.ofString(body))
                        .build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private JsonNode data(HttpResponse<String> response) {
        return json.readTree(response.body()).get("data");
    }

    private String code(HttpResponse<String> response) {
        return json.readTree(response.body()).get("error").get("code").stringValue();
    }

    private long count(String table) {
        return jdbc.sql("SELECT count(*) FROM laslog." + table).query(Long.class).single();
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Fixture {
        final AtomicBoolean unavailable = new AtomicBoolean(), denied = new AtomicBoolean();
        final Instant changed = Instant.now();

        @Bean
        MutableClock clock() {
            return new MutableClock();
        }

        @Bean
        @org.springframework.context.annotation.Primary
        org.las.log.time.TimeAuthority testTimeAuthority(MutableClock clock) {
            return new org.las.log.time.TimeAuthority(
                    clock, () -> Duration.between(Instant.EPOCH, clock.instant()).toNanos());
        }

        @Bean
        SsoAccessObservationService access(
                JdbcSsoAccessObservationRepository repository,
                org.las.log.time.TimeAuthority time) {
            return new SsoAccessObservationService(
                    subject -> {
                        if (unavailable.get()) throw new SsoStateUnavailableException();
                        return new SsoAccessState(
                                "admission-fixture",
                                denied.get()
                                        ? SsoAccessState.Decision.DENIED
                                        : SsoAccessState.Decision.ALLOWED,
                                denied.get()
                                        ? SsoAccessState.Reason.ACCOUNT_FROZEN
                                        : SsoAccessState.Reason.ACTIVE,
                                denied.get() ? 2 : 1,
                                changed);
                    },
                    repository,
                    "https://auth.example",
                    time,
                    null);
        }
    }

    static final class MutableClock extends Clock {
        static Instant seed = Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
        volatile Instant time;

        MutableClock() {
            synchronized (MutableClock.class) {
                time = seed = seed.plusMillis(1);
            }
        }

        void advance(Duration duration) {
            time = time.plus(duration);
            synchronized (MutableClock.class) {
                if (time.isAfter(seed)) seed = time;
            }
        }

        public Instant instant() {
            return time;
        }

        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        public Clock withZone(ZoneId zone) {
            return this;
        }
    }
}
