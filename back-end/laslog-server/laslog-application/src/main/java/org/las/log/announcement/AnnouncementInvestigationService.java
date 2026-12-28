package org.las.log.announcement;

import static org.las.log.api.ContentCommandChecks.*;

import java.io.IOException;
import java.util.*;
import org.las.log.api.*;
import org.las.log.authorization.ContentAccess;
import org.las.log.bulletin.BulletinText;
import org.las.log.identity.session.PasswordEvidenceCustody;
import org.las.log.platform.audit.ContentInvestigationAudit;
import org.las.log.platform.entry.EntryActor;
import org.las.log.storage.ContentFileReadScope;
import org.las.log.storage.ContentFileStore;
import org.las.log.storage.OpenedContentFile;
import org.las.log.storage.OpenedContentFile.ReadMode;
import org.las.log.storage.PinnedContentFileResource;
import org.las.log.time.TimeAuthority;
import org.las.log.work.*;

/**
 * Exact retained revision; every body and binary disclosure has its own current step-up and
 * required audit.
 */
public final class AnnouncementInvestigationService {
    public record Evidence(
            AnnouncementMapper.Revision revision, List<AnnouncementFileMapper.File> files) {}

    private final ContentAccess access;
    private final AnnouncementMapper announcements;
    private final AnnouncementFileMapper files;
    private final PasswordEvidenceCustody passwords;
    private final ContentInvestigationAudit audit;
    private final ContentFileStore store;
    private final TimeAuthority time;

    public AnnouncementInvestigationService(
            ContentAccess access,
            AnnouncementMapper announcements,
            AnnouncementFileMapper files,
            PasswordEvidenceCustody passwords,
            ContentInvestigationAudit audit,
            ContentFileStore store,
            TimeAuthority time) {
        this.access = access;
        this.announcements = announcements;
        this.files = files;
        this.passwords = passwords;
        this.audit = audit;
        this.store = store;
        this.time = time;
    }

    public Evidence inspect(
            EntryActor actor,
            UUID id,
            UUID revision,
            String reason,
            boolean confirmed,
            String request) {
        return audit.attempt(
                actor,
                "ANNOUNCEMENT",
                id,
                revision,
                null,
                reason,
                request,
                () -> {
                    validate(reason, confirmed);
                    return access.withCaller(
                            actor,
                            List.of(),
                            c -> {
                                if (!ContentAccess.platform(c))
                                    throw new ApiException(ApiErrorCode.ACCESS_DENIED);
                                return passwords.withRecent(
                                        actor.login(),
                                        () -> {
                                            var retained = retained(id, revision);
                                            var selected = new HashSet<>(files.revision(revision));
                                            var descriptors =
                                                    files.all(id).stream()
                                                            .filter(
                                                                    f ->
                                                                            selected.contains(
                                                                                    f.fileId()))
                                                            .toList();
                                            if (retained.retainUntil() != null)
                                                time.before(retained.retainUntil());
                                            audit.success(
                                                    actor,
                                                    c.caller().id(),
                                                    "ANNOUNCEMENT",
                                                    id,
                                                    revision,
                                                    null,
                                                    reason,
                                                    request,
                                                    time.instant());
                                            return new Evidence(retained, descriptors);
                                        });
                            });
                });
    }

    public OpenedContentFile open(
            EntryActor actor,
            UUID id,
            UUID revision,
            UUID file,
            String reason,
            boolean confirmed,
            String request,
            ContentFileReadScope scope) {
        return audit.attempt(
                actor,
                "ANNOUNCEMENT",
                id,
                revision,
                file,
                reason,
                request,
                () -> {
                    validate(reason, confirmed);
                    var selected =
                            access.withCaller(
                                    actor,
                                    List.of(),
                                    c -> {
                                        if (!ContentAccess.platform(c))
                                            throw new ApiException(ApiErrorCode.ACCESS_DENIED);
                                        return passwords.withRecentDeadline(
                                                actor.login(),
                                                passwordDeadline -> {
                                                    var retained = retained(id, revision);
                                                    if (!files.revision(revision).contains(file))
                                                        missing();
                                                    var descriptor =
                                                            files.all(id).stream()
                                                                    .filter(
                                                                            f ->
                                                                                    f.fileId()
                                                                                            .equals(
                                                                                                    file))
                                                                    .findFirst()
                                                                    .orElseThrow(
                                                                            () ->
                                                                                    new ApiException(
                                                                                            ApiErrorCode
                                                                                                    .RESOURCE_NOT_FOUND));
                                                    scope.adopt(
                                                            c.caller().id(),
                                                            store.pinRead(
                                                                    file,
                                                                    descriptor.size(),
                                                                    descriptor.sha256()),
                                                            c.proof(),
                                                            c.deadline());
                                                    scope.narrow(retained.retainUntil());
                                                    scope.narrow(passwordDeadline);
                                                    try {
                                                        scope.preflight();
                                                    } catch (IOException failure) {
                                                        throw new ApiException(
                                                                ApiErrorCode
                                                                        .FILE_STORAGE_UNAVAILABLE);
                                                    }
                                                    if (retained.retainUntil() != null)
                                                        time.before(retained.retainUntil());
                                                    audit.success(
                                                            actor,
                                                            c.caller().id(),
                                                            "ANNOUNCEMENT",
                                                            id,
                                                            revision,
                                                            file,
                                                            reason,
                                                            request,
                                                            time.instant());
                                                    return descriptor;
                                                });
                                    });
                    return new OpenedContentFile(
                            new PinnedContentFileResource(
                                    scope, file, selected.displayName(), selected.size()),
                            selected.displayName(),
                            selected.size(),
                            selected.sha256(),
                            selected.mediaType(),
                            ReadMode.ATTACHMENT,
                            false);
                });
    }

    private AnnouncementMapper.Revision retained(UUID id, UUID revision) {
        var row = announcements.lock(id);
        var retained = announcements.revision(revision);
        if (row == null
                || retained == null
                || !retained.announcementId().equals(id)
                || retained.retainUntil() != null
                        && !time.instant().isBefore(retained.retainUntil())) missing();
        return retained;
    }

    private static void validate(String reason, boolean confirmed) {
        confirmed(confirmed);
        BulletinText.plain(reason);
        if (reason.isBlank()) invalid();
    }
}
