package org.las.log.reference;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.api.ResourceReader;

/** Reverse links page only qualified owner rows. Hidden rows never determine a cursor or count. */
public final class ReferenceBacklinks {
    /**
     * A source is not a target kind: completion occurrences and manual posts have their own routes.
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Link(ReferenceSource.Field field, UUID id, UUID projectId, String title) {}

    public record Position(ReferenceSource.Field field, UUID id) {}

    public record Page(List<Link> items, Position next) {}

    public interface Owner {
        ReferenceSource.Field field();

        /** Filter with the source owner's current policy before ordering and LIMIT. */
        List<Link> readableSources(
                ResourceReader reader, ReferenceKey target, UUID after, int limit);
    }

    private final Map<ReferenceSource.Field, Owner> owners =
            new EnumMap<>(ReferenceSource.Field.class);
    private final ReferenceResolver targets;

    public ReferenceBacklinks(ReferenceResolver targets, List<Owner> adapters) {
        this.targets = targets;
        for (var adapter : adapters) {
            if (owners.putIfAbsent(adapter.field(), adapter) != null)
                throw new IllegalArgumentException("Duplicate backlink owner");
        }
    }

    public Page read(
            ResourceReader reader, ReferenceKey target, UUID project, Position after, int limit) {
        if (limit < 1 || limit > 50) throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        var qualified = targets.read(reader, Set.of(target)).get(target);
        if (qualified == null || (project != null && !project.equals(qualified.projectId()))) {
            throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
        }
        var visible = new ArrayList<Link>(limit + 1);
        for (var entry : owners.entrySet()) {
            if (after != null && entry.getKey().compareTo(after.field()) < 0) continue;
            UUID cursor = after != null && entry.getKey() == after.field() ? after.id() : null;
            int remaining = limit + 1 - visible.size();
            var found = entry.getValue().readableSources(reader, target, cursor, remaining);
            if (found.size() > remaining
                    || found.stream().anyMatch(link -> link.field() != entry.getKey())) {
                throw new IllegalStateException("Invalid backlink owner projection");
            }
            visible.addAll(found);
            if (visible.size() > limit) break;
        }
        if (!qualified.equals(targets.read(reader, Set.of(target)).get(target)))
            throw new ApiException(ApiErrorCode.STATE_CONFLICT);
        if (visible.size() <= limit) return new Page(visible, null);
        var last = visible.get(limit - 1);
        return new Page(
                List.copyOf(visible.subList(0, limit)), new Position(last.field(), last.id()));
    }
}
