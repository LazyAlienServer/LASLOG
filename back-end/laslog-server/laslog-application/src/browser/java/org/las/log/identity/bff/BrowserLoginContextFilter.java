package org.las.log.identity.bff;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import org.las.log.identity.session.sdk.CustodyAuthorizedClientRepository;
import org.springframework.security.web.header.HeaderWriterFilter;

/** Exposes the admitted login's noncredential context on successful logout preparation reads. */
final class BrowserLoginContextFilter extends HeaderWriterFilter {
    static final String HEADER = "X-Laslog-Login-Context";

    BrowserLoginContextFilter(CustodyAuthorizedClientRepository clients) {
        super(
                List.of(
                        (request, response) -> {
                            if (response.getStatus() != HttpServletResponse.SC_OK) return;
                            var context = clients.loginContext(request);
                            if (context == null) return;
                            String marker = context.toString();
                            if ("/api/auth/csrf".equals(request.getRequestURI())) {
                                // Proof stays public; confirm only an already-known marker.
                                var values = request.getHeaders(HEADER);
                                if (!values.hasMoreElements()
                                        || !marker.equals(values.nextElement())
                                        || values.hasMoreElements()) return;
                            }
                            response.setHeader(HEADER, marker);
                        }));
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        if (!"GET".equals(request.getMethod())) return true;
        return switch (request.getRequestURI()) {
            case "/api/auth/session", "/api/auth/csrf", "/api/v1/entry-state" -> false;
            default -> true;
        };
    }
}
