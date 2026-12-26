package org.las.log.gateway.activity;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.las.log.LasLogApplication;
import org.las.log.api.BusinessIds;
import org.las.log.gateway.GatewayCredentials;
import org.las.log.gateway.GatewayServiceIdentity;
import org.las.log.gateway.activity.infrastructure.ActivityBrowserMapper;
import org.las.log.gateway.admission.GatewayAdmissionService;
import org.las.log.gateway.binding.infrastructure.MinecraftBindingMapper;
import org.las.log.gateway.infrastructure.GatewayEndpointMapper;
import org.las.log.gateway.infrastructure.GatewayMapper;
import org.las.log.gateway.login.GatewayLoginService;
import org.las.log.gateway.login.GatewayNativeTermination;
import org.las.log.gateway.login.LoginProtocol.NativeEndRequest;
import org.las.log.gateway.login.infrastructure.GatewayLoginMapper;
import org.las.log.identity.access.JdbcSsoAccessObservationRepository;
import org.las.log.identity.access.SsoAccessObservationService;
import org.las.log.identity.access.SsoAccessState;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.server.infrastructure.ServerMapper;
import org.las.log.server.infrastructure.WhitelistReviewMapper;
import org.las.log.time.TimeAuthority;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Actual authenticated gateway HTTP and Flyway-managed PostgreSQL; native login facts and OP
 * identity are fixtures.
 */
@SpringBootTest(
        classes = {LasLogApplication.class, GatewayActivityIntegrationTest.Fixture.class},
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
            "laslog.gateway.enabled=true",
            "laslog.gateway.development-loopback-http=true",
            "laslog.gateway.active-digest-key-id=fixture",
            "laslog.gateway.digest-keys.fixture=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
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
            "laslog.gateway.binding.enabled=true",
            "laslog.sso.public-origin=https://log.example",
            "laslog.gateway.binding.active-digest-key-id=fixture",
            "laslog.gateway.binding.digest-keys.fixture=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
            "laslog.gateway.binding.minimum-replacement-interval=PT0.001S",
            "laslog.gateway.binding.maximum-challenges-per-connection=10",
            "laslog.gateway.admission.enabled=true",
            "laslog.gateway.admission.decision-validity=PT2S",
            "laslog.gateway.admission.maximum-operations-per-connection=100",
            "laslog.activity.enabled=true",
            "laslog.activity.heartbeat-seconds=30"
        })
@Testcontainers(disabledWithoutDocker = true)
class GatewayActivityIntegrationTest {
    private static final String ISSUER = "https://auth.example";
    private static final String EPOCH = "activity-fixture";
    private static final Instant START = Instant.parse("2026-10-13T12:00:01Z");
    private static final LocalDate DAY = LocalDate.of(2026, 10, 13);
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Container @ServiceConnection
    static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:18.4-alpine");

    @Autowired JdbcClient jdbc;
    @Autowired FixtureClock clock;
    @Autowired TimeAuthority time;
    @Autowired EntryMapper entry;
    @Autowired GatewayMapper gateways;
    @Autowired GatewayEndpointMapper endpoints;
    @Autowired GatewayCredentials credentials;
    @Autowired GatewayServiceIdentity identities;
    @Autowired GatewayLoginMapper login;
    @Autowired GatewayNativeTermination termination;
    @Autowired MinecraftBindingMapper binding;
    @Autowired SsoAccessObservationService access;
    @Autowired GatewayAdmissionService admission;
    @Autowired ServerMapper servers;
    @Autowired WhitelistReviewMapper whitelist;
    @Autowired ActivityBrowserMapper activityReads;
    @Autowired PlatformTransactionManager transactions;
    @LocalServerPort int port;

    @Autowired org.las.log.gateway.binding.MinecraftDisplay profileGame;

    private HttpClient http;
    private UUID gateway;
    private String bearer;
    private Target target;

