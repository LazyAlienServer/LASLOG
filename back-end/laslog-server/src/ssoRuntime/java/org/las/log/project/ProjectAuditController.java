package org.las.log.project;

import java.util.*;
import jakarta.servlet.http.*;
import org.las.log.api.*;
import org.las.log.identity.session.SecurityStateException;
import org.las.log.identity.session.sdk.CustodyAuthorizedClientRepository;
import org.las.log.platform.entry.EntryActor;
import org.springframework.http.*;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.web.bind.annotation.*;

@RestController
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(prefix="laslog.onboarding",name="enabled",havingValue="true")
public final class ProjectAuditController {
    private final ProjectAuditService service;private final CustodyAuthorizedClientRepository clients;private final ApiErrorWriter errors;
    public ProjectAuditController(ProjectAuditService service,CustodyAuthorizedClientRepository clients,ApiErrorWriter errors){this.service=service;this.clients=clients;this.errors=errors;}
    @GetMapping("/api/v1/projects/{project}/audit") ResponseEntity<?> audit(@PathVariable String project,HttpServletRequest request,Authentication authentication){var query=query(request,false);return response(request,service.audit(actor(request,authentication),uuid(project),query.limit(),query.cursor()));}
    @GetMapping("/api/v1/projects/{project}/history") ResponseEntity<?> history(@PathVariable String project,HttpServletRequest request,Authentication authentication){var query=query(request,true);String type=request.getParameter("resourceType"),resource=request.getParameter("resourceId");if(type==null||resource==null)invalid();return response(request,service.history(actor(request,authentication),uuid(project),type,uuid(resource),query.limit(),query.cursor()));}
    private record Query(Integer limit,String cursor) { }
    private static Query query(HttpServletRequest request,boolean history){Set<String> allowed=history?Set.of("limit","cursor","resourceType","resourceId"):Set.of("limit","cursor");var parameters=request.getParameterMap();if(parameters.keySet().stream().anyMatch(k->!allowed.contains(k))||parameters.values().stream().anyMatch(v->v.length!=1))invalid();Integer limit=null;String raw=request.getParameter("limit"),cursor=request.getParameter("cursor");try{if(raw!=null){if(!raw.matches("-?[0-9]{1,10}"))throw new IllegalArgumentException();limit=Integer.valueOf(raw);}}catch(IllegalArgumentException failure){invalid();}if(cursor!=null&&!cursor.matches("[A-Za-z0-9_-]{1,2048}"))invalid();return new Query(limit,cursor);}
    private EntryActor actor(HttpServletRequest request,Authentication authentication){if(!(authentication instanceof OAuth2AuthenticationToken oauth)||!(oauth.getPrincipal() instanceof OidcUser user))throw new ApiException(ApiErrorCode.AUTHENTICATION_REQUIRED);return new EntryActor(user.getIssuer().toString(),UUID.fromString(user.getSubject()),clients.currentLogin(authentication,request));}
    private static UUID uuid(String text){try{if(!text.matches("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}"))throw new IllegalArgumentException();return UUID.fromString(text);}catch(IllegalArgumentException failure){invalid();return null;}}
    private static ResponseEntity<?> response(HttpServletRequest request,Object value){return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ApiResponse.of(request,value));}
    @ExceptionHandler(SecurityStateException.class) void session(HttpServletRequest request,HttpServletResponse response)throws java.io.IOException{errors.write(request,response,CustodyAuthorizedClientRepository.confirmedEnded(request)?ApiErrorCode.SESSION_EXPIRED:ApiErrorCode.AUTHENTICATION_STATE_UNAVAILABLE);}
    @ExceptionHandler(org.las.log.identity.access.SsoStateUnavailableException.class) void sso(HttpServletRequest request,HttpServletResponse response)throws java.io.IOException{errors.write(request,response,ApiErrorCode.SSO_STATE_UNAVAILABLE);}
    @ExceptionHandler(org.springframework.dao.DataAccessException.class) void persistence(HttpServletRequest request,HttpServletResponse response)throws java.io.IOException{errors.write(request,response,ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);}
    private static void invalid(){throw new ApiException(ApiErrorCode.INVALID_REQUEST);}
}
