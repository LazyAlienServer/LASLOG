package org.las.log.platform.visitor;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.las.log.platform.visitor.VisitorCapability.ScopeType;

/**
 * Actual domain storage controls scopes/admission/lifecycle and reduction effects in the caller's
 * DB transaction.
 */
public interface VisitorResourceOwner {
    record Scope(ScopeType type, UUID id, String revision, boolean assignable) {}

    record Resource(
            UUID id, Scope scope, String revision, boolean usable, boolean visitorAdmitted) {}

    ScopeType type();

    default boolean supports(VisitorCapability capability) {
        return capability.scopeType() == type();
    }

    Scope assignmentScope(UUID scopeId, VisitorCapability capability);

    Resource resolve(UUID resourceId, VisitorCapability capability);

    /** A bounded owner read, under the same caller transaction and locks as resolve. */
    default Map<UUID, Resource> resolveBatch(List<UUID> ids, VisitorCapability capability) {
        var result = new LinkedHashMap<UUID, Resource>();
        for (UUID id : ids) {
            var resource = resolve(id, capability);
            if (resource != null) result.put(id, resource);
        }
        return result;
    }

    void assignmentsChanged(
            UUID principal,
            VisitorCapability capability,
            Scope scope,
            List<VisitorAssignment> effective);
}
