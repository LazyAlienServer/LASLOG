package org.las.log.gateway.binding;

import static org.assertj.core.api.Assertions.*;
import static org.las.log.gateway.login.LoginProtocol.*;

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
import org.las.log.gateway.login.*;
import org.las.log.gateway.login.infrastructure.GatewayLoginMapper;
import org.las.log.identity.access.*;
import org.las.log.identity.session.*;
import org.las.log.identity.session.infrastructure.persistence.*;
import org.las.log.platform.entry.*;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.*;

/**
 * Actual PG transactions/claim uniqueness/current browser custody; no production identity seeding.
 */
@SpringBootTest(classes = LasLogApplication.class)
@Testcontainers(disabledWithoutDocker = true)
class MinecraftBindingIntegrationTest {
    @Container @ServiceConnection
    static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:18.4-alpine");

    @Autowired JdbcClient jdbc;
    @Autowired GatewayLoginMapper login;
    @Autowired GatewayMapper gateways;
    @Autowired MinecraftBindingMapper mapper;
    @Autowired EntryMapper entry;
    @Autowired SessionCustodyMapper custody;
    @Autowired PasswordEvidenceMapper passwordMapper;
    @Autowired JdbcSsoAccessObservationRepository observations;
    @Autowired PlatformTransactionManager tx;
    @Autowired org.las.log.time.TimeProofMapper proofMapper;
    Clock clock;
    GatewayLoginService lifecycle;
    GatewayNativeTermination termination;
    MinecraftBindingService binding;
    MinecraftBrowserConfirmation browser;
    SessionTokenCustody sessions;
    GatewayServiceIdentity.Proof proof;
    SsoAccessObservationService access;
    AtomicBoolean ssoUnavailable;
    AtomicInteger ssoQueries;
    AtomicReference<SsoAccessState> ssoState;
    static final UUID PREMIUM = UUID.fromString("11111111-2222-4333-8444-555555555555");
    EntryActor one, two;
    UUID gateway;
    Instant time;

    @BeforeEach
    void setup() {
        time = Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
        clock = new MutableClock(time);
        // Each owning test has an isolated DB; explicitly name every new dependent table.
        // Match maintain_activity: session rows before live arrivals, including when collection is
        // off.
        jdbc.sql(
                        "TRUNCATE laslog.activity_gateway_sessions,laslog.activity_live_arrivals,laslog.gateway_endpoint_admission_keys,laslog.gateway_endpoints,laslog.gateway_endpoint_inventories,laslog.minecraft_challenge_confirmations,laslog.minecraft_binding_challenges,laslog.minecraft_identity_links,laslog.gateway_game_connections,laslog.gateway_native_observations,laslog.gateway_login_attempts,laslog.gateway_login_operations,laslog.gateway_login_receipts,laslog.gateway_private_purge_context,laslog.gateway_native_connections,laslog.gateway_server_scopes,laslog.gateway_mutation_receipts,laslog.gateway_service_principals,laslog.minecraft_name_routes,laslog.minecraft_retry_windows,laslog.gateway_login_clock")
                .update();
        jdbc.sql("INSERT INTO laslog.gateway_login_clock VALUES(true,'1970-01-01T00:00:00Z')")
                .update();
        jdbc.sql("UPDATE laslog.platform_authority_gate SET initialized=true").update();
        var keys =
                new SecurityStateProperties(
                        true,
                        "fixture",
                        Map.of("fixture", "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="));
        sessions =
                new SessionTokenCustody(
                        custody,
                        keys.cipher(),
                        tx,
                        new org.las.log.time.TimeAuthority(
                                clock,
                                () ->
                                        java.time.Duration.between(
                                                        java.time.Instant.EPOCH, clock.instant())
                                                .toNanos()));
        sessions.start();
        ssoUnavailable = new AtomicBoolean();
        ssoQueries = new AtomicInteger();
        ssoState =
                new AtomicReference<>(
                        new SsoAccessState(
                                "bind-epoch",
                                SsoAccessState.Decision.ALLOWED,
                                SsoAccessState.Reason.ACTIVE,
                                1,
                                time));
        access = accessService();
        one = actor();
        two = actor();
        var policy =
                new GatewayLoginProperties(
                        true,
                        java.net.URI.create("https://profile.invalid/"),
                        Duration.ofSeconds(1),
                        Duration.ofMinutes(5),
                        Duration.ofMinutes(5),
                        Duration.ofMinutes(10),
                        2,
                        16,
                        false,
                        Duration.ofHours(1),
                        100);
        var credentials =
                new GatewayCredentials(
                        new GatewayProperties(true, "fixture", keys.tokenKeys(), true));
        var identities = new GatewayServiceIdentity(gateways, credentials, entry, jdbcServer(), tx);
        gateway = UUID.randomUUID();
        var secret = credentials.issue(gateway);
        gateways.insert(
                new GatewayMapper.Row(
                        gateway,
                        "binding fixture",
                        "ACTIVE",
                        0,
                        1,
                        secret.keyId(),
                        secret.digest(),
                        time,
                        time,
                        null));
        proof = identities.authenticate(secret.token());
        var proofs =
                new org.las.log.time.GatewayTimeProofs(
                        new org.las.log.time.TimeAuthority(
                                clock, () -> Duration.between(time, clock.instant()).toNanos()),
                        proofMapper,
                        tx);
        proofs.start();
        lifecycle =
                new GatewayLoginService(
                        login,
                        identities,
                        new OfficialNameProfiles(policy, clock),
                        policy,
                        clock,
                        mapper,
                        proofs);
        lifecycle.accountAccess(access);
        termination = new GatewayNativeTermination(login, identities, clock, mapper, proofs);
        binding =
                new MinecraftBindingService(
                        mapper,
                        login,
                        gateways,
                        identities,
                        lifecycle,
                        new MinecraftBindingProperties(
                                true, "fixture", keys.tokenKeys(), Duration.ofMillis(1), 10),
                        java.net.URI.create("https://log.example"));
        browser = new MinecraftBrowserConfirmation(binding, mapper, entry, access, sessions);
    }

