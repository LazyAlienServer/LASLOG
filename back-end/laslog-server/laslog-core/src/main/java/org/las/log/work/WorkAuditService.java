package org.las.log.work;

import static org.las.log.api.ContentCommandChecks.*;

import java.time.Instant;
import java.util.*;
import org.las.log.api.*;
import org.las.log.api.pagination.ProtectedCursor;
import org.las.log.authorization.ContentAccess;
import org.las.log.platform.entry.EntryActor;
import org.las.log.time.TimeAuthority;

/** Current manager scope or platform-only retained post-root evidence, never content history. */
public final class WorkAuditService {
    private final ContentAccess access;
    private final WorkAuthority authority;
    private final WorkMapper works;
    private final WorkDeletionMapper deletions;
    private final WorkAuditMapper audit;
    private final ProtectedCursor cursors;
    private final TimeAuthority time;

    public WorkAuditService(
            ContentAccess access,
            WorkAuthority authority,
            WorkMapper works,
            WorkDeletionMapper deletions,
            WorkAuditMapper audit,
            ProtectedCursor cursors,
            TimeAuthority time) {
        this.access = access;
        this.authority = authority;
        this.works = works;
        this.deletions = deletions;
        this.audit = audit;
        this.cursors = cursors;
        this.time = time;
    }

    public WorkService.Page<WorkAuditMapper.Change> list(
            EntryActor actor, UUID work, Integer requested, String cursor) {
        int limit = PageParameters.of(requested, cursor).limit();
        return access.withCaller(
                actor,
                List.of(),
                c -> {
                    authorize(c, work);
                    var binding =
                            WorkService.binding(
                                    c, "WORK_AUDIT", "WORK:" + work, "", "EVENT_DESC", limit);
                    var page =
                            cursor == null ? cursors.first(binding) : cursors.read(binding, cursor);
                    var rows =
                            audit.list(
                                    work,
                                    page.lastTime() == null ? null : Instant.parse(page.lastTime()),
                                    page.lastId(),
                                    limit + 1,
                                    time.instant());
                    for (var row : rows) time.before(row.retainUntil());
                    String next = null;
                    if (rows.size() > limit) {
                        rows = rows.subList(0, limit);
                        var last = rows.getLast();
                        next =
                                cursors.next(
                                        binding,
                                        page,
                                        last.occurredAt().toString(),
                                        last.eventId());
                    }
                    authorize(c, work);
                    return new WorkService.Page<>(rows, next);
                });
    }

    private void authorize(ContentAccess.Context c, UUID work) {
        if (works.find(work) == null) {
            if (!ContentAccess.platform(c) || !audit.retained(work, time.instant())) missing();
        } else authority.manager(c.caller(), work);
    }
}
