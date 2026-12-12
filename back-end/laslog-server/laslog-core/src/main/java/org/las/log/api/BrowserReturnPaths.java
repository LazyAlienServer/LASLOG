package org.las.log.api;

import java.util.Set;
import java.util.regex.Pattern;

/** Generic safe first-party UI path policy; rejects external URLs, queries/fragments, protocol endpoints, and token-bearing confirmation routes. */
public final class BrowserReturnPaths {
    private static final int MAX_LENGTH = 256;
    private static final Pattern CANONICAL_SEGMENTS = Pattern.compile("^(/[A-Za-z0-9_-]+)+$");
    private static final Set<String> FORBIDDEN_PREFIXES = Set.of(
            "/api", "/oauth2", "/login", "/logged-out", "/internal", "/actuator", "/minecraft-confirm");
    private static final Set<String> FORBIDDEN_AUTH_LANDING_PREFIXES = Set.of(
            "/api", "/oauth2", "/login/oauth2", "/logged-out", "/internal", "/actuator");

    /** Known baseline UI routes retained as test/reference samples; validation uses {@link #password(String)}. */
    public static final Set<String> PASSWORD = Set.of("/", "/workspace", "/servers", "/onboarding", "/notifications", "/setup",
            "/me/profile", "/me/access", "/me/security", "/me/projects", "/projects", "/manage/servers", "/manage/projects",
            "/admin/invitations", "/admin/members", "/admin/administrators", "/admin/visitor-access", "/admin/gateways",
            "/admin/operations", "/admin/audit");

    private BrowserReturnPaths() { }

    public static boolean login(String path) {
        return isSafeReturnPath(path);
    }

    public static boolean password(String path) {
        return isSafeReturnPath(path);
    }

    /** Safe local non-protocol path for BFF landing configs (default return, logout success, auth failure). */
    public static boolean isSafeAuthLandingPath(String path) {
        if (!isCanonicalLocalPath(path)) {
            return false;
        }
        for (String prefix : FORBIDDEN_AUTH_LANDING_PREFIXES) {
            if (matchesPrefix(path, prefix)) {
                return false;
            }
        }
        return true;
    }

    private static boolean isSafeReturnPath(String path) {
        if (!isCanonicalLocalPath(path)) {
            return false;
        }
        for (String prefix : FORBIDDEN_PREFIXES) {
            if (matchesPrefix(path, prefix)) {
                return false;
            }
        }
        return true;
    }

    private static boolean isCanonicalLocalPath(String path) {
        if (path == null || path.isEmpty() || path.length() > MAX_LENGTH) {
            return false;
        }
        return "/".equals(path) || CANONICAL_SEGMENTS.matcher(path).matches();
    }

    private static boolean matchesPrefix(String path, String prefix) {
        return path.equals(prefix) || path.startsWith(prefix + "/");
    }
}