    @BeforeEach
    void setup() {
        http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
        gateway = UUID.randomUUID();
        var secret = credentials.issue(gateway);
        bearer = secret.token();
        var now = time.instant();
        gateways.insert(
                new GatewayMapper.Row(
                        gateway,
                        "Activity fixture",
                        "ACTIVE",
                        0,
                        1,
                        secret.keyId(),
                        secret.digest(),
                        now,
                        now,
                        null));
        endpoints.ensure(gateway, now);
        target = target("game");
    }

    @AfterEach
    void closeHttp() {
        http.shutdownNow();
    }

    @Test
    void completeRetryReturnsTheSameTokenWithoutRenewingPresenceOrPlaytime() throws Exception {
        var player = arrived(target, "Reporter");
        var lease = acquire();
        var token = send(heartbeat(lease, 1, lease.token(), player.arrival()));
        clock.advance(30);
        var second = heartbeat(lease, 2, token, player.arrival());
        var next = send(second);
        var observed = time.instant();
        assertThat(playtimeMicros(player)).isEqualTo(30_000_000);
        var identity = profileGame.bindings(player.principal(), null, null, 2).getFirst();
        assertThat(identity.gameName()).isEqualTo("Reporter");
        assertThat(identity.defaultDisplay()).isTrue();
        assertThat(identity.lastObservedAt()).isEqualTo(observed);
        assertThat(identity.playtimeSeconds()).isEqualTo(30);
        var summary = profileGame.summaries(List.of(player.principal())).getFirst();
        assertThat(summary.defaultGameName()).isEqualTo("Reporter");
        assertThat(summary.playtimeSeconds()).isEqualTo(30);
        assertThat(summary.lastObservedAt()).isEqualTo(observed);
        assertThat(profileGame.accounts(player.principal()))
                .containsExactly(
                        new org.las.log.gateway.binding.MinecraftDisplay.Account(
                                "OFFLINE", "Reporter", true, observed, 30L));

        clock.advance(10);
        assertThat(send(second)).isEqualTo(next);
        assertThat(population(target).observedAt()).isEqualTo(observed);
        assertThat(playtimeMicros(player)).isEqualTo(30_000_000);
        assertThat(profileGame.bindings(player.principal(), null, null, 2).getFirst())
                .isEqualTo(identity);
        assertError(post(heartbeat(lease, 2, token)), 409, "STATE_CONFLICT");

        clock.advance(79); // One second before the *accepted* heartbeat's freshness deadline.
        assertThat(send(second)).isEqualTo(next);
        assertThat(population(target).count()).isOne();
        clock.advance(1);
        assertError(post(second), 409, "STATE_CONFLICT");
        assertThat(population(target).fresh()).isZero();

        var replacement = acquire();
        assertError(post(second), 409, "STATE_CONFLICT");
        send(heartbeat(replacement, 1, replacement.token(), player.arrival()));
        assertThat(playtimeMicros(player)).isEqualTo(30_000_000);
    }

