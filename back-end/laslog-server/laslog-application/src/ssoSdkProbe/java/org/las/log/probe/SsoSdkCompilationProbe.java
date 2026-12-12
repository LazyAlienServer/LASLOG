package org.las.log.probe;

import jakarta.servlet.http.HttpServletRequest;
import java.time.Duration;
import java.time.Instant;
import org.las.sso.client.LasSsoIndependentSession;
import org.las.sso.client.LasSsoSecurityConfigurer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;

/** Compile the public SDK entry points used by the BFF, outside the executable classpath. */
final class SsoSdkCompilationProbe {
    Instant admit(
            LasSsoIndependentSession.AuthenticatedActivityAdapter authority,
            LasSsoIndependentSession.Login login,
            HttpServletRequest request,
            Duration idle) {
        return authority.admitAuthenticated(login, request, idle);
    }

    void configure(
            LasSsoSecurityConfigurer sdk, HttpSecurity http, AuthenticationSuccessHandler success)
            throws Exception {
        sdk.configure(
                http,
                success,
                builder ->
                        builder.additionalParameters(
                                parameters -> {
                                    parameters.put("prompt", "login");
                                    parameters.put("max_age", 0);
                                }));
    }
}
