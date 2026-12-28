package org.las.log.api;

import jakarta.servlet.http.HttpServletRequest;
import org.las.log.identity.access.SsoStateUnavailableException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.HttpMediaTypeNotAcceptableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.ServletRequestBindingException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

@RestControllerAdvice(basePackages = "org.las.log")
public final class ApiExceptionHandler {

    private static final Logger LOGGER = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler(ApiException.class)
    ResponseEntity<ApiErrorResponse> known(ApiException failure, HttpServletRequest request)
            throws Exception {
        BinaryResponse.rethrowIfHandedOff(request, failure);
        return response(request, failure.code());
    }

    @ExceptionHandler(SsoStateUnavailableException.class)
    ResponseEntity<ApiErrorResponse> ssoUnavailable(
            SsoStateUnavailableException failure, HttpServletRequest request) throws Exception {
        BinaryResponse.rethrowIfHandedOff(request, failure);
        return response(request, ApiErrorCode.SSO_STATE_UNAVAILABLE);
    }

    @ExceptionHandler(AccessDeniedException.class)
    ResponseEntity<ApiErrorResponse> access(
            AccessDeniedException failure, HttpServletRequest request) throws Exception {
        BinaryResponse.rethrowIfHandedOff(request, failure);
        return response(request, ApiErrorCode.ACCESS_DENIED);
    }

    @ExceptionHandler(AuthenticationException.class)
    ResponseEntity<ApiErrorResponse> authentication(
            AuthenticationException failure, HttpServletRequest request) throws Exception {
        BinaryResponse.rethrowIfHandedOff(request, failure);
        return response(request, ApiErrorCode.AUTHENTICATION_REQUIRED);
    }

    @ExceptionHandler({
        HttpMessageNotReadableException.class,
        MethodArgumentTypeMismatchException.class,
        ServletRequestBindingException.class
    })
    ResponseEntity<ApiErrorResponse> malformed(Exception failure, HttpServletRequest request)
            throws Exception {
        BinaryResponse.rethrowIfHandedOff(request, failure);
        return response(request, ApiErrorCode.INVALID_REQUEST);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ApiErrorResponse> fields(
            MethodArgumentNotValidException failure, HttpServletRequest request) throws Exception {
        BinaryResponse.rethrowIfHandedOff(request, failure);
        var fields =
                failure.getBindingResult().getFieldErrors().stream()
                        .map(
                                error ->
                                        new ApiErrorResponse.FieldError(
                                                error.getField(),
                                                "INVALID_VALUE",
                                                "The field is invalid."))
                        .distinct()
                        .sorted(java.util.Comparator.comparing(ApiErrorResponse.FieldError::field))
                        .toList();
        return ResponseEntity.unprocessableEntity()
                .cacheControl(CacheControl.noStore())
                .body(
                        ApiErrorResponse.of(
                                RequestIdFilter.requestId(request),
                                ApiErrorCode.VALIDATION_FAILED,
                                fields));
    }

    @ExceptionHandler(HandlerMethodValidationException.class)
    ResponseEntity<ApiErrorResponse> values(
            HandlerMethodValidationException failure, HttpServletRequest request) throws Exception {
        BinaryResponse.rethrowIfHandedOff(request, failure);
        return response(
                request,
                failure.isForReturnValue()
                        ? ApiErrorCode.INTERNAL_ERROR
                        : ApiErrorCode.VALIDATION_FAILED);
    }

    @ExceptionHandler(NoResourceFoundException.class)
    ResponseEntity<ApiErrorResponse> missing(Exception failure, HttpServletRequest request)
            throws Exception {
        BinaryResponse.rethrowIfHandedOff(request, failure);
        return response(request, ApiErrorCode.RESOURCE_NOT_FOUND);
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    ResponseEntity<ApiErrorResponse> method(
            HttpRequestMethodNotSupportedException failure, HttpServletRequest request)
            throws Exception {
        BinaryResponse.rethrowIfHandedOff(request, failure);
        var builder =
                ResponseEntity.status(ApiErrorCode.METHOD_NOT_ALLOWED.status())
                        .cacheControl(CacheControl.noStore());
        if (failure.getSupportedHttpMethods() != null) {
            builder.allow(
                    failure.getSupportedHttpMethods()
                            .toArray(org.springframework.http.HttpMethod[]::new));
        }
        return builder.body(
                ApiErrorResponse.of(
                        RequestIdFilter.requestId(request), ApiErrorCode.METHOD_NOT_ALLOWED));
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    ResponseEntity<ApiErrorResponse> mediaType(Exception failure, HttpServletRequest request)
            throws Exception {
        BinaryResponse.rethrowIfHandedOff(request, failure);
        return response(request, ApiErrorCode.UNSUPPORTED_MEDIA_TYPE);
    }

    @ExceptionHandler(HttpMediaTypeNotAcceptableException.class)
    ResponseEntity<ApiErrorResponse> representation(Exception failure, HttpServletRequest request)
            throws Exception {
        BinaryResponse.rethrowIfHandedOff(request, failure);
        return response(request, ApiErrorCode.NOT_ACCEPTABLE);
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ApiErrorResponse> unexpected(Exception failure, HttpServletRequest request)
            throws Exception {
        BinaryResponse.rethrowIfHandedOff(request, failure);
        // Exception messages/stack objects can include tokens, SQL parameters or upstream response
        // bodies.
        LOGGER.error(
                "Unhandled API failure requestId={} exceptionType={}",
                RequestIdFilter.requestId(request),
                failure.getClass().getSimpleName());
        return response(request, ApiErrorCode.INTERNAL_ERROR);
    }

    private ResponseEntity<ApiErrorResponse> response(
            HttpServletRequest request, ApiErrorCode code) {
        return ResponseEntity.status(code.status())
                .cacheControl(CacheControl.noStore())
                .body(ApiErrorResponse.of(RequestIdFilter.requestId(request), code));
    }
}