    @Autowired org.las.log.server.infrastructure.ServerMapper servers;

    private org.las.log.server.infrastructure.ServerMapper jdbcServer() {
        return servers;
    }

    @Test
    void inspectNeverBindsAndExplicitConfirmationCreatesOneLinkAndLegacyRoute() {
        var connection = connection("BindFirst", "LEGACY_NAME");
        var offer = issue(connection);
        String token = token(offer);
        assertThat(browser.inspect(one, token).bindingStatus()).isEqualTo("UNBOUND");
        assertThat(mapper.active("OFFLINE", connection.effectiveUuid())).isNull();
        assertCode(() -> browser.confirm(one, token, false, "no"), ApiErrorCode.INVALID_REQUEST);
        var confirmed = browser.confirm(one, token, true, "yes");
        assertThat(confirmed.bindingStatus()).isEqualTo("CREATED");
        assertThat(confirmed.connectionState()).isEqualTo("IDENTITY_CONFIRMED");
        assertThat(login.route("bindfirst").mode()).isEqualTo("OFFLINE");
        assertThat(mapper.connectionBinding(connection.connectionId()).principal())
                .isEqualTo(id(one));
        assertThat(browser.confirm(one, token, true, "repeat").repeated()).isTrue();
    }

    @Test
    void uuidHintIgnoresContraryRouteAndNeverWritesIt() {
        var connection = connection("BindModern", "UUID_HINT");
        jdbc.sql("INSERT INTO laslog.minecraft_name_routes VALUES('bindmodern','PREMIUM',4)")
                .update();
        browser.confirm(one, token(issue(connection)), true, "modern");
        assertThat(login.route("bindmodern").mode()).isEqualTo("PREMIUM");
        assertThat(login.route("bindmodern").generation()).isEqualTo(4);
    }

    @Test
    void existingOfflineIdentityRequiresCurrentOwnerForEveryNewConnection() {
        var original = connection("BindOwner", "UUID_HINT");
        browser.confirm(one, token(issue(original)), true, "first");
        var next = connection("BindOwner", "UUID_HINT");
        String token = token(issue(next));
        assertCode(() -> browser.inspect(two, token), ApiErrorCode.IDENTITY_UNAVAILABLE);
        assertCode(
                () -> browser.confirm(two, token, true, "wrong"),
                ApiErrorCode.IDENTITY_UNAVAILABLE);
        assertThat(login.connection(next.connectionId()).state())
                .isEqualTo("AWAITING_CONFIRMATION");
        assertThat(browser.confirm(one, token, true, "owner").bindingStatus())
                .isEqualTo("EXISTING_OWNER_CONFIRMED");
    }

