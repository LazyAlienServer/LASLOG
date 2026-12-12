package org.las.log.platform.recovery;

import java.util.Locale;
import java.util.function.Supplier;

/** Host-only boundary. Ordinary application startup never discovers or authorizes an OS operator. */
public interface HostSecurity extends HostSecurityAudit {
    String operator();

    static HostSecurity current() {
        return select(System.getProperty("os.name"), WindowsHostSecurity::new, LinuxHostSecurity::new);
    }

    static HostSecurity select(String osName, Supplier<HostSecurity> windows, Supplier<HostSecurity> linux) {
        String os = osName == null ? "" : osName.toLowerCase(Locale.ROOT);
        if (os.startsWith("windows")) return windows.get();
        if (os.equals("linux")) return linux.get();
        throw new IllegalStateException("Unsupported host operating system");
    }
}
