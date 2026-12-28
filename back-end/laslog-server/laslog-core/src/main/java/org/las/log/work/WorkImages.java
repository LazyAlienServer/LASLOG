package org.las.log.work;

import static org.las.log.api.ContentCommandChecks.*;

import java.io.IOException;
import java.util.*;
import org.las.log.api.*;
import org.las.log.authorization.ContentAccess;
import org.las.log.platform.entry.EntryActor;
import org.las.log.project.ProjectAuthority.InterventionContext;
import org.las.log.storage.ContentFileStore;
import org.las.log.storage.ImageHeaderInspector;

/**
 * Authorized short pin acquisition, header I/O outside transactions, final immutable-fact cache.
 */
public final class WorkImages {
    private final ContentAccess access;
    private final WorkAuthority authority;
    private final WorkFileMapper files;
    private final ContentFileStore store;
    private final ImageHeaderInspector inspector;

    public WorkImages(
            ContentAccess access,
            WorkAuthority authority,
            WorkFileMapper files,
            ContentFileStore store,
            ImageHeaderInspector inspector) {
        this.access = access;
        this.authority = authority;
        this.files = files;
        this.store = store;
        this.inspector = inspector;
    }

    public Map<UUID, ImageHeaderInspector.ImageInfo> prepare(
            EntryActor actor, UUID work, Set<UUID> ids, InterventionContext intervention) {
        if (ids.isEmpty()) return Map.of();
        var leases = new LinkedHashMap<UUID, ContentFileStore.FileReadLease>();
        var result = new HashMap<UUID, ImageHeaderInspector.ImageInfo>();
        try {
            access.withContentCaller(
                    actor,
                    intervention != null,
                    c -> {
                        authority.write(c.caller(), work, "work.edit", false, intervention);
                        var rows = files.lock(work, ids.stream().sorted().toList());
                        if (rows.size() != ids.size()) missing();
                        for (var row : rows) {
                            active(row);
                            if (row.imageMediaType() != null)
                                result.put(
                                        row.fileId(),
                                        new ImageHeaderInspector.ImageInfo(
                                                row.imageMediaType(),
                                                row.imageWidth(),
                                                row.imageHeight()));
                            else
                                leases.put(
                                        row.fileId(),
                                        store.pinRead(row.fileId(), row.size(), row.sha256()));
                        }
                        return null;
                    });
            for (var entry : leases.entrySet())
                result.put(entry.getKey(), inspector.inspect(entry.getValue()));
            return Map.copyOf(result);
        } finally {
            closeLeases(leases.values());
        }
    }

    static void closeLeases(Collection<ContentFileStore.FileReadLease> leases) {
        boolean unsafe = false;
        for (var lease : leases)
            try {
                lease.close();
            } catch (IOException failure) {
                unsafe = true;
            }
        if (unsafe) throw new ApiException(ApiErrorCode.FILE_STORAGE_UNAVAILABLE);
    }

    public void lockAndCache(
            UUID work, Set<UUID> ids, Map<UUID, ImageHeaderInspector.ImageInfo> prepared) {
        if (ids.isEmpty()) return;
        var rows = files.lock(work, ids.stream().sorted().toList());
        if (rows.size() != ids.size()) missing();
        for (var row : rows) {
            active(row);
            var info = prepared.get(row.fileId());
            if (info == null) throw new ApiException(ApiErrorCode.IMAGE_NOT_DISPLAYABLE);
            if (row.imageMediaType() == null)
                required(files.image(row.fileId(), info.mediaType(), info.width(), info.height()));
        }
    }

    public static void active(WorkFileMapper.File row) {
        if (row == null || !row.state().equals("ACTIVE")) missing();
    }
}
