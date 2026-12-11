package org.las.log.authorization;

import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;

/** Refusal only. Callers select the operation and supply current, locally protected facts. */
public final class PeopleAdmission {
    private PeopleAdmission() {}

    public static void requireCaller(boolean ready) {
        if (!ready) throw new ApiException(ApiErrorCode.PROFILE_INITIALIZATION_REQUIRED);
    }

    public static void requireTarget(boolean ready) {
        if (!ready) throw new ApiException(ApiErrorCode.STATE_CONFLICT);
    }
}
