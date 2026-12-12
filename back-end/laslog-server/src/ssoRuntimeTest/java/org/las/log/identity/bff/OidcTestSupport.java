package org.las.log.identity.bff;

import static java.nio.charset.StandardCharsets.UTF_8;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.net.URLDecoder;
import java.util.HashMap;
import java.util.Map;

final class OidcTestSupport {
    private OidcTestSupport() {}

    static Map<String, String> query(String text) {
        var result = new HashMap<String, String>();
        for (String pair : text.split("&")) {
            var parts = pair.split("=", 2);
            result.put(
                    URLDecoder.decode(parts[0], UTF_8),
                    URLDecoder.decode(parts.length == 2 ? parts[1] : "", UTF_8));
        }
        return result;
    }

    static String signed(RSAKey key, JWTClaimsSet claims, String type) throws JOSEException {
        var token =
                new SignedJWT(
                        new JWSHeader.Builder(JWSAlgorithm.RS256)
                                .keyID(key.getKeyID())
                                .type(new JOSEObjectType(type))
                                .build(),
                        claims);
        token.sign(new RSASSASigner(key));
        return token.serialize();
    }
}
