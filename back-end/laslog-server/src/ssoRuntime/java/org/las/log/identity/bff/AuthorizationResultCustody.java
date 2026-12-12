package org.las.log.identity.bff;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.las.log.identity.session.EncryptedTokenSnapshot;
import org.las.log.identity.session.SecurityStateProperties;
import org.las.log.identity.session.TokenSnapshot;
import org.las.log.identity.session.TokenSnapshotCipher;
import org.las.sso.client.LasSsoRevocationSubmission;
import org.las.sso.client.LasSsoRevocationTaskSink;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.web.filter.OncePerRequestFilter;

/** Failed/late initial protocol results never vanish just because identity validation failed. */
final class AuthorizationResultCustody extends OncePerRequestFilter {
    private final ThreadLocal<Received> current = new ThreadLocal<>();
    private final Map<UUID, Received> pending = new ConcurrentHashMap<>();
    private final TokenSnapshotCipher cipher;
    private final LasSsoRevocationTaskSink sink;
    private final UUID generation = UUID.randomUUID();

    AuthorizationResultCustody(SecurityStateProperties keys, LasSsoRevocationTaskSink sink) {
        this.cipher = keys.cipher();
        this.sink = sink;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !"GET".equals(request.getMethod())
                || !"/login/oauth2/code/las-sso".equals(request.getRequestURI());
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        try {
            chain.doFilter(request, response);
        } finally {
            var received = current.get();
            current.remove();
            if (received != null
                    && request.getAttribute(LasSsoRevocationSubmission.REQUEST_ATTRIBUTE)
                            != LasSsoRevocationSubmission.ACCEPTED) {
                pending.put(received.id, received);
                repair(received);
            }
        }
    }

    void received(ClientRegistration registration, TokenSnapshot snapshot) {
        UUID id = UUID.randomUUID();
        current.set(
                new Received(
                        id,
                        registration,
                        cipher.encrypt(
                                generation, id, registration.getRegistrationId(), snapshot)));
    }

    void recover(int limit) {
        int processed = 0;
        for (var received : pending.values()) {
            if (processed++ >= limit) break;
            repair(received);
        }
    }

    private void repair(Received received) {
        try {
            var snapshot =
                    cipher.decrypt(
                            generation,
                            received.id,
                            received.registration.getRegistrationId(),
                            received.encrypted);
            var refresh = snapshot.refreshToken();
            sink.submit(
                    received.registration,
                    refresh == null ? snapshot.accessToken().value() : refresh.value(),
                    refresh == null ? "access_token" : "refresh_token");
            pending.remove(received.id, received);
        } catch (RuntimeException unavailable) {
            /* encrypted same-process pending work retries on the next bounded tick */
        }
    }

    private record Received(
            UUID id, ClientRegistration registration, EncryptedTokenSnapshot encrypted) {
        @Override
        public String toString() {
            return "AuthorizationResult[REDACTED]";
        }
    }
}
