package org.las.log.identity.bff;

import java.net.URI;
import java.time.Duration;
import java.util.Set;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;

@ConfigurationProperties("laslog.bff")
public record BffProperties(boolean enabled, URI publicOrigin, URI issuer, String clientId, String clientSecret,
        URI authorizationUri, URI tokenUri, URI jwkSetUri, URI endSessionUri, URI revocationUri,
        Set<String> scopes, Duration httpTimeout, Duration refreshBeforeExpiry, Duration logoutStateTtl,
        Duration workerInterval, int workerBatch, boolean allowLoopbackHttp, String authFailureUri,
        String defaultReturnUri, String logoutSuccessUri) {
    public BffProperties(boolean enabled, URI publicOrigin, URI issuer, String clientId, String clientSecret,
            URI authorizationUri, URI tokenUri, URI jwkSetUri, URI endSessionUri, URI revocationUri,
            Set<String> scopes, Duration httpTimeout, Duration refreshBeforeExpiry, Duration logoutStateTtl,
            Duration workerInterval, int workerBatch, boolean allowLoopbackHttp) {
        this(enabled, publicOrigin, issuer, clientId, clientSecret, authorizationUri, tokenUri, jwkSetUri,
                endSessionUri, revocationUri, scopes, httpTimeout, refreshBeforeExpiry, logoutStateTtl,
                workerInterval, workerBatch, allowLoopbackHttp, null, null, null);
    }
    public BffProperties(boolean enabled, URI publicOrigin, URI issuer, String clientId, String clientSecret,
            URI authorizationUri, URI tokenUri, URI jwkSetUri, URI endSessionUri, URI revocationUri,
            Set<String> scopes, Duration httpTimeout, Duration refreshBeforeExpiry, Duration logoutStateTtl,
            Duration workerInterval, int workerBatch, boolean allowLoopbackHttp, String authFailureUri) {
        this(enabled, publicOrigin, issuer, clientId, clientSecret, authorizationUri, tokenUri, jwkSetUri,
                endSessionUri, revocationUri, scopes, httpTimeout, refreshBeforeExpiry, logoutStateTtl,
                workerInterval, workerBatch, allowLoopbackHttp, authFailureUri, null, null);
    }
    @ConstructorBinding
    public BffProperties {
        authFailureUri = normalizeOptionalPath(authFailureUri);
        defaultReturnUri = defaultReturnUri == null || defaultReturnUri.isEmpty() ? "/workspace" : defaultReturnUri;
        logoutSuccessUri = logoutSuccessUri == null || logoutSuccessUri.isEmpty() ? "/signed-out" : logoutSuccessUri;
        if (enabled) {
            origin(publicOrigin, false);
            endpoint(issuer, allowLoopbackHttp);
            if (issuer.getRawQuery() != null || issuer.toString().endsWith("/") || issuer.getPath().contains("%")) fail();
            for (URI uri : new URI[]{authorizationUri, tokenUri, jwkSetUri, endSessionUri, revocationUri}) {
                endpoint(uri, allowLoopbackHttp);
                if (!issuer.getScheme().equals(uri.getScheme()) || !issuer.getAuthority().equals(uri.getAuthority())) fail();
            }
            if (clientId == null || clientId.isBlank() || clientId.length() > 512 || clientId.chars().anyMatch(Character::isISOControl)
                    || clientSecret == null || clientSecret.isBlank() || clientSecret.length() > 4096
                    || clientSecret.chars().anyMatch(Character::isISOControl) || scopes == null
                    || !scopes.contains("openid") || !Set.of("openid", "profile").containsAll(scopes)
                    || httpTimeout == null || httpTimeout.compareTo(Duration.ofMillis(100)) < 0
                    || httpTimeout.compareTo(Duration.ofSeconds(30)) > 0 || refreshBeforeExpiry == null
                    || refreshBeforeExpiry.isNegative() || refreshBeforeExpiry.compareTo(Duration.ofMinutes(5)) > 0
                    || logoutStateTtl == null || logoutStateTtl.compareTo(Duration.ofSeconds(1)) < 0
                    || logoutStateTtl.compareTo(Duration.ofMinutes(5)) > 0 || workerInterval == null
                    || workerInterval.compareTo(Duration.ofSeconds(1)) < 0 || workerInterval.compareTo(Duration.ofMinutes(5)) > 0
                    || workerBatch < 1 || workerBatch > 100) fail();
            if (authFailureUri != null && !org.las.log.api.BrowserReturnPaths.isSafeAuthLandingPath(authFailureUri)) fail();
            if (!org.las.log.api.BrowserReturnPaths.login(defaultReturnUri)) fail();
            if (!org.las.log.api.BrowserReturnPaths.isSafeAuthLandingPath(logoutSuccessUri)) fail();
        }
    }
    public String callback() { return publicOrigin + "/login/oauth2/code/las-sso"; }
    public String logoutCallback() { return publicOrigin + "/logged-out"; }
    private static void origin(URI uri, boolean http) {
        endpoint(uri, http);
        if (!Set.of("", "/").contains(uri.getPath()) || uri.toString().endsWith("/")) fail();
    }
    private static void endpoint(URI uri, boolean http) {
        if (uri == null || uri.getHost() == null || !uri.equals(uri.normalize()) || uri.getUserInfo() != null || uri.getRawQuery() != null
                || uri.getRawFragment() != null || !("https".equals(uri.getScheme())
                || (http && "http".equals(uri.getScheme()) && Set.of("127.0.0.1", "localhost", "[::1]").contains(uri.getHost())))) fail();
    }
    private static String normalizeOptionalPath(String value) {
        return value == null || value.isEmpty() ? null : value;
    }
    private static void fail() { throw new IllegalArgumentException("Invalid LASLOG BFF configuration"); }
    @Override public String toString() { return "BffProperties[REDACTED]"; }
}
