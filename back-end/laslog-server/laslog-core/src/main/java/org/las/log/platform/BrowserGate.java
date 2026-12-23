package org.las.log.platform;

import java.util.UUID;

/** Browser operations pin the initiating login when the checked policy requires it. */
public interface BrowserGate extends PlatformGate {
    int pinLoginEpoch(UUID login, UUID generation, String epoch);
}
