package org.las.log.platform.deletion;

import java.time.Instant;
import java.util.*;

/** Recovery-independent store. Never invoke while holding an application database transaction/lock. */
public interface SuppressionLedger {
    record Root(UUID serverId,long sequence,Instant deletedAt,int scopeVersion,UUID auditId,UUID executionId) { }
    record Head(UUID ledgerId,long sequence) { }
    Head head();
    Root append(UUID server,Instant deletedAt,int scopeVersion,UUID audit,UUID execution);
    List<Root> after(long sequence,long through,int limit);
}
