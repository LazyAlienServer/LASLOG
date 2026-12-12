package org.las.sso.client;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.security.SecureRandom;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.Set;
import java.util.UUID;
import org.las.log.identity.c2.FormalStreamStore;
import org.las.log.identity.session.sdk.CustodyAuthorizedClientRepository;
import org.las.log.platform.entry.EntrySessionGuard;
import org.springframework.beans.factory.support.BeanDefinitionRegistryPostProcessor;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.security.oauth2.core.oidc.user.OidcUserAuthority;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Starts at the verified OIDC callback boundary; it does not test the OP, Code exchange or JWT
 * decoder.
 */
public final class IndependentBrowserFixture {
    private final LasSsoIndependentSession sdk;
    private final String registrationId;
    private final CustodyAuthorizedClientRepository clients;
    private final EntrySessionGuard guard;
    private final FormalStreamStore stream;
    private final FormalStreamStore.Scope scope;
    private final String epoch;
    private final MACSigner signer;
    private final HttpSessionSecurityContextRepository contexts =
            new HttpSessionSecurityContextRepository();

    private IndependentBrowserFixture(
            LasSsoIndependentSession sdk,
            LasSsoClientProperties sdkPolicy,
            CustodyAuthorizedClientRepository clients,
            EntrySessionGuard guard,
            FormalStreamStore stream,
            Environment properties)
            throws JOSEException {
        this.sdk = sdk;
        this.registrationId = sdkPolicy.registrationId();
        this.clients = clients;
        this.guard = guard;
        this.stream = stream;
        scope =
                new FormalStreamStore.Scope(
                        properties.getRequiredProperty("laslog.formal-stream.issuer"),
                        properties.getRequiredProperty("laslog.formal-stream.recipient"));
        epoch = properties.getRequiredProperty("laslog.formal-stream.baseline-epoch");
        byte[] key = new byte[32];
        new SecureRandom().nextBytes(key);
        signer = new MACSigner(key);
    }

    public void initializeEmptyStream() {
        var genesis = stream.initialize(scope, epoch);
        var verified = stream.observeHead(scope, genesis, new FormalStreamStore.Head(epoch, 1, 0));
        if (!verified.caughtUp() || verified.fence() != null || verified.through() != 0) {
            throw new IllegalStateException("Expected an empty, caught-up fixture stream");
        }
    }

    public OAuth2AuthenticationToken login(
            HttpServletRequest request, HttpServletResponse response, UUID subject, String username)
            throws JOSEException {
        var checkpoint = clients.captureIndependentLogin(scope.issuer(), scope.recipient());
        var former = request.getSession(false);
        if (former != null) former.invalidate();
        var attempt = sdk.initiate(request, false);
        request.changeSessionId();

        var now = sdk.clock().instant().truncatedTo(ChronoUnit.SECONDS);
        var expires = now.plusSeconds(900);
        var claims =
                new JWTClaimsSet.Builder()
                        .issuer(scope.issuer())
                        .audience(scope.recipient())
                        .subject(subject.toString())
                        .issueTime(Date.from(now))
                        .expirationTime(Date.from(expires))
                        .claim("preferred_username", username)
                        .claim("sid", UUID.randomUUID().toString())
                        .claim("las_security_epoch", epoch)
                        .build();
        var jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
        jwt.sign(signer);
        var idToken = new OidcIdToken(jwt.serialize(), now, expires, claims.getClaims());
        var user = new DefaultOidcUser(Set.of(new OidcUserAuthority(idToken)), idToken, "sub");
        var auth = new OAuth2AuthenticationToken(user, user.getAuthorities(), registrationId);
        request.setAttribute(LasSsoIndependentSession.ATTEMPT, attempt);
        clients.verifiedIndependentCheckpoint(request, checkpoint);

        var previous = RequestContextHolder.getRequestAttributes();
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request, response));
        try {
            var context = SecurityContextHolder.createEmptyContext();
            sdk.authenticated(auth, request, () -> null, context::setAuthentication);
            try {
                guard.verify(request, context.getAuthentication());
                contexts.saveContext(context, request, response);
            } catch (RuntimeException failure) {
                clients.removeAuthorizedClient(registrationId, auth, request, response);
                throw failure;
            }
        } finally {
            RequestContextHolder.setRequestAttributes(previous);
        }
        return auth;
    }

    /** Test-only endpoints outside the BFF chain must still admit the exact managed browser. */
    public void requireManagedRequest(HttpServletRequest request, Authentication auth) {
        var session = request.getSession(false);
        var login = LasSsoIndependentSession.browserLogin(session);
        if (!sdk.manages(auth)
                || login == null
                || sdk.admit(request, session, login, false)
                        != LasSsoIndependentSession.Admission.ACCEPTED) {
            throw new AuthenticationCredentialsNotFoundException("Managed fixture login required");
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    public static class Configuration {
        @Bean
        static BeanDefinitionRegistryPostProcessor offlineFixtureFormalTransport() {
            // Replace outbound polling, not the formal store or any admission/security check.
            return registry -> registry.removeBeanDefinition("formalStreamWorker");
        }

        @Bean
        IndependentBrowserFixture independentBrowserFixture(
                LasSsoIndependentSession sdk,
                LasSsoClientProperties sdkPolicy,
                CustodyAuthorizedClientRepository clients,
                EntrySessionGuard guard,
                FormalStreamStore stream,
                Environment properties)
                throws JOSEException {
            return new IndependentBrowserFixture(
                    sdk, sdkPolicy, clients, guard, stream, properties);
        }

        @Bean
        ApplicationRunner fixtureFormalHead(IndependentBrowserFixture browser) {
            return args -> browser.initializeEmptyStream();
        }
    }
}
