package org.las.log.platform.entry;

import static org.assertj.core.api.Assertions.*;

import jakarta.servlet.http.*;
import java.net.*;
import java.net.http.*;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.*;
import java.util.*;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.las.log.LasLogApplication;
import org.las.log.gateway.GatewayCredentials;
import org.las.log.gateway.infrastructure.GatewayMapper;
import org.las.log.identity.access.*;
import org.las.log.platform.deletion.IndependentLedgerFixture;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.time.TimeAuthority;
import org.las.sso.client.IndependentBrowserFixture;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.*;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.*;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.test.context.*;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.*;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.*;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Actual socket HTTP/PG/BFF custody. Synthetic identities only; no browser/static/real SSO claim.
 */
@SpringBootTest(
        classes = {
            LasLogApplication.class,
            ProjectProfileHttpIntegrationTest.Fixture.class,
            IndependentBrowserFixture.Configuration.class
        },
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestPropertySource(locations = "classpath:/human-browser.properties")
@Testcontainers
class ProjectProfileHttpIntegrationTest {
    static final String ISSUER = "https://auth.example", ORIGIN = "https://profile-http.invalid";
    static final String KEY = randomKey();

    @Container @ServiceConnection
    static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:18.4-alpine");

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry properties) {
        IndependentLedgerFixture.configure(PG, properties);
        properties.add("laslog.sso.public-origin", () -> ORIGIN);
        properties.add("laslog.gateway.login.profile-base-uri", () -> "https://profile.invalid/");
    }

    static String randomKey() {
        byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    @LocalServerPort int port;

    @TestConfiguration(proxyBeanMethods = false)
    @Import(Identities.class)
    static class Fixture {
        @Bean
        SsoAccessProperties profileQueryPolicy() {
            return new SsoAccessProperties(
                    true,
                    ISSUER,
                    URI.create(ISSUER),
                    "profile-http-fixture",
                    "fixture-secret",
                    Duration.ofSeconds(2));
        }

        @Bean
        SsoAccessObservationService profileAccess(
                JdbcSsoAccessObservationRepository repository, TimeAuthority time) {
            var state =
                    new SsoAccessState(
                            "human-browser",
                            SsoAccessState.Decision.ALLOWED,
                            SsoAccessState.Reason.ACTIVE,
                            1,
                            time.instant());
            return new SsoAccessObservationService(
                    subject -> state, repository, ISSUER, time, null);
        }

        @Bean
        @Order(-200)
        SecurityFilterChain profileIdentityChain(HttpSecurity http) throws Exception {
            return http.securityMatcher("/__fixture/profile-http/**")
                    .securityContext(
                            context ->
                                    context.securityContextRepository(
                                            new HttpSessionSecurityContextRepository()))
                    .csrf(csrf -> csrf.disable())
                    .authorizeHttpRequests(auth -> auth.anyRequest().permitAll())
                    .build();
        }
    }

    @RestController
    static final class Identities {
        final Map<String, UUID> principals =
                Map.of(
                        "owner",
                        UUID.randomUUID(),
                        "delegate",
                        UUID.randomUUID(),
                        "visitor",
                        UUID.randomUUID(),
                        "platform",
                        UUID.randomUUID(),
                        "wire",
                        UUID.randomUUID(),
                        "work-owner",
                        UUID.randomUUID(),
                        "activity-owner",
                        UUID.randomUUID());
        final Map<String, UUID> subjects =
                Map.of(
                        "owner",
                        UUID.randomUUID(),
                        "delegate",
                        UUID.randomUUID(),
                        "visitor",
                        UUID.randomUUID(),
                        "platform",
                        UUID.randomUUID(),
                        "wire",
                        UUID.randomUUID(),
                        "work-owner",
                        UUID.randomUUID(),
                        "activity-owner",
                        UUID.randomUUID());
        @Autowired EntryMapper entry;
        @Autowired JdbcClient jdbc;
        @Autowired PlatformTransactionManager transactions;
        @Autowired TimeAuthority time;
        @Autowired IndependentBrowserFixture browser;
        private boolean seeded;

        synchronized void seed() {
            if (seeded) return;
            new TransactionTemplate(transactions)
                    .executeWithoutResult(
                            status -> {
                                if (!entry.exclusiveGate())
                                    throw new IllegalStateException("Fixture gate absent");
                                Instant now = time.instant();
                                for (String actor : principals.keySet()) {
                                    UUID principal = principals.get(actor);
                                    entry.ensurePrincipal(
                                            new EntryMapper.Principal(
                                                    principal, ISSUER, subjects.get(actor), false));
                                    required(
                                            entry.insertProfile(
                                                    principal, now, !actor.equals("visitor")));
                                    org.las.log.test.PeopleFixtures.ready(jdbc, principal);
                                    if (actor.equals("platform"))
                                        required(
                                                jdbc.sql(
                                                                "INSERT INTO laslog.platform_administrators(principal_id,active,established_at) VALUES(:id,true,:at)")
                                                        .param("id", principal)
                                                        .param("at", now.atOffset(ZoneOffset.UTC))
                                                        .update());
                                }
                                required(
                                        jdbc.sql(
                                                        "UPDATE laslog.platform_authority_gate SET initialized=true WHERE singleton")
                                                .update());
                            });
            seeded = true;
        }

        static void required(int count) {
            if (count != 1) throw new IllegalStateException("Required identity fixture row absent");
        }

        @PostMapping("/__fixture/profile-http/login/{actor}")
        ResponseEntity<?> login(
                @PathVariable String actor,
                HttpServletRequest request,
                HttpServletResponse response)
                throws Exception {
            if (!"127.0.0.1".equals(request.getRemoteAddr())
                    || !Collections.list(request.getHeaders("X-Profile-Fixture"))
                            .equals(List.of(KEY))
                    || !ORIGIN.equals(request.getHeader("Origin"))
                    || !subjects.containsKey(actor)) return ResponseEntity.status(403).build();
            browser.login(request, response, subjects.get(actor), "Profile fixture " + actor);
            return ResponseEntity.ok()
                    .cacheControl(org.springframework.http.CacheControl.noStore())
                    .body(Map.of("current", true, "principalId", principals.get(actor)));
        }
    }

    @Autowired Identities identities;
    @Autowired JdbcClient jdbc;
    @Autowired GatewayCredentials gatewayCredentials;
    @Autowired GatewayMapper gateways;
    @Autowired TimeAuthority time;
    @Autowired org.las.log.platform.notification.PlatformNotificationService notifications;
    final JsonMapper json = JsonMapper.builder().build();

    record Login(HttpClient client, String cookie) {}

    record Reply(int status, JsonNode root, String etag) {
        JsonNode data() {
            return root.path("data");
        }
    }

    HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .timeout(Duration.ofSeconds(20))
                .header("X-Forwarded-Proto", "https")
                .header("X-Forwarded-Host", "profile-http.invalid")
                .header("X-Forwarded-Port", "443");
    }

    Login login(String actor) throws Exception {
        var client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build();
        var response =
                client.send(
                        request("/__fixture/profile-http/login/" + actor)
                                .header("Origin", ORIGIN)
                                .header("X-Profile-Fixture", KEY)
                                .POST(HttpRequest.BodyPublishers.noBody())
                                .build(),
                        HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(200);
        String cookie =
                response.headers().allValues("Set-Cookie").stream()
                        .filter(value -> value.startsWith("__Host-laslog_session="))
                        .map(value -> value.substring(0, value.indexOf(';')))
                        .findFirst()
                        .orElseThrow();
        assertThat(response.headers().allValues("Set-Cookie"))
                .anySatisfy(
                        value -> {
                            assertThat(value).contains("Secure", "HttpOnly", "SameSite=Lax");
                        });
        return new Login(client, cookie);
    }

    Reply get(Login login, String path) throws Exception {
        return send(login, "GET", path, null, null, null);
    }

    Reply send(
            Login login,
            String method,
            String path,
            Map<String, Object> body,
            String key,
            String match)
            throws Exception {
        var builder = request(path).header("Cookie", login.cookie());
        if (key != null) builder.header("Idempotency-Key", key);
        if (match != null) builder.header("If-Match", match);
        if (body == null) builder.GET();
        else {
            var proof = get(login, "/api/auth/csrf");
            assertThat(proof.status()).isEqualTo(200);
            assertThat(proof.root().path("headerName").stringValue()).isEqualTo("X-CSRF-TOKEN");
            builder.header("Origin", ORIGIN)
                    .header("X-CSRF-TOKEN", proof.root().path("token").stringValue())
                    .header("Content-Type", "application/json")
                    .method(
                            method,
                            HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
        }
        var response = login.client().send(builder.build(), HttpResponse.BodyHandlers.ofString());
        return new Reply(
                response.statusCode(),
                json.readTree(response.body()),
                response.headers().firstValue("ETag").orElse(null));
    }

    Reply raw(
            Login login,
            String method,
            String path,
            String content,
            String csrf,
            String origin,
            String match)
            throws Exception {
        var builder =
                request(path)
                        .header("Cookie", login.cookie())
                        .header("Content-Type", "application/json")
                        .header("Idempotency-Key", key());
        if (csrf != null) builder.header("X-CSRF-TOKEN", csrf);
        if (origin != null) builder.header("Origin", origin);
        if (match != null) builder.header("If-Match", match);
        var response =
                login.client()
                        .send(
                                builder.method(method, HttpRequest.BodyPublishers.ofString(content))
                                        .build(),
                                HttpResponse.BodyHandlers.ofString());
        return new Reply(
                response.statusCode(),
                json.readTree(response.body()),
                response.headers().firstValue("ETag").orElse(null));
    }

    JsonNode explain(Login actor, String capability, String resourceType, String resourceId)
            throws Exception {
        return ok(
                send(
                        actor,
                        "POST",
                        "/api/v1/me/authorization/explain",
                        body(
                                "capability",
                                capability,
                                "resourceType",
                                resourceType,
                                "resourceId",
                                resourceId),
                        null,
                        null));
    }

    Map<String, Object> body(Object... pairs) {
        var body = new LinkedHashMap<String, Object>();
        for (int index = 0; index < pairs.length; index += 2)
            body.put((String) pairs[index], pairs[index + 1]);
        return body;
    }

    String key() {
        return UUID.randomUUID().toString();
    }

    JsonNode ok(Reply reply) {
        assertThat(reply.status())
                .as("error: %s", reply.root().path("error").path("code"))
                .isEqualTo(200);
        return reply.data();
    }

    void fields(JsonNode node, String... fields) {
        var actual = new HashSet<String>();
        node.propertyNames().forEach(actual::add);
        assertThat(actual).containsExactlyInAnyOrder(fields);
    }

    @Test
    void actualSocketPostImageRequiresItsActiveExactAuthorizedPost() throws Exception {
        identities.seed();
        Login owner = login("owner"), reader = login("delegate"), visitor = login("visitor");
        var project =
                ok(send(
                                owner,
                                "POST",
                                "/api/v1/projects",
                                body(
                                        "name",
                                        "Post images",
                                        "summary",
                                        null,
                                        "projectType",
                                        "ENGINEERING",
                                        "businessStatus",
                                        "IN_PROGRESS",
                                        "confirmed",
                                        true),
                                key(),
                                null))
                        .path("projectId")
                        .stringValue();
        String base = "/api/v1/projects/" + project;
        String media = base + "/media/post";
        var reserved =
                send(owner, "POST", media + "/attempts", body("confirmed", true), null, null);
        assertThat(reserved.status()).isEqualTo(201);
        String post = reserved.data().path("postId").stringValue();
        String root = media + "/" + post;
        assertThat(get(reader, root + "/uploads?staged=true").status()).isEqualTo(404);
        String proof = get(owner, "/api/auth/csrf").root().path("token").stringValue();
        byte[] png =
                Base64.getDecoder()
                        .decode(
                                "iVBORw0KGgoAAAANSUhEUgAAACAAAAAgCAIAAAD8GO2jAAAAKklEQVR4nGMILZ9JU8QwasGoBaMWjFowasGoBaMWjFowasGoBaMWDBULADdulExMjBORAAAAAElFTkSuQmCC");
        var upload =
                owner.client()
                        .send(
                                request(
                                                root
                                                        + "/uploads?confirmed=true&size="
                                                        + png.length
                                                        + "&staged=true")
                                        .header("Cookie", owner.cookie())
                                        .header("Origin", ORIGIN)
                                        .header("X-CSRF-TOKEN", proof)
                                        .header("Idempotency-Key", key())
                                        .header("Content-Type", "application/octet-stream")
                                        .POST(HttpRequest.BodyPublishers.ofByteArray(png))
                                        .build(),
                                HttpResponse.BodyHandlers.ofString());
        assertThat(upload.statusCode()).isEqualTo(201);
        String image = json.readTree(upload.body()).path("data").path("imageId").stringValue();
        String content = root + "/" + image + "/content?disposition=inline";
        assertThat(get(reader, content).status()).isEqualTo(404);
        String literal = "**not bold** ![literal](https://example.invalid/image.png)";
        var body = body("body", literal, "imageIds", List.of(image), "stagedPostId", post);
        var published = send(owner, "POST", base + "/posts", body, key(), null);
        assertThat(published.status()).isEqualTo(201);
        assertThat(published.data().path("postId").stringValue()).isEqualTo(post);
        String postPath = base + "/posts/" + post;
        String versioned = versionedPost(postPath);
        var visible = ok(get(reader, versioned));
        assertThat(visible.path("body").stringValue()).isEqualTo(literal);
        assertThat(visible.path("imageIds").get(0).stringValue()).isEqualTo(image);
        assertThat(get(visitor, content).status()).isEqualTo(404);
        var read =
                reader.client()
                        .send(
                                request(content).header("Cookie", reader.cookie()).build(),
                                HttpResponse.BodyHandlers.ofByteArray());
        assertThat(read.statusCode()).isEqualTo(200);
        assertThat(read.body()).isEqualTo(png);
        assertThat(read.headers().firstValue("Cache-Control")).contains("no-store");
        var head =
                reader.client()
                        .send(
                                request(content)
                                        .header("Cookie", reader.cookie())
                                        .method("HEAD", HttpRequest.BodyPublishers.noBody())
                                        .build(),
                                HttpResponse.BodyHandlers.ofByteArray());
        assertThat(head.statusCode()).isEqualTo(200);
        assertThat(head.body()).isEmpty();
        var edit =
                send(
                        owner,
                        "PUT",
                        postPath,
                        body("body", literal, "imageIds", List.of()),
                        null,
                        ok(get(owner, versioned)).path("etag").stringValue());
        assertThat(edit.status()).isEqualTo(200);
        assertThat(get(reader, content).status()).isEqualTo(404);
    }

    @Test
    void versionedPostDetailValidatesBytesWithoutChangingWritePreconditions() throws Exception {
        identities.seed();
        Login owner = login("owner"), author = login("delegate"), visitor = login("visitor");
        String project =
                ok(send(
                                owner,
                                "POST",
                                "/api/v1/projects",
                                body(
                                        "name",
                                        "Post validators",
                                        "summary",
                                        null,
                                        "projectType",
                                        "ENGINEERING",
                                        "businessStatus",
                                        "IN_PROGRESS",
                                        "confirmed",
                                        true),
                                key(),
                                null))
                        .path("projectId")
                        .stringValue();
        fixedJoin(project, "delegate");
        String base = "/api/v1/projects/" + project;
        String posts = base + "/posts";
        var created = send(author, "POST", posts, body("body", "\u00a0"), key(), null);
        assertThat(created.status()).isEqualTo(201);
        String post = posts + "/" + created.data().path("postId").stringValue();
        String versioned = versionedPost(post);

        var first = conditionalPost(author, versioned, null);
        assertThat(first.statusCode()).isEqualTo(200);
        assertThat(first.headers().firstValue("Cache-Control")).contains("no-store");
        var root = json.readTree(first.body());
        assertThat(root.has("requestId")).isFalse();
        assertThat(root.path("data").path("body").stringValue()).isEqualTo("\u00a0");
        assertThat(root.path("data").path("canEdit").booleanValue()).isTrue();
        String token = root.path("data").path("etag").stringValue();
        String validator = first.headers().firstValue("ETag").orElseThrow();
        assertThat(validator).isNotEqualTo(token);
        assertThat(validator)
                .isEqualTo(
                        "\""
                                + HexFormat.of()
                                        .formatHex(
                                                MessageDigest.getInstance("SHA-256")
                                                        .digest(first.body()))
                                + "\"");

        var same = conditionalPost(author, versioned, null);
        assertThat(same.body()).isEqualTo(first.body());
        assertThat(same.headers().firstValue("ETag")).contains(validator);
        assertThat(same.headers().firstValue("X-Request-Id").orElseThrow())
                .isNotEqualTo(first.headers().firstValue("X-Request-Id").orElseThrow());
        var notModified = conditionalPost(author, versioned, validator);
        assertThat(notModified.statusCode()).isEqualTo(304);
        assertThat(notModified.body()).isEmpty();
        assertThat(conditionalPost(visitor, versioned, validator).statusCode()).isEqualTo(404);

        var legacy = conditionalPost(author, post, token);
        assertThat(legacy.statusCode()).isEqualTo(200);
        assertThat(legacy.headers().firstValue("ETag")).contains(token);
        assertThat(legacy.headers().firstValue("Cache-Control")).contains("no-store");
        var legacyBody = json.readTree(legacy.body());
        assertThat(legacyBody.path("data")).isEqualTo(root.path("data"));
        assertThat(legacyBody.path("requestId").stringValue())
                .isEqualTo(legacy.headers().firstValue("X-Request-Id").orElseThrow());
        assertThat(get(author, post + "?representation=unknown").status()).isEqualTo(400);
        assertThat(get(author, versioned + "&representation=versioned").status()).isEqualTo(400);

        assertThat(send(owner, "PUT", post + "/like", body("liked", true), null, null).status())
                .isEqualTo(200);
        var liked = conditionalPost(author, versioned, validator);
        assertThat(liked.statusCode()).isEqualTo(200);
        String likedValidator = liked.headers().firstValue("ETag").orElseThrow();
        assertThat(likedValidator).isNotEqualTo(validator);
        JsonNode likedData = json.readTree(liked.body()).path("data");
        assertThat(likedData.path("likes").path("count").stringValue()).isEqualTo("1");
        assertThat(likedData.path("etag").stringValue()).isEqualTo(token);
        assertThat(
                        send(author, "PUT", post, body("body", "Must not write"), null, validator)
                                .status())
                .isEqualTo(412);
        assertThat(
                        send(
                                        author,
                                        "PUT",
                                        post,
                                        body("body", "Must not write"),
                                        null,
                                        likedValidator)
                                .status())
                .isEqualTo(412);
        var list = ok(get(author, base + "/activity?filter=POST"));
        String listed = list.path("items").get(0).path("etag").stringValue();
        assertThat(listed).isEqualTo(token);

        Reply left;
        Reply right;
        try (var executor = Executors.newFixedThreadPool(2)) {
            var start = new CyclicBarrier(2);
            var a =
                    executor.submit(
                            () -> {
                                start.await(10, TimeUnit.SECONDS);
                                return send(author, "PUT", post, body("body", "Left"), null, token);
                            });
            var b =
                    executor.submit(
                            () -> {
                                start.await(10, TimeUnit.SECONDS);
                                return send(
                                        author, "PUT", post, body("body", "Right"), null, listed);
                            });
            left = a.get(30, TimeUnit.SECONDS);
            right = b.get(30, TimeUnit.SECONDS);
        }
        assertThat(List.of(left.status(), right.status())).containsExactlyInAnyOrder(200, 412);
        var beforeRevocation = get(author, versioned);
        assertThat(ok(beforeRevocation).path("body").stringValue())
                .isEqualTo(left.status() == 200 ? "Left" : "Right");
        String latest = beforeRevocation.data().path("etag").stringValue();
        fixedEndMembership(project, "delegate");
        var afterRevocation = conditionalPost(author, versioned, beforeRevocation.etag());
        assertThat(afterRevocation.statusCode()).isEqualTo(200);
        assertThat(afterRevocation.headers().firstValue("ETag").orElseThrow())
                .isNotEqualTo(beforeRevocation.etag());
        var readOnly = json.readTree(afterRevocation.body()).path("data");
        assertThat(readOnly.path("canEdit").booleanValue()).isFalse();
        assertThat(readOnly.path("etag").stringValue()).isEqualTo(latest);
        assertThat(
                        send(author, "PUT", post, body("body", "No longer allowed"), null, latest)
                                .status())
                .isEqualTo(404);
    }

    private static String versionedPost(String path) {
        return path + "?representation=versioned";
    }

    private HttpResponse<byte[]> conditionalPost(Login login, String path, String validator)
            throws Exception {
        var get = request(path).header("Cookie", login.cookie());
        if (validator != null) get.header("If-None-Match", validator);
        return login.client().send(get.build(), HttpResponse.BodyHandlers.ofByteArray());
    }

    @Test
    void projectActivityAndWorkLikesUseCurrentBrowserProofAndTheSamePublishedTarget()
            throws Exception {
        identities.seed();
        Login owner = login("activity-owner"),
                reader = login("delegate"),
                visitor = login("visitor");
        var created =
                ok(
                        send(
                                owner,
                                "POST",
                                "/api/v1/projects",
                                body(
                                        "name",
                                        "Shared timeline",
                                        "summary",
                                        null,
                                        "projectType",
                                        "ENGINEERING",
                                        "businessStatus",
                                        "IN_PROGRESS",
                                        "confirmed",
                                        true),
                                key(),
                                null));
        String project = created.path("projectId").stringValue();
        String base = "/api/v1/projects/" + project;
        assertThat(get(visitor, base + "/activity").status()).isEqualTo(404);
        assertThat(
                        send(
                                        reader,
                                        "POST",
                                        base + "/posts",
                                        body("body", "Not a project member"),
                                        key(),
                                        null)
                                .status())
                .isEqualTo(404);
        fixedJoin(project, "delegate");
        String postKey = key();
        var submitted =
                send(owner, "POST", base + "/posts", body("body", "First update"), postKey, null);
        assertThat(submitted.status()).isEqualTo(201);
        String post = base + "/posts/" + submitted.data().path("postId").stringValue();
        String versioned = versionedPost(post);
        assertThat(
                        send(
                                        owner,
                                        "POST",
                                        base + "/posts",
                                        body("body", "First update"),
                                        postKey,
                                        null)
                                .data())
                .isEqualTo(submitted.data());
        assertThat(ok(get(reader, versioned)).path("body").stringValue()).isEqualTo("First update");
        assertThat(send(reader, "PUT", post + "/like", body("liked", true), null, null).status())
                .isEqualTo(200);
        var old = ok(get(owner, versioned));
        String oldToken = old.path("etag").stringValue();
        assertThat(send(owner, "PUT", post, body("body", "Edited"), null, oldToken).status())
                .isEqualTo(200);
        assertThat(send(owner, "PUT", post, body("body", "Stale"), null, oldToken).status())
                .isEqualTo(412);
        var edited = ok(get(owner, versioned));
        assertThat(edited.path("occurredAt")).isEqualTo(old.path("occurredAt"));
        assertThat(edited.path("editedAt").isString()).isTrue();
        assertThat(edited.path("likes").path("count").stringValue()).isEqualTo("1");
        assertThat(
                        send(
                                        owner,
                                        "PUT",
                                        post + "/pin",
                                        body("pinned", true),
                                        null,
                                        edited.path("etag").stringValue())
                                .status())
                .isEqualTo(200);
        var pinned = ok(get(reader, base + "/activity?filter=POST"));
        assertThat(pinned.path("pinned").path("body").stringValue()).isEqualTo("Edited");
        assertThat(pinned.path("items").size()).isZero();

        var draft =
                send(
                        owner,
                        "POST",
                        "/api/v1/works",
                        body(
                                "ownerType",
                                "PROJECT",
                                "projectId",
                                project,
                                "title",
                                "Shared result",
                                "summary",
                                "Public card",
                                "body",
                                "Full work",
                                "confirmed",
                                true),
                        key(),
                        null);
        assertThat(draft.status()).isEqualTo(201);
        String workId = draft.data().path("workId").stringValue();
        String work = "/api/v1/works/" + workId;
        assertThat(send(reader, "PUT", work + "/like", body("liked", true), null, null).status())
                .isEqualTo(404);
        assertThat(ok(get(reader, base + "/activity?filter=WORK")).path("items").size()).isZero();
        var currentWork = get(owner, work);
        ok(
                send(
                        owner,
                        "PUT",
                        work + "/lifecycle",
                        body(
                                "version",
                                currentWork.data().path("version").stringValue(),
                                "action",
                                "PUBLISH",
                                "confirmed",
                                true),
                        key(),
                        currentWork.etag()));
        var noOrigin =
                raw(
                        reader,
                        "PUT",
                        work + "/like",
                        "{\"liked\":true}",
                        get(reader, "/api/auth/csrf").root().path("token").stringValue(),
                        "https://foreign.invalid",
                        null);
        assertThat(noOrigin.status()).isEqualTo(403);
        ok(send(reader, "PUT", work + "/like", body("liked", true), null, null));
        ok(send(reader, "PUT", work + "/like", body("liked", true), null, null));
        var card = ok(get(reader, base + "/activity?filter=WORK")).path("items").get(0);
        var detail = ok(get(reader, work));
        assertThat(card.path("id").stringValue()).isEqualTo(workId);
        assertThat(card.path("body").isNull()).isTrue();
        assertThat(card.path("likes")).isEqualTo(detail.path("likes"));
        assertThat(detail.path("likes").path("count").stringValue()).isEqualTo("1");
        assertThat(ok(get(owner, work + "/likes")).path("items").size()).isEqualTo(1);
        var workCard =
                ok(get(reader, "/api/v1/works?ownerType=PROJECT&ownerId=" + project))
                        .path("items")
                        .get(0);
        assertThat(workCard.path("likes")).isEqualTo(detail.path("likes"));

        var progress = get(owner, base + "/progress");
        String stageId = ok(progress).path("primaryStageId").stringValue();
        String stage = base + "/progress/stages/" + stageId;
        ok(send(owner, "POST", stage + "/mark", body("confirmed", true), key(), progress.etag()));
        var events = ok(get(reader, base + "/activity?filter=EVENT")).path("items");
        assertThat(events.get(0).path("event").stringValue()).isEqualTo("STAGE_COMPLETED");

        notifications.deliverBatch(100);
        String pinNotice = notificationContext(reader, "PROJECT_POST_PINNED", "PROJECT", project);
        String stageNotice =
                notificationContext(reader, "PROJECT_PROGRESS_STAGE_MARKED", "PROJECT", project);
        String workNotice =
                notificationContext(reader, "PROJECT_WORK_FIRST_PUBLISHED", "WORK", workId);

        String currentToken = ok(get(owner, versioned)).path("etag").stringValue();
        ok(send(owner, "DELETE", post, body("confirmed", true), null, currentToken));
        ok(
                send(
                        owner,
                        "POST",
                        stage + "/delete",
                        body("confirmed", true),
                        key(),
                        get(owner, base + "/progress").etag()));
        currentWork = get(owner, work);
        ok(
                send(
                        owner,
                        "PUT",
                        work + "/lifecycle",
                        body(
                                "version",
                                ok(currentWork).path("version").stringValue(),
                                "action",
                                "UNPUBLISH",
                                "confirmed",
                                true),
                        key(),
                        currentWork.etag()));
        assertThat(get(reader, versioned).status()).isEqualTo(404);
        assertThat(get(reader, work).status()).isEqualTo(404);
        for (String notice : List.of(pinNotice, stageNotice, workNotice)) {
            var context = ok(get(reader, notice));
            assertThat(context.path("state").stringValue()).isEqualTo("NOT_ACCESSIBLE");
            assertThat(context.path("destination").isNull()).isTrue();
            assertThat(context.path("label").isNull()).isTrue();
        }
    }

    private String notificationContext(
            Login recipient, String kind, String targetKind, String target) throws Exception {
        String inbox = "/api/v1/me/notifications";
        for (var row : ok(get(recipient, inbox))) {
            if (!kind.equals(row.path("kind").stringValue())) continue;
            String path = inbox + "/" + row.path("id").stringValue() + "/context";
            var context = ok(get(recipient, path));
            var destination = context.path("destination");
            if (!target.equals(destination.path("id").stringValue())) continue;
            assertThat(context.path("state").stringValue()).isEqualTo("AVAILABLE");
            assertThat(destination.path("kind").stringValue()).isEqualTo(targetKind);
            return path;
        }
        throw new AssertionError("No delivered " + kind + " context for " + target);
    }

    void receipt(JsonNode node, String action, String project) {
        fields(
                node,
                "operationId",
                "projectId",
                "action",
                "targetId",
                "outcome",
                "acceptedAt",
                "repeated",
                "notificationStatus");
        assertThat(node.path("action").stringValue()).isEqualTo(action);
        assertThat(node.path("projectId").stringValue()).isEqualTo(project);
        assertThat(node.path("targetId").stringValue()).isEqualTo(project);
        assertThat(node.path("outcome").stringValue()).isEqualTo("SUCCEEDED");
        assertThat(node.path("notificationStatus").stringValue()).isEqualTo("INTENT_RECORDED");
    }

    Map<String, Object> guarded(Login actor, String base) throws Exception {
        var governance = ok(get(actor, base + "/governance"));
        return body(
                "managementVersion",
                governance.path("managementVersion").stringValue(),
                "ownerSetVersion",
                governance.path("ownerSetVersion").stringValue(),
                "confirmed",
                true);
    }

    Map<String, Object> profile(Login actor, String base, String name, String summary)
            throws Exception {
        var command = guarded(actor, base);
        command.put("name", name);
        command.put("summary", summary);
        return command;
    }

    void current(Login actor, String base, String name, String summary) throws Exception {
        var result = get(actor, base);
        var data = ok(result);
        fields(data, "projectId", "name", "summary", "revision", "projectType", "businessStatus");
        assertThat(data.path("name").stringValue()).isEqualTo(name);
        if (summary == null) assertThat(data.path("summary").isNull()).isTrue();
        else assertThat(data.path("summary").stringValue()).isEqualTo(summary);
        assertThat(result.etag()).isEqualTo("\"v" + data.path("revision").stringValue() + "\"");
        assertThat(result.root().has("requestId")).isFalse();
    }

    @Test
    void gatewayLongPollCompletesOnTheFullRuntimeWithContentFilters() throws Exception {
        var id = UUID.randomUUID();
        var secret = gatewayCredentials.issue(id);
        var now = time.instant();
        gateways.insert(
                new GatewayMapper.Row(
                        id,
                        "Full runtime poll fixture",
                        "ACTIVE",
                        0,
                        1,
                        secret.keyId(),
                        secret.digest(),
                        now,
                        now,
                        null));
        var path = "/api/v1/gateway/execution-commands?waitMillis=500&limit=1";
        try (var client = HttpClient.newHttpClient()) {
            var response =
                    client.send(
                            request(path)
                                    .header("Authorization", "Bearer " + secret.token())
                                    .GET()
                                    .build(),
                            HttpResponse.BodyHandlers.ofString());
            assertThat(response.statusCode()).isEqualTo(200);
            assertThat(response.headers().firstValue("Cache-Control")).hasValue("no-store");
            assertThat(json.readTree(response.body()).path("data").path("commands").toString())
                    .isEqualTo("[]");
            var anonymous =
                    client.send(
                            request(path).GET().build(), HttpResponse.BodyHandlers.discarding());
            assertThat(anonymous.statusCode()).isEqualTo(401);
        }
    }

    @Test
    void actualSocketCreateProfileDelegationAndPlatformHistoryUseCurrentAuthorityAndOriginalKeys()
            throws Exception {
        identities.seed();
        var owner = login("owner");
        var delegate = login("delegate");
        var visitor = login("visitor");
        var platform = login("platform");
        assertThat(
                        ok(get(owner, "/api/v1/projects?relationship=MINE&limit=100"))
                                .path("items")
                                .size())
                .isZero();
        var forbidden =
                send(
                        visitor,
                        "POST",
                        "/api/v1/projects",
                        body("name", "Visitor cannot create", "summary", null, "confirmed", true),
                        key(),
                        null);
        assertThat(forbidden.status()).isEqualTo(403);
        assertThat(forbidden.root().path("error").path("code").stringValue())
                .isEqualTo("ACCESS_DENIED");
        String name = "星河🙂 <script> \"引号\"", summary = "第一行🙂\n<script>not executable</script>";
        var create =
                body(
                        "name",
                        "　" + name + "　",
                        "summary",
                        "　第一行🙂\r\n<script>not executable</script>　",
                        "confirmed",
                        true);
        String originalKey = key();
        // Discard the actual successful entity; recover only through the public original-key
        // receipt route.
        assertThat(send(owner, "POST", "/api/v1/projects", create, originalKey, null).status())
                .isEqualTo(200);
        var recovered =
                ok(
                        send(
                                owner,
                                "GET",
                                "/api/v1/me/project-operations/by-key",
                                null,
                                originalKey,
                                null));
        String project = recovered.path("projectId").stringValue(),
                base = "/api/v1/projects/" + project;
        receipt(recovered, "PROJECT_CREATED", project);
        assertThat(recovered.path("repeated").booleanValue()).isTrue();
        var replay = ok(send(owner, "POST", "/api/v1/projects", create, originalKey, null));
        assertThat(replay.path("operationId").stringValue())
                .isEqualTo(recovered.path("operationId").stringValue());
        var conflict = body("name", "Changed same-key command", "summary", null, "confirmed", true);
        assertThat(send(owner, "POST", "/api/v1/projects", conflict, originalKey, null).status())
                .isEqualTo(409);
        current(owner, base, name, summary);
        assertThat(get(visitor, base).status()).isEqualTo(404);
        var members = ok(get(owner, base + "/members?limit=100"));
        assertThat(members.path("items").size()).isEqualTo(1);
        assertThat(members.path("items").get(0).path("principalId").stringValue())
                .isEqualTo(identities.principals.get("owner").toString());
        var owners = ok(get(owner, base + "/owners?limit=100"));
        assertThat(owners.path("items").size()).isEqualTo(1);
        assertThat(owners.path("items").get(0).path("source").stringValue())
                .isEqualTo("INITIAL_OWNER");
        assertThat(
                        ok(get(owner, base + "/administrator-assignments?limit=100"))
                                .path("items")
                                .size())
                .isZero();
        var listed = ok(get(owner, "/api/v1/projects?relationship=MINE&limit=100")).path("items");
        assertThat(listed.size()).isEqualTo(1);
        assertThat(listed.get(0).path("name").stringValue()).isEqualTo(name);
        assertThat(listed.get(0).path("summary").stringValue()).isEqualTo(summary);
        var checked = get(owner, base);
        var edit = profile(owner, base, "🙂".repeat(64), "界".repeat(500));
        assertThat(send(owner, "PUT", base + "/profile", edit, key(), null).status())
                .isEqualTo(428);
        assertThat(send(owner, "PUT", base + "/profile", edit, key(), "\"v999999\"").status())
                .isEqualTo(412);
        String editKey = key();
        receipt(
                ok(send(owner, "PUT", base + "/profile", edit, editKey, checked.etag())),
                "PROJECT_PROFILE_CHANGED",
                project);
        current(owner, base, "🙂".repeat(64), "界".repeat(500));
        // Exact replay precedes newer project/version checks and never runs a second write.
        assertThat(
                        ok(send(owner, "PUT", base + "/profile", edit, editKey, checked.etag()))
                                .path("repeated")
                                .booleanValue())
                .isTrue();
        assertThat(send(owner, "PUT", base + "/profile", edit, key(), checked.etag()).status())
                .isEqualTo(412);
        var tooLong = profile(owner, base, "🙂".repeat(65), null);
        assertThat(
                        send(
                                        owner,
                                        "PUT",
                                        base + "/profile",
                                        tooLong,
                                        key(),
                                        get(owner, base).etag())
                                .status())
                .isEqualTo(400);
        var summaryLong = profile(owner, base, "Summary overflow", "界".repeat(501));
        assertThat(
                        send(
                                        owner,
                                        "PUT",
                                        base + "/profile",
                                        summaryLong,
                                        key(),
                                        get(owner, base).etag())
                                .status())
                .isEqualTo(400);
        var clear = profile(owner, base, "Optional summary cleared", "　\r\n　");
        assertThat(
                        send(owner, "PUT", base + "/profile", clear, key(), get(owner, base).etag())
                                .status())
                .isEqualTo(200);
        current(owner, base, "Optional summary cleared", null);
        var unexpected =
                body(
                        "name",
                        "Not approved",
                        "summary",
                        null,
                        "confirmed",
                        true,
                        "url",
                        "https://invalid.example");
        assertThat(send(owner, "POST", "/api/v1/projects", unexpected, key(), null).status())
                .isEqualTo(400);
        var invitationGuard = guarded(owner, base);
        var invitation =
                body(
                        "expectedManagementVersion",
                        invitationGuard.get("managementVersion"),
                        "expectedOwnerSetVersion",
                        invitationGuard.get("ownerSetVersion"),
                        "principalId",
                        identities.principals.get("delegate").toString(),
                        "confirmed",
                        true);
        String invited =
                ok(send(
                                owner,
                                "POST",
                                base + "/member-invitations",
                                invitation,
                                key(),
                                get(owner, base + "/governance").etag()))
                        .path("targetId")
                        .stringValue();
        var inspected = ok(get(delegate, "/api/v1/me/project-invitations/" + invited));
        assertThat(
                        send(
                                        delegate,
                                        "POST",
                                        "/api/v1/me/project-invitations/" + invited + "/response",
                                        body(
                                                "response",
                                                "ACCEPT",
                                                "expectedInvitationVersion",
                                                inspected.path("revision").stringValue(),
                                                "confirmed",
                                                true),
                                        key(),
                                        null)
                                .status())
                .isEqualTo(200);
        assertThat(ok(get(delegate, base + "/authority")).path("profileUpdate").booleanValue())
                .isFalse();
        assertThat(
                        send(
                                        delegate,
                                        "PUT",
                                        base + "/profile",
                                        profile(owner, base, "Ordinary member denied", null),
                                        key(),
                                        get(owner, base).etag())
                                .status())
                .isEqualTo(404);
        var appointment = guarded(owner, base);
        appointment.put("principalId", identities.principals.get("delegate").toString());
        appointment.put("expiresAt", null);
        String assignment =
                ok(send(
                                owner,
                                "POST",
                                base + "/administrator-assignments",
                                appointment,
                                key(),
                                get(owner, base + "/governance").etag()))
                        .path("targetId")
                        .stringValue();
        assertThat(ok(get(delegate, base + "/authority")).path("profileUpdate").booleanValue())
                .isTrue();
        var delegatedExplanation = explain(delegate, "project.profile.update", "PROJECT", project);
        assertThat(delegatedExplanation.path("decision").stringValue()).isEqualTo("CANDIDATE");
        assertThat(delegatedExplanation.path("evaluatedPath").stringValue())
                .isEqualTo("PROJECT_ADMIN");
        assertThat(delegatedExplanation.path("sources").size()).isEqualTo(1);
        assertThat(delegatedExplanation.path("sources").get(0).stringValue())
                .isEqualTo("SCOPED_ASSIGNMENT");
        assertThat(
                        explain(
                                        delegate,
                                        "project.profile.update",
                                        "PROJECT",
                                        UUID.randomUUID().toString())
                                .path("decision")
                                .stringValue())
                .isEqualTo("DENIED");
        var delegatedEdit =
                profile(owner, base, "Delegated 中文🙂 <script>", "Literal <b>not markup</b>");
        receipt(
                ok(
                        send(
                                delegate,
                                "PUT",
                                base + "/profile",
                                delegatedEdit,
                                key(),
                                get(delegate, base).etag())),
                "PROJECT_PROFILE_CHANGED",
                project);
        current(delegate, base, "Delegated 中文🙂 <script>", "Literal <b>not markup</b>");
        String historyPath =
                base + "/history?resourceType=PROFILE&resourceId=" + project + "&limit=100";
        var history = ok(get(delegate, historyPath));
        boolean delegatedEvent = false;
        for (var event : history.path("items"))
            if (event.path("actor")
                    .path("principalId")
                    .stringValue()
                    .equals(identities.principals.get("delegate").toString())) {
                delegatedEvent = true;
                assertThat(event.path("action").stringValue()).isEqualTo("PROJECT_PROFILE_CHANGED");
            }
        assertThat(delegatedEvent).isTrue();
        assertThat(json.writeValueAsString(history))
                .doesNotContain("Delegated 中文🙂 <script>", "Literal <b>not markup</b>");
        var daily = ok(get(delegate, base + "/audit"));
        assertThat(daily.toString())
                .contains("PROJECT_PROFILE_CHANGED")
                .doesNotContain("PROJECT_ADMINISTRATOR_APPOINTED");
        var assigned = get(owner, base + "/administrator-assignments/" + assignment);
        assertThat(
                        send(
                                        owner,
                                        "DELETE",
                                        base + "/administrator-assignments/" + assignment,
                                        guarded(owner, base),
                                        key(),
                                        assigned.etag())
                                .status())
                .isEqualTo(200);
        assertThat(ok(get(delegate, base + "/authority")).path("profileUpdate").booleanValue())
                .isFalse();
        assertThat(get(delegate, historyPath).status()).isEqualTo(404);
        assertThat(
                        send(
                                        delegate,
                                        "PUT",
                                        base + "/profile",
                                        profile(owner, base, "Lost delegation denied", null),
                                        key(),
                                        get(owner, base).etag())
                                .status())
                .isEqualTo(404);
        var platformAuthority = ok(get(platform, base + "/authority"));
        assertThat(platformAuthority.path("owner").booleanValue()).isFalse();
        assertThat(platformAuthority.path("profileUpdate").booleanValue()).isFalse();
        assertThat(platformAuthority.path("platformReview").booleanValue()).isTrue();
        assertThat(
                        send(
                                        platform,
                                        "PUT",
                                        base + "/profile",
                                        profile(platform, base, "No routine platform bypass", null),
                                        key(),
                                        get(platform, base).etag())
                                .status())
                .isEqualTo(404);
        var intervention = profile(platform, base, "平台明确修订🙂 <script>", "Plain \"quoted\" summary");
        intervention.put("context", "OWNER_REQUEST");
        intervention.put("reason", "Reviewed explicit owner request for profile correction");
        String interventionPath = "/api/v1/platform/projects/" + project + "/interventions/profile",
                interventionKey = key();
        String interventionMatch = get(platform, base).etag();
        receipt(
                ok(
                        send(
                                platform,
                                "PUT",
                                interventionPath,
                                intervention,
                                interventionKey,
                                interventionMatch)),
                "PROJECT_PROFILE_CHANGED",
                project);
        assertThat(
                        ok(send(
                                        platform,
                                        "PUT",
                                        interventionPath,
                                        intervention,
                                        interventionKey,
                                        interventionMatch))
                                .path("repeated")
                                .booleanValue())
                .isTrue();
        current(owner, base, "平台明确修订🙂 <script>", "Plain \"quoted\" summary");
        var audit = ok(get(owner, base + "/audit?limit=100"));
        boolean platformEvent = false;
        for (var event : audit.path("items"))
            if (event.path("actor")
                            .path("principalId")
                            .stringValue()
                            .equals(identities.principals.get("platform").toString())
                    && event.path("action").stringValue().equals("PROJECT_PROFILE_CHANGED")) {
                platformEvent = true;
                assertThat(event.path("targetId").stringValue()).isEqualTo(project);
            }
        assertThat(platformEvent).isTrue();
        assertThat(json.writeValueAsString(audit))
                .doesNotContain("平台明确修订🙂 <script>", "Plain \\\"quoted\\\" summary");
        assertThat(ok(get(owner, base + "/owners?limit=100"))).isEqualTo(owners);
        String restrictionPath =
                "/api/v1/platform/principals/"
                        + identities.principals.get("owner")
                        + "/project-creation-restriction";
        var restriction = get(platform, restrictionPath);
        assertThat(
                        send(
                                        platform,
                                        "PUT",
                                        restrictionPath,
                                        body(
                                                "revision",
                                                ok(restriction).path("revision").stringValue(),
                                                "confirmed",
                                                true,
                                                "imposed",
                                                true,
                                                "until",
                                                null,
                                                "reason",
                                                "Reviewed creation restriction"),
                                        key(),
                                        restriction.etag())
                                .status())
                .isEqualTo(200);
        var restricted =
                send(
                        owner,
                        "POST",
                        "/api/v1/projects",
                        body("name", "Restricted create", "summary", null, "confirmed", true),
                        key(),
                        null);
        assertThat(restricted.status()).isEqualTo(409);
        assertThat(restricted.root().path("error").path("code").stringValue())
                .isEqualTo("PROJECT_CREATION_SUSPENDED");
        assertThat(
                        explain(owner, "project.create", "PLATFORM", null)
                                .path("decision")
                                .stringValue())
                .isEqualTo("DENIED");
        current(owner, base, "平台明确修订🙂 <script>", "Plain \"quoted\" summary");
    }

    @Test
    void newPersonalAndProjectWorksGiveTheirCreatorOneCreditWithoutAnInvitation() throws Exception {
        identities.seed();
        var owner = login("work-owner");
        var creator = login("delegate");
        String project = fixedProject(owner);
        fixedJoin(project, "delegate");
        String creatorId = identities.principals.get("delegate").toString();
        for (String scope : List.of("PERSONAL", "PROJECT")) {
            var payload =
                    body(
                            "ownerType",
                            scope,
                            "projectId",
                            scope.equals("PROJECT") ? project : null,
                            "title",
                            "New " + scope,
                            "summary",
                            null,
                            "body",
                            null,
                            "confirmed",
                            true);
            String key = key();
            var created = send(creator, "POST", "/api/v1/works", payload, key, null);
            assertThat(created.status()).isEqualTo(201);
            String id = created.data().path("workId").stringValue();
            var replay = send(creator, "POST", "/api/v1/works", payload, key, null);
            assertThat(replay.status()).isEqualTo(201);
            assertThat(replay.data().path("workId").stringValue()).isEqualTo(id);
            assertThat(replay.data().path("repeated").booleanValue()).isTrue();

            String work = "/api/v1/works/" + id;
            var current = ok(get(creator, work + "/attributions")).path("items");
            assertThat(current.size()).isEqualTo(1);
            var credit = current.get(0).path("attribution");
            assertThat(credit.path("principalId").stringValue()).isEqualTo(creatorId);
            assertThat(credit.path("type").stringValue()).isEqualTo("AUTHOR");
            assertThat(credit.path("position").stringValue()).isEqualTo("0");
            var own = ok(get(creator, "/api/v1/me/work-attributions?workId=" + id)).path("items");
            assertThat(own.size()).isEqualTo(1);
            assertThat(own.get(0).path("acceptedAt").stringValue())
                    .isEqualTo(credit.path("acceptedAt").stringValue());
            assertThat(
                            ok(get(creator, work + "/attribution-requests"))
                                    .path("pendingCount")
                                    .longValue())
                    .isZero();

            String relation = work + "/attributions/" + credit.path("attributionId").stringValue();
            var guard = get(creator, relation);
            assertThat(
                            send(
                                            creator,
                                            "DELETE",
                                            relation,
                                            body(
                                                    "attributionVersion",
                                                    credit.path("revision").stringValue(),
                                                    "confirmed",
                                                    true),
                                            key(),
                                            guard.etag())
                                    .status())
                    .isEqualTo(200);
            assertThat(ok(get(creator, work + "/attributions")).path("items").size()).isZero();
            assertThat(ok(get(creator, work + "/authority")).path("publish").booleanValue())
                    .isTrue();
        }
    }

    @Test
    void oneInvitationWinsAcrossRolesAndOutsideCreditDoesNotOpenAProject() throws Exception {
        identities.seed();
        var owner = login("work-owner");
        var creator = login("delegate");
        var outside = login("visitor");
        String project = fixedProject(owner);
        fixedJoin(project, "delegate");
        String work = fixedWork(creator, project);
        String person = identities.principals.get("visitor").toString();
        var firstCandidate =
                ok(get(creator, work + "/attribution-targets?limit=1")).path("items").get(0);
        assertThat(firstCandidate.path("principalId").stringValue())
                .isEqualTo(identities.principals.get("work-owner").toString());
        assertThat(firstCandidate.path("projectMember").booleanValue()).isTrue();
        String exactCandidate = work + "/attribution-targets?principalId=" + person;
        assertThat(ok(get(creator, exactCandidate)).path("items").size()).isEqualTo(1);
        assertThat(get(outside, exactCandidate).status()).isEqualTo(404);

        var guard = get(creator, work);
        String version = ok(guard).path("version").stringValue();
        String endpoint = work + "/attribution-requests";
        var author =
                body(
                        "version",
                        version,
                        "principalId",
                        person,
                        "type",
                        "AUTHOR",
                        "confirmed",
                        true);
        var contributor =
                body(
                        "version",
                        version,
                        "principalId",
                        person,
                        "type",
                        "CONTRIBUTOR",
                        "confirmed",
                        true);
        Reply left, right;
        try (var executor = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var start = new java.util.concurrent.CyclicBarrier(2);
            var a =
                    executor.submit(
                            () -> {
                                start.await(10, java.util.concurrent.TimeUnit.SECONDS);
                                return send(creator, "POST", endpoint, author, key(), guard.etag());
                            });
            var b =
                    executor.submit(
                            () -> {
                                start.await(10, java.util.concurrent.TimeUnit.SECONDS);
                                return send(
                                        owner, "POST", endpoint, contributor, key(), guard.etag());
                            });
            left = a.get(30, java.util.concurrent.TimeUnit.SECONDS);
            right = b.get(30, java.util.concurrent.TimeUnit.SECONDS);
        }
        assertThat(List.of(left.status(), right.status())).containsExactlyInAnyOrder(201, 409);
        boolean authorWon = left.status() == 201;
        var created = authorWon ? left : right;
        var again =
                send(
                        creator,
                        "POST",
                        endpoint,
                        authorWon ? author : contributor,
                        key(),
                        guard.etag());
        assertThat(again.status()).isEqualTo(201);
        assertThat(again.data().path("targetId").stringValue())
                .isEqualTo(created.data().path("targetId").stringValue());
        assertThat(ok(get(creator, endpoint + "?limit=1")).path("pendingCount").longValue())
                .isEqualTo(1);
        assertThat(ok(get(creator, exactCandidate)).path("items").size()).isZero();
        assertThat(
                        send(
                                        creator,
                                        "PUT",
                                        work + "/lifecycle",
                                        body(
                                                "version",
                                                version,
                                                "action",
                                                "PUBLISH",
                                                "confirmed",
                                                true),
                                        key(),
                                        guard.etag())
                                .status())
                .isEqualTo(200);
        assertThat(get(outside, work).status()).isEqualTo(404);

        String invitation = endpoint + "/" + created.data().path("targetId").stringValue();
        var request = get(outside, invitation);
        assertThat(ok(request).path("authorEditDisclosed").booleanValue()).isFalse();
        assertThat(
                        send(
                                        outside,
                                        "POST",
                                        invitation + "/response",
                                        body(
                                                "requestVersion",
                                                ok(request).path("revision").stringValue(),
                                                "decision",
                                                "ACCEPT",
                                                "confirmed",
                                                true),
                                        key(),
                                        request.etag())
                                .status())
                .isEqualTo(200);
        assertThat(get(outside, work).status()).isEqualTo(404);
        var credit = ok(get(outside, "/api/v1/me/work-attributions")).path("items").get(0);
        assertThat(credit.path("type").stringValue())
                .isEqualTo(authorWon ? "AUTHOR" : "CONTRIBUTOR");
        assertThat(credit.has("title")).isFalse();
        assertThat(credit.has("body")).isFalse();
        assertThat(ok(get(creator, endpoint)).path("pendingCount").longValue()).isZero();
        String opposite = authorWon ? "CONTRIBUTOR" : "AUTHOR";
        var published = get(creator, work);
        var oppositeInvite =
                body(
                        "version",
                        ok(published).path("version").stringValue(),
                        "principalId",
                        person,
                        "type",
                        opposite,
                        "confirmed",
                        true);
        assertThat(
                        send(creator, "POST", endpoint, oppositeInvite, key(), published.etag())
                                .status())
                .isEqualTo(409);
        String relation = work + "/attributions/" + credit.path("attributionId").stringValue();
        var creditGuard = get(outside, relation);
        assertThat(
                        send(
                                        outside,
                                        "DELETE",
                                        relation,
                                        body(
                                                "attributionVersion",
                                                ok(creditGuard).path("revision").stringValue(),
                                                "confirmed",
                                                true),
                                        key(),
                                        creditGuard.etag())
                                .status())
                .isEqualTo(200);
        assertThat(get(outside, work).status()).isEqualTo(404);
        assertThat(ok(get(creator, exactCandidate)).path("items").size()).isEqualTo(1);
        String replacement = fixedInvite(creator, work, "visitor", opposite, null);
        jdbc.sql(
                        """
                UPDATE laslog.work_attribution_requests
                SET created_at=now()-interval '31 days',
                    expires_at=now()-interval '31 days'+interval '2592000 seconds'
                WHERE request_id=:id
                """)
                .param(
                        "id",
                        UUID.fromString(replacement.substring(replacement.lastIndexOf('/') + 1)))
                .update();
        assertThat(ok(get(creator, exactCandidate)).path("items").size()).isEqualTo(1);
        assertThat(
                        fixedInvite(
                                creator,
                                work,
                                "visitor",
                                authorWon ? "AUTHOR" : "CONTRIBUTOR",
                                null))
                .isNotEqualTo(replacement);
        assertThat(ok(get(outside, replacement)).path("state").stringValue()).isEqualTo("EXPIRED");
    }

    @Test
    void withdrawingCoeditCreditKeepsIndependentPublishedReadWithoutRestoringWriteOnReplay()
            throws Exception {
        identities.seed();
        var owner = login("work-owner");
        var author = login("wire");
        String project = fixedProject(owner);
        fixedJoin(project, "wire");
        String work = fixedWork(owner, project);
        String request = fixedInvite(owner, work, "wire", "AUTHOR", null);
        var invitation = get(author, request);
        var consent =
                body(
                        "requestVersion",
                        ok(invitation).path("revision").stringValue(),
                        "decision",
                        "ACCEPT",
                        "authorEditConfirmed",
                        true,
                        "confirmed",
                        true);
        String originalKey = key();
        assertThat(
                        send(
                                        author,
                                        "POST",
                                        request + "/response",
                                        consent,
                                        originalKey,
                                        invitation.etag())
                                .status())
                .isEqualTo(200);
        var draft = get(owner, work);
        assertThat(
                        send(
                                        owner,
                                        "PUT",
                                        work + "/lifecycle",
                                        body(
                                                "version",
                                                ok(draft).path("version").stringValue(),
                                                "action",
                                                "PUBLISH",
                                                "confirmed",
                                                true),
                                        key(),
                                        draft.etag())
                                .status())
                .isEqualTo(200);
        assertThat(ok(get(author, work + "/authority")).path("edit").booleanValue()).isTrue();

        String id = work.substring(work.lastIndexOf('/') + 1);
        var own = ok(get(author, "/api/v1/me/work-attributions?workId=" + id)).path("items").get(0);
        String relation = work + "/attributions/" + own.path("attributionId").stringValue();
        var credit = get(author, relation);
        assertThat(
                        send(
                                        author,
                                        "DELETE",
                                        relation,
                                        body(
                                                "attributionVersion",
                                                ok(credit).path("revision").stringValue(),
                                                "confirmed",
                                                true),
                                        key(),
                                        credit.etag())
                                .status())
                .isEqualTo(200);

        assertThat(
                        ok(send(
                                        author,
                                        "POST",
                                        request + "/response",
                                        consent,
                                        originalKey,
                                        invitation.etag()))
                                .path("repeated")
                                .booleanValue())
                .isTrue();
        var readable = get(author, work);
        assertThat(ok(readable).path("state").stringValue()).isEqualTo("PUBLISHED");
        assertThat(ok(get(author, work + "/authority")).path("edit").booleanValue()).isFalse();
        assertThat(
                        send(
                                        author,
                                        "PUT",
                                        work + "/content",
                                        body(
                                                "version",
                                                readable.data().path("version").stringValue(),
                                                "title",
                                                "Disallowed update",
                                                "summary",
                                                null,
                                                "body",
                                                null,
                                                "confirmed",
                                                true),
                                        key(),
                                        readable.etag())
                                .status())
                .isEqualTo(404);
    }

    @Test
    void exactExistingAuthorReconsentDoesNotReplaceCreditOrGrantPublishing() throws Exception {
        identities.seed();
        var owner = login("work-owner");
        var creator = login("delegate");
        var author = login("wire");
        var outside = login("visitor");
        String project = fixedProject(owner);
        fixedJoin(project, "delegate");
        fixedJoin(project, "wire");
        String work = fixedWork(creator, project);
        String unrelated = fixedWork(creator, project);
        assertThat(get(author, work).status()).isEqualTo(404);
        assertThat(get(outside, work).status()).isEqualTo(404);
        String workId = work.substring(work.lastIndexOf('/') + 1);
        UUID original = UUID.randomUUID(), credit = UUID.randomUUID();
        UUID subject = identities.principals.get("wire");
        jdbc.sql(
                        "INSERT INTO laslog.work_attribution_requests(request_id,work_id,principal_id,type,created_at,expires_at,state,revision,initiator_id,ended_at) VALUES(:r,:w,:u,'AUTHOR',now(),now()+interval '2592000 seconds','ACCEPTED',1,:i,now())")
                .param("r", original)
                .param("w", UUID.fromString(workId))
                .param("u", subject)
                .param("i", identities.principals.get("delegate"))
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.work_attributions(attribution_id,work_id,principal_id,type,position,accepted_at,accepted_request_id) VALUES(:c,:w,:u,'AUTHOR',1,now(),:r)")
                .param("c", credit)
                .param("w", UUID.fromString(workId))
                .param("u", subject)
                .param("r", original)
                .update();
        assertThat(get(author, work).status()).isEqualTo(404);
        String request;
        try (var executor = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var ready = new java.util.concurrent.CyclicBarrier(2);
            java.util.concurrent.Callable<String> create =
                    () -> {
                        ready.await(10, java.util.concurrent.TimeUnit.SECONDS);
                        return fixedInvite(creator, work, "wire", "AUTHOR", credit);
                    };
            var left = executor.submit(create);
            var right = executor.submit(create);
            request = left.get(30, java.util.concurrent.TimeUnit.SECONDS);
            assertThat(right.get(30, java.util.concurrent.TimeUnit.SECONDS)).isEqualTo(request);
        }
        var detail = get(author, request);
        assertThat(ok(detail).path("authorEditDisclosed").booleanValue()).isTrue();
        assertThat(detail.data().path("authorEditFor").stringValue()).isEqualTo(credit.toString());
        var response =
                body(
                        "requestVersion",
                        detail.data().path("revision").stringValue(),
                        "decision",
                        "ACCEPT",
                        "confirmed",
                        true);
        assertThat(
                        send(author, "POST", request + "/response", response, key(), detail.etag())
                                .status())
                .isEqualTo(400);
        assertThat(
                        send(outside, "POST", request + "/response", response, key(), detail.etag())
                                .status())
                .isEqualTo(404);
        response.put("authorEditConfirmed", true);
        var authorProfile = get(author, "/api/v1/me/profile");
        assertThat(authorProfile.status()).isEqualTo(200);
        assertThat(
                        send(
                                        author,
                                        "PUT",
                                        "/api/v1/me/profile",
                                        body(
                                                "displayName",
                                                "Renamed consent recipient",
                                                "bio",
                                                null,
                                                "confirmed",
                                                true),
                                        null,
                                        authorProfile.etag())
                                .status())
                .isEqualTo(200);
        String acceptKey = key();
        var first =
                ok(send(author, "POST", request + "/response", response, acceptKey, detail.etag()));
        var replay =
                ok(send(author, "POST", request + "/response", response, acceptKey, detail.etag()));
        assertThat(replay.path("operationId").stringValue())
                .isEqualTo(first.path("operationId").stringValue());
        assertThat(replay.path("repeated").booleanValue()).isTrue();
        assertThat(
                        send(author, "POST", request + "/response", response, key(), detail.etag())
                                .status())
                .isEqualTo(409);
        assertThat(
                        jdbc.sql(
                                        "SELECT attribution_id,accepted_request_id,position,revision FROM laslog.work_attributions WHERE work_id=:w AND principal_id=:u")
                                .param("w", UUID.fromString(workId))
                                .param("u", subject)
                                .query()
                                .singleRow())
                .containsEntry("attribution_id", credit)
                .containsEntry("accepted_request_id", original)
                .containsEntry("position", 1L)
                .containsEntry("revision", 1L);
        var access = ok(get(author, work + "/authority"));
        assertThat(access.path("edit").booleanValue()).isTrue();
        for (String forbidden :
                List.of(
                        "publish",
                        "archive",
                        "draftDelete",
                        "attributionManage",
                        "deletionRequest"))
            assertThat(access.path(forbidden).booleanValue()).isFalse();
        assertThat(get(author, unrelated).status()).isEqualTo(404);
        assertThat(get(author, work + "/files?view=MANAGEMENT").status()).isEqualTo(200);
        assertThat(get(author, work + "/attribution-targets").status()).isEqualTo(404);
        var current = get(author, work);
        String version = ok(current).path("version").stringValue();
        assertThat(
                        send(
                                        author,
                                        "PUT",
                                        work + "/lifecycle",
                                        body(
                                                "version",
                                                version,
                                                "action",
                                                "PUBLISH",
                                                "confirmed",
                                                true),
                                        key(),
                                        current.etag())
                                .status())
                .isEqualTo(404);
        assertThat(
                        send(
                                        author,
                                        "DELETE",
                                        work,
                                        body("version", version, "confirmed", true),
                                        key(),
                                        current.etag())
                                .status())
                .isEqualTo(404);
        assertThat(
                        send(
                                        author,
                                        "PUT",
                                        work + "/content",
                                        body(
                                                "version",
                                                version,
                                                "title",
                                                "Author edit",
                                                "summary",
                                                null,
                                                "body",
                                                "Exact work only",
                                                "confirmed",
                                                true),
                                        key(),
                                        current.etag())
                                .status())
                .isEqualTo(200);
        assertThat(ok(get(creator, work)).path("title").stringValue()).isEqualTo("Author edit");
        String csrf = get(author, "/api/auth/csrf").root().path("token").stringValue();
        byte[] gif =
                Base64.getDecoder()
                        .decode("R0lGODlhAQABAIAAAAAAAP///yH5BAEAAAAALAAAAAABAAEAAAIBRAA7");
        var upload =
                author.client()
                        .send(
                                request(
                                                work
                                                        + "/files?fileName=cover.gif&size="
                                                        + gif.length
                                                        + "&confirmed=true")
                                        .header("Cookie", author.cookie())
                                        .header("Origin", ORIGIN)
                                        .header("X-CSRF-TOKEN", csrf)
                                        .header("Idempotency-Key", key())
                                        .header("Content-Type", "application/octet-stream")
                                        .POST(HttpRequest.BodyPublishers.ofByteArray(gif))
                                        .build(),
                                HttpResponse.BodyHandlers.ofString());
        assertThat(upload.statusCode()).isEqualTo(201);
        String fileId = json.readTree(upload.body()).path("data").path("targetId").stringValue();
        var fileGuard = get(author, work);
        assertThat(
                        send(
                                        author,
                                        "POST",
                                        work + "/file-uses",
                                        body(
                                                "version",
                                                ok(fileGuard).path("version").stringValue(),
                                                "addDownloadFileIds",
                                                List.of(fileId),
                                                "removeDownloadFileIds",
                                                List.of(),
                                                "coverFileId",
                                                fileId,
                                                "confirmed",
                                                true),
                                        key(),
                                        fileGuard.etag())
                                .status())
                .isEqualTo(200);
        assertThat(ok(get(author, work)).path("coverFileId").stringValue()).isEqualTo(fileId);
        assertThat(
                        explain(author, "project.work.edit", "WORK", workId)
                                .path("decision")
                                .stringValue())
                .isEqualTo("CANDIDATE");
        assertThat(
                        explain(author, "project.work.publish", "WORK", workId)
                                .path("decision")
                                .stringValue())
                .isEqualTo("DENIED");
        fixedEndMembership(project, "wire");
        fixedJoin(project, "wire");
        assertThat(get(author, work).status()).isEqualTo(404);
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM laslog.work_attributions WHERE attribution_id=:c")
                                .param("c", credit)
                                .query(Integer.class)
                                .single())
                .isEqualTo(1);
        var created = get(creator, work);
        assertThat(
                        send(
                                        creator,
                                        "PUT",
                                        work + "/lifecycle",
                                        body(
                                                "version",
                                                ok(created).path("version").stringValue(),
                                                "action",
                                                "PUBLISH",
                                                "confirmed",
                                                true),
                                        key(),
                                        created.etag())
                                .status())
                .isEqualTo(200);
        assertThat(ok(get(author, work + "/authority")).path("edit").booleanValue()).isFalse();
    }

    @Test
    void staleInviterAndRecipientTermsCannotAcceptDisclosedCoedit() throws Exception {
        identities.seed();
        var owner = login("work-owner");
        var admin = login("delegate");
        var author = login("wire");
        String project = fixedProject(owner);
        fixedJoin(project, "delegate");
        fixedJoin(project, "wire");
        String work = fixedWork(owner, project);
        UUID term = UUID.randomUUID();
        jdbc.sql(
                        "INSERT INTO laslog.project_administrator_assignments(assignment_id,project_id,principal_id,created_at,expires_at) VALUES(:a,:p,:u,now(),now()+interval '1 day')")
                .param("a", term)
                .param("p", UUID.fromString(project))
                .param("u", identities.principals.get("delegate"))
                .update();
        String request = fixedInvite(admin, work, "wire", "AUTHOR", null);
        var detail = get(author, request);
        var response =
                body(
                        "requestVersion",
                        ok(detail).path("revision").stringValue(),
                        "decision",
                        "ACCEPT",
                        "confirmed",
                        true,
                        "authorEditConfirmed",
                        true);
        jdbc.sql(
                        "UPDATE laslog.project_administrator_assignments SET ended_at=now(),revision=revision+1 WHERE assignment_id=:a")
                .param("a", term)
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.project_administrator_assignments(assignment_id,project_id,principal_id,created_at,expires_at) VALUES(:a,:p,:u,now(),now()+interval '1 day')")
                .param("a", UUID.randomUUID())
                .param("p", UUID.fromString(project))
                .param("u", identities.principals.get("delegate"))
                .update();
        assertThat(
                        send(author, "POST", request + "/response", response, key(), detail.etag())
                                .status())
                .isEqualTo(412);
        assertThat(ok(get(author, request)).path("state").stringValue()).isEqualTo("PENDING");
        assertThat(
                        send(
                                        author,
                                        "POST",
                                        request + "/response",
                                        body(
                                                "requestVersion",
                                                "0",
                                                "decision",
                                                "REJECT",
                                                "confirmed",
                                                true),
                                        key(),
                                        detail.etag())
                                .status())
                .isEqualTo(200);
        String second = fixedInvite(owner, work, "wire", "AUTHOR", null);
        var secondDetail = get(author, second);
        fixedEndMembership(project, "wire");
        fixedJoin(project, "wire");
        assertThat(
                        send(
                                        author,
                                        "POST",
                                        second + "/response",
                                        response,
                                        key(),
                                        secondDetail.etag())
                                .status())
                .isEqualTo(412);
        assertThat(get(author, work).status()).isEqualTo(404);
        assertThat(ok(get(owner, work + "/attributions")).path("items").size()).isEqualTo(1);
    }

    @Test
    void withdrawingOriginalCreditMakesPendingReconsentStaleWithoutCreatingAnotherCredit()
            throws Exception {
        identities.seed();
        var owner = login("work-owner");
        var author = login("wire");
        String project = fixedProject(owner);
        String work = fixedWork(owner, project);
        String creditOnly = fixedInvite(owner, work, "wire", "AUTHOR", null);
        var invite = get(author, creditOnly);
        assertThat(ok(invite).path("authorEditDisclosed").booleanValue()).isFalse();
        assertThat(
                        send(
                                        author,
                                        "POST",
                                        creditOnly + "/response",
                                        body(
                                                "requestVersion",
                                                "0",
                                                "decision",
                                                "ACCEPT",
                                                "confirmed",
                                                true),
                                        key(),
                                        invite.etag())
                                .status())
                .isEqualTo(200);
        fixedJoin(project, "wire");
        String credit =
                ok(get(
                                author,
                                "/api/v1/me/work-attributions?workId="
                                        + work.substring(work.lastIndexOf('/') + 1)))
                        .path("items")
                        .get(0)
                        .path("attributionId")
                        .stringValue();
        String consent = fixedInvite(owner, work, "wire", "AUTHOR", UUID.fromString(credit));
        var consentGuard = get(author, consent);
        var creditGuard = get(author, work + "/attributions/" + credit);
        assertThat(
                        send(
                                        author,
                                        "DELETE",
                                        work + "/attributions/" + credit,
                                        body(
                                                "attributionVersion",
                                                ok(creditGuard).path("revision").stringValue(),
                                                "confirmed",
                                                true),
                                        key(),
                                        creditGuard.etag())
                                .status())
                .isEqualTo(200);
        assertThat(
                        send(
                                        author,
                                        "POST",
                                        consent + "/response",
                                        body(
                                                "requestVersion",
                                                "0",
                                                "decision",
                                                "ACCEPT",
                                                "authorEditConfirmed",
                                                true,
                                                "confirmed",
                                                true),
                                        key(),
                                        consentGuard.etag())
                                .status())
                .isEqualTo(412);
        assertThat(get(author, work).status()).isEqualTo(404);
        String workId = work.substring(work.lastIndexOf('/') + 1);
        assertThat(
                        ok(get(author, "/api/v1/me/work-attributions?workId=" + workId))
                                .path("items")
                                .size())
                .isZero();
        assertThat(ok(get(author, consent)).path("state").stringValue()).isEqualTo("CANCELLED");
        fixedInvite(owner, work, "wire", "CONTRIBUTOR", null);
    }

    private String fixedProject(Login owner) throws Exception {
        var reply =
                send(
                        owner,
                        "POST",
                        "/api/v1/projects",
                        body("name", "V94 work authority", "summary", null, "confirmed", true),
                        key(),
                        null);
        assertThat(reply.status()).isEqualTo(200);
        return reply.data().path("projectId").stringValue();
    }

    private void fixedJoin(String project, String actor) {
        jdbc.sql(
                        "INSERT INTO laslog.project_memberships(membership_id,project_id,principal_id,joined_at) VALUES(:m,:p,:u,now())")
                .param("m", UUID.randomUUID())
                .param("p", UUID.fromString(project))
                .param("u", identities.principals.get(actor))
                .update();
    }

    private void fixedEndMembership(String project, String actor) {
        jdbc.sql(
                        "UPDATE laslog.project_memberships SET ended_at=now() WHERE project_id=:p AND principal_id=:u AND ended_at IS NULL")
                .param("p", UUID.fromString(project))
                .param("u", identities.principals.get(actor))
                .update();
    }

    private String fixedWork(Login creator, String project) throws Exception {
        var reply =
                send(
                        creator,
                        "POST",
                        "/api/v1/works",
                        body(
                                "ownerType",
                                "PROJECT",
                                "projectId",
                                project,
                                "title",
                                "Managed project draft",
                                "summary",
                                null,
                                "body",
                                null,
                                "confirmed",
                                true),
                        key(),
                        null);
        assertThat(reply.status()).isEqualTo(201);
        return "/api/v1/works/" + reply.data().path("workId").stringValue();
    }

    private String fixedInvite(
            Login inviter, String work, String recipient, String type, UUID exact)
            throws Exception {
        var current = get(inviter, work);
        var request =
                body(
                        "version",
                        ok(current).path("version").stringValue(),
                        "principalId",
                        identities.principals.get(recipient).toString(),
                        "type",
                        type,
                        "confirmed",
                        true);
        if (exact != null) request.put("authorEditFor", exact.toString());
        var reply =
                send(
                        inviter,
                        "POST",
                        work + "/attribution-requests",
                        request,
                        key(),
                        current.etag());
        assertThat(reply.status()).isEqualTo(201);
        return work + "/attribution-requests/" + reply.data().path("targetId").stringValue();
    }

    @Test
    void actualSocketProjectSearchUsesCanonicalQueryAndNeverReturnsHiddenTotals() throws Exception {
        identities.seed();
        var owner = login("wire");
        var outside = login("delegate");
        var visitor = login("visitor");
        String name = "River construction";
        String project =
                ok(send(
                                owner,
                                "POST",
                                "/api/v1/projects",
                                body(
                                        "name",
                                        name,
                                        "summary",
                                        "Spring access plans",
                                        "projectType",
                                        "ENGINEERING",
                                        "businessStatus",
                                        "PREPARING",
                                        "confirmed",
                                        true),
                                key(),
                                null))
                        .path("projectId")
                        .stringValue();
        String search = "/api/v1/projects?lifecycle=ACTIVE&q=ACCESS";
        var result = ok(get(owner, search));
        fields(result, "items", "nextCursor");
        assertThat(result.path("items").size()).isEqualTo(1);
        var summary = result.path("items").get(0);
        assertThat(summary.path("projectId").stringValue()).isEqualTo(project);
        var progress = summary.path("progress");
        assertThat(progress.path("projectId").stringValue()).isEqualTo(project);
        assertThat(progress.path("primary").path("title").stringValue()).isEqualTo("立项");
        var total = progress.path("engineeringTasks").path("total");
        assertThat(total.isIntegralNumber()).isTrue();
        assertThat(total.intValue()).isZero();
        assertThat(progress.path("overallPercent").isNull()).isTrue();
        assertThat(result.path("nextCursor").isNull()).isTrue();
        var outsideItems = ok(get(outside, search)).path("items");
        assertThat(outsideItems.size()).isEqualTo(1);
        assertThat(outsideItems.get(0).path("projectId").stringValue()).isEqualTo(project);
        assertThat(outsideItems.get(0).has("progress")).isFalse();
        assertThat(ok(get(visitor, search)).path("items").size()).isZero();
        assertThat(ok(get(owner, "/api/v1/projects?q=CONSTRUCTION")).path("items").size())
                .isEqualTo(1);
        assertThat(
                        ok(get(owner, "/api/v1/projects?lifecycle=ARCHIVED&q=access"))
                                .path("items")
                                .size())
                .isZero();
        for (String invalid :
                List.of(
                        "q=",
                        "q=one&q=two",
                        "q=%0Aabc",
                        "q=" + "a".repeat(65),
                        "lifecycle=PAUSED",
                        "search=access"))
            assertThat(get(owner, "/api/v1/projects?" + invalid).status()).isEqualTo(400);
    }

    @Test
    void actualSocketProjectStateUsesCurrentOwnerCsrfVersionsAndOriginalReceipt() throws Exception {
        identities.seed();
        var owner = login("wire");
        var platform = login("platform");
        String project =
                ok(send(
                                owner,
                                "POST",
                                "/api/v1/projects",
                                body(
                                        "name",
                                        "Existing wire project",
                                        "summary",
                                        null,
                                        "confirmed",
                                        true),
                                key(),
                                null))
                        .path("projectId")
                        .stringValue();
        String base = "/api/v1/projects/" + project;
        var old = get(owner, base);
        assertThat(ok(old).path("projectType").isNull()).isTrue();
        assertThat(old.data().path("businessStatus").isNull()).isTrue();
        assertThat(get(platform, base + "/classification").status()).isEqualTo(404);
        String classificationPath = base + "/classification";
        var preview = ok(get(owner, classificationPath));
        fields(
                preview,
                "projectId",
                "managementVersion",
                "ownerSetVersion",
                "impact",
                "affectedTerms");
        assertThat(preview.path("affectedTerms").size()).isZero();
        var confirmation = guarded(owner, base);
        confirmation.putAll(
                body(
                        "projectType",
                        "ENGINEERING",
                        "businessStatus",
                        "PREPARING",
                        "impact",
                        preview.path("impact").stringValue(),
                        "acknowledged",
                        false));
        String csrf = get(owner, "/api/auth/csrf").root().path("token").stringValue();
        assertThat(
                        raw(
                                        owner,
                                        "POST",
                                        classificationPath,
                                        json.writeValueAsString(confirmation),
                                        null,
                                        ORIGIN,
                                        old.etag())
                                .status())
                .isEqualTo(403);
        assertThat(
                        raw(
                                        owner,
                                        "POST",
                                        classificationPath,
                                        json.writeValueAsString(confirmation),
                                        csrf,
                                        "https://foreign.invalid",
                                        old.etag())
                                .status())
                .isEqualTo(403);
        assertThat(send(owner, "POST", classificationPath, confirmation, key(), null).status())
                .isEqualTo(428);
        String original = key();
        var classified =
                ok(send(owner, "POST", classificationPath, confirmation, original, old.etag()));
        receipt(classified, "PROJECT_CLASSIFIED", project);
        var recovered =
                ok(
                        send(
                                owner,
                                "GET",
                                "/api/v1/me/project-operations/by-key",
                                null,
                                original,
                                null));
        assertThat(recovered.path("operationId")).isEqualTo(classified.path("operationId"));
        var profile = get(owner, base);
        assertThat(ok(profile).path("projectType").stringValue()).isEqualTo("ENGINEERING");
        String businessPath = base + "/business-status";
        var completion = guarded(owner, base);
        completion.putAll(body("businessStatus", "COMPLETED", "note", "Ready for review"));
        assertThat(send(platform, "POST", businessPath, completion, key(), profile.etag()).status())
                .isEqualTo(404);
        assertThat(send(owner, "POST", businessPath, completion, key(), old.etag()).status())
                .isEqualTo(412);
        receipt(
                ok(send(owner, "POST", businessPath, completion, key(), profile.etag())),
                "PROJECT_BUSINESS_STATUS_CHANGED",
                project);
        var filtered =
                ok(
                        get(
                                owner,
                                "/api/v1/projects?relationship=MINE&projectType=ENGINEERING&businessStatus=COMPLETED"));
        assertThat(filtered.path("items").get(0).path("projectId").stringValue())
                .isEqualTo(project);
        assertThat(filtered.path("items").get(0).path("businessStatus").stringValue())
                .isEqualTo("COMPLETED");
        assertThat(ok(get(owner, base + "/governance")).path("lifecycle").stringValue())
                .isEqualTo("ACTIVE");
    }

    @Test
    void actualSocketProfileWireRejectsMalformedTextShapeCsrfOriginAndUnknownQueries()
            throws Exception {
        identities.seed();
        var actor = login("wire");
        var visitor = login("visitor");
        var createExplanation = explain(actor, "project.create", "PLATFORM", null);
        assertThat(createExplanation.path("decision").stringValue()).isEqualTo("CANDIDATE");
        assertThat(createExplanation.path("evaluatedPath").stringValue())
                .isEqualTo("PROJECT_CREATE");
        assertThat(createExplanation.path("sources").get(0).stringValue()).isEqualTo("MEMBERSHIP");
        assertThat(
                        explain(visitor, "project.create", "PLATFORM", null)
                                .path("decision")
                                .stringValue())
                .isEqualTo("DENIED");
        var catalog = ok(get(actor, "/api/v1/authorization/capabilities"));
        boolean createFound = false, profileFound = false;
        String catalogRevision = catalog.path("catalogRevision").stringValue();
        assertThat(catalog.path("protocolVersion").intValue()).isEqualTo(1);
        assertThat(catalogRevision).matches("[0-9a-f]{64}");
        assertThat(createExplanation.path("protocolVersion").intValue()).isEqualTo(1);
        assertThat(createExplanation.path("catalogRevision").stringValue())
                .isEqualTo(catalogRevision);
        assertThat(catalog.has("catalogVersion")).isFalse();
        assertThat(createExplanation.has("catalogVersion")).isFalse();
        for (var capability : catalog.path("capabilities")) {
            if (capability.path("key").stringValue().equals("project.create")) {
                createFound = true;
                assertThat(capability.path("implemented").booleanValue()).isTrue();
                assertThat(capability.path("scopeType").stringValue()).isEqualTo("PLATFORM");
                assertThat(capability.path("path").stringValue()).isEqualTo("PROJECT_CREATE");
                assertThat(capability.path("source").stringValue()).isEqualTo("MEMBERSHIP");
            }
            if (capability.path("key").stringValue().equals("project.profile.update")) {
                profileFound = true;
                assertThat(capability.path("implemented").booleanValue()).isTrue();
                assertThat(capability.path("delegable").booleanValue()).isFalse();
                assertThat(capability.path("path").stringValue()).isEqualTo("PROJECT_ADMIN");
            }
        }
        assertThat(createFound).isTrue();
        assertThat(profileFound).isTrue();
        String csrf = get(actor, "/api/auth/csrf").root().path("token").stringValue();
        String valid = "{\"name\":\"Wire boundary project\",\"summary\":null,\"confirmed\":true}";
        assertThat(raw(actor, "POST", "/api/v1/projects", valid, null, ORIGIN, null).status())
                .isEqualTo(403);
        assertThat(
                        raw(
                                        actor,
                                        "POST",
                                        "/api/v1/projects",
                                        valid,
                                        csrf,
                                        "https://foreign.invalid",
                                        null)
                                .status())
                .isEqualTo(403);
        String slash = "\\";
        var invalidBodies =
                List.of(
                        "{\"name\":\"" + slash + "uD800\",\"summary\":null,\"confirmed\":true}",
                        "{\"name\":\""
                                + slash
                                + "u2028project\",\"summary\":null,\"confirmed\":true}",
                        "{\"name\":\"" + slash + "u00a0\",\"summary\":null,\"confirmed\":true}",
                        "{\"name\":\"Typed confirmation\",\"summary\":null,\"confirmed\":\"true\"}",
                        "{\"name\":");
        for (String invalid : invalidBodies) {
            var rejected = raw(actor, "POST", "/api/v1/projects", invalid, csrf, ORIGIN, null);
            assertThat(rejected.status()).isEqualTo(400);
            assertThat(rejected.root().path("error").path("code").stringValue())
                    .isEqualTo("INVALID_REQUEST");
        }
        assertThat(
                        raw(
                                        actor,
                                        "POST",
                                        "/api/v1/projects?unknown=value",
                                        valid,
                                        csrf,
                                        ORIGIN,
                                        null)
                                .status())
                .isEqualTo(400);
        String
                project =
                        ok(raw(actor, "POST", "/api/v1/projects", valid, csrf, ORIGIN, null))
                                .path("projectId")
                                .stringValue(),
                base = "/api/v1/projects/" + project;
        assertThat(get(actor, base + "?unknown=value").status()).isEqualTo(400);
        var checked = get(actor, base);
        var command = profile(actor, base, "Rejected edit", null);
        String edit = json.writeValueAsString(command);
        assertThat(
                        raw(actor, "PUT", base + "/profile", edit, null, ORIGIN, checked.etag())
                                .status())
                .isEqualTo(403);
        assertThat(
                        raw(
                                        actor,
                                        "PUT",
                                        base + "/profile",
                                        edit,
                                        csrf,
                                        "https://foreign.invalid",
                                        checked.etag())
                                .status())
                .isEqualTo(403);
        String malformedEdit = edit.replace("Rejected edit", slash + "uD800");
        assertThat(
                        raw(
                                        actor,
                                        "PUT",
                                        base + "/profile",
                                        malformedEdit,
                                        csrf,
                                        ORIGIN,
                                        checked.etag())
                                .status())
                .isEqualTo(400);
        assertThat(
                        raw(
                                        actor,
                                        "PUT",
                                        base + "/profile?unknown=value",
                                        edit,
                                        csrf,
                                        ORIGIN,
                                        checked.etag())
                                .status())
                .isEqualTo(400);
        current(actor, base, "Wire boundary project", null);
    }
}
