package org.las.log.identity.bff;

import java.util.Map;
import jakarta.servlet.http.HttpServletResponse;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiErrorWriter;
import org.las.log.api.ApiException;
import org.las.log.api.RequestIdFilter;
import org.las.log.identity.session.SecurityStateException;
import org.las.log.identity.session.SessionTokenCustody;
import org.las.log.identity.session.sdk.BoundedRefreshTokenResponseClient;
import org.las.log.identity.session.sdk.CustodyAuthorizedClientRefresher;
import org.las.log.identity.session.sdk.CustodyAuthorizedClientRepository;
import org.las.log.identity.session.sdk.CustodyBackChannelSessionStore;
import org.las.log.identity.session.sdk.CustodyLogoutReplayStore;
import org.las.log.identity.session.sdk.CustodyRevocationTaskSink;
import org.las.log.identity.session.sdk.CustodyRevocationWorker;
import org.las.log.identity.session.sdk.CustodySessionAdapterProperties;
import org.las.log.identity.session.sdk.FixedSdkConfigurationImport;
import org.las.sso.client.LasSsoClientErrorHandler;
import org.las.sso.client.LasSsoClientProperties;
import org.las.sso.client.LasSsoReturnToSuccessHandler;
import org.las.sso.client.LasSsoSecurityConfigurer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.web.server.Cookie;
import org.springframework.boot.web.server.autoconfigure.ServerProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.TransientDataAccessException;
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
import org.springframework.http.HttpMethod;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;
import org.springframework.security.web.savedrequest.NullRequestCache;
import org.springframework.transaction.CannotCreateTransactionException;

/** Explicit artifact + explicit enabled configuration. No default SDK chain or domain grants. */
@Configuration(proxyBeanMethods = false)
@EnableWebSecurity
@EnableConfigurationProperties(BffProperties.class)
@ConditionalOnProperty(prefix = "laslog.bff", name = "enabled", havingValue = "true")
@Import({CsrfController.class, PasswordReauthenticationController.class, FixedSdkConfigurationImport.class})
public class BffRuntimeConfiguration {
    private static final Logger LOGGER = LoggerFactory.getLogger(BffRuntimeConfiguration.class);

