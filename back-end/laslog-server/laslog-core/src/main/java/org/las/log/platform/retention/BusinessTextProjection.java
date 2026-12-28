package org.las.log.platform.retention;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Supplier;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;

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

    private final BusinessTextMetadata reader;
    private final Clock clock;
    private final ThreadLocal<Window> scope = new ThreadLocal<>();

    public BusinessTextProjection(BusinessTextMetadata reader, Clock clock) {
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
        var fields = reader.textFields(kind, List.of(id));
        var at = clock.instant();
        return fields.stream()
                .filter(field -> hidden(window, field, at))
                .map(BusinessTextMetadata.Field::name)
                .toList();
    }

    /**
     * Project exactly the authorized rows in their original order. Never cache across invocations.
     */
    public <T, R> List<R> project(
            String kind,
            List<T> rows,
            Function<T, UUID> recordId,
            BiFunction<T, List<String>, R> view) {
        var window = currentWindow();
        if (rows.isEmpty()) return List.of();
        if (rows.size() == 1) {
            var row = rows.getFirst();
            return List.of(view.apply(row, fields(kind, recordId.apply(row))));
        }
        var fields = reader.textFields(kind, rows.stream().map(recordId).toList());
        var at = clock.instant();
        var masked = new HashMap<UUID, List<String>>();
        for (var field : fields) {
            if (hidden(window, field, at)) {
                masked.computeIfAbsent(field.recordId(), ignored -> new ArrayList<>())
                        .add(field.name());
            }
        }
        return rows.stream()
                .map(
                        row ->
                                view.apply(
                                        row,
                                        List.copyOf(
                                                masked.getOrDefault(
                                                        recordId.apply(row), List.of()))))
                .toList();
    }

    private static boolean hidden(Window window, BusinessTextMetadata.Field field, Instant at) {
        return field.erased() || field.hasText() && window.hidden(field.expiresAt(), at);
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
