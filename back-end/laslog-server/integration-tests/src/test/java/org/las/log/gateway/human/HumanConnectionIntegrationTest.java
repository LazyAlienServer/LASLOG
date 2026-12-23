package org.las.log.gateway.human;

import static org.assertj.core.api.Assertions.*;

import java.time.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.las.log.LasLogApplication;
import org.las.log.api.*;
import org.las.log.api.pagination.ProtectedCursor;
import org.las.log.authorization.*;
import org.las.log.authorization.AuthorizationSubjects;
import org.las.log.gateway.*;
import org.las.log.gateway.binding.infrastructure.MinecraftBindingMapper;
import org.las.log.gateway.infrastructure.GatewayMapper;
import org.las.log.gateway.login.infrastructure.GatewayLoginMapper;
import org.las.log.identity.access.*;
import org.las.log.identity.session.*;
import org.las.log.identity.session.infrastructure.persistence.SessionCustodyMapper;
import org.las.log.platform.entry.EntryActor;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.server.*;
import org.las.log.server.infrastructure.ServerMapper;
import org.las.log.time.TimeAuthority;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.*;

@SpringBootTest(classes = LasLogApplication.class)
@Testcontainers
class HumanConnectionIntegrationTest {
    @Container @ServiceConnection
    static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:18.4-alpine");

    @Autowired JdbcClient jdbc;
    @Autowired HumanConnectionMapper mapper;
    @Autowired EntryMapper entry;
    @Autowired AuthorizationSubjects facts;
    @Autowired SessionCustodyMapper custody;
    @Autowired GatewayLoginMapper login;
    @Autowired MinecraftBindingMapper links;
    @Autowired GatewayMapper gateways;
    @Autowired ServerMapper servers;
    @Autowired JdbcSsoAccessObservationRepository observations;
    @Autowired PlatformTransactionManager transactions;
    @Autowired org.las.log.platform.visitor.infrastructure.VisitorMapper visitors;
    @Autowired List<org.las.log.platform.visitor.VisitorResourceOwner> resourceOwners;
    TimeAuthority time;
    SessionTokenCustody sessions;
    HumanConnectionService service;
    UUID principal, otherPrincipal, gateway, server, otherServer, role;
    EntryActor actor, other;
    Instant now;

    @BeforeEach
    void setup() {
        time = new TimeAuthority(Clock.systemUTC(), System::nanoTime);
        now = time.instant().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
        var keys =
                new SecurityStateProperties(
                        true,
                        "fixture",
                        Map.of("fixture", "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="));
        sessions = new SessionTokenCustody(custody, keys.cipher(), transactions, time);
        sessions.start();
        principal = UUID.randomUUID();
        otherPrincipal = UUID.randomUUID();
        actor = actor(principal);
        other = actor(otherPrincipal);
        jdbc.sql("UPDATE laslog.platform_authority_gate SET initialized=true").update();
        server = server("ACTIVE");
        otherServer = server("ACTIVE");
        role = UUID.randomUUID();
        servers.insertAssignment(
                new ServerMapper.Assignment(role, server, principal, now, null, "ACTIVE", null));
        gateway = UUID.randomUUID();
        gateways.insert(
                new GatewayMapper.Row(
                        gateway,
                        "Human read fixture",
                        "ACTIVE",
                        0,
                        1,
                        "fixture",
                        "a".repeat(64),
                        now,
                        now,
                        null));
        var access =
                new SsoAccessObservationService(
                        id ->
                                new SsoAccessState(
                                        "human-read",
                                        SsoAccessState.Decision.ALLOWED,
                                        SsoAccessState.Reason.ACTIVE,
                                        1,
                                        time.instant()),
                        observations,
                        "https://auth.example",
                        time,
                        null);
        service =
                new HumanConnectionService(
                        mapper,
                        entry,
                        facts,
                        new ServerAuthority(servers, time),
                        sessions,
                        access,
                        time,
                        new ProtectedCursor(keys, time),
                        "https://auth.example",
                        new org.las.log.platform.visitor.VisitorResourceRegistry(
                                visitors, resourceOwners));
    }

    EntryActor actor(UUID id) {
        UUID subject = UUID.randomUUID();
        entry.ensurePrincipal(
                new EntryMapper.Principal(id, "https://auth.example", subject, false));
        entry.insertProfile(id, now, true);
        org.las.log.test.PeopleFixtures.ready(jdbc, id);
        var handle =
                sessions.establishInitial(
                        UUID.randomUUID().toString(),
                        "https://auth.example",
                        subject,
                        "sid-" + UUID.randomUUID(),
                        now.plusSeconds(1800),
                        now.plusSeconds(3600),
                        "las-sso",
                        "fixture",
                        new TokenSnapshot(
                                new TokenSnapshot.Token("access", now, now.plusSeconds(900)),
                                null,
                                Set.of()));
        return new EntryActor("https://auth.example", subject, handle);
    }

    UUID server(String state) {
        UUID id = UUID.randomUUID();
        servers.insert(
                new ServerMapper.Row(
                        id, "Read target", null, state, "PAUSED", 0, null, 0, now, now));
        return id;
    }

