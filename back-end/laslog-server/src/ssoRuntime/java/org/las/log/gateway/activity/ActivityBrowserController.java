package org.las.log.gateway.activity;

import java.io.IOException;
import java.util.Set;
import java.util.UUID;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.las.log.api.*;
import org.las.log.identity.access.SsoStateUnavailableException;
import org.las.log.identity.session.SecurityStateException;
import org.las.log.identity.session.sdk.CustodyAuthorizedClientRepository;
import org.las.log.platform.entry.EntryActor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DataAccessException;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.web.bind.annotation.*;

@RestController
@ConditionalOnProperty(name={"laslog.onboarding.enabled","laslog.activity.enabled","laslog.gateway.enabled",
    "laslog.gateway.login.enabled","laslog.gateway.admission.enabled","laslog.gateway.binding.enabled"},havingValue="true")
public final class ActivityBrowserController {
    private final ActivityBrowserService activity;
    private final CustodyAuthorizedClientRepository clients;
    private final ApiErrorWriter errors;

    ActivityBrowserController(ActivityBrowserService activity,CustodyAuthorizedClientRepository clients,ApiErrorWriter errors) {
        this.activity=activity;this.clients=clients;this.errors=errors;
    }

    @GetMapping("/api/v1/minecraft/activity/overview")
    ResponseEntity<?> overview(HttpServletRequest request,Authentication auth) {
        requireParams(request,Set.of());
        return response(request,activity.overview(actor(request,auth)));
    }

    @GetMapping("/api/v1/minecraft/activity/history")
    ResponseEntity<?> history(HttpServletRequest request,Authentication auth) {
        requireParams(request,Set.of("serverId","range","year"));
        return response(request,activity.history(actor(request,auth),server(request),range(request,"24h"),year(request)));
    }

    @GetMapping("/api/v1/me/playtime")
    ResponseEntity<?> playtime(HttpServletRequest request,Authentication auth) {
        requireParams(request,Set.of("range","year"));
        return response(request,activity.personal(actor(request,auth),range(request,"today"),year(request)));
    }

    @GetMapping("/api/v1/minecraft/playtime/leaderboard")
    ResponseEntity<?> leaderboard(HttpServletRequest request,Authentication auth) {
        requireParams(request,Set.of("serverId","range","year","cursor"));
        return response(request,activity.rank(actor(request,auth),server(request),range(request,"today"),year(request),request.getParameter("cursor")));
    }

    private EntryActor actor(HttpServletRequest request,Authentication auth) {
        if(!(auth instanceof OAuth2AuthenticationToken oauth) || !(oauth.getPrincipal() instanceof OidcUser user)) {
            throw new ApiException(ApiErrorCode.AUTHENTICATION_REQUIRED);
        }
        return new EntryActor(user.getIssuer().toString(),UUID.fromString(user.getSubject()),clients.currentLogin(auth,request));
    }

    private static void requireParams(HttpServletRequest request,Set<String> allowed) {
        var params=request.getParameterMap();
        if(!allowed.containsAll(params.keySet()) || params.values().stream().anyMatch(values->values.length!=1))throw invalid();
    }

    private static String range(HttpServletRequest request,String fallback) {
        String raw=request.getParameter("range");return raw==null?fallback:raw;
    }

    private static UUID server(HttpServletRequest request) {
        String raw=request.getParameter("serverId");if(raw==null)return null;
        if(!raw.matches("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}"))throw invalid();
        return UUID.fromString(raw);
    }

    private static Integer year(HttpServletRequest request) {
        String raw=request.getParameter("year");if(raw==null)return null;
        if(!raw.matches("[0-9]{4}"))throw invalid();return Integer.valueOf(raw);
    }

    private static ResponseEntity<?> response(HttpServletRequest request,Object data) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ApiResponse.of(request,data));
    }

    @ExceptionHandler(SecurityStateException.class)
    void session(HttpServletRequest request,HttpServletResponse response) throws IOException {
        errors.write(request,response,CustodyAuthorizedClientRepository.confirmedEnded(request)?
            ApiErrorCode.SESSION_EXPIRED:ApiErrorCode.AUTHENTICATION_STATE_UNAVAILABLE);
    }

    @ExceptionHandler(SsoStateUnavailableException.class)
    void sso(HttpServletRequest request,HttpServletResponse response) throws IOException {
        errors.write(request,response,ApiErrorCode.SSO_STATE_UNAVAILABLE);
    }

    @ExceptionHandler(DataAccessException.class)
    void persistence(HttpServletRequest request,HttpServletResponse response) throws IOException {
        errors.write(request,response,ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }

    private static ApiException invalid() { return new ApiException(ApiErrorCode.INVALID_REQUEST); }
}
