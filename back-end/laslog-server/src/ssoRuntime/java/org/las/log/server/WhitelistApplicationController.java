package org.las.log.server;

import java.util.*;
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
public final class WhitelistApplicationController {
    private final WhitelistApplicationService service;private final CustodyAuthorizedClientRepository clients;private final ApiErrorWriter errors;
    public WhitelistApplicationController(WhitelistApplicationService service,CustodyAuthorizedClientRepository clients,ApiErrorWriter errors){this.service=service;this.clients=clients;this.errors=errors;}
    @InitBinder public void canonicalReferences(org.springframework.web.bind.WebDataBinder binder){binder.registerCustomEditor(UUID.class,new java.beans.PropertyEditorSupport(){@Override public void setAsText(String value){setValue(reference(value));}});}
    @GetMapping("/api/v1/servers/{server}/applications/me") public ResponseEntity<?> own(@PathVariable UUID server,HttpServletRequest request,Authentication auth){return response(request,service.own(actor(request,auth),server));}
    @GetMapping("/api/v1/servers/{server}/applications/{application}") public ResponseEntity<?> detail(@PathVariable UUID server,@PathVariable UUID application,HttpServletRequest request,Authentication auth){var body=service.detail(actor(request,auth),server,application);return ResponseEntity.ok().cacheControl(CacheControl.noStore()).eTag(TextRepresentation.etag(body.revision(),body.expiredTextFields(),TextRepresentation.APPLICATION)).body(body);}
    @PostMapping("/api/v1/servers/{server}/applications") public ResponseEntity<?> submit(@PathVariable UUID server,@RequestBody JsonNode body,@RequestHeader(value="If-Match",required=false) String expected,@RequestHeader(value="Idempotency-Key",required=false) String key,HttpServletRequest request,Authentication auth){shape(body,"statement","rulesId","rulesVersion","confirmed");return response(request,service.submit(actor(request,auth),server,text(body,"statement"),reference(text(body,"rulesId")),text(body,"rulesVersion"),confirmed(body),expected,key,RequestIdFilter.requestId(request)));}
    @PostMapping("/api/v1/servers/{server}/applications/{application}/withdraw") public ResponseEntity<?> withdraw(@PathVariable UUID server,@PathVariable UUID application,@RequestBody JsonNode body,@RequestHeader(value="If-Match",required=false) String expected,HttpServletRequest request,Authentication auth){shape(body,"confirmed");return response(request,service.withdraw(actor(request,auth),server,application,confirmed(body),expected,RequestIdFilter.requestId(request)));}
    @PostMapping("/api/v1/servers/{server}/entitlements/{entitlement}/renewals") public ResponseEntity<?> renew(@PathVariable UUID server,@PathVariable UUID entitlement,@RequestBody JsonNode body,@RequestHeader(value="If-Match",required=false) String expected,@RequestHeader(value="Idempotency-Key",required=false) String key,HttpServletRequest request,Authentication auth){shape(body,"statement","rulesId","rulesVersion","expectedEntitlementRevision","confirmed");return response(request,service.renew(actor(request,auth),server,entitlement,text(body,"statement"),reference(text(body,"rulesId")),text(body,"rulesVersion"),text(body,"expectedEntitlementRevision"),confirmed(body),expected,key,RequestIdFilter.requestId(request)));}
    private EntryActor actor(HttpServletRequest request,Authentication auth){if(!(auth instanceof OAuth2AuthenticationToken oauth) || !(oauth.getPrincipal() instanceof OidcUser user))throw new ApiException(ApiErrorCode.AUTHENTICATION_REQUIRED);return new EntryActor(user.getIssuer().toString(),UUID.fromString(user.getSubject()),clients.currentLogin(auth,request));}
    private static UUID reference(String value){if(value==null || !value.matches("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}"))invalid();return UUID.fromString(value);}
    private static void shape(JsonNode body,String... fields){if(body==null || !body.isObject() || body.size()!=fields.length || Arrays.stream(fields).anyMatch(field->!body.has(field)))invalid();}
    private static String text(JsonNode body,String field){if(!body.get(field).isString())invalid();return body.get(field).stringValue();}
    private static boolean confirmed(JsonNode body){if(!body.get("confirmed").isBoolean())invalid();return body.get("confirmed").booleanValue();}
    private static void invalid(){throw new ApiException(ApiErrorCode.INVALID_REQUEST);}
    private static <T>ResponseEntity<ApiResponse<T>> response(HttpServletRequest request,T data){return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ApiResponse.of(request,data));}
    @ExceptionHandler(ApiException.class) public void denied(HttpServletRequest request,HttpServletResponse response,Authentication auth,ApiException denied)throws java.io.IOException{if(denied.code()==ApiErrorCode.SSO_ACCESS_DENIED || denied.code()==ApiErrorCode.SESSION_EXPIRED){try{clients.removeAuthorizedClient("las-sso",auth,request,response);}catch(RuntimeException unavailable){errors.write(request,response,ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);return;}finally{org.springframework.security.core.context.SecurityContextHolder.clearContext();}}errors.write(request,response,denied.code());}
    @ExceptionHandler(org.las.log.identity.session.SecurityStateException.class) public void session(HttpServletRequest request,HttpServletResponse response)throws java.io.IOException{errors.write(request,response,CustodyAuthorizedClientRepository.confirmedEnded(request)?ApiErrorCode.SESSION_EXPIRED:ApiErrorCode.AUTHENTICATION_STATE_UNAVAILABLE);}
    @ExceptionHandler(org.las.log.identity.access.SsoStateUnavailableException.class) public void unavailable(HttpServletRequest request,HttpServletResponse response)throws java.io.IOException{errors.write(request,response,ApiErrorCode.SSO_STATE_UNAVAILABLE);}
}
