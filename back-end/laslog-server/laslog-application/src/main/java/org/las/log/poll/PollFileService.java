package org.las.log.poll;

import static org.las.log.api.ContentCommandChecks.*;

import java.io.*;
import java.util.*;
import org.las.log.api.text.ContentFileName;
import org.las.log.bulletin.BulletinAttachmentType;
import org.las.log.api.*;
import org.las.log.authorization.ContentAccess;
import org.las.log.platform.ContentCommandAudit;
import org.las.log.platform.entry.EntryActor;
import org.las.log.storage.ContentFileReadScope;
import org.las.log.storage.ContentFileStore;
import org.las.log.storage.ContentStorageCoordinator;
import org.las.log.storage.OpenedContentFile.ReadMode;
import org.las.log.storage.OpenedContentFile;
import org.las.log.work.*;

public final class PollFileService {
    private final ContentAccess access;
    private final PollAuthority authority;
    private final PollMapper polls;
    private final PollFileMapper files;
    private final ContentFileStore store;
    private final ContentStorageCoordinator coordinator;
    private final BulletinAttachmentType types;
    private final PollService commands;
    private final ContentCommandAudit failures;

    public PollFileService(
            ContentAccess access,
            PollAuthority authority,
            PollMapper polls,
            PollFileMapper files,
            ContentFileStore store,
            ContentStorageCoordinator coordinator,
            BulletinAttachmentType types,
            PollService commands,
            ContentCommandAudit failures) {
        this.access = access;
        this.authority = authority;
        this.polls = polls;
        this.files = files;
        this.store = store;
        this.coordinator = coordinator;
        this.types = types;
        this.commands = commands;
        this.failures = failures;
    }

    public PollService.Receipt upload(
            EntryActor actor,
            UUID id,
            String name,
            String media,
            long size,
            InputStream source,
            String key,
            String request) {
        return upload(actor, id, name, media, size, source, key, request, null);
    }

    public PollService.Receipt upload(
            EntryActor actor,
            UUID id,
            String name,
            String media,
            long size,
            InputStream source,
            String key,
            String request,
            org.las.log.project.ProjectAuthority.InterventionContext intervention) {
        return failures.mutation(
                actor,
                id,
                "POLL_FILE_UPLOADED",
                request,
                () -> {
                    validKey(key);
                    String filename = ContentFileName.require(name);
                    if (size < 1 || size > 20_000_000)
                        throw new ApiException(ApiErrorCode.FILE_LIMIT_EXCEEDED);
                    String fingerprint =
                            hash("FILE_UPLOAD", id, filename, media, size, intervention);
                    var prior =
                            access.withCaller(
                                    actor,
                                    List.of(),
                                    c -> {
                                        draft(c, id, intervention);
                                        return commands.replay(c, key, fingerprint);
                                    });
                    if (prior != null) return prior;
                    UUID principal =
                            access.withCaller(
                                    actor,
                                    List.of(),
                                    c -> {
                                        draft(c, id, intervention);
                                        capacity(id, size);
                                        return c.caller().id();
                                    });
                    UUID file = UUID.randomUUID();
                    try (var permit =
                            coordinator.upload(
                                    principal, key, fingerprint, file, size, store::usableSpace)) {
                        ContentFileStore.Stored received;
                        try (source) {
                            received = store.receive(file, size, source);
                        }
                        String actual;
                        try (var lease = store.pinRead(file, size, received.sha256())) {
                            actual = types.validate(filename, media, lease::open);
                        }
                        var result =
                                access.withCaller(
                                        actor,
                                        List.of(),
                                        c -> {
                                            var owner = draft(c, id, intervention);
                                            var replay = commands.replay(c, key, fingerprint);
                                            if (replay != null)
                                                return new UploadResult(replay, false);
                                            capacity(id, size);
                                            var descriptor =
                                                    new PollFileMapper.File(
                                                            file,
                                                            id,
                                                            filename,
                                                            actual,
                                                            size,
                                                            received.sha256(),
                                                            store.storeId());
                                            required(files.blob(descriptor, commands.now()));
                                            required(files.insert(descriptor));
                                            var receipt =
                                                    commands.record(
                                                            c,
                                                            owner,
                                                            "POLL_FILE_UPLOADED",
                                                            null,
                                                            request);
                                            commands.interventionNotice(
                                                    c, owner, receipt, intervention);
                                            return new UploadResult(
                                                    commands.saved(c, receipt, key, fingerprint),
                                                    true);
                                        });
                        permit.completed();
                        if (result.created())
                            store.queueVariants(file, size, received.sha256(), actual);
                        return result.receipt();
                    } catch (IOException failure) {
                        throw new ApiException(ApiErrorCode.FILE_TRANSFER_FAILED);
                    }
                });
    }

