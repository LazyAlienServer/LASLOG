package org.las.log.api;

import static org.assertj.core.api.Assertions.assertThat;
import org.junit.jupiter.api.Test;

class BrowserReturnPathsTest {
    @Test void loginAcceptsExplicitPagesAndCanonicalParticipantDetailsOnly() {
        for (String path : BrowserReturnPaths.PASSWORD) assertThat(BrowserReturnPaths.login(path)).isTrue();
        assertThat(BrowserReturnPaths.login("/server-rules")).isTrue();
        assertThat(BrowserReturnPaths.login("/servers/d3254809-8807-48df-b3be-8b849d233bc1")).isTrue();
        for (String path : new String[]{null, "", "//evil.example", "https://evil.example", "/minecraft-confirm",
                "/workspace?secret=x", "/workspace#x", "/servers/not-a-uuid", "/servers/../admin/audit", "/api/auth/logout"}) {
            assertThat(BrowserReturnPaths.login(path)).isFalse();
        }
    }
}
