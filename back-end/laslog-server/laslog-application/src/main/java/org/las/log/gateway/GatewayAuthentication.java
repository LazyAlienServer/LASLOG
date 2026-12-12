package org.las.log.gateway;

import java.util.List;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

/** Deliberately not an OAuth2/human principal; raw credential is never retained in the context. */
public final class GatewayAuthentication extends AbstractAuthenticationToken {
    private final GatewayServiceIdentity.Proof identity;
    public GatewayAuthentication(GatewayServiceIdentity.Proof identity) {
        super(List.of(new SimpleGrantedAuthority("GATEWAY_SERVICE")));this.identity=identity;super.setAuthenticated(true);
    }
    @Override public Object getCredentials() { return null; }
    @Override public GatewayServiceIdentity.Proof getPrincipal() { return identity; }
    @Override public String getName() { return identity.gatewayId().toString(); }
}
