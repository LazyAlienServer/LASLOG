package org.las.log.gateway.binding;

import static org.assertj.core.api.Assertions.*;

import java.time.*;
import java.util.*;
import java.util.concurrent.*;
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
import org.las.log.time.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.*;

@SpringBootTest(classes = LasLogApplication.class)
@Testcontainers
class OfflineReleaseFreshChallengeTest {
    @Container @ServiceConnection
    static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:18.4-alpine");

    @Autowired JdbcClient jdbc;
    @Autowired EntryMapper entry;
    @Autowired GatewayMapper gateways;
    @Autowired org.las.log.server.infrastructure.ServerMapper servers;
    @Autowired GatewayLoginMapper login;
    @Autowired MinecraftBindingMapper links;
    @Autowired OfflineReleaseMapper releases;
    @Autowired TimeProofMapper proofMapper;
    @Autowired SessionCustodyMapper custody;
    @Autowired PasswordEvidenceMapper evidence;
    @Autowired JdbcSsoAccessObservationRepository observations;
    @Autowired PlatformTransactionManager transactions;
    TimeAuthority time;
    SessionTokenCustody sessions;
    PasswordEvidenceCustody passwords;
    GatewayLoginService lifecycle;
    MinecraftBindingService binding;
    MinecraftBrowserConfirmation browser;
    OfflineIdentityReleaseService service;
    EntryActor owner, claimant;
    UUID gateway, oldLink, identity;
    GatewayServiceIdentity.Proof proof;

    @BeforeEach
    void setup() {
        time = new TimeAuthority(Clock.systemUTC(), System::nanoTime);
        var keys =
                new SecurityStateProperties(
                        true,
                        "fixture",
                        Map.of("fixture", "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="));
        sessions = new SessionTokenCustody(custody, keys.cipher(), transactions, time);
        sessions.start();
        passwords = new PasswordEvidenceCustody(sessions, evidence, time);
        owner = actor();
        claimant = actor();
        var access =
                new SsoAccessObservationService(
                        id ->
                                new SsoAccessState(
                                        "fresh-unlink",
                                        SsoAccessState.Decision.ALLOWED,
                                        SsoAccessState.Reason.ACTIVE,
                                        1,
                                        time.instant()),
                        observations,
                        "https://auth.example",
                        time,
                        null);
        var credentials =
                new GatewayCredentials(
                        new GatewayProperties(true, "fixture", keys.tokenKeys(), true));
        var identities =
                new GatewayServiceIdentity(gateways, credentials, entry, servers, transactions);
        gateway = UUID.randomUUID();
        var secret = credentials.issue(gateway);
        Instant at = time.instant();
        gateways.insert(
                new GatewayMapper.Row(
                        gateway,
                        "Fresh challenge",
                        "ACTIVE",
                        0,
                        1,
                        secret.keyId(),
                        secret.digest(),
                        at,
                        at,
                        null));
        proof = identities.authenticate(secret.token());
        jdbc.sql("UPDATE laslog.platform_authority_gate SET initialized=true").update();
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
        var proofs = new GatewayTimeProofs(time, proofMapper, transactions);
        proofs.start();
        lifecycle =
                new GatewayLoginService(
                        login,
                        identities,
                        new OfficialNameProfiles(policy, time),
                        policy,
                        time,
                        links,
                        proofs);
        lifecycle.accountAccess(access);
        binding =
                new MinecraftBindingService(
                        links,
                        login,
                        gateways,
                        identities,
                        lifecycle,
                        new MinecraftBindingProperties(
                                true, "fixture", keys.tokenKeys(), Duration.ofMillis(1), 10),
                        java.net.URI.create("https://log.example"));
        browser = new MinecraftBrowserConfirmation(binding, links, entry, access, sessions);
        service =
                new OfflineIdentityReleaseService(
                        releases,
                        login,
                        entry,
                        sessions,
                        passwords,
                        access,
                        time,
                        "https://auth.example");
        identity = GatewayLoginService.offline("ReleaseFresh");
        oldLink = UUID.randomUUID();
        links.insertLink(
                new MinecraftBindingMapper.Link(
                        oldLink,
                        "OFFLINE",
                        identity,
                        principal(owner),
                        time.instant(),
                        null,
                        "ACTIVE"));
        recent(owner);
    }

