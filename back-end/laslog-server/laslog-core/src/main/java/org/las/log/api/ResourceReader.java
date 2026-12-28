package org.las.log.api;

import java.util.UUID;

/** Read-only subject facts from an owning access operation, not resource authority on their own. */
public interface ResourceReader {
    UUID id();

    String issuer();

    UUID subject();

    boolean entered();

    boolean terminal();

    boolean member();

    boolean suspended();

    boolean administrator();

    Boolean ready();
}
