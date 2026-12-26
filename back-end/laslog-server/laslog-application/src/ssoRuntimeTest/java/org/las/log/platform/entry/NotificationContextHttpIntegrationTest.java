package org.las.log.platform.entry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.Instant;
import java.util.*;
import org.apache.ibatis.executor.Executor;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.plugin.*;
import org.apache.ibatis.session.*;
import org.junit.jupiter.api.Test;
import org.las.log.LasLogApplication;
import org.las.log.platform.deletion.IndependentLedgerFixture;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.test.PeopleFixtures;
import org.las.sso.client.IndependentBrowserFixture;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.*;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.*;
import org.springframework.test.context.*;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.*;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(
        classes = {
            LasLogApplication.class,
            PrivateContentHttpIntegrationTest.Fixture.class,
            IndependentBrowserFixture.Configuration.class,
            NotificationContextHttpIntegrationTest.Measurement.class
        },
        properties = {
            "laslog.sso.public-origin=https://notices.invalid",
            "laslog.gateway.login.profile-base-uri=https://profile.invalid/"
        })
@TestPropertySource(locations = "classpath:/human-browser.properties")
@AutoConfigureMockMvc
@Testcontainers
class NotificationContextHttpIntegrationTest {
    private static final String BASE = "/api/v1/me/notifications";
    private static final String LOGIN = "X-Inbox-Login";
    private static final String ISSUER = "https://auth.example";

    @Container @ServiceConnection
    static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:18.4-alpine");

    @DynamicPropertySource
    static void ledger(DynamicPropertyRegistry properties) {
        IndependentLedgerFixture.configure(PG, properties);
    }

    @Autowired MockMvc mvc;
    @Autowired IndependentBrowserFixture browser;
    @Autowired EntryMapper entries;
    @Autowired JdbcClient jdbc;
    @Autowired Queries queries;
    private final JsonMapper json = JsonMapper.builder().build();

