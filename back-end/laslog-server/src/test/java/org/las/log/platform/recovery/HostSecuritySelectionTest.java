package org.las.log.platform.recovery;

import static org.assertj.core.api.Assertions.*;
import org.junit.jupiter.api.Test;

class HostSecuritySelectionTest {
    @Test void selectsOnlyTheRunningOperatingSystemsAdapter() {
        HostSecurity windows = new Fixture("windows");
        HostSecurity linux = new Fixture("linux");
        assertThat(HostSecurity.select("Windows Server 2025", () -> windows, () -> { throw new AssertionError("Linux initialized"); })).isSameAs(windows);
        assertThat(HostSecurity.select("Linux", () -> { throw new AssertionError("Windows initialized"); }, () -> linux)).isSameAs(linux);
    }

    @Test void unsupportedOrAbsentOperatingSystemCannotSilentlySelectAnAdapter() {
        for (String os : new String[]{"Darwin", "FreeBSD", "", null}) {
            assertThatThrownBy(() -> HostSecurity.select(os, () -> { throw new AssertionError(); }, () -> { throw new AssertionError(); }))
                    .isInstanceOf(IllegalStateException.class);
        }
    }

    private record Fixture(String operator) implements HostSecurity {
        @Override public String append(Evidence evidence) { throw new AssertionError("Unexpected native audit"); }
    }
}
