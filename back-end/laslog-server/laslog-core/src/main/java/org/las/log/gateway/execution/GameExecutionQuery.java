package org.las.log.gateway.execution;

import java.util.UUID;

/** Cumulative execution observations. Callers authorize the exact scope before reading it. */
public interface GameExecutionQuery {
    record Counts(long pending, long applied, long unattributed) {}

    Counts forBan(UUID ban);

    Counts forServer(UUID server);

    Counts forGateway(UUID gateway);

    Counts forPrincipal(UUID principal);

    Counts forPrincipalOnServer(UUID principal, UUID server);
}
