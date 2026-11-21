package org.las.log.api;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** Shared JSON response for authentication/authorization filters, which bypass MVC advice. */
@Component
public final class ApiErrorWriter {

    private final JsonMapper mapper;

    public ApiErrorWriter(JsonMapper mapper) {
        this.mapper = mapper;
    }

    public void write(HttpServletRequest request, HttpServletResponse response, ApiErrorCode code) throws IOException {
        if (request.getAttribute(org.las.log.work.WorkFileReadScope.ATTRIBUTE) instanceof org.las.log.work.WorkFileReadScope scope && scope.handedOff()) {
            throw new IOException("Binary response cannot be replaced with JSON");
        }
        if (response.isCommitted()) {
            return;
        }
        response.setStatus(code.status().value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        String id = RequestIdFilter.requestId(request);
        response.setHeader(RequestIdFilter.HEADER, id);
        response.getWriter().write(mapper.writeValueAsString(ApiErrorResponse.of(id, code)));
    }
}
