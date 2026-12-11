package org.las.log.api;

import org.springframework.http.HttpStatus;

/** Public, audience-safe defaults. Domain-specific decisions do not turn HTTP 200 into permission. */
public enum ApiErrorCode {
    INVALID_REQUEST(HttpStatus.BAD_REQUEST, "The request is invalid."),
    AUTHENTICATION_REQUIRED(HttpStatus.UNAUTHORIZED, "Authentication is required."),
    SESSION_EXPIRED(HttpStatus.UNAUTHORIZED, "The browser session has ended."),
    CSRF_INVALID(HttpStatus.FORBIDDEN, "The browser request proof is invalid."),
    ORIGIN_INVALID(HttpStatus.FORBIDDEN, "The browser request origin is invalid."),
    AUTHENTICATION_FAILED(HttpStatus.UNAUTHORIZED, "Authentication could not be completed."),
    AUTHENTICATION_STATE_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "Authentication state is unavailable."),
    RECENT_AUTHENTICATION_REQUIRED(HttpStatus.FORBIDDEN, "Recent password authentication is required."),
    ACCESS_DENIED(HttpStatus.FORBIDDEN, "This operation is not permitted."),
    RESOURCE_NOT_FOUND(HttpStatus.NOT_FOUND, "The resource is unavailable."),
    METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED, "This method is not supported."),
    NOT_ACCEPTABLE(HttpStatus.NOT_ACCEPTABLE, "The requested representation is not supported."),
    STATE_CONFLICT(HttpStatus.CONFLICT, "The resource state conflicts with this operation."),
    PRECONDITION_FAILED(HttpStatus.PRECONDITION_FAILED, "The resource changed. Refresh before retrying."),
    MANAGEMENT_VERSION_CONFLICT(HttpStatus.CONFLICT, "The inspected management revision changed."),
    UNSUPPORTED_MEDIA_TYPE(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "The request media type is not supported."),
    VALIDATION_FAILED(HttpStatus.UNPROCESSABLE_ENTITY, "One or more fields are invalid."),
    PRECONDITION_REQUIRED(HttpStatus.PRECONDITION_REQUIRED, "A resource version is required."),
    SSO_STATE_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "SSO account state could not be confirmed."),
    SSO_ACCESS_DENIED(HttpStatus.FORBIDDEN, "The account is not currently permitted to use this service."),
    PLATFORM_ACCESS_SUSPENDED(HttpStatus.FORBIDDEN, "Platform access is suspended."),
    PROFILE_INITIALIZATION_REQUIRED(HttpStatus.FORBIDDEN, "Complete your community profile before this operation."),
    HANDLE_UNAVAILABLE(HttpStatus.CONFLICT, "The requested handle is unavailable."),
    HANDLE_CHANGE_COOLDOWN(HttpStatus.CONFLICT, "The handle change cooldown has not ended."),
    INVITATION_UNAVAILABLE(HttpStatus.NOT_FOUND, "The invitation is unavailable for this account."),
    INVITATION_EXPIRED(HttpStatus.GONE, "The invitation has expired."),
    IDEMPOTENCY_CONFLICT(HttpStatus.CONFLICT, "The request key conflicts with a previous operation."),
    APPLICATION_INTAKE_PAUSED(HttpStatus.CONFLICT, "This server has paused new applications."),
    CURRENT_RULES_ACCEPTANCE_REQUIRED(HttpStatus.CONFLICT, "Accept this server's current rules before applying."),
    APPLICATION_ALREADY_PENDING(HttpStatus.CONFLICT, "An application for this server is already pending."),
    APPLICATION_COOLDOWN(HttpStatus.CONFLICT, "The application cooldown has not ended."),
    WHITELIST_ENTITLEMENT_EXISTS(HttpStatus.CONFLICT, "An effective whitelist entitlement already exists for this server."),
    SERVER_BANNED(HttpStatus.CONFLICT, "An effective server ban blocks this operation."),
    BAN_APPEAL_COOLDOWN(HttpStatus.CONFLICT, "The appeal cooldown has not ended."),
    UUID_SOURCE_UNSUPPORTED(HttpStatus.UNPROCESSABLE_ENTITY, "The original client UUID source could not be established."),
    PROFILE_LOOKUP_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "The official name profile could not be confirmed."),
    ATTEMPT_EXPIRED(HttpStatus.CONFLICT, "The login attempt has expired."),
    ADMISSION_NO_LONGER_VALID(HttpStatus.CONFLICT, "The original admission is no longer valid. Request a new evaluation."),
    CONNECTION_ENDED(HttpStatus.CONFLICT, "The game connection has ended."),
    IDENTITY_EVIDENCE_MISMATCH(HttpStatus.CONFLICT, "The established identity does not match the login attempt."),
    CHALLENGE_UNAVAILABLE(HttpStatus.NOT_FOUND, "The confirmation link is unavailable."),
    CHALLENGE_EXPIRED(HttpStatus.GONE, "The confirmation link has expired."),
    CHALLENGE_USED(HttpStatus.CONFLICT, "The confirmation link is no longer pending."),
    IDENTITY_UNAVAILABLE(HttpStatus.CONFLICT, "This identity is unavailable for the current account."),
    ONBOARDING_REQUIRED(HttpStatus.FORBIDDEN, "Complete LASLOG onboarding before confirming a game identity."),
    PROJECT_LAST_OWNER(HttpStatus.CONFLICT, "The project must retain a responsible owner."),
    PROJECT_OWNER_SET_CHANGED(HttpStatus.CONFLICT, "The project owner set changed. Inspect and consent again."),
    PROJECT_READ_ONLY(HttpStatus.CONFLICT, "The project is not currently mutable."),
    PROJECT_CREATION_SUSPENDED(HttpStatus.CONFLICT, "Project creation is suspended for this principal."),
    FILE_LIMIT_EXCEEDED(HttpStatus.CONTENT_TOO_LARGE, "The work file capacity is exceeded."),
    FILE_CONTENT_INVALID(HttpStatus.UNPROCESSABLE_ENTITY, "The received file length is invalid."),
    IMAGE_NOT_DISPLAYABLE(HttpStatus.UNPROCESSABLE_ENTITY, "This file cannot be displayed as an image."),
    FILE_IN_USE(HttpStatus.CONFLICT, "The file is still in use."),
    FILE_UPLOAD_IN_PROGRESS(HttpStatus.CONFLICT, "This upload is already in progress."),
    FILE_TRANSFER_BUSY(HttpStatus.SERVICE_UNAVAILABLE, "File transfer capacity is busy."),
    FILE_STORAGE_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "Private file storage is unavailable."),
    FILE_TRANSFER_FAILED(HttpStatus.SERVICE_UNAVAILABLE, "The file transfer could not be completed."),
    WORK_READ_ONLY(HttpStatus.CONFLICT, "The work is not currently mutable."),
    AUTHORIZATION_STATE_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "Authorization state is unavailable."),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "The operation could not be completed.");

    private final HttpStatus status;
    private final String message;

    ApiErrorCode(HttpStatus status, String message) {
        this.status = status;
        this.message = message;
    }

    public HttpStatus status() {
        return status;
    }

    public String publicCode() {
        return this == PRECONDITION_FAILED || this == MANAGEMENT_VERSION_CONFLICT ? "VERSION_CONFLICT" : name();
    }

    public String message() {
        return message;
    }
}
