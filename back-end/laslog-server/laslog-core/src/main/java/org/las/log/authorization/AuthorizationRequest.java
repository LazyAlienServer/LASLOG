package org.las.log.authorization;

import java.util.UUID;

public record AuthorizationRequest(String capability, String resourceType, UUID resourceId) {}
