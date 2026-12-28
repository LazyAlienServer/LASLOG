package org.las.log.storage;

import org.springframework.core.io.Resource;

/** Representation of a private file after its owner has admitted the read. */
public record OpenedContentFile(
        Resource resource,
        String name,
        long size,
        String sha256,
        String mediaType,
        ReadMode mode,
        boolean animatedSource) {
    public enum ReadMode {
        ATTACHMENT,
        DOWNLOAD_ATTACHMENT,
        INLINE
    }
}
