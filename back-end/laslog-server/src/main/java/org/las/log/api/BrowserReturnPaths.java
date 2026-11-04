package org.las.log.api;

import java.util.Set;

/** Explicit first-party UI destinations only;never arbitrary return URLs or command payloads. */
public final class BrowserReturnPaths {
    public static final Set<String> PASSWORD = Set.of("/", "/workspace", "/servers", "/onboarding", "/notifications", "/setup",
            "/me/profile", "/me/access", "/me/security", "/manage/servers", "/admin/invitations", "/admin/members",
            "/admin/administrators", "/admin/visitor-access", "/admin/gateways", "/admin/operations", "/admin/audit");
    private BrowserReturnPaths() { }
    public static boolean login(String path) {
        return path != null && (PASSWORD.contains(path) || path.equals("/server-rules")
                || path.matches("/servers/[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}"));
    }
}
