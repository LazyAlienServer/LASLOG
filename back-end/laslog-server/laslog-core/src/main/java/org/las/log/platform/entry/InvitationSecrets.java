package org.las.log.platform.entry;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.las.log.identity.session.SecurityStateProperties;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;

/** Domain-separated keyed invitation digest. Raw bearer appears only in first issuance. */
public final class InvitationSecrets {
    public record Issued(String token, String keyId, String digest) {
        @Override public String toString() { return "InvitationSecret[REDACTED]"; }
    }
    private final String active;
    private final Map<String,SecretKeySpec> keys;
    private final SecureRandom random=new SecureRandom();
    private final String domain;
    public InvitationSecrets(SecurityStateProperties properties) {
        this(properties,"LASLOG onboarding invitation v1");
    }
    public InvitationSecrets(SecurityStateProperties properties,String domain) {
        this.domain=domain;
        active=properties.activeKeyId(); var accepted=new HashMap<String,SecretKeySpec>();
        properties.tokenKeys().forEach((id,key)-> {
            byte[] decoded=Base64.getDecoder().decode(key);
            if(!id.matches("[A-Za-z0-9._-]{1,128}") || decoded.length!=32) throw new IllegalArgumentException("Invalid invitation key configuration");
            accepted.put(id,new SecretKeySpec(decoded,"HmacSHA256")); java.util.Arrays.fill(decoded,(byte)0);
        });
        if(!accepted.containsKey(active)) throw new IllegalArgumentException("Missing invitation active key");
        keys=Map.copyOf(accepted);
    }
    public Issued issue(UUID id) {
        byte[] bytes=new byte[32]; random.nextBytes(bytes);
        String token=id+"."+Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        java.util.Arrays.fill(bytes,(byte)0);
        return new Issued(token,active,digest(active,token));
    }
    public UUID reference(String token) {
        if(token==null || !token.matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.[A-Za-z0-9_-]{43}")) {
            throw new ApiException(ApiErrorCode.INVITATION_UNAVAILABLE);
        }
        return UUID.fromString(token.substring(0,36));
    }
    public boolean matches(String token,String keyId,String expected) {
        return MessageDigest.isEqual(digest(keyId,token).getBytes(StandardCharsets.US_ASCII),expected.getBytes(StandardCharsets.US_ASCII));
    }
    private String digest(String keyId,String token) {
        try {
            if(!keys.containsKey(keyId)) throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
            var mac=Mac.getInstance("HmacSHA256");mac.init(keys.get(keyId));
            return HexFormat.of().formatHex(mac.doFinal((domain+"\u0000"+token).getBytes(StandardCharsets.UTF_8)));
        } catch(java.security.GeneralSecurityException failure) {throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);}
    }
}
