package org.las.log.gateway;

import java.util.UUID;
import org.las.log.api.*;
import org.las.log.identity.session.SecurityStateProperties;
import org.las.log.platform.entry.InvitationSecrets;

/** Separate digest-key ring and domain; never persist or stringify the raw Bearer credential. */
public final class GatewayCredentials {
    private final InvitationSecrets secrets;
    public GatewayCredentials(GatewayProperties properties) {
        secrets = new InvitationSecrets(new SecurityStateProperties(true, properties.activeDigestKeyId(), properties.digestKeys()),
            "LASLOG gateway service credential v1");
    }
    public InvitationSecrets.Issued issue(UUID gateway) { return secrets.issue(gateway); }
    public UUID reference(String token) {
        try { return secrets.reference(token); }
        catch (ApiException invalid) { throw new ApiException(ApiErrorCode.AUTHENTICATION_REQUIRED); }
    }
    public boolean matches(String token, String keyId, String digest) { return secrets.matches(token, keyId, digest); }
}