    @Test
    void charactersSharePeopleCountsButKeepDistinctRosterPositionsAndFreshness() throws Exception {
        clock.advance(90); // Exclude reporters assigned by earlier test methods from the aggregate.
        var first = arrived(target, "FirstRole");
        var second = arrived(target, "SecondRole", first);
        var lease = acquire();
        var token = send(heartbeat(lease, 1, lease.token(), first.arrival(), second.arrival()));
        var observation = time.instant();
        assertThat(population(target).count()).isOne();
        assertThat(population(target).roles()).isEqualTo(2);
        var community =
                activityReads.populations(time.generation(), observation, 90, true).stream()
                        .filter(row -> row.server() == null)
                        .findFirst()
                        .orElseThrow();
        assertThat(community.count()).isOne();
        assertThat(community.roles()).isEqualTo(2);

        var firstPage =
                activityReads
                        .online(time.generation(), observation, 90, target.id(), null, null, 1)
                        .getFirst();
        var nextPage =
                activityReads
                        .online(
                                time.generation(),
                                observation,
                                90,
                                target.id(),
                                firstPage.mode(),
                                firstPage.minecraftId(),
                                1)
                        .getFirst();
        assertThat(List.of(firstPage.gameName(), nextPage.gameName()))
                .containsExactlyInAnyOrder("FirstRole", "SecondRole");
        assertThat(firstPage.principal()).isEqualTo(first.principal());
        assertThat(nextPage.principal()).isEqualTo(first.principal());
        var end =
                activityReads
                        .online(
                                time.generation(),
                                observation,
                                90,
                                target.id(),
                                nextPage.mode(),
                                nextPage.minecraftId(),
                                1)
                        .getFirst();
        assertThat(end.principal()).isNull();
        assertThat(end.observedAt()).isEqualTo(observation);
        assertThat(end.fresh()).isOne();

        clock.advance(30);
        token = send(heartbeat(lease, 2, token));
        assertThat(population(target).fresh()).isOne();
        assertThat(population(target).count()).isZero();
        assertThat(population(target).roles()).isZero();

        clock.advance(30);
        send(heartbeat(lease, 3, token, first.arrival(), second.arrival()));
        addIdleReporter();
        assertThat(population(target).expected()).isEqualTo(2);
        assertThat(population(target).fresh()).isOne();
        assertThat(
                        activityReads.online(
                                time.generation(), time.instant(), 90, target.id(), null, null, 21))
                .hasSize(2)
                .allSatisfy(
                        row -> {
                            assertThat(row.expected()).isEqualTo(2);
                            assertThat(row.fresh()).isOne();
                        });

        clock.advance(90);
        var stale =
                activityReads
                        .online(time.generation(), time.instant(), 90, target.id(), null, null, 21)
                        .getFirst();
        assertThat(stale.expected()).isEqualTo(2);
        assertThat(stale.fresh()).isZero();
        assertThat(stale.observedAt()).isNull();
        assertThat(stale.principal()).isNull();
        assertThat(population(target).roles()).isZero();
    }

    @Test
    void participationCountsPeopleWithinInclusiveWindowsAndTruncatesOnlyAfterSumming() {
        var day = time.instant().atZone(ActivityBrowserService.DAY_ZONE).toLocalDate();
        var first = UUID.randomUUID();
        var second = UUID.randomUUID();
        duration(first, day, 600_000);
        duration(first, day.minusDays(1), 600_000);
        duration(second, day.minusDays(6), 800_000);
        duration(second, day.minusDays(7), 100_000);
        duration(UUID.randomUUID(), day.minusDays(29), 500_000);
        duration(UUID.randomUUID(), day.minusDays(30), 399_999);
        duration(UUID.randomUUID(), day.plusDays(1), 99_000_000);

        assertThat(activityReads.participation(target.id(), day))
                .isEqualTo(new ActivityBrowserMapper.Participation(1, 2, 3, 4, 2));
    }

    private void duration(UUID person, LocalDate day, long micros) {
        jdbc.sql(
                        "INSERT INTO laslog.activity_playtime_daily(principal_id,stat_day,scope,server_id,duration_us) VALUES (:person,:day,1,:server,:micros)")
                .param("person", person)
                .param("day", day)
                .param("server", target.id())
                .param("micros", micros)
                .update();
    }

    private void addIdleReporter() {
        var idle = UUID.randomUUID();
        var secret = credentials.issue(idle);
        var now = time.instant();
        gateways.insert(
                new GatewayMapper.Row(
                        idle,
                        "Idle reporter",
                        "ACTIVE",
                        0,
                        1,
                        secret.keyId(),
                        secret.digest(),
                        now,
                        now,
                        null));
        gateways.addScope(idle, target.id());
        endpoints.ensure(idle, now);
        endpoints.insert(
                new GatewayEndpointMapper.Endpoint(
                        UUID.randomUUID(),
                        idle,
                        target.name(),
                        "127.0.0.1",
                        25566,
                        true,
                        0,
                        target.id(),
                        now));
    }

