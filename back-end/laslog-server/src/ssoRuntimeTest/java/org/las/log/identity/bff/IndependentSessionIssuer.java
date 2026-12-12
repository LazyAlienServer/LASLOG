package org.las.log.identity.bff;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.las.log.identity.bff.OidcTestSupport.query;
import static org.las.log.identity.bff.OidcTestSupport.signed;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;
import org.springframework.test.context.DynamicPropertyRegistry;
import tools.jackson.databind.json.JsonMapper;

/**
 * Only the remote OP is replaced; the RP must fetch and commit authenticated stream records itself.
 */
final class IndependentSessionIssuer implements AutoCloseable {
    static final String ORIGIN = "https://log.example";
    static final String CALLBACK = ORIGIN + "/login/oauth2/code/las-sso";
    private static final String CLIENT = "independent-bff-fixture";
    private static final String CLIENT_SECRET = "fixture-browser-client-secret";
    private static final String STREAM_CLIENT = "independent-stream-fixture";
    private static final String STREAM_SECRET =
            "fixture-dedicated-stream-secret-not-for-production";
    private static final String ACCESS_CLIENT = "independent-access-fixture";
    private static final String ACCESS_SECRET = "fixture-dedicated-service-access-secret";
    private static final String EPOCH = "independent-runtime-fixture-epoch";
    private static final String STREAM = "/.well-known/las-revocation-stream/v2/";
    private static final String KEY_ALIAS = "fixture";
    private static final String KEY_PASSWORD = "fixture-only";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final UUID subject = UUID.randomUUID();
    private final Path keystore;
    private final SSLContext trust;
    private final SSLContext previousTrust;
    private final HttpsServer server;
    private final String issuer;
    private final RSAKey signingKey;
    private final Map<UUID, Grant> codes = new ConcurrentHashMap<>();
    private final AtomicInteger tokenRequests = new AtomicInteger();
    private final AtomicInteger eligibilityRequests = new AtomicInteger();
    private final CountDownLatch acknowledged = new CountDownLatch(1);
    private volatile boolean eligibilityAvailable = true;
    private volatile Revocation revocation;
    // Only the issuer HTTP handler reads or changes this delivered prefix.
    private boolean pageDelivered;

    IndependentSessionIssuer() throws Exception {
        previousTrust = SSLContext.getDefault();
        signingKey = new RSAKeyGenerator(2048).keyID("independent-fixture-signing").generate();
        keystore = Files.createTempDirectory("laslog-independent-bff-").resolve("loopback.p12");
        try {
            generateKeystore();
            var keys = KeyStore.getInstance(keystore.toFile(), KEY_PASSWORD.toCharArray());
            var managers = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
            managers.init(keys, KEY_PASSWORD.toCharArray());
            var tls = SSLContext.getInstance("TLS");
            tls.init(managers.getKeyManagers(), null, null);

            var trusted = KeyStore.getInstance("PKCS12");
            trusted.load(null, null);
            trusted.setCertificateEntry(KEY_ALIAS, keys.getCertificate(KEY_ALIAS));
            var trustManagers =
                    TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
            trustManagers.init(trusted);
            trust = SSLContext.getInstance("TLS");
            trust.init(null, trustManagers.getTrustManagers(), null);

            server = HttpsServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            issuer = "https://127.0.0.1:" + server.getAddress().getPort();
            server.setHttpsConfigurator(new HttpsConfigurator(tls));
            server.createContext("/", this::handle);
            server.start();
            // Production HTTP clients capture the JVM default; only this isolated test trusts the
            // loopback certificate.
            SSLContext.setDefault(trust);
        } catch (Exception failure) {
            deleteKeystore();
            throw failure;
        }
    }

    void configure(DynamicPropertyRegistry registry) {
        registry.add("server.ssl.key-store", () -> keystore.toUri().toString());
        registry.add("server.ssl.key-store-type", () -> "PKCS12");
        registry.add("server.ssl.key-store-password", () -> KEY_PASSWORD);
        registry.add("laslog.bff.public-origin", () -> ORIGIN);
        registry.add("laslog.bff.issuer", () -> issuer);
        registry.add("laslog.bff.client-id", () -> CLIENT);
        registry.add("laslog.bff.client-secret", () -> CLIENT_SECRET);
        registry.add("laslog.bff.authorization-uri", () -> issuer + "/authorize");
        registry.add("laslog.bff.token-uri", () -> issuer + "/token");
        registry.add("laslog.bff.jwk-set-uri", () -> issuer + "/jwks");
        registry.add("laslog.bff.end-session-uri", () -> issuer + "/logout");
        registry.add("laslog.bff.revocation-uri", () -> issuer + "/revoke");
        registry.add("laslog.formal-stream.issuer", () -> issuer);
        registry.add("laslog.formal-stream.recipient", () -> CLIENT);
        registry.add("laslog.formal-stream.machine-id", () -> STREAM_CLIENT);
        registry.add("laslog.formal-stream.machine-secret", () -> STREAM_SECRET);
        registry.add("laslog.formal-stream.baseline-epoch", () -> EPOCH);
        registry.add("laslog.sso-access.issuer", () -> issuer);
        registry.add("laslog.sso-access.query-base-uri", () -> issuer);
        registry.add("laslog.sso-access.client-id", () -> ACCESS_CLIENT);
        registry.add("laslog.sso-access.client-secret", () -> ACCESS_SECRET);
    }

