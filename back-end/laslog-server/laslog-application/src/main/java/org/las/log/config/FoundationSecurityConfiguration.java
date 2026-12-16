package org.las.log.config;

import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiErrorWriter;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.web.SecurityFilterChain;

/** D0 exposes readiness only. D1/D3 add explicit human/service authentication and domain gates. */
@Configuration
@EnableWebSecurity
@ConditionalOnProperty(
        prefix = "laslog.sso",
        name = "enabled",
        havingValue = "false",
        matchIfMissing = true)
public class FoundationSecurityConfiguration {

    @Bean
    SecurityFilterChain foundationSecurityFilterChain(HttpSecurity http, ApiErrorWriter errors)
            throws Exception {
        http.authorizeHttpRequests(
                        authorize ->
                                authorize
                                        .requestMatchers(
                                                "/actuator/health/liveness",
                                                "/actuator/health/readiness")
                                        .permitAll()
                                        .anyRequest()
                                        .denyAll())
                .exceptionHandling(
                        exceptions ->
                                exceptions
                                        .authenticationEntryPoint(
                                                (request, response, exception) ->
                                                        errors.write(
                                                                request,
                                                                response,
                                                                ApiErrorCode
                                                                        .AUTHENTICATION_REQUIRED))
                                        .accessDeniedHandler(
                                                (request, response, exception) ->
                                                        errors.write(
                                                                request,
                                                                response,
                                                                ApiErrorCode.ACCESS_DENIED)));
        // No form/basic credential flow is enabled, and browser CSRF protection stays enabled.
        return http.build();
    }
}
