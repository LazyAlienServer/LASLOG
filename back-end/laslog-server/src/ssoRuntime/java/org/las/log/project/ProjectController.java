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
public final class ProjectController {
    private final ProjectQueryService service;private final CustodyAuthorizedClientRepository clients;private final ApiErrorWriter errors;
    public ProjectController(ProjectQueryService service,CustodyAuthorizedClientRepository clients,ApiErrorWriter errors){this.service=service;this.clients=clients;this.errors=errors;}
    @GetMapping("/api/v1/projects") ResponseEntity<?> list(HttpServletRequest request,Authentication auth){var q=query(request,true,true);return response(request,service.list(actor(request,auth),q.relationship(),q.limit(),q.cursor()));}
    @GetMapping("/api/v1/projects/{project}/governance") ResponseEntity<?> governance(@PathVariable String project,HttpServletRequest request,Authentication auth){query(request,false,false);var value=service.governance(actor(request,auth),uuid(project));return ResponseEntity.ok().cacheControl(CacheControl.noStore()).eTag(new ResourceVersion(Long.parseLong(value.managementVersion())).etag()).body(ApiResponse.versioned(value));}
    @GetMapping("/api/v1/projects/{project}/authority") ResponseEntity<?> authority(@PathVariable String project,HttpServletRequest request,Authentication auth){query(request,false,false);return response(request,service.authority(actor(request,auth),uuid(project)));}
    @GetMapping("/api/v1/projects/{project}/members") ResponseEntity<?> members(@PathVariable String project,HttpServletRequest request,Authentication auth){var q=query(request,true,false);return response(request,service.members(actor(request,auth),uuid(project),q.limit(),q.cursor()));}
    private record Query(Integer limit,String cursor,String relationship) { }
    private static Query query(HttpServletRequest request,boolean paged,boolean relationship){var values=request.getParameterMap();Set<String> allowed=relationship?Set.of("limit","cursor","relationship"):paged?Set.of("limit","cursor"):Set.of();if(values.keySet().stream().anyMatch(key->!allowed.contains(key))||values.values().stream().anyMatch(value->value.length!=1))invalid();Integer limit=null;String cursor=request.getParameter("cursor");try{String raw=request.getParameter("limit");if(raw!=null){if(!raw.matches("-?[0-9]{1,10}"))throw new IllegalArgumentException();limit=Integer.valueOf(raw);}}catch(IllegalArgumentException failure){invalid();}if(cursor!=null&&!cursor.matches("[A-Za-z0-9_-]{1,2048}"))invalid();return new Query(limit,cursor,request.getParameter("relationship"));}
    private EntryActor actor(HttpServletRequest request,Authentication auth){if(!(auth instanceof OAuth2AuthenticationToken oauth)||!(oauth.getPrincipal() instanceof OidcUser user))throw new ApiException(ApiErrorCode.AUTHENTICATION_REQUIRED);return new EntryActor(user.getIssuer().toString(),UUID.fromString(user.getSubject()),clients.currentLogin(auth,request));}
    private static UUID uuid(String value){try{if(!value.matches("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}"))throw new IllegalArgumentException();return UUID.fromString(value);}catch(IllegalArgumentException failure){invalid();return null;}}
    private static ResponseEntity<?> response(HttpServletRequest request,Object value){return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ApiResponse.of(request,value));}
    @ExceptionHandler(SecurityStateException.class) void session(HttpServletRequest request,HttpServletResponse response)throws java.io.IOException{errors.write(request,response,CustodyAuthorizedClientRepository.confirmedEnded(request)?ApiErrorCode.SESSION_EXPIRED:ApiErrorCode.AUTHENTICATION_STATE_UNAVAILABLE);}
    @ExceptionHandler(org.las.log.identity.access.SsoStateUnavailableException.class) void sso(HttpServletRequest request,HttpServletResponse response)throws java.io.IOException{errors.write(request,response,ApiErrorCode.SSO_STATE_UNAVAILABLE);}
    @ExceptionHandler(org.springframework.dao.DataAccessException.class) void persistence(HttpServletRequest request,HttpServletResponse response)throws java.io.IOException{errors.write(request,response,ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);}
    private static void invalid(){throw new ApiException(ApiErrorCode.INVALID_REQUEST);}
}
