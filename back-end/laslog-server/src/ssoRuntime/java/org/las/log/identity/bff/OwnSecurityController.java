package org.las.log.identity.bff;

import java.util.*;
import jakarta.servlet.http.*;
import org.las.log.api.*;
import org.las.log.identity.session.*;
import org.las.log.identity.session.sdk.CustodyAuthorizedClientRepository;
import org.las.log.platform.entry.EntryActor;
import org.springframework.http.*;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

@RestController
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(prefix="laslog.onboarding",name="enabled",havingValue="true")
public final class OwnSecurityController {
    private final OwnSecurityService service;private final CustodyAuthorizedClientRepository clients;private final ApiErrorWriter errors;
    public OwnSecurityController(OwnSecurityService service,CustodyAuthorizedClientRepository clients,ApiErrorWriter errors){this.service=service;this.clients=clients;this.errors=errors;}
    @GetMapping("/api/v1/me/browser-sessions") ResponseEntity<?> browsers(HttpServletRequest request,Authentication auth){var query=query(request);return response(request,service.browsers(actor(request,auth),query.limit(),query.cursor()));}
    @GetMapping("/api/v1/me/minecraft-identities") ResponseEntity<?> identities(HttpServletRequest request,Authentication auth){var query=query(request);return response(request,service.identities(actor(request,auth),query.limit(),query.cursor()));}
    @PostMapping("/api/v1/me/browser-sessions/{reference}/end") ResponseEntity<?> end(@PathVariable String reference,@RequestBody JsonNode body,HttpServletRequest request,HttpServletResponse response,Authentication auth){
        if(!request.getParameterMap().isEmpty() || body==null || !body.isObject() || body.size()!=2 || !body.has("confirmed") || !body.has("expectedRevision") || !body.get("confirmed").isBoolean() || !body.get("expectedRevision").isString())invalid();
        UUID id;long expected;try{if(!reference.matches("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}"))throw new IllegalArgumentException();id=UUID.fromString(reference);String value=body.get("expectedRevision").stringValue();if(!value.matches("0|[1-9][0-9]{0,18}"))throw new IllegalArgumentException();expected=Long.parseLong(value);}catch(IllegalArgumentException failure){invalid();return null;}
        var keys=Collections.list(request.getHeaders("Idempotency-Key"));if(keys.size()!=1)invalid();
        var result=service.end(actor(request,auth),id,expected,body.get("confirmed").booleanValue(),keys.getFirst(),RequestIdFilter.requestId(request));
        clients.invalidateManagedLogin(result.targetLogin());
        if(result.data().current()){SecurityContextHolder.clearContext();response.addHeader("Set-Cookie",ResponseCookie.from("__Host-laslog_session","").path("/").httpOnly(true).secure(true).sameSite("Lax").maxAge(0).build().toString());}
        return response(request,result.data());
    }
    private record Query(Integer limit,String cursor) { }
    private static Query query(HttpServletRequest request){
        var values=request.getParameterMap();if(values.keySet().stream().anyMatch(key->!Set.of("limit","cursor").contains(key)) || values.values().stream().anyMatch(value->value.length!=1))invalid();
        Integer limit=null;String cursor=request.getParameter("cursor");try{String value=request.getParameter("limit");if(value!=null){if(!value.matches("-?[0-9]{1,10}"))throw new IllegalArgumentException();limit=Integer.valueOf(value);}}catch(IllegalArgumentException failure){invalid();}
        if(cursor!=null && !cursor.matches("[A-Za-z0-9_-]{1,2048}"))invalid();return new Query(limit,cursor);
    }
    private EntryActor actor(HttpServletRequest request,Authentication auth){if(!(auth instanceof OAuth2AuthenticationToken oauth) || !(oauth.getPrincipal() instanceof OidcUser user))throw new ApiException(ApiErrorCode.AUTHENTICATION_REQUIRED);return new EntryActor(user.getIssuer().toString(),UUID.fromString(user.getSubject()),clients.currentLogin(auth,request));}
    private static ResponseEntity<?> response(HttpServletRequest request,Object value){return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ApiResponse.of(request,value));}
    @ExceptionHandler(SecurityStateException.class) void ended(HttpServletRequest request,HttpServletResponse response)throws java.io.IOException{errors.write(request,response,CustodyAuthorizedClientRepository.confirmedEnded(request)?ApiErrorCode.SESSION_EXPIRED:ApiErrorCode.AUTHENTICATION_STATE_UNAVAILABLE);}
    @ExceptionHandler(org.las.log.identity.access.SsoStateUnavailableException.class) void unavailable(HttpServletRequest request,HttpServletResponse response)throws java.io.IOException{errors.write(request,response,ApiErrorCode.SSO_STATE_UNAVAILABLE);}
    @ExceptionHandler(org.springframework.dao.DataAccessException.class) void persistence(HttpServletRequest request,HttpServletResponse response)throws java.io.IOException{errors.write(request,response,ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);}
    private static void invalid(){throw new ApiException(ApiErrorCode.INVALID_REQUEST);}
}
