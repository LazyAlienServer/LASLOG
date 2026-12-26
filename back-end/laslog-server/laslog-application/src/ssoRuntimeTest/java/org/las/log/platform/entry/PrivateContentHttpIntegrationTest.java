package org.las.log.platform.entry;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.*;
import java.net.URI;
import java.sql.Connection;
import java.time.*;
import java.util.*;
import javax.imageio.ImageIO;
import org.apache.ibatis.executor.Executor;
import org.apache.ibatis.executor.statement.StatementHandler;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.plugin.*;
import org.apache.ibatis.session.ResultHandler;
import org.apache.ibatis.session.RowBounds;
import org.junit.jupiter.api.Test;
import org.las.log.LasLogApplication;
import org.las.log.identity.access.*;
import org.las.log.identity.session.PasswordEvidenceCustody;
import org.las.log.identity.session.sdk.CustodyAuthorizedClientRepository;
import org.las.log.platform.deletion.IndependentLedgerFixture;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.platform.notification.PlatformNotificationService;
import org.las.log.storage.ContentFileStore;
import org.las.log.storage.ContentStorageCoordinator;
import org.las.log.time.TimeAuthority;
import org.las.log.work.*;
import org.las.sso.client.IndependentBrowserFixture;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.*;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.*;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.test.context.*;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.*;
import tools.jackson.databind.json.JsonMapper;

/** Real browser BFF requests and private file bytes, on a disposable PostgreSQL and volume. */
@SpringBootTest(
        classes = {
            LasLogApplication.class,
            PrivateContentHttpIntegrationTest.Fixture.class,
            IndependentBrowserFixture.Configuration.class
        },
        properties = {
            "laslog.sso.public-origin=https://private-content.invalid",
            "laslog.gateway.login.profile-base-uri=https://profile.invalid/"
        })
@TestPropertySource(locations = "classpath:/human-browser.properties")
@AutoConfigureMockMvc
@Testcontainers
class PrivateContentHttpIntegrationTest {
    static final String ISSUER = "https://auth.example", ORIGIN = "https://private-content.invalid";

    @Container @ServiceConnection
    static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:18.4-alpine");

    @DynamicPropertySource
    static void storageFixture(DynamicPropertyRegistry properties) {
        IndependentLedgerFixture.configure(PG, properties);
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Fixture {
        @Bean
        GovernanceSql governanceSql() {
            return new GovernanceSql();
        }

        @Bean
        ReferenceStatementCount referenceStatementCount() {
            return new ReferenceStatementCount();
        }

        @Bean
        SsoAccessProperties transferFixtureProperties() {
            return new SsoAccessProperties(
                    true,
                    ISSUER,
                    URI.create(ISSUER),
                    "private-content-fixture",
                    "fixture-secret",
                    Duration.ofSeconds(2));
        }

        @Bean
        SsoAccessObservationService transferFixtureAccess(
                JdbcSsoAccessObservationRepository repository, TimeAuthority time) {
            return new SsoAccessObservationService(
                    subject ->
                            new SsoAccessState(
                                    "human-browser",
                                    SsoAccessState.Decision.ALLOWED,
                                    SsoAccessState.Reason.ACTIVE,
                                    1,
                                    time.instant()),
                    repository,
                    ISSUER,
                    time,
                    null);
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
    static final class GovernanceSql implements Interceptor {
        private final ThreadLocal<List<String>> active = new ThreadLocal<>();

        List<String> record(WorkRead read) throws Exception {
            var queries = new ArrayList<String>();
            active.set(queries);
            try {
                read.read();
                return queries;
            } finally {
                active.remove();
            }
        }

        @Override
        public Object intercept(Invocation call) throws Throwable {
            var queries = active.get();
            if (queries != null) {
                String id = ((MappedStatement) call.getArgs()[0]).getId();
                if (id.contains(".project.ProjectMapper.") || id.contains(".work.WorkMapper."))
                    queries.add(id);
            }
            return call.proceed();
        }
    }

    @FunctionalInterface
    interface WorkRead {
        void read() throws Exception;
    }

    @Autowired MockMvc mvc;
    @Autowired JdbcClient jdbc;
    @Autowired GovernanceSql governanceSql;
    @Autowired EntryMapper entries;
    @Autowired IndependentBrowserFixture browser;
    @Autowired PlatformNotificationService notifications;
    @Autowired CustodyAuthorizedClientRepository clients;
    @Autowired PasswordEvidenceCustody passwords;
    @Autowired ContentFileStore store;
    @Autowired WorkProperties workFiles;
    @Autowired ContentStorageCoordinator coordinator;
    @Autowired ReferenceStatementCount referenceStatements;
    private final JsonMapper json = JsonMapper.builder().build();

    @Test
    void referenceOwnerKeepsCanonicalMarkdownOutOfReadsAndReauthorizesEdges() throws Exception {
        browser.initializeEmptyStream();
        var writer = login(true);
        var reader = login(false);
        String csrf = proof(writer);
        UUID target =
                createCatalogueWork(
                        writer, csrf, "Current eligible target", "[]", "No references here");
        publishWork(writer, csrf, target, 0, "PUBLISH");
        String privateAlias = "Reference author label";
        String marker = ":work[" + privateAlias + "]{id=\"" + target + "\"}";
        String body = "Before " + marker + " and " + marker + " after.";
        UUID source =
                createCatalogueWork(
                        writer,
                        csrf,
                        "Published reference owner",
                        "[]",
                        body.replace("\"", "\\\""));
        String path = "/api/v1/works/" + source;
        String reverse = "/api/v1/works/" + target + "/referenced-by";
        mvc.perform(get(reverse).session(reader.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items").isEmpty());
        publishWork(writer, csrf, source, 0, "PUBLISH");
        mvc.perform(get(path).session(reader.session()))
                .andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"v1\""))
                .andExpect(jsonPath("$.data.referenceContent").value(true))
                .andExpect(jsonPath("$.data.body").value(""));
        mvc.perform(get(path + "/content").queryParam("view", "author").session(reader.session()))
                .andExpect(status().isNotFound());
        mvc.perform(get(path + "/content").queryParam("view", "author").session(writer.session()))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist("ETag"))
                .andExpect(jsonPath("$.data.markdown").value(body));
        mvc.perform(get(path + "/content").queryParam("view", "reader").session(reader.session()))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist("ETag"))
                .andExpect(jsonPath("$.data.resources.length()").value(1))
                .andExpect(jsonPath("$.data.resources[0].title").value("Current eligible target"));
        mvc.perform(get(reverse).session(reader.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(1))
                .andExpect(jsonPath("$.data.items[0].id").value(source.toString()));

        mvc.perform(
                        put("/api/v1/works/" + target + "/visibility")
                                .session(writer.session())
                                .header("Origin", ORIGIN)
                                .header("X-CSRF-TOKEN", csrf)
                                .header("If-Match", "\"v1\"")
                                .header("Idempotency-Key", UUID.randomUUID().toString())
                                .contentType("application/json")
                                .content(
                                        "{\"version\":\"1\",\"visibility\":\"PRIVATE\",\"confirmed\":true}"))
                .andExpect(status().isOk());
        mvc.perform(get(path).session(reader.session()))
                .andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"v1\""))
                .andExpect(jsonPath("$.data.body").value(""));
        var denied =
                mvc.perform(
                                get(path + "/content")
                                        .queryParam("view", "reader")
                                        .session(reader.session()))
                        .andExpect(status().isOk())
                        .andExpect(header().doesNotExist("ETag"))
                        .andExpect(jsonPath("$.data.resources").isEmpty())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        assertThat(denied)
                .doesNotContain(target.toString(), privateAlias, "Current eligible target")
                .contains("资源不可用");
        mvc.perform(get(reverse).session(reader.session())).andExpect(status().isNotFound());
    }

