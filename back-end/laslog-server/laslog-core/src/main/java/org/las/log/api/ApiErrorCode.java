package org.las.log.api;

/**
 * Public, audience-safe defaults. Domain-specific decisions do not turn HTTP 200 into permission.
 */
public enum ApiErrorCode {
    INVALID_REQUEST(400, "The request is invalid."),
    AUTHENTICATION_REQUIRED(401, "Authentication is required."),
    SESSION_EXPIRED(401, "The browser session has ended."),
    CSRF_INVALID(403, "The browser request proof is invalid."),
    ORIGIN_INVALID(403, "The browser request origin is invalid."),
    AUTHENTICATION_FAILED(401, "Authentication could not be completed."),
    AUTHENTICATION_STATE_UNAVAILABLE(503, "Authentication state is unavailable."),
    RECENT_AUTHENTICATION_REQUIRED(403, "Recent password authentication is required."),
    ACCESS_DENIED(403, "This operation is not permitted."),
    RESOURCE_NOT_FOUND(404, "The resource is unavailable."),
    METHOD_NOT_ALLOWED(405, "This method is not supported."),
    NOT_ACCEPTABLE(406, "The requested representation is not supported."),
    STATE_CONFLICT(409, "The resource state conflicts with this operation."),
    PRECONDITION_FAILED(412, "The resource changed. Refresh before retrying."),
    MANAGEMENT_VERSION_CONFLICT(409, "The inspected management revision changed."),
    UNSUPPORTED_MEDIA_TYPE(415, "The request media type is not supported."),
    VALIDATION_FAILED(422, "One or more fields are invalid."),
    PRECONDITION_REQUIRED(428, "A resource version is required."),
    SSO_STATE_UNAVAILABLE(503, "SSO account state could not be confirmed."),
    SSO_ACCESS_DENIED(403, "The account is not currently permitted to use this service."),
    PLATFORM_ACCESS_SUSPENDED(403, "Platform access is suspended."),
    PROFILE_INITIALIZATION_REQUIRED(403, "Complete your community profile before this operation."),
    HANDLE_UNAVAILABLE(409, "The requested handle is unavailable."),
    HANDLE_CHANGE_COOLDOWN(409, "The handle change cooldown has not ended."),
    INVITATION_UNAVAILABLE(404, "The invitation is unavailable for this account."),
    INVITATION_EXPIRED(410, "The invitation has expired."),
    IDEMPOTENCY_CONFLICT(409, "The request key conflicts with a previous operation."),
    APPLICATION_INTAKE_PAUSED(409, "This server has paused new applications."),
    CURRENT_RULES_ACCEPTANCE_REQUIRED(409, "Accept this server's current rules before applying."),
    APPLICATION_ALREADY_PENDING(409, "An application for this server is already pending."),
    APPLICATION_COOLDOWN(409, "The application cooldown has not ended."),
    WHITELIST_ENTITLEMENT_EXISTS(
            409, "An effective whitelist entitlement already exists for this server."),
    SERVER_BANNED(409, "An effective server ban blocks this operation."),
    BAN_APPEAL_COOLDOWN(409, "The appeal cooldown has not ended."),
    UUID_SOURCE_UNSUPPORTED(422, "The original client UUID source could not be established."),
    PROFILE_LOOKUP_UNAVAILABLE(503, "The official name profile could not be confirmed."),
    ATTEMPT_EXPIRED(409, "The login attempt has expired."),
    ADMISSION_NO_LONGER_VALID(
            409, "The original admission is no longer valid. Request a new evaluation."),
    CONNECTION_ENDED(409, "The game connection has ended."),
    IDENTITY_EVIDENCE_MISMATCH(409, "The established identity does not match the login attempt."),
    CHALLENGE_UNAVAILABLE(404, "The confirmation link is unavailable."),
    CHALLENGE_EXPIRED(410, "The confirmation link has expired."),
    CHALLENGE_USED(409, "The confirmation link is no longer pending."),
    IDENTITY_UNAVAILABLE(409, "This identity is unavailable for the current account."),
    ONBOARDING_REQUIRED(403, "Complete LASLOG onboarding before confirming a game identity."),
    PROJECT_LAST_OWNER(409, "The project must retain a responsible owner."),
    PROJECT_OWNER_SET_CHANGED(409, "The project owner set changed. Inspect and consent again."),
    PROJECT_READ_ONLY(409, "The project is not currently mutable."),
    PROJECT_CREATION_SUSPENDED(409, "Project creation is suspended for this principal."),
    FILE_LIMIT_EXCEEDED(413, "The work file capacity is exceeded."),
    FILE_CONTENT_INVALID(422, "The received file length is invalid."),
    IMAGE_NOT_DISPLAYABLE(422, "This file cannot be displayed as an image."),
    FILE_IN_USE(409, "The file is still in use."),
    FILE_UPLOAD_IN_PROGRESS(409, "This upload is already in progress."),
    FILE_TRANSFER_BUSY(503, "File transfer capacity is busy."),
    FILE_STORAGE_UNAVAILABLE(503, "Private file storage is unavailable."),
    ANIMATED_PREVIEW_UNAVAILABLE(503, "A static preview of this animation is unavailable."),
    FILE_TRANSFER_FAILED(503, "The file transfer could not be completed."),
    WORK_READ_ONLY(409, "The work is not currently mutable."),
    SEARCH_SECTION_UNAVAILABLE(503, "The search section is temporarily unavailable."),
    AUTHORIZATION_STATE_UNAVAILABLE(503, "Authorization state is unavailable."),
    INTERNAL_ERROR(500, "The operation could not be completed.");

    private final int status;
    private final String message;

    ApiErrorCode(int status, String message) {
        this.status = status;
        this.message = message;
    }

    public int status() {
        return status;
    }

    public String publicCode() {
        return this == PRECONDITION_FAILED || this == MANAGEMENT_VERSION_CONFLICT
                ? "VERSION_CONFLICT"
                : name();
    }

    public String message() {
        return message;
    }
}