    @Test
    void partialAcceptanceWithLostReplyRequiresRenegotiationWithoutExtendingTheLease()
            throws Exception {
        var present = arrived(target, "Present");
        var closed = arrived(target, "Departing");
        var lease = acquire();
        var token = send(heartbeat(lease, 1, lease.token(), present.arrival(), closed.arrival()));
        var firstObserved = time.instant();
        clock.advance(30);
        termination.endNative(
                identities.authenticate(bearer),
                closed.handle(),
                new NativeEndRequest(
                        UUID.randomUUID(), "NATIVE_CHANNEL_CLOSED", null, null, null, null));

        var former = closed.arrival();
        var unknown =
                new Arrival(
                        former.connectionId(),
                        former.serverId(),
                        UUID.randomUUID(),
                        former.arrivalSequence());
        assertError(
                post(heartbeat(lease, 2, token, present.arrival(), unknown)),
                400,
                "INVALID_REQUEST");
        assertThat(population(target).observedAt()).isEqualTo(firstObserved);
        assertThat(playtimeMicros(present)).isZero();

        var second = heartbeat(lease, 2, token, present.arrival(), former);
        // Commit on the real server without consuming the acknowledgement/token at the caller.
        assertThat(
                        http.send(
                                        request("heartbeat", second, bearer),
                                        HttpResponse.BodyHandlers.discarding())
                                .statusCode())
                .isEqualTo(200);
        var partialObserved = time.instant();
        assertThat(population(target).count()).isOne();
        assertThat(playtimeMicros(present)).isEqualTo(30_000_000);
        assertThat(playtimeMicros(closed)).isZero();
        assertThat(hasReplayDigest()).isFalse();

        clock.advance(89);
        assertError(post(second), 409, "STATE_CONFLICT");
        assertError(post(heartbeat(lease, 2, token, present.arrival())), 409, "STATE_CONFLICT");
        assertError(post(heartbeat(lease, 3, token, present.arrival())), 409, "STATE_CONFLICT");
        assertError(postSession(bearer), 409, "STATE_CONFLICT");
        assertThat(population(target).observedAt()).isEqualTo(partialObserved);
        assertThat(playtimeMicros(present)).isEqualTo(30_000_000);

        clock.advance(1);
        var replacement = acquire();
        assertError(post(second), 409, "STATE_CONFLICT");
        var renewed = send(heartbeat(replacement, 1, replacement.token(), present.arrival()));
        assertThat(playtimeMicros(present)).isEqualTo(30_000_000);
        clock.advance(30);
        send(heartbeat(replacement, 2, renewed, present.arrival()));
        assertThat(playtimeMicros(present)).isEqualTo(60_000_000);
    }

    @Test
    void overlappingCurrentBindingsDoNotInflatePersonalTimeAndReleaseDoesNotSubtractIt()
            throws Exception {
        var first = arrived(target, "FirstPlayer");
        var second = arrived(target, "SecondPlayer", first);
        var lease = acquire();
        var token = send(heartbeat(lease, 1, lease.token(), first.arrival(), second.arrival()));
        clock.advance(30);
        send(heartbeat(lease, 2, token, first.arrival(), second.arrival()));
        var bindings = profileGame.bindings(first.principal(), null, null, 3);
        assertThat(bindings)
                .extracting(
                        org.las.log.identity.session.OwnMinecraftIdentities.Binding
                                ::playtimeSeconds)
                .containsExactly(30L, 30L);
        assertThat(profileGame.summaries(List.of(first.principal())).getFirst().playtimeSeconds())
                .isEqualTo(30);
        UUID firstRef =
                bindings.stream()
                        .filter(row -> row.gameName().equals("FirstPlayer"))
                        .findFirst()
                        .orElseThrow()
                        .linkRef();
        new TransactionTemplate(transactions)
                .executeWithoutResult(
                        status -> {
                            entry.exclusiveGate();
                            jdbc.sql(
                                            "UPDATE laslog.minecraft_identity_links SET state='RELEASED',ended_at=now() WHERE link_id=:id")
                                    .param("id", firstRef)
                                    .update();
                        });
        assertThat(profileGame.accounts(first.principal()))
                .containsExactly(
                        new org.las.log.gateway.binding.MinecraftDisplay.Account(
                                "OFFLINE", "SecondPlayer", true, time.instant(), 30L));
        assertThat(profileGame.summaries(List.of(first.principal())).getFirst().playtimeSeconds())
                .isEqualTo(30);
    }

