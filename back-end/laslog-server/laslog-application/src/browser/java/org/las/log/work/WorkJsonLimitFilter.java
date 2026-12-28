package org.las.log.work;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.*;
import java.util.regex.Pattern;
import org.las.log.api.*;
import org.springframework.web.filter.OncePerRequestFilter;

/** JSON-only entry guard; raw uploads retain their original bounded streaming path. */
public final class WorkJsonLimitFilter extends OncePerRequestFilter {
    private static final String ID = "[0-9a-fA-F-]{36}";
    private static final Pattern NORMAL =
            Pattern.compile(
                    "/api/v1/works(?:/"
                            + ID
                            + "(?:/(?:content|lifecycle|visibility|visitor-admission|file-uses|attribution-requests|attribution-requests/"
                            + ID
                            + "(?:/response)?|attributions/"
                            + ID
                            + "|files/"
                            + ID
                            + "|deletion-requests|deletion-requests/"
                            + ID
                            + "/cancel))?)?");
    private static final Pattern PLATFORM =
            Pattern.compile(
                    "/api/v1/platform/(?:projects/"
                            + ID
                            + "/work-interventions|works/"
                            + ID
                            + "/(?:interventions/(?:content|lifecycle|visibility|visitor-admission|file-uses|attribution-requests|attribution-requests/"
                            + ID
                            + "|attributions/"
                            + ID
                            + "|draft|files/"
                            + ID
                            + "|deletion-requests|deletion-requests/"
                            + ID
                            + "/cancel)|deletion-requests/"
                            + ID
                            + "/hold))");
    private static final Pattern ANNOUNCEMENT =
            Pattern.compile(
                    "/api/v1/(?:announcements(?:/"
                            + ID
                            + "/(?:commands|acknowledgements|pin|draft(?:/files)?))?|platform/(?:announcement-interventions|announcements/"
                            + ID
                            + "/interventions/(?:commands|pin|draft(?:/files)?)))");
    private static final Pattern PROJECT_CONTENT =
            Pattern.compile(
                    "/api/v1/projects/"
                            + ID
                            + "/(?:media/(?:description|cover|post/attempts)|business-status|completions/reference-targets|posts(?:/"
                            + ID
                            + "(?:/(?:pin|like))?)?)");
    private static final Pattern POLL =
            Pattern.compile("/api/v1/polls(?:/" + ID + "/(?:commands|ballots))?");
    private static final Pattern INVESTIGATION =
            Pattern.compile(
                    "/api/v1/platform/(?:polls/"
                            + ID
                            + "/investigations|announcements/"
                            + ID
                            + "/investigations(?:/files/"
                            + ID
                            + "/content)?)");
    private final int maximum;
    private final ApiErrorWriter errors;

    public WorkJsonLimitFilter(WorkProperties properties, ApiErrorWriter errors) {
        maximum = properties.http().jsonMaxBytes();
        this.errors = errors;
    }

    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !(request.getMethod().equals("POST")
                        || request.getMethod().equals("PUT")
                        || request.getMethod().equals("DELETE"))
                || !(NORMAL.matcher(request.getRequestURI()).matches()
                        || PLATFORM.matcher(request.getRequestURI()).matches()
                        || ANNOUNCEMENT.matcher(request.getRequestURI()).matches()
                        || POLL.matcher(request.getRequestURI()).matches()
                        || PROJECT_CONTENT.matcher(request.getRequestURI()).matches()
                        || INVESTIGATION.matcher(request.getRequestURI()).matches());
    }

    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        try {
            var media =
                    org.springframework.http.MediaType.parseMediaType(
                            request.getContentType() == null ? "" : request.getContentType());
            if (!media.getType().equals("application") || !media.getSubtype().equals("json")) {
                errors.write(request, response, ApiErrorCode.UNSUPPORTED_MEDIA_TYPE);
                return;
            }
        } catch (org.springframework.http.InvalidMediaTypeException invalid) {
            errors.write(request, response, ApiErrorCode.UNSUPPORTED_MEDIA_TYPE);
            return;
        }
        if (request.getContentLengthLong() > maximum) {
            errors.write(request, response, ApiErrorCode.FILE_LIMIT_EXCEEDED);
            return;
        }
        var source = request.getInputStream();
        byte[] body = source.readNBytes(maximum);
        if (source.read() != -1) {
            errors.write(request, response, ApiErrorCode.FILE_LIMIT_EXCEEDED);
            return;
        }
        var wrapper =
                new HttpServletRequestWrapper(request) {
                    public ServletInputStream getInputStream() {
                        var input = new ByteArrayInputStream(body);
                        return new ServletInputStream() {
                            public int read() {
                                return input.read();
                            }

                            public int read(byte[] bytes, int offset, int count) {
                                return input.read(bytes, offset, count);
                            }

                            public boolean isFinished() {
                                return input.available() == 0;
                            }

                            public boolean isReady() {
                                return true;
                            }

                            public void setReadListener(ReadListener listener) {
                                throw new IllegalStateException("Synchronous JSON only");
                            }
                        };
                    }

                    public BufferedReader getReader() {
                        return new BufferedReader(
                                new InputStreamReader(
                                        getInputStream(), java.nio.charset.StandardCharsets.UTF_8));
                    }
                };
        chain.doFilter(wrapper, response);
    }
}
