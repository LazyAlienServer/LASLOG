package org.las.log.reference;

import java.util.Collection;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.api.ResourceReader;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * The renderer is not an authority. Owners return only eligible target rows, never denial details.
 */
public final class ReferenceResolver {
    public interface Owner {
        ReferenceKey.Kind kind();

        /** Derive scope for each id and apply the owner's current exact detail-read policy. */
        List<ReferenceProjection> readTargets(ResourceReader reader, Set<UUID> ids);
    }

    private final Map<ReferenceKey.Kind, Owner> owners = new EnumMap<>(ReferenceKey.Kind.class);

    public ReferenceResolver(List<Owner> adapters) {
        for (var adapter : adapters) {
            if (owners.putIfAbsent(adapter.kind(), adapter) != null) {
                throw new IllegalArgumentException("Duplicate reference owner " + adapter.kind());
            }
        }
    }

    public Map<ReferenceKey, ReferenceProjection> read(
            ResourceReader reader, Collection<ReferenceKey> keys) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        }
        Map<ReferenceKey.Kind, Set<UUID>> groups = new EnumMap<>(ReferenceKey.Kind.class);
        for (var key : keys)
            groups.computeIfAbsent(key.kind(), ignored -> new LinkedHashSet<>()).add(key.id());
        var eligible = new LinkedHashMap<ReferenceKey, ReferenceProjection>();
        for (var group : groups.entrySet()) {
            var owner = owners.get(group.getKey());
            if (owner == null) continue;
            for (var row : owner.readTargets(reader, group.getValue())) {
                if (row.kind() != group.getKey()
                        || !group.getValue().contains(row.id())
                        || eligible.putIfAbsent(row.key(), row) != null) {
                    throw new IllegalStateException("Invalid reference owner projection");
                }
            }
        }
        return eligible;
    }
}