    private record UploadResult(PollService.Receipt receipt, boolean created) {}

    public List<PollFileMapper.File> list(EntryActor actor, UUID id) {
        return access.withCaller(
                actor,
                List.of(),
                c -> {
                    authority.read(c.caller(), id);
                    return List.copyOf(files.list(id));
                });
    }

    public OpenedContentFile open(
            EntryActor actor,
            UUID id,
            UUID file,
            ContentFileStore.Variant variant,
            ContentFileReadScope scope) {
        var selected =
                access.withCaller(
                        actor,
                        List.of(),
                        c -> {
                            authority.read(c.caller(), id);
                            var descriptor =
                                    files.list(id).stream()
                                            .filter(f -> f.fileId().equals(file))
                                            .findFirst()
                                            .orElseThrow(
                                                    () ->
                                                            new ApiException(
                                                                    ApiErrorCode
                                                                            .RESOURCE_NOT_FOUND));
                            scope.adopt(
                                    c.caller().id(),
                                    store.selectRead(
                                            file,
                                            descriptor.size(),
                                            descriptor.sha256(),
                                            descriptor.mediaType(),
                                            variant),
                                    c.proof(),
                                    c.deadline());
                            return descriptor;
                        });
        try {
            scope.preflight();
            if (variant != null && !scope.derived()) {
                scope.requireRaster(selected.mediaType());
                store.queueVariants(file, selected.size(), selected.sha256(), selected.mediaType());
            }
            return scope.response(
                    selected.displayName(),
                    selected.mediaType(),
                    variant == null
                            ? ReadMode.ATTACHMENT
                            : ReadMode.INLINE);
        } catch (IOException failure) {
            throw new ApiException(ApiErrorCode.FILE_STORAGE_UNAVAILABLE);
        }
    }

    private PollMapper.Row draft(
            ContentAccess.Context c,
            UUID id,
            org.las.log.project.ProjectAuthority.InterventionContext intervention) {
        var row = authority.manage(c.caller(), id, intervention);
        if (row.everOpened() || !row.state().equals("DRAFT"))
            throw new ApiException(ApiErrorCode.STATE_CONFLICT);
        return row;
    }

    private void capacity(UUID id, long size) {
        var inventory = files.list(id);
        long bytes = 0;
        for (var file : inventory) bytes = Math.addExact(bytes, file.size());
        if (inventory.size() >= 10 || bytes > 50_000_000 - size)
            throw new ApiException(ApiErrorCode.FILE_LIMIT_EXCEEDED);
    }

    public PollService.Receipt delete(
            EntryActor actor,
            UUID id,
            UUID file,
            long version,
            String match,
            boolean confirmed,
            String key,
            String request,
            org.las.log.project.ProjectAuthority.InterventionContext intervention) {
        return failures.mutation(
                actor,
                id,
                "POLL_FILE_DELETED",
                request,
                () -> {
                    confirmed(confirmed);
                    return access.withCaller(
                            actor,
                            List.of(),
                            c -> {
                                String fingerprint =
                                        hash("FILE_DELETE", id, file, version, match, intervention);
                                var replay = commands.replay(c, key, fingerprint);
                                if (replay != null) return replay;
                                var owner = draft(c, id, intervention);
                                commands.requireMatch(owner, match);
                                if (owner.version() != version)
                                    throw new ApiException(ApiErrorCode.PRECONDITION_FAILED);
                                var descriptor =
                                        files.list(id).stream()
                                                .filter(f -> f.fileId().equals(file))
                                                .findFirst()
                                                .orElseThrow(
                                                        () ->
                                                                new ApiException(
                                                                        ApiErrorCode
                                                                                .RESOURCE_NOT_FOUND));
                                required(files.intent(descriptor, commands.now()));
                                required(files.delete(id, file));
                                required(files.erase(file));
                                var receipt =
                                        commands.record(
                                                c, owner, "POLL_FILE_DELETED", null, request);
                                commands.interventionNotice(c, owner, receipt, intervention);
                                return commands.saved(c, receipt, key, fingerprint);
                            });
                });
    }
}
