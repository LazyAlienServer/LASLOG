package org.las.log.announcement;

import static org.las.log.api.ContentCommandChecks.*;

import java.io.*;
import java.util.*;
import org.las.log.api.*;
import org.las.log.api.text.ContentFileName;
import org.las.log.authorization.ContentAccess;
import org.las.log.bulletin.BulletinAttachmentType;
import org.las.log.platform.ContentCommandAudit;
import org.las.log.platform.entry.EntryActor;
import org.las.log.storage.ContentFileReadScope;
import org.las.log.storage.ContentFileStore;
import org.las.log.storage.ContentStorageCoordinator;
import org.las.log.storage.OpenedContentFile.ReadMode;
import org.las.log.storage.OpenedContentFile;
import org.las.log.work.*;

/**
 * Receives bytes outside DB transactions; references commit only after a fresh caller/scope check.
 */
public final class AnnouncementFileService {
    private final ContentAccess access;
    private final AnnouncementAuthority authority;
    private final AnnouncementMapper announcements;
    private final AnnouncementFileMapper files;

    private final ContentFileStore store;
    private final ContentStorageCoordinator coordinator;
    private final BulletinAttachmentType types;
    private final org.las.log.time.TimeAuthority time;
    private final AnnouncementService commands;
    private final ContentCommandAudit commandAudit;
    private final org.las.log.identity.session.PasswordEvidenceCustody passwords;

    public AnnouncementFileService(
            ContentAccess access,
            AnnouncementAuthority authority,
            AnnouncementMapper announcements,
            AnnouncementFileMapper files,
            ContentFileStore store,
            ContentStorageCoordinator coordinator,
            BulletinAttachmentType types,
            org.las.log.time.TimeAuthority time,
            AnnouncementService commands,
            ContentCommandAudit commandAudit,
            org.las.log.identity.session.PasswordEvidenceCustody passwords) {
        this.access = access;
        this.authority = authority;
        this.announcements = announcements;
        this.files = files;

        this.store = store;
        this.coordinator = coordinator;
        this.types = types;
        this.time = time;
        this.commands = commands;
        this.commandAudit = commandAudit;
        this.passwords = passwords;
    }

    public AnnouncementService.Receipt upload(
            EntryActor actor,
            UUID id,
            String name,
            String media,
            long size,
            InputStream source,
            String key,
            String request) {
        return commandAudit.mutation(
                actor,
                id,
                "ANNOUNCEMENT_FILE_UPLOADED",
                request,
                () -> uploadCommand(actor, id, name, media, size, source, key, request, null));
    }

    private AnnouncementService.Receipt uploadCommand(
            EntryActor actor,
            UUID id,
            String name,
            String media,
            long size,
            InputStream source,
            String key,
            String request,
            org.las.log.project.ProjectAuthority.InterventionContext intervention) {
        validKey(key);
        String filename = ContentFileName.require(name);
        if (size < 1 || size > 20_000_000) throw new ApiException(ApiErrorCode.FILE_LIMIT_EXCEEDED);
        String fingerprint = hash("FILE_UPLOAD", id, name, media, size, intervention);
        var prior =
                caller(
                        actor,
                        intervention,
                        c -> {
                            mutable(c, id, intervention);
                            return commands.replay(c, key, fingerprint);
                        });
        if (prior != null) return prior;
        UUID principal =
                caller(
                        actor,
                        intervention,
                        c -> {
                            mutable(c, id, intervention);
                            capacity(id, size);
                            return c.caller().id();
                        });
        UUID file = UUID.randomUUID();
        try (var permit =
                coordinator.upload(principal, key, fingerprint, file, size, store::usableSpace)) {
            ContentFileStore.Stored received;
            try (source) {
                received = store.receive(file, size, source);
            }
            String actual;
            try (var lease = store.pinRead(file, size, received.sha256())) {
                actual = types.validate(filename, media, lease::open);
            }
            var receipt =
                    caller(
                            actor,
                            intervention,
                            c -> {
                                var owner = mutable(c, id, intervention);
                                var replay = commands.replay(c, key, fingerprint);
                                if (replay != null) return replay;
                                capacity(id, size);
                                var descriptor =
                                        new AnnouncementFileMapper.File(
                                                file,
                                                id,
                                                filename,
                                                actual,
                                                size,
                                                received.sha256(),
                                                store.storeId());
                                required(files.blob(descriptor, time.instant()));
                                required(files.insert(descriptor, c.caller().id()));
                                required(files.attach(id, file));
                                mutable(c, id, intervention);
                                commands.record(
                                        c,
                                        owner,
                                        "ANNOUNCEMENT_FILE_UPLOADED",
                                        file,
                                        intervention,
                                        request,
                                        false);
                                return commands.store(
                                        c,
                                        owner,
                                        "ANNOUNCEMENT_FILE_UPLOADED",
                                        file,
                                        key,
                                        fingerprint);
                            });
            permit.completed();
            if (file.equals(receipt.targetId()))
                store.queueVariants(file, size, received.sha256(), actual);
            return receipt;
        } catch (IOException failure) {
            throw new ApiException(ApiErrorCode.FILE_TRANSFER_FAILED);
        }
    }

