package org.las.log.authorization;

import java.util.*;
import org.las.log.api.*;

public final class DomainAuthorityRegistry {
    private final Map<String, DomainAuthority> owners;

    public DomainAuthorityRegistry(List<DomainAuthority> supplied) {
        var map = new HashMap<String, DomainAuthority>();
        for (var owner : supplied) {
            if (owner == null || owner.capabilities() == null || owner.capabilities().isEmpty())
                unavailable();
            for (String key : owner.capabilities()) {
                var definition = CapabilityCatalog.require(key);
                if (!definition.implemented()
                        || !owned(definition.path())
                        || map.putIfAbsent(key, owner) != null) unavailable();
            }
        }
        owners = Map.copyOf(map);
    }

    public boolean available(String key) {
        return owners.containsKey(key);
    }

    public DomainAuthority owner(String key) {
        var owner = owners.get(key);
        if (owner == null) unavailable();
        return owner;
    }

    public static boolean owned(CapabilityCatalog.Path path) {
        return switch (path) {
            case SERVER_CREATE,
                    SERVER_PLATFORM_ADMIN,
                    SERVER_ADMIN,
                    SERVER_PARTICIPANT,
                    SERVER_APPLICATION,
                    SERVER_SELF,
                    PROJECT_ADMIN,
                    PROJECT_SELF,
                    PROJECT_OWNER,
                    PROJECT_PLATFORM_ADMIN,
                    PROJECT_READ,
                    PROJECT_CREATE,
                    WORK_CREATE,
                    WORK_OWNER,
                    WORK_SELF,
                    WORK_PLATFORM_ADMIN,
                    PROJECT_WORK ->
                    true;
            default -> false;
        };
    }

    private static void unavailable() {
        throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }
}
