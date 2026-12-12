package org.las.log.platform.entry;

import java.time.Instant;
import java.util.UUID;

public record InvitationGrant(String capability,UUID scopeId,Instant expiresAt) { }