    private AnnouncementMapper.Row mutable(
            ContentAccess.Context c,
            UUID id,
            org.las.log.project.ProjectAuthority.InterventionContext intervention) {
        var row = authority.manage(c.caller(), id, true, intervention);
        if (!Set.of("DRAFT", "PUBLISHED").contains(authority.effectiveState(row))
                || announcements.draft(id) == null)
            throw new ApiException(ApiErrorCode.STATE_CONFLICT);
        return row;
    }

    private void capacity(UUID id, long bytes) {
        var selected = new HashSet<>(files.draft(id));
        long total = 0;
        for (var file : files.all(id))
            if (selected.contains(file.fileId())) total = Math.addExact(total, file.size());
        if (selected.size() >= 10 || total > 50_000_000 - bytes)
            throw new ApiException(ApiErrorCode.FILE_LIMIT_EXCEEDED);
    }

    public List<AnnouncementFileMapper.File> list(EntryActor actor, UUID id, boolean draft) {
        return access.withCaller(
                actor,
                List.of(),
                c -> {
                    var row =
                            draft
                                    ? authority.manage(c.caller(), id, false, null)
                                    : authority.read(c.caller(), id);
                    if (row.state().equals("WITHDRAWN")) missing();
                    var allowed =
                            new HashSet<>(
                                    draft || row.state().equals("DRAFT")
                                            ? files.draft(id)
                                            : row.currentRevision() == null
                                                    ? List.<UUID>of()
                                                    : files.revision(row.currentRevision()));
                    return files.all(id).stream()
                            .filter(f -> allowed.contains(f.fileId()))
                            .toList();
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
                            var row = authority.read(c.caller(), id);
                            if (row.state().equals("WITHDRAWN")) missing();
                            var allowed =
                                    row.currentRevision() == null
                                            ? files.draft(id)
                                            : files.revision(row.currentRevision());
                            if (!allowed.contains(file)) missing();
                            var selectedFile =
                                    files.all(id).stream()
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
                                            selectedFile.size(),
                                            selectedFile.sha256(),
                                            selectedFile.mediaType(),
                                            variant),
                                    c.proof(),
                                    c.deadline());
                            authority.read(c.caller(), id);
                            return selectedFile;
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
        } catch (IOException unavailable) {
            throw new ApiException(ApiErrorCode.FILE_STORAGE_UNAVAILABLE);
        }
    }

    public AnnouncementService.Receipt uploadIntervention(
            EntryActor actor,
            UUID id,
            String name,
            String media,
            long size,
            InputStream source,
            String key,
            String request,
            org.las.log.project.ProjectAuthority.InterventionContext context) {
        return commandAudit.mutation(
                actor,
                id,
                "ANNOUNCEMENT_FILE_UPLOADED",
                request,
                () -> uploadCommand(actor, id, name, media, size, source, key, request, context));
    }

    private <T> T caller(
            EntryActor actor,
            org.las.log.project.ProjectAuthority.InterventionContext intervention,
            java.util.function.Function<ContentAccess.Context, T> action) {
        return access.withCaller(
                actor,
                List.of(),
                c ->
                        intervention == null
                                ? action.apply(c)
                                : passwords.withRecent(actor.login(), () -> action.apply(c)));
    }
}
