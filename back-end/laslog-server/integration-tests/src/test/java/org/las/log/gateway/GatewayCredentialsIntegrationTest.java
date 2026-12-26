package org.las.log.gateway;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.las.log.LasLogApplication;
import org.las.log.api.*;
import org.las.log.gateway.infrastructure.GatewayEndpointMapper;
import org.las.log.gateway.infrastructure.GatewayMapper;
import org.las.log.identity.access.*;
import org.las.log.identity.session.*;
import org.las.log.identity.session.infrastructure.persistence.*;
import org.las.log.platform.deletion.SuppressionLedger;
import org.las.log.platform.entry.*;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.server.ServerScopes;
import org.las.log.server.infrastructure.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.*;

/** Real PostgreSQL/HTTP security chain; local human/SSO evidence is an explicit test fixture. */
@SpringBootTest(
        classes = LasLogApplication.class,
        properties = {
            "laslog.gateway.enabled=true",
            "laslog.gateway.active-digest-key-id=fixture",
            "laslog.gateway.digest-keys.fixture=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="
        })
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
class GatewayCredentialsIntegrationTest {
    @Container @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("postgres:18.4-alpine");

    @Autowired org.las.log.gateway.execution.GameExecutionQuery executions;
    @Autowired GatewayMapper mapper;
    @Autowired EntryMapper entry;
    @Autowired ServerMapper servers;
    @Autowired ServerDeletionMapper deletion;
    @Autowired GatewayCredentials credentials;
    @Autowired GatewayServiceIdentity identities;
    @Autowired GatewayEndpointService inventory;
    @Autowired GatewayEndpointMapper endpoints;
    @Autowired ServerScopes scopes;
    @Autowired JdbcClient jdbc;
    @Autowired MockMvc mvc;
    @Autowired SessionCustodyMapper custody;
    @Autowired PasswordEvidenceMapper evidence;
    @Autowired JdbcSsoAccessObservationRepository observations;
    @Autowired PlatformTransactionManager transactions;
    final Map<UUID, SsoAccessState.Reason> reasons = new ConcurrentHashMap<>();
    GatewayManagementService service;
    SessionTokenCustody sessions;
    PasswordEvidenceCustody passwords;
    MutableClock clock;
    EntryActor admin, member, visitor;
    UUID server, other;

    @BeforeEach
    void setup() {
        // Match maintain_activity: session rows before live arrivals, including when collection is
        // off.
        jdbc.sql(
                        "TRUNCATE laslog.activity_gateway_sessions,laslog.activity_live_arrivals,laslog.gateway_endpoint_admission_keys,laslog.gateway_endpoints,laslog.gateway_endpoint_inventories,laslog.minecraft_challenge_confirmations,laslog.minecraft_binding_challenges,laslog.minecraft_identity_links,laslog.gateway_login_operations,laslog.gateway_private_purge_context,laslog.gateway_login_receipts,laslog.gateway_game_connections,laslog.gateway_native_observations,laslog.gateway_login_attempts,laslog.gateway_native_connections,laslog.gateway_server_scopes,laslog.gateway_mutation_receipts,laslog.gateway_service_principals")
                .update();
        jdbc.sql("CREATE TABLE IF NOT EXISTS public.gateway_owning_fixture(id uuid PRIMARY KEY)")
                .update();
        jdbc.sql("TRUNCATE public.gateway_owning_fixture").update();
        jdbc.sql("UPDATE laslog.platform_authority_gate SET initialized=true,revision=revision+1")
                .update();
        clock = new MutableClock();
        reasons.clear();
        var keys =
                new SecurityStateProperties(
                        true,
                        "fixture",
                        Map.of("fixture", "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="));
        sessions =
                new SessionTokenCustody(
                        custody,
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
                        evidence,
                        new org.las.log.time.TimeAuthority(clock, () -> clock.nanos));
        var access =
                new SsoAccessObservationService(
                        subject -> {
                            var reason =
                                    reasons.getOrDefault(subject, SsoAccessState.Reason.ACTIVE);
                            return new SsoAccessState(
                                    "gateway-epoch",
                                    reason == SsoAccessState.Reason.ACTIVE
                                            ? SsoAccessState.Decision.ALLOWED
                                            : SsoAccessState.Decision.DENIED,
                                    reason,
                                    reason.ordinal() + 1,
                                    Instant.parse("2026-10-01T00:00:00Z")
                                            .plusSeconds(reason.ordinal()));
                        },
                        observations,
                        "https://auth.example",
                        new org.las.log.time.TimeAuthority(clock, () -> clock.nanos),
                        null);
        service =
                new GatewayManagementService(
                        mapper,
                        executions,
                        entry,
                        servers,
                        credentials,
                        access,
                        sessions,
                        passwords,
                        clock,
                        "https://auth.example",
                        transactions);
        admin = actor(true);
        member = actor(true);
        visitor = actor(false);
        recent(admin);
        recent(member);
        recent(visitor);
        jdbc.sql("INSERT INTO laslog.platform_administrators VALUES(:id,true,:time)")
                .param("id", id(admin))
                .param("time", clock.instant().atOffset(ZoneOffset.UTC))
                .update();
        server = server();
        other = server();
    }