    @Test
    void trustedAccountDeletionErasesTheLatestReceiptAndCannotCreateAnotherFromDeletedEvidence()
            throws Exception {
        var present = arrived(target, "Remaining");
        var deleted = arrived(target, "DeletedUser");
        var lease = acquire();
        var token = send(heartbeat(lease, 1, lease.token(), present.arrival(), deleted.arrival()));
        clock.advance(30);
        var second = heartbeat(lease, 2, token, present.arrival(), deleted.arrival());
        var current = send(second);
        assertThat(playtimeMicros(deleted)).isEqualTo(30_000_000);
        assertThat(population(target).count()).isEqualTo(2);
        var binding = profileGame.bindings(deleted.principal(), null, null, 2).getFirst();
        jdbc.sql("INSERT INTO laslog.profile_foreground_visits VALUES (:id,:at)")
                .param("id", deleted.principal())
                .param("at", time.instant().atOffset(ZoneOffset.UTC))
                .update();

        clock.advance(5);
        new TransactionTemplate(transactions)
                .executeWithoutResult(
                        status -> {
                            entry.exclusiveGate();
                            jdbc.sql(
                                            """
                    INSERT INTO laslog.project_trusted_deleted_subjects(issuer,subject,deleted_at,first_eligible_at,audit_id)
                    VALUES (:issuer,:subject,:at,:at,:audit)
                    """)
                                    .param("issuer", ISSUER)
                                    .param("subject", deleted.subject())
                                    .param("at", time.instant().atOffset(ZoneOffset.UTC))
                                    .param("audit", UUID.randomUUID())
                                    .update();
                        });
        assertThat(hasReplayDigest()).isFalse();
        assertError(post(second), 409, "STATE_CONFLICT");
        assertThat(population(target).count()).isOne();
        assertThat(playtimeMicros(deleted)).isZero();
        assertThat(profileGame.accounts(deleted.principal())).isEmpty();
        assertThat(profileGame.summaries(List.of(deleted.principal()))).isEmpty();
        assertThat(
                        jdbc.sql(
                                        """
                        SELECT NOT EXISTS(SELECT 1 FROM laslog.minecraft_display_defaults WHERE principal_id=:id)
                           AND NOT EXISTS(SELECT 1 FROM laslog.minecraft_display_names WHERE link_id=:link)
                           AND NOT EXISTS(SELECT 1 FROM laslog.minecraft_binding_observations WHERE link_id=:link)
                           AND NOT EXISTS(SELECT 1 FROM laslog.minecraft_binding_activity_days WHERE link_id=:link)
                           AND NOT EXISTS(SELECT 1 FROM laslog.profile_foreground_visits WHERE principal_id=:id)
                        """)
                                .param("id", deleted.principal())
                                .param("link", binding.linkRef())
                                .query(Boolean.class)
                                .single())
                .isTrue();

        var third = heartbeat(lease, 3, current, present.arrival(), deleted.arrival());
        send(third);
        assertThat(hasReplayDigest()).isFalse();
        assertError(post(third), 409, "STATE_CONFLICT");
        assertThat(population(target).count()).isOne();
        assertThat(playtimeMicros(deleted)).isZero();
        assertThat(playtimeMicros(present)).isEqualTo(35_000_000);
    }

