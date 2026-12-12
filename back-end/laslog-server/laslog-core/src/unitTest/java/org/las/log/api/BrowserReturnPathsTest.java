package org.las.log.api;

import static org.assertj.core.api.Assertions.assertThat;
import org.junit.jupiter.api.Test;

class BrowserReturnPathsTest {
    @Test void loginAndPasswordAcceptSafeLocalUiPathsAndRejectUnsafeOrProtocolRoutes() {
        for (String path : BrowserReturnPaths.PASSWORD) {
            assertThat(BrowserReturnPaths.login(path)).isTrue();
            assertThat(BrowserReturnPaths.password(path)).isTrue();
        }
        for (String path : new String[]{"/server-rules", "/projects", "/me/projects", "/manage/projects",
                "/servers/d3254809-8807-48df-b3be-8b849d233bc1", "/projects/d3254809-8807-48df-b3be-8b849d233bc1",
                "/profiles/d3254809-8807-48df-b3be-8b849d233bc1", "/future-space/sub_page"}) {
            assertThat(BrowserReturnPaths.login(path)).isTrue();
            assertThat(BrowserReturnPaths.password(path)).isTrue();
        }
        for (String path : new String[]{null, "", "//evil.example", "https://evil.example", "/minecraft-confirm",
                "/minecraft-confirm/extra", "/login", "/login/oauth2/code/las-sso", "/logged-out", "/oauth2/authorization/las-sso",
                "/workspace?secret=x", "/workspace#x", "/servers/../admin/audit", "/servers/trailing/", "/api/auth/logout",
                "/internal/oidc/backchannel-logout", "/actuator/health", "/%2f%2fevil.example", "/" + "a".repeat(256)}) {
            assertThat(BrowserReturnPaths.login(path)).isFalse();
            assertThat(BrowserReturnPaths.password(path)).isFalse();
        }
        assertThat(BrowserReturnPaths.isSafeAuthLandingPath("/login")).isTrue();
        assertThat(BrowserReturnPaths.isSafeAuthLandingPath("/signed-out")).isTrue();
        assertThat(BrowserReturnPaths.isSafeAuthLandingPath("/login/oauth2/code/las-sso")).isFalse();
        assertThat(BrowserReturnPaths.isSafeAuthLandingPath("/api/auth/login")).isFalse();
    }
}