    @Test
    void closeInvalidatesChallengeAndValidBindingIsNotRolledBackByLackOfWhitelist() {
        var connection = connection("BindClose", "UUID_HINT");
        String token = token(issue(connection));
        termination.endNative(
                proof,
                connection.nativeHandle(),
                new NativeEndRequest(
                        UUID.randomUUID(), "NATIVE_CHANNEL_CLOSED", null, null, null, null));
        assertCode(
                () -> browser.confirm(one, token, true, "closed"),
                ApiErrorCode.CHALLENGE_UNAVAILABLE);
        assertThat(mapper.active("OFFLINE", connection.effectiveUuid())).isNull();
        var fresh = connection("BindNoAllow", "UUID_HINT");
        browser.confirm(one, token(issue(fresh)), true, "no-whitelist");
        assertThat(mapper.active("OFFLINE", fresh.effectiveUuid())).isNotNull();
        assertThat(
                        jdbc.sql("SELECT count(*) FROM laslog.whitelist_entitlements")
                                .query(Long.class)
                                .single())
                .isZero();
    }

    @Test
    void idempotentIssuanceNeverReturnsSecretAgain() {
        var connection = connection("BindOnce", "UUID_HINT");
        var operation = new BindingProtocol.IssueRequest(UUID.randomUUID(), null);
        var first = binding.issue(proof, connection.connectionId(), operation);
        var repeat = binding.issue(proof, connection.connectionId(), operation);
        assertThat(repeat.challengeId()).isEqualTo(first.challengeId());
        assertThat(repeat.confirmationUrl()).isNull();
        assertThat(repeat.secretDelivery()).isEqualTo("ALREADY_DELIVERED");
        assertThat(first.toString()).doesNotContain(token(first));
        assertThat(mapper.challenge(first.challengeId()).toString())
                .doesNotContain(mapper.challenge(first.challengeId()).digest());
    }

