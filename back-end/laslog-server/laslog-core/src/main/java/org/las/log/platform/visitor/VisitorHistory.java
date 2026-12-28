package org.las.log.platform.visitor;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.api.pagination.ProtectedCursor;
import org.las.log.platform.AdminHistoryPage;
import org.las.log.platform.entry.EntryActor;
import org.las.log.platform.visitor.infrastructure.VisitorHistoryMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

@Service
@ConditionalOnProperty(prefix = "laslog.onboarding", name = "enabled", havingValue = "true")
public final class VisitorHistory {
    private static final Set<String> STATES = Set.of("ACTIVE", "EXPIRED", "REVOKED");
    private static final Set<String> TERMS = Set.of("FINITE", "PERMANENT");
    private static final Set<String> SCOPES =
            Set.of("SERVER", "PROJECT", "WORK", "ANNOUNCEMENT", "POLL");

    public record Filter(
            UUID principalId,
            String capability,
            String scopeType,
            UUID scopeId,
            String state,
            String term,
            Instant expiresBefore) {}

    public record Assignment(
            UUID assignmentId,
            UUID principalId,
            String handle,
            String capability,
            String scopeType,
            UUID scopeId,
            String state,
            Instant expiresAt,
            Instant createdAt,
            Instant endedAt,
            UUID invitationId,
            int otherActiveSources)
            implements AdminHistoryPage.Positioned {
        @Override
        public Instant positionTime() {
            return createdAt;
        }

        @Override
        public UUID positionId() {
            return assignmentId;
        }
    }

    private final VisitorAssignmentService service;
    private final VisitorHistoryMapper mapper;
    private final ProtectedCursor cursors;

    public VisitorHistory(
            VisitorAssignmentService service,
            VisitorHistoryMapper mapper,
            ProtectedCursor cursors) {
        this.service = service;
        this.mapper = mapper;
        this.cursors = cursors;
    }

    public AdminHistoryPage<Assignment> list(
            EntryActor actor, Filter filter, Integer limit, String cursor) {
        return service.readAssignmentHistory(
                actor,
                (caller, now) -> {
                    if ((filter.state() != null && !STATES.contains(filter.state()))
                            || (filter.term() != null && !TERMS.contains(filter.term()))
                            || (filter.scopeType() != null && !SCOPES.contains(filter.scopeType()))
                            || (filter.scopeId() != null && filter.scopeType() == null)
                            || (filter.capability() != null
                                    && !knownCapability(filter.capability(), filter.scopeType()))
                            || ("PERMANENT".equals(filter.term())
                                    && filter.expiresBefore() != null))
                        throw new ApiException(ApiErrorCode.INVALID_REQUEST);
                    return AdminHistoryPage.read(
                            cursors,
                            actor,
                            caller,
                            "VISITOR_ASSIGNMENT_HISTORY",
                            filter.toString(),
                            limit,
                            cursor,
                            (position, size) ->
                                    mapper.list(actor.issuer(), now, filter, position, size));
                });
    }

    private static boolean knownCapability(String key, String scope) {
        for (var capability : VisitorCapability.values()) {
            if (capability.key().equals(key))
                return scope == null || capability.scopeType().name().equals(scope);
        }
        return false;
    }
}