    SSLContext trust() {
        return trust;
    }

    UUID subject() {
        return subject;
    }

    int tokenRequests() {
        return tokenRequests.get();
    }

    int eligibilityRequests() {
        return eligibilityRequests.get();
    }

    void stopEligibility() {
        eligibilityAvailable = false;
    }

    UUID issueCode(UUID sid, Map<String, String> authorization) {
        UUID code = UUID.randomUUID();
        codes.put(
                code,
                new Grant(
                        sid,
                        authorization.get("nonce"),
                        authorization.get("code_challenge"),
                        Instant.now().plus(Duration.ofMinutes(2))));
        return code;
    }

    boolean revokeAndAwaitAcknowledgment(UUID sid) throws InterruptedException {
        revocation = new Revocation(UUID.randomUUID(), sid);
        return acknowledged.await(8, TimeUnit.SECONDS);
    }

    private void handle(HttpExchange request) throws IOException {
        try {
            switch (request.getRequestURI().getPath()) {
                case "/jwks" ->
                        reply(request, 200, new JWKSet(signingKey.toPublicJWK()).toJSONObject());
                case "/token" -> exchangeCode(request);
                case "/revoke" ->
                        request.sendResponseHeaders(
                                authenticated(request, "POST", CLIENT, CLIENT_SECRET) ? 200 : 401,
                                -1);
                case STREAM + "head", STREAM + "page", STREAM + "ack" -> formal(request);
                default -> {
                    if (request.getRequestURI()
                            .getPath()
                            .equals("/internal/v1/principals/" + subject + "/service-access")) {
                        eligibility(request);
                    } else request.sendResponseHeaders(404, -1);
                }
            }
        } finally {
            request.close();
        }
    }

    private void exchangeCode(HttpExchange request) throws IOException {
        tokenRequests.incrementAndGet();
        if (!authenticated(request, "POST", CLIENT, CLIENT_SECRET)) {
            request.sendResponseHeaders(401, -1);
            return;
        }
        var form = query(new String(request.getRequestBody().readAllBytes(), UTF_8));
        if (!"authorization_code".equals(form.get("grant_type"))
                || !CALLBACK.equals(form.get("redirect_uri"))) {
            reply(request, 400, Map.of("error", "invalid_grant"));
            return;
        }
        try {
            var grant = codes.remove(UUID.fromString(form.get("code")));
            var challenge =
                    Base64.getUrlEncoder()
                            .withoutPadding()
                            .encodeToString(
                                    MessageDigest.getInstance("SHA-256")
                                            .digest(
                                                    form.getOrDefault("code_verifier", "")
                                                            .getBytes(UTF_8)));
            var now = Instant.now();
            if (grant == null
                    || !now.isBefore(grant.expiresAt())
                    || !challenge.equals(grant.challenge())) {
                reply(request, 400, Map.of("error", "invalid_grant"));
                return;
            }
            var claims =
                    new JWTClaimsSet.Builder()
                            .issuer(issuer)
                            .subject(subject.toString())
                            .audience(CLIENT)
                            .issueTime(Date.from(now))
                            .expirationTime(Date.from(now.plusSeconds(900)))
                            .claim("sid", grant.sid().toString())
                            .claim("nonce", grant.nonce())
                            .claim("las_security_epoch", EPOCH)
                            .claim(
                                    "las_participation_retain_until",
                                    grant.expiresAt()
                                            .plus(Duration.ofDays(30))
                                            .plusSeconds(3600)
                                            .getEpochSecond())
                            .build();
            // No RT and the AT is already inside the BFF refresh window at issuance.
            reply(
                    request,
                    200,
                    Map.of(
                            "access_token",
                            "fixture-" + form.get("code"),
                            "token_type",
                            "Bearer",
                            "expires_in",
                            1,
                            "scope",
                            "openid",
                            "id_token",
                            signed(signingKey, claims, "JWT")));
        } catch (GeneralSecurityException | JOSEException failure) {
            throw new IOException("Fixture could not sign the OIDC grant", failure);
        }
    }

