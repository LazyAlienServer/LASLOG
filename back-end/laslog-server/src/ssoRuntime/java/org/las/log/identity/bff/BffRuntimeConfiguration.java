package org.las.log.identity.bff;

import java.util.Map;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiErrorWriter;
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
import org.springframework.boot.web.server.Cookie;
import org.springframework.boot.web.server.autoconfigure.ServerProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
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

/** Explicit artifact + explicit enabled configuration. No default SDK chain or domain grants. */
@Configuration(proxyBeanMethods = false)
@EnableWebSecurity
@EnableConfigurationProperties(BffProperties.class)
@ConditionalOnProperty(prefix = "laslog.bff", name = "enabled", havingValue = "true")
@Import({CsrfController.class, PasswordReauthenticationController.class, FixedSdkConfigurationImport.class})
public class BffRuntimeConfiguration {
    @Bean org.las.log.identity.session.PasswordEvidenceCustody bffPasswordEvidence(SessionTokenCustody sessions,
            org.las.log.identity.session.infrastructure.persistence.PasswordEvidenceMapper mapper) {
        return new org.las.log.identity.session.PasswordEvidenceCustody(sessions, mapper, java.time.Clock.systemUTC(), System::nanoTime);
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
                        .requestMatchers(HttpMethod.GET,"/api/v1/me/profile").authenticated()
                        .requestMatchers(HttpMethod.GET,"/api/v1/visitor-capabilities","/api/v1/me/visitor-assignments","/api/v1/admin/visitor-assignments/targets/*").authenticated()
                        .requestMatchers(HttpMethod.POST,"/api/v1/admin/visitor-assignments","/api/v1/admin/visitor-assignments/*/revoke").authenticated()
                        .requestMatchers(HttpMethod.PUT,"/api/v1/admin/visitor-assignments/*").authenticated()
                        .requestMatchers(HttpMethod.PUT,"/api/v1/me/profile").authenticated()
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
