package org.las.log.platform.profile;

import java.io.IOException;
import java.util.Collections;
import java.util.Map;
import java.util.UUID;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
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
    @PutMapping(path="/api/v1/me/profile/contact",consumes="application/json")
    public ResponseEntity<ApiResponse<PlatformProfileService.View>> contact(HttpServletRequest request,Authentication auth) {
        noQuery(request);
        var body=BoundedBrowserJson.read(request,2048);fields(body,"qq", "confirmed");
        var qq=body.get("qq");if(!qq.isNull() && !qq.isString())throw invalid();
        return response(service.updateContact(actor(request,auth),qq.isNull()?null:qq.stringValue(),confirmed(body),
                header(request,"If-Match"),RequestIdFilter.requestId(request)));
    }
    @GetMapping("/api/v1/me/profile/avatar")
    public void ownAvatar(HttpServletRequest request,HttpServletResponse response,Authentication auth)throws IOException {
        noQuery(request);image(response,()->service.ownAvatar(actor(request,auth)));
    }
    @PutMapping(path="/api/v1/me/profile/avatar",consumes="application/octet-stream")
    public ResponseEntity<ApiResponse<PlatformProfileService.View>> upload(HttpServletRequest request,Authentication auth)throws IOException {
        var query=request.getParameterMap();var sizes=query.get("size");var confirmations=query.get("confirmed");
        if(query.size()!=2 || sizes==null || sizes.length!=1 || confirmations==null || confirmations.length!=1
                || !"true".equals(confirmations[0]) || !sizes[0].matches("0|[1-9][0-9]{0,18}"))throw invalid();
        if(!"application/octet-stream".equals(request.getContentType()) || request.getHeader("Content-Encoding")!=null)
            throw new ApiException(ApiErrorCode.UNSUPPORTED_MEDIA_TYPE);
        long size;try{size=Long.parseLong(sizes[0]);}catch(NumberFormatException overflow){throw invalid();}
        if(size>ProfileAvatar.MAX_INPUT || request.getContentLengthLong()>ProfileAvatar.MAX_INPUT)
            throw new ApiException(ApiErrorCode.FILE_LIMIT_EXCEEDED);
        header(request,"Content-Length");
        if(request.getContentLengthLong()>=0 && request.getContentLengthLong()!=size)throw new ApiException(ApiErrorCode.FILE_CONTENT_INVALID);
        return response(service.upload(actor(request,auth),request.getInputStream(),(int)size,header(request,"If-Match"),RequestIdFilter.requestId(request)));
    }
    @DeleteMapping(path="/api/v1/me/profile/avatar",consumes="application/json")
    public ResponseEntity<ApiResponse<PlatformProfileService.View>> clearAvatar(HttpServletRequest request,Authentication auth) {
        noQuery(request);var body=BoundedBrowserJson.read(request,2048);fields(body,"confirmed");
        return response(service.clearAvatar(actor(request,auth),confirmed(body),header(request,"If-Match"),RequestIdFilter.requestId(request)));
    }
    @GetMapping("/api/v1/profiles/{principalId}")
    public ResponseEntity<ApiResponse<Map<String,Object>>> presentation(@PathVariable String principalId,HttpServletRequest request,Authentication auth) {
        noQuery(request);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ApiResponse.versioned(
                other(request,auth,actor->service.presentation(actor,principal(principalId)))));
    }
    @GetMapping("/api/v1/profiles/{principalId}/avatar")
    public void otherAvatar(@PathVariable String principalId,HttpServletRequest request,HttpServletResponse response,Authentication auth)throws IOException {
        noQuery(request);image(response,()->other(request,auth,actor->service.otherAvatar(actor,principal(principalId))));
    }
    @PostMapping(path="/api/v1/admin/members/{principalId}/contact",consumes="application/json")
    public ResponseEntity<ApiResponse<PlatformProfileService.Contact>> memberContact(@PathVariable String principalId,HttpServletRequest request,Authentication auth) {
        noQuery(request);var body=BoundedBrowserJson.read(request,4096);fields(body,"reason","confirmed");
        if(!body.get("reason").isString())throw invalid();
        var data=service.memberContact(actor(request,auth),principal(principalId),body.get("reason").stringValue(),
                confirmed(body),RequestIdFilter.requestId(request));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ApiResponse.versioned(data));
    }
    private void image(HttpServletResponse response,java.util.function.Supplier<byte[]> pixels)throws IOException {
        try {
            service.download(()->{
                byte[] png=pixels.get();
                response.setContentType("image/png");response.setContentLength(png.length);
                response.setHeader("Cache-Control","private, no-store");response.setHeader("X-Content-Type-Options","nosniff");
                response.setHeader("Cross-Origin-Resource-Policy","same-origin");
                try{response.getOutputStream().write(png);response.flushBuffer();}
                catch(IOException closed){throw new java.io.UncheckedIOException(closed);}
                return null;
            });
        }catch(java.io.UncheckedIOException closed){throw closed.getCause();}
    }
    private <T>T other(HttpServletRequest request,Authentication auth,java.util.function.Function<EntryActor,T> work) {
        try{return work.apply(actor(request,auth));}
        catch(org.las.log.identity.session.SecurityStateException unavailable){throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);}
    }
    private static UUID principal(String id) {
        if(!id.matches("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}"))
            throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
        return UUID.fromString(id);
    }
    private static void noQuery(HttpServletRequest request){if(request.getQueryString()!=null)throw invalid();}
    private static String header(HttpServletRequest request,String name) {
        var values=Collections.list(request.getHeaders(name));if(values.size()>1)throw invalid();return values.isEmpty()?null:values.getFirst();
    }
    private static void fields(JsonNode body,String... names) {
        if(body==null || !body.isObject() || body.size()!=names.length)throw invalid();
        for(String name:names)if(!body.has(name))throw invalid();
    }
    private static boolean confirmed(JsonNode body){if(!body.get("confirmed").isBoolean())throw invalid();return body.get("confirmed").booleanValue();}
    private static ApiException invalid(){return new ApiException(ApiErrorCode.INVALID_REQUEST);}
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
