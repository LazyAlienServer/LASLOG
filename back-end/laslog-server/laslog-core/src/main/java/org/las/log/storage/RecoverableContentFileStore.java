package org.las.log.storage;

import java.util.UUID;

/** Only startup recovery may verify unready storage or open it for business. */
public interface RecoverableContentFileStore extends ContentFileStore {
    void initialize(UUID registered, boolean emptyInventory);

    FileReadLease pinForVerification(UUID file, long length, String sha256);

    void verifySize(UUID file, long length) throws java.io.IOException;

    void markReady();
}