    @Test
    void serverRootPurgeErasesTheLatestReceiptAndLateHeartbeatsCannotRestoreIt() throws Exception {
        var removed = target("removed");
        var present = arrived(target, "OtherServer");
        var former = arrived(removed, "RemovedServer");
        var lease = acquire();
        var token = send(heartbeat(lease, 1, lease.token(), present.arrival(), former.arrival()));
        clock.advance(30);
        var second = heartbeat(lease, 2, token, present.arrival(), former.arrival());
        var current = send(second);
        assertThat(population(removed).count()).isOne();
        assertThat(playtime(former))
                .anySatisfy(row -> assertThat(row.serverId()).isEqualTo(removed.id()));

        clock.advance(5);
        new TransactionTemplate(transactions)
                .executeWithoutResult(
                        status -> {
                            entry.exclusiveGate();
                            jdbc.sql(
                                            "INSERT INTO laslog.server_suppression_roots VALUES (:server,:ledger,1,:at,1,:audit,:execution)")
                                    .param("server", removed.id())
                                    .param("ledger", UUID.randomUUID())
                                    .param("at", time.instant().atOffset(ZoneOffset.UTC))
                                    .param("audit", UUID.randomUUID())
                                    .param("execution", UUID.randomUUID())
                                    .update();
                            jdbc.sql("SELECT laslog.purge_suppressed_server(:server)")
                                    .param("server", removed.id())
                                    .query(Integer.class)
                                    .single();
                        });
        assertThat(hasReplayDigest()).isFalse();
        assertError(post(second), 409, "STATE_CONFLICT");

        var third = heartbeat(lease, 3, current, present.arrival(), former.arrival());
        send(third);
        assertThat(hasReplayDigest()).isFalse();
        assertError(post(third), 409, "STATE_CONFLICT");
        assertThat(activityReads.visibleServer(removed.id())).isFalse();
        assertThat(playtime(former))
                .noneSatisfy(row -> assertThat(row.serverId()).isEqualTo(removed.id()));
        assertThat(playtimeMicros(former)).isEqualTo(30_000_000);
        assertThat(population(target).count()).isOne();
        assertThat(playtimeMicros(present)).isEqualTo(35_000_000);
    }

    @Test
    void rotatedCredentialCannotFetchOrContinueAnOldActivityGeneration() throws Exception {
        var lease = acquire();
        var first = heartbeat(lease, 1, lease.token());
        var next = send(first);
        var oldBearer = bearer;
        var rotated = credentials.issue(gateway);
        new TransactionTemplate(transactions)
                .executeWithoutResult(
                        status -> {
                            entry.exclusiveGate();
                            gateways.rotate(
                                    gateway, rotated.keyId(), rotated.digest(), time.instant());
                        });
        bearer = rotated.token();
        assertError(
                http.send(
                        request("heartbeat", first, oldBearer),
                        HttpResponse.BodyHandlers.ofString()),
                401,
                "AUTHENTICATION_REQUIRED");
        assertError(postSession(oldBearer), 401, "AUTHENTICATION_REQUIRED");
        assertError(post(first), 409, "STATE_CONFLICT");
        assertError(post(heartbeat(lease, 2, next)), 409, "STATE_CONFLICT");

        var replacement = acquire();
        send(heartbeat(replacement, 1, replacement.token()));
    }

    private record Lease(String generation, String token) {}

    private record Target(UUID id, String name) {}

    private record Arrival(
            UUID connectionId, UUID serverId, UUID transferId, String arrivalSequence) {}

    private record Player(UUID principal, UUID subject, UUID handle, Arrival arrival) {}

    private Lease acquire() throws IOException, InterruptedException {
        var data = success(postSession(bearer));
        return new Lease(
                data.get("generation").stringValue(), data.get("freshnessToken").stringValue());
    }

    private static String heartbeat(Lease lease, int sequence, String token, Arrival... arrivals) {
        return JSON.writeValueAsString(
                Map.of(
                        "generation",
                        lease.generation(),
                        "sequence",
                        Integer.toString(sequence),
                        "freshnessToken",
                        token,
                        "active",
                        List.of(arrivals)));
    }

