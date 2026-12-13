package org.las.log.platform.visitor;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.platform.visitor.VisitorCapability.ScopeType;
import org.las.log.platform.visitor.infrastructure.VisitorMapper;

public final class VisitorResourceRegistry {
    private final VisitorMapper mapper;
    private final Map<ScopeType, VisitorResourceOwner> owners;

    public VisitorResourceRegistry(VisitorMapper mapper, List<VisitorResourceOwner> supplied) {
        this.mapper = mapper;
        var accepted = new java.util.EnumMap<ScopeType, VisitorResourceOwner>(ScopeType.class);
        for (var owner : supplied)
            if (owner == null
                    || owner.type() == null
                    || accepted.putIfAbsent(owner.type(), owner) != null) unavailable();
        owners = Map.copyOf(accepted);
        validate();
    }

    public boolean available(ScopeType type) {
        validate();
        return owners.containsKey(type);
    }

    public boolean available(VisitorCapability capability) {
        validate();
        var owner = owners.get(capability.scopeType());
        return owner != null && owner.supports(capability);
    }

    private VisitorResourceOwner capabilityOwner(VisitorCapability capability) {
        var owner = owner(capability.scopeType());
        if (!owner.supports(capability)) unavailable();
        return owner;
    }

    public VisitorResourceOwner owner(ScopeType type) {
        validate();
        var owner = owners.get(type);
        if (owner == null) throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        return owner;
    }

    public VisitorResourceOwner.Scope scope(VisitorCapability capability, UUID id) {
        var scope = capabilityOwner(capability).assignmentScope(id, capability);
        validScope(scope, capability);
        if (!scope.id().equals(id)) unavailable();
        return scope;
    }

    public VisitorResourceOwner.Resource resource(
            ScopeType resourceType, UUID id, VisitorCapability capability) {
        capabilityOwner(capability);
        var resource = owner(resourceType).resolve(id, capability);
        if (resource == null) throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
        if (!id.equals(resource.id())) unavailable();
        validScope(resource.scope(), capability);
        version(resource.revision());
        if (capability != VisitorCapability.SERVER_CONTENT_READ
                && capability != VisitorCapability.PROJECT_CONTENT_READ
                && (resourceType != capability.scopeType() || !id.equals(resource.scope().id())))
            unavailable();
        return resource;
    }

    public VisitorResourceOwner.Scope changed(
            UUID principal,
            VisitorCapability capability,
            VisitorResourceOwner.Scope scope,
            List<VisitorAssignment> effective) {
        if (!org.springframework.transaction.support.TransactionSynchronizationManager
                .isActualTransactionActive()) unavailable();
        validScope(scope, capability);
        capabilityOwner(capability).assignmentsChanged(principal, capability, scope, effective);
        var current = scope(capability, scope.id());
        if (current.type() != scope.type() || !current.id().equals(scope.id())) unavailable();
        return current;
    }

    private static void validScope(VisitorResourceOwner.Scope scope, VisitorCapability capability) {
        if (scope == null) throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
        if (scope.type() != capability.scopeType() || scope.id() == null) unavailable();
        version(scope.revision());
    }

    private void validate() {
        Set<String> registered = Set.copyOf(mapper.domains());
        if (!registered.equals(
                owners.keySet().stream()
                        .map(Enum::name)
                        .collect(java.util.stream.Collectors.toSet()))) unavailable();
    }

    private static void version(String value) {
        if (value == null || !value.matches("0|[1-9][0-9]{0,18}")) unavailable();
        try {
            Long.parseLong(value);
        } catch (NumberFormatException invalid) {
            unavailable();
        }
    }

    private static void unavailable() {
        throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }
}