    @Test
    void concurrentFirstClaimsCannotCreateTwoOwners() throws Exception {
        var a = connection("BindRace", "UUID_HINT");
        var b = connection("BindRace", "UUID_HINT");
        String at = token(issue(a)), bt = token(issue(b));
        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var x =
                    pool.submit(
                            () -> {
                                start.await();
                                try {
                                    browser.confirm(one, at, true, "one");
                                    return true;
                                } catch (ApiException denied) {
                                    return false;
                                }
                            });
            var y =
                    pool.submit(
                            () -> {
                                start.await();
                                try {
                                    browser.confirm(two, bt, true, "two");
                                    return true;
                                } catch (ApiException denied) {
                                    return false;
                                }
                            });
            start.countDown();
            assertThat(List.of(x.get(10, TimeUnit.SECONDS), y.get(10, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(true, false);
        }
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM laslog.minecraft_identity_links WHERE state='ACTIVE'")
                                .query(Long.class)
                                .single())
                .isOne();
    }

    @Test
    void replacementInvalidatesOldSecretAndExpiryNeverConsumesOrBinds() {
        var connection = connection("BindReplace", "UUID_HINT");
        var first = issue(connection);
        ((MutableClock) clock).advance(1);
        var replacement =
                binding.issue(
                        proof,
                        connection.connectionId(),
                        new BindingProtocol.IssueRequest(UUID.randomUUID(), first.challengeId()));
        assertCode(
                () -> browser.confirm(one, token(first), true, "old"),
                ApiErrorCode.CHALLENGE_UNAVAILABLE);
        ((MutableClock) clock).advance(300);
        assertCode(
                () -> browser.confirm(one, token(replacement), true, "expired"),
                ApiErrorCode.CHALLENGE_EXPIRED);
        assertThat(mapper.active("OFFLINE", connection.effectiveUuid())).isNull();
    }

    @Test
    void requiredNotificationFailureRollsBackLinkRouteConsumptionAndConnection() {
        var connection = connection("BindRollback", "LEGACY_NAME");
        var offer = issue(connection);
        jdbc.sql(
                        "ALTER TABLE laslog.platform_notification_outbox ADD CONSTRAINT fixture_binding_notice CHECK(kind<>'MINECRAFT_CONNECTION_CONFIRMED') NOT VALID")
                .update();
        try {
            assertThatThrownBy(() -> browser.confirm(one, token(offer), true, "fault"))
                    .isInstanceOf(RuntimeException.class);
        } finally {
            jdbc.sql(
                            "ALTER TABLE laslog.platform_notification_outbox DROP CONSTRAINT fixture_binding_notice")
                    .update();
        }
        assertThat(mapper.active("OFFLINE", connection.effectiveUuid())).isNull();
        assertThat(login.route("bindrollback")).isNull();
        assertThat(mapper.challenge(offer.challengeId()).state()).isEqualTo("PENDING");
        assertThat(login.connection(connection.connectionId()).state())
                .isEqualTo("AWAITING_CONFIRMATION");
    }

    @Test
    void knownRestrictionEndsConfirmedConnectionsButReversibleRestrictionKeepsOwnership() {
        var connection = connection("BindRestrict", "UUID_HINT");
        browser.confirm(one, token(issue(connection)), true, "bind");
        jdbc.sql(
                        "UPDATE laslog.platform_profiles SET suspended=true,revision=revision+1 WHERE principal_id=:id")
                .param("id", id(one))
                .update();
        assertThat(login.connection(connection.connectionId()).state()).isEqualTo("ENDED");
        assertThat(mapper.active("OFFLINE", connection.effectiveUuid()).principal())
                .isEqualTo(id(one));
        jdbc.sql(
                        "UPDATE laslog.platform_profiles SET suspended=false,revision=revision+1 WHERE principal_id=:id")
                .param("id", id(one))
                .update();
        assertThat(login.connection(connection.connectionId()).state()).isEqualTo("ENDED");
    }

    @Test
    void sameNameCaseVariantsAreDifferentIdentitiesButCannotOverrideAnExistingCompatibilityRoute() {
        var original = connection("BindCase", "LEGACY_NAME");
        browser.confirm(one, token(issue(original)), true, "one");
        var second = connection("bindcase", "UUID_HINT");
        browser.confirm(two, token(issue(second)), true, "two");
        assertThat(mapper.active("OFFLINE", original.effectiveUuid()).principal())
                .isEqualTo(id(one));
        assertThat(mapper.active("OFFLINE", second.effectiveUuid()).principal()).isEqualTo(id(two));
        assertThat(login.route("bindcase").generation()).isEqualTo(1);
    }

    @Test
    void confirmationCannotReplayFromAnotherBrowserSessionEvenForTheSamePerson() {
        var connection = connection("BindSession", "UUID_HINT");
        String token = token(issue(connection));
        browser.confirm(one, token, true, "first");
        var another =
                sessions.establishInitial(
                        UUID.randomUUID().toString(),
                        one.issuer(),
                        one.subject(),
                        "other-sid",
                        time.plusSeconds(3600),
                        time.plusSeconds(7200),
                        "las-sso",
                        "fixture",
                        new TokenSnapshot(
                                new TokenSnapshot.Token("other", time, time.plusSeconds(3600)),
                                null,
                                Set.of()));
        assertCode(
                () ->
                        browser.confirm(
                                new EntryActor(one.issuer(), one.subject(), another),
                                token,
                                true,
                                "other"),
                ApiErrorCode.CHALLENGE_USED);
    }

    @Test
    void linkedPremiumUuidHintConfirmsDirectlyAndReplayKeepsOppositeLegacyStateUntouched() {
        bindPremium();
        jdbc.sql("INSERT INTO laslog.minecraft_name_routes VALUES('directpremium','OFFLINE',7)")
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.minecraft_retry_windows VALUES('directpremium',:id,:time,:until)")
                .param("id", UUID.randomUUID())
                .param("time", time.atOffset(ZoneOffset.UTC))
                .param("until", time.plusSeconds(300).atOffset(ZoneOffset.UTC))
                .update();
        var request = established("DirectPremium", "UUID_HINT", "PREMIUM", null);
        var registered = lifecycle.register(proof, request);
        assertThat(registered.confirmationRequirement()).isEqualTo("NONE");
        assertThat(registered.stateVersion()).isEqualTo("2");
        assertThat(lifecycle.read(proof, registered.connectionId(), UUID.randomUUID()).state())
                .isEqualTo("IDENTITY_CONFIRMED");
        assertThat(lifecycle.register(proof, request)).isEqualTo(registered);
        assertThat(login.route("directpremium").mode()).isEqualTo("OFFLINE");
        assertThat(login.window("directpremium")).isNotNull();
        assertThat(mapper.connectionBinding(registered.connectionId()).principal())
                .isEqualTo(id(one));
        assertThat(
                        jdbc.sql("SELECT count(*) FROM laslog.minecraft_binding_challenges")
                                .query(Long.class)
                                .single())
                .isOne();
        assertThat(
                        jdbc.sql("SELECT count(*) FROM laslog.whitelist_entitlements")
                                .query(Long.class)
                                .single())
                .isZero();
    }

    @Test
    void premiumReleaseRejectsOlderAttemptsEvenWhenItsUtcIsEarlier() {
        bindPremium();
        ((MutableClock) clock).advance(2);
        var pending = established("PendingPremium", "LEGACY_NAME", "PREMIUM", null);
        var registered = lifecycle.register(proof, pending);
        String challenge = token(issue(registered));
        var outstanding = established("OlderPremium", "UUID_HINT", "PREMIUM", null);
        ((MutableClock) clock).advance(-1);
        jdbc.sql(
                        "UPDATE laslog.minecraft_identity_links SET state='RELEASED',ended_at=:time WHERE mode='PREMIUM' AND identity_uuid=:id AND state='ACTIVE'")
                .param("time", clock.instant().atOffset(ZoneOffset.UTC))
                .param("id", PREMIUM)
                .update();
        ((MutableClock) clock).advance(1);
        assertCode(() -> lifecycle.register(proof, outstanding), ApiErrorCode.STATE_CONFLICT);
        assertCode(
                () -> browser.confirm(one, challenge, true, "old-premium"),
                ApiErrorCode.STATE_CONFLICT);
        var fresh = established("FreshPremium", "UUID_HINT", "PREMIUM", null);
        assertThat(lifecycle.register(proof, fresh).confirmationRequirement())
                .isEqualTo("BIND_IDENTITY");
    }

    @Test
    void linkedPremiumLegacyMissingRouteStillNeedsOwnerAndRegistrationReplayUsesConfirmedRoute() {
        bindPremium();
        var request = established("LegacyPremium", "LEGACY_NAME", "PREMIUM", null);
        var registered = lifecycle.register(proof, request);
        assertThat(registered.confirmationRequirement()).isEqualTo("CONFIRM_LEGACY_ROUTE_OWNER");
        assertThat(login.connection(registered.connectionId()).state())
                .isEqualTo("AWAITING_CONFIRMATION");
        assertThat(login.route("legacypremium")).isNull();
        String token = token(issue(registered));
        assertCode(
                () -> browser.confirm(two, token, true, "wrong-owner"),
                ApiErrorCode.IDENTITY_UNAVAILABLE);
        browser.confirm(one, token, true, "owner");
        assertThat(login.route("legacypremium").mode()).isEqualTo("PREMIUM");
        assertThat(lifecycle.register(proof, request).stateVersion()).isEqualTo("2");
        assertThat(lifecycle.read(proof, registered.connectionId(), UUID.randomUUID()).state())
                .isEqualTo("IDENTITY_CONFIRMED");
    }

    @Test
    void
            linkedPremiumExistingLegacyRouteConfirmsDirectlyButChangedRouteInvalidatesReadsAndReplay() {
        bindPremium();
        jdbc.sql("INSERT INTO laslog.minecraft_name_routes VALUES('routedpremium','PREMIUM',7)")
                .update();
        var request = established("RoutedPremium", "LEGACY_NAME", "PREMIUM", 7L);
        var registered = lifecycle.register(proof, request);
        assertThat(registered.confirmationRequirement()).isEqualTo("NONE");
        assertThat(lifecycle.read(proof, registered.connectionId(), UUID.randomUUID()).state())
                .isEqualTo("IDENTITY_CONFIRMED");
        jdbc.sql(
                        "UPDATE laslog.minecraft_name_routes SET generation=8 WHERE name_key='routedpremium'")
                .update();
        assertCode(
                () -> lifecycle.read(proof, registered.connectionId(), UUID.randomUUID()),
                ApiErrorCode.STATE_CONFLICT);
        assertCode(() -> lifecycle.register(proof, request), ApiErrorCode.STATE_CONFLICT);
    }

    @Test
    void linkedOfflineRegistrationNeverSkipsPerConnectionOwnerConfirmation() {
        var first = connection("OfflineAgain", "UUID_HINT");
        browser.confirm(one, token(issue(first)), true, "first");
        var request = established("OfflineAgain", "UUID_HINT", "OFFLINE", null);
        var registered = lifecycle.register(proof, request);
        assertThat(registered.confirmationRequirement()).isEqualTo("CONFIRM_OFFLINE_CONNECTION");
        assertThat(lifecycle.read(proof, registered.connectionId(), UUID.randomUUID()).state())
                .isEqualTo("AWAITING_CONFIRMATION");
        browser.confirm(one, token(issue(registered)), true, "again");
        assertThat(lifecycle.register(proof, request).stateVersion()).isEqualTo("2");
    }

    @Test
    void confirmedReadAfterProcessTimingLossMustRequeryAndOutageCannotReturnConfirmedOrReplay() {
        bindPremium();
        var request = established("TimingPremium", "UUID_HINT", "PREMIUM", null);
        var registered = lifecycle.register(proof, request);
        int before = ssoQueries.get();
        lifecycle.accountAccess(accessService());
        ssoUnavailable.set(true);
        assertThatThrownBy(
                        () -> lifecycle.read(proof, registered.connectionId(), UUID.randomUUID()))
                .isInstanceOf(SsoStateUnavailableException.class);
        assertThatThrownBy(() -> lifecycle.register(proof, request))
                .isInstanceOf(SsoStateUnavailableException.class);
        assertThat(ssoQueries.get()).isGreaterThan(before);
        assertThat(login.connection(registered.connectionId()).state())
                .isEqualTo("IDENTITY_CONFIRMED");
        assertThat(mapper.active("PREMIUM", PREMIUM)).isNotNull();
        ssoUnavailable.set(false);
        assertThat(lifecycle.read(proof, registered.connectionId(), UUID.randomUUID()).state())
                .isEqualTo("IDENTITY_CONFIRMED");
    }

    @Test
    void trustedSsoDenialEndsDirectConnectionsAndNeverReleasesReversibleOwnership() {
        bindPremium();
        var request = established("DeniedPremium", "UUID_HINT", "PREMIUM", null);
        var registered = lifecycle.register(proof, request);
        ssoState.set(
                new SsoAccessState(
                        "bind-epoch",
                        SsoAccessState.Decision.DENIED,
                        SsoAccessState.Reason.ACCOUNT_FROZEN,
                        2,
                        time));
        access.refresh(one.subject());
        assertThat(login.connection(registered.connectionId()).state()).isEqualTo("ENDED");
        assertThat(lifecycle.read(proof, registered.connectionId(), UUID.randomUUID()).state())
                .isEqualTo("ENDED");
        assertCode(() -> lifecycle.register(proof, request), ApiErrorCode.CONNECTION_ENDED);
        assertThat(mapper.active("PREMIUM", PREMIUM).principal()).isEqualTo(id(one));
    }

    @Test
    void missingAccessServiceCannotPartiallyRegisterLinkedPremium() {
        bindPremium();
        var request = established("MissingAccess", "UUID_HINT", "PREMIUM", null);
        lifecycle.accountAccess(null);
        assertCode(() -> lifecycle.register(proof, request), ApiErrorCode.SSO_STATE_UNAVAILABLE);
        assertThat(login.connectionByNative(gateway, request.original().nativeHandle())).isNull();
        assertThat(login.attempt(request.attemptId()).state()).isEqualTo("ESTABLISHED");
    }

    @Test
    void actualFinalConfirmationSqlCrossingAttemptExpiryRollsBack() throws Exception {
        confirmationWait(300, ApiErrorCode.ATTEMPT_EXPIRED);
    }

    @Test
    void actualFinalConfirmationSqlCrossingSsoExpiryRollsBack() throws Exception {
        confirmationWait(60, ApiErrorCode.SSO_STATE_UNAVAILABLE);
    }

    @Test
    void silentlySkippedDirectConfirmationRollsBackRegistration() {
        bindPremium();
        var request = established("SkipPremium", "UUID_HINT", "PREMIUM", null);
        jdbc.sql(
                        "CREATE FUNCTION laslog.fixture_skip_confirmation() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RETURN NULL; END $$")
                .update();
        jdbc.sql(
                        "CREATE TRIGGER fixture_skip_confirmation BEFORE UPDATE ON laslog.gateway_game_connections FOR EACH ROW WHEN(NEW.state='IDENTITY_CONFIRMED') EXECUTE FUNCTION laslog.fixture_skip_confirmation()")
                .update();
        try {
            assertCode(
                    () -> lifecycle.register(proof, request),
                    ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        } finally {
            jdbc.sql("DROP TRIGGER fixture_skip_confirmation ON laslog.gateway_game_connections")
                    .update();
            jdbc.sql("DROP FUNCTION laslog.fixture_skip_confirmation()").update();
        }
        assertThat(login.connectionByNative(gateway, request.original().nativeHandle())).isNull();
        assertThat(login.attempt(request.attemptId()).state()).isEqualTo("ESTABLISHED");
    }

    private void confirmationWait(long seconds, ApiErrorCode expected) throws Exception {
        bindPremium();
        var request = established("WaitPremium", "UUID_HINT", "PREMIUM", null);
        jdbc.sql(
                        "CREATE FUNCTION laslog.fixture_confirmation_wait() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN PERFORM pg_advisory_xact_lock(190039); RETURN NEW; END $$")
                .update();
        jdbc.sql(
                        "CREATE TRIGGER fixture_confirmation_wait AFTER UPDATE ON laslog.gateway_game_connections FOR EACH ROW WHEN(NEW.state='IDENTITY_CONFIRMED') EXECUTE FUNCTION laslog.fixture_confirmation_wait()")
                .update();
        try (var connection = PG.createConnection("")) {
            connection.setAutoCommit(false);
            connection.createStatement().executeQuery("SELECT pg_advisory_xact_lock(190039)");
            try (var pool = Executors.newSingleThreadExecutor()) {
                var pending =
                        pool.submit(
                                () -> {
                                    try {
                                        lifecycle.register(proof, request);
                                        return (ApiErrorCode) null;
                                    } catch (ApiException denied) {
                                        return denied.code();
                                    }
                                });
                try {
                    org.awaitility.Awaitility.await()
                            .atMost(Duration.ofSeconds(5))
                            .until(
                                    () ->
                                            jdbc.sql(
                                                            "SELECT EXISTS(SELECT 1 FROM pg_stat_activity WHERE wait_event_type='Lock' AND query LIKE '%UPDATE laslog.gateway_game_connections SET state=''IDENTITY_CONFIRMED''%')")
                                                    .query(Boolean.class)
                                                    .single());
                    ((MutableClock) clock).advance(seconds);
                } finally {
                    connection.commit();
                }
                assertThat(pending.get(10, TimeUnit.SECONDS)).isEqualTo(expected);
            }
        } finally {
            jdbc.sql("DROP TRIGGER fixture_confirmation_wait ON laslog.gateway_game_connections")
                    .update();
            jdbc.sql("DROP FUNCTION laslog.fixture_confirmation_wait()").update();
        }
        assertThat(login.connectionByNative(gateway, request.original().nativeHandle())).isNull();
        assertThat(login.attempt(request.attemptId()).state()).isEqualTo("ESTABLISHED");
    }

    private SsoAccessObservationService accessService() {
        return new SsoAccessObservationService(
                subject -> {
                    ssoQueries.incrementAndGet();
                    if (ssoUnavailable.get()) throw new SsoStateUnavailableException();
                    return ssoState.get();
                },
                observations,
                "https://auth.example",
                new org.las.log.time.TimeAuthority(
                        clock, () -> Duration.between(time, clock.instant()).toNanos()),
                null);
    }

    private void bindPremium() {
        var registered =
                lifecycle.register(proof, established("SeedPremium", "UUID_HINT", "PREMIUM", null));
        browser.confirm(one, token(issue(registered)), true, "seed-premium");
    }

    private RegistrationRequest established(String name, String method, String mode, Long route) {
        UUID handle = UUID.randomUUID(),
                operation = UUID.randomUUID(),
                attempt = BusinessIds.at(clock.instant());
        UUID uuid = mode.equals("PREMIUM") ? PREMIUM : GatewayLoginService.offline(name);
        boolean hint = method.equals("UUID_HINT");
        Instant issued = clock.instant();
        login.ensureNative(gateway, handle, issued);
        var row =
                new GatewayLoginMapper.Attempt(
                        attempt,
                        gateway,
                        handle,
                        operation,
                        "a".repeat(64),
                        name,
                        name.toLowerCase(Locale.ROOT),
                        hint ? 764 : 758,
                        hint ? 764 : 758,
                        hint ? "CLIENT" : "ABSENT",
                        hint ? uuid : null,
                        "ROUTING",
                        method,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        issued,
                        issued.plusSeconds(300));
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
                        method,
                        mode,
                        mode.equals("PREMIUM") ? uuid : null,
                        route == null ? "PROFILE_ABSENT" : "LEGACY_ROUTE",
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
                        BusinessIds.at(issued),
                        gateway,
                        handle,
                        1,
                        "RESULT",
                        mode.equals("PREMIUM") ? "SESSION_VERIFIED" : "OFFLINE_ESTABLISHED",
                        mode,
                        uuid,
                        name,
                        null,
                        issued));
        return new RegistrationRequest(
                UUID.randomUUID(),
                attempt,
                new Identity(handle, 1, mode, uuid, name),
                new Effective(uuid, name, mode));
    }

