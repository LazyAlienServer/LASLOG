package org.las.log.identity.bff;

import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.proc.DefaultJOSEObjectTypeVerifier;
import com.nimbusds.jwt.SignedJWT;
import org.springframework.security.oauth2.client.oidc.authentication.OidcIdTokenDecoderFactory;
import org.springframework.security.oauth2.client.oidc.authentication.OidcIdTokenValidator;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtDecoderFactory;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.JwtTypeValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

/** Spring public validators + owned bounded key retrieval; no identity authority from raw claims. */
final class BffTokenDecoders {
    private BffTokenDecoders() { }
    static JwtDecoderFactory<ClientRegistration> idTokens(BoundedJwksClient keys) {
        var cache = new ConcurrentHashMap<String,JwtDecoder>();
        return registration -> cache.computeIfAbsent(registration.getRegistrationId(), ignored -> {
            var decoder = NimbusJwtDecoder.withJwkSetUri(registration.getProviderDetails().getJwkSetUri())
                    .jwsAlgorithm(SignatureAlgorithm.RS256).restOperations(keys).build();
            decoder.setClaimSetConverter(OidcIdTokenDecoderFactory.createDefaultClaimTypeConverter());
            decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(new JwtTimestampValidator(), new OidcIdTokenValidator(registration)));
            return decoder;
        });
    }
    static JwtDecoder logout(BffProperties policy, BoundedJwksClient keys) {
        var decoder = NimbusJwtDecoder.withJwkSetUri(policy.jwkSetUri().toString())
                .jwsAlgorithm(SignatureAlgorithm.RS256).restOperations(keys).validateType(false)
                .jwtProcessorCustomizer(processor -> processor.setJWSTypeVerifier(new DefaultJOSEObjectTypeVerifier<>(new JOSEObjectType("logout+jwt"))))
                .build();
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(new JwtTimestampValidator(),
                new JwtIssuerValidator(policy.issuer().toString()), new JwtTypeValidator("logout+jwt")));
        return value -> {
            var verified = decoder.decode(value);
            try {
                var raw = SignedJWT.parse(value).getPayload().toJSONObject();
                if (raw == null) throw new BadJwtException("Invalid logout claims");
                for (String field : List.of("iss", "sub", "jti", "sid")) {
                    if (raw.containsKey(field) && !(raw.get(field) instanceof String)) throw new BadJwtException("Invalid logout identity");
                }
                return verified;
            } catch (java.text.ParseException failure) { throw new BadJwtException("Invalid logout claims"); }
        };
    }
}
