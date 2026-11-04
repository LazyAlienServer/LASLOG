package org.las.log.authorization;

import java.util.UUID;
import jakarta.servlet.http.*;
import org.las.log.api.*;
import org.las.log.identity.session.sdk.CustodyAuthorizedClientRepository;
import org.las.log.platform.entry.EntryActor;
import org.springframework.http.*;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

@RestController
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(prefix="laslog.onboarding",name="enabled",havingValue="true")
public final class AuthorizationController {
    private final AuthorizationExplanationService service;private final CustodyAuthorizedClientRepository clients;private final ApiErrorWriter errors;
    public AuthorizationController(AuthorizationExplanationService service,CustodyAuthorizedClientRepository clients,ApiErrorWriter errors){this.service=service;this.clients=clients;this.errors=errors;}
    @GetMapping("/api/v1/authorization/capabilities") public ResponseEntity<?> catalog(HttpServletRequest request,Authentication auth){return response(request,service.catalog(actor(request,auth)));}
    @PostMapping("/api/v1/me/authorization/explain") public ResponseEntity<?> own(@RequestBody JsonNode body,HttpServletRequest request,Authentication auth){shape(body,false);return response(request,service.own(actor(request,auth),command(body),RequestIdFilter.requestId(request)));}
    @PostMapping("/api/v1/admin/authorization/explain") public ResponseEntity<?> other(@RequestBody JsonNode body,HttpServletRequest request,Authentication auth){shape(body,true);return response(request,service.other(actor(request,auth),uuid(body.get("principalId")),command(body),RequestIdFilter.requestId(request)));}
    private static void shape(JsonNode body,boolean admin){if(body==null || !body.isObject() || body.size()!=(admin?4:3) || !body.has("capability") || !body.has("resourceType") || !body.has("resourceId") || (admin && !body.has("principalId")))invalid();}
    private static AuthorizationExplanationService.Request command(JsonNode body){if(!body.get("capability").isString() || !body.get("resourceType").isString())invalid();return new AuthorizationExplanationService.Request(body.get("capability").stringValue(),body.get("resourceType").stringValue(),body.get("resourceId").isNull()?null:uuid(body.get("resourceId")));}
    private static UUID uuid(JsonNode value){if(value==null || !value.isString() || !value.stringValue().matches("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}"))invalid();return UUID.fromString(value.stringValue());}
    private EntryActor actor(HttpServletRequest request,Authentication auth){if(!(auth instanceof OAuth2AuthenticationToken oauth) || !(oauth.getPrincipal() instanceof OidcUser user))throw new ApiException(ApiErrorCode.AUTHENTICATION_REQUIRED);return new EntryActor(user.getIssuer().toString(),UUID.fromString(user.getSubject()),clients.currentLogin(auth,request));}
    private static <T>ResponseEntity<ApiResponse<T>> response(HttpServletRequest request,T data){return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ApiResponse.of(request,data));}
    private static void invalid(){throw new ApiException(ApiErrorCode.INVALID_REQUEST);}
    @ExceptionHandler(ApiException.class) public void denied(HttpServletRequest request,HttpServletResponse response,Authentication auth,ApiException denied)throws java.io.IOException{
        if(denied.code()==ApiErrorCode.SSO_ACCESS_DENIED || denied.code()==ApiErrorCode.SESSION_EXPIRED){try{clients.removeAuthorizedClient("las-sso",auth,request,response);}catch(RuntimeException unavailable){errors.write(request,response,ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);return;}finally{org.springframework.security.core.context.SecurityContextHolder.clearContext();}}errors.write(request,response,denied.code());}
    @ExceptionHandler(org.las.log.identity.session.SecurityStateException.class) public void session(HttpServletRequest request,HttpServletResponse response)throws java.io.IOException{errors.write(request,response,CustodyAuthorizedClientRepository.confirmedEnded(request)?ApiErrorCode.SESSION_EXPIRED:ApiErrorCode.AUTHENTICATION_STATE_UNAVAILABLE);}
    @ExceptionHandler(org.las.log.identity.access.SsoStateUnavailableException.class) public void unavailable(HttpServletRequest request,HttpServletResponse response)throws java.io.IOException{errors.write(request,response,ApiErrorCode.SSO_STATE_UNAVAILABLE);}
}
