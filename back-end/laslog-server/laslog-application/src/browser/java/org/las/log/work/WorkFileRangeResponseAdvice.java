package org.las.log.work;

import org.springframework.core.MethodParameter;
import org.springframework.core.io.Resource;
import org.springframework.http.*;
import org.springframework.http.converter.*;
import org.springframework.http.server.*;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;

@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(
        name = {"laslog.onboarding.enabled", "laslog.sso.enabled"},
        havingValue = "true")
@ControllerAdvice(
        assignableTypes = {
            WorkFileController.class,
            ProjectMediaController.class,
            ProjectCompletionMediaController.class,
            ProjectPostMediaController.class,
            org.las.log.announcement.AnnouncementController.class,
            org.las.log.poll.PollFileController.class
        })
public final class WorkFileRangeResponseAdvice implements ResponseBodyAdvice<Object> {
    @Override
    public boolean supports(
            MethodParameter parameter, Class<? extends HttpMessageConverter<?>> converter) {
        return ResourceHttpMessageConverter.class.isAssignableFrom(converter);
    }

    @Override
    public Object beforeBodyWrite(
            Object body,
            MethodParameter parameter,
            MediaType media,
            Class<? extends HttpMessageConverter<?>> converter,
            ServerHttpRequest request,
            ServerHttpResponse response) {
        if (body instanceof Resource
                && response instanceof ServletServerHttpResponse servlet
                && servlet.getServletResponse().getStatus() == 416) {
            response.getHeaders().remove(HttpHeaders.CONTENT_DISPOSITION);
            response.getHeaders().remove(HttpHeaders.CONTENT_TYPE);
            response.getHeaders().setContentLength(0);
            return null;
        }
        return body;
    }
}
