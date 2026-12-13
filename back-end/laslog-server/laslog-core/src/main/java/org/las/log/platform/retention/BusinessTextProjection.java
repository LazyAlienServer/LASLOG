package org.las.log.platform.retention;

import java.time.*;
import java.util.*;
import java.util.function.Supplier;
import org.las.log.api.*;
import org.las.log.platform.retention.infrastructure.BusinessTextReader;

/**
 * Owning, platform-gated projections. The thread-local is a finally-cleared invocation scope, not a
 * cache.
 */
public final class BusinessTextProjection {
    private record Read(List<BusinessTextReader.Field> fields, List<String> expired) {}

    private final BusinessTextReader reader;
    private final Clock clock;
    private final ThreadLocal<List<Read>> scope = new ThreadLocal<>();

    public BusinessTextProjection(BusinessTextReader reader, Clock clock) {
        this.reader = Objects.requireNonNull(reader);
        this.clock = clock;
    }

    public <T> T current(Supplier<T> work) {
        if (scope.get() != null) throw new IllegalStateException("Nested text projection scope");
        Instant started = clock.instant();
        var reads = new ArrayList<Read>();
        scope.set(reads);
        try {
            T result = work.get();
            Instant finished = clock.instant();
            if (finished.isBefore(started)
                    || reads.stream()
                            .anyMatch(
                                    read ->
                                            !read.expired()
                                                    .equals(expired(read.fields(), finished))))
                throw new ApiException(ApiErrorCode.STATE_CONFLICT);
            return result;
        } finally {
            scope.remove();
        }
    }

    public List<String> fields(String kind, UUID id) {
        var reads = scope.get();
        if (reads == null)
            throw new IllegalStateException("Text projection requires owning invocation");
        var fields = List.copyOf(reader.textFields(kind, id));
        var expired = expired(fields, clock.instant());
        reads.add(new Read(fields, expired));
        return expired;
    }

    private static List<String> expired(List<BusinessTextReader.Field> fields, Instant time) {
        return fields.stream()
                .filter(
                        field ->
                                field.erased()
                                        || field.hasText()
                                                && field.expiresAt() != null
                                                && !time.isBefore(field.expiresAt()))
                .map(BusinessTextReader.Field::name)
                .sorted()
                .toList();
    }
}
