package org.las.log.api;

import jakarta.servlet.http.HttpServletRequest;

/** A handed-off binary response must not be replaced with a JSON error. */
public final class BinaryResponse {
    private static final String HANDOFF = BinaryResponse.class.getName();

    private BinaryResponse() {}

    public static void handoff(HttpServletRequest request) {
        request.setAttribute(HANDOFF, Boolean.TRUE);
    }

    public static boolean handedOff(HttpServletRequest request) {
        return request.getAttribute(HANDOFF) == Boolean.TRUE;
    }

    public static void rethrowIfHandedOff(HttpServletRequest request, Exception failure)
            throws Exception {
        if (handedOff(request)) throw failure;
    }
}
