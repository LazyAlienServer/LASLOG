package org.las.log.work;

import static org.las.log.work.WorkCommands.*;

import java.io.*;
import java.time.Instant;
import java.util.*;
import org.las.log.api.*;
import org.las.log.api.pagination.ProtectedCursor;
import org.las.log.platform.entry.EntryActor;
import org.las.log.project.ProjectAuthority.InterventionContext;
import org.springframework.core.io.Resource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

public final class WorkFileService {
    public enum ReadMode {
        ATTACHMENT,
        INLINE
    }

    public record Upload(String fileName, long size) {}

    public record Delete(long filesVersion, boolean confirmed) {}

    public record UseChanges(
            long version,
            List<UUID> addDownloadFileIds,
            List<UUID> removeDownloadFileIds,
            UUID coverFileId,
            boolean confirmed) {}

    public record FileQuery(
            String view, String purpose, String usage, Integer limit, String cursor) {}

    public record Descriptor(
            UUID fileId,
            String name,
            String size,
            String sha256,
            List<String> uses,
            String usageState,
            Instant createdAt) {}

    public record Versioned<T>(T value, long version) {}

    public record Summary(
            String filesVersion,
            String fileBytes,
            String usedBytes,
            String unusedBytes,
            String maxTotalBytes) {}

    public record OpenedFile(
            Resource resource,
            String name,
            long size,
            String sha256,
            String mediaType,
            ReadMode mode) {}

    private final WorkAccess access;
    private final WorkAuthority authority;
    private final WorkMapper works;
    private final WorkFileMapper files;
    private final WorkCommands commands;
    private final WorkProperties properties;
    private final WorkText text;
    private final ContentFileStore store;
    private final ContentStorageCoordinator coordinator;
    private final WorkImages images;
    private final WorkImageInspector inspector;
    private final ProtectedCursor cursors;
    private final TransactionTemplate tx;

    public WorkFileService(
            WorkAccess access,
            WorkAuthority authority,
            WorkMapper works,
            WorkFileMapper files,
            WorkCommands commands,
            WorkProperties properties,
            WorkText text,
            ContentFileStore store,
            ContentStorageCoordinator coordinator,
            WorkImages images,
            WorkImageInspector inspector,
            ProtectedCursor cursors,
            PlatformTransactionManager transactions) {
        this.access = access;
        this.authority = authority;
        this.works = works;
        this.files = files;
        this.commands = commands;
        this.properties = properties;
        this.text = text;
        this.store = store;
        this.coordinator = coordinator;
        this.images = images;
        this.inspector = inspector;
        this.cursors = cursors;
        tx = new TransactionTemplate(transactions);
    }

    public Receipt upload(
            EntryActor actor,
            UUID work,
            Upload body,
            InputStream source,
            String key,
            String request,
            InterventionContext intervention) {
        return commands.mutation(
                actor,
                work,
                "WORK_FILE_UPLOADED",
                request,
                () -> uploadCommand(actor, work, body, source, key, request, intervention));
    }

    public Receipt uses(
            EntryActor actor,
            UUID work,
            UseChanges body,
            String match,
            String key,
            String request,
            InterventionContext intervention) {
        return commands.mutation(
                actor,
                work,
                "WORK_FILE_USES_CHANGED",
                request,
                () -> usesCommand(actor, work, body, match, key, request, intervention));
    }

    public Receipt delete(
            EntryActor actor,
            UUID work,
            UUID file,
            Delete body,
            String match,
            String key,
            String request,
            InterventionContext intervention) {
        return commands.mutation(
                actor,
                work,
                "WORK_FILE_DELETED",
                request,
                () -> deleteCommand(actor, work, file, body, match, key, request, intervention));
    }

    public WorkService.Page<Descriptor> list(EntryActor actor, UUID work, FileQuery query) {
        if (query == null) invalid();
        String view = query.view() == null ? "DOWNLOADS" : query.view(),
                usage = query.usage() == null ? "ALL" : query.usage();
        if (!Set.of("DOWNLOADS", "MANAGEMENT").contains(view)
                || !Set.of("ALL", "USED", "UNUSED").contains(usage)
                || query.purpose() != null
                        && !Set.of("INLINE_IMAGE", "COVER", "DOWNLOAD_ATTACHMENT")
                                .contains(query.purpose())
                || usage.equals("UNUSED") && query.purpose() != null
                || view.equals("DOWNLOADS") && (query.purpose() != null || query.usage() != null))
            invalid();
        int limit = PageParameters.of(query.limit(), query.cursor()).limit();
        return access.withContentReader(
                actor,
                true,
                c -> {
                    var scope =
                            view.equals("MANAGEMENT")
                                    ? authority.manager(c.caller(), work)
                                    : authority.read(c.caller(), work);
                    var binding =
                            WorkService.binding(
                                    c,
                                    "WORK_FILES",
                                    "WORK:" + work,
                                    hash(view, usage, query.purpose(), scope.work().filesVersion()),
                                    "CREATED_ASC",
                                    limit);
                    var page =
                            query.cursor() == null
                                    ? cursors.first(binding)
                                    : cursors.read(binding, query.cursor());
                    var rows =
                            files.list(
                                    work,
                                    view.equals("DOWNLOADS"),
                                    query.purpose(),
                                    usage,
                                    page.lastTime() == null ? null : Instant.parse(page.lastTime()),
                                    page.lastId(),
                                    limit + 1);
                    String next = null;
                    if (rows.size() > limit) {
                        rows = rows.subList(0, limit);
                        var last = rows.getLast();
                        next =
                                cursors.next(
                                        binding, page, last.createdAt().toString(), last.fileId());
                    }
                    if (view.equals("MANAGEMENT")) authority.manager(c.caller(), work);
                    else authority.read(c.caller(), work);
                    return new WorkService.Page<>(
                            rows.stream().map(WorkFileService::descriptor).toList(), next);
                });
    }

