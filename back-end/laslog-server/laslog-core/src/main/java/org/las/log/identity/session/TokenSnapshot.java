package org.las.log.identity.session;

import java.time.Instant;
import java.util.Set;

/** Access/refresh snapshot held only inside a restricted custody or verified refresh flow. */
public record TokenSnapshot(Token accessToken, Token refreshToken, Set<String> scopes,
                            String principalName, String accessTokenType) {
    /** Legacy storage fixtures have no authenticated client owner metadata. */
    public TokenSnapshot(Token accessToken, Token refreshToken, Set<String> scopes) {
        this(accessToken, refreshToken, scopes, null, "Bearer");
    }

    public TokenSnapshot {
        if (accessToken == null || scopes == null || scopes.size() > 128
                || scopes.stream().anyMatch(scope -> scope == null || scope.isBlank() || scope.length() > 512)) {
            throw new SecurityStateException();
        }
        scopes = Set.copyOf(scopes);
        if (!"Bearer".equals(accessTokenType) || (principalName != null
                && !principalName.matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"))) {
            throw new SecurityStateException();
        }
    }

    @Override
    public String toString() { return "TokenSnapshot[REDACTED]"; }

    public record Token(String value, Instant issuedAt, Instant expiresAt) {
        public Token {
            if (value == null || value.isBlank() || value.length() > 32768 || issuedAt == null
                    || (expiresAt != null && !expiresAt.isAfter(issuedAt))) {
                throw new SecurityStateException();
            }
        }

        @Override
        public String toString() { return "Token[REDACTED]"; }
    }
}
