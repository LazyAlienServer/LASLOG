package org.las.log.platform.entry;

import java.util.UUID;
import java.time.Instant;
import java.util.List;
import jakarta.servlet.http.HttpServletRequest;
import org.las.log.api.ApiResponse;
import org.las.log.api.ApiException;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.RequestIdFilter;
import org.las.log.identity.session.sdk.CustodyAuthorizedClientRepository;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

@RestController
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(prefix="laslog.onboarding",name="enabled",havingValue="true")
public final class EntryController {
    private final PlatformEntryService service;
    private final CustodyAuthorizedClientRepository clients;
    private final org.las.log.api.ApiErrorWriter errors;
    public EntryController(PlatformEntryService service,CustodyAuthorizedClientRepository clients,org.las.log.api.ApiErrorWriter errors){
        this.service=service;this.clients=clients;this.errors=errors;
    }
    @GetMapping("/api/v1/entry-state")
    public ResponseEntity<ApiResponse<PlatformEntryService.EntryState>> entry(HttpServletRequest request,Authentication authentication) {
        return response(request,service.entry(actor(request,authentication),RequestIdFilter.requestId(request)));
    }
    @PostMapping(path="/api/v1/invitations/inspect",consumes="application/json")
    public ResponseEntity<ApiResponse<PlatformEntryService.Inspect>> inspect(HttpServletRequest request,Authentication auth) {
        if(request.getQueryString()!=null)invalid();
        var body=org.las.log.api.BoundedBrowserJson.read(request,1024);
        if(body==null || !body.isObject() || body.size()!=1 || !body.has("token") || !body.get("token").isString())invalid();
        return response(request,service.inspect(actor(request,auth),body.get("token").stringValue(),RequestIdFilter.requestId(request)));
    }
    @PostMapping(path="/api/v1/invitations/redeem",consumes="application/json")
    public ResponseEntity<ApiResponse<PlatformEntryService.Redeemed>> redeem(HttpServletRequest request,Authentication auth) {
        if(request.getQueryString()!=null)invalid();
        JsonNode body=org.las.log.api.BoundedBrowserJson.read(request,8192);
        if(body==null || !body.isObject() || !body.has("token") || !body.get("token").isString() || !body.has("confirmed") || !body.get("confirmed").isBoolean())invalid();
        for(var field:body.properties())if(!java.util.Set.of("token","confirmed","serverConsents").contains(field.getKey()))invalid();
        var consents=body.has("serverConsents")?consents(body.get("serverConsents")):List.<MemberInvitationOwner.Consent>of();
        return response(request,service.redeem(actor(request,auth),body.get("token").stringValue(),body.get("confirmed").booleanValue(),consents,RequestIdFilter.requestId(request)));
    }
    @PostMapping("/api/v1/admin/invitations")
    public ResponseEntity<ApiResponse<PlatformEntryService.Issued>> issue(@RequestBody JsonNode body,@RequestHeader("Idempotency-Key") String key,
            HttpServletRequest request,Authentication auth) {
        if(body==null || !body.isObject() || !body.has("kind") || !body.get("kind").isString())invalid();
        var allowed=java.util.Set.of("kind","targetPrincipalId","maxRedemptions","lifetimeDays","grants","confirmed","serverEntitlements","reason");
        for(var field:body.properties())if(!allowed.contains(field.getKey()))invalid();
        String kind=body.get("kind").stringValue();boolean scoped=kind.equals("SCOPED_VISITOR");
        if(body.has("confirmed") && !body.get("confirmed").isBoolean())invalid();
        if(scoped && (!body.has("confirmed") || !body.get("confirmed").booleanValue()))invalid();
        var configured=new java.util.ArrayList<InvitationGrant>();
        if(body.has("grants")) {
            var rows=body.get("grants");if(!rows.isArray() || rows.size()>10)invalid();
            for(var row:rows){if(!row.isObject() || row.size()!=3 || !row.has("capability") || !row.get("capability").isString() || !row.has("scopeId") || !row.has("expiresAt"))invalid();
                configured.add(new InvitationGrant(row.get("capability").stringValue(),uuid(row.get("scopeId")),expiry(row.get("expiresAt"))));}
        }
        UUID target=body.has("targetPrincipalId")&&!body.get("targetPrincipalId").isNull()?uuid(body.get("targetPrincipalId")):null;
        var serverGrants=new java.util.ArrayList<MemberInvitationOwner.Grant>();if(body.has("serverEntitlements")){var rows=body.get("serverEntitlements");if(!rows.isArray() || rows.size()>10)invalid();for(var row:rows){if(!row.isObject() || row.size()!=3 || !row.has("serverId") || !row.has("expiresAt") || !row.has("expectedServerRevision"))invalid();serverGrants.add(new MemberInvitationOwner.Grant(uuid(row.get("serverId")),expiry(row.get("expiresAt")),version(row.get("expectedServerRevision"),false)));}}
        String reason=null;if(body.has("reason")){if(!body.get("reason").isString() || body.get("reason").stringValue().length()>512)invalid();reason=body.get("reason").stringValue();}if(!serverGrants.isEmpty() && (!body.has("confirmed") || !body.get("confirmed").booleanValue() || reason==null))invalid();if(serverGrants.isEmpty() && reason!=null)invalid();
        var command=new PlatformEntryService.IssueCommand(kind,target,integer(body,"maxRedemptions",1),integer(body,"lifetimeDays",7),List.copyOf(configured),List.copyOf(serverGrants),reason);
        return response(request,service.issue(actor(request,auth),command,key,RequestIdFilter.requestId(request)));
    }
    private static int integer(JsonNode body,String field,int fallback){if(!body.has(field)||body.get(field).isNull())return fallback;var value=body.get(field);if(!value.isIntegralNumber() || !value.canConvertToInt())invalid();return value.intValue();}
    private static UUID uuid(JsonNode node){if(node==null || !node.isString() || !node.stringValue().matches("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}"))invalid();return UUID.fromString(node.stringValue());}
    private static Instant expiry(JsonNode node){if(node.isNull())return null;if(!node.isString() || !node.stringValue().matches("[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}(\\.[0-9]{1,6})?Z"))invalid();try{return Instant.parse(node.stringValue());}catch(java.time.DateTimeException bad){throw new ApiException(ApiErrorCode.INVALID_REQUEST);}}
    private static void invalid(){throw new ApiException(ApiErrorCode.INVALID_REQUEST);}
    private static String version(JsonNode node,boolean positive){if(node==null || !node.isString() || !node.stringValue().matches(positive?"[1-9][0-9]{0,18}":"0|[1-9][0-9]{0,18}"))invalid();try{Long.parseLong(node.stringValue());return node.stringValue();}catch(NumberFormatException bad){throw new ApiException(ApiErrorCode.INVALID_REQUEST);}}
    @GetMapping("/api/v1/admin/invitations/{id}")
    public ResponseEntity<ApiResponse<PlatformEntryService.Inspect>> detail(@PathVariable UUID id,HttpServletRequest request,Authentication auth) {
        return response(request,service.administratorDetail(actor(request,auth),id,RequestIdFilter.requestId(request)));
    }
    @PostMapping("/api/v1/admin/invitations/{id}/revoke")
    public ResponseEntity<Void> revoke(@PathVariable UUID id,HttpServletRequest request,Authentication auth) {
        service.revoke(actor(request,auth),id,RequestIdFilter.requestId(request));return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }
    @GetMapping("/api/v1/me/invitation-redemptions/{id}")
    public ResponseEntity<ApiResponse<PlatformEntryService.Bundle>> bundle(@PathVariable UUID id,HttpServletRequest request,Authentication auth) {
        return response(request,service.ownBundle(actor(request,auth),id,RequestIdFilter.requestId(request)));
    }
    @PostMapping(path="/api/v1/me/invitation-redemptions/{id}/server-consents",consumes="application/json")
    public ResponseEntity<ApiResponse<PlatformEntryService.Bundle>> consent(@PathVariable UUID id,HttpServletRequest request,Authentication auth) {
        if(request.getQueryString()!=null)invalid();
        var body=org.las.log.api.BoundedBrowserJson.read(request,8192);
        if(body==null || !body.isObject() || body.size()!=3 || !body.has("revision") || !body.has("changes")
                || !body.has("confirmed") || !body.get("confirmed").isBoolean() || !body.get("confirmed").booleanValue())invalid();
        return response(request,service.updateConsents(actor(request,auth),id,Long.parseLong(version(body.get("revision"),false)),
                consents(body.get("changes")),RequestIdFilter.requestId(request)));
    }
    private static List<MemberInvitationOwner.Consent> consents(JsonNode rows) {
        if(!rows.isArray() || rows.size()>10)invalid();
        var result=new java.util.ArrayList<MemberInvitationOwner.Consent>(rows.size());
        var seen=new java.util.HashSet<UUID>();
        for(var row:rows) {
            if(!row.isObject() || row.size()!=4 || !row.has("serverId") || !row.has("rulesId") || !row.has("rulesVersion") || !row.has("serverRevision"))invalid();
            UUID server=uuid(row.get("serverId"));if(!seen.add(server))invalid();
            result.add(new MemberInvitationOwner.Consent(server,uuid(row.get("rulesId")),version(row.get("rulesVersion"),true),version(row.get("serverRevision"),false)));
        }
        return List.copyOf(result);
    }
    private EntryActor actor(HttpServletRequest request,Authentication auth) {
        if(!(auth instanceof OAuth2AuthenticationToken oauth) || !(oauth.getPrincipal() instanceof OidcUser user)) throw new ApiException(ApiErrorCode.AUTHENTICATION_REQUIRED);
        try{return new EntryActor(user.getIssuer().toString(),UUID.fromString(user.getSubject()),clients.currentLogin(auth,request));}
        catch(org.las.log.identity.session.SecurityStateException unavailable){throw new ApiException(
                CustodyAuthorizedClientRepository.confirmedEnded(request)?ApiErrorCode.SESSION_EXPIRED:ApiErrorCode.AUTHENTICATION_STATE_UNAVAILABLE);}
    }
    @ExceptionHandler(ApiException.class)
    public void rejected(HttpServletRequest request,jakarta.servlet.http.HttpServletResponse response,Authentication auth,ApiException denied) throws java.io.IOException {
        if(denied.code()==ApiErrorCode.SSO_ACCESS_DENIED || denied.code()==ApiErrorCode.SESSION_EXPIRED) {
            try{clients.removeAuthorizedClient("las-sso",auth,request,response);}
            catch(RuntimeException unavailable){errors.write(request,response,ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);return;}
            finally{org.springframework.security.core.context.SecurityContextHolder.clearContext();}
        }
        errors.write(request,response,denied.code());
    }
    @ExceptionHandler(org.las.log.identity.access.SsoStateUnavailableException.class)
    public void ssoUnavailable(HttpServletRequest request,jakarta.servlet.http.HttpServletResponse response,
            org.las.log.identity.access.SsoStateUnavailableException failure) throws java.io.IOException {
        errors.write(request,response,ApiErrorCode.SSO_STATE_UNAVAILABLE);
    }
    private static <T>ResponseEntity<ApiResponse<T>> response(HttpServletRequest request,T value) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ApiResponse.of(request,value));
    }
}
