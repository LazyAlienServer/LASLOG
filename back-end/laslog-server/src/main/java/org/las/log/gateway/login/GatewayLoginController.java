package org.las.log.gateway.login;

import jakarta.servlet.http.HttpServletRequest;
import java.nio.ByteBuffer;
import java.nio.charset.*;
import java.util.*;
import org.las.log.api.*;
import org.las.log.gateway.GatewayAuthentication;
import org.las.log.gateway.GatewayServiceIdentity;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import static org.las.log.gateway.login.LoginProtocol.*;

@RestController
@ConditionalOnProperty(prefix="laslog.gateway.login",name="enabled",havingValue="true")
public final class GatewayLoginController {
    @GetMapping("/api/v1/gateway/native-connections/{handle}/closure") public ResponseEntity<?> closure(@PathVariable String handle,HttpServletRequest request,Authentication auth){return response(request,200,service.physicalClosure(proof(auth),uuid(handle)));}
    private final GatewayLoginService service;
    private static final JsonMapper json=JsonMapper.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).enable(tools.jackson.databind.DeserializationFeature.FAIL_ON_TRAILING_TOKENS).build();
    public GatewayLoginController(GatewayLoginService service) {this.service=service;}
    @PostMapping("/api/v1/gateway/login-attempts") public ResponseEntity<?> attempt(HttpServletRequest request,Authentication auth) {
        var body=body(request);shape(body,"operationId","gatewayConnectionId","hello");var hello=body.get("hello");shape(hello,"exactName","clientProtocol","effectiveProtocol","uuidSource","declaredUuid");
        var command=new AttemptRequest(operation(body,request),uuid(body,"gatewayConnectionId"),new Hello(text(hello,"exactName"),integer(hello,"clientProtocol"),integer(hello,"effectiveProtocol"),text(hello,"uuidSource"),nullableUuid(hello,"declaredUuid")));
        return response(request,201,service.decide(proof(auth),command));
    }
    @PostMapping("/api/v1/gateway/login-attempts/{id}/outcome") public ResponseEntity<?> outcome(@PathVariable String id,HttpServletRequest request,Authentication auth) {
        var body=body(request);shape(body,"operationId","identity");return response(request,200,service.outcome(proof(auth),uuid(id),new OutcomeRequest(operation(body,request),identity(body.get("identity")))));
    }
    @PostMapping("/api/v1/gateway/connections") public ResponseEntity<?> register(HttpServletRequest request,Authentication auth) {
        var body=body(request);shape(body,"operationId","attemptId","original","effective");var effective=body.get("effective");shape(effective,"uuid","exactName","mode");
        var command=new RegistrationRequest(operation(body,request),uuid(body,"attemptId"),identity(body.get("original")),new Effective(uuid(effective,"uuid"),text(effective,"exactName"),text(effective,"mode")));
        var registered=service.register(proof(auth),command);
        return ResponseEntity.created(java.net.URI.create("/api/v1/gateway/connections/"+registered.connectionId())).cacheControl(CacheControl.noStore()).body(ApiResponse.of(request,registered));
    }
    @GetMapping("/api/v1/gateway/connections/{id}") public ResponseEntity<?> read(@PathVariable String id,@RequestHeader("X-Operation-Id") String operation,HttpServletRequest request,Authentication auth) {
        return response(request,200,service.read(proof(auth),uuid(id),uuid(operation)));
    }
    @PostMapping("/api/v1/gateway/connections/{id}/end") public ResponseEntity<?> end(@PathVariable String id,HttpServletRequest request,Authentication auth) {
        var body=body(request);shape(body,"operationId","nativeHandle","reason");return response(request,200,service.endConnection(proof(auth),uuid(id),new EndRequest(operation(body,request),uuid(body,"nativeHandle"),text(body,"reason"))));
    }
    @PostMapping("/api/v1/gateway/native-connections/{handle}/end") public ResponseEntity<?> nativeEnd(@PathVariable String handle,HttpServletRequest request,Authentication auth) {
        var body=body(request);shape(body,"operationId","reason","sequence","kind","outcome","closeCause");Long sequence=body.get("sequence").isNull()?null:sequence(body,"sequence");
        return response(request,200,service.endNative(proof(auth),uuid(handle),new NativeEndRequest(operation(body,request),text(body,"reason"),sequence,nullableText(body,"kind"),nullableText(body,"outcome"),nullableText(body,"closeCause"))));
    }
    public static JsonNode readBody(HttpServletRequest request) {return body(request);}
    private static JsonNode body(HttpServletRequest request) {
        try {
            if(request.getContentType()==null || !MediaType.APPLICATION_JSON.isCompatibleWith(MediaType.parseMediaType(request.getContentType())))throw new ApiException(ApiErrorCode.UNSUPPORTED_MEDIA_TYPE);
            byte[] bytes=request.getInputStream().readNBytes(32769);if(bytes.length>32768)invalid();
            String text=StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString();
            var body=json.readTree(text);if(body==null || !body.isObject())invalid();return body;
        } catch(ApiException denied){throw denied;}catch(Exception invalid){throw new ApiException(ApiErrorCode.INVALID_REQUEST);}
    }
    private static GatewayServiceIdentity.Proof proof(Authentication auth) {if(!(auth instanceof GatewayAuthentication gateway))throw new ApiException(ApiErrorCode.AUTHENTICATION_REQUIRED);return gateway.getPrincipal();}
    private static void shape(JsonNode body,String... fields) {if(body==null || !body.isObject() || body.size()!=fields.length || Arrays.stream(fields).anyMatch(name->!body.has(name)))invalid();}
    private static String text(JsonNode body,String field) {if(!body.get(field).isString())invalid();return body.get(field).stringValue();}
    private static String nullableText(JsonNode body,String field) {return body.get(field).isNull()?null:text(body,field);}
    private static UUID nullableUuid(JsonNode body,String field) {return body.get(field).isNull()?null:uuid(body,field);}
    private static UUID uuid(JsonNode body,String field) {return uuid(text(body,field));}
    private static UUID uuid(String value) {if(value==null || !value.matches("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}"))invalid();return UUID.fromString(value);}
    private static long sequence(JsonNode body,String field) {var value=body.get(field);if(!value.isIntegralNumber() || !value.canConvertToLong() || value.longValue()<1 || value.longValue()>9007199254740991L)invalid();return value.longValue();}
    private static int integer(JsonNode body,String field) {long value=sequence(body,field);if(value>Integer.MAX_VALUE)invalid();return (int)value;}
    private static Identity identity(JsonNode body) {shape(body,"nativeHandle","sequence","mode","uuid","exactName");return new Identity(uuid(body,"nativeHandle"),sequence(body,"sequence"),text(body,"mode"),uuid(body,"uuid"),text(body,"exactName"));}
    private static UUID operation(JsonNode body,HttpServletRequest request) {UUID operation=uuid(body,"operationId");if(Collections.list(request.getHeaders("Idempotency-Key")).size()!=1 || !operation.toString().equals(request.getHeader("Idempotency-Key")))invalid();return operation;}
    private static ResponseEntity<?> response(HttpServletRequest request,int status,Object body) {return ResponseEntity.status(status).cacheControl(CacheControl.noStore()).body(ApiResponse.of(request,body));}
    private static void invalid() {throw new ApiException(ApiErrorCode.INVALID_REQUEST);}
}
