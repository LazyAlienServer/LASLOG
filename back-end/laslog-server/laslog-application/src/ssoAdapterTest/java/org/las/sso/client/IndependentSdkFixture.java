package org.las.sso.client;

import java.time.Clock;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.context.annotation.Configuration;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.jwt.JwtDecoder;

/** Exercises the SDK from the verified authentication seam, without a live OP. */
public final class IndependentSdkFixture {
    private IndependentSdkFixture() {}

    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration(excludeName = "org.las.sso.client.LasSsoClientAutoConfiguration")
    public static class Context {}

    public static LasSsoIndependentSession session(
            LasSsoClientProperties properties,
            ClientRegistrationRepository registrations,
            LasSsoIndependentSession.TransactionAdapter adapter,
            Clock clock) {
        return new LasSsoIndependentSession(properties, registrations, adapter, clock);
    }

    public static LasSsoBackChannelLogoutController controller(
            JwtDecoder decoder,
            String issuer,
            String recipient,
            Clock clock,
            LasSsoIndependentSession sdk) {
        return new LasSsoBackChannelLogoutController(
                decoder, recipient, null, null, issuer, clock, sdk);
    }

    public static void establish(
            LasSsoIndependentSession sdk, MockHttpServletRequest request, Authentication auth) {
        request.setAttribute(LasSsoIndependentSession.ATTEMPT, sdk.initiate(request, false));
        sdk.authenticated(
                auth, request, () -> null, SecurityContextHolder.getContext()::setAuthentication);
    }

    public static boolean admit(
            LasSsoIndependentSession sdk, MockHttpServletRequest request, Authentication auth) {
        var browser = request.getSession(false);
        SecurityContextHolder.getContext().setAuthentication(auth);
        try {
            return sdk.admit(
                            request, browser, LasSsoIndependentSession.browserLogin(browser), false)
                    == LasSsoIndependentSession.Admission.ACCEPTED;
        } finally {
            SecurityContextHolder.clearContext();
        }
    }
}
