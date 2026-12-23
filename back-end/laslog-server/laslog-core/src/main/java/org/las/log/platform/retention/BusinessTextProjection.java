package org.las.log.platform.retention;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.platform.retention.infrastructure.BusinessTextReader;

/**
 * Invocation-scoped visibility of retained text. Thread-local state never caches a record or body.
 */
public final class BusinessTextProjection {
    /** The intersection of the time ranges in which every observed decision stays valid. */
    private static final class Window {
        private Instant from;
        private Instant until;

        Window(Instant start) {
            this.from = start;
        }

        boolean hidden(Instant deadline, Instant at) {
            if (deadline == null) return false;
            if (!at.isBefore(deadline)) {
                if (deadline.isAfter(from)) from = deadline;
                return true;
            }
            if (until == null || deadline.isBefore(until)) until = deadline;
            return false;
        }

        void recheck(Instant at) {
            if (at.isBefore(from) || until != null && !at.isBefore(until))
                throw new ApiException(ApiErrorCode.STATE_CONFLICT);
        }
    }

    private final BusinessTextReader reader;
    private final Clock clock;
    private final ThreadLocal<Window> scope = new ThreadLocal<>();

    public BusinessTextProjection(BusinessTextReader reader, Clock clock) {
        this.reader = Objects.requireNonNull(reader);
        this.clock = clock;
    }

    public <T> T current(Supplier<T> work) {
        if (scope.get() != null) throw new IllegalStateException("Nested text projection scope");
        var window = new Window(clock.instant());
        scope.set(window);
        try {
            T result = work.get();
            window.recheck(clock.instant());
            return result;
        } finally {
            scope.remove();
        }
    }

    public List<String> fields(String kind, UUID id) {
        var window = currentWindow();
        var fields = reader.textFields(kind, id);
        var at = clock.instant();
        return fields.stream()
                .filter(
                        field ->
                                field.erased()
                                        || field.hasText() && window.hidden(field.expiresAt(), at))
                .map(BusinessTextReader.Field::name)
                .sorted()
                .toList();
    }

    /** Use metadata joined from business_text_fields in the owner's bounded read query. */
    public boolean hidden(Instant expiresAt, boolean hasText, boolean erased) {
        var window = currentWindow();
        return erased || hasText && expiresAt != null && window.hidden(expiresAt, clock.instant());
    }

    private Window currentWindow() {
        var window = scope.get();
        if (window == null)
            throw new IllegalStateException("Text projection requires owning invocation");
        return window;
    }
}