    @Test
    void issuedCredentialAuthenticatesOnlyOwnStatelessServiceAndNeverPersistsRawSecret()
            throws Exception {
        var issued = create("gateway-first-key");
        var proof = identities.authenticate(issued.credential());
        assertThat(proof.gatewayId()).isEqualTo(issued.gatewayId());
        assertThat(issued.credential()).hasSize(80);
        assertThat(issued.toString()).doesNotContain(issued.credential());
        assertThat(mapper.get(issued.gatewayId()).toString())
                .doesNotContain(mapper.get(issued.gatewayId()).digest());
        String rows =
                jdbc.sql(
                                "SELECT row_to_json(g)::text FROM laslog.gateway_service_principals g WHERE gateway_id=:id")
                        .param("id", issued.gatewayId())
                        .query(String.class)
                        .single();
        assertThat(rows).doesNotContain(issued.credential());
        assertThat(
                        jdbc.sql(
                                        "SELECT string_agg(row_to_json(r)::text,'') FROM laslog.gateway_mutation_receipts r")
                                .query(String.class)
                                .single())
                .doesNotContain(issued.credential());
        assertThat(
                        jdbc.sql(
                                        "SELECT string_agg(row_to_json(a)::text,'') FROM laslog.platform_audit_events a WHERE target_id=:id")
                                .param("id", issued.gatewayId())
                                .query(String.class)
                                .single())
                .doesNotContain(issued.credential(), mapper.get(issued.gatewayId()).digest());
        mvc.perform(
                        get("/api/v1/gateway/service")
                                .secure(true)
                                .header("Authorization", "Bearer " + issued.credential()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.gatewayId").value(issued.gatewayId().toString()))
                .andExpect(jsonPath("$.data.serverIds[0]").value(server.toString()))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(header().doesNotExist("Set-Cookie"));
        mvc.perform(
                        get("/api/v1/admin/gateways")
                                .secure(true)
                                .header("Authorization", "Bearer " + issued.credential()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void concurrentSameCreationKeyCommitsOneIdentityAndDeliversOnlyOneSecret() throws Exception {
        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            Callable<GatewayManagementService.Issued> work =
                    () -> {
                        start.await();
                        return create("gateway-concurrent-key");
                    };
            var a = pool.submit(work);
            var b = pool.submit(work);
            start.countDown();
            var one = a.get(15, TimeUnit.SECONDS);
            var two = b.get(15, TimeUnit.SECONDS);
            assertThat(one.gatewayId()).isEqualTo(two.gatewayId());
            assertThat(List.of(one.repeated(), two.repeated()))
                    .containsExactlyInAnyOrder(true, false);
            assertThat(
                            java.util.stream.Stream.of(one, two)
                                    .filter(row -> row.credential() != null)
                                    .count())
                    .isOne();
        }
        assertThat(mapper.list()).hasSize(1);
    }

    @Test
    void rotationImmediatelyRejectsOldCredentialAndCapturedProofAndReplayNeverReissuesSecret() {
        var first = create("gateway-first-key");
        var old = identities.authenticate(first.credential());
        var rotated =
                service.rotate(
                        admin,
                        first.gatewayId(),
                        "replace key",
                        true,
                        etag(first.gatewayId()),
                        "gateway-rotate-key",
                        "rotate");
        assertCode(
                () -> identities.authenticate(first.credential()),
                ApiErrorCode.AUTHENTICATION_REQUIRED);
        assertCode(
                () -> identities.withCurrent(old, server, () -> insert()),
                ApiErrorCode.AUTHENTICATION_REQUIRED);
        assertThat(writes()).isZero();
        assertThat(identities.authenticate(rotated.credential()).generation()).isEqualTo(2);
        var replay =
                service.rotate(
                        admin,
                        first.gatewayId(),
                        "replace key",
                        true,
                        "\"v0\"",
                        "gateway-rotate-key",
                        "replay");
        assertThat(replay.repeated()).isTrue();
        assertThat(replay.credential()).isNull();
        assertThat(mapper.get(first.gatewayId()).generation()).isEqualTo(2);
    }

    @Test
    void revocationErasesDigestIsTerminalAndOldCreationReplayCannotResurrect() {
        var first = create("gateway-first-key");
        service.revoke(
                admin,
                first.gatewayId(),
                "retire proxy",
                true,
                etag(first.gatewayId()),
                "gateway-revoke-key",
                "revoke");
        var row = mapper.get(first.gatewayId());
        assertThat(row.digest()).isNull();
        assertThat(row.keyId()).isNull();
        assertCode(
                () -> identities.authenticate(first.credential()),
                ApiErrorCode.AUTHENTICATION_REQUIRED);
        assertCode(
                () ->
                        service.rotate(
                                admin,
                                first.gatewayId(),
                                "revive",
                                true,
                                etag(first.gatewayId()),
                                "gateway-revive-key",
                                "revive"),
                ApiErrorCode.STATE_CONFLICT);
        assertThat(create("gateway-first-key").credential()).isNull();
        assertThat(mapper.get(first.gatewayId()).state()).isEqualTo("REVOKED");
        assertThatThrownBy(
                        () ->
                                jdbc.sql(
                                                "UPDATE laslog.gateway_service_principals SET state='ACTIVE',revision=revision+1 WHERE gateway_id=:id")
                                        .param("id", first.gatewayId())
                                        .update())
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThatThrownBy(
                        () ->
                                jdbc.sql(
                                                "DELETE FROM laslog.gateway_service_principals WHERE gateway_id=:id")
                                        .param("id", first.gatewayId())
                                        .update())
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
    }

    @Test
    void targetScopeAndGatewayProofCannotBeExchangedOrReplayedAfterScopeChange() {
        var one = create("gateway-first-key");
        var two =
                service.create(
                        admin,
                        "Other proxy",
                        List.of(other),
                        "new gateway",
                        true,
                        "gateway-second-key",
                        "second");
        var old = identities.authenticate(one.credential());
        assertCode(
                () -> identities.withCurrent(old, other, () -> insert()),
                ApiErrorCode.ACCESS_DENIED);
        assertCode(
                () ->
                        identities.withCurrent(
                                identities.authenticate(two.credential()), server, () -> insert()),
                ApiErrorCode.ACCESS_DENIED);
        service.scopes(
                admin,
                one.gatewayId(),
                List.of(other),
                "change scope",
                true,
                etag(one.gatewayId()),
                "gateway-scope-key",
                "scope");
        assertCode(
                () -> identities.withCurrent(old, server, () -> insert()),
                ApiErrorCode.ACCESS_DENIED);
        var fresh = identities.authenticate(one.credential());
        assertCode(
                () -> identities.withCurrent(fresh, server, () -> insert()),
                ApiErrorCode.ACCESS_DENIED);
        identities.withCurrent(fresh, other, () -> insert());
        assertThat(writes()).isOne();
    }

    @Test
    void currentHumanAuthorityAndRecentPasswordAreRequiredEvenForReplay() {
        var first = create("gateway-first-key");
        assertCode(
                () ->
                        service.create(
                                member,
                                "forged",
                                List.of(server),
                                "reason",
                                true,
                                "gateway-member-key",
                                "member"),
                ApiErrorCode.ACCESS_DENIED);
        assertCode(
                () ->
                        service.create(
                                visitor,
                                "forged",
                                List.of(server),
                                "reason",
                                true,
                                "gateway-visitor-key",
                                "visitor"),
                ApiErrorCode.ACCESS_DENIED);
        jdbc.sql("DELETE FROM laslog.local_password_reauthentication WHERE login_id=:id")
                .param("id", admin.login().loginId())
                .update();
        assertCode(() -> create("gateway-first-key"), ApiErrorCode.RECENT_AUTHENTICATION_REQUIRED);
        recent(admin);
        jdbc.sql(
                        "UPDATE laslog.platform_profiles SET suspended=true,revision=revision+1 WHERE principal_id=:id")
                .param("id", id(admin))
                .update();
        assertCode(
                () ->
                        service.rotate(
                                admin,
                                first.gatewayId(),
                                "blocked",
                                true,
                                etag(first.gatewayId()),
                                "gateway-blocked-key",
                                "suspended"),
                ApiErrorCode.PLATFORM_ACCESS_SUSPENDED);
        assertThat(mapper.get(first.gatewayId()).generation()).isOne();
    }

    @Test
    void scopeReplacementNeverDeletesAnUnchangedMappingOrQueuesItsReduction() {
        var gateway =
                service.create(
                        admin,
                        "Two targets",
                        List.of(server, other),
                        "initial",
                        true,
                        "two-target-scopes",
                        "create");
        jdbc.sql(
                        "CREATE FUNCTION laslog.fixture_preserve_scope() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN IF OLD.server_id='"
                                + server
                                + "'::uuid THEN RAISE EXCEPTION 'Preserved scope deleted';END IF;RETURN OLD;END $$")
                .update();
        jdbc.sql(
                        "CREATE TRIGGER fixture_preserve_scope BEFORE DELETE ON laslog.gateway_server_scopes FOR EACH ROW EXECUTE FUNCTION laslog.fixture_preserve_scope()")
                .update();
        try {
            var result =
                    service.scopesOutcome(
                            admin,
                            gateway.gatewayId(),
                            List.of(server),
                            "remove other only",
                            true,
                            "\"v0\"",
                            "preserve-one-scope",
                            "scope");
            assertThat(result.data().revision()).isEqualTo("1");
            assertThat(mapper.scopes(gateway.gatewayId())).containsExactly(server);
        } finally {
            jdbc.sql("DROP TRIGGER fixture_preserve_scope ON laslog.gateway_server_scopes")
                    .update();
            jdbc.sql("DROP FUNCTION laslog.fixture_preserve_scope()").update();
        }
    }

    @Test
    void ssoDenialAndExactBrowserSessionEndRefuseCredentialGovernance() {
        reasons.put(admin.subject(), SsoAccessState.Reason.ACCOUNT_FROZEN);
        assertCode(() -> create("gateway-frozen-key"), ApiErrorCode.SSO_ACCESS_DENIED);
        assertThat(mapper.list()).isEmpty();
    }

    @Test
    void invalidScopeAndUnconfirmedCommandsNeverCreateCredentials() {
        for (List<UUID> ids : List.of(List.of(server, server), List.of(UUID.randomUUID())))
            assertThatThrownBy(
                            () ->
                                    service.create(
                                            admin,
                                            "Bad",
                                            ids,
                                            "reason",
                                            true,
                                            UUID.randomUUID().toString(),
                                            "bad"))
                    .isInstanceOf(ApiException.class);
        assertCode(
                () ->
                        service.create(
                                admin,
                                "Bad",
                                List.of(server),
                                "reason",
                                false,
                                "gateway-unconfirmed-key",
                                "bad"),
                ApiErrorCode.INVALID_REQUEST);
        jdbc.sql("UPDATE laslog.managed_servers SET state='ARCHIVED' WHERE server_id=:id")
                .param("id", server)
                .update();
        assertCode(() -> create("gateway-archived-key"), ApiErrorCode.RESOURCE_NOT_FOUND);
        assertThat(mapper.list()).isEmpty();
    }

    @Test
    void staleOrMissingVersionsAndChangedIdempotencyPayloadCannotReplaceCurrentKey() {
        var first = create("gateway-first-key");
        assertCode(
                () ->
                        service.create(
                                admin,
                                "Changed",
                                List.of(server),
                                "new gateway",
                                true,
                                "gateway-first-key",
                                "changed"),
                ApiErrorCode.IDEMPOTENCY_CONFLICT);
        assertCode(
                () ->
                        service.rotate(
                                admin,
                                first.gatewayId(),
                                "reason",
                                true,
                                null,
                                "gateway-missing-version",
                                "missing"),
                ApiErrorCode.PRECONDITION_REQUIRED);
        assertCode(
                () ->
                        service.rotate(
                                admin,
                                first.gatewayId(),
                                "reason",
                                true,
                                "W/\"v0\"",
                                "gateway-weak-version",
                                "weak"),
                ApiErrorCode.PRECONDITION_FAILED);
        service.rotate(
                admin,
                first.gatewayId(),
                "reason",
                true,
                etag(first.gatewayId()),
                "gateway-rotate-key",
                "rotate");
        assertCode(
                () ->
                        service.rotate(
                                admin,
                                first.gatewayId(),
                                "reason",
                                true,
                                "\"v0\"",
                                "gateway-stale-version",
                                "stale"),
                ApiErrorCode.PRECONDITION_FAILED);
        assertThat(mapper.get(first.gatewayId()).generation()).isEqualTo(2);
    }

    @Test
    void committedMutationWaitsForInFlightOwningTransactionThenRejectsAllOldProofs()
            throws Exception {
        var issued = create("gateway-first-key");
        var proof = identities.authenticate(issued.credential());
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var owning =
                    pool.submit(
                            () ->
                                    identities.withCurrent(
                                            proof,
                                            server,
                                            () -> {
                                                entered.countDown();
                                                await(release);
                                                return insert();
                                            }));
            assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();
            var rotate =
                    pool.submit(
                            () ->
                                    service.rotate(
                                            admin,
                                            issued.gatewayId(),
                                            "rotate during request",
                                            true,
                                            "\"v0\"",
                                            "gateway-race-key",
                                            "race"));
            try {
                waitFor("%platform_authority_gate%");
                assertThat(rotate.isDone()).isFalse();
            } finally {
                release.countDown();
            }
            owning.get(10, TimeUnit.SECONDS);
            var current = rotate.get(10, TimeUnit.SECONDS);
            assertCode(
                    () -> identities.withCurrent(proof, server, () -> insert()),
                    ApiErrorCode.AUTHENTICATION_REQUIRED);
            assertThat(identities.authenticate(current.credential()).generation()).isEqualTo(2);
            assertThat(writes()).isOne();
        }
    }

    @Test
    void finalAuthorityRecheckRollsBackWorkWhenSameTransactionChangesCredentialGeneration() {
        var issued = create("gateway-first-key");
        var proof = identities.authenticate(issued.credential());
        var alternate = credentials.issue(issued.gatewayId());
        assertCode(
                () ->
                        identities.withCurrent(
                                proof,
                                server,
                                () -> {
                                    insert();
                                    mapper.rotate(
                                            issued.gatewayId(),
                                            alternate.keyId(),
                                            alternate.digest(),
                                            clock.instant());
                                    return null;
                                }),
                ApiErrorCode.AUTHENTICATION_REQUIRED);
        assertThat(writes()).isZero();
        assertThat(identities.authenticate(issued.credential()).generation()).isOne();
    }

    @Test
    void requiredAuditFailureRollsBackKeyRotationAndReceipt() {
        var first = create("gateway-first-key");
        jdbc.sql(
                        "ALTER TABLE laslog.platform_audit_events ADD CONSTRAINT fixture_gateway_audit CHECK(action<>'GATEWAY_CREDENTIAL_ROTATED') NOT VALID")
                .update();
        try {
            assertCode(
                    () ->
                            service.rotate(
                                    admin,
                                    first.gatewayId(),
                                    "reason",
                                    true,
                                    etag(first.gatewayId()),
                                    "gateway-audit-key",
                                    "fault"),
                    ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        } finally {
            jdbc.sql(
                            "ALTER TABLE laslog.platform_audit_events DROP CONSTRAINT fixture_gateway_audit")
                    .update();
        }
        assertThat(identities.authenticate(first.credential()).generation()).isOne();
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM laslog.gateway_mutation_receipts WHERE operation='ROTATE'")
                                .query(Long.class)
                                .single())
                .isZero();
    }

    @Test
    void passwordExpiryDuringFinalAuditSqlRollsBackIssuance() throws Exception {
        jdbc.sql(
                        "CREATE FUNCTION laslog.fixture_gateway_wait() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN PERFORM pg_advisory_xact_lock(190037); RETURN NEW; END $$")
                .update();
        jdbc.sql(
                        "CREATE TRIGGER fixture_gateway_wait AFTER INSERT ON laslog.platform_audit_events FOR EACH ROW WHEN (NEW.action='GATEWAY_CREATED') EXECUTE FUNCTION laslog.fixture_gateway_wait()")
                .update();
        try (var connection = POSTGRES.createConnection("")) {
            connection.setAutoCommit(false);
            connection.createStatement().executeQuery("SELECT pg_advisory_xact_lock(190037)");
            try (var pool = Executors.newSingleThreadExecutor()) {
                var command = pool.submit(() -> create("gateway-password-expiry"));
                try {
                    waitFor("%INSERT INTO laslog.platform_audit_events%");
                    clock.advance(900);
                } finally {
                    connection.commit();
                }
                assertThatThrownBy(() -> command.get(15, TimeUnit.SECONDS))
                        .hasCauseInstanceOf(ApiException.class);
            }
        } finally {
            jdbc.sql("DROP TRIGGER fixture_gateway_wait ON laslog.platform_audit_events").update();
            jdbc.sql("DROP FUNCTION laslog.fixture_gateway_wait()").update();
        }
        assertThat(mapper.list()).isEmpty();
    }

    @Test
    void suppressedRootPurgeRemovesOnlyThatServerScopeAndCannotReviveAuthority() {
        var issued =
                service.create(
                        admin,
                        "Two servers",
                        List.of(server, other),
                        "new gateway",
                        true,
                        "gateway-multi-server",
                        "multi");
        jdbc.sql("INSERT INTO laslog.gateway_endpoint_inventories VALUES(:gateway,1,:time)")
                .param("gateway", issued.gatewayId())
                .param("time", clock.instant().atOffset(ZoneOffset.UTC))
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.gateway_endpoints VALUES(:id,:gateway,'game','127.0.0.1',25566,true,0,:server,:time)")
                .param("id", UUID.randomUUID())
                .param("gateway", issued.gatewayId())
                .param("server", server)
                .param("time", clock.instant().atOffset(ZoneOffset.UTC))
                .update();
        var old = identities.authenticate(issued.credential());
        new TransactionTemplate(transactions)
                .execute(
                        status -> {
                            entry.exclusiveGate();
                            deletion.root(
                                    new SuppressionLedger.Root(
                                            SuppressionLedger.Kind.SERVER,
                                            server,
                                            1,
                                            clock.instant(),
                                            1,
                                            UUID.randomUUID(),
                                            UUID.randomUUID(),
                                            null),
                                    UUID.randomUUID());
                            deletion.purge(server);
                            return null;
                        });
        assertThat(mapper.scopes(issued.gatewayId())).containsExactly(other);
        assertThat(mapper.get(issued.gatewayId()).state()).isEqualTo("ACTIVE");
        assertThat(mapper.get(issued.gatewayId()).revision()).isOne();
        assertCode(() -> identities.self(old), ApiErrorCode.ACCESS_DENIED);
        new TransactionTemplate(transactions)
                .execute(
                        status -> {
                            deletion.purge(server);
                            return null;
                        });
        assertThat(mapper.get(issued.gatewayId()).revision()).isOne();
        assertCode(
                () ->
                        identities.withCurrent(
                                identities.authenticate(issued.credential()),
                                server,
                                () -> insert()),
                ApiErrorCode.ACCESS_DENIED);
        assertThat(identities.self(identities.authenticate(issued.credential())).serverIds())
                .containsExactly(other);
        assertThat(
                        jdbc.sql(
                                        "SELECT bound_server IS NULL FROM laslog.gateway_endpoints WHERE gateway_id=:id")
                                .param("id", issued.gatewayId())
                                .query(Boolean.class)
                                .single())
                .isTrue();
        assertThat(
                        jdbc.sql(
                                        "SELECT revision FROM laslog.gateway_endpoint_inventories WHERE gateway_id=:id")
                                .param("id", issued.gatewayId())
                                .query(Long.class)
                                .single())
                .isEqualTo(2);
    }

    @Test
    void httpChainRejectsCookiesWrongSchemesDuplicatesInsecureTransportAndUnimplementedPaths()
            throws Exception {
        var issued = create("gateway-first-key");
        for (String header :
                List.of(
                        "Basic x",
                        "Bearer wrong",
                        "Bearer " + UUID.randomUUID() + issued.credential().substring(36),
                        "Bearer " + issued.credential() + " "))
            mvc.perform(get("/api/v1/gateway/service").secure(true).header("Authorization", header))
                    .andExpect(status().isUnauthorized());
        mvc.perform(
                        get("/api/v1/gateway/service")
                                .secure(true)
                                .session(new org.springframework.mock.web.MockHttpSession()))
                .andExpect(status().isUnauthorized());
        mvc.perform(
                        get("/api/v1/gateway/service")
                                .secure(true)
                                .header(
                                        "Authorization",
                                        "Bearer " + issued.credential(),
                                        "Bearer " + issued.credential()))
                .andExpect(status().isUnauthorized());
        mvc.perform(
                        get("/api/v1/gateway/service")
                                .header("Authorization", "Bearer " + issued.credential())
                                .header("X-Forwarded-Proto", "https"))
                .andExpect(status().isUnauthorized());
        mvc.perform(
                        post("/api/v1/gateway/connections")
                                .secure(true)
                                .header("Authorization", "Bearer " + issued.credential())
                                .contentType("application/json")
                                .content("{}"))
                .andExpect(status().isForbidden());
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM laslog.platform_principals WHERE subject=:id")
                                .param("id", issued.gatewayId())
                                .query(Long.class)
                                .single())
                .isZero();
    }

    @Test
    void expiredIdempotencyKeyRemainsUnavailableRatherThanIssuingAnotherCredential() {
        var first = create("gateway-first-key");
        clock.advance(86400);
        recent(admin);
        new TransactionTemplate(transactions)
                .execute(
                        status ->
                                jdbc.sql("SELECT laslog.purge_business_text(:time,100)")
                                        .param("time", clock.instant().atOffset(ZoneOffset.UTC))
                                        .query(Integer.class)
                                        .single());
        assertThat(
                        jdbc.sql("SELECT fingerprint_erased FROM laslog.gateway_mutation_receipts")
                                .query(Boolean.class)
                                .single())
                .isTrue();
        assertThat(
                        jdbc.sql("SELECT fingerprint IS NULL FROM laslog.gateway_mutation_receipts")
                                .query(Boolean.class)
                                .single())
                .isTrue();
        assertCode(() -> create("gateway-first-key"), ApiErrorCode.IDEMPOTENCY_CONFLICT);
        assertThat(mapper.get(first.gatewayId()).generation()).isOne();
        assertThatThrownBy(
                        () ->
                                jdbc.sql(
                                                "UPDATE laslog.gateway_mutation_receipts SET fingerprint=repeat('a',64)")
                                        .update())
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
    }

    @Test
    void actualV36UpgradePreservesExistingAuditAndAddsNoGatewayOrHumanAuthority() throws Exception {
        String database = "gateway_upgrade_" + UUID.randomUUID().toString().replace("-", "");
        try (var connection = POSTGRES.createConnection("")) {
            connection.createStatement().execute("CREATE DATABASE " + database);
        }
        String url =
                "jdbc:postgresql://"
                        + POSTGRES.getHost()
                        + ":"
                        + POSTGRES.getMappedPort(5432)
                        + "/"
                        + database;
        try {
            org.flywaydb.core.Flyway.configure()
                    .dataSource(url, POSTGRES.getUsername(), POSTGRES.getPassword())
                    .target("36")
                    .load()
                    .migrate();
            var source =
                    JdbcClient.create(
                            new org.springframework.jdbc.datasource.DriverManagerDataSource(
                                    url, POSTGRES.getUsername(), POSTGRES.getPassword()));
            UUID event = UUID.randomUUID(), subject = UUID.randomUUID();
            source.sql(
                            "INSERT INTO laslog.platform_audit_events(event_id,actor_issuer,actor_subject,action,outcome,reason,request_id,occurred_at,retain_until) VALUES(:event,'https://auth.example',:subject,'FIXTURE','SUCCEEDED','FIXTURE','fixture',now(),now()+interval '2 years')")
                    .param("event", event)
                    .param("subject", subject)
                    .update();
            org.flywaydb.core.Flyway.configure()
                    .dataSource(url, POSTGRES.getUsername(), POSTGRES.getPassword())
                    .target("37")
                    .load()
                    .migrate();
            for (String table :
                    List.of(
                            "gateway_service_principals",
                            "gateway_server_scopes",
                            "gateway_mutation_receipts",
                            "platform_profiles",
                            "platform_administrators"))
                assertThat(
                                source.sql("SELECT count(*) FROM laslog." + table)
                                        .query(Long.class)
                                        .single())
                        .isZero();
            assertThat(
                            source.sql(
                                            "SELECT actor_subject FROM laslog.platform_audit_events WHERE event_id=:event")
                                    .param("event", event)
                                    .query(UUID.class)
                                    .single())
                    .isEqualTo(subject);
            assertThat(
                            source.sql(
                                            "SELECT count(*) FROM laslog.business_text_catalogue() WHERE relation_name='gateway_mutation_receipts'")
                                    .query(Long.class)
                                    .single())
                    .isOne();
            assertThatThrownBy(
                            () ->
                                    source.sql(
                                                    "INSERT INTO laslog.gateway_service_principals VALUES(:id,'Invalid','ACTIVE',0,1,'fixture',NULL,now(),now(),NULL)")
                                            .param("id", UUID.randomUUID())
                                            .update())
                    .isInstanceOf(org.springframework.dao.DataAccessException.class);
        } finally {
            try (var connection = POSTGRES.createConnection("")) {
                connection.createStatement().execute("DROP DATABASE " + database + " WITH (FORCE)");
            }
        }
    }

    @Test
    void concurrentRotationsWithSameInspectedVersionCanCommitOnlyOneNewGeneration()
            throws Exception {
        var issued = create("gateway-first-key");
        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            Callable<Boolean> work =
                    () -> {
                        start.await();
                        try {
                            service.rotate(
                                    admin,
                                    issued.gatewayId(),
                                    "replace",
                                    true,
                                    "\"v0\"",
                                    UUID.randomUUID().toString(),
                                    "race");
                            return true;
                        } catch (ApiException conflict) {
                            assertThat(conflict.code()).isEqualTo(ApiErrorCode.PRECONDITION_FAILED);
                            return false;
                        }
                    };
            var one = pool.submit(work);
            var two = pool.submit(work);
            start.countDown();
            assertThat(List.of(one.get(15, TimeUnit.SECONDS), two.get(15, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(true, false);
        }
        assertThat(mapper.get(issued.gatewayId()).generation()).isEqualTo(2);
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM laslog.gateway_mutation_receipts WHERE operation='ROTATE'")
                                .query(Long.class)
                                .single())
                .isOne();
    }

    @Test
    void silentlySkippedScopeRemovalCannotCommitAStaleMappingOrFalseRevocation() {
        var issued = create("gateway-first-key");
        jdbc.sql(
                        "CREATE FUNCTION laslog.fixture_gateway_skip_scope() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RETURN NULL; END $$")
                .update();
        jdbc.sql(
                        "CREATE TRIGGER fixture_gateway_skip_scope BEFORE DELETE ON laslog.gateway_server_scopes FOR EACH ROW EXECUTE FUNCTION laslog.fixture_gateway_skip_scope()")
                .update();
        try {
            assertCode(
                    () ->
                            service.scopes(
                                    admin,
                                    issued.gatewayId(),
                                    List.of(other),
                                    "replace",
                                    true,
                                    "\"v0\"",
                                    "gateway-skip-scopes",
                                    "skip"),
                    ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
            assertCode(
                    () ->
                            service.revoke(
                                    admin,
                                    issued.gatewayId(),
                                    "retire",
                                    true,
                                    "\"v0\"",
                                    "gateway-skip-revoke",
                                    "skip"),
                    ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        } finally {
            jdbc.sql("DROP TRIGGER fixture_gateway_skip_scope ON laslog.gateway_server_scopes")
                    .update();
            jdbc.sql("DROP FUNCTION laslog.fixture_gateway_skip_scope()").update();
        }
        assertThat(mapper.scopes(issued.gatewayId())).containsExactly(server);
        assertThat(mapper.get(issued.gatewayId()).revision()).isZero();
        assertThat(identities.authenticate(issued.credential()).generation()).isOne();
    }

    @Test
    void inventorySyncWaitingOnABindingCannotReplaceItWithAStaleInventory() throws Exception {
        var issued =
                service.create(
                        admin,
                        "Inventory proxy",
                        List.of(),
                        "new gateway",
                        true,
                        "inventory-binding-race",
                        "create");
        var discovered =
                inventory.synchronize(
                        identities.authenticate(issued.credential()),
                        "0",
                        List.of(new GatewayEndpointService.Discovered("game", "127.0.0.1", 25565)));
        var management =
                new GatewayEndpointManagement(
                        service, executions, inventory, endpoints, mapper, scopes);
        var staleBody =
                """
                {"expectedRevision":"%s","endpoints":[{"serverName":"game","address":"127.0.0.2","port":25565}]}
                """
                        .formatted(discovered.revision());
        jdbc.sql(
                        """
                        CREATE FUNCTION laslog.fixture_hold_endpoint_binding() RETURNS trigger
                        LANGUAGE plpgsql AS $$ BEGIN
                            PERFORM pg_advisory_xact_lock(641302);
                            RETURN NEW;
                        END $$
                        """)
                .update();
        jdbc.sql(
                        """
                        CREATE TRIGGER fixture_hold_endpoint_binding AFTER UPDATE ON laslog.gateway_endpoints
                        FOR EACH ROW WHEN (OLD.bound_server IS DISTINCT FROM NEW.bound_server)
                        EXECUTE FUNCTION laslog.fixture_hold_endpoint_binding()
                        """)
                .update();
        try (var gate = POSTGRES.createConnection("");
                var pool = Executors.newFixedThreadPool(2)) {
            gate.setAutoCommit(false);
            try (var lock = gate.createStatement()) {
                lock.execute("SELECT pg_advisory_xact_lock(641302)");
            }
            try {
                var binding =
                        pool.submit(
                                () ->
                                        management.bind(
                                                admin,
                                                issued.gatewayId(),
                                                "game",
                                                server,
                                                "\"v0\"",
                                                true,
                                                "bind target",
                                                "inventory-race"));
                waitFor("%UPDATE laslog.gateway_endpoints SET%");
                var staleSync = pool.submit(() -> syncHttp(issued, staleBody));
                waitFor("%platform_authority_gate%");
                gate.commit();
                binding.get(10, TimeUnit.SECONDS);
                staleSync
                        .get(10, TimeUnit.SECONDS)
                        .andExpect(status().isForbidden())
                        .andExpect(jsonPath("$.error.code").value("ACCESS_DENIED"));
                syncHttp(issued, staleBody).andExpect(status().isPreconditionFailed());
            } finally {
                gate.rollback();
            }
        } finally {
            jdbc.sql("DROP TRIGGER fixture_hold_endpoint_binding ON laslog.gateway_endpoints")
                    .update();
            jdbc.sql("DROP FUNCTION laslog.fixture_hold_endpoint_binding()").update();
        }
        mvc.perform(
                        get("/api/v1/gateway/endpoints")
                                .secure(true)
                                .header("Authorization", "Bearer " + issued.credential()))
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath("$.data.endpoints[0].endpointId")
                                .value(discovered.endpoints().getFirst().endpointId().toString()))
                .andExpect(jsonPath("$.data.endpoints[0].serverId").value(server.toString()))
                .andExpect(jsonPath("$.data.endpoints[0].address").value("127.0.0.1"))
                .andExpect(jsonPath("$.data.endpoints[0].present").value(true));
    }

    @Test
    void inventorySyncRollsBackWhenRemovingAnEndpointWouldClobberItsBinding() throws Exception {
        var issued =
                service.create(
                        admin,
                        "Rollback proxy",
                        List.of(),
                        "new gateway",
                        true,
                        "inventory-binding-rollback",
                        "create");
        inventory.synchronize(
                identities.authenticate(issued.credential()),
                "0",
                List.of(
                        new GatewayEndpointService.Discovered("bound", "127.0.0.1", 25565),
                        new GatewayEndpointService.Discovered("other", "127.0.0.1", 25566)));
        new GatewayEndpointManagement(service, executions, inventory, endpoints, mapper, scopes)
                .bind(
                        admin,
                        issued.gatewayId(),
                        "bound",
                        server,
                        "\"v0\"",
                        true,
                        "bind",
                        "rollback");
        var before = inventory.read(identities.authenticate(issued.credential()));
        jdbc.sql(
                        """
                        CREATE FUNCTION laslog.fixture_clobber_absent_binding() RETURNS trigger
                        LANGUAGE plpgsql AS $$ BEGIN
                            NEW.bound_server = NULL;
                            RETURN NEW;
                        END $$
                        """)
                .update();
        jdbc.sql(
                        """
                        CREATE TRIGGER fixture_clobber_absent_binding BEFORE UPDATE ON laslog.gateway_endpoints
                        FOR EACH ROW WHEN (NOT NEW.present AND OLD.bound_server IS NOT NULL)
                        EXECUTE FUNCTION laslog.fixture_clobber_absent_binding()
                        """)
                .update();
        try {
            syncHttp(
                            issued,
                            """
                            {"expectedRevision":"%s","endpoints":[{"serverName":"other","address":"127.0.0.2","port":25566}]}
                            """
                                    .formatted(before.revision()))
                    .andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.error.code").value("AUTHORIZATION_STATE_UNAVAILABLE"));
        } finally {
            jdbc.sql("DROP TRIGGER fixture_clobber_absent_binding ON laslog.gateway_endpoints")
                    .update();
            jdbc.sql("DROP FUNCTION laslog.fixture_clobber_absent_binding()").update();
        }
        mvc.perform(
                        get("/api/v1/gateway/endpoints")
                                .secure(true)
                                .header("Authorization", "Bearer " + issued.credential()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.revision").value(before.revision()))
                .andExpect(jsonPath("$.data.endpoints[0].serverId").value(server.toString()))
                .andExpect(jsonPath("$.data.endpoints[0].present").value(true))
                .andExpect(jsonPath("$.data.endpoints[1].address").value("127.0.0.1"));
    }

    private org.springframework.test.web.servlet.ResultActions syncHttp(
            GatewayManagementService.Issued issued, String body) throws Exception {
        return mvc.perform(
                put("/api/v1/gateway/endpoints")
                        .secure(true)
                        .header("Authorization", "Bearer " + issued.credential())
                        .contentType("application/json")
                        .content(body));
    }

    private GatewayManagementService.Issued create(String key) {
        return service.create(admin, "Proxy", List.of(server), "new gateway", true, key, "create");
    }

    @Test
    void
            actualV44UpgradePreservesGatewayCredentialAndBusinessServerWithoutGuessingEndpointBindings()
                    throws Exception {
        String database = "endpoint_upgrade_" + UUID.randomUUID().toString().replace("-", "");
        try (var connection = POSTGRES.createConnection("")) {
            connection.createStatement().execute("CREATE DATABASE " + database);
        }
        String url =
                "jdbc:postgresql://"
                        + POSTGRES.getHost()
                        + ":"
                        + POSTGRES.getMappedPort(5432)
                        + "/"
                        + database;
        try {
            org.flywaydb.core.Flyway.configure()
                    .dataSource(url, POSTGRES.getUsername(), POSTGRES.getPassword())
                    .target("44")
                    .load()
                    .migrate();
            var source =
                    JdbcClient.create(
                            new org.springframework.jdbc.datasource.DriverManagerDataSource(
                                    url, POSTGRES.getUsername(), POSTGRES.getPassword()));
            UUID gateway = UUID.randomUUID(), target = UUID.randomUUID();
            source.sql(
                            "INSERT INTO laslog.gateway_service_principals VALUES(:id,'Existing','ACTIVE',0,1,'fixture',repeat('a',64),now(),now(),NULL)")
                    .param("id", gateway)
                    .update();
            source.sql(
                            "INSERT INTO laslog.managed_servers(server_id,name,summary,state,application_intake,revision,current_rules_id,rules_version,created_at,updated_at) VALUES(:id,'Existing',NULL,'ACTIVE','PAUSED',0,NULL,0,now(),now())")
                    .param("id", target)
                    .update();
            source.sql("INSERT INTO laslog.gateway_server_scopes VALUES(:g,:s)")
                    .param("g", gateway)
                    .param("s", target)
                    .update();
            var before =
                    source.sql("SELECT * FROM laslog.gateway_service_principals")
                            .query()
                            .singleRow();
            org.flywaydb.core.Flyway.configure()
                    .dataSource(url, POSTGRES.getUsername(), POSTGRES.getPassword())
                    .load()
                    .migrate();
            assertThat(
                            source.sql("SELECT * FROM laslog.gateway_service_principals")
                                    .query()
                                    .singleRow())
                    .isEqualTo(before);
            assertThat(
                            source.sql("SELECT server_id FROM laslog.gateway_server_scopes")
                                    .query(UUID.class)
                                    .single())
                    .isEqualTo(target);
            assertThat(
                            source.sql("SELECT count(*) FROM laslog.gateway_endpoints")
                                    .query(Long.class)
                                    .single())
                    .isZero();
            assertThat(
                            source.sql(
                                            "SELECT count(*) FROM public.flyway_schema_history WHERE version='45' AND success")
                                    .query(Long.class)
                                    .single())
                    .isOne();
        } finally {
            try (var connection = POSTGRES.createConnection("")) {
                connection.createStatement().execute("DROP DATABASE " + database + " WITH (FORCE)");
            }
        }
    }

    private String etag(UUID id) {
        return new ResourceVersion(mapper.get(id).revision()).etag();
    }

    private UUID id(EntryActor actor) {
        return entry.findPrincipal(actor.issuer(), actor.subject()).id();
    }

    private int insert() {
        return jdbc.sql("INSERT INTO public.gateway_owning_fixture VALUES(:id)")
                .param("id", UUID.randomUUID())
                .update();
    }

    private long writes() {
        return jdbc.sql("SELECT count(*) FROM public.gateway_owning_fixture")
                .query(Long.class)
                .single();
    }

    @Test
    void selfReturnsOnlyCurrentActiveScopeInDatabaseUuidOrder() {
        var archived = server();
        var issued =
                service.create(
                        admin,
                        "Bounded proxy",
                        List.of(server, archived, other),
                        "new gateway",
                        true,
                        "scope-read-key",
                        "create");
        var proof = identities.authenticate(issued.credential());
        jdbc.sql("UPDATE laslog.managed_servers SET state='ARCHIVED' WHERE server_id=:id")
                .param("id", archived)
                .update();
        assertThat(identities.self(proof).serverIds())
                .containsExactlyElementsOf(
                        java.util.stream.Stream.of(server, other)
                                .sorted(Comparator.comparing(UUID::toString))
                                .toList());
        assertCode(
                () -> identities.withCurrent(proof, archived, this::insert),
                ApiErrorCode.ACCESS_DENIED);
        jdbc.sql("UPDATE laslog.managed_servers SET state='ARCHIVED' WHERE server_id IN (:a,:b)")
                .param("a", server)
                .param("b", other)
                .update();
        assertThat(identities.self(proof).serverIds()).isEmpty();
    }

    private UUID server() {
        Instant now = clock.instant();
        UUID id = UUID.randomUUID();
        servers.insert(
                new ServerMapper.Row(
                        id, "Fixture", null, "ACTIVE", "PAUSED", 0, null, 0, now, now));
        return id;
    }

    private EntryActor actor(boolean member) {
        UUID subject = UUID.randomUUID();
        var login =
                sessions.establishInitial(
                        UUID.randomUUID().toString(),
                        "https://auth.example",
                        subject,
                        "sid-" + subject,
                        clock.instant().plusSeconds(172800),
                        clock.instant().plusSeconds(172800),
                        "las-sso",
                        "fixture",
                        new TokenSnapshot(
                                new TokenSnapshot.Token(
                                        "fixture-access",
                                        clock.instant(),
                                        clock.instant().plusSeconds(172800)),
                                null,
                                Set.of()));
        var actor = new EntryActor("https://auth.example", subject, login);
        UUID id = UUID.randomUUID();
        entry.ensurePrincipal(new EntryMapper.Principal(id, actor.issuer(), subject, false));
        entry.insertProfile(id, clock.instant(), member);
        org.las.log.test.PeopleFixtures.ready(jdbc, id);
        return actor;
    }

    private void recent(EntryActor actor) {
        var attempt = passwords.begin(actor.login(), "/workspace");
        String state = UUID.randomUUID().toString();
        passwords.bind(actor.login(), attempt.id(), state);
        passwords.complete(
                actor.login(),
                attempt.id(),
                state,
                actor.issuer(),
                actor.subject(),
                "sid-" + actor.subject(),
                clock.instant().truncatedTo(java.time.temporal.ChronoUnit.SECONDS));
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

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(10, TimeUnit.SECONDS))
                throw new IllegalStateException("fixture gate expired");
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(interrupted);
        }
    }

    private static void assertCode(
            org.assertj.core.api.ThrowableAssert.ThrowingCallable work, ApiErrorCode code) {
        assertThatThrownBy(work)
                .isInstanceOf(ApiException.class)
                .satisfies(failure -> assertThat(((ApiException) failure).code()).isEqualTo(code));
    }

    private static final class MutableClock extends Clock {
        volatile Instant time = Instant.parse("2026-10-26T00:00:00.123456Z");
        volatile long nanos;

        void advance(long seconds) {
            time = time.plusSeconds(seconds);
            nanos += seconds * 1_000_000_000L;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return time;
        }
    }
}