    @Test
    void announcementRevisionFreezesImplicitNamesButNeverOverridesCurrentWorkAccess()
            throws Exception {
        browser.initializeEmptyStream();
        var writer = login(true);
        var reader = login(false);
        String csrf = proof(writer);
        UUID target =
                createCatalogueWork(writer, csrf, "Original linked work", "[]", "Ordinary content");
        publishWork(writer, csrf, target, 0, "PUBLISH");
        var create =
                json.createObjectNode()
                        .put("scopeKind", "PLATFORM")
                        .putNull("scopeId")
                        .put("title", "Announcement current revision")
                        .put(
                                "body",
                                ":work[]{id=\""
                                        + target
                                        + "\"} :user[]{id=\""
                                        + reader.principal()
                                        + "\"}")
                        .put("priority", "NORMAL")
                        .put("requiresAck", false)
                        .put("visitorAdmission", false)
                        .putNull("expiresAt")
                        .put("confirmed", true);
        var created =
                mvc.perform(
                                post("/api/v1/announcements")
                                        .session(writer.session())
                                        .header("Origin", ORIGIN)
                                        .header("X-CSRF-TOKEN", csrf)
                                        .header("Idempotency-Key", UUID.randomUUID().toString())
                                        .contentType("application/json")
                                        .content(json.writeValueAsString(create)))
                        .andExpect(status().isCreated())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        var receipt = json.readTree(created).path("data");
        UUID announcement = UUID.fromString(receipt.path("announcementId").stringValue());
        String path = "/api/v1/announcements/" + announcement;
        var draft =
                mvc.perform(get(path).session(writer.session()))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse();
        mvc.perform(
                        get(path + "/publication-mentions")
                                .param("version", receipt.path("version").stringValue())
                                .session(writer.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].id").value(reader.principal().toString()));
        var action =
                json.createObjectNode()
                        .put("version", receipt.path("version").stringValue())
                        .put("action", "PUBLISH")
                        .putNull("title")
                        .putNull("body")
                        .putNull("priority")
                        .put("requiresAck", false)
                        .put("visitorAdmission", false)
                        .putNull("expiresAt")
                        .putNull("explanation")
                        .put("notifyAudience", false)
                        .putNull("revisionId")
                        .put("confirmed", true);
        action.putArray("notifyMentions").add(reader.principal().toString());
        var published =
                mvc.perform(
                                post(path + "/commands")
                                        .session(writer.session())
                                        .header("Origin", ORIGIN)
                                        .header("X-CSRF-TOKEN", csrf)
                                        .header("Idempotency-Key", UUID.randomUUID().toString())
                                        .header("If-Match", draft.getHeader("ETag"))
                                        .contentType("application/json")
                                        .content(json.writeValueAsString(action)))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        String revision = json.readTree(published).path("data").path("targetId").stringValue();
        assertThat(revision).isNotBlank();
        assertThat(mentionRecipients(announcement, "ANNOUNCEMENT_MENTIONED"))
                .containsExactly(reader.principal());
        String mention =
                openDeliveredMention(
                        reader, "ANNOUNCEMENT_MENTIONED", "ANNOUNCEMENT", announcement);

        mvc.perform(
                        put("/api/v1/works/" + target + "/content")
                                .session(writer.session())
                                .header("Origin", ORIGIN)
                                .header("X-CSRF-TOKEN", csrf)
                                .header("Idempotency-Key", UUID.randomUUID().toString())
                                .header("If-Match", "\"v1\"")
                                .contentType("application/json")
                                .content(
                                        "{\"version\":\"1\",\"title\":\"Renamed linked work\",\"summary\":null,\"body\":\"Ordinary content\",\"confirmed\":true}"))
                .andExpect(status().isOk());
        var stable =
                mvc.perform(get(path).session(reader.session()))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse();
        assertThat(stable.getContentAsString()).doesNotContain(target.toString());
        mvc.perform(
                        get(path + "/content")
                                .queryParam("view", "reader")
                                .queryParam("revision", revision)
                                .session(reader.session()))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist("ETag"))
                .andExpect(
                        jsonPath("$.data.resources[?(@.kind == 'work')].title")
                                .value(org.hamcrest.Matchers.contains("Renamed linked work")))
                .andExpect(
                        jsonPath("$.data.resources[?(@.kind == 'work')].frozenLabel")
                                .value(org.hamcrest.Matchers.contains("Original linked work")));

        mvc.perform(
                        put("/api/v1/works/" + target + "/visibility")
                                .session(writer.session())
                                .header("Origin", ORIGIN)
                                .header("X-CSRF-TOKEN", csrf)
                                .header("Idempotency-Key", UUID.randomUUID().toString())
                                .header("If-Match", "\"v2\"")
                                .contentType("application/json")
                                .content(
                                        "{\"version\":\"2\",\"visibility\":\"PRIVATE\",\"confirmed\":true}"))
                .andExpect(status().isOk());
        var denied =
                mvc.perform(
                                get(path + "/content")
                                        .queryParam("view", "reader")
                                        .queryParam("revision", revision)
                                        .session(reader.session()))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.data.resources.length()").value(1))
                        .andExpect(
                                jsonPath("$.data.resources[0].id")
                                        .value(reader.principal().toString()))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        assertThat(denied)
                .doesNotContain(target.toString(), "Original linked work", "Renamed linked work")
                .contains("资源不可用");
        mvc.perform(get(path).session(reader.session()))
                .andExpect(status().isOk())
                .andExpect(header().string("ETag", stable.getHeader("ETag")));

        var current =
                mvc.perform(get(path).session(writer.session()))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse();
        action.put("action", "WITHDRAW")
                .put("version", json.readTree(published).path("data").path("version").stringValue())
                .put("explanation", "Withdrawal fixture");
        action.remove("notifyMentions");
        mvc.perform(
                        post(path + "/commands")
                                .session(writer.session())
                                .header("Origin", ORIGIN)
                                .header("X-CSRF-TOKEN", csrf)
                                .header("Idempotency-Key", UUID.randomUUID().toString())
                                .header("If-Match", current.getHeader("ETag"))
                                .contentType("application/json")
                                .content(json.writeValueAsString(action)))
                .andExpect(status().isOk());
        mvc.perform(get(path).session(reader.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.state").value("WITHDRAWN"))
                .andExpect(jsonPath("$.data.title").isEmpty());
        mvc.perform(
                        get(path + "/content")
                                .queryParam("view", "reader")
                                .queryParam("revision", revision)
                                .session(reader.session()))
                .andExpect(status().isNotFound());
        assertMentionInaccessible(reader, mention);
    }

    @Test
    void openPollIndexesCurrentPeopleButDropsSuppressedProfilesAndFrozenNames() throws Exception {
        browser.initializeEmptyStream();
        var writer = login(true);
        var reader = login(false);
        var target = login(false);
        jdbc.sql(
                        """
                UPDATE laslog.platform_profiles SET display_name='V101 Suppression Example',profile_updated_at=clock_timestamp()
                WHERE principal_id=:id
                """)
                .param("id", target.principal())
                .update();
        String csrf = proof(writer);
        String marker = ":user[]{id=\"" + target.principal() + "\"}";
        var create =
                json.createObjectNode()
                        .put("scopeKind", "PLATFORM")
                        .putNull("scopeId")
                        .put("title", "Poll reference owner")
                        .put("description", marker)
                        .put("privacy", "NAMED")
                        .put("selectionMode", "SINGLE_CHOICE")
                        .put("maxSelections", "1")
                        .put("abstention", false)
                        .put("resultVisibility", "LIVE")
                        .put("outcomeType", "SURVEY")
                        .putNull("quorum")
                        .putNull("ratioNumerator")
                        .putNull("ratioDenominator")
                        .put("visitorAdmission", false)
                        .put("visitorVoting", false)
                        .putNull("deadline")
                        .put("notifyEligible", false)
                        .put("confirmed", true);
        create.putArray("options").add("One").add("Two");
        var created =
                mvc.perform(
                                post("/api/v1/polls")
                                        .session(writer.session())
                                        .header("Origin", ORIGIN)
                                        .header("X-CSRF-TOKEN", csrf)
                                        .header("Idempotency-Key", UUID.randomUUID().toString())
                                        .contentType("application/json")
                                        .content(json.writeValueAsString(create)))
                        .andExpect(status().isCreated())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        var receipt = json.readTree(created).path("data");
        String poll = receipt.path("pollId").stringValue();
        String path = "/api/v1/polls/" + poll;
        var draft =
                mvc.perform(get(path).session(writer.session()))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse();
        assertThat(draft.getContentAsString()).contains(target.principal().toString());
        mvc.perform(get(path + "/content").session(reader.session()))
                .andExpect(status().isNotFound());
        mvc.perform(
                        get(path + "/publication-mentions")
                                .param("version", receipt.path("version").stringValue())
                                .session(writer.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].id").value(target.principal().toString()));
        var open =
                json.createObjectNode()
                        .put("version", receipt.path("version").stringValue())
                        .put("action", "OPEN")
                        .putNull("deadline")
                        .putNull("reason")
                        .put("confirmed", true);
        open.putArray("notifyMentions").add(target.principal().toString());
        mvc.perform(
                        post(path + "/commands")
                                .session(writer.session())
                                .header("Origin", ORIGIN)
                                .header("X-CSRF-TOKEN", csrf)
                                .header("Idempotency-Key", UUID.randomUUID().toString())
                                .header("If-Match", draft.getHeader("ETag"))
                                .contentType("application/json")
                                .content(json.writeValueAsString(open)))
                .andExpect(status().isOk());
        assertThat(mentionRecipients(UUID.fromString(poll), "POLL_MENTIONED"))
                .containsExactly(target.principal());
        openDeliveredMention(target, "POLL_MENTIONED", "POLL", UUID.fromString(poll));
        mvc.perform(get(path + "/content").session(target.session())).andExpect(status().isOk());
        var stable =
                mvc.perform(get(path).session(reader.session()))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.data.referenceContent").value(true))
                        .andExpect(jsonPath("$.data.poll.description").value(""))
                        .andReturn()
                        .getResponse();
        mvc.perform(get(path + "/content").session(reader.session()))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist("ETag"))
                .andExpect(
                        jsonPath("$.data.resources[0].frozenLabel")
                                .value("V101 Suppression Example"));
        String reverse = "/api/v1/profiles/" + target.principal() + "/referenced-by";
        mvc.perform(get(reverse).session(reader.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].id").value(poll));

        jdbc.sql("UPDATE laslog.platform_principals SET terminal=true WHERE principal_id=:id")
                .param("id", target.principal())
                .update();
        var denied =
                mvc.perform(get(path + "/content").session(reader.session()))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.data.resources").isEmpty())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        assertThat(denied)
                .doesNotContain(target.principal().toString(), "V101 Suppression Example")
                .contains("资源不可用");
        mvc.perform(get(path).session(reader.session()))
                .andExpect(status().isOk())
                .andExpect(header().string("ETag", stable.getHeader("ETag")));
        mvc.perform(get(reverse).session(reader.session())).andExpect(status().isNotFound());
    }

    @Test
    void workPublicationMentionsRequireOptInAndRollbackUnavailableAudienceWithoutDuplicateOutbox()
            throws Exception {
        browser.initializeEmptyStream();
        var writer = login(true);
        var eligible = login(false);
        var revoked = login(false);
        String csrf = proof(writer);
        String canonical =
                ":user[]{id=\\\""
                        + eligible.principal()
                        + "\\\"} and :user[]{id=\\\""
                        + revoked.principal()
                        + "\\\"}";
        UUID silent =
                createCatalogueWork(
                        writer, csrf, "Publish without opted-in mentions", "[]", canonical);
        UUID source =
                createCatalogueWork(
                        writer, csrf, "Publish with authorized consent", "[]", canonical);
        String path = "/api/v1/works/" + source;
        assertThat(mentionRecipients(silent)).isEmpty();
        assertThat(mentionRecipients(source)).isEmpty();
        publishWork(writer, csrf, silent, 0, "PUBLISH");
        assertThat(mentionRecipients(silent)).isEmpty();

        mvc.perform(
                        get(path + "/publication-mentions")
                                .param("version", "0")
                                .session(writer.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2));
        mvc.perform(
                        get(path + "/publication-mentions")
                                .param("version", "0")
                                .session(eligible.session()))
                .andExpect(status().isNotFound());
        assertThat(mentionRecipients(source)).isEmpty();

        jdbc.sql("UPDATE laslog.platform_principals SET terminal=true WHERE principal_id=:id")
                .param("id", revoked.principal())
                .update();
        mvc.perform(
                        get(path + "/publication-mentions")
                                .param("version", "0")
                                .session(writer.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].id").value(eligible.principal().toString()));
        var publish =
                json.createObjectNode()
                        .put("version", "0")
                        .put("action", "PUBLISH")
                        .put("confirmed", true);
        publish.putArray("notifyMentions")
                .add(eligible.principal().toString())
                .add(revoked.principal().toString());
        var denied =
                mvc.perform(
                                put(path + "/lifecycle")
                                        .session(writer.session())
                                        .header("Origin", ORIGIN)
                                        .header("X-CSRF-TOKEN", csrf)
                                        .header("If-Match", "\"v0\"")
                                        .header("Idempotency-Key", UUID.randomUUID().toString())
                                        .contentType("application/json")
                                        .content(json.writeValueAsString(publish)))
                        .andExpect(status().isConflict())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        assertThat(denied)
                .doesNotContain(eligible.principal().toString(), revoked.principal().toString());
        mvc.perform(get(path).session(writer.session()))
                .andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"v0\""))
                .andExpect(jsonPath("$.data.state").value("DRAFT"));
        assertThat(mentionRecipients(source)).isEmpty();

        publish.putArray("notifyMentions").add(eligible.principal().toString());
        String key = UUID.randomUUID().toString();
        String payload = json.writeValueAsString(publish);
        for (int request = 0; request < 2; request++) {
            mvc.perform(
                            put(path + "/lifecycle")
                                    .session(writer.session())
                                    .header("Origin", ORIGIN)
                                    .header("X-CSRF-TOKEN", csrf)
                                    .header("If-Match", "\"v0\"")
                                    .header("Idempotency-Key", key)
                                    .contentType("application/json")
                                    .content(payload))
                    .andExpect(status().isOk());
        }
        mvc.perform(get(path).session(eligible.session()))
                .andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"v1\""))
                .andExpect(jsonPath("$.data.state").value("PUBLISHED"));
        assertThat(mentionRecipients(source)).containsExactly(eligible.principal());
        String mention = openDeliveredMention(eligible, "WORK_MENTIONED", "WORK", source);
        publishWork(writer, csrf, source, 1, "UNPUBLISH");
        mvc.perform(get(path).session(eligible.session())).andExpect(status().isNotFound());
        assertMentionInaccessible(eligible, mention);
    }