    private void eligibility(HttpExchange request) throws IOException {
        eligibilityRequests.incrementAndGet();
        if (!authenticated(request, "GET", ACCESS_CLIENT, ACCESS_SECRET)) {
            request.sendResponseHeaders(401, -1);
        } else if (!eligibilityAvailable) {
            request.sendResponseHeaders(503, -1);
        } else {
            reply(
                    request,
                    200,
                    Map.of(
                            "issuer",
                            issuer,
                            "subject",
                            subject.toString(),
                            "decision",
                            "ALLOWED",
                            "reason",
                            "ACTIVE",
                            "stateEpoch",
                            EPOCH,
                            "stateVersion",
                            1,
                            "changedAt",
                            "2020-01-01T00:00:00Z"));
        }
    }

    private void formal(HttpExchange request) throws IOException {
        if (!authenticated(request, "POST", STREAM_CLIENT, STREAM_SECRET)) {
            request.sendResponseHeaders(401, -1);
            return;
        }
        var body = JSON.readTree(request.getRequestBody());
        var event = revocation;
        switch (request.getRequestURI().getPath()) {
            case STREAM + "head" ->
                    reply(
                            request,
                            200,
                            Map.of(
                                    "issuer",
                                    issuer,
                                    "recipient",
                                    CLIENT,
                                    "epoch",
                                    EPOCH,
                                    "oldest",
                                    1,
                                    "through",
                                    event == null ? 0 : 1));
            case STREAM + "page" -> {
                if (event == null
                        || !EPOCH.equals(body.path("epoch").stringValue())
                        || !body.path("after").isIntegralNumber()
                        || body.path("after").longValue() != 0
                        || body.path("through").longValue() != 1) {
                    request.sendResponseHeaders(400, -1);
                    return;
                }
                reply(
                        request,
                        200,
                        Map.of(
                                "issuer",
                                issuer,
                                "recipient",
                                CLIENT,
                                "epoch",
                                EPOCH,
                                "after",
                                0,
                                "through",
                                1,
                                "next",
                                1,
                                "events",
                                List.of(
                                        Map.of(
                                                "sequence",
                                                1,
                                                "eventId",
                                                event.id().toString(),
                                                "kind",
                                                "PARTICIPATION_REVOKED",
                                                "scopeRef",
                                                event.sid().toString(),
                                                "authoritativeVersion",
                                                1))));
                pageDelivered = true;
            }
            case STREAM + "ack" -> {
                if (!pageDelivered
                        || !EPOCH.equals(body.path("epoch").stringValue())
                        || body.path("appliedThrough").intValue() != 1) {
                    request.sendResponseHeaders(400, -1);
                    return;
                }
                request.sendResponseHeaders(204, -1);
                acknowledged.countDown();
            }
            default -> throw new AssertionError("Unregistered fixture operation");
        }
    }

    private static boolean authenticated(
            HttpExchange request, String method, String client, String secret) {
        String basic =
                "Basic "
                        + Base64.getEncoder()
                                .encodeToString((client + ":" + secret).getBytes(UTF_8));
        return method.equals(request.getRequestMethod())
                && basic.equals(request.getRequestHeaders().getFirst("Authorization"));
    }

    private static void reply(HttpExchange request, int status, Map<String, ?> value)
            throws IOException {
        byte[] body = JSON.writeValueAsBytes(value);
        request.getResponseHeaders().set("Content-Type", "application/json");
        request.sendResponseHeaders(status, body.length);
        request.getResponseBody().write(body);
    }

    private void generateKeystore() throws Exception {
        String keytool =
                System.getProperty("os.name").startsWith("Windows") ? "keytool.exe" : "keytool";
        var command =
                new ProcessBuilder(
                                Path.of(System.getProperty("java.home"), "bin", keytool).toString(),
                                "-genkeypair",
                                "-alias",
                                KEY_ALIAS,
                                "-keyalg",
                                "RSA",
                                "-keysize",
                                "2048",
                                "-validity",
                                "2",
                                "-dname",
                                "CN=127.0.0.1",
                                "-ext",
                                "SAN=IP:127.0.0.1",
                                "-storetype",
                                "PKCS12",
                                "-keystore",
                                keystore.toString(),
                                "-storepass",
                                KEY_PASSWORD)
                        .redirectErrorStream(true)
                        .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                        .start();
        try {
            if (!command.waitFor(10, TimeUnit.SECONDS) || command.exitValue() != 0) {
                throw new IllegalStateException("Could not generate the issuer fixture TLS key");
            }
        } finally {
            command.destroyForcibly();
        }
    }

    private void deleteKeystore() throws IOException {
        Files.deleteIfExists(keystore);
        Files.deleteIfExists(keystore.getParent());
    }

    @Override
    public void close() throws IOException {
        server.stop(0);
        SSLContext.setDefault(previousTrust);
        deleteKeystore();
    }

    private record Grant(UUID sid, String nonce, String challenge, Instant expiresAt) {}

    private record Revocation(UUID id, UUID sid) {}
}
