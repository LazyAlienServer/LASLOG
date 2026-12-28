package org.las.log.identity.bff;

import static org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher.pathPattern;

import jakarta.servlet.http.HttpServletResponse;
import java.time.Duration;
import java.util.Map;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiErrorWriter;
import org.las.log.identity.c2.FormalStreamStore.Scope;
import org.las.log.identity.c2.transport.FormalTransportProperties;
import org.las.log.identity.session.LogoutReplayCustody;
import org.las.log.identity.session.SessionTokenCustody;
import org.las.log.identity.session.sdk.CustodyAuthorizedClientRepository;
import org.las.log.identity.session.sdk.CustodyRevocationTaskSink;
import org.las.log.identity.session.sdk.CustodyRevocationWorker;
import org.las.log.identity.session.sdk.FixedSdkConfigurationImport;
import org.las.log.identity.session.sdk.IndependentBrowserSessionAdapter;
import org.las.sso.client.LasSsoClientErrorHandler;
import org.las.sso.client.LasSsoClientProperties;
import org.las.sso.client.LasSsoIndependentSession;
import org.las.sso.client.LasSsoReturnToSuccessHandler;
import org.las.sso.client.LasSsoSecurityConfigurer;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.web.server.Cookie;
import org.springframework.boot.web.server.autoconfigure.ServerProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.PropertySource;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.ObjectPostProcessor;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestRedirectFilter;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtDecoderFactory;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.context.NullSecurityContextRepository;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;
import org.springframework.security.web.savedrequest.NullRequestCache;
import org.springframework.security.web.util.matcher.NegatedRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;

/** Explicit artifact + explicit enabled configuration. No default SDK chain or domain grants. */
@Configuration(proxyBeanMethods = false)
@EnableWebSecurity
@EnableConfigurationProperties({BffProperties.class, BffRuntimeConfiguration.SessionTimeouts.class})
@PropertySource("classpath:laslog-bff.properties")
@ConditionalOnProperty(prefix = "laslog.sso", name = "enabled", havingValue = "true")
@Import({
    CsrfController.class,
    PasswordReauthenticationController.class,
    FixedSdkConfigurationImport.class
})
public class BffRuntimeConfiguration {
    private final org.las.log.time.TimeAuthority time;

    public BffRuntimeConfiguration(org.las.log.time.TimeAuthority time) {
        this.time = time;
    }

    @Bean
    org.las.log.identity.session.PasswordEvidenceCustody bffPasswordEvidence(
            SessionTokenCustody sessions,
            org.las.log.identity.session.infrastructure.persistence.PasswordEvidenceMapper mapper) {
        return new org.las.log.identity.session.PasswordEvidenceCustody(sessions, mapper, time);
    }

    @Bean
    PasswordReauthentication bffPasswordReauthentication(
            CustodyAuthorizedClientRepository clients,
            org.las.log.identity.session.PasswordEvidenceCustody evidence) {
        return new PasswordReauthentication(clients, evidence);
    }

    @Bean
    BoundedJwksClient bffKeys(BffProperties policy) {
        return new BoundedJwksClient(policy);
    }

    @Bean
    JwtDecoderFactory<ClientRegistration> bffIdTokenDecoders(BoundedJwksClient keys) {
        return BffTokenDecoders.idTokens(keys);
    }

    @Bean(name = "lasSsoLogoutTokenDecoder")
    JwtDecoder bffLogoutDecoder(BffProperties policy, BoundedJwksClient keys) {
        return BffTokenDecoders.logout(policy, keys);
    }

    @Bean
    AuthorizationResultCustody bffCodeCustody(
            org.las.log.identity.session.SecurityStateProperties keys,
            CustodyRevocationTaskSink sink) {
        return new AuthorizationResultCustody(keys, sink);
    }

    @Bean
    org.springframework.boot.web.servlet.FilterRegistrationBean<AuthorizationResultCustody>
            bffCodeCustodyRegistration(AuthorizationResultCustody custody) {
        var registration =
                new org.springframework.boot.web.servlet.FilterRegistrationBean<>(custody);
        registration.setEnabled(
                false); // belongs inside the security chain, never also servlet-global
        return registration;
    }

    @Bean
    BoundedAuthorizationCodeClient bffCodeTokens(
            BffProperties policy, AuthorizationResultCustody custody) {
        return new BoundedAuthorizationCodeClient(policy.httpTimeout(), custody);
    }

    @Bean
    ClientRegistrationRepository bffRegistrations(BffProperties policy) {
        return new InMemoryClientRegistrationRepository(
                ClientRegistration.withRegistrationId("las-sso")
                        .clientId(policy.clientId())
                        .clientSecret(policy.clientSecret())
                        .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
                        .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                        .redirectUri(policy.callback())
                        .authorizationUri(policy.authorizationUri().toString())
                        .tokenUri(policy.tokenUri().toString())
                        .jwkSetUri(policy.jwkSetUri().toString())
                        .issuerUri(policy.issuer().toString())
                        .scope(policy.scopes())
                        .userNameAttributeName("sub")
                        .providerConfigurationMetadata(
                                Map.of(
                                        "end_session_endpoint",
                                        policy.endSessionUri().toString(),
                                        "revocation_endpoint",
                                        policy.revocationUri().toString()))
                        .build());
    }

    @Bean
    Scope revocationSyncScope(
            BffProperties login, FormalTransportProperties sync, Environment environment) {
        if (environment.containsProperty("laslog.sso.revocation-sync.enabled")
                || environment.containsProperty("laslog.sso.revocation-sync.issuer")
                || environment.containsProperty("laslog.sso.revocation-sync.recipient")) {
            throw new IllegalArgumentException(
                    "LASLOG SSO derives revocation sync from the login registration; remove enabled, issuer and recipient under laslog.sso.revocation-sync");
        }
        // Compare configured credentials even when service-access queries are disabled.
        var binder = Binder.get(environment);
        if (sync.clientId().equals(login.clientId())
                || sync.clientSecret().equals(login.clientSecret())
                || sync.clientId()
                        .equals(
                                binder.bind("laslog.sso.access.client-id", String.class)
                                        .orElse(null))
                || sync.clientSecret()
                        .equals(
                                binder.bind("laslog.sso.access.client-secret", String.class)
                                        .orElse(null))) {
            throw new IllegalArgumentException(
                    "laslog.sso.revocation-sync requires its own client ID and secret, separate from login and service access");
        }
        return new Scope(login.issuer().toString(), login.clientId());
    }

    @ConfigurationProperties(prefix = "laslog.sso.session", ignoreUnknownFields = false)
    record SessionTimeouts(Duration idleTimeout, Duration absoluteTimeout) {}

    @Bean(name = "las.sso.client-org.las.sso.client.LasSsoClientProperties")
    LasSsoClientProperties bffSdkPolicy(
            BffProperties policy, SessionTimeouts session, Environment environment) {
        // The pinned starter selects its transaction adapter from the Environment, not this bean.
        if (!"independent"
                .equalsIgnoreCase(environment.getProperty("las.sso.client.session-mode"))) {
            throw new IllegalArgumentException(
                    "LASLOG BFF only supports independent sessions; remove las.sso.client.session-mode");
        }
        return new LasSsoClientProperties(
                "las-sso",
                null,
                policy.logoutCallback(),
                policy.logoutSuccessUri(),
                policy.logoutStateTtl(),
                "__Host-laslog_session",
                session.absoluteTimeout(),
                LasSsoClientProperties.SessionMode.INDEPENDENT,
                session.idleTimeout());
    }