    private String openDeliveredMention(
            Login recipient, String kind, String targetKind, UUID source) throws Exception {
        notifications.deliverBatch(100);
        String base = "/api/v1/me/notifications";
        var page =
                mvc.perform(get(base).session(recipient.session()))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        String id = null;
        for (var row : json.readTree(page).path("data")) {
            if (kind.equals(row.path("kind").stringValue())) {
                assertThat(id).isNull();
                assertThat(row.get("context") == null || row.get("context").isNull()).isTrue();
                id = row.path("id").stringValue();
            }
        }
        assertThat(id).isNotBlank();
        mvc.perform(get(base + "/" + id + "/context").session(recipient.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.state").value("AVAILABLE"))
                .andExpect(jsonPath("$.data.destination.kind").value(targetKind))
                .andExpect(jsonPath("$.data.destination.id").value(source.toString()))
                .andExpect(jsonPath("$.data.deadline").isEmpty());
        return id;
    }

    private void assertMentionInaccessible(Login recipient, String id) throws Exception {
        mvc.perform(get("/api/v1/me/notifications/" + id + "/context").session(recipient.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.state").value("NOT_ACCESSIBLE"))
                .andExpect(jsonPath("$.data.destination").isEmpty())
                .andExpect(jsonPath("$.data.label").isEmpty());
    }

    private List<UUID> mentionRecipients(UUID source) {
        return mentionRecipients(source, "WORK_MENTIONED");
    }

    private List<UUID> mentionRecipients(UUID source, String kind) {
        return jdbc.sql(
                        """
                SELECT o.recipient_id FROM laslog.platform_notification_outbox o
                JOIN laslog.platform_audit_events e ON e.event_id=o.event_id
                WHERE e.target_id=:source AND o.kind=:kind
                """)
                .param("source", source)
                .param("kind", kind)
                .query(UUID.class)
                .list();
    }

    @Test
    void publishedWorkReadsBatchTargetsWithoutAddingQueriesToTheStableDetail() throws Exception {
        browser.initializeEmptyStream();
        var writer = login(true);
        var reader = login(false);
        String csrf = proof(writer);
        var markup = new ArrayList<String>();
        for (int i = 0; i < 5; i++) {
            UUID target =
                    createCatalogueWork(
                            writer, csrf, "Batch target " + i, "[]", "No references here");
            publishWork(writer, csrf, target, 0, "PUBLISH");
            markup.add(":work[]{id=\\\"" + target + "\\\"}");
        }
        UUID small = createCatalogueWork(writer, csrf, "One reference", "[]", markup.getFirst());
        UUID large =
                createCatalogueWork(
                        writer, csrf, "Five references", "[]", String.join(" ", markup));
        publishWork(writer, csrf, small, 0, "PUBLISH");
        publishWork(writer, csrf, large, 0, "PUBLISH");
        int plainSmall = countedReferenceRead(reader, small, 0);
        int plainLarge = countedReferenceRead(reader, large, 0);
        int bodySmall = countedReferenceRead(reader, small, 1);
        int bodyLarge = countedReferenceRead(reader, large, 5);
        assertThat(plainLarge).isLessThanOrEqualTo(plainSmall + 1);
        assertThat(bodyLarge).isLessThanOrEqualTo(bodySmall + 1);
    }

    private int countedReferenceRead(Login reader, UUID work, int length) throws Exception {
        var count = new int[1];
        var request =
                get("/api/v1/works/" + work + (length == 0 ? "" : "/content"))
                        .session(reader.session());
        if (length > 0) request.queryParam("view", "reader");
        referenceStatements.current.set(count);
        try {
            var result = mvc.perform(request).andExpect(status().isOk());
            if (length > 0) result.andExpect(jsonPath("$.data.resources.length()").value(length));
            else result.andExpect(jsonPath("$.data.body").value(""));
            assertThat(count[0]).isPositive().isLessThan(80);
            return count[0];
        } finally {
            referenceStatements.current.remove();
        }
    }

    @Intercepts(
            @Signature(
                    type = StatementHandler.class,
                    method = "prepare",
                    args = {Connection.class, Integer.class}))
    static class ReferenceStatementCount implements Interceptor {
        final ThreadLocal<int[]> current = new ThreadLocal<>();

        @Override
        public Object intercept(Invocation invocation) throws Throwable {
            var count = current.get();
            if (count != null) count[0]++;
            return invocation.proceed();
        }
    }

    @Test
    void completionRoutesBindExactAttemptOccurrenceAndCurrentBrowserScope() throws Exception {
        browser.initializeEmptyStream();
        var editor = login(true);
        var reader = login(false);
        String csrf = proof(editor);
        UUID project =
                referenceProject(editor, csrf, "Completion with private bytes", "ENGINEERING");
        UUID unrelated = referenceProject(editor, csrf, "Visible reference target", "LONG_TERM");
        String root = "/api/v1/projects/" + project;
        String completions = root + "/completions";
        var media =
                responseData(
                        mvc.perform(get(root + "/media").session(editor.session()))
                                .andExpect(status().isOk())
                                .andReturn());
        String version = media.path("version").stringValue();
        String owners = media.path("ownerSetVersion").stringValue();
        String match = "\"v" + version + "\"";
        var lookup =
                Map.of("targets", List.of(Map.of("kind", "project", "id", unrelated.toString())));
        mvc.perform(
                        referenceCommand(
                                post(completions + "/reference-targets"),
                                editor,
                                csrf,
                                null,
                                lookup))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].id").value(unrelated.toString()));
        mvc.perform(
                        referenceCommand(
                                post(completions + "/reference-targets"),
                                reader,
                                proof(reader),
                                null,
                                lookup))
                .andExpect(status().isNotFound());
        mvc.perform(get(completions).session(reader.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(0));

        byte[] pixels = image(16, 16);
        String key = UUID.randomUUID().toString();
        var staged =
                responseData(
                        mvc.perform(
                                        post(completions + "/uploads")
                                                .session(editor.session())
                                                .header("Origin", ORIGIN)
                                                .header("X-CSRF-TOKEN", csrf)
                                                .header("If-Match", match)
                                                .header("Idempotency-Key", key)
                                                .contentType("application/octet-stream")
                                                .content(pixels)
                                                .param("managementVersion", version)
                                                .param("ownerSetVersion", owners)
                                                .param("confirmed", "true")
                                                .param("size", Integer.toString(pixels.length)))
                                .andExpect(status().isCreated())
                                .andReturn());
        String occurrence = staged.path("attemptId").stringValue();
        String image = staged.path("imageId").stringValue();
        mvc.perform(
                        get(completions + "/uploads/" + key)
                                .session(editor.session())
                                .header("If-Match", match)
                                .param("managementVersion", version)
                                .param("ownerSetVersion", owners))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.imageId").value(image));
        String binary = root + "/media/completion/" + occurrence + "/" + image + "/content";
        mvc.perform(get(binary).session(editor.session())).andExpect(status().isNotFound());
        var structured =
                Map.of(
                        "summaryMarkdown",
                        ":project[]{id=\""
                                + unrelated
                                + "\"}\n\n![Result]("
                                + binary
                                + "?disposition=inline)",
                        "attemptId",
                        occurrence);
        mvc.perform(
                        referenceCommand(
                                post(root + "/business-status"),
                                editor,
                                csrf,
                                match,
                                Map.of(
                                        "managementVersion",
                                        version,
                                        "ownerSetVersion",
                                        owners,
                                        "confirmed",
                                        true,
                                        "businessStatus",
                                        "COMPLETED",
                                        "completion",
                                        structured)))
                .andExpect(status().isOk());
        mvc.perform(
                        get(completions)
                                .session(reader.session())
                                .param("page", "1")
                                .param("limit", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.items[0].completionId").value(occurrence))
                .andExpect(jsonPath("$.data.items[0].summaryMarkdown").doesNotExist());
        mvc.perform(get(completions + "/" + occurrence).session(reader.session()))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist("ETag"))
                .andExpect(jsonPath("$.data.resources[0].id").value(unrelated.toString()));
        mvc.perform(
                        get("/api/v1/projects/" + unrelated + "/completions/" + occurrence)
                                .session(reader.session()))
                .andExpect(status().isNotFound());
        String reverse = "/api/v1/projects/" + unrelated + "/referenced-by";
        mvc.perform(get(reverse).session(reader.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].field").value("PROJECT_COMPLETION"))
                .andExpect(jsonPath("$.data.items[0].id").value(occurrence))
                .andExpect(jsonPath("$.data.items[0].projectId").value(project.toString()));
        mvc.perform(get(binary).session(reader.session()).param("disposition", "inline"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("image/png"));
        mvc.perform(head(binary).session(reader.session())).andExpect(status().isOk());
        jdbc.sql("UPDATE laslog.projects SET visibility='PROJECT_PRIVATE' WHERE project_id=:p")
                .param("p", project)
                .update();
        mvc.perform(get(completions + "/" + occurrence).session(reader.session()))
                .andExpect(status().isNotFound());
        mvc.perform(get(binary).session(reader.session())).andExpect(status().isNotFound());
        mvc.perform(get(reverse).session(reader.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items").isEmpty());
    }

    @Test
    void projectReferenceBodiesAndBacklinksUseCurrentProjectAndTaskScope() throws Exception {
        browser.initializeEmptyStream();
        var editor = login(true);
        var reader = login(false);
        String csrf = proof(editor);
        UUID target = referenceProject(editor, csrf, "Visible reference fixture", "ENGINEERING");
        UUID engineering =
                referenceProject(editor, csrf, "Engineering reference owner", "ENGINEERING");
        UUID longTerm = referenceProject(editor, csrf, "Long-term reference owner", "LONG_TERM");
        String source = "/api/v1/projects/" + engineering;
        String longSource = "/api/v1/projects/" + longTerm;
        String targetPath = "/api/v1/projects/" + target + "/referenced-by";
        String directive = ":project[Writer label]{id=\"" + target + "\"}";

        var media =
                responseData(
                        mvc.perform(get(source + "/media").session(editor.session()))
                                .andExpect(status().isOk())
                                .andReturn());
        mvc.perform(
                        referenceCommand(
                                put(source + "/media/description"),
                                editor,
                                csrf,
                                "\"v" + media.path("version").stringValue() + "\"",
                                Map.of(
                                        "managementVersion",
                                        media.path("version").stringValue(),
                                        "ownerSetVersion",
                                        media.path("ownerSetVersion").stringValue(),
                                        "confirmed",
                                        true,
                                        "markdown",
                                        directive)))
                .andExpect(status().isOk());
        String stage =
                referencePlanning(
                        editor,
                        csrf,
                        source,
                        "/progress/stages",
                        Map.of(
                                "title",
                                "Exact stage",
                                "description",
                                directive,
                                "confirmed",
                                true));
        String milestone =
                referencePlanning(
                        editor,
                        csrf,
                        longSource,
                        "/progress/stages",
                        Map.of(
                                "title",
                                "Exact milestone",
                                "description",
                                directive,
                                "confirmed",
                                true));
        String task =
                referencePlanning(
                        editor,
                        csrf,
                        source,
                        "/tasks",
                        Map.of(
                                "title",
                                "Member-only task",
                                "description",
                                directive,
                                "priority",
                                "NORMAL",
                                "confirmed",
                                true));
        String taskPath = source + "/tasks/" + task;
        String taskVersion =
                mvc.perform(get(taskPath).session(editor.session()))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getHeader("ETag");
        mvc.perform(
                        referenceCommand(
                                post(taskPath + "/complete"),
                                editor,
                                csrf,
                                taskVersion,
                                Map.of("note", directive, "confirmed", true)))
                .andExpect(status().isOk());

        mvc.perform(get(source + "/media").session(reader.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.referenceContent").value(true))
                .andExpect(jsonPath("$.data.description").value(""));
        mvc.perform(
                        get(source + "/media/description")
                                .param("view", "author")
                                .session(reader.session()))
                .andExpect(status().isNotFound());
        mvc.perform(
                        get(source + "/media/description")
                                .param("view", "author")
                                .session(editor.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.markdown").value(directive));
        mvc.perform(
                        get(taskPath + "/content")
                                .param("field", "description")
                                .param("view", "reader")
                                .session(reader.session()))
                .andExpect(status().isNotFound());
        mvc.perform(get(targetPath).session(reader.session()))
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath(
                                "$.data.items[*].field",
                                org.hamcrest.Matchers.containsInAnyOrder(
                                        "PROJECT_DESCRIPTION",
                                        "STAGE_DESCRIPTION",
                                        "MILESTONE_DESCRIPTION")));
        UUID membership = UUID.randomUUID();
        jdbc.sql(
                        "INSERT INTO laslog.project_memberships(membership_id,project_id,principal_id,joined_at) VALUES(:id,:p,:u,now())")
                .param("id", membership)
                .param("p", engineering)
                .param("u", reader.principal())
                .update();
        mvc.perform(get(taskPath).session(reader.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.descriptionReferences").value(true))
                .andExpect(jsonPath("$.data.completionReferences").value(true));
        for (String field : List.of("description", "completion")) {
            mvc.perform(
                            get(taskPath + "/content")
                                    .param("view", "reader")
                                    .param("field", field)
                                    .session(reader.session()))
                    .andExpect(status().isOk())
                    .andExpect(header().doesNotExist("ETag"))
                    .andExpect(jsonPath("$.data.resources[0].id").value(target.toString()));
        }
        for (String path :
                List.of(
                        source + "/progress/stages/" + stage,
                        longSource + "/progress/stages/" + milestone)) {
            mvc.perform(get(path + "/content").param("view", "reader").session(reader.session()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.resources[0].id").value(target.toString()));
        }
        mvc.perform(get(targetPath).session(reader.session()))
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath(
                                "$.data.items[*].field",
                                org.hamcrest.Matchers.hasItem("TASK_DESCRIPTION")));

        jdbc.sql("UPDATE laslog.projects SET visibility='PROJECT_PRIVATE' WHERE project_id=:p")
                .param("p", target)
                .update();
        mvc.perform(
                        get(source + "/media/description")
                                .param("view", "reader")
                                .session(reader.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.resources").isEmpty());
        mvc.perform(get(targetPath).session(reader.session())).andExpect(status().isNotFound());
        jdbc.sql("UPDATE laslog.projects SET visibility='MEMBER_VISIBLE' WHERE project_id=:p")
                .param("p", target)
                .update();
        mvc.perform(
                        get(source + "/media/description")
                                .param("view", "reader")
                                .session(reader.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.resources[0].id").value(target.toString()));
        jdbc.sql(
                        "UPDATE laslog.project_memberships SET ended_at=now(),end_reason='REMOVED' WHERE membership_id=:id")
                .param("id", membership)
                .update();
        mvc.perform(
                        get(taskPath + "/content")
                                .param("field", "completion")
                                .param("view", "reader")
                                .session(reader.session()))
                .andExpect(status().isNotFound());
        mvc.perform(get(targetPath).session(reader.session()))
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath(
                                "$.data.items[*].field",
                                org.hamcrest.Matchers.containsInAnyOrder(
                                        "PROJECT_DESCRIPTION",
                                        "STAGE_DESCRIPTION",
                                        "MILESTONE_DESCRIPTION")));
    }

    private UUID referenceProject(Login editor, String csrf, String name, String type)
            throws Exception {
        var result =
                mvc.perform(
                                referenceCommand(
                                        post("/api/v1/projects"),
                                        editor,
                                        csrf,
                                        null,
                                        Map.of(
                                                "name",
                                                name,
                                                "summary",
                                                "Reference project fixture",
                                                "projectType",
                                                type,
                                                "businessStatus",
                                                "PREPARING",
                                                "confirmed",
                                                true)))
                        .andExpect(status().isOk())
                        .andReturn();
        return UUID.fromString(responseData(result).path("projectId").stringValue());
    }

    private String referencePlanning(
            Login editor, String csrf, String project, String route, Map<String, ?> body)
            throws Exception {
        String etag =
                mvc.perform(get(project + "/progress").session(editor.session()))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getHeader("ETag");
        var result =
                mvc.perform(referenceCommand(post(project + route), editor, csrf, etag, body))
                        .andExpect(status().isOk())
                        .andReturn();
        return responseData(result).path("targetId").stringValue();
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder
            referenceCommand(
                    org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder
                            request,
                    Login editor,
                    String csrf,
                    String etag,
                    Map<String, ?> body) {
        if (etag != null) request.header("If-Match", etag);
        return request.session(editor.session())
                .header("Origin", ORIGIN)
                .header("X-CSRF-TOKEN", csrf)
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType("application/json")
                .content(json.writeValueAsString(body));
    }

    private tools.jackson.databind.JsonNode responseData(
            org.springframework.test.web.servlet.MvcResult result) throws Exception {
        return json.readTree(result.getResponse().getContentAsString()).path("data");
    }

    @Test
    void privateContentRoutesPreserveOwnershipAndDeliverExactRepresentations() throws Exception {
        browser.initializeEmptyStream();
        long generated = store.derivatives().generated();
        long previews = coordinator.snapshot().preview().completed();
        var admin = login(true);
        var outsider = login(false);
        var work = UUID.randomUUID();
        var announcement = UUID.randomUUID();
        var poll = UUID.randomUUID();
        jdbc.sql(
                        """
                INSERT INTO laslog.works(work_id,owner_type,owner_principal_id,created_by_principal_id,title,state,visibility,created_at,updated_at)
                VALUES(:id,'PERSONAL',:owner,:owner,'Private work','DRAFT','PRIVATE',now(),now())
                """)
                .param("id", work)
                .param("owner", admin.principal())
                .update();
        jdbc.sql(
                        """
                INSERT INTO laslog.announcements(announcement_id,scope_kind,priority,created_at,updated_at)
                VALUES(:id,'PLATFORM','IMPORTANT',now(),now())
                """)
                .param("id", announcement)
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.announcement_drafts VALUES(:id,'Private announcement','draft',NULL,now())")
                .param("id", announcement)
                .update();
        jdbc.sql(
                        """
                INSERT INTO laslog.polls(poll_id,scope_kind,title,description,state,privacy,selection_mode,max_selections,
                    abstention,result_visibility,outcome_type,visitor_admission,visitor_voting,created_at,updated_at)
                VALUES(:id,'PLATFORM','Private poll','draft','DRAFT','NAMED','SINGLE_CHOICE',1,false,'LIVE','DECISION',false,false,now(),now())
                """)
                .param("id", poll)
                .update();

        byte[] photo = image(1700, 490);
        var photoPaths = new ArrayList<Uploaded>();
        var otherPaths = new ArrayList<Uploaded>();
        var additional = image(12, 12);
        for (var target :
                List.of(
                        new Target("works", work),
                        new Target("announcements", announcement),
                        new Target("polls", poll))) {
            photoPaths.add(upload(admin, target, "photo.png", "image/png", photo));
            otherPaths.add(
                    upload(
                            admin,
                            target,
                            "notes.txt",
                            "text/plain",
                            "ordinary text".getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        }
        var small = upload(admin, new Target("works", work), "small.png", "image/png", additional);
        awaitDerivatives(generated + 6);

        for (var file : photoPaths) {
            var original =
                    mvc.perform(get(file.path()).session(admin.session()))
                            .andExpect(status().isOk())
                            .andExpect(header().string("Cache-Control", "no-store"))
                            .andExpect(content().bytes(photo))
                            .andReturn()
                            .getResponse();
            String originalTag = original.getHeader("ETag");
            assertThat(original.getHeader("Content-Disposition")).startsWith("attachment");
            var request = get(file.path()).session(admin.session()).param("variant", "thumbnail");
            var thumb =
                    mvc.perform(request)
                            .andExpect(status().isOk())
                            .andExpect(content().contentType("image/jpeg"))
                            .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                            .andExpect(header().string("Cache-Control", "no-store"))
                            .andReturn()
                            .getResponse();
            var bytes = thumb.getContentAsByteArray();
            String tag = thumb.getHeader("ETag");
            assertThat(tag).isNotEqualTo(originalTag);
            assertThat(thumb.getContentLength()).isEqualTo(bytes.length);
            assertThat(thumb.getHeader("Content-Disposition")).startsWith("inline");
            assertThat(ImageIO.read(new ByteArrayInputStream(bytes)).getWidth()).isEqualTo(480);
            mvc.perform(
                            get(file.path())
                                    .session(admin.session())
                                    .param("variant", "thumbnail")
                                    .header("Range", "bytes=0-15")
                                    .header("If-Range", tag))
                    .andExpect(status().isPartialContent())
                    .andExpect(content().bytes(Arrays.copyOf(bytes, 16)));
            mvc.perform(
                            get(file.path())
                                    .session(admin.session())
                                    .param("variant", "thumbnail")
                                    .header("Range", "bytes=0-15")
                                    .header("If-Range", originalTag))
                    .andExpect(status().isOk())
                    .andExpect(content().bytes(bytes));
            mvc.perform(get(file.path()).session(outsider.session()).param("variant", "thumbnail"))
                    .andExpect(status().isNotFound());
            mvc.perform(head(file.path()).session(admin.session()).param("variant", "thumbnail"))
                    .andExpect(status().isBadRequest());
            mvc.perform(head(file.path()).session(admin.session()))
                    .andExpect(status().isOk())
                    .andExpect(header().string("ETag", originalTag));
        }
        for (var file : otherPaths)
            mvc.perform(get(file.path()).session(admin.session()).param("variant", "preview"))
                    .andExpect(status().isUnprocessableContent())
                    .andExpect(jsonPath("$.error.code").value("IMAGE_NOT_DISPLAYABLE"));
        mvc.perform(get(small.path()).session(admin.session()).param("variant", "preview"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("image/png"))
                .andExpect(content().bytes(additional));

        // The existing investigation must use the original and the initiating login's recent
        // password.
        var historical = photoPaths.get(1);
        var revision = UUID.randomUUID();
        jdbc.sql(
                        """
                INSERT INTO laslog.announcement_revisions(revision_id,announcement_id,ordinal,title,body,published_at)
                VALUES(:revision,:id,1,'Prior notice','retained',now())
                """)
                .param("id", announcement)
                .param("revision", revision)
                .update();
        jdbc.sql("INSERT INTO laslog.announcement_revision_files VALUES(:id,:revision,:file)")
                .param("id", announcement)
                .param("revision", revision)
                .param("file", historical.id())
                .update();
        recent(admin);
        String investigation =
                "/api/v1/platform/announcements/"
                        + announcement
                        + "/investigations/files/"
                        + historical.id()
                        + "/content";
        mvc.perform(
                        post(investigation)
                                .session(admin.session())
                                .header("Origin", ORIGIN)
                                .header("X-CSRF-TOKEN", proof(admin))
                                .contentType("application/json")
                                .content(
                                        "{\"revisionId\":\""
                                                + revision
                                                + "\",\"reason\":\"inspect private fixture\",\"confirmed\":true}"))
                .andExpect(status().isOk())
                .andExpect(content().bytes(photo));
        assertThat(coordinator.snapshot().downloads()).isZero();
        assertThat(coordinator.snapshot().preview().completed() - previews).isEqualTo(9);

        jdbc.sql(
                        "UPDATE laslog.works SET state='PUBLISHED', ever_published=true, visibility='MEMBER_VISIBLE' WHERE work_id=:work")
                .param("work", work)
                .update();
        jdbc.sql("INSERT INTO laslog.work_file_uses VALUES(:work,:file,'INLINE_IMAGE')")
                .param("work", work)
                .param("file", small.id())
                .update();
        var session = outsider.session();
        mvc.perform(get(small.path()).session(session).param("disposition", "inline"))
                .andExpect(status().isOk())
                .andExpect(content().bytes(additional));
        mvc.perform(get(small.path()).session(session)).andExpect(status().isNotFound());
        mvc.perform(get(small.path()).session(session).param("disposition", "attachment"))
                .andExpect(status().isNotFound());
        mvc.perform(head(small.path()).session(session)).andExpect(status().isNotFound());
        mvc.perform(get(small.path()).session(admin.session()))
                .andExpect(status().isOk())
                .andExpect(content().bytes(additional));
        mvc.perform(
                        get(small.path())
                                .session(admin.session())
                                .param("disposition", "attachment")
                                .param("purpose", "DOWNLOAD_ATTACHMENT"))
                .andExpect(status().isNotFound());
        mvc.perform(
                        get(small.path())
                                .session(session)
                                .param("disposition", "inline")
                                .param("purpose", "DOWNLOAD_ATTACHMENT"))
                .andExpect(status().isBadRequest());
        jdbc.sql("INSERT INTO laslog.work_file_uses VALUES(:work,:file,'DOWNLOAD_ATTACHMENT')")
                .param("work", work)
                .param("file", small.id())
                .update();
        mvc.perform(
                        get(small.path())
                                .session(session)
                                .param("disposition", "attachment")
                                .param("purpose", "DOWNLOAD_ATTACHMENT"))
                .andExpect(status().isOk())
                .andExpect(content().bytes(additional));
        jdbc.sql(
                        "DELETE FROM laslog.work_file_uses WHERE work_id=:work AND file_id=:file AND purpose='DOWNLOAD_ATTACHMENT'")
                .param("work", work)
                .param("file", small.id())
                .update();
        mvc.perform(
                        get(small.path())
                                .session(session)
                                .param("disposition", "attachment")
                                .param("purpose", "DOWNLOAD_ATTACHMENT"))
                .andExpect(status().isNotFound());
        jdbc.sql("INSERT INTO laslog.work_file_uses VALUES(:work,:file,'COVER')")
                .param("work", work)
                .param("file", small.id())
                .update();
        mvc.perform(get(small.path()).session(session))
                .andExpect(status().isOk())
                .andExpect(content().bytes(additional));
        mvc.perform(
                        get(small.path())
                                .session(session)
                                .param("disposition", "attachment")
                                .param("purpose", "DOWNLOAD_ATTACHMENT"))
                .andExpect(status().isNotFound());

        var defaultFrame = fixtureImage("default-frame.png");
        var separatePoster = fixtureImage("separate-poster.png");
        var workTarget = new Target("works", work);
        var first = upload(admin, workTarget, "default-frame.png", "image/png", defaultFrame);
        var poster = upload(admin, workTarget, "separate-poster.png", "image/png", separatePoster);
        var announcementPoster =
                upload(
                        admin,
                        new Target("announcements", announcement),
                        "separate-poster.png",
                        "image/png",
                        separatePoster);
        var pollPoster =
                upload(
                        admin,
                        new Target("polls", poll),
                        "separate-poster.png",
                        "image/png",
                        separatePoster);
        String version =
                mvc.perform(get("/api/v1/works/" + work).session(admin.session()))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getHeader("ETag");
        assertThat(version).isNotNull();
        String body =
                """
                ![First](%s?disposition=inline)

                ![Poster](%s?disposition=inline)
                """
                        .formatted(first.path(), poster.path());
        mvc.perform(
                        put("/api/v1/works/" + work + "/content")
                                .session(admin.session())
                                .header("Origin", ORIGIN)
                                .header("X-CSRF-TOKEN", proof(admin))
                                .header("Idempotency-Key", UUID.randomUUID().toString())
                                .header("If-Match", version)
                                .contentType("application/json")
                                .content(
                                        json.writeValueAsBytes(
                                                Map.of(
                                                        "title",
                                                        "Private work",
                                                        "summary",
                                                        "",
                                                        "body",
                                                        body,
                                                        "version",
                                                        version.substring(2, version.length() - 1),
                                                        "confirmed",
                                                        true))))
                .andExpect(status().isOk());
        assertThat(
                        jdbc.sql(
                                        "SELECT file_id FROM laslog.work_file_uses WHERE work_id=:work AND purpose='INLINE_IMAGE'")
                                .param("work", work)
                                .query(UUID.class)
                                .list())
                .containsExactlyInAnyOrder(first.id(), poster.id());

        awaitDerivatives(generated + 14);
        assertAnimationPreview(first, outsider, defaultFrame, 0xffff0000);
        assertAnimationPreview(poster, outsider, separatePoster, 0xff0000ff);
        assertAnimationPreview(announcementPoster, admin, separatePoster, 0xff0000ff);
        assertAnimationPreview(pollPoster, admin, separatePoster, 0xff0000ff);

        // Use the isolated cache miss, not a race with the derivative worker.
        java.nio.file.Files.delete(
                workFiles
                        .storage()
                        .root()
                        .resolve("objects")
                        .resolve(poster.id().toString().substring(34))
                        .resolve(poster.id() + ".preview"));
        mvc.perform(get(poster.path()).session(session).param("variant", "preview"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error.code").value("ANIMATED_PREVIEW_UNAVAILABLE"));
        mvc.perform(get(poster.path()).session(session).param("disposition", "inline"))
                .andExpect(status().isOk())
                .andExpect(content().bytes(separatePoster));
        mvc.perform(
                        get(poster.path())
                                .session(session)
                                .param("disposition", "attachment")
                                .param("purpose", "DOWNLOAD_ATTACHMENT"))
                .andExpect(status().isNotFound());
        jdbc.sql("UPDATE laslog.works SET visibility='PRIVATE' WHERE work_id=:work")
                .param("work", work)
                .update();
        mvc.perform(get("/api/v1/works/" + work + "/authority").session(session))
                .andExpect(status().isNotFound());
        mvc.perform(get(first.path()).session(session).param("variant", "preview"))
                .andExpect(status().isNotFound());
        mvc.perform(get(poster.path()).session(session).param("disposition", "inline"))
                .andExpect(status().isNotFound());
    }

    private void assertAnimationPreview(
            Uploaded image, Login actor, byte[] source, int defaultPixel) throws Exception {
        var representation =
                mvc.perform(get(image.path()).session(actor.session()).param("variant", "preview"))
                        .andExpect(status().isOk())
                        .andExpect(content().contentType("image/png"))
                        .andExpect(header().string("X-Image-Animated", "true"))
                        .andReturn()
                        .getResponse()
                        .getContentAsByteArray();
        assertThat(representation).isNotEqualTo(source);
        assertThat(ImageIO.read(new ByteArrayInputStream(representation)).getRGB(0, 0))
                .isEqualTo(defaultPixel);
    }

    private static byte[] fixtureImage(String name) throws IOException {
        try (var input =
                PrivateContentHttpIntegrationTest.class.getResourceAsStream("/media/" + name)) {
            return Objects.requireNonNull(input).readAllBytes();
        }
    }

    private Uploaded upload(Login owner, Target target, String name, String media, byte[] bytes)
            throws Exception {
        String collection = "/api/v1/" + target.domain() + "/" + target.id() + "/files";
        var request =
                post(collection)
                        .session(owner.session())
                        .header("Origin", ORIGIN)
                        .header("X-CSRF-TOKEN", proof(owner))
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType("application/octet-stream")
                        .param("fileName", name)
                        .param("size", Integer.toString(bytes.length))
                        .param("confirmed", "true")
                        .content(bytes);
        if (!target.domain().equals("works")) request.param("mediaType", media);
        mvc.perform(request).andExpect(status().isCreated());
        UUID id =
                jdbc.sql(
                                """
                SELECT file FROM (
                    SELECT file_id AS file,display_name FROM laslog.work_files WHERE work_id=:id
                    UNION ALL SELECT file_id,display_name FROM laslog.announcement_files WHERE announcement_id=:id
                    UNION ALL SELECT file_id,display_name FROM laslog.poll_files WHERE poll_id=:id
                ) f WHERE display_name=:name
                """)
                        .param("id", target.id())
                        .param("name", name)
                        .query(UUID.class)
                        .single();
        return new Uploaded(id, collection + "/" + id + "/content");
    }

    @Test
    void projectCoverThumbnailNeverHandsOffTheOriginalAndRequiresTheCurrentAttachment()
            throws Exception {
        browser.initializeEmptyStream();
        var owner = login(true);
        var outsider = login(false);
        var created =
                mvc.perform(
                                post("/api/v1/projects")
                                        .session(owner.session())
                                        .header("Origin", ORIGIN)
                                        .header("X-CSRF-TOKEN", proof(owner))
                                        .header("Idempotency-Key", UUID.randomUUID().toString())
                                        .contentType("application/json")
                                        .content(
                                                "{\"name\":\"Private project cover\",\"summary\":null,\"confirmed\":true}"))
                        .andExpect(status().is2xxSuccessful())
                        .andReturn();
        String project =
                json.readTree(created.getResponse().getContentAsString())
                        .path("data")
                        .path("projectId")
                        .stringValue();
        jdbc.sql(
                        "UPDATE laslog.projects SET visibility='PROJECT_PRIVATE' WHERE project_id=CAST(:p AS uuid)")
                .param("p", project)
                .update();
        String media = "/api/v1/projects/" + project + "/media";
        byte[] small = image(32, 18);
        String first = stageCover(owner, media, small);
        attachCover(owner, media, first, "0");
        mvc.perform(get(media + "/cover/" + first + "/thumbnail").session(owner.session()))
                .andExpect(status().isNotFound());
        mvc.perform(get(media + "/cover/" + first + "/content").session(owner.session()))
                .andExpect(status().isOk())
                .andExpect(content().bytes(small));

        long generated = store.derivatives().generated();
        byte[] source = image(1700, 490);
        String second = stageCover(owner, media, source);
        attachCover(owner, media, second, "1");
        awaitDerivatives(generated + 2);
        var request = media + "/cover/" + second + "/thumbnail";
        var thumb =
                mvc.perform(get(request).session(owner.session()))
                        .andExpect(status().isOk())
                        .andExpect(header().string("Cache-Control", "no-store"))
                        .andReturn()
                        .getResponse()
                        .getContentAsByteArray();
        assertThat(thumb).isNotEqualTo(source);
        assertThat(ImageIO.read(new ByteArrayInputStream(thumb)).getWidth()).isEqualTo(480);
        mvc.perform(get(request).session(outsider.session())).andExpect(status().isNotFound());
        mvc.perform(get(media + "/cover/" + first + "/thumbnail").session(owner.session()))
                .andExpect(status().isNotFound());
    }

    private String stageCover(Login owner, String media, byte[] bytes) throws Exception {
        var result =
                mvc.perform(
                                post(media + "/cover/uploads")
                                        .session(owner.session())
                                        .header("Origin", ORIGIN)
                                        .header("X-CSRF-TOKEN", proof(owner))
                                        .header("Idempotency-Key", UUID.randomUUID().toString())
                                        .contentType("application/octet-stream")
                                        .param("confirmed", "true")
                                        .param("size", Integer.toString(bytes.length))
                                        .content(bytes))
                        .andExpect(status().isCreated())
                        .andReturn();
        return json.readTree(result.getResponse().getContentAsString())
                .path("data")
                .path("imageId")
                .stringValue();
    }

    private void attachCover(Login owner, String media, String cover, String version)
            throws Exception {
        var current =
                mvc.perform(get(media).session(owner.session()))
                        .andExpect(status().isOk())
                        .andReturn();
        String owners =
                json.readTree(current.getResponse().getContentAsString())
                        .path("data")
                        .path("ownerSetVersion")
                        .stringValue();
        mvc.perform(
                        put(media + "/cover")
                                .session(owner.session())
                                .header("Origin", ORIGIN)
                                .header("X-CSRF-TOKEN", proof(owner))
                                .header("If-Match", "\"v" + version + "\"")
                                .header("Idempotency-Key", UUID.randomUUID().toString())
                                .contentType("application/json")
                                .content(
                                        "{\"imageId\":\""
                                                + cover
                                                + "\",\"managementVersion\":\""
                                                + version
                                                + "\",\"ownerSetVersion\":\""
                                                + owners
                                                + "\",\"confirmed\":true}"))
                .andExpect(status().isOk());
    }

    @Test
    void catalogueAuthorizesTagsSearchAndPreservesTheFirstPublicationAcrossConcurrentEdits()
            throws Exception {
        browser.initializeEmptyStream();
        var owner = login(false);
        var reader = login(false);
        var csrf = proof(owner);
        var other = login(false);
        var otherCsrf = proof(other);
        var catalogue = "/api/v1/works/catalogue";
        var first =
                createCatalogueWork(
                        owner,
                        csrf,
                        "V96 Station",
                        "[\"ＭＣ\",\"mc\",\"铁路\"]",
                        "平台 建筑 <!-- internal -->");
        var next = createCatalogueWork(other, otherCsrf, "V96 Second", "[\"mc\"]", "平台");
        var hidden = createCatalogueWork(owner, csrf, "V96 Hidden", "[\"mc\",\"绝不公开\"]", "平台");
        var obsolete = createCatalogueWork(owner, csrf, "V96 Obsolete", "[\"仅待清理\"]", "平台");
        mvc.perform(
                        get(catalogue)
                                .session(reader.session())
                                .param("state", "DRAFT")
                                .param("q", "V96"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items").isEmpty());
        publishWork(owner, csrf, first, 0, "PUBLISH");
        publishWork(other, otherCsrf, next, 0, "PUBLISH");
        var initial =
                jdbc.sql("SELECT first_published_at FROM laslog.works WHERE work_id=:id")
                        .param("id", first)
                        .query(OffsetDateTime.class)
                        .single();
        publishWork(owner, csrf, first, 1, "UNPUBLISH");
        publishWork(owner, csrf, first, 2, "PUBLISH");
        assertThat(
                        jdbc.sql("SELECT first_published_at FROM laslog.works WHERE work_id=:id")
                                .param("id", first)
                                .query(OffsetDateTime.class)
                                .single())
                .isEqualTo(initial);

        String response =
                mvc.perform(
                                get(catalogue)
                                        .session(reader.session())
                                        .param("q", "v96 平台")
                                        .param("sort", "PUBLISHED_ASC")
                                        .param("tags", "[\"mc\"]")
                                        .param("limit", "1"))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.data.items[0].workId").value(first.toString()))
                        .andExpect(jsonPath("$.data.items[0].summary").value("平台 建筑"))
                        .andExpect(jsonPath("$.data.items[0].body").doesNotHaveJsonPath())
                        .andExpect(jsonPath("$.data.items[0].authors.length()").value(1))
                        .andExpect(
                                jsonPath("$.data.items[0].authors[0].handle")
                                        .value(owner.principal().toString().replace("-", "")))
                        .andExpect(
                                jsonPath("$.data.items[0].authors[0].principalId")
                                        .doesNotHaveJsonPath())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        var cursor = json.readTree(response).path("data").path("nextCursor").stringValue();
        mvc.perform(
                        get(catalogue)
                                .session(reader.session())
                                .param("q", "v96 平台")
                                .param("sort", "PUBLISHED_ASC")
                                .param("tags", "[\"mc\"]")
                                .param("limit", "1")
                                .param("cursor", cursor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].workId").value(next.toString()));
        mvc.perform(
                        get(catalogue)
                                .session(owner.session())
                                .param("q", "v96 平台")
                                .param("sort", "PUBLISHED_ASC")
                                .param("tags", "[\"mc\"]")
                                .param("limit", "1")
                                .param("cursor", cursor))
                .andExpect(status().isBadRequest());
        mvc.perform(get(catalogue).session(reader.session()).param("anchor", hidden.toString()))
                .andExpect(status().isNotFound());
        mvc.perform(get(catalogue).session(reader.session()).param("tags", "[\"mc\",\"铁路\"]"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(1));
        mvc.perform(
                        get(catalogue)
                                .session(reader.session())
                                .param("q", "v96")
                                .param("tagMatch", "ANY")
                                .param("tags", "[\"mc\",\"铁路\"]"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(2));
        mvc.perform(get(catalogue + "/tags").session(reader.session()).param("q", "mc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].uses").value(2));
        mvc.perform(get(catalogue + "/tags").session(reader.session()).param("q", "绝不"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items").isEmpty());
        mvc.perform(get("/api/v1/works/" + hidden + "/tags").session(reader.session()))
                .andExpect(status().isNotFound());

        try (var pool = java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor()) {
            var a =
                    pool.submit(
                            () ->
                                    updateCatalogueTags(
                                            owner, csrf, first, "tag-race-a", "[\"mc\",\"同期\"]"));
            var b =
                    pool.submit(
                            () ->
                                    updateCatalogueTags(
                                            owner, csrf, first, "tag-race-b", "[\"铁路\",\"同期\"]"));
            assertThat(List.of(a.get(), b.get())).containsExactlyInAnyOrder(200, 412);
        }
        mvc.perform(get("/api/v1/works/" + first + "/tags").session(owner.session()))
                .andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"v4\""))
                .andExpect(jsonPath("$.data.items[1]").value("同期"));
        mvc.perform(
                        delete("/api/v1/works/" + obsolete)
                                .session(owner.session())
                                .header("Origin", ORIGIN)
                                .header("X-CSRF-TOKEN", csrf)
                                .header("If-Match", "\"v0\"")
                                .header("Idempotency-Key", UUID.randomUUID().toString())
                                .contentType("application/json")
                                .content("{\"version\":\"0\",\"confirmed\":true}"))
                .andExpect(status().isOk());
        assertThat(
                        jdbc.sql("SELECT count(*) FROM laslog.work_tags WHERE tag_key='仅待清理'")
                                .query(Long.class)
                                .single())
                .isZero();
        assertThat(
                        jdbc.sql("SELECT count(*) FROM laslog.work_tags WHERE tag_key='mc'")
                                .query(Long.class)
                                .single())
                .isEqualTo(1);
    }

    @Test
    void platformGovernanceUsesItsOwnLoginAndFiltersBeforeProjectAndWorkWindows() throws Exception {
        browser.initializeEmptyStream();
        var platform = login(true);
        var secondPlatform = login(true);
        var owner = login(false);
        var reader = login(false);
        var guest = login(false);
        var operator = login(false);
        var suspended = login(true);
        jdbc.sql("UPDATE laslog.platform_profiles SET suspended=true WHERE principal_id=:id")
                .param("id", suspended.principal())
                .update();
        var server = UUID.randomUUID();
        jdbc.sql(
                        "INSERT INTO laslog.managed_servers(server_id,name,created_at,updated_at) VALUES(:id,'M08 operator scope',now(),now())")
                .param("id", server)
                .update();
        jdbc.sql(
                        """
                INSERT INTO laslog.server_administrator_assignments(assignment_id,server_id,principal_id,created_at,state)
                VALUES(gen_random_uuid(),:id,:principal,now(),'ACTIVE')
                """)
                .param("id", server)
                .param("principal", operator.principal())
                .update();
        jdbc.sql("UPDATE laslog.platform_profiles SET member=false WHERE principal_id=:id")
                .param("id", guest.principal())
                .update();
        var legacy = UUID.randomUUID();
        var restricted = UUID.randomUUID();
        jdbc.sql(
                        """
                INSERT INTO laslog.projects(project_id,name,visibility,created_at,updated_at)
                VALUES(:first,'M08 Legacy','MEMBER_VISIBLE',now(),now()),
                      (:hidden,'M08 Scoped','PROJECT_PRIVATE',now(),now())
                """)
                .param("first", legacy)
                .param("hidden", restricted)
                .update();
        for (UUID project : List.of(legacy, restricted)) {
            jdbc.sql(
                            """
                    INSERT INTO laslog.project_memberships(membership_id,project_id,principal_id,joined_at)
                    VALUES(gen_random_uuid(),:p,:u,now())
                    """)
                    .param("p", project)
                    .param("u", owner.principal())
                    .update();
            jdbc.sql(
                            """
                    INSERT INTO laslog.project_owners(project_id,principal_id,established_at)
                    VALUES(:p,:u,now())
                    """)
                    .param("p", project)
                    .param("u", owner.principal())
                    .update();
        }
        mvc.perform(
                        get("/api/v1/platform/projects")
                                .session(platform.session())
                                .param("projectType", "UNCLASSIFIED")
                                .param("q", "M08 Legacy")
                                .param("owner", owner.principal().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].projectId").value(legacy.toString()))
                .andExpect(jsonPath("$.data.items[0].memberCount").value(1))
                .andExpect(jsonPath("$.data.items[0].type").isEmpty())
                .andExpect(jsonPath("$.data.items[0].summary").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.data.total").doesNotHaveJsonPath());
        jdbc.sql("UPDATE laslog.projects SET suspension_imposed=true WHERE project_id=:id")
                .param("id", restricted)
                .update();
        mvc.perform(
                        get("/api/v1/platform/projects")
                                .session(platform.session())
                                .param("phase", "SUSPENDED")
                                .param("visibility", "PROJECT_PRIVATE")
                                .param("q", "M08"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].projectId").value(restricted.toString()))
                .andExpect(jsonPath("$.data.items[0].suspended").value(true));
        jdbc.sql(
                        """
                INSERT INTO laslog.project_deletion_requests(request_id,project_id,actor_id,requested_at,due_at,state,revision)
                VALUES(gen_random_uuid(),:id,:owner,now(),now()+interval '720 hours','WAITING',0)
                """)
                .param("id", restricted)
                .param("owner", owner.principal())
                .update();
        mvc.perform(
                        get("/api/v1/platform/projects")
                                .session(platform.session())
                                .param("phase", "DELETING")
                                .param("q", "M08"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].projectId").value(restricted.toString()))
                .andExpect(jsonPath("$.data.items[0].deletion").value("WAITING"));
        for (var other : List.of(owner, reader, guest, operator, suspended)) {
            for (String endpoint : List.of("/api/v1/platform/projects", "/api/v1/platform/works")) {
                mvc.perform(get(endpoint).session(other.session()))
                        .andExpect(status().isForbidden());
            }
        }

        var csrf = proof(owner);
        var first = createCatalogueWork(owner, csrf, "M08 First", "[]", "internal");
        var second = createCatalogueWork(owner, csrf, "M08 Second", "[]", "internal");
        var hidden = createCatalogueWork(owner, csrf, "M08 Private", "[]", "internal");
        var draft = createCatalogueWork(owner, csrf, "M08 Draft", "[]", "internal");
        publishWork(owner, csrf, first, 0, "PUBLISH");
        publishWork(owner, csrf, second, 0, "PUBLISH");
        publishWork(owner, csrf, hidden, 0, "PUBLISH");
        jdbc.sql("UPDATE laslog.works SET visibility='PRIVATE' WHERE work_id=:id")
                .param("id", hidden)
                .update();
        var projectWork = UUID.randomUUID();
        jdbc.sql(
                        """
                INSERT INTO laslog.works(work_id,owner_type,project_id,created_by_principal_id,
                  title,state,ever_published,created_at,updated_at)
                VALUES(:id,'PROJECT',:project,:owner,'M08 Inherited','PUBLISHED',true,now(),now())
                """)
                .param("id", projectWork)
                .param("project", restricted)
                .param("owner", owner.principal())
                .update();

        String endpoint = "/api/v1/platform/works";
        var firstResult =
                mvc.perform(
                                get(endpoint)
                                        .session(platform.session())
                                        .param("q", "M08")
                                        .param("limit", "1"))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.data.items[0].workId").value(second.toString()))
                        .andExpect(jsonPath("$.data.items[0].communityVisible").value(true))
                        .andExpect(jsonPath("$.data.items[0].body").doesNotHaveJsonPath())
                        .andExpect(jsonPath("$.data.total").doesNotHaveJsonPath())
                        .andReturn();
        String cursor =
                json.readTree(firstResult.getResponse().getContentAsString())
                        .path("data")
                        .path("nextCursor")
                        .stringValue();
        mvc.perform(
                        get(endpoint)
                                .session(platform.session())
                                .param("q", "M08")
                                .param("limit", "1")
                                .param("cursor", cursor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].workId").value(first.toString()))
                .andExpect(jsonPath("$.data.nextCursor").isEmpty());
        mvc.perform(
                        get(endpoint)
                                .session(secondPlatform.session())
                                .param("q", "M08")
                                .param("limit", "1")
                                .param("cursor", cursor))
                .andExpect(status().isBadRequest());
        mvc.perform(
                        get(endpoint)
                                .session(platform.session())
                                .param("q", "M08")
                                .param("project", restricted.toString())
                                .param("visibility", "PRIVATE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].workId").value(projectWork.toString()))
                .andExpect(jsonPath("$.data.items[0].communityVisible").value(false));
        mvc.perform(
                        get(endpoint)
                                .session(platform.session())
                                .param("q", "M08 Draft")
                                .param("state", "DRAFT")
                                .param("visibility", "ALL"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].workId").value(draft.toString()));
        mvc.perform(get(endpoint).session(platform.session()).param("page", "1"))
                .andExpect(status().isBadRequest());
        var projects =
                governanceSql.record(
                        () ->
                                mvc.perform(
                                                get("/api/v1/platform/projects")
                                                        .session(platform.session())
                                                        .param("q", "M08")
                                                        .param("limit", "10"))
                                        .andExpect(status().isOk())
                                        .andExpect(jsonPath("$.data.items.length()").value(2)));
        assertThat(projects).hasSize(1);
        var oneWork =
                governanceSql.record(
                        () ->
                                mvc.perform(
                                                get(endpoint)
                                                        .session(platform.session())
                                                        .param("q", "M08")
                                                        .param("limit", "1"))
                                        .andExpect(status().isOk())
                                        .andExpect(jsonPath("$.data.items.length()").value(1)));
        var twoWorks =
                governanceSql.record(
                        () ->
                                mvc.perform(
                                                get(endpoint)
                                                        .session(platform.session())
                                                        .param("q", "M08")
                                                        .param("limit", "10"))
                                        .andExpect(status().isOk())
                                        .andExpect(jsonPath("$.data.items.length()").value(2)));
        assertThat(twoWorks).containsExactlyElementsOf(oneWork).hasSize(4);
    }

    @Test
    void archivedProjectVisitorCanReadPublishedWorkAndAttachmentButCannotGainNewGrants()
            throws Exception {
        browser.initializeEmptyStream();
        var owner = login(true);
        var admitted = login(false);
        var ungranted = login(false);
        for (Login visitor : List.of(admitted, ungranted)) {
            jdbc.sql("UPDATE laslog.platform_profiles SET member=false WHERE principal_id=:id")
                    .param("id", visitor.principal())
                    .update();
        }
        String csrf = proof(owner);
        UUID project =
                referenceProject(owner, csrf, "Archived visitor work fixture", "ENGINEERING");
        String workCollection = "/api/v1/works";
        var payload =
                Map.of(
                        "ownerType",
                        "PROJECT",
                        "projectId",
                        project,
                        "title",
                        "Retained published work",
                        "summary",
                        "Original project audience",
                        "body",
                        "Historical material",
                        "confirmed",
                        true,
                        "tags",
                        List.of());
        var created =
                mvc.perform(referenceCommand(post(workCollection), owner, csrf, null, payload))
                        .andExpect(status().isCreated())
                        .andReturn();
        UUID work = UUID.fromString(responseData(created).path("workId").stringValue());
        byte[] bytes =
                "Retained project attachment".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        var file = upload(owner, new Target("works", work), "history.txt", "text/plain", bytes);
        jdbc.sql("INSERT INTO laslog.work_file_uses VALUES(:work,:file,'DOWNLOAD_ATTACHMENT')")
                .param("work", work)
                .param("file", file.id())
                .update();
        jdbc.sql(
                        """
                        UPDATE laslog.works SET state='PUBLISHED',ever_published=true,first_published_at=now()
                        WHERE work_id=:work
                        """)
                .param("work", work)
                .update();
        jdbc.sql(
                        """
                        INSERT INTO laslog.visitor_access_assignments
                        (assignment_id,principal_id,capability,scope_type,scope_id,created_at,state)
                        VALUES(uuidv7(),:visitor,'project.content.read','PROJECT',:project,now(),'ACTIVE')
                        """)
                .param("visitor", admitted.principal())
                .param("project", project)
                .update();
        jdbc.sql(
                        """
                        UPDATE laslog.projects SET lifecycle='ARCHIVED',visibility='PROJECT_PRIVATE',
                            visitor_admission=true WHERE project_id=:project
                        """)
                .param("project", project)
                .update();

        String detail = workCollection + "/" + work;
        mvc.perform(
                        get(workCollection + "/catalogue")
                                .session(admitted.session())
                                .param("project", project.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].workId").value(work.toString()));
        mvc.perform(get(detail).session(admitted.session())).andExpect(status().isOk());
        mvc.perform(
                        get(file.path())
                                .session(admitted.session())
                                .param("disposition", "attachment")
                                .param("purpose", "DOWNLOAD_ATTACHMENT"))
                .andExpect(status().isOk())
                .andExpect(content().bytes(bytes));
        mvc.perform(get(detail).session(ungranted.session())).andExpect(status().isNotFound());
        mvc.perform(
                        get(file.path())
                                .session(ungranted.session())
                                .param("disposition", "attachment")
                                .param("purpose", "DOWNLOAD_ATTACHMENT"))
                .andExpect(status().isNotFound());
        mvc.perform(referenceCommand(post(workCollection), owner, csrf, null, payload))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("PROJECT_READ_ONLY"));

        recent(owner);
        String grants = "/api/v1/admin/visitor-assignments";
        var target =
                mvc.perform(
                                get(grants + "/targets/" + ungranted.principal())
                                        .session(owner.session()))
                        .andExpect(status().isOk())
                        .andReturn();
        var grant =
                json.createObjectNode()
                        .put("principalId", ungranted.principal().toString())
                        .put("capability", "project.content.read")
                        .put("scopeId", project.toString())
                        .putNull("expiresAt")
                        .put("reason", "Confirm exact archived scope")
                        .put("confirmed", true)
                        .put(
                                "expectedRevision",
                                responseData(target).path("revision").stringValue());
        mvc.perform(
                        post(grants)
                                .session(owner.session())
                                .header("Origin", ORIGIN)
                                .header("X-CSRF-TOKEN", csrf)
                                .contentType("application/json")
                                .content(json.writeValueAsString(grant)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("STATE_CONFLICT"));
        jdbc.sql("UPDATE laslog.projects SET suspension_imposed=true WHERE project_id=:project")
                .param("project", project)
                .update();
        mvc.perform(get(detail).session(admitted.session())).andExpect(status().isNotFound());
        jdbc.sql(
                        """
                        UPDATE laslog.projects SET suspension_imposed=false,deletion_executing=true
                        WHERE project_id=:project
                        """)
                .param("project", project)
                .update();
        mvc.perform(get(detail).session(admitted.session())).andExpect(status().isNotFound());
        mvc.perform(
                        get(file.path())
                                .session(admitted.session())
                                .param("disposition", "attachment")
                                .param("purpose", "DOWNLOAD_ATTACHMENT"))
                .andExpect(status().isNotFound());
    }

    @Test
    void pendingVisitorWindowKeepsReadIndependentAndDefersUnvisitedOwnerErrors() throws Exception {
        browser.initializeEmptyStream();
        var visitor = login(false);
        jdbc.sql("UPDATE laslog.platform_profiles SET member=false WHERE principal_id=:id")
                .param("id", visitor.principal())
                .update();
        var server = UUID.randomUUID();
        jdbc.sql(
                        """
                        INSERT INTO laslog.managed_servers(server_id,name,created_at,updated_at)
                        VALUES (:server,'Pending decision fallback',now(),now())
                        """)
                .param("server", server)
                .update();
        jdbc.sql(
                        """
                        INSERT INTO laslog.polls
                            (poll_id,scope_kind,server_id,title,description,state,ever_opened,privacy,
                             selection_mode,max_selections,abstention,result_visibility,outcome_type,
                             visitor_admission,visitor_voting,created_at,updated_at,opened_at)
                        SELECT CAST('00000000-0000-0000-0000-' || lpad(to_hex(i),12,'0') AS uuid),
                               CASE WHEN i=1004 THEN 'SERVER' ELSE 'PLATFORM' END,
                               CASE WHEN i=1004 THEN CAST(:server AS uuid) END,
                               'Pending visitor fixture ' || i, 'Decision', 'OPEN', true, 'PROTECTED',
                               'SINGLE_CHOICE', 1, false, 'AFTER_CLOSE', 'DECISION',
                               i>=1001, i BETWEEN 1001 AND 1003, now(),now(),now()
                        FROM generate_series(1,1004) i
                        """)
                .param("server", server)
                .update();
        var noRead = new UUID(0L, 1001L);
        var first = new UUID(0L, 1002L);
        var second = new UUID(0L, 1003L);
        var unsupported = new UUID(0L, 1004L);
        try {
            for (UUID id : List.of(noRead, first, second)) {
                pendingPollGrant(visitor, id, "poll.vote");
                if (!id.equals(noRead)) pendingPollGrant(visitor, id, "poll.read");
            }
            String route = "/api/v1/me/pending-decisions";
            var empty =
                    mvc.perform(get(route).session(visitor.session()).param("limit", "1"))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.data.items").isEmpty())
                            .andReturn();
            String afterHidden = responseData(empty).path("nextCursor").stringValue();
            assertThat(afterHidden).isNotBlank();
            var visible =
                    mvc.perform(
                                    get(route)
                                            .session(visitor.session())
                                            .param("limit", "1")
                                            .param("cursor", afterHidden))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.data.items.length()").value(1))
                            .andExpect(
                                    jsonPath("$.data.items[0].poll.pollId").value(first.toString()))
                            .andReturn();
            String afterFirst = responseData(visible).path("nextCursor").stringValue();
            assertThat(afterFirst).isNotBlank();

            // Now the scan reaches the unsupported broad server-content capability after the
            // result.
            mvc.perform(
                            get(route)
                                    .session(visitor.session())
                                    .param("limit", "1")
                                    .param("cursor", afterFirst))
                    .andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.error.code").value("AUTHORIZATION_STATE_UNAVAILABLE"));
            pendingPollGrant(visitor, unsupported, "poll.read");
            mvc.perform(
                            get(route)
                                    .session(visitor.session())
                                    .param("limit", "1")
                                    .param("cursor", afterFirst))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.items.length()").value(1))
                    .andExpect(jsonPath("$.data.items[0].poll.pollId").value(second.toString()))
                    .andExpect(jsonPath("$.data.nextCursor").isEmpty());
        } finally {
            jdbc.sql(
                            """
                            UPDATE laslog.polls SET state='CLOSED',archived=true,closed_at=now()
                            WHERE poll_id BETWEEN :first AND :last
                            """)
                    .param("first", new UUID(0L, 1L))
                    .param("last", unsupported)
                    .update();
        }
    }

    private void pendingPollGrant(Login visitor, UUID poll, String capability) {
        jdbc.sql(
                        """
                        INSERT INTO laslog.visitor_access_assignments
                            (assignment_id,principal_id,capability,scope_type,scope_id,created_at,state)
                        VALUES (uuidv7(),:principal,:capability,'POLL',:poll,now(),'ACTIVE')
                        """)
                .param("principal", visitor.principal())
                .param("capability", capability)
                .param("poll", poll)
                .update();
    }

    private UUID createCatalogueWork(
            Login login, String csrf, String title, String tags, String body) throws Exception {
        var result =
                mvc.perform(
                                post("/api/v1/works")
                                        .session(login.session())
                                        .header("Origin", ORIGIN)
                                        .header("X-CSRF-TOKEN", csrf)
                                        .header("Idempotency-Key", UUID.randomUUID().toString())
                                        .contentType("application/json")
                                        .content(
                                                """
                                {"ownerType":"PERSONAL","projectId":null,"title":"%s","summary":null,
                                "body":"%s","confirmed":true,"tags":%s}
                                """
                                                        .formatted(title, body, tags)))
                        .andExpect(status().isCreated())
                        .andReturn();
        return UUID.fromString(
                json.readTree(result.getResponse().getContentAsString())
                        .path("data")
                        .path("workId")
                        .stringValue());
    }

    private void publishWork(Login owner, String csrf, UUID work, int version, String action)
            throws Exception {
        mvc.perform(
                        put("/api/v1/works/" + work + "/lifecycle")
                                .session(owner.session())
                                .header("Origin", ORIGIN)
                                .header("X-CSRF-TOKEN", csrf)
                                .header("Idempotency-Key", UUID.randomUUID().toString())
                                .header("If-Match", "\"v" + version + "\"")
                                .contentType("application/json")
                                .content(
                                        "{\"version\":\""
                                                + version
                                                + "\",\"confirmed\":true,\"action\":\""
                                                + action
                                                + "\"}"))
                .andExpect(status().isOk());
    }

    private int updateCatalogueTags(Login owner, String csrf, UUID work, String key, String tags)
            throws Exception {
        return mvc.perform(
                        put("/api/v1/works/" + work + "/content")
                                .session(owner.session())
                                .header("Origin", ORIGIN)
                                .header("X-CSRF-TOKEN", csrf)
                                .header("If-Match", "\"v3\"")
                                .header("Idempotency-Key", key)
                                .contentType("application/json")
                                .content(
                                        """
                                {"version":"3","title":"V96 Updated","summary":null,"body":"平台",
                                "confirmed":true,"tags":%s}
                                """
                                                .formatted(tags)))
                .andReturn()
                .getResponse()
                .getStatus();
    }

    private record Target(String domain, UUID id) {}

    private record Uploaded(UUID id, String path) {}

    private record Login(
            UUID subject,
            UUID principal,
            MockHttpSession session,
            OAuth2AuthenticationToken auth,
            MockHttpServletRequest request) {}

    private Login login(boolean admin) throws Exception {
        UUID subject = UUID.randomUUID(), principal = UUID.randomUUID();
        var request = new MockHttpServletRequest();
        var auth =
                browser.login(request, new MockHttpServletResponse(), subject, "Transfer fixture");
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
        return new Login(
                subject, principal, (MockHttpSession) request.getSession(false), auth, request);
    }

    private String proof(Login owner) throws Exception {
        var result =
                mvc.perform(get("/api/auth/csrf").session(owner.session()))
                        .andExpect(status().isOk())
                        .andReturn();
        return json.readTree(result.getResponse().getContentAsString()).get("token").stringValue();
    }

    private void recent(Login login) {
        var handle = clients.currentLogin(login.auth(), login.request());
        var attempt = passwords.begin(handle, "/workspace");
        String state = UUID.randomUUID().toString();
        passwords.bind(handle, attempt.id(), state);
        passwords.complete(
                handle,
                attempt.id(),
                state,
                ISSUER,
                login.subject(),
                handle.independent().sid(),
                Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS));
    }

    private void awaitDerivatives(long expected) throws Exception {
        long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        while (System.nanoTime() < deadline) {
            if (store.derivatives().generated() == expected) return;
            assertThat(store.derivatives().failed()).isZero();
            Thread.sleep(10);
        }
        fail("Expected " + expected + " generated variants: " + store.derivatives());
    }

    private static byte[] image(int width, int height) throws IOException {
        var image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        var random = new Random(5);
        var pixels = ((DataBufferInt) image.getRaster().getDataBuffer()).getData();
        for (int i = 0; i < pixels.length; i++) pixels[i] = random.nextInt(0x1000000);
        var bytes = new ByteArrayOutputStream();
        ImageIO.write(image, "PNG", bytes);
        return bytes.toByteArray();
    }
}
