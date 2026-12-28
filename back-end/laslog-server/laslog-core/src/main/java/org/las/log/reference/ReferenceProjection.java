package org.las.log.reference;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.UUID;

/** Only fields that the current target owner has approved for disclosure. No target bodies. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ReferenceProjection(
        ReferenceKey.Kind kind,
        UUID id,
        UUID projectId,
        String title,
        String summary,
        String state,
        String frozenLabel) {
    ReferenceKey key() {
        return new ReferenceKey(kind, id);
    }

    ReferenceProjection withFrozenLabel(String label) {
        return new ReferenceProjection(kind, id, projectId, title, summary, state, label);
    }
}