    private Registered connection(String name, String method) {
        UUID handle = UUID.randomUUID(),
                operation = UUID.randomUUID(),
                attempt = BusinessIds.at(time),
                id = BusinessIds.at(time);
        UUID uuid = GatewayLoginService.offline(name);
        login.ensureNative(gateway, handle, time);
        var row =
                new GatewayLoginMapper.Attempt(
                        attempt,
                        gateway,
                        handle,
                        operation,
                        "a".repeat(64),
                        name,
                        name.toLowerCase(Locale.ROOT),
                        method.equals("UUID_HINT") ? 764 : 758,
                        758,
                        method.equals("UUID_HINT") ? "CLIENT" : "ABSENT",
                        method.equals("UUID_HINT") ? UUID.randomUUID() : null,
                        "ROUTING",
                        method,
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
        var decided =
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
                        method,
                        "OFFLINE",
                        null,
                        "PROFILE_ABSENT",
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        row.issuedAt(),
                        row.expiresAt());
        login.decide(decided);
        login.established(attempt);
        login.insertObservation(
                new GatewayLoginMapper.Observation(
                        BusinessIds.at(time),
                        gateway,
                        handle,
                        1,
                        "RESULT",
                        "OFFLINE_ESTABLISHED",
                        "OFFLINE",
                        uuid,
                        name,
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
                        "OFFLINE",
                        uuid,
                        name,
                        "BIND_IDENTITY",
                        "AWAITING_CONFIRMATION",
                        1,
                        time,
                        time.plusSeconds(600),
                        null));
        login.registered(attempt);
        return new Registered(
                UUID.randomUUID(), attempt, handle, id, "OFFLINE", uuid, "BIND_IDENTITY", "1");
    }

