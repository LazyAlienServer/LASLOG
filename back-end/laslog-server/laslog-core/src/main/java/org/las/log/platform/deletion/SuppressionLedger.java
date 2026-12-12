package org.las.log.platform.deletion;

import java.time.Instant;
import java.util.*;

/** Recovery-independent store. Never invoke while holding an application database transaction/lock. */
public interface SuppressionLedger {
    enum Kind { SERVER, PROJECT, WORK, PRINCIPAL_WORKS }
    record Root(Kind kind,UUID rootId,long sequence,Instant deletedAt,int scopeVersion,UUID auditId,UUID executionId,String ownerType) {
        public Root {if(kind==null||rootId==null||sequence<0||deletedAt==null||scopeVersion!=1||auditId==null||executionId==null
                ||(kind==Kind.WORK?(ownerType==null||!Set.of("PERSONAL","PROJECT").contains(ownerType)):ownerType!=null))throw new IllegalArgumentException("Invalid typed suppression root");}
    }
    record Head(UUID ledgerId,long sequence) { }
    Head head();
    Root append(Kind kind,UUID rootId,Instant deletedAt,int scopeVersion,UUID audit,UUID execution,String ownerType);
    List<Root> after(long sequence,long through,int limit);
}
