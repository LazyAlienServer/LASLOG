package org.las.log.server;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.api.ResourceReader;
import org.las.log.reference.ReferenceKey;
import org.las.log.reference.ReferenceMarkdown;
import org.las.log.reference.ReferenceProjection;
import org.las.log.reference.ReferenceResolver;
import org.las.log.server.infrastructure.ServerMapper;
import org.las.log.time.TimeAuthority;

/**
 * Same active-participation audience as the owning route, without per-server actions or details.
 */
public final class ServerReferenceOwner implements ReferenceResolver.Owner {
    private final ServerParticipationPolicy policy;
    private final ServerMapper servers;
    private final TimeAuthority time;

    public ServerReferenceOwner(
            ServerParticipationPolicy policy, ServerMapper servers, TimeAuthority time) {
        this.policy = policy;
        this.servers = servers;
        this.time = time;
    }

    @Override
    public ReferenceKey.Kind kind() {
        return ReferenceKey.Kind.SERVER;
    }

    @Override
    public List<ReferenceProjection> readTargets(ResourceReader reader, Set<UUID> ids) {
        if (ids.isEmpty() || !reader.entered() || reader.terminal() || reader.suspended())
            return List.of();
        List<ServerMapper.Row> rows;
        if (reader.member()) {
            var ordered = ids.stream().sorted().toList();
            rows = servers.shareActiveRows(ordered);
            if (!rows.equals(servers.shareActiveRows(ordered))) conflict();
        } else {
            if (!policy.qualificationOwnerAvailable()) return List.of();
            var grants = servers.referenceGrants(reader.id(), ids, time.instant());
            if (grants.isEmpty()) return List.of();
            var ordered = grants.stream().map(ServerMapper.ReferenceGrant::id).toList();
            rows = servers.shareActiveRows(ordered);
            if (!grants.equals(servers.referenceGrants(reader.id(), ids, time.instant()))
                    || !rows.equals(servers.shareActiveRows(ordered))) conflict();
            for (var grant : grants) if (grant.until() != null) time.before(grant.until());
        }
        return rows.stream()
                .map(
                        row ->
                                new ReferenceProjection(
                                        kind(),
                                        row.id(),
                                        null,
                                        row.name(),
                                        ReferenceMarkdown.stripForSummary(row.summary()),
                                        row.state(),
                                        null))
                .toList();
    }

    private static void conflict() {
        throw new ApiException(ApiErrorCode.STATE_CONFLICT);
    }
}
