package org.las.log.gateway.activity;

import java.util.List;
import java.util.UUID;
import org.springframework.core.env.Environment;

public record ActivitySettings(int heartbeatSeconds, int sampleMinutes, UUID processGeneration) {
    static final String ENABLED = "laslog.activity.enabled";
    static final String GATEWAY = "laslog.gateway.enabled";
    static final String LOGIN = "laslog.gateway.login.enabled";
    static final String ADMISSION = "laslog.gateway.admission.enabled";
    static final String BINDING = "laslog.gateway.binding.enabled";

    public ActivitySettings {
        if (heartbeatSeconds < 30 || heartbeatSeconds > 60
                || (sampleMinutes != 1 && sampleMinutes != 5 && sampleMinutes != 10 && sampleMinutes != 15)
                || sampleMinutes * 60 < heartbeatSeconds) {
            throw new IllegalArgumentException("Invalid gateway activity heartbeat or history bucket interval");
        }
    }

    public int staleSeconds() { return 3 * heartbeatSeconds; }

    public static boolean isEnabled(Environment environment) {
        return List.of(ENABLED, GATEWAY, LOGIN, ADMISSION, BINDING).stream()
                .allMatch(key -> environment.getProperty(key, Boolean.class, false));
    }
}
