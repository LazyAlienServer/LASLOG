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
        var row = mapper.lock(id);
        return row == null ? null : scope(row);
    }

    @Override
    public Resource resolve(UUID id, VisitorCapability capability) {
        transaction();
        if (!supports(capability)) unavailable();
        var row = mapper.lock(id);
        if (row == null) return null;
        var scope = scope(row);
        return new Resource(
                id, scope, scope.revision(), scope.assignable(), row.visitorAdmission());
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

    private Scope scope(ProjectMapper.Row row) {
        return new Scope(
                type(),
                row.projectId(),
                Long.toString(row.managementVersion()),
                !mapper.executing(row.projectId()) && !suspended(row));
    }

    private boolean suspended(ProjectMapper.Row row) {
        return row.suspensionImposed()
                && (row.suspensionUntil() == null
                        || time.instant().isBefore(row.suspensionUntil()));
    }

    private static void transaction() {
        if (!org.springframework.transaction.support.TransactionSynchronizationManager
                .isActualTransactionActive()) unavailable();
    }

    private static void unavailable() {
        throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }
}
