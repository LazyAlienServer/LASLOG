package org.las.log.project;

import java.util.*;
import org.las.log.api.*;
import org.las.log.platform.visitor.*;
import org.las.log.platform.visitor.VisitorCapability.ScopeType;
import org.las.log.time.TimeAuthority;

/** Project side of visitor grants. An assignment never opens owner-controlled content admission. */
public final class ProjectVisitorResourceOwner implements VisitorResourceOwner {
    private final ProjectMembershipMapper mapper;
    private final TimeAuthority time;

    public ProjectVisitorResourceOwner(ProjectMembershipMapper mapper, TimeAuthority time) {
        this.mapper = mapper;
        this.time = time;
    }

    /** Read a content parent under a shared lock, not the exclusive assignment lock. */
    public Resource shareParent(UUID id) {
        transaction();
        var row = mapper.contentParent(id);
        if (row == null) return null;
        boolean usable =
                !row.deleting() && !suspended(row.suspensionImposed(), row.suspensionUntil());
        var scope =
                new Scope(
                        type(), id, Long.toString(row.managementVersion()), usable && row.active());
        return new Resource(id, scope, scope.revision(), usable, row.visitorAdmission());
    }

    @Override
    public ScopeType type() {
        return ScopeType.PROJECT;
    }

    @Override
    public boolean supports(VisitorCapability capability) {
        return capability == VisitorCapability.PROJECT_CONTENT_READ;
    }

    @Override
    public Scope assignmentScope(UUID id, VisitorCapability capability) {
        transaction();
        if (!supports(capability)) unavailable();
        if (mapper.lock(id) == null) return null;
        return shareParent(id).scope();
    }

    @Override
    public Resource resolve(UUID id, VisitorCapability capability) {
        transaction();
        if (!supports(capability)) unavailable();
        return shareParent(id);
    }

    @Override
    public void assignmentsChanged(
            UUID principal,
            VisitorCapability capability,
            Scope scope,
            List<VisitorAssignment> effective) {
        transaction();
        if (!supports(capability) || scope.type() != type() || mapper.lock(scope.id()) == null)
            unavailable();
        if (mapper.advance(scope.id(), time.instant()) != 1) unavailable();
    }

    private boolean suspended(boolean imposed, java.time.Instant until) {
        return imposed && (until == null || time.instant().isBefore(until));
    }

    private static void transaction() {
        if (!org.springframework.transaction.support.TransactionSynchronizationManager
                .isActualTransactionActive()) unavailable();
    }

    private static void unavailable() {
        throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }
}