    private final org.las.log.time.TimeAuthority time;
    public BffRuntimeConfiguration(org.las.log.time.TimeAuthority time) { this.time=time; }
    @Bean org.las.log.identity.session.PasswordEvidenceCustody bffPasswordEvidence(SessionTokenCustody sessions,
            org.las.log.identity.session.infrastructure.persistence.PasswordEvidenceMapper mapper) {
        return new org.las.log.identity.session.PasswordEvidenceCustody(sessions,mapper,time);
    }
    @Bean PasswordReauthentication bffPasswordReauthentication(CustodyAuthorizedClientRepository clients,
            org.las.log.identity.session.PasswordEvidenceCustody evidence) {
        return new PasswordReauthentication(clients, evidence);
    }
    @Bean BoundedJwksClient bffKeys(BffProperties policy) { return new BoundedJwksClient(policy); }
    @Bean JwtDecoderFactory<ClientRegistration> bffIdTokenDecoders(BoundedJwksClient keys) {
        return BffTokenDecoders.idTokens(keys);
    }
    @Bean(name = "lasSsoLogoutTokenDecoder") JwtDecoder bffLogoutDecoder(
            BffProperties policy, BoundedJwksClient keys) {
        return BffTokenDecoders.logout(policy, keys);
    }
    @Bean AuthorizationResultCustody bffCodeCustody(org.las.log.identity.session.SecurityStateProperties keys,
            org.las.sso.client.LasSsoRevocationTaskSink sink) {
        return new AuthorizationResultCustody(keys, sink);
    }
    @Bean org.springframework.boot.web.servlet.FilterRegistrationBean<AuthorizationResultCustody> bffCodeCustodyRegistration(AuthorizationResultCustody custody) {
        var registration = new org.springframework.boot.web.servlet.FilterRegistrationBean<>(custody);
        registration.setEnabled(false); // belongs inside the security chain, never also servlet-global
        return registration;
    }
    @Bean BoundedAuthorizationCodeClient bffCodeTokens(BoundedRefreshTokenResponseClient transport, AuthorizationResultCustody custody) {
        return new BoundedAuthorizationCodeClient(transport, custody);
    }
    @Bean ClientRegistrationRepository bffRegistrations(BffProperties policy) {
        return new InMemoryClientRegistrationRepository(ClientRegistration.withRegistrationId("las-sso")
                .clientId(policy.clientId()).clientSecret(policy.clientSecret())
                .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .redirectUri(policy.callback()).authorizationUri(policy.authorizationUri().toString())
                .tokenUri(policy.tokenUri().toString()).jwkSetUri(policy.jwkSetUri().toString())
                .issuerUri(policy.issuer().toString()).scope(policy.scopes()).userNameAttributeName("sub")
                .providerConfigurationMetadata(Map.of("end_session_endpoint", policy.endSessionUri().toString(),
                        "revocation_endpoint", policy.revocationUri().toString())).build());
    }
    @Bean(name = "las.sso.client-org.las.sso.client.LasSsoClientProperties")
    LasSsoClientProperties bffSdkPolicy(BffProperties policy, CustodySessionAdapterProperties sessions) {
        return new LasSsoClientProperties("las-sso", policy.refreshBeforeExpiry(), policy.logoutCallback(),
                "/signed-out", policy.logoutStateTtl(), "__Host-laslog_session", sessions.absoluteLifetime());
    }
    @Bean LasSsoClientErrorHandler bffSdkErrors(ApiErrorWriter errors) {
        return (request, response, failure) -> errors.write(request, response,
                failure == LasSsoClientErrorHandler.Failure.SESSION_EXPIRED || CustodyAuthorizedClientRepository.confirmedEnded(request) ? ApiErrorCode.SESSION_EXPIRED
                        : ApiErrorCode.AUTHENTICATION_STATE_UNAVAILABLE);
    }
    @Bean SecurityWorkScheduler bffSecurityWork(CustodyRevocationWorker worker, BffProperties policy,
            AuthorizationResultCustody code) {
        return new SecurityWorkScheduler(worker, policy, () -> code.recover(policy.workerBatch()));
    }
    @Bean BrowserSecurityCleanupScheduler bffBrowserCleanup(CustodyAuthorizedClientRepository clients,BffProperties policy) {
        return new BrowserSecurityCleanupScheduler(()->clients.invalidateEndedBindings(policy.workerBatch()),policy.workerInterval());
    }
    @Bean SecurityFilterChain bffChain(HttpSecurity http, LasSsoSecurityConfigurer sdk, ApiErrorWriter errors,
            BffProperties policy, SessionTokenCustody custody, CustodyAuthorizedClientRepository clients,
            CustodyAuthorizedClientRefresher refresh, CustodyBackChannelSessionStore sessions,
            CustodyLogoutReplayStore replay, CustodyRevocationTaskSink sink, BoundedAuthorizationCodeClient codeTokens,
            ServerProperties server, AuthorizationResultCustody codeCustody, PasswordReauthentication reauth,
            org.springframework.core.env.Environment environment,
            org.springframework.beans.factory.ObjectProvider<org.las.log.identity.access.SsoAccessObservationService> initialAccess,
            org.springframework.beans.factory.ObjectProvider<org.las.log.platform.entry.EntrySessionGuard> entryGuard) throws Exception {
        // Required concrete durable adapters: partial/default in-memory runtime cannot start.
        var cookie = server.getServlet().getSession().getCookie();
        if (!"__Host-laslog_session".equals(cookie.getName()) || !Boolean.TRUE.equals(cookie.getSecure())
                || !Boolean.TRUE.equals(cookie.getHttpOnly()) || cookie.getDomain() != null
                || !"/".equals(cookie.getPath()) || cookie.getSameSite() != Cookie.SameSite.LAX
                || (server.getServlet().getContextPath() != null && !server.getServlet().getContextPath().isEmpty())) {
            throw new IllegalStateException("BFF requires its host-scoped Secure HttpOnly session cookie");
        }
        http.authorizeHttpRequests(authorize -> {
            authorize
                .requestMatchers("/actuator/health/liveness", "/actuator/health/readiness").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/auth/login", "/api/auth/session",
                        "/api/auth/csrf", "/oauth2/authorization/las-sso", "/login/oauth2/code/las-sso", "/logged-out").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/auth/logout/global").authenticated()
                .requestMatchers(HttpMethod.POST, "/api/auth/reauthenticate").authenticated()
                .requestMatchers(HttpMethod.GET, "/api/auth/recent-password").authenticated()
                .requestMatchers(HttpMethod.POST, "/internal/oidc/backchannel-logout").permitAll();
            if(environment.getProperty("laslog.onboarding.enabled",Boolean.class,false)) {
                authorize.requestMatchers(HttpMethod.GET,"/api/v1/polls/*/files","/api/v1/polls/*/files/*/content").authenticated().requestMatchers(HttpMethod.HEAD,"/api/v1/polls/*/files/*/content").authenticated().requestMatchers(HttpMethod.POST,"/api/v1/polls/*/files").authenticated();
                authorize.requestMatchers(HttpMethod.POST,"/api/v1/platform/polls/*/investigations","/api/v1/platform/announcements/*/investigations","/api/v1/platform/announcements/*/investigations/files/*/content").authenticated();
                authorize.requestMatchers(HttpMethod.GET,"/api/v1/me/poll-operations/*","/api/v1/polls","/api/v1/polls/*","/api/v1/polls/*/ballots/self","/api/v1/polls/*/ballots/named","/api/v1/polls/*/results").authenticated()
                    .requestMatchers(HttpMethod.POST,"/api/v1/polls","/api/v1/polls/*/commands","/api/v1/polls/*/ballots","/api/v1/platform/poll-interventions","/api/v1/platform/polls/*/interventions/commands","/api/v1/platform/polls/*/interventions/files").authenticated()
                    .requestMatchers(HttpMethod.PUT,"/api/v1/polls/*/draft","/api/v1/platform/polls/*/interventions/draft").authenticated()
                    .requestMatchers(HttpMethod.DELETE,"/api/v1/polls/*/draft","/api/v1/polls/*/files/*","/api/v1/platform/polls/*/interventions/draft","/api/v1/platform/polls/*/interventions/files/*").authenticated();
                authorize.requestMatchers(HttpMethod.GET,"/api/v1/me/pending-decisions").authenticated();
                authorize.requestMatchers(HttpMethod.GET,"/api/v1/polls/*/authority").authenticated();
                authorize.requestMatchers(HttpMethod.POST,"/api/v1/platform/announcement-interventions","/api/v1/platform/announcements/*/interventions/files").authenticated()
                    .requestMatchers(HttpMethod.PUT,"/api/v1/platform/announcements/*/interventions/pin","/api/v1/platform/announcements/*/interventions/draft/files").authenticated()
                    .requestMatchers(HttpMethod.DELETE,"/api/v1/platform/announcements/*/interventions/draft").authenticated();
                authorize.requestMatchers(HttpMethod.GET,"/api/v1/announcements/*/acknowledgements/self").authenticated()
                    .requestMatchers(HttpMethod.DELETE,"/api/v1/announcements/*/draft").authenticated()
                    .requestMatchers(HttpMethod.PUT,"/api/v1/announcements/*/draft/files").authenticated();
                authorize.requestMatchers(HttpMethod.POST,"/api/v1/platform/announcements/*/interventions/commands").authenticated();
                authorize.requestMatchers(HttpMethod.GET,"/api/v1/announcements/*/acknowledgements").authenticated();
                authorize.requestMatchers(HttpMethod.GET,"/api/v1/announcements","/api/v1/announcements/*","/api/v1/announcements/*/draft","/api/v1/announcements/*/authority","/api/v1/announcements/*/files","/api/v1/announcements/*/files/*/content","/api/v1/me/announcement-operations/*").authenticated()
                    .requestMatchers(HttpMethod.HEAD,"/api/v1/announcements/*/files/*/content").authenticated()
                    .requestMatchers(HttpMethod.POST,"/api/v1/announcements","/api/v1/announcements/*/commands","/api/v1/announcements/*/acknowledgements","/api/v1/announcements/*/files").authenticated()
                    .requestMatchers(HttpMethod.PUT,"/api/v1/announcements/*/pin").authenticated();
                authorize.requestMatchers(HttpMethod.GET,"/api/v1/works","/api/v1/works/*","/api/v1/works/*/authority","/api/v1/works/*/files","/api/v1/works/*/files/summary","/api/v1/works/*/files/*","/api/v1/works/*/files/*/content","/api/v1/works/*/attributions","/api/v1/works/*/attributions/*","/api/v1/works/*/attribution-targets","/api/v1/works/*/attribution-requests","/api/v1/works/*/attribution-requests/*","/api/v1/works/*/audit","/api/v1/works/*/deletion-requests/current","/api/v1/me/work-operations/by-key","/api/v1/me/work-operations/*","/api/v1/me/work-attribution-requests","/api/v1/me/work-attributions").authenticated()
                    .requestMatchers(HttpMethod.HEAD,"/api/v1/works/*/files/*/content").authenticated()
                    .requestMatchers(HttpMethod.POST,"/api/v1/works","/api/v1/works/*/files","/api/v1/works/*/file-uses","/api/v1/works/*/attribution-requests","/api/v1/works/*/attribution-requests/*/response","/api/v1/works/*/deletion-requests","/api/v1/works/*/deletion-requests/*/cancel","/api/v1/platform/projects/*/work-interventions","/api/v1/platform/works/*/interventions/files","/api/v1/platform/works/*/interventions/file-uses","/api/v1/platform/works/*/interventions/attribution-requests","/api/v1/platform/works/*/interventions/deletion-requests","/api/v1/platform/works/*/interventions/deletion-requests/*/cancel").authenticated()
                    .requestMatchers(HttpMethod.PUT,"/api/v1/works/*/content","/api/v1/works/*/lifecycle","/api/v1/works/*/visibility","/api/v1/works/*/visitor-admission","/api/v1/platform/works/*/interventions/content","/api/v1/platform/works/*/interventions/lifecycle","/api/v1/platform/works/*/interventions/visibility","/api/v1/platform/works/*/interventions/visitor-admission","/api/v1/platform/works/*/deletion-requests/*/hold").authenticated()
                    .requestMatchers(HttpMethod.DELETE,"/api/v1/works/*","/api/v1/works/*/files/*","/api/v1/works/*/attribution-requests/*","/api/v1/works/*/attributions/*","/api/v1/platform/works/*/interventions/files/*","/api/v1/platform/works/*/interventions/attribution-requests/*","/api/v1/platform/works/*/interventions/attributions/*","/api/v1/platform/works/*/interventions/draft").authenticated();
                authorize.requestMatchers(HttpMethod.GET,"/api/v1/me/browser-sessions","/api/v1/me/minecraft-identities").authenticated()
                    .requestMatchers(HttpMethod.POST,"/api/v1/me/browser-sessions/*/end").authenticated();
                authorize.requestMatchers(HttpMethod.GET,"/api/v1/me/minecraft/connections","/api/v1/me/minecraft/connections/*","/api/v1/servers/*/connections","/api/v1/servers/*/connections/*","/api/v1/servers/*/entitlements/targets").authenticated();
                authorize.requestMatchers(HttpMethod.POST,"/api/v1/me/minecraft/connections/*/end").authenticated()
                    .requestMatchers(HttpMethod.GET,"/api/v1/me/minecraft/connection-end-operations/*").authenticated();
                authorize.requestMatchers(HttpMethod.GET,"/api/v1/projects","/api/v1/projects/*/governance","/api/v1/projects/*/authority","/api/v1/projects/*/members").authenticated();
                authorize.requestMatchers(HttpMethod.GET,"/api/v1/projects/*").authenticated()
                    .requestMatchers(HttpMethod.POST,"/api/v1/projects").authenticated()
                    .requestMatchers(HttpMethod.PUT,"/api/v1/projects/*/profile","/api/v1/platform/projects/*/interventions/profile").authenticated();
                authorize.requestMatchers(HttpMethod.GET,"/api/v1/me/project-invitations","/api/v1/me/project-invitations/*","/api/v1/me/project-operations/by-key","/api/v1/me/project-operations/*","/api/v1/projects/*/member-invitations","/api/v1/projects/*/member-invitations/*","/api/v1/projects/*/member-targets","/api/v1/projects/*/membership-exit-impact","/api/v1/projects/*/members/*/removal-impact").authenticated()
                    .requestMatchers(HttpMethod.POST,"/api/v1/projects/*/member-invitations","/api/v1/me/project-invitations/*/response","/api/v1/projects/*/membership-exit").authenticated()
                    .requestMatchers(HttpMethod.DELETE,"/api/v1/projects/*/member-invitations/*","/api/v1/projects/*/members/*").authenticated();
                authorize.requestMatchers(HttpMethod.GET,"/api/v1/projects/*/capabilities","/api/v1/projects/*/roles","/api/v1/projects/*/roles/*","/api/v1/projects/*/administrator-role","/api/v1/projects/*/role-assignments","/api/v1/projects/*/role-assignments/*","/api/v1/projects/*/administrator-assignments","/api/v1/projects/*/administrator-assignments/*").authenticated()
                    .requestMatchers(HttpMethod.POST,"/api/v1/projects/*/roles","/api/v1/projects/*/role-assignments","/api/v1/projects/*/administrator-assignments").authenticated()
                    .requestMatchers(HttpMethod.PUT,"/api/v1/projects/*/roles/*","/api/v1/projects/*/administrator-role","/api/v1/projects/*/role-assignments/*","/api/v1/projects/*/administrator-assignments/*").authenticated()
                    .requestMatchers(HttpMethod.DELETE,"/api/v1/projects/*/roles/*","/api/v1/projects/*/role-assignments/*","/api/v1/projects/*/administrator-assignments/*").authenticated();
                authorize.requestMatchers(HttpMethod.GET,"/api/v1/projects/*/owners","/api/v1/projects/*/owner-proposals","/api/v1/projects/*/owner-proposals/*").authenticated()
                    .requestMatchers(HttpMethod.POST,"/api/v1/projects/*/owner-proposals","/api/v1/projects/*/owner-proposals/*/response","/api/v1/projects/*/owner-exit","/api/v1/platform/projects/*/interventions/owner-replacement","/api/v1/platform/projects/*/interventions/owner-removal").authenticated()
                    .requestMatchers(HttpMethod.DELETE,"/api/v1/projects/*/owner-proposals/*").authenticated();
                authorize.requestMatchers(HttpMethod.GET,"/api/v1/projects/*/visibility","/api/v1/projects/*/visitor-admission","/api/v1/platform/projects/*/suspension","/api/v1/me/project-creation","/api/v1/platform/principals/*/project-creation-restriction","/api/v1/projects/*/deletion","/api/v1/platform/projects/*/tombstone","/api/v1/projects/*/audit","/api/v1/projects/*/history").authenticated()
                    .requestMatchers(HttpMethod.PUT,"/api/v1/projects/*/visibility","/api/v1/projects/*/visitor-admission","/api/v1/platform/projects/*/suspension","/api/v1/platform/principals/*/project-creation-restriction").authenticated()
                    .requestMatchers(HttpMethod.POST,"/api/v1/projects/*/archive","/api/v1/projects/*/restore","/api/v1/projects/*/deletion","/api/v1/platform/projects/*/deletion/hold","/api/v1/platform/projects/*/interventions/visibility","/api/v1/platform/projects/*/interventions/visitor-admission","/api/v1/platform/projects/*/interventions/archive","/api/v1/platform/projects/*/interventions/restore","/api/v1/platform/projects/*/interventions/deletion").authenticated()
                    .requestMatchers(HttpMethod.DELETE,"/api/v1/projects/*/deletion","/api/v1/platform/projects/*/deletion/hold","/api/v1/platform/projects/*/interventions/deletion").authenticated();
                authorize.requestMatchers(HttpMethod.GET,"/api/v1/projects/*/role-assignment-targets").authenticated()
                    .requestMatchers(HttpMethod.POST,"/api/v1/platform/projects/*/interventions/member-invitations","/api/v1/platform/projects/*/interventions/roles","/api/v1/platform/projects/*/interventions/role-assignments","/api/v1/platform/projects/*/interventions/administrator-assignments").authenticated()
                    .requestMatchers(HttpMethod.PUT,"/api/v1/platform/projects/*/interventions/roles/*","/api/v1/platform/projects/*/interventions/administrator-role","/api/v1/platform/projects/*/interventions/role-assignments/*","/api/v1/platform/projects/*/interventions/administrator-assignments/*").authenticated()
                    .requestMatchers(HttpMethod.DELETE,"/api/v1/platform/projects/*/interventions/member-invitations/*","/api/v1/platform/projects/*/interventions/members/*","/api/v1/platform/projects/*/interventions/roles/*","/api/v1/platform/projects/*/interventions/role-assignments/*","/api/v1/platform/projects/*/interventions/administrator-assignments/*").authenticated();
                authorize.requestMatchers(HttpMethod.GET,"/api/v1/me/minecraft/offline-identities/*","/api/v1/me/minecraft/offline-unlink-operations/*").authenticated()
                    .requestMatchers(HttpMethod.POST,"/api/v1/me/minecraft/offline-identities/*/release").authenticated();
                authorize.requestMatchers(HttpMethod.GET,"/api/v1/me/minecraft/premium-identities/*","/api/v1/me/minecraft/premium-unlink-operations/*").authenticated()
                    .requestMatchers(HttpMethod.POST,"/api/v1/me/minecraft/premium-identities/*/release").authenticated();
                if(environment.getProperty("laslog.gateway.login.enabled",Boolean.class,false))authorize.requestMatchers(HttpMethod.GET,"/api/v1/platform/minecraft/legacy-routes/*","/api/v1/me/minecraft/legacy-route-operations/*").authenticated()
                    .requestMatchers(HttpMethod.POST,"/api/v1/platform/minecraft/legacy-routes/*/commands").authenticated();
                if(environment.getProperty("laslog.gateway.enabled",Boolean.class,false) && environment.getProperty("laslog.gateway.execution.enabled",Boolean.class,false))authorize.requestMatchers(HttpMethod.GET,"/api/v1/platform/gateways/*/minecraft/connections","/api/v1/platform/gateways/*/minecraft/connections/*","/api/v1/me/minecraft/platform-connection-end-operations/*").authenticated()
                    .requestMatchers(HttpMethod.POST,"/api/v1/platform/gateways/*/minecraft/connections/*/end").authenticated();
                if(environment.getProperty("laslog.gateway.scoped-end.enabled",Boolean.class,false))authorize.requestMatchers(HttpMethod.GET,"/api/v1/servers/*/connections/*/end-inspection","/api/v1/servers/*/connection-end-operations/*").authenticated().requestMatchers(HttpMethod.POST,"/api/v1/servers/*/connections/*/end").authenticated();
                if(environment.getProperty("laslog.gateway.source.enabled",Boolean.class,false))authorize.requestMatchers(HttpMethod.GET,"/api/v1/servers/*/connections/*/source").authenticated().requestMatchers(HttpMethod.POST,"/api/v1/platform/minecraft/connections/*/source-investigations").authenticated();
                if(environment.getProperty("laslog.gateway.enabled",Boolean.class,false))authorize.requestMatchers(HttpMethod.GET,"/api/v1/admin/gateways/*/endpoints").authenticated().requestMatchers(HttpMethod.PUT,"/api/v1/admin/gateways/*/endpoints/*/binding").authenticated();
                if(environment.getProperty("laslog.gateway.binding.enabled",Boolean.class,false))authorize.requestMatchers(HttpMethod.POST,"/api/v1/minecraft/challenges/inspect","/api/v1/minecraft/challenges/confirm").authenticated();
                if(environment.getProperty("laslog.gateway.enabled",Boolean.class,false)) {
                    authorize.requestMatchers(HttpMethod.GET,"/api/v1/admin/gateways","/api/v1/admin/gateways/*").authenticated()
                        .requestMatchers(HttpMethod.POST,"/api/v1/admin/gateways","/api/v1/admin/gateways/*/credentials/rotate","/api/v1/admin/gateways/*/revoke").authenticated()
                        .requestMatchers(HttpMethod.PUT,"/api/v1/admin/gateways/*/servers").authenticated();
                }
                authorize.requestMatchers(HttpMethod.GET,"/api/v1/servers/*/lifecycle-history").authenticated()
                    .requestMatchers(HttpMethod.POST,"/api/v1/servers/*/archive","/api/v1/servers/*/restore").authenticated();
                authorize.requestMatchers(HttpMethod.GET,"/api/v1/servers/*/bans/me","/api/v1/servers/*/bans/targets/*","/api/v1/servers/*/bans/*","/api/v1/servers/*/bans/*/appeals/me","/api/v1/servers/*/appeals/review-queue","/api/v1/servers/*/appeals/*","/api/v1/servers/*/appeals/*/me").authenticated()
                    .requestMatchers(HttpMethod.POST,"/api/v1/servers/*/bans","/api/v1/servers/*/bans/*/lift","/api/v1/servers/*/bans/*/appeals","/api/v1/servers/*/appeals/*/withdraw","/api/v1/servers/*/appeals/*/review").authenticated();
                authorize.requestMatchers(HttpMethod.POST,"/api/v1/servers/*/entitlements/*/renewals").authenticated();
                authorize.requestMatchers(HttpMethod.GET,"/api/v1/servers/*/execution","/api/v1/servers/*/bans/*/execution","/api/v1/servers/*/bans/*/execution/me","/api/v1/admin/platform-access/*/execution","/api/v1/admin/visitor-assignments/*/execution","/api/v1/me/visitor-assignments/*/execution","/api/v1/admin/gateways/*/execution").authenticated();
                authorize.requestMatchers(HttpMethod.GET,"/api/v1/servers/*/entitlements/*/extensions","/api/v1/servers/*/entitlements/*/extensions/me","/api/v1/admin/servers/*/cooldowns/targets/*").authenticated()
                    .requestMatchers(HttpMethod.POST,"/api/v1/servers/*/entitlements/*/extend","/api/v1/admin/servers/*/cooldowns/targets/*/end").authenticated();
                authorize.requestMatchers(HttpMethod.GET,"/api/v1/servers/*/entitlements/targets/*","/api/v1/servers/*/entitlements/*","/api/v1/servers/*/entitlements/*/me","/api/v1/servers/*/entitlements/*/execution","/api/v1/servers/*/entitlements/*/execution/me").authenticated()
                    .requestMatchers(HttpMethod.POST,"/api/v1/servers/*/entitlements","/api/v1/servers/*/entitlements/*/remove","/api/v1/servers/*/entitlements/*/surrender").authenticated();
                authorize.requestMatchers(HttpMethod.GET,"/api/v1/servers/*/applications/review-queue","/api/v1/servers/*/applications/*/review-preview","/api/v1/servers/*/entitlements/me").authenticated()
                    .requestMatchers(HttpMethod.POST,"/api/v1/servers/*/applications/*/review").authenticated();
                authorize.requestMatchers(HttpMethod.GET,"/api/v1/servers/*/applications/me","/api/v1/servers/*/applications/*").authenticated()
                    .requestMatchers(HttpMethod.POST,"/api/v1/servers/*/applications","/api/v1/servers/*/applications/*/withdraw").authenticated()
                    .requestMatchers(HttpMethod.PUT,"/api/v1/servers/*/intake").authenticated();
                authorize.requestMatchers(HttpMethod.GET,"/api/v1/servers/available","/api/v1/servers/*/preview","/api/v1/servers/*/rule-acceptance").authenticated()
                    .requestMatchers(HttpMethod.POST,"/api/v1/servers/*/rule-acceptance").authenticated();
                authorize.requestMatchers(HttpMethod.GET,"/api/v1/servers","/api/v1/servers/*","/api/v1/servers/*/administrators").authenticated()
                    .requestMatchers(HttpMethod.POST,"/api/v1/servers","/api/v1/servers/*/rules","/api/v1/servers/*/administrators","/api/v1/servers/*/administrators/*/revoke").authenticated()
                    .requestMatchers(HttpMethod.PUT,"/api/v1/servers/*","/api/v1/servers/*/resources").authenticated();
                authorize.requestMatchers(HttpMethod.GET,"/api/v1/authorization/capabilities").authenticated()
                    .requestMatchers(HttpMethod.POST,"/api/v1/me/authorization/explain","/api/v1/admin/authorization/explain").authenticated();
                if(environment.getProperty("laslog.sso-reconciliation.enabled",Boolean.class,false))
                    authorize.requestMatchers(HttpMethod.GET,"/api/v1/admin/sso-reconciliation/status").authenticated();
                authorize.requestMatchers(HttpMethod.GET,"/api/v1/entry-state","/api/v1/admin/invitations/*").authenticated()
                        .requestMatchers(HttpMethod.GET,"/api/v1/admin/administrators","/api/v1/admin/administrators/targets/*").authenticated()
                        .requestMatchers(HttpMethod.POST,"/api/v1/admin/administrators/*/assignment").authenticated()
                        .requestMatchers(HttpMethod.GET,"/api/v1/admin/platform-access/*/impact").authenticated()
                        .requestMatchers(HttpMethod.POST,"/api/v1/admin/platform-access/*").authenticated()
                        .requestMatchers(HttpMethod.GET,"/api/v1/me/notifications").authenticated()
                        .requestMatchers(HttpMethod.GET,"/api/v1/me/notification-preferences").authenticated()
                        .requestMatchers(HttpMethod.GET,"/api/v1/admin/retention/status").authenticated()
                        .requestMatchers(HttpMethod.POST,"/api/v1/admin/audit/export").authenticated()
                        .requestMatchers(HttpMethod.GET,"/api/v1/servers/*/deletion","/api/v1/servers/*/deletion-history").authenticated()
                        .requestMatchers(HttpMethod.POST,"/api/v1/servers/*/deletion").authenticated()
                        .requestMatchers(HttpMethod.PUT,"/api/v1/me/notification-preferences").authenticated()
                        .requestMatchers(HttpMethod.GET,"/api/v1/me/profile","/api/v1/me/profile/avatar","/api/v1/profiles/*","/api/v1/profiles/*/avatar").authenticated()
                        .requestMatchers(HttpMethod.GET,"/api/v1/visitor-capabilities","/api/v1/me/visitor-assignments","/api/v1/admin/visitor-assignments/targets/*").authenticated()
                        .requestMatchers(HttpMethod.POST,"/api/v1/admin/visitor-assignments","/api/v1/admin/visitor-assignments/*/revoke").authenticated()
                        .requestMatchers(HttpMethod.PUT,"/api/v1/admin/visitor-assignments/*").authenticated()
                        .requestMatchers(HttpMethod.PUT,"/api/v1/me/profile","/api/v1/me/profile/contact","/api/v1/me/profile/avatar").authenticated()
                        .requestMatchers(HttpMethod.DELETE,"/api/v1/me/profile/avatar").authenticated()
                        .requestMatchers(HttpMethod.POST,"/api/v1/admin/members/*/contact").authenticated()
                        .requestMatchers(HttpMethod.GET,"/api/v1/admin/notifications/status").authenticated()
                        .requestMatchers(HttpMethod.POST,"/api/v1/me/notifications/*/read").authenticated()
                        .requestMatchers(HttpMethod.GET,"/api/v1/host-claims/*","/api/v1/recovery/*/administrators","/api/v1/recovery/*/audit","/api/v1/recovery/*/operation").authenticated()
                        .requestMatchers(HttpMethod.POST,"/api/v1/invitations/inspect","/api/v1/invitations/redeem",
                                "/api/v1/admin/invitations","/api/v1/admin/invitations/*/revoke",
                                "/api/v1/host-claims/bind","/api/v1/host-claims/*/activate","/api/v1/recovery/*/operations","/api/v1/recovery/operations/*/apply").authenticated();
            }
            authorize.anyRequest().denyAll();
        });
        http.requestCache(cache -> cache.requestCache(new NullRequestCache()));
        http.exceptionHandling(exceptions -> exceptions
                .authenticationEntryPoint((request, response, exception) -> errors.write(request, response, ApiErrorCode.AUTHENTICATION_REQUIRED))
                .accessDeniedHandler((request, response, exception) -> errors.write(request, response,
                        exception instanceof CsrfException ? ApiErrorCode.CSRF_INVALID : ApiErrorCode.ACCESS_DENIED)));
        var returns = new LasSsoReturnToSuccessHandler((request, response, authentication) -> {
            response.setHeader("Cache-Control", "no-store");
            response.sendRedirect("/workspace");
        });
        var initialFence=new InitialAuthorizationFence(clients,policy.issuer().toString(),initialAccess);
        sdk.configure(http, (request, response, authentication) -> {
            var gate=entryGuard.getIfAvailable();
            if(gate!=null) {
                try{gate.verify(request,authentication);}
                catch(RuntimeException rejected) {
                    try{clients.removeAuthorizedClient("las-sso",authentication,request,response);}
                    finally{org.springframework.security.core.context.SecurityContextHolder.clearContext();}
                    errors.write(request,response,rejected instanceof org.las.log.api.ApiException denied?denied.code():ApiErrorCode.SSO_STATE_UNAVAILABLE);
                    return;
                }
            }
            if (reauth.isCallback(request)) {
                reauth.complete(request);
                response.setHeader("Cache-Control", "no-store");
                response.sendRedirect(reauth.returnPath(request));
            } else {
                codeCustody.accepted(request);
                returns.onAuthenticationSuccess(request, response, authentication);
            }
        }, builder->{reauth.customize(builder);initialFence.customize(builder);});
        http.csrf(csrf -> csrf.csrfTokenRepository(new HttpSessionCsrfTokenRepository()));
        http.addFilterBefore(new BrowserBoundaryFilter(policy, errors), CsrfFilter.class);
        http.addFilterBefore(codeCustody, org.springframework.security.oauth2.client.web.OAuth2LoginAuthenticationFilter.class);
        http.addFilterBefore(new PasswordCallbackFilter(reauth, errors), org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestRedirectFilter.class);
        var onboardingGate=entryGuard.getIfAvailable();
        if(onboardingGate!=null) {
            http.addFilterBefore(onboardingGate.browserFilter(errors),org.springframework.security.web.access.intercept.AuthorizationFilter.class);
        }
        http.logout(logout -> logout.logoutSuccessHandler((request, response, authentication) -> {
            response.setHeader("Cache-Control", "no-store");
            response.setStatus(303); response.setHeader("Location", "/signed-out");
        }));
        http.oauth2Login(login -> {
            login.authorizedClientRepository(new ReauthenticationClientRepository(clients, reauth));
            login.addObjectPostProcessor(new ObjectPostProcessor<OAuth2AuthorizationRequestRedirectFilter>() {
                @Override public <O extends OAuth2AuthorizationRequestRedirectFilter> O postProcess(O filter) {
                    filter.setAuthenticationFailureHandler((request, response, exception) -> {
                        if (!request.getRequestURI().equals(request.getContextPath() + "/oauth2/authorization/las-sso")) {
                            response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
                            return;
                        }
                        // Write the status directly; a servlet ERROR dispatch would hit denyAll.
                        Throwable cause = exception.getCause();
                        boolean unavailable = cause instanceof SecurityStateException
                                || cause instanceof DataAccessResourceFailureException
                                || cause instanceof TransientDataAccessException
                                || cause instanceof CannotCreateTransactionException
                                || cause instanceof ApiException api && (api.code() == ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE
                                        || api.code() == ApiErrorCode.AUTHENTICATION_STATE_UNAVAILABLE);
                        if (!unavailable) {
                            LOGGER.error("OAuth authorization initiation failed: requestId={}, failureType={}",
                                    RequestIdFilter.requestId(request), cause.getClass().getName());
                        }
                        errors.write(request, response, unavailable
                                ? ApiErrorCode.AUTHENTICATION_STATE_UNAVAILABLE : ApiErrorCode.INTERNAL_ERROR);
                    });
                    return filter;
                }
            });
            login.addObjectPostProcessor(new org.springframework.security.config.ObjectPostProcessor<org.springframework.security.oauth2.client.web.OAuth2LoginAuthenticationFilter>() {
                    @Override public <O extends org.springframework.security.oauth2.client.web.OAuth2LoginAuthenticationFilter> O postProcess(O filter) {
                        filter.setAuthenticationResultConverter(verified->{initialFence.verified(verified);return reauth.convert(verified);}); return filter;
                    }
                });
            login.tokenEndpoint(token -> token.accessTokenResponseClient(codeTokens))
                .failureHandler((request, response, exception) -> {
                    reauth.failed(request, response);
                    boolean unavailable = exception instanceof org.springframework.security.oauth2.core.OAuth2AuthenticationException oauth
                            && java.util.Set.of("temporarily_unavailable", "server_error").contains(oauth.getError().getErrorCode());
                    errors.write(request, response, unavailable ? ApiErrorCode.AUTHENTICATION_STATE_UNAVAILABLE : ApiErrorCode.AUTHENTICATION_FAILED);
                });
        });
        return http.build();
    }
}