    public Summary summary(EntryActor actor, UUID work) {
        return access.withContentReader(
                actor,
                true,
                c -> {
                    var scope = authority.manager(c.caller(), work);
                    var total = files.summary(work);
                    if (total.total() != scope.work().fileBytes()) unavailable();
                    authority.manager(c.caller(), work);
                    return new Summary(
                            Long.toString(scope.work().filesVersion()),
                            Long.toString(total.total()),
                            Long.toString(total.used()),
                            Long.toString(total.unused()),
                            Long.toString(properties.files().maxTotalBytes()));
                });
    }

    public Versioned<Descriptor> detail(EntryActor actor, UUID work, UUID file) {
        return access.withContentReader(
                actor,
                true,
                c -> {
                    var scope = authority.read(c.caller(), work);
                    var row = visible(c, scope, file);
                    authority.read(c.caller(), work);
                    return new Versioned<>(descriptor(row), scope.work().filesVersion());
                });
    }

    private Receipt uploadCommand(
            EntryActor actor,
            UUID work,
            Upload body,
            InputStream source,
            String key,
            String request,
            InterventionContext intervention) {
        if (body == null || body.size() < 0) invalid();
        validKey(key);
        String name = text.fileName(body.fileName());
        String fingerprint = hash("WORK_FILE_UPLOADED", work, name, body.size(), intervention);
        var first =
                access.withContentCaller(
                        actor,
                        intervention,
                        c -> {
                            var prior = commands.replay(c, key, fingerprint);
                            if (prior != null) return new UploadStart(prior, null);
                            var scope =
                                    authority.write(
                                            c.caller(), work, "work.edit", false, intervention);
                            capacity(scope.work(), body.size());
                            return new UploadStart(null, c.caller().id());
                        });
        if (first.prior() != null) return first.prior();
        UUID file = UUID.randomUUID();
        boolean committed = false;
        try (var permit =
                coordinator.upload(
                        first.actor(), key, fingerprint, file, body.size(), store::usableSpace)) {
            ContentFileStore.Stored stored;
            try (source) {
                stored = store.receive(file, body.size(), source);
            }
            var receipt =
                    access.withContentCaller(
                            actor,
                            intervention,
                            c -> {
                                var prior = commands.replay(c, key, fingerprint);
                                if (prior != null) return prior;
                                var before =
                                        authority
                                                .write(
                                                        c.caller(),
                                                        work,
                                                        "work.edit",
                                                        false,
                                                        intervention)
                                                .work();
                                capacity(before, stored.size());
                                var row =
                                        new WorkFileMapper.File(
                                                file,
                                                work,
                                                c.caller().id(),
                                                store.storeId(),
                                                name,
                                                stored.size(),
                                                stored.sha256(),
                                                "ACTIVE",
                                                commands.now(),
                                                null,
                                                null,
                                                null,
                                                "");
                                required(files.insert(row));
                                required(works.inventory(work, stored.size()));
                                var after = works.find(work);
                                String action =
                                        WorkService.action("WORK_FILE_UPLOADED", intervention);
                                commands.record(
                                        c,
                                        before,
                                        after,
                                        action,
                                        file,
                                        intervention,
                                        request,
                                        false,
                                        List.of());
                                authority.write(c.caller(), work, "work.edit", false, intervention);
                                return commands.store(
                                        c,
                                        work,
                                        action,
                                        file,
                                        "SUCCEEDED",
                                        null,
                                        after.filesVersion(),
                                        key,
                                        fingerprint);
                            });
            committed = true;
            return receipt;
        } catch (IOException error) {
            throw new ApiException(ApiErrorCode.FILE_TRANSFER_FAILED);
        } finally {
            if (!committed) discardUncommitted(file);
        }
    }

