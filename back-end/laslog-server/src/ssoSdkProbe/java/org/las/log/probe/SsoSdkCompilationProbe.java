package org.las.log.probe;

import org.las.sso.client.LasSsoAuthorizedClientRepository;
import org.las.sso.client.LasSsoAuthorizedClientRefresher;
import org.las.sso.client.LasSsoBackChannelSessionStore;
import org.las.sso.client.LasSsoLogoutReplayStore;
import org.las.sso.client.LasSsoRevocationTaskSink;
import org.las.sso.client.LasSsoSecurityConfigurer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/** Compile-only public SDK contract check, outside production and test runtime sources. */
final class SsoSdkCompilationProbe {
    LasSsoAuthorizedClientRepository clients;
    LasSsoAuthorizedClientRefresher refresher;
    LasSsoBackChannelSessionStore sessions;
    LasSsoLogoutReplayStore replay;
    LasSsoRevocationTaskSink revocations;

    void refresh(Authentication authentication, HttpServletRequest request, HttpServletResponse response) {
        refresher.refresh(authentication, request, response);
    }

    void configure(LasSsoSecurityConfigurer sdk, HttpSecurity http, AuthenticationSuccessHandler success)
            throws Exception {
        sdk.configure(http, success, builder -> builder.additionalParameters(parameters -> {
            parameters.put("prompt", "login");
            parameters.put("max_age", "0");
        }));
    }
}