    private HttpRequest request(String operation, String body, String key) {
        return HttpRequest.newBuilder(
                        URI.create(
                                "http://127.0.0.1:"
                                        + port
                                        + "/api/v1/gateway/activity/"
                                        + operation))
                .timeout(Duration.ofSeconds(5))
                .header("Authorization", "Bearer " + key)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
    }

    private HttpResponse<String> postSession(String key) throws IOException, InterruptedException {
        return http.send(request("session", "{}", key), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> post(String body) throws IOException, InterruptedException {
        return http.send(request("heartbeat", body, bearer), HttpResponse.BodyHandlers.ofString());
    }

    private String send(String body) throws IOException, InterruptedException {
        return success(post(body)).get("freshnessToken").stringValue();
    }

    private static JsonNode success(HttpResponse<String> response) {
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        return JSON.readTree(response.body()).get("data");
    }

    private static void assertError(HttpResponse<String> response, int status, String code) {
        assertThat(response.statusCode()).as(response.body()).isEqualTo(status);
        assertThat(JSON.readTree(response.body()).get("error").get("code").stringValue())
                .isEqualTo(code);
    }

    private ActivityBrowserMapper.PopulationRow population(Target scope) {
        return activityReads.populations(time.generation(), time.instant(), 90, true).stream()
                .filter(row -> scope.id().equals(row.server()))
                .findFirst()
                .orElseThrow();
    }

    private List<ActivityBrowserMapper.TimeRow> playtime(Player player) {
        return activityReads.own(player.principal(), DAY, DAY.plusDays(1));
    }

    private long playtimeMicros(Player player) {
        return playtime(player).stream()
                .filter(row -> row.scope() == 0)
                .mapToLong(ActivityBrowserMapper.TimeRow::micros)
                .sum();
    }

    // HTTP 409 alone cannot establish that an unservable digest was actually erased.
    private boolean hasReplayDigest() {
        return jdbc.sql(
                        "SELECT payload_hash IS NOT NULL FROM laslog.activity_gateway_sessions WHERE gateway_id=:gateway")
                .param("gateway", gateway)
                .query(Boolean.class)
                .single();
    }

    private Target target(String name) {
        var id = UUID.randomUUID();
        var now = time.instant();
        servers.insert(
                new ServerMapper.Row(id, name, null, "ACTIVE", "PAUSED", 0, null, 0, now, now));
        gateways.addScope(gateway, id);
        endpoints.insert(
                new GatewayEndpointMapper.Endpoint(
                        UUID.randomUUID(), gateway, name, "127.0.0.1", 25566, true, 0, id, now));
        return new Target(id, name);
    }

    private Player arrived(Target destination, String name) {
        return arrived(destination, name, null);
    }

    private Player arrived(Target destination, String name, Player owner) {
        var now = time.instant();
        UUID principal = owner == null ? UUID.randomUUID() : owner.principal();
        UUID subject = owner == null ? UUID.randomUUID() : owner.subject();
        UUID handle = UUID.randomUUID();
        UUID attempt = BusinessIds.at(now),
                connection = BusinessIds.at(now),
                identity = GatewayLoginService.offline(name);
        var nameKey = name.toLowerCase(java.util.Locale.ROOT);
        var loginOperation = UUID.randomUUID();
        var declared = UUID.randomUUID();
        var fingerprint = "a".repeat(64);
        var attemptEnd = now.plusSeconds(300);
        if (owner == null) {
            entry.ensurePrincipal(new EntryMapper.Principal(principal, ISSUER, subject, false));
            entry.insertProfile(principal, now, true);
        }
        login.ensureNative(gateway, handle, now);
        login.insertAttempt(
                new GatewayLoginMapper.Attempt(
                        attempt,
                        gateway,
                        handle,
                        loginOperation,
                        fingerprint,
                        name,
                        nameKey,
                        764,
                        764,
                        "CLIENT",
                        declared,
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
                        now,
                        attemptEnd));
        login.decide(
                new GatewayLoginMapper.Attempt(
                        attempt,
                        gateway,
                        handle,
                        loginOperation,
                        fingerprint,
                        name,
                        nameKey,
                        764,
                        764,
                        "CLIENT",
                        declared,
                        "DECIDED",
                        "UUID_HINT",
                        "OFFLINE",
                        null,
                        "UUID_PROFILE_MISMATCH",
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        now,
                        attemptEnd));
        login.established(attempt);
        login.insertObservation(
                new GatewayLoginMapper.Observation(
                        BusinessIds.at(now),
                        gateway,
                        handle,
                        1,
                        "RESULT",
                        "OFFLINE_ESTABLISHED",
                        "OFFLINE",
                        identity,
                        name,
                        null,
                        now));
        login.insertConnection(
                new GatewayLoginMapper.Connection(
                        connection,
                        gateway,
                        handle,
                        attempt,
                        UUID.randomUUID(),
                        "b".repeat(64),
                        "OFFLINE",
                        identity,
                        name,
                        "BIND_IDENTITY",
                        "AWAITING_CONFIRMATION",
                        1,
                        now,
                        now.plusSeconds(600),
                        null));
        login.registered(attempt);
        UUID link = BusinessIds.at(now);
        binding.insertLink(
                new MinecraftBindingMapper.Link(
                        link, "OFFLINE", identity, principal, now, null, "ACTIVE"));
        binding.confirmConnection(
                connection,
                link,
                principal,
                null,
                access.current(subject).state().stateEpoch(),
                now);

        UUID entitlement = UUID.randomUUID();
        if (owner == null)
            new TransactionTemplate(transactions)
                    .executeWithoutResult(
                            status -> {
                                whitelist.insertEntitlement(
                                        new WhitelistReviewMapper.Entitlement(
                                                entitlement,
                                                principal,
                                                destination.id(),
                                                null,
                                                "DIRECT_GRANT",
                                                "MEMBER",
                                                now,
                                                null,
                                                "ACTIVE",
                                                0,
                                                null));
                                jdbc.sql(
                                                "INSERT INTO laslog.whitelist_direct_grants VALUES (:id,:p,:s,:p,'fixture grant',true,:at)")
                                        .param("id", entitlement)
                                        .param("p", principal)
                                        .param("s", destination.id())
                                        .param("at", now.atOffset(ZoneOffset.UTC))
                                        .update();
                            });
        UUID transfer = UUID.randomUUID();
        var decision =
                admission.evaluate(
                        identities.authenticate(bearer),
                        connection,
                        new GatewayAdmissionService.Request(
                                transfer, 1, null, destination.name(), 0L));
        assertThat(decision.decision())
                .as("admission reason: %s", decision.reasonCode())
                .isEqualTo("ALLOW");
        return new Player(
                principal,
                subject,
                handle,
                new Arrival(connection, destination.id(), transfer, "1"));
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Fixture {
        @Bean
        FixtureClock clock() {
            return new FixtureClock();
        }

        @Bean
        @Primary
        TimeAuthority testTime(FixtureClock clock) {
            InstantSource wall = clock::instant;
            return new TimeAuthority(wall.withZone(ZoneOffset.UTC), clock.nanos::get);
        }

        @Bean
        SsoAccessObservationService access(
                JdbcSsoAccessObservationRepository repository, TimeAuthority time) {
            return new SsoAccessObservationService(
                    subject ->
                            new SsoAccessState(
                                    EPOCH,
                                    SsoAccessState.Decision.ALLOWED,
                                    SsoAccessState.Reason.ACTIVE,
                                    1,
                                    START),
                    repository,
                    ISSUER,
                    time,
                    null);
        }
    }

    static final class FixtureClock {
        private final AtomicLong nanos = new AtomicLong();

        void advance(long seconds) {
            nanos.addAndGet(Duration.ofSeconds(seconds).toNanos());
        }

        Instant instant() {
            return START.plusNanos(nanos.get());
        }
    }
}