    private record UploadStart(Receipt prior, UUID actor) {}

    private void discardUncommitted(UUID file) {
        try {
            if (!tx.execute(s -> files.known(file))) store.delete(file);
        } catch (Exception unknown) {
            /* A commit outcome or database outage must never delete possibly committed content. */
        }
    }

    private void capacity(WorkMapper.Row work, long bytes) {
        if (bytes > properties.files().maxTotalBytes()
                || work.fileBytes() > properties.files().maxTotalBytes() - bytes)
            throw new ApiException(ApiErrorCode.FILE_LIMIT_EXCEEDED);
    }

    private Receipt usesCommand(
            EntryActor actor,
            UUID work,
            UseChanges body,
            String match,
            String key,
            String request,
            InterventionContext intervention) {
        if (body == null) invalid();
        confirmed(body.confirmed());
        validKey(key);
        var add = ids(body.addDownloadFileIds());
        var remove = ids(body.removeDownloadFileIds());
        if (!Collections.disjoint(add, remove)) invalid();
        String fingerprint =
                hash(
                        "USES",
                        work,
                        body.version(),
                        add,
                        remove,
                        body.coverFileId(),
                        match,
                        intervention);
        var prior =
                access.withContentCaller(
                        actor,
                        intervention,
                        c -> {
                            var saved = commands.replay(c, key, fingerprint);
                            if (saved == null)
                                authority.write(c.caller(), work, "work.edit", false, intervention);
                            return saved;
                        });
        if (prior != null) return prior;
        Set<UUID> cover = body.coverFileId() == null ? Set.of() : Set.of(body.coverFileId());
        var prepared = images.prepare(actor, work, cover, intervention);
        return access.withContentCaller(
                actor,
                intervention,
                c -> {
                    var saved = commands.replay(c, key, fingerprint);
                    if (saved != null) return saved;
                    var before =
                            authority
                                    .write(c.caller(), work, "work.edit", false, intervention)
                                    .work();
                    version(before.version(), body.version(), match);
                    var all = new TreeSet<>(add);
                    all.addAll(remove);
                    all.addAll(cover);
                    all.addAll(files.purpose(work, "COVER"));
                    if (!all.isEmpty()) {
                        var rows = files.lock(work, List.copyOf(all));
                        if (rows.size() != all.size()) missing();
                        rows.forEach(WorkImages::active);
                    }
                    images.lockAndCache(work, cover, prepared);
                    var downloads = new HashSet<>(files.purpose(work, "DOWNLOAD_ATTACHMENT"));
                    for (UUID id : remove)
                        if (downloads.contains(id))
                            required(files.removeUse(work, id, "DOWNLOAD_ATTACHMENT"));
                    for (UUID id : add)
                        if (!downloads.contains(id))
                            required(files.addUse(work, id, "DOWNLOAD_ATTACHMENT"));
                    var old = files.purpose(work, "COVER");
                    for (UUID id : old)
                        if (!cover.contains(id)) required(files.removeUse(work, id, "COVER"));
                    for (UUID id : cover)
                        if (!old.contains(id)) required(files.addUse(work, id, "COVER"));
                    required(works.advance(work, true, commands.now()));
                    var after = works.find(work);
                    String action = WorkService.action("WORK_FILE_USES_CHANGED", intervention);
                    commands.record(
                            c,
                            before,
                            after,
                            action,
                            work,
                            intervention,
                            request,
                            false,
                            List.of());
                    return commands.store(
                            c,
                            work,
                            action,
                            work,
                            "SUCCEEDED",
                            after.version(),
                            after.filesVersion(),
                            key,
                            fingerprint);
                });
    }

    private Receipt deleteCommand(
            EntryActor actor,
            UUID work,
            UUID file,
            Delete body,
            String match,
            String key,
            String request,
            InterventionContext intervention) {
        if (body == null) invalid();
        confirmed(body.confirmed());
        validKey(key);
        String fingerprint =
                hash("DELETE_FILE", work, file, body.filesVersion(), match, intervention);
        var receipt =
                access.withContentCaller(
                        actor,
                        intervention,
                        c -> {
                            var prior = commands.replay(c, key, fingerprint);
                            if (prior != null) return prior;
                            var before =
                                    authority
                                            .write(
                                                    c.caller(),
                                                    work,
                                                    "work.edit",
                                                    false,
                                                    intervention)
                                            .work();
                            version(before.filesVersion(), body.filesVersion(), match);
                            var rows = files.lock(work, List.of(file));
                            if (rows.size() != 1) missing();
                            var row = rows.getFirst();
                            WorkImages.active(row);
                            if (!row.uses().isEmpty())
                                throw new ApiException(ApiErrorCode.FILE_IN_USE);
                            required(files.deleting(work, file));
                            required(files.intent(row, commands.now()));
                            required(works.inventory(work, -row.size()));
                            var after = works.find(work);
                            String action = WorkService.action("WORK_FILE_DELETED", intervention);
                            commands.record(
                                    c,
                                    before,
                                    after,
                                    action,
                                    file,
                                    intervention,
                                    request,
                                    false,
                                    List.of());
                            return commands.store(
                                    c,
                                    work,
                                    action,
                                    file,
                                    "SUCCEEDED",
                                    null,
                                    after.filesVersion(),
                                    key,
                                    fingerprint);
                        });
        cleanup();
        return receipt;
    }