    private BindingProtocol.Offer issue(Registered connection) {
        return binding.issue(
                proof,
                connection.connectionId(),
                new BindingProtocol.IssueRequest(UUID.randomUUID(), null));
    }

    private static String token(BindingProtocol.Offer offer) {
        return offer.confirmationUrl().split("#token=", 2)[1];
    }

    private EntryActor actor() {
        UUID subject = UUID.randomUUID();
        var handle =
                sessions.establishInitial(
                        UUID.randomUUID().toString(),
                        "https://auth.example",
                        subject,
                        "sid-" + subject,
                        time.plusSeconds(3600),
                        time.plusSeconds(7200),
                        "las-sso",
                        "fixture",
                        new TokenSnapshot(
                                new TokenSnapshot.Token("fixture", time, time.plusSeconds(3600)),
                                null,
                                Set.of()));
        UUID id = UUID.randomUUID();
        entry.ensurePrincipal(
                new EntryMapper.Principal(id, "https://auth.example", subject, false));
        entry.insertProfile(id, time, true);
        return new EntryActor("https://auth.example", subject, handle);
    }

    private UUID id(EntryActor actor) {
        return entry.findPrincipal(actor.issuer(), actor.subject()).id();
    }

    private static void assertCode(
            org.assertj.core.api.ThrowableAssert.ThrowingCallable work, ApiErrorCode code) {
        assertThatThrownBy(work)
                .isInstanceOf(ApiException.class)
                .satisfies(failure -> assertThat(((ApiException) failure).code()).isEqualTo(code));
    }

    private static final class MutableClock extends Clock {
        volatile Instant time;

        MutableClock(Instant time) {
            this.time = time;
        }

        void advance(long seconds) {
            time = time.plusSeconds(seconds);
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
