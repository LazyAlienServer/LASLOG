package org.las.log.bulletin;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.api.NumberedPage;
import org.las.log.api.NumberedPageParameters;
import org.las.log.time.TimeAuthority;

/** Filters and the short read/lock/recheck protocol shared by the two bulletin owners. */
public record BulletinQuery(
        String scopeKind,
        UUID scopeId,
        String q,
        String sort,
        boolean archived,
        String state,
        String priority,
        NumberedPageParameters paging) {
    private static final Set<String> SCOPES = Set.of("PLATFORM", "SERVER", "PROJECT");
    private static final Set<String> SORTS = Set.of("NEWEST", "OLDEST", "TITLE_ASC", "TITLE_DESC");

    public BulletinQuery {
        if (scopeKind != null && !SCOPES.contains(scopeKind)
                || scopeId != null && (scopeKind == null || scopeKind.equals("PLATFORM"))) {
            throw new ApiException(ApiErrorCode.VALIDATION_FAILED);
        }
        if (sort == null) sort = "NEWEST";
        if (!SORTS.contains(sort)) {
            throw new ApiException(ApiErrorCode.VALIDATION_FAILED);
        }
        if (q != null) {
            q = q.strip();
            if (q.codePointCount(0, q.length()) > 200
                    || q.codePoints().anyMatch(Character::isISOControl)) {
                throw new ApiException(ApiErrorCode.VALIDATION_FAILED);
            }
            if (q.isEmpty()) q = null;
        }
    }

    public interface Row<T> {
        UUID id();

        long total();

        Instant validUntil();

        T item();
    }

    public static <T, R extends Row<T>> NumberedPage<T> read(
            TimeAuthority time, Function<Instant, List<R>> project, Consumer<List<UUID>> pin) {
        List<R> initial = project.apply(time.instant());
        var ids = initial.stream().map(Row::id).filter(java.util.Objects::nonNull).toList();
        if (!ids.isEmpty()) pin.accept(ids);
        List<R> current = project.apply(time.instant());
        if (!initial.equals(current)) throw new ApiException(ApiErrorCode.STATE_CONFLICT);
        // Even an empty, out-of-range page is accompanied by its authorized count and deadline.
        R first = current.getFirst();
        for (R row : current) {
            if (row.validUntil() != null) time.before(row.validUntil());
        }
        return new NumberedPage<>(
                current.stream().filter(row -> row.id() != null).map(Row::item).toList(),
                first.total());
    }
}
