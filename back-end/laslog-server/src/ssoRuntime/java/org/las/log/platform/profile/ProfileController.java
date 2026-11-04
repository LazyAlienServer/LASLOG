package org.las.log.platform.profile;

import java.util.UUID;
import jakarta.servlet.http.HttpServletRequest;
import org.las.log.api.*;
import org.las.log.identity.session.sdk.CustodyAuthorizedClientRepository;
import org.las.log.platform.entry.EntryActor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

@RestController
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(prefix="laslog.onboarding",name="enabled",havingValue="true")
public final class ProfileController {
    private final PlatformProfileService service;
    private final CustodyAuthorizedClientRepository clients;
    private final ApiErrorWriter errors;
    public ProfileController(PlatformProfileService service,CustodyAuthorizedClientRepository clients,ApiErrorWriter errors){this.service=service;this.clients=clients;this.errors=errors;}
    @GetMapping("/api/v1/me/profile")
    public ResponseEntity<ApiResponse<PlatformProfileService.View>> read(HttpServletRequest request,Authentication auth){return response(service.read(actor(request,auth)));}
    @PutMapping("/api/v1/me/profile")
    public ResponseEntity<ApiResponse<PlatformProfileService.View>> edit(@RequestBody JsonNode raw,
            @RequestHeader(name="If-Match",required=false) String expected,HttpServletRequest request,Authentication auth) {
        if(raw==null || !raw.isObject() || raw.size()!=3 || !raw.has("displayName") || !raw.has("bio") || !raw.has("confirmed")
                || (!raw.get("displayName").isNull() && !raw.get("displayName").isString())
                || (!raw.get("bio").isNull() && !raw.get("bio").isString()) || !raw.get("confirmed").isBoolean())throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        return response(service.update(actor(request,auth),raw.get("displayName").isNull()?null:raw.get("displayName").stringValue(),
                raw.get("bio").isNull()?null:raw.get("bio").stringValue(),raw.get("confirmed").booleanValue(),expected,RequestIdFilter.requestId(request)));
    }
    private static ResponseEntity<ApiResponse<PlatformProfileService.View>> response(PlatformProfileService.View value) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).eTag(new ResourceVersion(Long.parseLong(value.revision())).etag()).body(ApiResponse.versioned(value));
    }
    private EntryActor actor(HttpServletRequest request,Authentication auth){
        if(!(auth instanceof OAuth2AuthenticationToken oauth) || !(oauth.getPrincipal() instanceof OidcUser user))throw new ApiException(ApiErrorCode.AUTHENTICATION_REQUIRED);
        return new EntryActor(user.getIssuer().toString(),UUID.fromString(user.getSubject()),clients.currentLogin(auth,request));
    }
    @ExceptionHandler(ApiException.class)
    public void denied(HttpServletRequest request,jakarta.servlet.http.HttpServletResponse response,Authentication auth,ApiException failure)throws java.io.IOException {
        if(failure.code()==ApiErrorCode.SSO_ACCESS_DENIED || failure.code()==ApiErrorCode.SESSION_EXPIRED) {
            try{clients.removeAuthorizedClient("las-sso",auth,request,response);}
            catch(RuntimeException unavailable){errors.write(request,response,ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);return;}
            finally{org.springframework.security.core.context.SecurityContextHolder.clearContext();}
        }
        errors.write(request,response,failure.code());
    }
    @ExceptionHandler(org.las.log.identity.session.SecurityStateException.class)
    public void session(HttpServletRequest request,jakarta.servlet.http.HttpServletResponse response)throws java.io.IOException{errors.write(request,response,ApiErrorCode.SESSION_EXPIRED);}
    @ExceptionHandler(org.las.log.identity.access.SsoStateUnavailableException.class)
    public void unavailable(HttpServletRequest request,jakarta.servlet.http.HttpServletResponse response)throws java.io.IOException{errors.write(request,response,ApiErrorCode.SSO_STATE_UNAVAILABLE);}
}