    UUID connection(UUID owner, int index, UUID admitted, boolean ended, boolean closed) {
        UUID handle = UUID.randomUUID(),
                attempt = UUID.randomUUID(),
                id = UUID.randomUUID(),
                identity = UUID.randomUUID(),
                link = UUID.randomUUID();
        Instant at = now.minusSeconds(20000L + index);
        login.ensureNative(gateway, handle, at);
        var row =
                new GatewayLoginMapper.Attempt(
                        attempt,
                        gateway,
                        handle,
                        UUID.randomUUID(),
                        "b".repeat(64),
                        "ReadUser",
                        "readuser",
                        764,
                        764,
                        "CLIENT",
                        identity,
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
        login.insertAttempt(row);
        login.decide(
                new GatewayLoginMapper.Attempt(
                        row.id(),
                        gateway,
                        handle,
                        row.operation(),
                        row.fingerprint(),
                        row.name(),
                        row.nameKey(),
                        764,
                        764,
                        "CLIENT",
                        identity,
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
                        at.plusSeconds(300)));
        login.established(attempt);
        login.insertConnection(
                new GatewayLoginMapper.Connection(
                        id,
                        gateway,
                        handle,
                        attempt,
                        UUID.randomUUID(),
                        "c".repeat(64),
                        "OFFLINE",
                        identity,
                        "ReadUser",
                        "BIND_IDENTITY",
                        "AWAITING_CONFIRMATION",
                        1,
                        at,
                        at.plusSeconds(600),
                        null));
        login.registered(attempt);
        links.insertLink(
                new MinecraftBindingMapper.Link(
                        link, "OFFLINE", identity, owner, at, null, "ACTIVE"));
        links.confirmConnection(id, link, owner, null, "human-read", at);
        if (admitted != null) {
            UUID transfer = UUID.randomUUID(), decision = UUID.randomUUID();
            jdbc.sql("INSERT INTO laslog.gateway_admission_operation_keys VALUES(:g,:t,:c,1,:s,:d)")
                    .param("g", gateway)
                    .param("t", transfer)
                    .param("c", id)
                    .param("s", admitted)
                    .param("d", decision)
                    .update();
            jdbc.sql(
                            "INSERT INTO laslog.gateway_admission_decisions(gateway_id,transfer_id,connection_id,transfer_sequence,server_id,decision_id,decision,reason_code,authorization_revision,issued_at,expires_at,execution_version) VALUES(:g,:t,:c,1,:s,:d,'ALLOW',NULL,repeat('d',64),:at,:until,0)")
                    .param("g", gateway)
                    .param("t", transfer)
                    .param("c", id)
                    .param("s", admitted)
                    .param("d", decision)
                    .param("at", at.atOffset(ZoneOffset.UTC))
                    .param("until", at.plusSeconds(30).atOffset(ZoneOffset.UTC))
                    .update();
        }
        if (ended) {
            login.endNative(gateway, handle, "FIXTURE_END", now);
            login.endConnections(gateway, handle, now);
            login.endAttempts(gateway, handle);
        }
        if (closed) login.recordPhysicalClosure(gateway, handle, now);
        return id;
    }

    @Test
    void hundredFiftyRetainedRowsUseStableRealKeysetAndRejectOtherCallerPurposeAndLimit() {
        for (int i = 0; i < 150; i++) connection(principal, i, server, false, false);
        var first = service.list(actor, null, 100, null);
        var second = service.list(actor, null, 100, first.nextCursor());
        assertThat(first.items()).hasSize(100);
        assertThat(second.items()).hasSize(50);
        assertThat(second.nextCursor()).isNull();
        var ids = new HashSet<UUID>();
        first.items().forEach(row -> ids.add(row.connectionId()));
        second.items().forEach(row -> assertThat(ids.add(row.connectionId())).isTrue());
        assertThatThrownBy(() -> service.list(other, null, 100, first.nextCursor()))
                .isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> service.list(actor, server, 100, first.nextCursor()))
                .isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> service.list(actor, null, 101, null))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void storedOwnerAndRetainedAllowAloneDetermineSelfAndSelectedServerDisclosure() {
        UUID own = connection(principal, 1, server, true, false),
                foreign = connection(otherPrincipal, 2, otherServer, false, false),
                closed = connection(principal, 3, null, false, true);
        assertThat(service.detail(actor, null, own).physicalState()).isEqualTo("UNKNOWN");
        assertThat(service.detail(actor, null, closed).physicalState())
                .isEqualTo("PHYSICAL_CLOSED");
        assertThatThrownBy(() -> service.detail(other, null, own)).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> service.detail(actor, server, foreign))
                .isInstanceOf(ApiException.class);
        assertThat(service.list(actor, server, 20, null).items())
                .extracting(HumanConnectionService.Connection::connectionId)
                .containsExactly(own);
        assertThatThrownBy(() -> service.detail(actor, server, closed))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void roleLossInvalidatesOldCursorAndArchivedReadDoesNotOpenGrantPicker() {
        connection(principal, 1, server, false, false);
        connection(principal, 2, server, false, false);
        var page = service.list(actor, server, 1, null);
        jdbc.sql("UPDATE laslog.managed_servers SET state='ARCHIVED' WHERE server_id=:id")
                .param("id", server)
                .update();
        assertThat(service.list(actor, server, 1, null).items()).hasSize(1);
        assertThatThrownBy(() -> service.principals(actor, server, 20, null, null))
                .isInstanceOf(ApiException.class);
        servers.end(role, "REVOKED", time.instant());
        assertThatThrownBy(() -> service.list(actor, server, 1, page.nextCursor()))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void knownPickerIncludesFirstGrantTargetsButOnlyCurrentSelectedServerManager() {
        var page = service.principals(actor, server, 100, null, null);
        assertThat(page.items())
                .extracting(HumanConnectionMapper.Principal::principalId)
                .contains(principal, otherPrincipal);
        var handle = otherPrincipal.toString().replace("-", "");
        var matched =
                service.principals(actor, server, 1, null, "@" + handle.toUpperCase(Locale.ROOT));
        assertThat(matched.items())
                .singleElement()
                .satisfies(
                        person -> {
                            assertThat(person.principalId()).isEqualTo(otherPrincipal);
                            assertThat(person.handle()).isEqualTo(handle);
                        });
        assertThatThrownBy(() -> service.principals(other, server, 20, null, null))
                .isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> service.principals(actor, otherServer, 20, null, null))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void nativeNinetyDayLogicalExpiryHidesRowsBeforeCleanupEvenWithPermanentClosure() {
        UUID id = connection(principal, 500, null, false, true);
        var c = login.connection(id);
        Instant expired = time.instant().minus(Duration.ofDays(90)).minusSeconds(1);
        login.endNative(gateway, c.handle(), "FIXTURE_END", expired);
        login.endConnections(gateway, c.handle(), expired);
        login.endAttempts(gateway, c.handle());
        assertThat(login.connection(id)).isNotNull();
        assertThat(service.list(actor, null, 20, null).items()).isEmpty();
        assertThatThrownBy(() -> service.detail(actor, null, id)).isInstanceOf(ApiException.class);
        assertThat(login.physicalClosure(gateway, c.handle())).isNotNull();
    }

    @Test
    void releasedIdentityLinkNeverTransfersHistoricalConnectionOwnership() {
        UUID id = connection(principal, 600, server, false, false);
        var c = login.connection(id);
        jdbc.sql(
                        "UPDATE laslog.minecraft_identity_links SET state='RELEASED',ended_at=:at WHERE mode=:mode AND identity_uuid=:uuid")
                .param("at", time.instant().atOffset(ZoneOffset.UTC))
                .param("mode", c.mode())
                .param("uuid", c.uuid())
                .update();
        links.insertLink(
                new MinecraftBindingMapper.Link(
                        UUID.randomUUID(),
                        c.mode(),
                        c.uuid(),
                        otherPrincipal,
                        time.instant(),
                        null,
                        "ACTIVE"));
        assertThat(service.detail(actor, null, id).connectionId()).isEqualTo(id);
        assertThatThrownBy(() -> service.detail(other, null, id)).isInstanceOf(ApiException.class);
    }

    @Test
    void expiredAssignmentCannotReadHistoryOrReusePickerAuthority() {
        servers.end(role, "REVOKED", time.instant());
        servers.insertAssignment(
                new ServerMapper.Assignment(
                        UUID.randomUUID(),
                        server,
                        principal,
                        now.minusSeconds(20),
                        now.minusSeconds(1),
                        "ACTIVE",
                        null));
        connection(principal, 700, server, false, false);
        assertThatThrownBy(() -> service.list(actor, server, 20, null))
                .isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> service.principals(actor, server, 20, null, null))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void purposePickerExcludesPendingAndTerminalPrincipals() {
        UUID id = UUID.randomUUID(), subject = UUID.randomUUID();
        entry.ensurePrincipal(
                new EntryMapper.Principal(id, "https://auth.example", subject, false));
        entry.insertProfile(id, now, true);
        org.las.log.test.PeopleFixtures.ready(jdbc, id);
        jdbc.sql(
                        "UPDATE laslog.platform_profiles SET display_name='do not disclose',profile_updated_at=:time WHERE principal_id=:id")
                .param("time", now.atOffset(ZoneOffset.UTC))
                .param("id", id)
                .update();
        jdbc.sql("UPDATE laslog.platform_principals SET terminal=true WHERE principal_id=:id")
                .param("id", id)
                .update();
        UUID pending = UUID.randomUUID();
        entry.ensurePrincipal(
                new EntryMapper.Principal(
                        pending, "https://auth.example", UUID.randomUUID(), false));
        entry.insertProfile(pending, now, true);
        var page = service.principals(actor, server, 100, null, null);
        assertThat(page.items())
                .extracting(HumanConnectionMapper.Principal::principalId)
                .contains(principal)
                .doesNotContain(id, pending);
    }
}
