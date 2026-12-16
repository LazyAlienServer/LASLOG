package org.las.log.identity.bff;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiErrorWriter;
import org.las.log.api.ApiException;
import org.las.log.api.RequestIdFilter;
import org.las.log.identity.access.SsoStateUnavailableException;
import org.las.log.identity.session.SecurityStateException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.transaction.CannotCreateTransactionException;

/**
 * Unified BFF failure outlet for OAuth initiation and callback flows. Logs safe stage/category
 * diagnostics and redirects top-level browser navigations only when {@code
 * laslog.sso.auth-failure-uri} is explicitly configured.
 */
final class BrowserAuthFailureHandler {
    private static final Logger LOGGER = LoggerFactory.getLogger(BrowserAuthFailureHandler.class);
    private static final String INITIATION_PATH = "/oauth2/authorization/las-sso";
    private static final String CALLBACK_PATH = "/login/oauth2/code/las-sso";
    private static final Set<String> UNAVAILABLE_OAUTH_ERRORS =
            Set.of("temporarily_unavailable", "server_error");
    private static final Set<String> DENIED_OAUTH_ERRORS = Set.of("access_denied");

    enum Stage {
        INITIATION,
        CALLBACK_PRECHECK,
        CALLBACK_AUTH,
        SESSION_REGISTER,
        ENTRY_GUARD
    }

    private final BffProperties policy;
    private final ApiErrorWriter errors;

    BrowserAuthFailureHandler(BffProperties policy, ApiErrorWriter errors) {
        this.policy = policy;
        this.errors = errors;
    }

    void handleInitiation(
            HttpServletRequest request,
            HttpServletResponse response,
            AuthenticationException exception)
            throws IOException {
        Throwable cause = exception.getCause();
        boolean unavailable = isDependencyUnavailable(cause);
        ApiErrorCode code =
                unavailable
                        ? ApiErrorCode.AUTHENTICATION_STATE_UNAVAILABLE
                        : ApiErrorCode.INTERNAL_ERROR;
        String category = unavailable ? "DEPENDENCY_UNAVAILABLE" : "UNEXPECTED_ERROR";
        log(request, Stage.INITIATION, category, code, unavailable ? null : cause);
        respond(request, response, code, false);
    }

    void handleCallbackFailure(
            HttpServletRequest request,
            HttpServletResponse response,
            AuthenticationException exception,
            boolean passwordCallback)
            throws IOException {
        ApiErrorCode code;
        String category;
        if (exception instanceof OAuth2AuthenticationException oauth) {
            String oauthCode = oauth.getError().getErrorCode();
            if (UNAVAILABLE_OAUTH_ERRORS.contains(oauthCode)) {
                code = ApiErrorCode.AUTHENTICATION_STATE_UNAVAILABLE;
                category =
                        "temporarily_unavailable".equals(oauthCode)
                                ? "DEPENDENCY_UNAVAILABLE"
                                : "UPSTREAM_SERVER_ERROR";
            } else if (hasJwksUnavailableCause(oauth)) {
                code = ApiErrorCode.AUTHENTICATION_STATE_UNAVAILABLE;
                category = "JWKS_UNAVAILABLE";
            } else if (DENIED_OAUTH_ERRORS.contains(oauthCode)) {
                code = ApiErrorCode.SSO_ACCESS_DENIED;
                category = "ACCESS_DENIED";
            } else if ("authorization_request_not_found".equals(oauthCode)) {
                code = ApiErrorCode.AUTHENTICATION_FAILED;
                category = "AUTHORIZATION_REQUEST_NOT_FOUND";
            } else if ("invalid_id_token".equals(oauthCode)) {
                code = ApiErrorCode.AUTHENTICATION_FAILED;
                category = "ID_TOKEN_INVALID";
            } else if ("invalid_nonce".equals(oauthCode)) {
                code = ApiErrorCode.AUTHENTICATION_FAILED;
                category = "INVALID_NONCE";
            } else if ("invalid_grant".equals(oauthCode)
                    || "invalid_token_response".equals(oauthCode)) {
                code = ApiErrorCode.AUTHENTICATION_FAILED;
                category = "TOKEN_EXCHANGE_REJECTED";
            } else if ("invalid_request".equals(oauthCode)
                    || "invalid_state_parameter".equals(oauthCode)) {
                code = ApiErrorCode.AUTHENTICATION_FAILED;
                category = "CALLBACK_REQUEST_INVALID";
            } else {
                code = ApiErrorCode.AUTHENTICATION_FAILED;
                category = "OAUTH_AUTHENTICATION_FAILED";
            }
        } else if (isDependencyUnavailable(exception)
                || isDependencyUnavailable(exception.getCause())) {
            code = ApiErrorCode.AUTHENTICATION_STATE_UNAVAILABLE;
            category = "DEPENDENCY_UNAVAILABLE";
        } else {
            code = ApiErrorCode.AUTHENTICATION_FAILED;
            category = "AUTHENTICATION_FAILED";
        }
        log(request, Stage.CALLBACK_AUTH, category, code, null);
        respond(request, response, code, passwordCallback);
    }

