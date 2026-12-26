package org.las.log.work;

import static org.las.log.api.ContentCommandChecks.required;
import static org.las.log.platform.ContentCommandAudit.retain;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.las.log.api.BusinessIds;
import org.las.log.time.TimeAuthority;

/** Records an expired request and its evidence in the caller's existing work transaction. */
final class WorkAttributionExpiry {
    private final WorkAttributionMapper mapper;
    private final WorkAuditMapper audit;
    private final TimeAuthority time;
    private final String issuer;

    WorkAttributionExpiry(
            WorkAttributionMapper mapper,
            WorkAuditMapper audit,
            TimeAuthority time,
            String issuer) {
        this.mapper = mapper;
        this.audit = audit;
        this.time = time;
        this.issuer = issuer;
    }

    void expire(WorkMapper.Row work, WorkAttributionMapper.Request row) {
        if (!row.state().equals("PENDING") || now().isBefore(row.expiresAt())) return;
        Instant at = now();
        required(mapper.transition(row.requestId(), "EXPIRED", at));
        var event = BusinessIds.at(at);
        required(
                audit.insert(
                        new WorkAuditMapper.Change(
                                event,
                                work.workId(),
                                work.ownerType(),
                                work.ownerId(),
                                null,
                                "WORK_ATTRIBUTION_EXPIRED",
                                row.requestId(),
                                "SUCCEEDED",
                                "EXPIRATION",
                                work.state(),
                                work.state(),
                                work.version(),
                                work.filesVersion(),
                                at,
                                retain(at))));
        required(mapper.expiredAudit(event, issuer, work.workId(), at, retain(at)));
    }

    private Instant now() {
        return time.instant().truncatedTo(ChronoUnit.MICROS);
    }
}
