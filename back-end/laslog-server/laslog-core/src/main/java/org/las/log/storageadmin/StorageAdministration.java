package org.las.log.storageadmin;

import java.time.Instant;
import java.util.*;
import java.util.function.Function;
import org.las.log.api.*;
import org.las.log.api.pagination.ProtectedCursor;
import org.las.log.authorization.ContentAccess;
import org.las.log.platform.entry.EntryActor;
import org.las.log.storage.ContentStorageCoordinator;
import org.las.log.storage.ContentStorageOperations;
import org.las.log.time.TimeAuthority;

/**
 * Current platform-only metadata read. Never issues a content lease or bypasses the owner routes.
 */
public final class StorageAdministration {
    public enum Kind {
        PROJECT,
        WORK,
        ANNOUNCEMENT,
        POLL
    }

    public enum Order {
        BYTES,
        FILES
    }

    public record Resource(
            Kind kind,
            UUID id,
            String title,
            UUID projectId,
            String files,
            String bytes,
            String imageFiles,
            String imageBytes) {}

    public record Page(List<Resource> items, String nextCursor) {}

    public record Usage(String ownerKind, String contentKind, String files, String bytes) {}

    public record Volume(
            Instant observedAt,
            String totalBytes,
            String usableBytes,
            List<Usage> originals,
            String pendingFiles,
            String pendingBytes) {}

    public record Transfer(
            int active,
            int limit,
            int principalLimit,
            String completed,
            String failed,
            String bytes,
            String globalRejected,
            String principalRejected) {}

    public record Derivatives(
            int queued, int processing, String failed, String files, String bytes) {}

    public record Summary(
            boolean ready,
            Volume volume,
            int downloads,
            int downloadLimit,
            Transfer upload,
            Transfer ordinary,
            Transfer preview,
            Derivatives derivatives) {}

    private final ContentAccess access;
    private final StorageResourceMapper resources;
    private final ContentStorageOperations operations;
    private final ProtectedCursor cursors;
    private final TimeAuthority time;

    public StorageAdministration(
            ContentAccess access,
            StorageResourceMapper resources,
            ContentStorageOperations operations,
            ProtectedCursor cursors,
            TimeAuthority time) {
        this.access = access;
        this.resources = resources;
        this.operations = operations;
        this.cursors = cursors;
        this.time = time;
    }

    public record Capacity(Instant observedAt, String files, String bytes, String usableBytes) {}

    public Capacity capacity(EntryActor actor) {
        return qualified(
                actor,
                ignored -> {
                    var usage = operations.currentUsage();
                    if (usage == null) return null;
                    var inventory = usage.inventory();
                    return new Capacity(
                            usage.observedAt(),
                            number(inventory.files()),
                            number(inventory.bytes()),
                            number(usage.usableBytes()));
                });
    }

    public Summary summary(EntryActor actor) {
        return qualified(
                actor,
                ignored -> {
                    var snapshot = operations.snapshot();
                    var usage = snapshot.ready() ? snapshot.usage() : null;
                    var volume =
                            usage == null
                                    ? null
                                    : new Volume(
                                            usage.observedAt(),
                                            number(usage.volumeBytes()),
                                            number(usage.usableBytes()),
                                            usage.originals().stream()
                                                    .map(
                                                            row ->
                                                                    new Usage(
                                                                            row.ownerKind(),
                                                                            row.contentKind(),
                                                                            number(row.files()),
                                                                            number(row.bytes())))
                                                    .toList(),
                                            number(usage.pending().files()),
                                            number(usage.pending().bytes()));
                    var transfers = snapshot.transfers();
                    var derivatives = snapshot.derivatives();
                    return new Summary(
                            snapshot.ready(),
                            volume,
                            transfers.downloads(),
                            transfers.downloadLimit(),
                            transfer(transfers.upload()),
                            transfer(transfers.ordinary()),
                            transfer(transfers.preview()),
                            new Derivatives(
                                    derivatives.queued(),
                                    derivatives.processing(),
                                    number(derivatives.failed()),
                                    derivatives.lastScanFiles() == null
                                            ? null
                                            : number(derivatives.lastScanFiles()),
                                    derivatives.lastScanBytes() == null
                                            ? null
                                            : number(derivatives.lastScanBytes())));
                });
    }