    public OpenedFile open(
            EntryActor actor, UUID work, UUID file, ReadMode mode, WorkFileReadScope scope) {
        if (mode == null || scope == null) invalid();
        var row =
                access.withContentReader(
                        actor,
                        true,
                        c -> {
                            var permission = authority.read(c.caller(), work);
                            var current = visible(c, permission, file);
                            var locked = files.lock(work, List.of(file));
                            if (locked.size() != 1) missing();
                            current = locked.getFirst();
                            WorkImages.active(current);
                            scope.acquire();
                            ContentFileStore.FileReadLease lease =
                                    store.pinRead(file, current.size(), current.sha256());
                            try {
                                scope.adopt(lease, c.proof(), c.deadline());
                                scope.narrow(permission.supportUntil());
                                return current;
                            } catch (RuntimeException failure) {
                                try {
                                    lease.close();
                                } catch (IOException close) {
                                    failure.addSuppressed(close);
                                }
                                throw failure;
                            }
                        });
        try {
            scope.preflight();
            String media = "application/octet-stream";
            WorkImageInspector.ImageInfo info = null;
            if (mode == ReadMode.INLINE) {
                if (row.imageMediaType() != null) media = row.imageMediaType();
                else {
                    try (var lease = store.pinRead(file, row.size(), row.sha256())) {
                        info = inspector.inspect(lease);
                        media = info.mediaType();
                    }
                }
            }
            var inspected = info;
            access.withContentReader(
                    actor,
                    true,
                    c -> {
                        var permission = authority.read(c.caller(), work);
                        var current = visible(c, permission, file);
                        if (current.size() != row.size() || !current.sha256().equals(row.sha256()))
                            unavailable();
                        scope.narrow(c.deadline());
                        scope.narrow(permission.supportUntil());
                        if (inspected != null && current.imageMediaType() == null)
                            required(
                                    files.image(
                                            file,
                                            inspected.mediaType(),
                                            inspected.width(),
                                            inspected.height()));
                        return null;
                    });
            return new OpenedFile(
                    new PinnedWorkFileResource(scope, file, row.displayName(), row.size()),
                    row.displayName(),
                    row.size(),
                    row.sha256(),
                    media,
                    mode);
        } catch (IOException failure) {
            throw new ApiException(ApiErrorCode.FILE_STORAGE_UNAVAILABLE);
        }
    }

    private WorkFileMapper.File visible(
            WorkAccess.Context c, WorkMapper.Access permission, UUID id) {
        var row = files.find(permission.workId(), id);
        WorkImages.active(row);
        if (row.uses().isEmpty()) authority.manager(c.caller(), permission.workId());
        return row;
    }

    private SortedSet<UUID> ids(List<UUID> values) {
        if (values == null
                || values.size() > properties.uses().batchMax()
                || values.stream().anyMatch(Objects::isNull)) invalid();
        var result = new TreeSet<>(values);
        if (result.size() != values.size()) invalid();
        return result;
    }

    private static Descriptor descriptor(WorkFileMapper.File file) {
        return new Descriptor(
                file.fileId(),
                file.displayName(),
                Long.toString(file.size()),
                file.sha256(),
                file.uses(),
                file.uses().isEmpty() ? "UNUSED" : "USED",
                file.createdAt());
    }

    public void cleanup() {
        if (!store.ready()) return;
        var intents = tx.execute(s -> files.intents(commands.now(), properties.cleanup().batch()));
        for (var intent : intents) {
            if (!store.storeId().equals(intent.storeId())) {
                store.fail();
                throw new ApiException(ApiErrorCode.FILE_STORAGE_UNAVAILABLE);
            }
            try {
                if (store.delete(intent.fileId()))
                    tx.executeWithoutResult(
                            s -> required(files.completed(intent.storeId(), intent.fileId())));
            } catch (IOException failure) {
                tx.executeWithoutResult(
                        s ->
                                required(
                                        files.failed(
                                                intent.storeId(),
                                                intent.fileId(),
                                                commands.now())));
            }
        }
        try {
            store.cleanupOrphans(
                    commands.now().minus(properties.cleanup().orphanGrace()),
                    id -> tx.execute(s -> files.known(id)),
                    properties.cleanup().batch() - intents.size());
        } catch (IOException error) {
            store.fail();
        }
    }
}
