package org.las.log.config;

import org.las.log.api.*;
import org.las.log.gateway.*;
import org.las.log.gateway.activity.ActivitySettings;
import org.las.log.gateway.infrastructure.GatewayMapper;
import org.las.log.platform.PlatformGate;
import org.las.log.server.infrastructure.ServerMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.*;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.security.web.context.NullSecurityContextRepository;
import org.springframework.security.web.savedrequest.NullRequestCache;
import org.springframework.transaction.PlatformTransactionManager;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(GatewayProperties.class)
@ConditionalOnProperty(prefix = "laslog.gateway", name = "enabled", havingValue = "true")
public class GatewaySecurityConfiguration {
    private final org.las.log.time.TimeAuthority time;

    public GatewaySecurityConfiguration(org.las.log.time.TimeAuthority time) {
        this.time = time;
    }

    @Bean
    GatewayCredentials gatewayCredentials(GatewayProperties properties) {
        return new GatewayCredentials(properties);
    }

    @Bean
    GatewayEndpointService gatewayEndpoints(
            org.las.log.gateway.infrastructure.GatewayEndpointMapper endpoints,
            GatewayServiceIdentity identities) {
        return new GatewayEndpointService(endpoints, identities, time);
    }

    @Bean
    GatewayServiceIdentity gatewayServiceIdentity(
            GatewayMapper mapper,
            GatewayCredentials credentials,
            PlatformGate entry,
            ServerMapper servers,
            PlatformTransactionManager transactions) {
        return new GatewayServiceIdentity(mapper, credentials, entry, servers, transactions);
    }

    @Bean
    @Order(-100)
    SecurityFilterChain gatewayChain(
            HttpSecurity http,
            GatewayServiceIdentity identities,
            GatewayProperties properties,
            ApiErrorWriter errors,
            org.springframework.core.env.Environment environment)
            throws Exception {
        http.securityMatcher("/api/v1/gateway/**")
                .sessionManagement(
                        session ->
                                session.sessionCreationPolicy(SessionCreationPolicy.STATELESS)
                                        .sessionAuthenticationStrategy(
                                                new org.springframework.security.web.authentication
                                                        .session
                                                        .NullAuthenticatedSessionStrategy()))
                .securityContext(
                        context ->
                                context.securityContextRepository(
                                        new NullSecurityContextRepository()))
                .requestCache(cache -> cache.requestCache(new NullRequestCache()))
                .csrf(csrf -> csrf.disable())
                .authorizeHttpRequests(
                        authorize -> {
                            authorize
                                    .requestMatchers(HttpMethod.GET, "/api/v1/gateway/service")
                                    .hasAuthority("GATEWAY_SERVICE");
                            authorize
                                    .requestMatchers(HttpMethod.GET, "/api/v1/gateway/endpoints")
                                    .hasAuthority("GATEWAY_SERVICE");
                            authorize
                                    .requestMatchers(HttpMethod.PUT, "/api/v1/gateway/endpoints")
                                    .hasAuthority("GATEWAY_SERVICE");
                            if (environment.getProperty(
                                    "laslog.gateway.execution.enabled", Boolean.class, false))
                                authorize
                                        .requestMatchers(
                                                HttpMethod.GET,
                                                "/api/v1/gateway/execution-commands",
                                                "/api/v1/gateway/execution-commands/*")
                                        .hasAuthority("GATEWAY_SERVICE")
                                        .requestMatchers(
                                                HttpMethod.POST,
                                                "/api/v1/gateway/execution-commands/*/ack")
                                        .hasAuthority("GATEWAY_SERVICE");
                            if (environment.getProperty(
                                    "laslog.gateway.scoped-end.enabled", Boolean.class, false))
                                authorize
                                        .requestMatchers(
                                                HttpMethod.GET,
                                                "/api/v1/gateway/scoped-end-commands",
                                                "/api/v1/gateway/scoped-end-commands/*")
                                        .hasAuthority("GATEWAY_SERVICE")
                                        .requestMatchers(
                                                HttpMethod.POST,
                                                "/api/v1/gateway/scoped-end-commands/*/claim",
                                                "/api/v1/gateway/scoped-end-commands/*/receipt")
                                        .hasAuthority("GATEWAY_SERVICE");
                            if (environment.getProperty(
                                    "laslog.gateway.source.enabled", Boolean.class, false))
                                authorize
                                        .requestMatchers(
                                                HttpMethod.POST,
                                                "/api/v1/gateway/login-attempts/*/source")
                                        .hasAuthority("GATEWAY_SERVICE");
                            if (environment.getProperty(
                                    "laslog.gateway.login.enabled", Boolean.class, false)) {
                                if (environment.getProperty(
                                        "laslog.gateway.admission.enabled", Boolean.class, false))
                                    authorize
                                            .requestMatchers(
                                                    HttpMethod.POST,
                                                    "/api/v1/gateway/connections/*/admissions")
                                            .hasAuthority("GATEWAY_SERVICE");
                                if (environment.getProperty(
                                        "laslog.gateway.binding.enabled", Boolean.class, false))
                                    authorize
                                            .requestMatchers(
                                                    HttpMethod.POST,
                                                    "/api/v1/gateway/connections/*/challenges")
                                            .hasAuthority("GATEWAY_SERVICE");
                                if (ActivitySettings.isEnabled(environment))
                                    authorize
                                            .requestMatchers(
                                                    HttpMethod.POST,
                                                    "/api/v1/gateway/activity/session",
                                                    "/api/v1/gateway/activity/heartbeat")
                                            .hasAuthority("GATEWAY_SERVICE");
                                authorize
                                        .requestMatchers(
                                                HttpMethod.POST,
                                                "/api/v1/gateway/login-attempts",
                                                "/api/v1/gateway/login-attempts/*/outcome",
                                                "/api/v1/gateway/connections",
                                                "/api/v1/gateway/connections/*/end",
                                                "/api/v1/gateway/native-connections/*/end")
                                        .hasAuthority("GATEWAY_SERVICE")
                                        .requestMatchers(
                                                HttpMethod.GET, "/api/v1/gateway/connections/*")
                                        .hasAuthority("GATEWAY_SERVICE");
                                authorize
                                        .requestMatchers(
                                                HttpMethod.GET,
                                                "/api/v1/gateway/native-connections/*/closure")
                                        .hasAuthority("GATEWAY_SERVICE");
                            }
                            authorize.anyRequest().denyAll();
                        })
                .exceptionHandling(
                        exceptions ->
                                exceptions
                                        .authenticationEntryPoint(
                                                (request, response, failure) ->
                                                        errors.write(
                                                                request,
                                                                response,
                                                                ApiErrorCode
                                                                        .AUTHENTICATION_REQUIRED))
                                        .accessDeniedHandler(
                                                (request, response, failure) ->
                                                        errors.write(
                                                                request,
                                                                response,
                                                                ApiErrorCode.ACCESS_DENIED)))
                .addFilterBefore(
                        new GatewayCredentialFilter(identities, properties, errors),
                        AnonymousAuthenticationFilter.class);
        return http.build();
    }
}
