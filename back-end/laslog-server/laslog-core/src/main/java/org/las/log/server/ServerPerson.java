package org.las.log.server;

import java.util.UUID;

/** The minimal local person projection shared by server management reads. */
public record ServerPerson(
        UUID principalId, String kind, String handle, String displayName, boolean hasAvatar) {}
