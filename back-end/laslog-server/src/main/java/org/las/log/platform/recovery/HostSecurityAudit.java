package org.las.log.platform.recovery;

import java.util.UUID;

/** A synchronous protected OS log append; exceptions never become an activation receipt. */
public interface HostSecurityAudit {
    record Evidence(UUID operationId,UUID claimId,String phase,String operator,String issuer,UUID subject,UUID target,String reason) { }
    String append(Evidence evidence);
}
