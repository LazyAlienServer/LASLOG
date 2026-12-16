package org.las.log.identity.session;

import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("laslog.sso.security-state")
public record SecurityStateProperties(
        boolean enabled, String activeKeyId, Map<String, String> tokenKeys) {
    public TokenSnapshotCipher cipher() {
        try {
            var keys = new HashMap<String, byte[]>();
            if (tokenKeys != null)
                tokenKeys.forEach((id, key) -> keys.put(id, Base64.getDecoder().decode(key)));
            return new TokenSnapshotCipher(activeKeyId, keys);
        } catch (RuntimeException exception) {
            throw new SecurityStateException();
        }
    }

    @Override
    public String toString() {
        return "SecurityStateProperties[enabled=" + enabled + ", keys=REDACTED]";
    }
}
