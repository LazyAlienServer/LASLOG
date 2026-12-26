package org.las.log.work;

import java.util.List;
import java.util.UUID;
import org.las.log.api.pagination.ProtectedCursor;
import org.las.log.authorization.ContentAccess;
import org.las.log.platform.entry.EntryActor;
import org.las.log.reference.ReferenceBacklinks;
import org.las.log.reference.ReferenceKey;
import org.las.log.reference.ReferenceSource;

/** Browser continuation is scoped to the exact login and target, never an authority proof. */
public final class ReferenceBacklinkPages {
    public record Page(List<ReferenceBacklinks.Link> items, String nextCursor) {}

    private final ContentAccess access;
    private final ReferenceBacklinks backlinks;
    private final ProtectedCursor cursors;

    public ReferenceBacklinkPages(
            ContentAccess access, ReferenceBacklinks backlinks, ProtectedCursor cursors) {
        this.access = access;
        this.backlinks = backlinks;
        this.cursors = cursors;
    }

    public Page read(EntryActor actor, ReferenceKey target, UUID project, String cursor) {
        int limit = 20;
        return access.withContentReader(
                actor,
                true,
                caller -> {
                    String scope =
                            target.kind().name()
                                    + ":"
                                    + target.id()
                                    + (project == null ? "" : ":" + project);
                    var binding =
                            WorkService.binding(
                                    caller, "RESOURCE_BACKLINKS", scope, "", "OWNER_ID_ASC", limit);
                    var page =
                            cursor == null ? cursors.first(binding) : cursors.read(binding, cursor);
                    var after =
                            page.lastId() == null
                                    ? null
                                    : new ReferenceBacklinks.Position(
                                            ReferenceSource.Field.valueOf(page.lastTime()),
                                            page.lastId());
                    var links = backlinks.read(caller.caller(), target, project, after, limit);
                    var last = links.next();
                    return new Page(
                            links.items(),
                            last == null
                                    ? null
                                    : cursors.next(binding, page, last.field().name(), last.id()));
                });
    }
}
