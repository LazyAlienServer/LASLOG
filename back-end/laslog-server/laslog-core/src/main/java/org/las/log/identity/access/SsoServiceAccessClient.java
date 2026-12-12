package org.las.log.identity.access;

import java.util.UUID;

@FunctionalInterface
public interface SsoServiceAccessClient {
    SsoAccessState query(UUID verifiedSubject);
}
