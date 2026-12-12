package org.las.log.identity.access;

import java.util.UUID;

/** Durable local request correlation, unrelated to ordering of upstream epoch strings. */
public record SsoAccessGeneration(String issuer, UUID generation, String stateEpoch, boolean blocked) { }
