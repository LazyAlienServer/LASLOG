package org.las.log.platform.visitor;

import java.time.Instant;
import java.util.List;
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
public final class VisitorController {
    private final VisitorAssignmentService service;private final CustodyAuthorizedClientRepository clients;private final ApiErrorWriter errors;
    public VisitorController(VisitorAssignmentService service,CustodyAuthorizedClientRepository clients,ApiErrorWriter errors){this.service=service;this.clients=clients;this.errors=errors;}
    @GetMapping("/api/v1/visitor-capabilities")
    public ResponseEntity<ApiResponse<List<VisitorAssignmentService.Capability>>> catalog(HttpServletRequest request,Authentication auth){return response(request,service.catalog(actor(request,auth)));}
    @GetMapping("/api/v1/admin/visitor-assignments/targets/{id}")
    public ResponseEntity<ApiResponse<VisitorAssignmentService.Overview>> target(@PathVariable UUID id,HttpServletRequest request,Authentication auth){return response(request,service.target(actor(request,auth),id));}
    @GetMapping("/api/v1/me/visitor-assignments")
    public ResponseEntity<ApiResponse<List<VisitorAssignmentService.Assignment>>> own(HttpServletRequest request,Authentication auth){return response(request,service.own(actor(request,auth)));}
    @PostMapping("/api/v1/admin/visitor-assignments")
    public ResponseEntity<ApiResponse<VisitorAssignmentService.Assignment>> create(@RequestBody JsonNode body,HttpServletRequest request,Authentication auth){
        shape(body,"principalId","capability","scopeId","expiresAt","reason","confirmed","expectedRevision");
        return response(request,service.create(actor(request,auth),uuid(body,"principalId"),text(body,"capability"),uuid(body,"scopeId"),expiry(body),text(body,"reason"),confirmed(body),text(body,"expectedRevision"),RequestIdFilter.requestId(request)));}
    @PutMapping("/api/v1/admin/visitor-assignments/{id}")
    public ResponseEntity<?> expiry(@PathVariable UUID id,@RequestBody JsonNode body,HttpServletRequest request,Authentication auth){
        shape(body,"expiresAt","reason","confirmed","expectedRevision");return org.las.log.gateway.execution.GameExecutionResponse.of(request,service.changeExpiryOutcome(actor(request,auth),id,expiry(body),text(body,"reason"),confirmed(body),text(body,"expectedRevision"),RequestIdFilter.requestId(request)));}
    @PostMapping("/api/v1/admin/visitor-assignments/{id}/revoke")
    public ResponseEntity<?> revoke(@PathVariable UUID id,@RequestBody JsonNode body,HttpServletRequest request,Authentication auth){
        shape(body,"reason","confirmed","expectedRevision");return org.las.log.gateway.execution.GameExecutionResponse.of(request,service.revokeOutcome(actor(request,auth),id,text(body,"reason"),confirmed(body),text(body,"expectedRevision"),RequestIdFilter.requestId(request)));}
    @GetMapping("/api/v1/admin/visitor-assignments/{id}/execution") public ResponseEntity<?> execution(@PathVariable UUID id,HttpServletRequest request,Authentication auth){return response(request,service.executionStatus(actor(request,auth),id,false));}
    @GetMapping("/api/v1/me/visitor-assignments/{id}/execution") public ResponseEntity<?> ownExecution(@PathVariable UUID id,HttpServletRequest request,Authentication auth){return response(request,service.executionStatus(actor(request,auth),id,true));}
    private static void shape(JsonNode body,String... fields){if(body==null || !body.isObject() || body.size()!=fields.length || java.util.Arrays.stream(fields).anyMatch(f->!body.has(f)))invalid();}
    private static String text(JsonNode body,String field){if(!body.get(field).isString())invalid();return body.get(field).stringValue();}
    private static UUID uuid(JsonNode body,String field){String value=text(body,field);if(!value.matches("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}"))invalid();return UUID.fromString(value);}
    private static Instant expiry(JsonNode body){var node=body.get("expiresAt");if(node.isNull())return null;String value=text(body,"expiresAt");if(!value.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}(\\.[0-9]{1,6})?Z"))invalid();try{return Instant.parse(value);}catch(java.time.DateTimeException invalid){throw new ApiException(ApiErrorCode.INVALID_REQUEST);}}
    private static boolean confirmed(JsonNode body){if(!body.get("confirmed").isBoolean())invalid();return body.get("confirmed").booleanValue();}
    private static void invalid(){throw new ApiException(ApiErrorCode.INVALID_REQUEST);}
    private EntryActor actor(HttpServletRequest request,Authentication auth){if(!(auth instanceof OAuth2AuthenticationToken oauth) || !(oauth.getPrincipal() instanceof OidcUser user))throw new ApiException(ApiErrorCode.AUTHENTICATION_REQUIRED);
        return new EntryActor(user.getIssuer().toString(),UUID.fromString(user.getSubject()),clients.currentLogin(auth,request));}
    private static <T>ResponseEntity<ApiResponse<T>> response(HttpServletRequest request,T value){return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ApiResponse.of(request,value));}
    @ExceptionHandler(ApiException.class)
    public void denied(HttpServletRequest request,jakarta.servlet.http.HttpServletResponse response,Authentication auth,ApiException failure)throws java.io.IOException{
        if(failure.code()==ApiErrorCode.SSO_ACCESS_DENIED || failure.code()==ApiErrorCode.SESSION_EXPIRED){try{clients.removeAuthorizedClient("las-sso",auth,request,response);}catch(RuntimeException unavailable){errors.write(request,response,ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);return;}finally{org.springframework.security.core.context.SecurityContextHolder.clearContext();}}errors.write(request,response,failure.code());}
    @ExceptionHandler(org.las.log.identity.session.SecurityStateException.class)
    public void session(HttpServletRequest request,jakarta.servlet.http.HttpServletResponse response)throws java.io.IOException{errors.write(request,response,ApiErrorCode.SESSION_EXPIRED);}
    @ExceptionHandler(org.las.log.identity.access.SsoStateUnavailableException.class)
    public void unavailable(HttpServletRequest request,jakarta.servlet.http.HttpServletResponse response)throws java.io.IOException{errors.write(request,response,ApiErrorCode.SSO_STATE_UNAVAILABLE);}
}
