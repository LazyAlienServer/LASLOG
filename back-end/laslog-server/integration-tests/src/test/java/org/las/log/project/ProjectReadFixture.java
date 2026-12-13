package org.las.log.project;

import java.time.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.las.log.LasLogApplication;
import org.las.log.api.pagination.ProtectedCursor;
import org.las.log.authorization.infrastructure.AuthorizationFactsMapper;
import org.las.log.identity.access.*;
import org.las.log.identity.session.*;
import org.las.log.identity.session.infrastructure.persistence.SessionCustodyMapper;
import org.las.log.platform.entry.EntryActor;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.time.TimeAuthority;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.transaction.PlatformTransactionManager;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.*;

@SpringBootTest(classes = LasLogApplication.class)
@Testcontainers
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
abstract class ProjectReadFixture {
    @Container @ServiceConnection
    static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:18.4-alpine");

    @Autowired JdbcClient jdbc;
    @Autowired EntryMapper entry;
    @Autowired AuthorizationFactsMapper facts;
    @Autowired SessionCustodyMapper custody;
    @Autowired JdbcSsoAccessObservationRepository observations;
    @Autowired PlatformTransactionManager transactions;
    @Autowired ProjectMapper mapper;
    ProjectQueryService service;
    TimeAuthority time;
    SessionTokenCustody sessions;
    Instant now;
    ProjectCommitClock wall;
    UUID ownerId, readerId;
    EntryActor owner, reader;

    @BeforeEach
    void setup() {
        wall = new ProjectCommitClock();
        time = new TimeAuthority(wall, () -> Duration.between(wall.origin, wall.current).toNanos());
        now = time.instant().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
        var keys =
                new SecurityStateProperties(
                        true,
                        "fixture",
                        Map.of("fixture", "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="));
        sessions = new SessionTokenCustody(custody, keys.cipher(), transactions, time);
        sessions.start();
        ownerId = UUID.randomUUID();
        readerId = UUID.randomUUID();
        owner = actor(ownerId);
        reader = actor(readerId);
        jdbc.sql("UPDATE laslog.platform_authority_gate SET initialized=true").update();
        var access =
                new SsoAccessObservationService(
                        id ->
                                new SsoAccessState(
                                        "project-read",
                                        SsoAccessState.Decision.ALLOWED,
                                        SsoAccessState.Reason.ACTIVE,
                                        1,
                                        time.instant()),
                        observations,
                        "https://auth.example",
                        time,
                        null);
        service =
                new ProjectQueryService(
                        mapper,
                        entry,
                        facts,
                        sessions,
                        access,
                        time,
                        new ProtectedCursor(keys, time),
                        "https://auth.example");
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

    UUID project(String name, String visibility) {
        UUID id = UUID.randomUUID();
        jdbc.sql(
                        "INSERT INTO laslog.projects(project_id,name,visibility,created_at,updated_at) VALUES(:id,:name,:visibility,:at,:at)")
                .param("id", id)
                .param("name", name)
                .param("visibility", visibility)
                .param("at", now.atOffset(ZoneOffset.UTC))
                .update();
        UUID membership = UUID.randomUUID();
        jdbc.sql(
                        "INSERT INTO laslog.project_memberships(membership_id,project_id,principal_id,joined_at) VALUES(:m,:p,:u,:at)")
                .param("m", membership)
                .param("p", id)
                .param("u", ownerId)
                .param("at", now.atOffset(ZoneOffset.UTC))
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.project_owners(project_id,principal_id,established_at) VALUES(:p,:u,:at)")
                .param("p", id)
                .param("u", ownerId)
                .param("at", now.atOffset(ZoneOffset.UTC))
                .update();
        return id;
    }
}
