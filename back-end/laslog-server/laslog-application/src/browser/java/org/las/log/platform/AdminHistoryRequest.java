package org.las.log.platform;

import jakarta.servlet.http.HttpServletRequest;
import java.util.Set;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;

public final class AdminHistoryRequest {
    private AdminHistoryRequest() {}

    public static void only(HttpServletRequest request, String... names) {
        var allowed = Set.of(names);
        for (var field : request.getParameterMap().entrySet()) {
            if (!allowed.contains(field.getKey())
                    || field.getValue().length != 1
                    || field.getValue()[0].isBlank())
                throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        }
    }
}
