package org.las.log.platform.entry;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.las.log.LasLogApplication;
import org.las.log.platform.deletion.IndependentLedgerFixture;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.sso.client.IndependentBrowserFixture;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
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
            IndependentBrowserFixture.Configuration.class
        },
        properties = {
            "laslog.sso.public-origin=https://storage-admin.invalid",
            "laslog.gateway.login.profile-base-uri=https://profile.invalid/"
        })
@TestPropertySource(locations = "classpath:/human-browser.properties")
@AutoConfigureMockMvc
@Testcontainers
class StorageAdministrationHttpIntegrationTest {
    static final String BASE = "/api/v1/admin/storage";

    @Container @ServiceConnection
    static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:18.4-alpine");

    @DynamicPropertySource
    static void fixture(DynamicPropertyRegistry properties) {
        IndependentLedgerFixture.configure(PG, properties);
    }

    @Autowired MockMvc mvc;
    @Autowired IndependentBrowserFixture browser;
    @Autowired EntryMapper entries;
    @Autowired JdbcClient jdbc;
    private final JsonMapper json = JsonMapper.builder().build();

    @Test
    void qualifiedCurrentAdminSeesOnlyCurrentResourceInventory() throws Exception {
        browser.initializeEmptyStream();
        var admin = login(true);
        var other = login(false);
        mvc.perform(get(BASE + "/summary")).andExpect(status().isUnauthorized());
        mvc.perform(get(BASE + "/summary").session(other.session()))
                .andExpect(status().isForbidden());
        mvc.perform(get(BASE + "/summary").session(admin.session()))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.data.ready").value(true))
                .andExpect(jsonPath("$.data.downloadLimit").value(32));
        var proof =
                mvc.perform(get("/api/auth/csrf").session(admin.session()))
                        .andExpect(status().isOk())
                        .andReturn();
        String csrf =
                json.readTree(proof.getResponse().getContentAsString()).get("token").stringValue();
        mvc.perform(
                        post("/api/v1/me/authorization/explain")
                                .session(admin.session())
                                .header("Origin", "https://storage-admin.invalid")
                                .header("X-CSRF-TOKEN", csrf)
                                .contentType("application/json")
                                .content(
                                        "{\"capability\":\"platform.storage.read\",\"resourceType\":\"PLATFORM\",\"resourceId\":null}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.decision").value("CANDIDATE"));

        UUID project = project("Named project"),
                empty = project("Zero files"),
                retired = project("Hidden scope");
        UUID work = work(project, admin, "Visible work"),
                hidden = work(retired, admin, "Hidden work");
        UUID volume =
                jdbc.sql("SELECT store_id FROM laslog.content_file_store")
                        .query(UUID.class)
                        .single();
        workFile(work, admin, volume, 5, "ACTIVE", "ignore-work-name.png");
        workFile(work, admin, volume, 101, "DELETING", "deleting.txt");
        workFile(hidden, admin, volume, 250, "ACTIVE", "secret-hidden.png");
        jdbc.sql("UPDATE laslog.projects SET deletion_executing=true WHERE project_id=:id")
                .param("id", retired)
                .update();
        var notice = announcement(project, admin, volume);
        UUID draft = UUID.randomUUID();
        jdbc.sql(
                        "INSERT INTO laslog.announcements(announcement_id,scope_kind,project_id,priority,created_at,updated_at) VALUES(:id,'PROJECT',:project,'NORMAL',now(),now())")
                .param("id", draft)
                .param("project", project)
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.announcement_drafts VALUES(:id,'hidden project draft','not for generic platform review',NULL,now())")
                .param("id", draft)
                .update();
        mvc.perform(get(BASE + "/resources/ANNOUNCEMENT/" + draft).session(admin.session()))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/announcements/" + draft + "/files").session(admin.session()))
                .andExpect(status().isNotFound());

        var result =
                mvc.perform(
                                get(BASE + "/resources")
                                        .session(admin.session())
                                        .param("projectId", project.toString())
                                        .param("limit", "1"))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.data.items[0].id").value(notice.toString()))
                        .andExpect(jsonPath("$.data.items[0].bytes").value("10"))
                        .andReturn();
        var token =
                json.readTree(result.getResponse().getContentAsString())
                        .path("data")
                        .path("nextCursor")
                        .stringValue();
        assertThat(token).isNotBlank();
        mvc.perform(
                        get(BASE + "/resources")
                                .session(admin.session())
                                .param("projectId", project.toString())
                                .param("limit", "1")
                                .param("cursor", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].id").value(work.toString()))
                .andExpect(jsonPath("$.data.items[0].bytes").value("5"));
        mvc.perform(
                        get(BASE + "/resources")
                                .session(admin.session())
                                .param("projectId", empty.toString())
                                .param("limit", "1")
                                .param("cursor", token))
                .andExpect(status().isBadRequest());
        mvc.perform(get(BASE + "/resources/PROJECT/" + project).session(admin.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.bytes").value("15"))
                .andExpect(jsonPath("$.data.imageBytes").value("15"));
        mvc.perform(get(BASE + "/resources/PROJECT/" + empty).session(admin.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.files").value("0"));
        mvc.perform(get(BASE + "/resources/WORK/" + hidden).session(admin.session()))
                .andExpect(status().isNotFound());
        mvc.perform(get(BASE + "/resources/PROJECT/" + retired).session(admin.session()))
                .andExpect(status().isNotFound());
        mvc.perform(get(BASE + "/resources/WORK/" + work).session(other.session()))
                .andExpect(status().isForbidden());
        mvc.perform(get(BASE + "/resources").session(admin.session()).param("q", "hidden"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items").isEmpty());
        var current =
                mvc.perform(
                                get(BASE + "/resources/ANNOUNCEMENT/" + notice)
                                        .session(admin.session()))
                        .andExpect(status().isOk())
                        .andReturn();
        assertThat(current.getResponse().getContentAsString())
                .doesNotContain("secret", "fileId", "sha256");
        jdbc.sql("UPDATE laslog.platform_administrators SET active=false WHERE principal_id=:id")
                .param("id", admin.principal())
                .update();
        mvc.perform(get(BASE + "/resources/WORK/" + work).session(admin.session()))
                .andExpect(status().isForbidden());
    }

    private UUID announcement(UUID project, Login admin, UUID volume) {
        UUID id = UUID.randomUUID(), current = UUID.randomUUID(), historic = UUID.randomUUID();
        jdbc.sql(
                        "INSERT INTO laslog.announcements(announcement_id,scope_kind,project_id,priority,created_at,updated_at) VALUES(:id,'PROJECT',:project,'NORMAL',now(),now())")
                .param("id", id)
                .param("project", project)
                .update();
        jdbc.sql(
                        """
                INSERT INTO laslog.announcement_revisions(revision_id,announcement_id,ordinal,title,body,published_at)
                VALUES(:now,:id,2,'Current notice','content',now()),(:old,:id,1,'Secret historic notice','secret',now())
                """)
                .param("id", id)
                .param("now", current)
                .param("old", historic)
                .update();
        jdbc.sql(
                        "UPDATE laslog.announcements SET state='PUBLISHED',ever_published=true,current_revision=:current WHERE announcement_id=:id")
                .param("id", id)
                .param("current", current)
                .update();
        for (UUID revision : new UUID[] {current, historic}) {
            UUID file = UUID.randomUUID();
            jdbc.sql(
                            "INSERT INTO laslog.content_files VALUES(:file,'ANNOUNCEMENT',:id,:volume,:size,repeat('a',64),'ACTIVE',now())")
                    .param("file", file)
                    .param("id", id)
                    .param("volume", volume)
                    .param("size", revision.equals(current) ? 10 : 500)
                    .update();
            jdbc.sql(
                            "INSERT INTO laslog.announcement_files VALUES(:file,:id,:actor,'secret-name.png','image/png')")
                    .param("file", file)
                    .param("id", id)
                    .param("actor", admin.principal())
                    .update();
            jdbc.sql("INSERT INTO laslog.announcement_revision_files VALUES(:id,:revision,:file)")
                    .param("id", id)
                    .param("revision", revision)
                    .param("file", file)
                    .update();
        }
        return id;
    }

    private UUID project(String name) {
        UUID id = UUID.randomUUID();
        jdbc.sql(
                        "INSERT INTO laslog.projects(project_id,name,created_at,updated_at) VALUES(:id,:name,now(),now())")
                .param("id", id)
                .param("name", name)
                .update();
        return id;
    }

    private UUID work(UUID project, Login actor, String title) {
        UUID id = UUID.randomUUID();
        jdbc.sql(
                        """
                INSERT INTO laslog.works(work_id,owner_type,project_id,created_by_principal_id,title,state,created_at,updated_at)
                VALUES(:id,'PROJECT',:project,:owner,:title,'DRAFT',now(),now())
                """)
                .param("id", id)
                .param("project", project)
                .param("owner", actor.principal())
                .param("title", title)
                .update();
        return id;
    }

    private void workFile(
            UUID work, Login actor, UUID volume, long size, String state, String name) {
        jdbc.sql(
                        """
                INSERT INTO laslog.work_files(file_id,work_id,uploader_principal_id,store_id,display_name,size,sha256,state,created_at,image_media_type,image_width,image_height)
                VALUES(gen_random_uuid(),:work,:owner,:volume,:name,:size,repeat('a',64),:state,now(),'image/png',500,500)
                """)
                .param("work", work)
                .param("owner", actor.principal())
                .param("volume", volume)
                .param("name", name)
                .param("size", size)
                .param("state", state)
                .update();
    }

    private record Login(UUID principal, MockHttpSession session) {}

    private Login login(boolean admin) throws Exception {
        var request = new MockHttpServletRequest();
        var subject = UUID.randomUUID();
        browser.login(
                request, new MockHttpServletResponse(), subject, "Storage administrator fixture");
        var principal = UUID.randomUUID();
        entries.ensurePrincipal(
                new EntryMapper.Principal(principal, "https://auth.example", subject, false));
        entries.insertProfile(principal, Instant.now(), true);
        org.las.log.test.PeopleFixtures.ready(jdbc, principal);
        if (admin) {
            jdbc.sql(
                            "INSERT INTO laslog.platform_administrators(principal_id,active,established_at) VALUES(:id,true,now())")
                    .param("id", principal)
                    .update();
            jdbc.sql("UPDATE laslog.platform_authority_gate SET initialized=true").update();
        }
        return new Login(principal, (MockHttpSession) request.getSession(false));
    }
}
