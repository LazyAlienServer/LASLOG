package org.las.log.project;

import java.util.*;
import jakarta.servlet.http.*;
import org.las.log.api.*;
import org.las.log.identity.access.SsoStateUnavailableException;
import org.las.log.identity.session.SecurityStateException;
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
public final class ProjectMemberInterventionController {
    private final ProjectMemberInterventionService service;
    private final CustodyAuthorizedClientRepository clients;
    private final ApiErrorWriter errors;
    public ProjectMemberInterventionController(ProjectMemberInterventionService service,CustodyAuthorizedClientRepository clients,ApiErrorWriter errors){this.service=service;this.clients=clients;this.errors=errors;}
    @PostMapping("/api/v1/platform/projects/{project}/interventions/member-invitations")
    ResponseEntity<?> issue(@PathVariable String project,@RequestBody JsonNode body,HttpServletRequest request,Authentication auth){
        noQuery(request);shape(body,"principalId","expectedManagementVersion","expectedOwnerSetVersion","context","reason","confirmed");
        return response(request,service.issue(actor(request,auth),uuid(project),uuid(text(body,"principalId")),text(body,"context"),text(body,"reason"),guard(body),header(request,"If-Match"),header(request,"Idempotency-Key"),RequestIdFilter.requestId(request)));
    }
    @DeleteMapping("/api/v1/platform/projects/{project}/interventions/member-invitations/{invitation}")
    ResponseEntity<?> revoke(@PathVariable String project,@PathVariable String invitation,@RequestBody JsonNode body,HttpServletRequest request,Authentication auth){
        noQuery(request);if(body!=null&&body.isObject()&&!body.has("expectedInvitationVersion"))throw new ApiException(ApiErrorCode.PRECONDITION_REQUIRED);
        shape(body,"expectedManagementVersion","expectedOwnerSetVersion","expectedInvitationVersion","context","reason","confirmed");
        return response(request,service.revoke(actor(request,auth),uuid(project),uuid(invitation),text(body,"expectedInvitationVersion"),text(body,"context"),text(body,"reason"),guard(body),header(request,"If-Match"),header(request,"Idempotency-Key"),RequestIdFilter.requestId(request)));
    }
    @DeleteMapping("/api/v1/platform/projects/{project}/interventions/members/{principal}")
    ResponseEntity<?> remove(@PathVariable String project,@PathVariable String principal,@RequestBody JsonNode body,HttpServletRequest request,Authentication auth){
        noQuery(request);shape(body,"expectedManagementVersion","expectedOwnerSetVersion","revokeAdministrator","context","reason","confirmed");
        return response(request,service.remove(actor(request,auth),uuid(project),uuid(principal),bool(body,"revokeAdministrator"),text(body,"context"),text(body,"reason"),guard(body),header(request,"If-Match"),header(request,"Idempotency-Key"),RequestIdFilter.requestId(request)));
    }
    private static ProjectMemberInterventionService.Guard guard(JsonNode body){return new ProjectMemberInterventionService.Guard(text(body,"expectedManagementVersion"),text(body,"expectedOwnerSetVersion"),bool(body,"confirmed"));}
    private EntryActor actor(HttpServletRequest request,Authentication auth){if(!(auth instanceof OAuth2AuthenticationToken oauth)||!(oauth.getPrincipal() instanceof OidcUser user))throw new ApiException(ApiErrorCode.AUTHENTICATION_REQUIRED);return new EntryActor(user.getIssuer().toString(),UUID.fromString(user.getSubject()),clients.currentLogin(auth,request));}
    private static void noQuery(HttpServletRequest request){if(!request.getParameterMap().isEmpty())invalid();}
    private static void shape(JsonNode body,String... names){if(body==null||!body.isObject()||body.size()!=names.length||Arrays.stream(names).anyMatch(name->!body.has(name)))invalid();}
    private static String text(JsonNode body,String field){if(!body.get(field).isString())invalid();return body.get(field).stringValue();}
    private static boolean bool(JsonNode body,String field){if(!body.get(field).isBoolean())invalid();return body.get(field).booleanValue();}
    private static String header(HttpServletRequest request,String name){var values=Collections.list(request.getHeaders(name));if(values.size()>1)invalid();return values.isEmpty()?null:values.getFirst();}
    private static UUID uuid(String value){try{if(value==null||!value.matches("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}"))invalid();return UUID.fromString(value);}catch(IllegalArgumentException invalid){throw new ApiException(ApiErrorCode.INVALID_REQUEST);}}
    private static ResponseEntity<?> response(HttpServletRequest request,Object value){return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ApiResponse.of(request,value));}
    @ExceptionHandler(SecurityStateException.class) void session(HttpServletRequest request,HttpServletResponse response)throws java.io.IOException{errors.write(request,response,CustodyAuthorizedClientRepository.confirmedEnded(request)?ApiErrorCode.SESSION_EXPIRED:ApiErrorCode.AUTHENTICATION_STATE_UNAVAILABLE);}
    @ExceptionHandler(SsoStateUnavailableException.class) void sso(HttpServletRequest request,HttpServletResponse response)throws java.io.IOException{errors.write(request,response,ApiErrorCode.SSO_STATE_UNAVAILABLE);}
    @ExceptionHandler(org.springframework.dao.DataAccessException.class) void persistence(HttpServletRequest request,HttpServletResponse response)throws java.io.IOException{errors.write(request,response,ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);}
    private static void invalid(){throw new ApiException(ApiErrorCode.INVALID_REQUEST);}
}
