package org.las.log.gateway;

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
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name={"laslog.gateway.enabled","laslog.onboarding.enabled"},havingValue="true")
public final class GatewayManagementController {
    private final GatewayManagementService service;
    private final CustodyAuthorizedClientRepository clients;
    private final ApiErrorWriter errors;
    private final GatewayEndpointManagement endpoints;
    public GatewayManagementController(GatewayManagementService service,CustodyAuthorizedClientRepository clients,ApiErrorWriter errors,GatewayEndpointManagement endpoints) {
        this.service=service;this.clients=clients;this.errors=errors;this.endpoints=endpoints;
    }
    @GetMapping("/api/v1/admin/gateways") public ResponseEntity<?> list(HttpServletRequest request,Authentication auth) {return response(request,service.list(actor(request,auth)));}
    @GetMapping("/api/v1/admin/gateways/{id}") public ResponseEntity<?> detail(@PathVariable String id,HttpServletRequest request,Authentication auth) {
        var body=service.detail(actor(request,auth),uuid(id));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).eTag(new ResourceVersion(Long.parseLong(body.revision())).etag()).body(body);
    }
    @PostMapping("/api/v1/admin/gateways") public ResponseEntity<?> create(@RequestBody JsonNode body,@RequestHeader("Idempotency-Key") String key,HttpServletRequest request,Authentication auth) {
        if(body!=null && body.has("serverIds"))shape(body,"name","serverIds","reason","confirmed");else shape(body,"name","reason","confirmed");
        return response(request,service.create(actor(request,auth),text(body,"name"),body.has("serverIds")?scopes(body):List.of(),text(body,"reason"),confirmed(body),key,RequestIdFilter.requestId(request)));
    }
    @GetMapping("/api/v1/admin/gateways/{id}/endpoints") public ResponseEntity<?> endpoints(@PathVariable String id,HttpServletRequest request,Authentication auth){return response(request,endpoints.list(actor(request,auth),uuid(id)));}
    @PutMapping("/api/v1/admin/gateways/{id}/endpoints/{name}/binding") public ResponseEntity<?> bind(@PathVariable String id,@PathVariable String name,@RequestBody JsonNode body,@RequestHeader(value="If-Match",required=false)String version,HttpServletRequest request,Authentication auth){
        shape(body,"serverId","reason","confirmed");UUID server=body.get("serverId").isNull()?null:uuid(text(body,"serverId"));
        return org.las.log.gateway.execution.GameExecutionResponse.of(request,endpoints.bind(actor(request,auth),uuid(id),name,server,version,confirmed(body),text(body,"reason"),RequestIdFilter.requestId(request)));
    }
    @PostMapping("/api/v1/admin/gateways/{id}/credentials/rotate") public ResponseEntity<?> rotate(@PathVariable String id,@RequestBody JsonNode body,
            @RequestHeader(value="If-Match",required=false) String version,@RequestHeader("Idempotency-Key") String key,HttpServletRequest request,Authentication auth) {
        shape(body,"reason","confirmed");return response(request,service.rotate(actor(request,auth),uuid(id),text(body,"reason"),confirmed(body),version,key,RequestIdFilter.requestId(request)));
    }
    @PostMapping("/api/v1/admin/gateways/{id}/revoke") public ResponseEntity<?> revoke(@PathVariable String id,@RequestBody JsonNode body,
            @RequestHeader(value="If-Match",required=false) String version,@RequestHeader("Idempotency-Key") String key,HttpServletRequest request,Authentication auth) {
        shape(body,"reason","confirmed");return org.las.log.gateway.execution.GameExecutionResponse.of(request,service.revokeOutcome(actor(request,auth),uuid(id),text(body,"reason"),confirmed(body),version,key,RequestIdFilter.requestId(request)));
    }
    @PutMapping("/api/v1/admin/gateways/{id}/servers") public ResponseEntity<?> scopes(@PathVariable String id,@RequestBody JsonNode body,
            @RequestHeader(value="If-Match",required=false) String version,@RequestHeader("Idempotency-Key") String key,HttpServletRequest request,Authentication auth) {
        shape(body,"serverIds","reason","confirmed");return org.las.log.gateway.execution.GameExecutionResponse.of(request,service.scopesOutcome(actor(request,auth),uuid(id),scopes(body),text(body,"reason"),confirmed(body),version,key,RequestIdFilter.requestId(request)));
    }
    @GetMapping("/api/v1/admin/gateways/{id}/execution") public ResponseEntity<?> execution(@PathVariable String id,HttpServletRequest request,Authentication auth){return response(request,service.executionStatus(actor(request,auth),uuid(id)));}
    private EntryActor actor(HttpServletRequest request,Authentication auth) {
        if(!(auth instanceof OAuth2AuthenticationToken oauth) || !(oauth.getPrincipal() instanceof OidcUser user))throw new ApiException(ApiErrorCode.AUTHENTICATION_REQUIRED);
        return new EntryActor(user.getIssuer().toString(),UUID.fromString(user.getSubject()),clients.currentLogin(auth,request));
    }
    private static List<UUID> scopes(JsonNode body) {
        if(!body.get("serverIds").isArray() || body.get("serverIds").size()>100)invalid();
        var result=new ArrayList<UUID>();for(var value:body.get("serverIds")){if(!value.isString())invalid();result.add(uuid(value.stringValue()));}return result;
    }
    private static UUID uuid(String value) {if(value==null || !value.matches("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}"))invalid();return UUID.fromString(value);}
    private static void shape(JsonNode body,String... fields) {if(body==null || !body.isObject() || body.size()!=fields.length || Arrays.stream(fields).anyMatch(field->!body.has(field)))invalid();}
    private static String text(JsonNode body,String field) {if(!body.get(field).isString())invalid();return body.get(field).stringValue();}
    private static boolean confirmed(JsonNode body) {if(!body.get("confirmed").isBoolean())invalid();return body.get("confirmed").booleanValue();}
    private static void invalid() {throw new ApiException(ApiErrorCode.INVALID_REQUEST);}
    private static ResponseEntity<?> response(HttpServletRequest request,Object body) {return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ApiResponse.of(request,body));}
    @ExceptionHandler(ApiException.class) public void denied(HttpServletRequest request,HttpServletResponse response,Authentication auth,ApiException denied)throws java.io.IOException {
        if(denied.code()==ApiErrorCode.SSO_ACCESS_DENIED || denied.code()==ApiErrorCode.SESSION_EXPIRED){try{clients.removeAuthorizedClient("las-sso",auth,request,response);}catch(RuntimeException unavailable){errors.write(request,response,ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);return;}finally{org.springframework.security.core.context.SecurityContextHolder.clearContext();}}
        errors.write(request,response,denied.code());
    }
    @ExceptionHandler(org.las.log.identity.session.SecurityStateException.class) public void session(HttpServletRequest request,HttpServletResponse response)throws java.io.IOException {errors.write(request,response,CustodyAuthorizedClientRepository.confirmedEnded(request)?ApiErrorCode.SESSION_EXPIRED:ApiErrorCode.AUTHENTICATION_STATE_UNAVAILABLE);}
    @ExceptionHandler(org.las.log.identity.access.SsoStateUnavailableException.class) public void unavailable(HttpServletRequest request,HttpServletResponse response)throws java.io.IOException {errors.write(request,response,ApiErrorCode.SSO_STATE_UNAVAILABLE);}
}