    @Test
    void boundedOwnerEvidenceReadReceiptsAndRecipientIsolation() throws Exception {
        browser.initializeEmptyStream();
        var recipient = login(UUID.randomUUID(), null);
        var owner = login(UUID.randomUUID(), null);
        var peer = login(UUID.randomUUID(), null);
        UUID project = UUID.randomUUID();
        jdbc.sql(
                        "INSERT INTO laslog.projects(project_id,name,visibility,created_at,updated_at) VALUES(:p,'Private project','PROJECT_PRIVATE',now(),now())")
                .param("p", project)
                .update();
        UUID invitation = UUID.randomUUID();
        jdbc.sql(
                        """
                INSERT INTO laslog.project_member_invitations(invitation_id,project_id,target_id,issuer_id,issued_at,expires_at,state)
                VALUES(:invitation,:project,:recipient,:owner,now(),now()+interval '7 days','PENDING')
                """)
                .param("invitation", invitation)
                .param("project", project)
                .param("recipient", recipient.principal())
                .param("owner", owner.principal())
                .update();
        UUID first = null;
        for (int i = 1; i <= 12; i++) {
            UUID event = UUID.randomUUID();
            jdbc.sql(
                            """
                    INSERT INTO laslog.project_changes(event_id,project_id,actor_id,action,target_id,reason,occurred_at,retain_until)
                    VALUES(:event,:project,:owner,'INVITATION_ISSUED',:invitation,'Private justification',now(),now()+interval '2 years')
                    """)
                    .param("event", event)
                    .param("project", project)
                    .param("owner", owner.principal())
                    .param("invitation", invitation)
                    .update();
            var delivery = notice(recipient, event, "INVITATION_ISSUED", i);
            if (first == null) first = delivery;
            notice(peer, event, "INVITATION_ISSUED", i);
        }
        UUID ordinary = notice(recipient, UUID.randomUUID(), "PLATFORM_ADMINISTRATOR_CHANGED", 0);
        var ref =
                mvc.perform(get(BASE + "/unread-count").session(recipient.session()))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.data").value("13"))
                        .andReturn()
                        .getResponse()
                        .getHeader(LOGIN);
        assertThat(ref).isNotBlank();
        queries.start();
        try {
            mvc.perform(
                            get(BASE)
                                    .param("topic", "PROJECT")
                                    .param("limit", "10")
                                    .header(LOGIN, ref)
                                    .session(recipient.session()))
                    .andExpect(status().isOk())
                    .andExpect(header().string("X-Has-More", "true"))
                    .andExpect(jsonPath("$.data.length()").value(10))
                    .andExpect(jsonPath("$.data[0].id").value(first.toString()))
                    .andExpect(jsonPath("$.data[0].context.state").value("PENDING"))
                    .andExpect(
                            jsonPath("$.data[0].context.destination.id")
                                    .value(invitation.toString()))
                    .andExpect(jsonPath("$.data[0].context.label").isEmpty());
            assertThat(queries.current())
                    .filteredOn(id -> id.endsWith("NoticeMapper.read"))
                    .hasSize(1);
            int many = queries.current().size();
            queries.start();
            mvc.perform(
                            get(BASE)
                                    .param("topic", "PROJECT")
                                    .param("limit", "1")
                                    .header(LOGIN, ref)
                                    .session(recipient.session()))
                    .andExpect(status().isOk());
            assertThat(queries.current()).hasSize(many);
            queries.start();
            mvc.perform(
                            get(BASE)
                                    .param("topic", "SYSTEM")
                                    .param("limit", "1")
                                    .session(recipient.session()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data[0].id").value(ordinary.toString()));
            assertThat(queries.current()).noneMatch(id -> id.endsWith("NoticeMapper.read"));
        } finally {
            queries.stop();
        }

        mvc.perform(get(BASE + "/" + first + "/context").session(peer.session()))
                .andExpect(status().isNotFound());
        var neutral =
                mvc.perform(get(BASE).param("limit", "1").session(peer.session()))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.data[0].context.state").value("NOT_ACCESSIBLE"))
                        .andReturn();
        assertThat(neutral.getResponse().getContentAsString())
                .doesNotContain(invitation.toString(), project.toString(), "Private");
        var sameHumanNewLogin = login(recipient.subject(), recipient.principal());
        mvc.perform(
                        post(BASE + "/" + first + "/read")
                                .session(sameHumanNewLogin.session())
                                .header(LOGIN, ref)
                                .header("Origin", "https://notices.invalid")
                                .header("X-CSRF-TOKEN", proof(sameHumanNewLogin))
                                .contentType("application/json")
                                .content("{\"confirmed\":true}"))
                .andExpect(status().isPreconditionFailed());
        jdbc.sql(
                        "UPDATE laslog.project_member_invitations SET state='REVOKED',ended_at=now() WHERE invitation_id=:invitation")
                .param("invitation", invitation)
                .update();
        mvc.perform(
                        get(BASE)
                                .param("topic", "PROJECT")
                                .param("read", "UNREAD")
                                .param("limit", "1")
                                .session(recipient.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].context.state").value("REVOKED"));
        mvc.perform(
                        post(BASE + "/read-all")
                                .session(recipient.session())
                                .header(LOGIN, ref)
                                .header("Origin", "https://notices.invalid")
                                .header("X-CSRF-TOKEN", proof(recipient))
                                .contentType("application/json")
                                .content("{\"confirmed\":true}"))
                .andExpect(status().isNoContent());
        var late = notice(recipient, UUID.randomUUID(), "PLATFORM_ADMINISTRATOR_CHANGED", 50);
        mvc.perform(get(BASE).param("read", "UNREAD").session(sameHumanNewLogin.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].id").value(late.toString()));
        mvc.perform(
                        get(BASE)
                                .param("read", "READ")
                                .param("topic", "PROJECT")
                                .param("limit", "1")
                                .session(recipient.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].readAt").isNotEmpty());
    }

    @Test
    void protectedPollSeparatesOwnParticipationAndOldAnnouncementNeverPointsAtNewConfirmation()
            throws Exception {
        browser.initializeEmptyStream();
        var reader = login(UUID.randomUUID(), null);
        var other = login(UUID.randomUUID(), null);
        UUID poll = UUID.randomUUID(), pollEvent = UUID.randomUUID(), ballot = UUID.randomUUID();
        jdbc.sql(
                        """
                INSERT INTO laslog.polls(poll_id,scope_kind,title,description,state,ever_opened,privacy,selection_mode,
                    max_selections,abstention,result_visibility,outcome_type,visitor_admission,visitor_voting,opened_at,deadline,created_at,updated_at)
                VALUES(:id,'PLATFORM','Protected poll','Owner text','OPEN',true,'PROTECTED','SINGLE_CHOICE',
                    1,true,'AFTER_CLOSE','SURVEY',false,false,now(),now()+interval '1 day',now(),now())
                """)
                .param("id", poll)
                .update();
        jdbc.sql(
                        """
                INSERT INTO laslog.poll_changes(event_id,poll_id,actor_id,action,occurred_at,retain_until)
                VALUES(:event,:poll,:actor,'POLL_OPEN',now(),now()+interval '2 years')
                """)
                .param("event", pollEvent)
                .param("poll", poll)
                .param("actor", reader.principal())
                .update();
        jdbc.sql(
                        """
                INSERT INTO laslog.poll_ballots(ballot_id,poll_id,principal_id,state,abstention,accepted_at)
                VALUES(:ballot,:poll,:actor,'CURRENT',true,now())
                """)
                .param("ballot", ballot)
                .param("poll", poll)
                .param("actor", reader.principal())
                .update();
        var ownPoll = notice(reader, pollEvent, "POLL_OPEN", 2);
        notice(other, pollEvent, "POLL_OPEN", 2);

        UUID announcement = UUID.randomUUID(), old = UUID.randomUUID(), current = UUID.randomUUID();
        UUID oldEvent = UUID.randomUUID(), currentEvent = UUID.randomUUID();
        jdbc.sql(
                        """
                INSERT INTO laslog.announcements(announcement_id,scope_kind,priority,requires_ack,created_at,updated_at)
                VALUES(:id,'PLATFORM','IMPORTANT',true,now(),now())
                """)
                .param("id", announcement)
                .update();
        jdbc.sql(
                        """
                INSERT INTO laslog.announcement_revisions(revision_id,announcement_id,ordinal,title,body,published_at,ended_at,retain_until)
                VALUES(:old,:id,1,'Private historical title','Private historical text',now()-interval '1 day',now(),now()+interval '2 years'),
                      (:current,:id,2,'Current announcement','Current owner text',now(),NULL,NULL)
                """)
                .param("id", announcement)
                .param("old", old)
                .param("current", current)
                .update();
        jdbc.sql(
                        "UPDATE laslog.announcements SET state='PUBLISHED',ever_published=true,current_revision=:current WHERE announcement_id=:id")
                .param("current", current)
                .param("id", announcement)
                .update();
        jdbc.sql(
                        """
                INSERT INTO laslog.announcement_changes(event_id,announcement_id,actor_id,action,target_id,occurred_at,retain_until)
                VALUES(:oldEvent,:id,:actor,'ANNOUNCEMENT_PUBLISH',:old,now()-interval '1 day',now()+interval '2 years'),
                      (:currentEvent,:id,:actor,'ANNOUNCEMENT_CORRECT',:current,now(),now()+interval '2 years')
                """)
                .param("id", announcement)
                .param("oldEvent", oldEvent)
                .param("currentEvent", currentEvent)
                .param("actor", reader.principal())
                .param("old", old)
                .param("current", current)
                .update();
        var oldNotice = notice(reader, oldEvent, "ANNOUNCEMENT_PUBLISH", 5);
        notice(reader, currentEvent, "ANNOUNCEMENT_CORRECT", 1);

        var page =
                mvc.perform(get(BASE).param("topic", "COMMUNITY").session(reader.session()))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.data[0].context.state").value("PENDING"))
                        .andExpect(jsonPath("$.data[1].id").value(ownPoll.toString()))
                        .andExpect(jsonPath("$.data[1].context.state").value("PARTICIPATED"))
                        .andExpect(jsonPath("$.data[2].id").value(oldNotice.toString()))
                        .andExpect(jsonPath("$.data[2].context.state").value("SUPERSEDED"))
                        .andExpect(jsonPath("$.data[2].context.destination").isEmpty())
                        .andReturn();
        assertThat(page.getResponse().getContentAsString())
                .doesNotContain(
                        ballot.toString(),
                        "abstention",
                        "Owner text",
                        "Private historical",
                        "Current owner text");
        mvc.perform(get(BASE).param("topic", "COMMUNITY").session(other.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].context.state").value("PENDING"));
        mvc.perform(get(BASE + "/" + oldNotice + "/context").session(reader.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.state").value("SUPERSEDED"))
                .andExpect(jsonPath("$.data.destination").isEmpty());
    }

    private UUID notice(Login login, UUID event, String kind, int minutesOld) {
        return jdbc.sql(
                        """
                INSERT INTO laslog.platform_notifications(notification_id,event_id,recipient_id,kind,created_at,retention_anchor_at)
                VALUES(gen_random_uuid(),:event,:recipient,:kind,now()-(:age * interval '1 minute'),now()) RETURNING notification_id
                """)
                .param("event", event)
                .param("recipient", login.principal())
                .param("kind", kind)
                .param("age", minutesOld)
                .query(UUID.class)
                .single();
    }

    private String proof(Login login) throws Exception {
        var result =
                mvc.perform(get("/api/auth/csrf").session(login.session()))
                        .andExpect(status().isOk())
                        .andReturn();
        return json.readTree(result.getResponse().getContentAsString()).get("token").stringValue();
    }

    private record Login(UUID principal, UUID subject, MockHttpSession session) {}

    private Login login(UUID subject, UUID principal) throws Exception {
        var request = new MockHttpServletRequest();
        browser.login(
                request, new MockHttpServletResponse(), subject, "Notification recipient fixture");
        if (principal == null) {
            principal = UUID.randomUUID();
            entries.ensurePrincipal(new EntryMapper.Principal(principal, ISSUER, subject, false));
            entries.insertProfile(principal, Instant.now(), true);
            PeopleFixtures.ready(jdbc, principal);
        }
        return new Login(principal, subject, (MockHttpSession) request.getSession(false));
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Measurement {
        @Bean
        Queries noticeQueries() {
            return new Queries();
        }
    }

    @Intercepts(
            @Signature(
                    type = Executor.class,
                    method = "query",
                    args = {
                        MappedStatement.class,
                        Object.class,
                        RowBounds.class,
                        ResultHandler.class
                    }))
    static final class Queries implements Interceptor {
        private final ThreadLocal<List<String>> events = new ThreadLocal<>();

        void start() {
            events.set(new ArrayList<>());
        }

        List<String> current() {
            return events.get();
        }

        void stop() {
            events.remove();
        }

        @Override
        public Object intercept(Invocation invocation) throws Throwable {
            var trace = events.get();
            if (trace != null) trace.add(((MappedStatement) invocation.getArgs()[0]).getId());
            return invocation.proceed();
        }
    }
}
