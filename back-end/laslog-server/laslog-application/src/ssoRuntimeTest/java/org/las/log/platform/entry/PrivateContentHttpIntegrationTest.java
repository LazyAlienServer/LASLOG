package org.las.log.platform.entry;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.*;
import java.net.URI;
import java.time.*;
import java.util.*;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.las.log.LasLogApplication;
import org.las.log.identity.access.*;
import org.las.log.identity.session.PasswordEvidenceCustody;
import org.las.log.identity.session.sdk.CustodyAuthorizedClientRepository;
import org.las.log.platform.deletion.IndependentLedgerFixture;
import org.las.log.platform.entry.infrastructure.EntryMapper;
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

    @Autowired MockMvc mvc;
    @Autowired JdbcClient jdbc;
    @Autowired EntryMapper entries;
    @Autowired IndependentBrowserFixture browser;
    @Autowired CustodyAuthorizedClientRepository clients;
    @Autowired PasswordEvidenceCustody passwords;
    @Autowired ContentFileStore store;
    @Autowired WorkProperties workFiles;
    @Autowired ContentStorageCoordinator coordinator;
    private final JsonMapper json = JsonMapper.builder().build();

    @Test
    void privateContentRoutesPreserveOwnershipAndDeliverExactRepresentations() throws Exception {
        browser.initializeEmptyStream();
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
        awaitDerivatives(6);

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
        assertThat(coordinator.snapshot().preview().completed()).isEqualTo(9);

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

        awaitDerivatives(14);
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

    private void awaitDerivatives(int expected) throws Exception {
        long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        while (System.nanoTime() < deadline) {
            if (store.derivatives().generated() == expected) return;
            assertThat(store.derivatives().failed()).isZero();
            Thread.sleep(10);
        }
        fail("Expected image variants from the three uploads: " + store.derivatives());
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
