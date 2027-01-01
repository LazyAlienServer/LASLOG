package org.las.log.platform.recovery;

import java.util.List;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.identity.access.SsoAccessObservation;
import org.las.log.identity.access.SsoAccessObservationService;
import org.las.log.identity.access.SsoAccessState;
import org.las.log.platform.recovery.infrastructure.RecoveryMapper;
import org.las.log.platform.recovery.infrastructure.RecoveryMapper.Administrator;

record RecoveryAdministrators(List<Administrator> rows, List<SsoAccessObservation> observations) {
    static RecoveryAdministrators read(
            RecoveryMapper mapper, String issuer, SsoAccessObservationService access) {
        var rows = mapper.administrators();
        if (rows.size() > 100) throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        var observations =
                rows.stream()
                        .filter(RecoveryAdministrators::locallyEligible)
                        .map(
                                row -> {
                                    if (!issuer.equals(row.issuer()))
                                        throw new ApiException(
                                                ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
                                    return access.current(row.subject());
                                })
                        .toList();
        return new RecoveryAdministrators(rows, observations);
    }

    void requireUnchanged(List<Administrator> current) {
        if (!current.equals(rows)) throw new ApiException(ApiErrorCode.STATE_CONFLICT);
    }

    boolean usable(Administrator admin) {
        return locallyEligible(admin)
                && observations.stream()
                        .anyMatch(
                                row ->
                                        row.subject().equals(admin.subject())
                                                && row.state().decision()
                                                        == SsoAccessState.Decision.ALLOWED);
    }

    void requireNoUsable() {
        if (rows.stream().anyMatch(this::usable))
            throw new ApiException(ApiErrorCode.STATE_CONFLICT);
    }

    void requireMode(boolean initialized, String mode) {
        if ("BOOTSTRAP".equals(mode)) {
            if (initialized || !rows.isEmpty()) throw new ApiException(ApiErrorCode.STATE_CONFLICT);
            return;
        }
        if (!initialized) throw new ApiException(ApiErrorCode.STATE_CONFLICT);
        requireNoUsable();
    }

    private static boolean locallyEligible(Administrator admin) {
        return admin.active() && admin.member() && !admin.suspended() && !admin.terminal();
    }
}