    @Bean
    LasSsoIndependentSession.TransactionAdapter bffIndependentSessions(
            CustodyAuthorizedClientRepository clients,
            SessionTokenCustody custody,
            LogoutReplayCustody replay,
            Scope scope) {
        return new IndependentBrowserSessionAdapter(
                clients, custody, replay, scope.issuer(), scope.recipient());
    }

    @Bean
    BrowserAuthFailureHandler bffAuthFailureHandler(BffProperties policy, ApiErrorWriter errors) {
        return new BrowserAuthFailureHandler(policy, errors);
    }

    @Bean
    BrowserSessionAccess browserSessionAccess(CustodyAuthorizedClientRepository clients) {
        return new BrowserSessionAccess(clients);
    }

    @Bean
    BrowserSessionPersistence bffSessionPersistence(CustodyAuthorizedClientRepository clients) {
        return new BrowserSessionPersistence(clients, time);
    }

    @Bean
    LasSsoClientErrorHandler bffSdkErrors(
            ApiErrorWriter errors,
            BrowserAuthFailureHandler authFailures,
            PasswordReauthentication reauth) {
        return (request, response, failure) -> {
            ApiErrorCode code =
                    failure == LasSsoClientErrorHandler.Failure.SESSION_EXPIRED
                                    || CustodyAuthorizedClientRepository.confirmedEnded(request)
                            ? ApiErrorCode.SESSION_EXPIRED
                            : ApiErrorCode.AUTHENTICATION_STATE_UNAVAILABLE;
            if (authFailures.isAuthNavigationPath(request)) {
                authFailures.handleCallbackStageError(
                        request,
                        response,
                        BrowserAuthFailureHandler.Stage.SESSION_REGISTER,
                        failure.name(),
                        code,
                        reauth.isCallback(request));
                return;
            }
            errors.write(request, response, code);
        };
    }

    @Bean
    SecurityWorkScheduler bffSecurityWork(
            CustodyRevocationWorker worker, BffProperties policy, AuthorizationResultCustody code) {
        return new SecurityWorkScheduler(worker, policy, () -> code.recover(policy.workerBatch()));
    }

    @Bean
    BrowserSecurityCleanupScheduler bffBrowserCleanup(
            CustodyAuthorizedClientRepository clients, BffProperties policy) {
        return new BrowserSecurityCleanupScheduler(
                () -> clients.invalidateEndedBindings(policy.workerBatch()),
                policy.workerInterval());
    }

    /** Non-browser traffic cannot use a browser session even when sent its cookie. */
    @Bean
    @Order(-50)
    SecurityFilterChain nonBrowserChain(HttpSecurity http, ApiErrorWriter errors) throws Exception {
        var browser =
                new OrRequestMatcher(
                        pathPattern("/api/v1/**"),
                        pathPattern("/api/auth/**"),
                        pathPattern("/oauth2/authorization/**"),
                        pathPattern("/login/oauth2/**"),
                        pathPattern("/logged-out"),
                        pathPattern("/internal/oidc/backchannel-logout"));
        // An enabled gateway has its own earlier stateless chain; a disabled gateway is denied
        // here.
        http.securityMatcher(
                        new OrRequestMatcher(
                                pathPattern("/api/v1/gateway/**"),
                                new NegatedRequestMatcher(browser)))
                .logout(
                        org.springframework.security.config.annotation.web.configurers
                                        .AbstractHttpConfigurer
                                ::disable)
                .securityContext(
                        context ->
                                context.securityContextRepository(
                                        new NullSecurityContextRepository()))
                .sessionManagement(
                        session ->
                                session.sessionCreationPolicy(
                                        org.springframework.security.config.http
                                                .SessionCreationPolicy.STATELESS))
                .requestCache(cache -> cache.requestCache(new NullRequestCache()))
                .authorizeHttpRequests(
                        auth ->
                                auth.requestMatchers(
                                                "/actuator/health/liveness",
                                                "/actuator/health/readiness")
                                        .permitAll()
                                        .anyRequest()
                                        .denyAll())
                .exceptionHandling(
                        exceptions ->
                                exceptions
                                        .authenticationEntryPoint(
                                                (req, res, e) ->
                                                        errors.write(
                                                                req,
                                                                res,
                                                                ApiErrorCode
                                                                        .AUTHENTICATION_REQUIRED))
                                        .accessDeniedHandler(
                                                (req, res, e) ->
                                                        errors.write(
                                                                req,
                                                                res,
                                                                e instanceof CsrfException
                                                                        ? ApiErrorCode.CSRF_INVALID
                                                                        : ApiErrorCode
                                                                                .ACCESS_DENIED)));
        return http.build();
    }