    UUID principal(EntryActor a) {
        return entry.findPrincipal(a.issuer(), a.subject()).id();
    }

    EntryActor actor() {
        UUID s = UUID.randomUUID(), p = UUID.randomUUID();
        Instant at = time.instant();
        entry.ensurePrincipal(new EntryMapper.Principal(p, "https://auth.example", s, false));
        entry.insertProfile(p, at, true);
        var h =
                sessions.establishInitial(
                        UUID.randomUUID().toString(),
                        "https://auth.example",
                        s,
                        "sid-" + s,
                        at.plusSeconds(3600),
                        at.plusSeconds(7200),
                        "las-sso",
                        "fixture",
                        new TokenSnapshot(
                                new TokenSnapshot.Token("access", at, at.plusSeconds(900)),
                                null,
                                Set.of()));
        return new EntryActor("https://auth.example", s, h);
    }

    void recent(EntryActor a) {
        var r = passwords.begin(a.login(), "/me/security");
        String state = UUID.randomUUID().toString();
        passwords.bind(a.login(), r.id(), state);
        passwords.complete(
                a.login(),
                r.id(),
                state,
                a.issuer(),
                a.subject(),
                "sid-" + a.subject(),
                time.instant().truncatedTo(java.time.temporal.ChronoUnit.SECONDS));
    }

    BindingProtocol.Offer challenge() {
        Instant at = time.instant();
        UUID handle = UUID.randomUUID(),
                attempt = UUID.randomUUID(),
                connection = UUID.randomUUID();
        login.ensureNative(gateway, handle, at);
        var a =
                new GatewayLoginMapper.Attempt(
                        attempt,
                        gateway,
                        handle,
                        UUID.randomUUID(),
                        "a".repeat(64),
                        "ReleaseFresh",
                        "releasefresh",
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
                        at,
                        at.plusSeconds(300));
        login.insertAttempt(a);
        login.decide(
                new GatewayLoginMapper.Attempt(
                        a.id(),
                        gateway,
                        handle,
                        a.operation(),
                        a.fingerprint(),
                        a.name(),
                        a.nameKey(),
                        764,
                        764,
                        "CLIENT",
                        a.declared(),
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
                        at,
                        a.expiresAt()));
        login.established(attempt);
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
                        "ReleaseFresh",
                        "BIND_IDENTITY",
                        "AWAITING_CONFIRMATION",
                        1,
                        at,
                        at.plusSeconds(600),
                        null));
        login.registered(attempt);
        return binding.issue(
                proof, connection, new BindingProtocol.IssueRequest(UUID.randomUUID(), null));
    }

    static String token(BindingProtocol.Offer offer) {
        return offer.confirmationUrl().substring(offer.confirmationUrl().indexOf("#token=") + 7);
    }

    @Test
    void releaseInvalidatesOldChallengeAndFreshClaimUsesNewLinkGeneration() {
        var old = challenge();
        service.release(owner, oldLink, 0, true, true, "fresh-old-release", "test");
        assertThatThrownBy(() -> browser.confirm(claimant, token(old), true, "late-old"))
                .isInstanceOf(ApiException.class);
        var next = challenge();
        var confirmed = browser.confirm(claimant, token(next), true, "fresh-claim");
        assertThat(confirmed.linkId()).isNotEqualTo(oldLink);
        assertThat(links.active("OFFLINE", identity).principal()).isEqualTo(principal(claimant));
        assertThat(releases.link(oldLink).state()).isEqualTo("RELEASED");
    }

    @Test
    void concurrentOldChallengeConfirmationAndReleaseNeverClaimsNewOwnerOnOldGeneration()
            throws Exception {
        var old = challenge();
        var go = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var release =
                    pool.submit(
                            () -> {
                                go.await();
                                return service.release(
                                        owner, oldLink, 0, true, true, "racing-release", "test");
                            });
            var confirm =
                    pool.submit(
                            () -> {
                                go.await();
                                try {
                                    browser.confirm(claimant, token(old), true, "racing-old");
                                    return true;
                                } catch (ApiException denied) {
                                    return false;
                                }
                            });
            go.countDown();
            release.get(10, TimeUnit.SECONDS);
            assertThat(confirm.get(10, TimeUnit.SECONDS)).isFalse();
            assertThat(links.active("OFFLINE", identity)).isNull();
        }
    }
}
