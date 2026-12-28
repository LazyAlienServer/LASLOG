package org.las.log.gateway.login;

import java.time.Instant;
import java.util.UUID;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.gateway.login.infrastructure.GatewayLoginMapper;

/** End the business records under the caller's native lock. Not proof of a physical close. */
final class NativeTermination {
    private NativeTermination() {}

    static void end(
            GatewayLoginMapper mapper, UUID gateway, UUID handle, String reason, Instant time) {
        mapper.endNative(gateway, handle, reason, time);
        mapper.endConnections(gateway, handle, time);
        mapper.endAttempts(gateway, handle);
        var nativeRow = mapper.lockNative(gateway, handle);
        var attempt = mapper.byNative(gateway, handle);
        var connection = mapper.connectionByNative(gateway, handle);
        if (nativeRow == null
                || nativeRow.endedAt() == null
                || (attempt != null && !attempt.state().equals("ENDED"))
                || (connection != null && !connection.state().equals("ENDED")))
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }
}