    void handleCallbackStageError(
            HttpServletRequest request,
            HttpServletResponse response,
            Stage stage,
            String category,
            ApiErrorCode code,
            boolean passwordCallback)
            throws IOException {
        log(request, stage, category, code, null);
        respond(request, response, code, passwordCallback);
    }

    boolean isAuthNavigationPath(HttpServletRequest request) {
        String path = localPath(request);
        return INITIATION_PATH.equals(path) || CALLBACK_PATH.equals(path);
    }

    private void respond(
            HttpServletRequest request,
            HttpServletResponse response,
            ApiErrorCode code,
            boolean passwordCallback)
            throws IOException {
        if (response.isCommitted()) {
            return;
        }
        String failureUri = policy.authFailureUri();
        if (!passwordCallback
                && failureUri != null
                && isAuthNavigationPath(request)
                && isBrowserNavigation(request)) {
            String requestId = RequestIdFilter.requestId(request);
            String reason =
                    switch (code.status()) {
                        case 503, 500 -> "unavailable";
                        case 403 -> "denied";
                        default -> "failed";
                    };
            String location =
                    failureUri
                            + "?authError="
                            + reason
                            + "&requestId="
                            + URLEncoder.encode(requestId, StandardCharsets.UTF_8);
            response.setHeader("Cache-Control", "no-store");
            response.setHeader("Referrer-Policy", "no-referrer");
            response.setHeader(RequestIdFilter.HEADER, requestId);
            response.setStatus(HttpServletResponse.SC_SEE_OTHER);
            response.setHeader("Location", location);
            return;
        }
        errors.write(request, response, code);
    }

    private static void log(
            HttpServletRequest request,
            Stage stage,
            String category,
            ApiErrorCode code,
            Throwable unexpected) {
        String requestId = RequestIdFilter.requestId(request);
        if (unexpected != null) {
            LOGGER.error(
                    "Browser auth failed: requestId={}, stage={}, category={}, status={}, errorCode={}, failureType={}",
                    requestId,
                    stage,
                    category,
                    code.status(),
                    code.name(),
                    unexpected.getClass().getName());
            return;
        }
        LOGGER.warn(
                "Browser auth failed: requestId={}, stage={}, category={}, status={}, errorCode={}",
                requestId,
                stage,
                category,
                code.status(),
                code.name());
    }

    static boolean isDependencyUnavailable(Throwable cause) {
        return cause instanceof SecurityStateException
                || cause instanceof SsoStateUnavailableException
                || cause instanceof DataAccessResourceFailureException
                || cause instanceof TransientDataAccessException
                || cause instanceof CannotCreateTransactionException
                || cause instanceof ApiException api
                        && (api.code() == ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE
                                || api.code() == ApiErrorCode.AUTHENTICATION_STATE_UNAVAILABLE
                                || api.code() == ApiErrorCode.SSO_STATE_UNAVAILABLE);
    }

    static boolean hasJwksUnavailableCause(Throwable failure) {
        Throwable cursor = failure;
        for (int depth = 0; cursor != null && depth < 16; depth++, cursor = cursor.getCause()) {
            if (cursor instanceof BoundedJwksClient.JwksUnavailableException) {
                return true;
            }
        }
        return false;
    }

    static boolean isBrowserNavigation(HttpServletRequest request) {
        if (!"GET".equalsIgnoreCase(request.getMethod())) {
            return false;
        }
        String mode = request.getHeader("Sec-Fetch-Mode");
        String dest = request.getHeader("Sec-Fetch-Dest");
        if (mode != null || dest != null) {
            return "navigate".equalsIgnoreCase(mode)
                    && (dest == null || "document".equalsIgnoreCase(dest));
        }
        String accept = request.getHeader("Accept");
        if (accept == null || accept.isBlank()) {
            return false;
        }
        return prefersHtml(accept);
    }

    private static boolean prefersHtml(String accept) {
        double htmlQuality = -1.0;
        double jsonQuality = -1.0;
        for (String part : accept.split(",")) {
            String[] segments = part.trim().split(";");
            if (segments.length == 0) {
                continue;
            }
            String media = segments[0].trim().toLowerCase(java.util.Locale.ROOT);
            double q = 1.0;
            for (int i = 1; i < segments.length; i++) {
                String param = segments[i].trim().toLowerCase(java.util.Locale.ROOT);
                if (param.startsWith("q=")) {
                    try {
                        q = Double.parseDouble(param.substring(2).trim());
                    } catch (NumberFormatException ignored) {
                        q = -1.0;
                    }
                }
            }
            if (q <= 0.0 || q > 1.0) {
                continue;
            }
            if ("text/html".equals(media) || "application/xhtml+xml".equals(media)) {
                htmlQuality = Math.max(htmlQuality, q);
            } else if ("application/json".equals(media)
                    || "application/problem+json".equals(media)) {
                jsonQuality = Math.max(jsonQuality, q);
            }
        }
        return htmlQuality > 0.0 && htmlQuality >= jsonQuality;
    }

    private static String localPath(HttpServletRequest request) {
        String uri = request.getRequestURI();
        String context = request.getContextPath();
        return context != null && !context.isEmpty() && uri.startsWith(context)
                ? uri.substring(context.length())
                : uri;
    }
}
