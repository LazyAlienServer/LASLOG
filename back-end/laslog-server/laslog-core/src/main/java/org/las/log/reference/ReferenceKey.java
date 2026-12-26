package org.las.log.reference;

import com.fasterxml.jackson.annotation.JsonValue;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;

public record ReferenceKey(Kind kind, UUID id) {
    public ReferenceKey {
        Objects.requireNonNull(kind);
        Objects.requireNonNull(id);
    }

    public static Kind fromDirective(String raw) {
        for (var kind : Kind.values()) if (kind.directive().equals(raw)) return kind;
        throw new ApiException(ApiErrorCode.INVALID_REQUEST);
    }

    public enum Kind {
        USER,
        PROJECT,
        WORK,
        SERVER,
        ANNOUNCEMENT,
        POLL,
        TASK,
        STAGE,
        MILESTONE;

        @JsonValue
        public String directive() {
            return name().toLowerCase(Locale.ROOT);
        }
    }
}