    @Bean
    SecurityFilterChain bffChain(
            HttpSecurity http,
            LasSsoSecurityConfigurer sdk,
            ApiErrorWriter errors,
            BrowserAuthFailureHandler authFailures,
            BrowserSessionPersistence persistence,
            BffProperties policy,
            CustodyAuthorizedClientRepository clients,
            LasSsoIndependentSession independentSession,
            BoundedAuthorizationCodeClient codeTokens,
            ServerProperties server,
            AuthorizationResultCustody codeCustody,
            PasswordReauthentication reauth,
            Environment environment,
            org.springframework.beans.factory.ObjectProvider<
                            org.las.log.identity.access.SsoAccessObservationService>
                    initialAccess,
            org.springframework.beans.factory.ObjectProvider<
                            org.las.log.platform.entry.EntrySessionGuard>
                    entryGuard,
            org.springframework.beans.factory.ObjectProvider<
                            org.las.log.platform.entry.PlatformEntryService>
                    deferredInvitations)
            throws Exception {
        // Required concrete durable adapters: partial/default in-memory runtime cannot start.
        var cookie = server.getServlet().getSession().getCookie();
        if (!"__Host-laslog_session".equals(cookie.getName())
                || !Boolean.TRUE.equals(cookie.getSecure())
                || !Boolean.TRUE.equals(cookie.getHttpOnly())
                || cookie.getDomain() != null
                || !"/".equals(cookie.getPath())
                || cookie.getSameSite() != Cookie.SameSite.LAX
                || (cookie.getMaxAge() != null && !cookie.getMaxAge().isNegative())
                || (server.getServlet().getContextPath() != null
                        && !server.getServlet().getContextPath().isEmpty())) {
            throw new IllegalStateException(
                    "BFF requires its host-scoped Secure HttpOnly session cookie");
        }
        http.authorizeHttpRequests(
                authorize -> {
                    authorize
                            .requestMatchers(
                                    "/actuator/health/liveness", "/actuator/health/readiness")
                            .permitAll()
                            .requestMatchers(
                                    HttpMethod.GET,
                                    "/api/auth/login",
                                    "/api/auth/session",
                                    "/api/auth/csrf",
                                    "/oauth2/authorization/las-sso",
                                    "/login/oauth2/code/las-sso",
                                    "/logged-out")
                            .permitAll()
                            .requestMatchers(HttpMethod.POST, "/api/auth/logout/global")
                            .authenticated()
                            .requestMatchers(HttpMethod.POST, "/api/auth/reauthenticate")
                            .authenticated()
                            .requestMatchers(HttpMethod.GET, "/api/auth/recent-password")
                            .authenticated()
                            .requestMatchers(HttpMethod.POST, "/internal/oidc/backchannel-logout")
                            .permitAll();
                    if (environment.getProperty(
                            "laslog.onboarding.enabled", Boolean.class, false)) {
                        if (org.las.log.gateway.activity.ActivitySettings.isEnabled(environment))
                            authorize
                                    .requestMatchers(
                                            HttpMethod.GET,
                                            "/api/v1/minecraft/activity/overview",
                                            "/api/v1/minecraft/activity/history",
                                            "/api/v1/minecraft/activity/online",
                                            "/api/v1/minecraft/activity/participation",
                                            "/api/v1/me/playtime",
                                            "/api/v1/minecraft/playtime/leaderboard")
                                    .authenticated();
                        authorize
                                .requestMatchers(
                                        HttpMethod.PUT,
                                        "/api/v1/me/profile/initialization",
                                        "/api/v1/me/profile/handle")
                                .authenticated();
                        authorize
                                .requestMatchers(
                                        HttpMethod.GET,
                                        "/api/v1/people",
                                        "/api/v1/admin/people",
                                        "/api/v1/admin/people/*",
                                        "/api/v1/admin/people/*/thumbnail",
                                        "/api/v1/admin/people/*/games",
                                        "/api/v1/admin/people/*/connections",
                                        "/api/v1/admin/people/*/projects",
                                        "/api/v1/admin/people/*/works",
                                        "/api/v1/me/profile/thumbnail",
                                        "/api/v1/profiles/*/thumbnail",
                                        "/api/v1/works/*/people/*/avatar",
                                        "/api/v1/polls/*/ballots/named/people/*/avatar")
                                .authenticated();
                        authorize
                                .requestMatchers(
                                        HttpMethod.GET, "/api/v1/me/invitation-redemptions/*")
                                .authenticated()
                                .requestMatchers(
                                        HttpMethod.POST,
                                        "/api/v1/me/invitation-redemptions/*/server-consents")
                                .authenticated();
                        authorize
                                .requestMatchers(
                                        HttpMethod.GET,
                                        "/api/v1/polls/*/files",
                                        "/api/v1/polls/*/files/*/content")
                                .authenticated()
                                .requestMatchers(HttpMethod.HEAD, "/api/v1/polls/*/files/*/content")
                                .authenticated()
                                .requestMatchers(HttpMethod.POST, "/api/v1/polls/*/files")
                                .authenticated();
                        authorize
                                .requestMatchers(
                                        HttpMethod.POST,
                                        "/api/v1/platform/polls/*/investigations",
                                        "/api/v1/platform/announcements/*/investigations",
                                        "/api/v1/platform/announcements/*/investigations/files/*/content")
                                .authenticated();
                        authorize
                                .requestMatchers(
                                        HttpMethod.GET,
                                        "/api/v1/me/poll-operations/*",
                                        "/api/v1/polls",
                                        "/api/v1/polls/*",
                                        "/api/v1/polls/*/ballots/self",
                                        "/api/v1/polls/*/ballots/named",
                                        "/api/v1/polls/*/results")
                                .authenticated()
                                .requestMatchers(
                                        HttpMethod.POST,
                                        "/api/v1/polls",
                                        "/api/v1/polls/*/commands",
                                        "/api/v1/polls/*/ballots",
                                        "/api/v1/platform/poll-interventions",
                                        "/api/v1/platform/polls/*/interventions/commands",
                                        "/api/v1/platform/polls/*/interventions/files")
                                .authenticated()
                                .requestMatchers(
                                        HttpMethod.PUT,
                                        "/api/v1/polls/*/draft",
                                        "/api/v1/platform/polls/*/interventions/draft")
                                .authenticated()
                                .requestMatchers(
                                        HttpMethod.DELETE,
                                        "/api/v1/polls/*/draft",
                                        "/api/v1/polls/*/files/*",
                                        "/api/v1/platform/polls/*/interventions/draft",
                                        "/api/v1/platform/polls/*/interventions/files/*")
                                .authenticated();
                        authorize
                                .requestMatchers(HttpMethod.GET, "/api/v1/me/pending-decisions")
                                .authenticated();
                        authorize
                                .requestMatchers(HttpMethod.GET, "/api/v1/polls/*/authority")
                                .authenticated();
                        authorize
                                .requestMatchers(
                                        HttpMethod.POST,
                                        "/api/v1/platform/announcement-interventions",
                                        "/api/v1/platform/announcements/*/interventions/files")
                                .authenticated()
                                .requestMatchers(
                                        HttpMethod.PUT,
                                        "/api/v1/platform/announcements/*/interventions/pin",
                                        "/api/v1/platform/announcements/*/interventions/draft/files")
                                .authenticated()
                                .requestMatchers(
                                        HttpMethod.DELETE,
                                        "/api/v1/platform/announcements/*/interventions/draft")
                                .authenticated();
                        authorize
                                .requestMatchers(
                                        HttpMethod.GET,
                                        "/api/v1/announcements/*/acknowledgements/self",
                                        "/api/v1/announcements/*/acknowledgements/summary")
                                .authenticated()
                                .requestMatchers(HttpMethod.DELETE, "/api/v1/announcements/*/draft")
                                .authenticated()
                                .requestMatchers(
                                        HttpMethod.PUT, "/api/v1/announcements/*/draft/files")
                                .authenticated();
                        authorize
                                .requestMatchers(
                                        HttpMethod.POST,
                                        "/api/v1/platform/announcements/*/interventions/commands")
                                .authenticated();
                        authorize
                                .requestMatchers(
                                        HttpMethod.GET, "/api/v1/announcements/*/acknowledgements")
                                .authenticated();
                        authorize
                                .requestMatchers(
                                        HttpMethod.GET,
                                        "/api/v1/announcements",
                                        "/api/v1/announcements/*",
                                        "/api/v1/announcements/*/draft",
                                        "/api/v1/announcements/*/authority",
                                        "/api/v1/announcements/*/files",
                                        "/api/v1/announcements/*/files/*/content",
                                        "/api/v1/me/announcement-operations/*")
                                .authenticated()
                                .requestMatchers(
                                        HttpMethod.HEAD, "/api/v1/announcements/*/files/*/content")
                                .authenticated()
                                .requestMatchers(
                                        HttpMethod.POST,
                                        "/api/v1/announcements",
                                        "/api/v1/announcements/*/commands",
                                        "/api/v1/announcements/*/acknowledgements",
                                        "/api/v1/announcements/*/files")
                                .authenticated()
                                .requestMatchers(HttpMethod.PUT, "/api/v1/announcements/*/pin")
                                .authenticated();
                        authorize
                                .requestMatchers(
                                        HttpMethod.GET,
                                        "/api/v1/works",
                                        "/api/v1/platform/works",
                                        "/api/v1/works/catalogue/tags",
                                        "/api/v1/works/*",
                                        "/api/v1/works/*/tags",
                                        "/api/v1/works/*/authority",
                                        "/api/v1/works/*/likes",
                                        "/api/v1/me/work-like-notices/*",
                                        "/api/v1/works/*/files",
                                        "/api/v1/works/*/files/summary",
                                        "/api/v1/works/*/files/*",
                                        "/api/v1/works/*/files/*/content",
                                        "/api/v1/works/*/attributions",
                                        "/api/v1/works/*/attributions/*",
                                        "/api/v1/works/*/attribution-targets",
                                        "/api/v1/works/*/attribution-requests",
                                        "/api/v1/works/*/attribution-requests/*",
                                        "/api/v1/works/*/audit",
                                        "/api/v1/works/*/deletion-requests/current",
                                        "/api/v1/me/work-operations/by-key",
                                        "/api/v1/me/work-operations/*",
                                        "/api/v1/me/work-attribution-requests",
                                        "/api/v1/me/work-attributions")
                                .authenticated()
                                .requestMatchers(HttpMethod.HEAD, "/api/v1/works/*/files/*/content")
                                .authenticated()
                                .requestMatchers(
                                        HttpMethod.POST,
                                        "/api/v1/works",
                                        "/api/v1/works/*/files",
                                        "/api/v1/works/*/file-uses",
                                        "/api/v1/works/*/attribution-requests",
                                        "/api/v1/works/*/attribution-requests/*/response",
                                        "/api/v1/works/*/deletion-requests",
                                        "/api/v1/works/*/deletion-requests/*/cancel",
                                        "/api/v1/platform/projects/*/work-interventions",
                                        "/api/v1/platform/works/*/interventions/files",
                                        "/api/v1/platform/works/*/interventions/file-uses",
                                        "/api/v1/platform/works/*/interventions/attribution-requests",
                                        "/api/v1/platform/works/*/interventions/deletion-requests",
                                        "/api/v1/platform/works/*/interventions/deletion-requests/*/cancel")
                                .authenticated()
                                .requestMatchers(
                                        HttpMethod.PUT,
                                        "/api/v1/works/*/content",
                                        "/api/v1/works/*/like",
                                        "/api/v1/works/*/lifecycle",
                                        "/api/v1/works/*/visibility",
                                        "/api/v1/works/*/visitor-admission",
                                        "/api/v1/platform/works/*/interventions/content",
                                        "/api/v1/platform/works/*/interventions/lifecycle",
                                        "/api/v1/platform/works/*/interventions/visibility",
                                        "/api/v1/platform/works/*/interventions/visitor-admission",
                                        "/api/v1/platform/works/*/deletion-requests/*/hold")
                                .authenticated()
                                .requestMatchers(
                                        HttpMethod.DELETE,
                                        "/api/v1/works/*",
                                        "/api/v1/works/*/files/*",
                                        "/api/v1/works/*/attribution-requests/*",
                                        "/api/v1/works/*/attributions/*",
                                        "/api/v1/platform/works/*/interventions/files/*",
                                        "/api/v1/platform/works/*/interventions/attribution-requests/*",
                                        "/api/v1/platform/works/*/interventions/attributions/*",
                                        "/api/v1/platform/works/*/interventions/draft")
                                .authenticated();
                        authorize
                                .requestMatchers(
                                        HttpMethod.GET,
                                        "/api/v1/me/browser-sessions",
                                        "/api/v1/me/minecraft-identities")
                                .authenticated()
                                .requestMatchers(
                                        HttpMethod.PUT, "/api/v1/me/minecraft-identities/default")
                                .authenticated()
                                .requestMatchers(
                                        HttpMethod.POST,
                                        "/api/v1/me/browser-sessions/*/end",
                                        "/api/v1/me/foreground-visit")
                                .authenticated();
                        authorize
                                .requestMatchers(
                                        HttpMethod.GET,
                                        "/api/v1/me/minecraft/connections",
                                        "/api/v1/me/minecraft/connections/*",
                                        "/api/v1/servers/*/connections",
                                        "/api/v1/servers/*/connections/*",
                                        "/api/v1/servers/*/entitlements/targets")
                                .authenticated();
                        authorize
                                .requestMatchers(
                                        HttpMethod.POST, "/api/v1/me/minecraft/connections/*/end")
                                .authenticated()
                                .requestMatchers(
                                        HttpMethod.GET,
                                        "/api/v1/me/minecraft/connection-end-operations/*")
                                .authenticated();
                        authorize
                                .requestMatchers(
                                        HttpMethod.GET,
                                        "/api/v1/projects",
                                        "/api/v1/platform/projects",
                                        "/api/v1/projects/*/governance",
                                        "/api/v1/projects/*/authority",
                                        "/api/v1/projects/*/members",
                                        "/api/v1/projects/*/collaboration-roster",
                                        "/api/v1/projects/*/classification",
                                        "/api/v1/projects/*/completions",
                                        "/api/v1/projects/*/completions/*",
                                        "/api/v1/projects/*/completions/uploads/*",
                                        "/api/v1/projects/*/activity",
                                        "/api/v1/projects/*/posts/*",
                                        "/api/v1/projects/*/posts/*/likes",
                                        "/api/v1/me/post-like-notices/*",
                                        "/api/v1/projects/*/progress",
                                        "/api/v1/projects/*/progress/authority",
                                        "/api/v1/projects/*/tasks",
                                        "/api/v1/projects/*/tasks/*",
                                        "/api/v1/projects/*/tasks/*/authority",
                                        "/api/v1/projects/*/tasks/*/authority/dependencies",
                                        "/api/v1/projects/*/tasks/*/assignment-candidates",
                                        "/api/v1/me/tasks")
                                .authenticated();
                        authorize
                                .requestMatchers(
                                        HttpMethod.POST,
                                        "/api/v1/projects/*/posts",
                                        "/api/v1/projects/*/media/post/attempts",
                                        "/api/v1/projects/*/progress/mode",
                                        "/api/v1/projects/*/progress/stages",
                                        "/api/v1/projects/*/progress/stages/*/edit",
                                        "/api/v1/projects/*/progress/stages/*/move",
                                        "/api/v1/projects/*/progress/stages/*/primary",
                                        "/api/v1/projects/*/progress/stages/*/mark",
                                        "/api/v1/projects/*/progress/stages/*/reopen",
                                        "/api/v1/projects/*/progress/stages/*/delete",
                                        "/api/v1/projects/*/tasks",
                                        "/api/v1/projects/*/tasks/*/edit",
                                        "/api/v1/projects/*/tasks/*/delete",
                                        "/api/v1/projects/*/tasks/*/state",
                                        "/api/v1/projects/*/tasks/*/complete",
                                        "/api/v1/projects/*/tasks/*/reopen",
                                        "/api/v1/projects/*/tasks/*/claim",
                                        "/api/v1/projects/*/tasks/*/exit",
                                        "/api/v1/projects/*/tasks/*/assignments/*/assign",
                                        "/api/v1/projects/*/tasks/*/assignments/*/remove",
                                        "/api/v1/projects/*/tasks/*/checklist",
                                        "/api/v1/projects/*/tasks/*/checklist/*/edit",
                                        "/api/v1/projects/*/tasks/*/checklist/*/move",
                                        "/api/v1/projects/*/tasks/*/checklist/*/toggle",
                                        "/api/v1/projects/*/tasks/*/checklist/*/delete",
                                        "/api/v1/projects/*/tasks/*/dependencies/*/add",
                                        "/api/v1/projects/*/tasks/*/dependencies/*/delete")
                                .authenticated();
                        authorize
                                .requestMatchers(
                                        HttpMethod.GET,
                                        "/api/v1/projects/*",
                                        "/api/v1/projects/*/media",
                                        "/api/v1/projects/*/media/authority",
                                        "/api/v1/projects/*/media/*/uploads",
                                        "/api/v1/projects/*/media/*/*/uploads",
                                        "/api/v1/projects/*/media/*/uploads/*",
                                        "/api/v1/projects/*/media/*/*/uploads/*",
                                        "/api/v1/projects/*/media/*/*/content",
                                        "/api/v1/projects/*/media/*/*/*/content",
                                        "/api/v1/projects/*/media/cover/*/thumbnail")
                                .authenticated()
                                .requestMatchers(
                                        HttpMethod.HEAD,
                                        "/api/v1/projects/*/media/*/*/content",
                                        "/api/v1/projects/*/media/*/*/*/content")
                                .authenticated()
                                .requestMatchers(
                                        HttpMethod.POST,
                                        "/api/v1/projects",
                                        "/api/v1/projects/*/classification",
                                        "/api/v1/projects/*/business-status",
                                        "/api/v1/projects/*/media/*/uploads",
                                        "/api/v1/projects/*/media/*/*/uploads",
                                        "/api/v1/projects/*/completions/uploads",
                                        "/api/v1/projects/*/completions/reference-targets")
                                .authenticated()
                                .requestMatchers(
                                        HttpMethod.PUT,
                                        "/api/v1/projects/*/profile",
                                        "/api/v1/projects/*/media/description",
                                        "/api/v1/projects/*/media/cover",
                                        "/api/v1/projects/*/posts/*",
                                        "/api/v1/projects/*/posts/*/pin",
                                        "/api/v1/projects/*/posts/*/like",
                                        "/api/v1/platform/projects/*/interventions/profile")
                                .authenticated()
                                .requestMatchers(HttpMethod.DELETE, "/api/v1/projects/*/posts/*")
                                .authenticated();
                        authorize
                                .requestMatchers(
                                        HttpMethod.GET,
                                        "/api/v1/me/project-invitations",
                                        "/api/v1/me/project-invitations/*",
                                        "/api/v1/me/project-invitations/*/brief",
                                        "/api/v1/me/project-invitations/*/brief/cover/*/*/thumbnail",
                                        "/api/v1/me/project-operations/by-key",
                                        "/api/v1/me/project-operations/*",
                                        "/api/v1/projects/*/member-invitations",
                                        "/api/v1/projects/*/member-invitations/*",
                                        "/api/v1/projects/*/member-targets",
                                        "/api/v1/projects/*/membership-exit-impact",
                                        "/api/v1/projects/*/members/*/removal-impact")
                                .authenticated()
                                .requestMatchers(
                                        HttpMethod.POST,
                                        "/api/v1/projects/*/member-invitations",
                                        "/api/v1/me/project-invitations/*/response",
                                        "/api/v1/projects/*/membership-exit")
                                .authenticated()
                                .requestMatchers(
                                        HttpMethod.DELETE,
                                        "/api/v1/projects/*/member-invitations/*",
                                        "/api/v1/projects/*/members/*")
                                .authenticated();
                        authorize
                                .requestMatchers(
                                        HttpMethod.GET,
                                        "/api/v1/projects/*/administrator-assignment-targets",
                                        "/api/v1/projects/*/administrator-assignments",
                                        "/api/v1/projects/*/administrator-assignments/*")
                                .authenticated()
                                .requestMatchers(
                                        HttpMethod.POST,
                                        "/api/v1/projects/*/administrator-assignments")
                                .authenticated()
                                .requestMatchers(
                                        HttpMethod.PUT,
                                        "/api/v1/projects/*/administrator-assignments/*")
                                .authenticated()
                                .requestMatchers(
                                        HttpMethod.DELETE,
                                        "/api/v1/projects/*/administrator-assignments/*")
                                .authenticated();
                        authorize
                                .requestMatchers(
                                        HttpMethod.GET,
                                        "/api/v1/projects/*/owners",
                                        "/api/v1/projects/*/owner-proposals",
                                        "/api/v1/projects/*/owner-proposals/*")
                                .authenticated()
                                .requestMatchers(
                                        HttpMethod.POST,
                                        "/api/v1/projects/*/owner-proposals",
                                        "/api/v1/projects/*/owner-proposals/*/response",
                                        "/api/v1/projects/*/owner-exit",
                                        "/api/v1/platform/projects/*/interventions/owner-replacement",
                                        "/api/v1/platform/projects/*/interventions/owner-removal")
                                .authenticated()
                                .requestMatchers(
                                        HttpMethod.DELETE, "/api/v1/projects/*/owner-proposals/*")
                                .authenticated();
                        authorize
                                .requestMatchers(
                                        HttpMethod.GET,
                                        "/api/v1/projects/*/visibility",
                                        "/api/v1/projects/*/visitor-admission",
                                        "/api/v1/platform/projects/*/suspension",
                                        "/api/v1/me/project-creation",
                                        "/api/v1/platform/principals/*/project-creation-restriction",
                                        "/api/v1/projects/*/deletion",
                                        "/api/v1/projects/*/archive-impact",
                                        "/api/v1/projects/*/deletion-impact",
                                        "/api/v1/platform/projects/*/interventions/archive-impact",
                                        "/api/v1/platform/projects/*/interventions/deletion-impact",
                                        "/api/v1/platform/projects/*/tombstone",
                                        "/api/v1/projects/*/audit",
                                        "/api/v1/projects/*/history")
                                .authenticated()
                                .requestMatchers(
                                        HttpMethod.PUT,
                                        "/api/v1/projects/*/visibility",
                                        "/api/v1/projects/*/visitor-admission",
                                        "/api/v1/platform/projects/*/suspension",
                                        "/api/v1/platform/principals/*/project-creation-restriction")
                                .authenticated()
                                .requestMatchers(
                                        HttpMethod.POST,
                                        "/api/v1/projects/*/archive",
                                        "/api/v1/projects/*/restore",
                                        "/api/v1/projects/*/deletion",
                                        "/api/v1/platform/projects/*/deletion/hold",
                                        "/api/v1/platform/projects/*/interventions/visibility",
                                        "/api/v1/platform/projects/*/interventions/visitor-admission",
                                        "/api/v1/platform/projects/*/interventions/archive",
                                        "/api/v1/platform/projects/*/interventions/restore",
                                        "/api/v1/platform/projects/*/interventions/deletion")
                                .authenticated()
                                .requestMatchers(
                                        HttpMethod.DELETE,
                                        "/api/v1/projects/*/deletion",
                                        "/api/v1/platform/projects/*/deletion/hold",
                                        "/api/v1/platform/projects/*/interventions/deletion")
                                .authenticated();
                        authorize
                                .requestMatchers(
                                        HttpMethod.POST,
                                        "/api/v1/platform/projects/*/interventions/member-invitations",
                                        "/api/v1/platform/projects/*/interventions/administrator-assignments")
                                .authenticated()
                                .requestMatchers(
                                        HttpMethod.PUT,
                                        "/api/v1/platform/projects/*/interventions/administrator-assignments/*")
                                .authenticated()
                                .requestMatchers(
                                        HttpMethod.DELETE,
                                        "/api/v1/platform/projects/*/interventions/member-invitations/*",
                                        "/api/v1/platform/projects/*/interventions/members/*",
                                        "/api/v1/platform/projects/*/interventions/administrator-assignments/*")
                                .authenticated();
                        authorize
                                .requestMatchers(
                                        HttpMethod.GET,
                                        "/api/v1/me/minecraft/offline-identities/*",
                                        "/api/v1/me/minecraft/offline-unlink-operations/*")
                                .authenticated()
                                .requestMatchers(
                                        HttpMethod.POST,
                                        "/api/v1/me/minecraft/offline-identities/*/release")
                                .authenticated();
                        authorize
                                .requestMatchers(
                                        HttpMethod.GET,
                                        "/api/v1/me/minecraft/premium-identities/*",
                                        "/api/v1/me/minecraft/premium-unlink-operations/*")
                                .authenticated()
                                .requestMatchers(
                                        HttpMethod.POST,
                                        "/api/v1/me/minecraft/premium-identities/*/release")
                                .authenticated();
                        if (environment.getProperty(
                                "laslog.gateway.login.enabled", Boolean.class, false))
                            authorize
                                    .requestMatchers(
                                            HttpMethod.GET,
                                            "/api/v1/platform/minecraft/legacy-routes/*",
                                            "/api/v1/me/minecraft/legacy-route-operations/*")
                                    .authenticated()
                                    .requestMatchers(
                                            HttpMethod.POST,
                                            "/api/v1/platform/minecraft/legacy-routes/*/commands")
                                    .authenticated();
                        if (environment.getProperty("laslog.gateway.enabled", Boolean.class, false)
                                && environment.getProperty(
                                        "laslog.gateway.execution.enabled", Boolean.class, false))
                            authorize
                                    .requestMatchers(
                                            HttpMethod.GET,
                                            "/api/v1/platform/gateways/*/minecraft/connections",
                                            "/api/v1/platform/gateways/*/minecraft/connections/*",
                                            "/api/v1/me/minecraft/platform-connection-end-operations/*")
                                    .authenticated()
                                    .requestMatchers(
                                            HttpMethod.POST,
                                            "/api/v1/platform/gateways/*/minecraft/connections/*/end")
                                    .authenticated();
                        if (environment.getProperty(
                                "laslog.gateway.scoped-end.enabled", Boolean.class, false))
                            authorize
                                    .requestMatchers(
                                            HttpMethod.GET,
                                            "/api/v1/servers/*/connections/*/end-inspection",
                                            "/api/v1/servers/*/connection-end-operations/*")
                                    .authenticated()
                                    .requestMatchers(
                                            HttpMethod.POST, "/api/v1/servers/*/connections/*/end")
                                    .authenticated();
                        if (environment.getProperty(
                                "laslog.gateway.source.enabled", Boolean.class, false))
                            authorize
                                    .requestMatchers(
                                            HttpMethod.GET,
                                            "/api/v1/servers/*/connections/*/source")
                                    .authenticated()
                                    .requestMatchers(
                                            HttpMethod.POST,
                                            "/api/v1/platform/minecraft/connections/*/source-investigations")
                                    .authenticated();
                        if (environment.getProperty("laslog.gateway.enabled", Boolean.class, false))
                            authorize
                                    .requestMatchers(
                                            HttpMethod.GET, "/api/v1/admin/gateways/*/endpoints")
                                    .authenticated()
                                    .requestMatchers(
                                            HttpMethod.PUT,
                                            "/api/v1/admin/gateways/*/endpoints/*/binding")
                                    .authenticated();
                        if (environment.getProperty(
                                "laslog.gateway.binding.enabled", Boolean.class, false))
                            authorize
                                    .requestMatchers(
                                            HttpMethod.POST,
                                            "/api/v1/minecraft/challenges/inspect",
                                            "/api/v1/minecraft/challenges/confirm")
                                    .authenticated();
                        if (environment.getProperty(
                                "laslog.gateway.enabled", Boolean.class, false)) {
                            authorize
                                    .requestMatchers(
                                            HttpMethod.GET,
                                            "/api/v1/admin/gateways",
                                            "/api/v1/admin/gateways/*",
                                            "/api/v1/admin/servers/*/gateway-bindings")
                                    .authenticated()
                                    .requestMatchers(
                                            HttpMethod.POST,
                                            "/api/v1/admin/gateways",
                                            "/api/v1/admin/gateways/*/credentials/rotate",
                                            "/api/v1/admin/gateways/*/revoke")
                                    .authenticated()
                                    .requestMatchers(
                                            HttpMethod.PUT, "/api/v1/admin/gateways/*/servers")
                                    .authenticated();
                        }
                        authorize
                                .requestMatchers(
                                        HttpMethod.GET,
                                        "/api/v1/servers/*/lifecycle-history",
                                        "/api/v1/servers/*/archive-impact")
                                .authenticated()
                                .requestMatchers(
                                        HttpMethod.POST,
                                        "/api/v1/servers/*/archive",
                                        "/api/v1/servers/*/restore")
                                .authenticated();
                        authorize
                                .requestMatchers(
                                        HttpMethod.GET,
                                        "/api/v1/servers/*/bans/me",
                                        "/api/v1/servers/*/bans/targets/*",
                                        "/api/v1/servers/*/bans/targets/*/impact",
                                        "/api/v1/servers/*/bans/*",
                                        "/api/v1/servers/*/bans/*/appeals/me",
                                        "/api/v1/servers/*/appeals/review-queue",
                                        "/api/v1/servers/*/appeals/*",
                                        "/api/v1/servers/*/appeals/*/me")
                                .authenticated()
                                .requestMatchers(
                                        HttpMethod.POST,
                                        "/api/v1/servers/*/bans",
                                        "/api/v1/servers/*/bans/*/lift",
                                        "/api/v1/servers/*/bans/*/appeals",
                                        "/api/v1/servers/*/appeals/*/withdraw",
                                        "/api/v1/servers/*/appeals/*/review")
                                .authenticated();
                        authorize
                                .requestMatchers(
                                        HttpMethod.POST,
                                        "/api/v1/servers/*/entitlements/*/renewals")
                                .authenticated();
                        authorize
                                .requestMatchers(
                                        HttpMethod.GET,
                                        "/api/v1/servers/*/execution",
                                        "/api/v1/servers/*/bans/*/execution",
                                        "/api/v1/servers/*/bans/*/execution/me",
                                        "/api/v1/admin/platform-access/*/execution",
                                        "/api/v1/admin/visitor-assignments/*/execution",
                                        "/api/v1/admin/visitor-assignments/*/revoke-impact",
                                        "/api/v1/me/visitor-assignments/*/execution",
                                        "/api/v1/admin/gateways/*/execution")
                                .authenticated();
                        authorize
                                .requestMatchers(
                                        HttpMethod.GET,
                                        "/api/v1/servers/*/entitlements/*/extensions",
                                        "/api/v1/servers/*/entitlements/*/extensions/me",
                                        "/api/v1/admin/servers/*/cooldowns/targets/*")
                                .authenticated()
                                .requestMatchers(
                                        HttpMethod.POST,
                                        "/api/v1/servers/*/entitlements/*/extend",
                                        "/api/v1/admin/servers/*/cooldowns/targets/*/end")
                                .authenticated();
                        authorize
                                .requestMatchers(
                                        HttpMethod.GET,
                                        "/api/v1/servers/*/entitlements/targets/*",
                                        "/api/v1/servers/*/entitlements/*",
                                        "/api/v1/servers/*/entitlements/*/me",
                                        "/api/v1/servers/*/entitlements/*/removal-impact",
                                        "/api/v1/servers/*/entitlements/*/execution",
                                        "/api/v1/servers/*/entitlements/*/execution/me")
                                .authenticated()
                                .requestMatchers(
                                        HttpMethod.POST,
                                        "/api/v1/servers/*/entitlements",
                                        "/api/v1/servers/*/entitlements/*/remove",
                                        "/api/v1/servers/*/entitlements/*/surrender")
                                .authenticated();
                        authorize
                                .requestMatchers(
                                        HttpMethod.GET,
                                        "/api/v1/servers/*/applications/review-queue",
                                        "/api/v1/servers/*/applications/*/review-preview",
                                        "/api/v1/servers/*/entitlements/me")
                                .authenticated()
                                .requestMatchers(
                                        HttpMethod.POST, "/api/v1/servers/*/applications/*/review")
                                .authenticated();
                        authorize
                                .requestMatchers(
                                        HttpMethod.GET,
                                        "/api/v1/servers/*/applications/me",
                                        "/api/v1/servers/*/applications/*")
                                .authenticated()
                                .requestMatchers(
                                        HttpMethod.POST,
                                        "/api/v1/servers/*/applications",
                                        "/api/v1/servers/*/applications/*/withdraw")
                                .authenticated()
                                .requestMatchers(HttpMethod.PUT, "/api/v1/servers/*/intake")
                                .authenticated();
                        authorize
                                .requestMatchers(
                                        HttpMethod.GET,
                                        "/api/v1/servers/available",
                                        "/api/v1/me/server-access",
                                        "/api/v1/servers/*/preview",
                                        "/api/v1/servers/*/presentation",
                                        "/api/v1/servers/*/rule-acceptance")
                                .authenticated()
                                .requestMatchers(
                                        HttpMethod.POST, "/api/v1/servers/*/rule-acceptance")
                                .authenticated();
                        authorize
                                .requestMatchers(
                                        HttpMethod.GET,
                                        "/api/v1/manage/servers",
                                        "/api/v1/manage/servers/applications",
                                        "/api/v1/manage/servers/appeals",
                                        "/api/v1/manage/servers/bans",
                                        "/api/v1/manage/servers/administrators",
                                        "/api/v1/manage/servers/entitlements",
                                        "/api/v1/servers",
                                        "/api/v1/servers/*",
                                        "/api/v1/servers/*/administrators",
                                        "/api/v1/manage/servers",
                                        "/api/v1/manage/servers/administrators",
                                        "/api/v1/manage/servers/applications",
                                        "/api/v1/manage/servers/appeals",
                                        "/api/v1/manage/servers/bans",
                                        "/api/v1/manage/servers/entitlements")
                                .authenticated()
                                .requestMatchers(
                                        HttpMethod.POST,
                                        "/api/v1/servers",
                                        "/api/v1/servers/*/rules",
                                        "/api/v1/servers/*/administrators",
                                        "/api/v1/servers/*/administrators/*/revoke")
                                .authenticated()
                                .requestMatchers(
                                        HttpMethod.PUT,
                                        "/api/v1/servers/*",
                                        "/api/v1/servers/*/presentation",
                                        "/api/v1/servers/*/resources")
                                .authenticated();
                        authorize
                                .requestMatchers(
                                        HttpMethod.GET, "/api/v1/authorization/capabilities")
                                .authenticated()
                                .requestMatchers(
                                        HttpMethod.POST,
                                        "/api/v1/me/authorization/explain",
                                        "/api/v1/admin/authorization/explain")
                                .authenticated();
                        if (environment.getProperty(
                                "laslog.sso.reconciliation.enabled", Boolean.class, false))
                            authorize
                                    .requestMatchers(
                                            HttpMethod.GET,
                                            "/api/v1/admin/sso-reconciliation/status")
                                    .authenticated();
                        authorize
                                .requestMatchers(
                                        HttpMethod.GET,
                                        "/api/v1/entry-state",
                                        "/api/v1/overview/home",
                                        "/api/v1/overview/management",
                                        "/api/v1/me/action-items",
                                        "/api/v1/admin/invitations",
                                        "/api/v1/admin/invitations/*",
                                        "/api/v1/admin/invitations/*/redemptions")
                                .authenticated()
                                .requestMatchers(HttpMethod.POST, "/api/v1/overview/search")
                                .authenticated()
                                .requestMatchers(
                                        HttpMethod.GET,
                                        "/api/v1/admin/administrators",
                                        "/api/v1/admin/administrators/targets/*")
                                .authenticated()
                                .requestMatchers(
                                        HttpMethod.POST,
                                        "/api/v1/admin/administrators/*/assignment")
                                .authenticated()
                                .requestMatchers(
                                        HttpMethod.GET, "/api/v1/admin/platform-access/*/impact")
                                .authenticated()
                                .requestMatchers(HttpMethod.POST, "/api/v1/admin/platform-access/*")
                                .authenticated()
                                .requestMatchers(
                                        HttpMethod.GET,
                                        "/api/v1/me/notifications",
                                        "/api/v1/me/notifications/unread-count",
                                        "/api/v1/me/notifications/*/context")
                                .authenticated()
                                .requestMatchers(
                                        HttpMethod.GET, "/api/v1/me/notification-preferences")
                                .authenticated()
                                .requestMatchers(
                                        HttpMethod.GET,
                                        "/api/v1/admin/retention/status",
                                        "/api/v1/admin/operations/status",
                                        "/api/v1/admin/audit/events",
                                        "/api/v1/admin/audit/events/*")
                                .authenticated()
                                .requestMatchers(HttpMethod.POST, "/api/v1/admin/audit/export")
                                .authenticated()
                                .requestMatchers(
                                        HttpMethod.GET,
                                        "/api/v1/servers/*/deletion",
                                        "/api/v1/servers/*/deletion-history",
                                        "/api/v1/servers/*/deletion-impact")
                                .authenticated()
                                .requestMatchers(HttpMethod.POST, "/api/v1/servers/*/deletion")
                                .authenticated()
                                .requestMatchers(
                                        HttpMethod.PUT, "/api/v1/me/notification-preferences")
                                .authenticated()
                                .requestMatchers(
                                        HttpMethod.GET,
                                        "/api/v1/me/profile",
                                        "/api/v1/me/profile/avatar",
                                        "/api/v1/profiles/*",
                                        "/api/v1/profiles/*/avatar",
                                        "/api/v1/profiles/*/community-summary",
                                        "/api/v1/profiles/*/projects")
                                .authenticated()
                                .requestMatchers(
                                        HttpMethod.GET,
                                        "/api/v1/visitor-capabilities",
                                        "/api/v1/me/visitor-assignments",
                                        "/api/v1/admin/visitor-assignments",
                                        "/api/v1/admin/visitor-assignments/targets/*")
                                .authenticated()
                                .requestMatchers(
                                        HttpMethod.POST,
                                        "/api/v1/admin/visitor-assignments",
                                        "/api/v1/admin/visitor-assignments/*/revoke")
                                .authenticated()
                                .requestMatchers(
                                        HttpMethod.PUT, "/api/v1/admin/visitor-assignments/*")
                                .authenticated()
                                .requestMatchers(
                                        HttpMethod.PUT,
                                        "/api/v1/me/profile",
                                        "/api/v1/me/profile/contact",
                                        "/api/v1/me/profile/avatar")
                                .authenticated()
                                .requestMatchers(HttpMethod.DELETE, "/api/v1/me/profile/avatar")
                                .authenticated()
                                .requestMatchers(HttpMethod.POST, "/api/v1/admin/members/*/contact")
                                .authenticated()
                                .requestMatchers(
                                        HttpMethod.GET,
                                        "/api/v1/admin/notifications/status",
                                        "/api/v1/admin/notifications/diagnostics",
                                        "/api/v1/admin/storage/summary",
                                        "/api/v1/admin/storage/resources",
                                        "/api/v1/admin/storage/resources/*/*")
                                .authenticated()
                                .requestMatchers(
                                        HttpMethod.POST,
                                        "/api/v1/me/notifications/*/read",
                                        "/api/v1/me/notifications/read-all")
                                .authenticated()
                                .requestMatchers(
                                        HttpMethod.GET,
                                        "/api/v1/host-claims/*",
                                        "/api/v1/recovery/*/administrators",
                                        "/api/v1/recovery/*/audit",
                                        "/api/v1/recovery/*/operation")
                                .authenticated()
                                .requestMatchers(
                                        HttpMethod.POST,
                                        "/api/v1/invitations/inspect",
                                        "/api/v1/invitations/redeem",
                                        "/api/v1/admin/invitations",
                                        "/api/v1/admin/invitations/*/revoke",
                                        "/api/v1/host-claims/bind",
                                        "/api/v1/host-claims/*/activate",
                                        "/api/v1/recovery/*/operations",
                                        "/api/v1/recovery/operations/*/apply")
                                .authenticated();
                    }
                    authorize
                            .requestMatchers(
                                    HttpMethod.GET,
                                    "/api/v1/announcements/*/content",
                                    "/api/v1/polls/*/content",
                                    "/api/v1/works/*/content",
                                    "/api/v1/announcements/*/publication-mentions",
                                    "/api/v1/polls/*/publication-mentions",
                                    "/api/v1/works/*/publication-mentions",
                                    "/api/v1/announcements/*/referenced-by",
                                    "/api/v1/polls/*/referenced-by",
                                    "/api/v1/works/*/referenced-by",
                                    "/api/v1/projects/*/referenced-by",
                                    "/api/v1/profiles/*/referenced-by",
                                    "/api/v1/servers/*/referenced-by",
                                    "/api/v1/projects/*/tasks/*/referenced-by",
                                    "/api/v1/projects/*/progress/stages/*/referenced-by",
                                    "/api/v1/projects/*/tasks/*/content",
                                    "/api/v1/projects/*/progress/stages/*/content",
                                    "/api/v1/projects/*/media/description")
                            .authenticated()
                            .requestMatchers(
                                    HttpMethod.POST,
                                    "/api/v1/announcements/*/reference-targets",
                                    "/api/v1/polls/*/reference-targets",
                                    "/api/v1/works/*/reference-targets",
                                    "/api/v1/projects/*/media/description/reference-targets",
                                    "/api/v1/projects/*/tasks/reference-targets",
                                    "/api/v1/projects/*/tasks/*/reference-targets",
                                    "/api/v1/projects/*/progress/stages/reference-targets",
                                    "/api/v1/projects/*/progress/stages/*/reference-targets")
                            .authenticated();
                    authorize.anyRequest().denyAll();
                });
        http.requestCache(cache -> cache.requestCache(new NullRequestCache()));
        http.exceptionHandling(
                exceptions ->
                        exceptions
                                .authenticationEntryPoint(
                                        (request, response, exception) ->
                                                errors.write(
                                                        request,
                                                        response,
                                                        ApiErrorCode.AUTHENTICATION_REQUIRED))
                                .accessDeniedHandler(
                                        (request, response, exception) ->
                                                errors.write(
                                                        request,
                                                        response,
                                                        exception instanceof CsrfException
                                                                ? ApiErrorCode.CSRF_INVALID
                                                                : ApiErrorCode.ACCESS_DENIED)));
        var returns =
                new LasSsoReturnToSuccessHandler(
                        (request, response, authentication) -> {
                            response.setHeader("Cache-Control", "no-store");
                            response.sendRedirect(policy.defaultReturnUri());
                        });
        var initialFence =
                new InitialAuthorizationFence(
                        clients, policy.issuer().toString(), policy.clientId(), initialAccess);
        sdk.configure(
                http,
                (request, response, authentication) -> {
                    var gate = entryGuard.getIfAvailable();
                    if (gate != null) {
                        try {
                            gate.verify(request, authentication);
                        } catch (RuntimeException rejected) {
                            try {
                                clients.removeAuthorizedClient(
                                        "las-sso", authentication, request, response);
                            } finally {
                                org.springframework.security.core.context.SecurityContextHolder
                                        .clearContext();
                            }
                            ApiErrorCode code =
                                    rejected instanceof org.las.log.api.ApiException denied
                                            ? denied.code()
                                            : ApiErrorCode.SSO_STATE_UNAVAILABLE;
                            authFailures.handleCallbackStageError(
                                    request,
                                    response,
                                    BrowserAuthFailureHandler.Stage.ENTRY_GUARD,
                                    code.name(),
                                    code,
                                    reauth.isCallback(request));
                            return;
                        }
                    }
                    if (reauth.isCallback(request)) {
                        reauth.complete(request);
                        response.setHeader("Cache-Control", "no-store");
                        response.sendRedirect(reauth.returnPath(request));
                    } else {
                        try {
                            var invitationService = deferredInvitations.getIfAvailable();
                            if (invitationService != null
                                    && authentication
                                            instanceof
                                            org.springframework.security.oauth2.client
                                                            .authentication
                                                            .OAuth2AuthenticationToken
                                                    oauth
                                    && oauth.getPrincipal()
                                            instanceof
                                            org.springframework.security.oauth2.core.oidc.user
                                                            .OidcUser
                                                    user) {
                                var login = clients.currentLogin(authentication, request);
                                invitationService.wakeAfterLogin(
                                        user.getIssuer().toString(),
                                        java.util.UUID.fromString(user.getSubject()),
                                        login);
                            }
                        } catch (RuntimeException unavailable) {
                            org.slf4j.LoggerFactory.getLogger(BffRuntimeConfiguration.class)
                                    .warn("Invitation wake unavailable after browser login");
                        }
                        returns.onAuthenticationSuccess(request, response, authentication);
                    }
                },
                builder -> {
                    reauth.customize(builder);
                    initialFence.customize(builder);
                    persistence.customize(builder);
                });
        http.csrf(csrf -> csrf.csrfTokenRepository(new HttpSessionCsrfTokenRepository()));
        http.addFilterBefore(persistence.responseFilter(), CsrfFilter.class);
        http.addFilterBefore(
                new BrowserBoundaryFilter(policy, errors, persistence), CsrfFilter.class);
        http.addFilterBefore(
                codeCustody,
                org.springframework.security.oauth2.client.web.OAuth2LoginAuthenticationFilter
                        .class);
        http.addFilterBefore(
                new PasswordCallbackFilter(reauth, errors, authFailures),
                org.springframework.security.oauth2.client.web
                        .OAuth2AuthorizationRequestRedirectFilter.class);
        var onboardingGate = entryGuard.getIfAvailable();
        if (onboardingGate != null) {
            http.addFilterBefore(onboardingGate.browserFilter(errors), AuthorizationFilter.class);
        }
        http.addFilterAfter(new BrowserLoginContextFilter(clients), AuthorizationFilter.class);
        http.logout(
                logout ->
                        logout.logoutSuccessHandler(
                                (request, response, authentication) -> {
                                    response.setHeader("Cache-Control", "no-store");
                                    response.setStatus(303);
                                    response.setHeader("Location", policy.logoutSuccessUri());
                                }));
        http.oauth2Login(
                login -> {
                    login.addObjectPostProcessor(
                            new ObjectPostProcessor<OAuth2AuthorizationRequestRedirectFilter>() {
                                @Override
                                public <O extends OAuth2AuthorizationRequestRedirectFilter>
                                        O postProcess(O filter) {
                                    filter.setAuthenticationFailureHandler(
                                            (request, response, exception) -> {
                                                if (!request.getRequestURI()
                                                        .equals(
                                                                request.getContextPath()
                                                                        + "/oauth2/authorization/las-sso")) {
                                                    response.sendError(
                                                            HttpServletResponse
                                                                    .SC_INTERNAL_SERVER_ERROR);
                                                    return;
                                                }
                                                // Handle directly; a servlet ERROR dispatch would
                                                // hit denyAll.
                                                authFailures.handleInitiation(
                                                        request, response, exception);
                                            });
                                    return filter;
                                }
                            });
                    login.addObjectPostProcessor(
                            new org.springframework.security.config.ObjectPostProcessor<
                                    org.springframework.security.oauth2.client.web
                                            .OAuth2LoginAuthenticationFilter>() {
                                @Override
                                public <
                                                O extends
                                                        org.springframework.security.oauth2.client
                                                                        .web
                                                                        .OAuth2LoginAuthenticationFilter>
                                        O postProcess(O filter) {
                                    filter.setAuthenticationResultConverter(
                                            verified -> {
                                                initialFence.verified(verified);
                                                persistence.verified(verified);
                                                return reauth.convert(verified);
                                            });
                                    return filter;
                                }
                            });
                    login.tokenEndpoint(token -> token.accessTokenResponseClient(codeTokens))
                            .failureHandler(
                                    (request, response, exception) -> {
                                        boolean passwordCallback = reauth.isCallback(request);
                                        reauth.failed(request, response);
                                        authFailures.handleCallbackFailure(
                                                request, response, exception, passwordCallback);
                                    });
                });
        return http.build();
    }
}
