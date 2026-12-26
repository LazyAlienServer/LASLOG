package org.las.log.api;

import jakarta.servlet.http.HttpServletRequest;
import org.las.log.identity.bff.BrowserSessionAccess;
import org.las.log.identity.session.SecurityStateException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataAccessException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(annotations = BrowserAuthorityErrors.class)
final class BrowserAuthorityErrorAdvice {
    @ExceptionHandler(SecurityStateException.class)
    ResponseEntity<ApiErrorResponse> session(
            SecurityStateException failure, HttpServletRequest request) throws Exception {
        BinaryResponse.rethrowIfHandedOff(request, failure);
        return BrowserResponse.error(request, BrowserSessionAccess.sessionError(request));
    }

    @ExceptionHandler(DataAccessException.class)
    ResponseEntity<ApiErrorResponse> persistence(Exception failure, HttpServletRequest request)
            throws Exception {
        BinaryResponse.rethrowIfHandedOff(request, failure);
        return BrowserResponse.error(request, ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }
}
