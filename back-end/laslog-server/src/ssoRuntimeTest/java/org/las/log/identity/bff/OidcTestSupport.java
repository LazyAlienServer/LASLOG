package org.las.log.identity.bff;

import static java.nio.charset.StandardCharsets.UTF_8;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.net.URI;
import java.net.URLDecoder;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.las.log.identity.c2.FormalStreamStore;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

final class OidcTestSupport {
    static final String ORIGIN = "https://log.example";

    private OidcTestSupport() {}

    static MockHttpServletRequestBuilder get(String path) {
        return publicRequest(MockMvcRequestBuilders.get(path));
    }

    static MockHttpServletRequestBuilder post(String path) {
        return publicRequest(MockMvcRequestBuilders.post(path));
    }

    private static MockHttpServletRequestBuilder publicRequest(
            MockHttpServletRequestBuilder request) {
        return request.secure(true)
                .with(
                        value -> {
                            value.setScheme("https");
                            value.setServerName(URI.create(ORIGIN).getHost());
                            value.setServerPort(443);
                            return value;
                        });
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class PublicAuthority {
        @Bean
        WebServerFactoryCustomizer<TomcatServletWebServerFactory> protocolPublicAuthority() {
            // As at the fixed edge, incoming Host/forwarding headers cannot change the callback
            // URL.
            return factory ->
                    factory.addConnectorCustomizers(
                            connector -> {
                                connector.setProxyName(URI.create(ORIGIN).getHost());
                                connector.setProxyPort(443);
                            });
        }
    }

    static void configureProtocol(
            DynamicPropertyRegistry registry, LoopbackTls tls, String client, String epoch) {
        String issuer = tls.origin();
        configureTomcat(registry, tls);
        registry.add("server.address", () -> "127.0.0.1");
        registry.add("server.ssl.enabled", () -> true);
        registry.add("laslog.bff.public-origin", () -> ORIGIN);
        registry.add("laslog.bff.issuer", () -> issuer);
        registry.add("laslog.bff.client-id", () -> client);
        registry.add("laslog.bff.authorization-uri", () -> issuer + "/authorize");
        registry.add("laslog.bff.token-uri", () -> issuer + "/token");
        registry.add("laslog.bff.jwk-set-uri", () -> issuer + "/jwks");
        registry.add("laslog.bff.end-session-uri", () -> issuer + "/logout");
        registry.add("laslog.bff.revocation-uri", () -> issuer + "/revoke");
        registry.add("laslog.formal-stream.issuer", () -> issuer);
        registry.add("laslog.formal-stream.recipient", () -> client);
        registry.add("laslog.formal-stream.machine-id", () -> "formal-protocol-fixture");
        registry.add(
                "laslog.formal-stream.machine-secret",
                () -> "dedicated-formal-protocol-fixture-secret");
        registry.add("laslog.formal-stream.baseline-epoch", () -> epoch);
    }

    static void initializePrefix(
            FormalStreamStore stream, String issuer, String client, String epoch) {
        var scope = new FormalStreamStore.Scope(issuer, client);
        var genesis = stream.initialize(scope, epoch);
        var head = stream.observeHead(scope, genesis, new FormalStreamStore.Head(epoch, 1, 0));
        if (!head.caughtUp() || head.fence() != null || !epoch.equals(head.epoch())) {
            throw new IllegalStateException(
                    "Could not establish the fixture's verified empty prefix");
        }
    }

    static JWTClaimsSet.Builder independentClaims(
            String issuer, UUID subject, String client, UUID sid, String epoch, Instant now) {
        return new JWTClaimsSet.Builder()
                .issuer(issuer)
                .subject(subject.toString())
                .audience(client)
                .issueTime(java.util.Date.from(now))
                .expirationTime(java.util.Date.from(now.plusSeconds(900)))
                .claim("sid", sid.toString())
                .claim("las_security_epoch", epoch)
                .claim(
                        "las_participation_retain_until",
                        now.plus(Duration.ofDays(31)).getEpochSecond());
    }

    static void configureTomcat(DynamicPropertyRegistry registry, LoopbackTls tls) {
        registry.add("server.ssl.key-store", () -> tls.keystore().toUri().toString());
        registry.add("server.ssl.key-store-type", () -> "PKCS12");
        registry.add("server.ssl.key-store-password", () -> LoopbackTls.PASSWORD);
    }

    static Map<String, String> query(String text) {
        var result = new HashMap<String, String>();
        for (String pair : text.split("&")) {
            var parts = pair.split("=", 2);
            result.put(
                    URLDecoder.decode(parts[0], UTF_8),
                    URLDecoder.decode(parts.length == 2 ? parts[1] : "", UTF_8));
        }
        return result;
    }

    static String signed(RSAKey key, JWTClaimsSet claims, String type) throws JOSEException {
        var token =
                new SignedJWT(
                        new JWSHeader.Builder(JWSAlgorithm.RS256)
                                .keyID(key.getKeyID())
                                .type(new JOSEObjectType(type))
                                .build(),
                        claims);
        token.sign(new RSASSASigner(key));
        return token.serialize();
    }
}