    public Page page(
            EntryActor actor,
            Kind kind,
            UUID projectId,
            String search,
            Order order,
            int limit,
            String cursor) {
        return qualified(
                actor,
                c -> {
                    if (projectId != null && kind == Kind.PROJECT || limit < 1 || limit > 50)
                        invalid();
                    String filter = search == null ? "" : search.strip();
                    if (filter.codePointCount(0, filter.length()) > 64
                            || filter.codePoints().anyMatch(Character::isISOControl)) invalid();
                    var context =
                            new ProtectedCursor.Context(
                                    "storage.resources",
                                    c.caller().id(),
                                    actor.login().loginId(),
                                    actor.login().processGeneration(),
                                    (kind == null ? "ALL" : kind.name()) + ":" + projectId,
                                    filter,
                                    order.name(),
                                    limit);
                    ProtectedCursor.Page paging = null;
                    ApiException rejectedCursor = null;
                    try {
                        paging =
                                cursor == null
                                        ? cursors.first(context)
                                        : cursors.read(context, cursor);
                    } catch (ApiException failure) {
                        if (projectId == null || failure.code() != ApiErrorCode.INVALID_REQUEST)
                            throw failure;
                        // A hidden project still returns not found, regardless of cursor validity.
                        rejectedCursor = failure;
                    }
                    Long metric = null;
                    String lastKind = null;
                    if (paging != null && paging.lastTime() != null) {
                        int colon = paging.lastTime().indexOf(':');
                        metric = Long.valueOf(paging.lastTime().substring(0, colon));
                        lastKind = paging.lastTime().substring(colon + 1);
                    }
                    var found =
                            resources.page(
                                    new StorageResourceMapper.Query(
                                            kind == null ? null : kind.name(),
                                            projectId,
                                            filter.isEmpty() ? null : filter,
                                            order == Order.FILES,
                                            metric,
                                            lastKind,
                                            paging == null ? null : paging.lastId(),
                                            null,
                                            rejectedCursor == null ? limit + 1 : 1,
                                            c.caller().id(),
                                            time.instant()));
                    if (!found.isEmpty() && found.getFirst().kind() == null) missing();
                    if (rejectedCursor != null) throw rejectedCursor;
                    var page = found.subList(0, Math.min(limit, found.size()));
                    String next = null;
                    if (found.size() > limit) {
                        var last = page.getLast();
                        next =
                                cursors.next(
                                        context,
                                        paging,
                                        (order == Order.FILES ? last.files() : last.bytes())
                                                + ":"
                                                + last.kind(),
                                        last.id());
                    }
                    return new Page(page.stream().map(this::resource).toList(), next);
                });
    }

    public Resource resource(EntryActor actor, Kind kind, UUID id) {
        return qualified(actor, c -> resource(exact(kind, id, c.caller().id())));
    }

    private StorageResourceMapper.Row exact(Kind kind, UUID id, UUID principal) {
        var found =
                resources.page(
                        new StorageResourceMapper.Query(
                                kind.name(),
                                null,
                                null,
                                false,
                                null,
                                null,
                                null,
                                id,
                                1,
                                principal,
                                time.instant()));
        if (found.isEmpty()) missing();
        return found.getFirst();
    }

    private <T> T qualified(EntryActor actor, Function<ContentAccess.Context, T> read) {
        return access.withCaller(
                actor,
                true,
                c -> {
                    if (!ContentAccess.platform(c))
                        throw new ApiException(ApiErrorCode.ACCESS_DENIED);
                    return read.apply(c);
                });
    }

    private static String number(long value) {
        return Long.toString(value);
    }

    private Resource resource(StorageResourceMapper.Row row) {
        if (row.authorityUntil() != null) time.before(row.authorityUntil());
        return new Resource(
                Kind.valueOf(row.kind()),
                row.id(),
                row.title(),
                row.projectId(),
                number(row.files()),
                number(row.bytes()),
                number(row.imageFiles()),
                number(row.imageBytes()));
    }

    private static Transfer transfer(ContentStorageCoordinator.Transfer v) {
        return new Transfer(
                v.active(),
                v.limit(),
                v.principalLimit(),
                number(v.completed()),
                number(v.failed()),
                number(v.bytes()),
                number(v.globalRejected()),
                number(v.principalRejected()));
    }

    private static void invalid() {
        throw new ApiException(ApiErrorCode.INVALID_REQUEST);
    }

    private static void missing() {
        throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
    }
}
