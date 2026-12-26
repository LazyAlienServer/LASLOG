package org.las.log.work;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.util.*;
import java.util.regex.Pattern;
import org.las.log.storage.ContentFileReadScope;
import org.las.log.storage.ContentStorageCoordinator;
import org.las.log.storage.ContentStorageSettings;
import org.las.log.time.TimeAuthority;
import org.springframework.web.filter.OncePerRequestFilter;

public final class WorkFileReadScopeFilter extends OncePerRequestFilter {
    private static final Pattern CONTENT =
            Pattern.compile(
                    "/api/v1/(?:(?:works|announcements|polls)/[0-9a-fA-F-]{36}/files/[0-9a-fA-F-]{36}/content"
                            + "|projects/[0-9a-fA-F-]{36}/media/(?:(?:description|cover)/[0-9a-fA-F-]{36}/content"
                            + "|(?:task|task-completion|stage|milestone|post|completion)/[0-9a-fA-F-]{36}/[0-9a-fA-F-]{36}/content"
                            + "|cover/[0-9a-fA-F-]{36}/thumbnail)"
                            + "|me/project-invitations/[0-9a-fA-F-]{36}/brief/cover/[0-9]{1,19}/[0-9a-fA-F-]{36}/thumbnail)");
    private static final Pattern INVESTIGATION =
            Pattern.compile(
                    "/api/v1/platform/announcements/[0-9a-fA-F-]{36}/investigations/files/[0-9a-fA-F-]{36}/content");
    private final ContentStorageSettings properties;
    private final ContentStorageCoordinator coordinator;
    private final TimeAuthority time;

    public WorkFileReadScopeFilter(
            WorkProperties properties, ContentStorageCoordinator coordinator, TimeAuthority time) {
        this.properties = properties.storageSettings();
        this.coordinator = coordinator;
        this.time = time;
    }

    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !((request.getMethod().equals("GET") || request.getMethod().equals("HEAD"))
                        && CONTENT.matcher(request.getRequestURI()).matches()
                || request.getMethod().equals("POST")
                        && INVESTIGATION.matcher(request.getRequestURI()).matches());
    }

    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        try (var scope = new ContentFileReadScope(properties, coordinator, time)) {
            request.setAttribute(ContentFileReadScope.ATTRIBUTE, scope);
            var wrapper =
                    new HttpServletRequestWrapper(request) {
                        public String getHeader(String name) {
                            return scope.suppressRange() && name.equalsIgnoreCase("Range")
                                    ? null
                                    : super.getHeader(name);
                        }

                        public Enumeration<String> getHeaders(String name) {
                            return scope.suppressRange() && name.equalsIgnoreCase("Range")
                                    ? Collections.emptyEnumeration()
                                    : super.getHeaders(name);
                        }

                        public Enumeration<String> getHeaderNames() {
                            var names = Collections.list(super.getHeaderNames());
                            if (scope.suppressRange())
                                names.removeIf(name -> name.equalsIgnoreCase("Range"));
                            return Collections.enumeration(names);
                        }
                    };
            try {
                chain.doFilter(wrapper, response);
            } catch (IOException | ServletException | RuntimeException error) {
                scope.failed();
                throw error;
            } finally {
                if (response.getStatus() >= 400) scope.failed();
            }
        }
    }
}
