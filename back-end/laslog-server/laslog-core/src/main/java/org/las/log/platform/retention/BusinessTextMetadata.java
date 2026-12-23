package org.las.log.platform.retention;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Retention decisions for fields of the caller's already authorized, bounded result. */
public interface BusinessTextMetadata {
    record Field(UUID recordId, String name, Instant expiresAt, boolean hasText, boolean erased) {}

    /** Public field names are sorted in ordinal order within each record. */
    List<Field> textFields(String kind, List<UUID> ids);
}
