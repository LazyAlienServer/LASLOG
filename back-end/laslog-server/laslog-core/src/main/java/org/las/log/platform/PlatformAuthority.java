package org.las.log.platform;

import org.las.log.api.*;
import org.las.log.authorization.CapabilityCatalog;
import org.las.log.platform.entry.EntrySubjects;

/**
 * Candidate source checks shared by actual services; caller still owns verified
 * identity/transaction and business guards.
 */
public final class PlatformAuthority {
    public static boolean candidate(
            CapabilityCatalog.Definition definition,
            boolean entered,
            boolean terminal,
            boolean suspended,
            boolean member,
            boolean administrator) {
        if (!entered || terminal || suspended || !definition.implemented()) return false;
        return switch (definition.path()) {
            case SELF -> true;
            case PEOPLE_DIRECTORY -> member;
            case PLATFORM_ADMIN, SERVER_CREATE -> member && administrator;
            default -> false;
        };
    }

    public static void require(
            String key,
            EntrySubjects.Principal principal,
            EntrySubjects.Profile profile,
            boolean administrator) {
        if (!org.springframework.transaction.support.TransactionSynchronizationManager
                .isActualTransactionActive())
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        var definition = CapabilityCatalog.require(key);
        if (definition.path() != CapabilityCatalog.Path.SELF
                && definition.path() != CapabilityCatalog.Path.PEOPLE_DIRECTORY
                && definition.path() != CapabilityCatalog.Path.PLATFORM_ADMIN
                && definition.path() != CapabilityCatalog.Path.SERVER_CREATE)
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        if (profile != null && (principal == null || !profile.id().equals(principal.id())))
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        if (principal != null && principal.terminal())
            throw new ApiException(ApiErrorCode.SSO_ACCESS_DENIED);
        if (profile != null && profile.suspended())
            throw new ApiException(ApiErrorCode.PLATFORM_ACCESS_SUSPENDED);
        if (!candidate(
                definition,
                principal != null && profile != null,
                false,
                false,
                profile != null && profile.member(),
                administrator)) throw new ApiException(ApiErrorCode.ACCESS_DENIED);
    }

    private PlatformAuthority() {}
}
