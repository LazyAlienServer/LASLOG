package org.las.log.work;

import static org.las.log.work.WorkCommands.*;

import java.util.*;
import org.las.log.authorization.infrastructure.AuthorizationFactsMapper;
import org.las.log.platform.visitor.*;
import org.las.log.platform.visitor.VisitorCapability.ScopeType;
import org.las.log.time.TimeAuthority;

public final class WorkVisitorResourceOwner implements VisitorResourceOwner {
    private final WorkMapper works;
    private final AuthorizationFactsMapper facts;
    private final org.las.log.project.ProjectMembershipMapper projects;
    private final TimeAuthority time;

    public WorkVisitorResourceOwner(
            WorkMapper works,
            AuthorizationFactsMapper facts,
            org.las.log.project.ProjectMembershipMapper projects,
            TimeAuthority time) {
        this.works = works;
        this.facts = facts;
        this.projects = projects;
        this.time = time;
    }

    public ScopeType type() {
        return ScopeType.WORK;
    }

    public boolean supports(VisitorCapability capability) {
        return capability == VisitorCapability.WORK_READ;
    }

    public Scope assignmentScope(UUID id, VisitorCapability capability) {
        if (!supports(capability)) unavailable();
        var row = works.lock(id);
        if (row == null) return null;
        if (!row.ownerType().equals("PERSONAL")) missing();
        return scope(row);
    }

    public Resource resolve(UUID id, VisitorCapability capability) {
        var row = works.find(id);
        if (row == null) return null;
        Scope parent = null;
        if (row.ownerType().equals("PROJECT")) {
            if (capability != VisitorCapability.PROJECT_CONTENT_READ) missing();
            var project = projects.share(row.projectId());
            if (project == null) return null;
            boolean suspended =
                    project.suspensionImposed()
                            && (project.suspensionUntil() == null
                                    || time.instant().isBefore(project.suspensionUntil()));
            parent =
                    new Scope(
                            ScopeType.PROJECT,
                            project.projectId(),
                            Long.toString(project.managementVersion()),
                            !projects.executing(project.projectId()) && !suspended);
        } else if (capability != VisitorCapability.WORK_READ) missing();
        if (works.lockReadWorks(List.of(id)).size() != 1) return null;
        row = works.find(id);
        if (row == null) return null;
        if (parent != null) {
            var project = projects.share(row.projectId());
            return new Resource(
                    id,
                    parent,
                    Long.toString(row.version()),
                    row.state().equals("PUBLISHED") && parent.assignable() && !deleting(row),
                    project.visitorAdmission());
        }
        var scope = scope(row);
        return new Resource(
                id,
                scope,
                Long.toString(row.version()),
                scope.assignable() && row.state().equals("PUBLISHED"),
                row.visitorAdmission());
    }

    public void assignmentsChanged(
            UUID principal,
            VisitorCapability capability,
            Scope scope,
            List<VisitorAssignment> effective) {
        if (!supports(capability) || scope.type() != type()) unavailable();
        var row = works.lock(scope.id());
        if (row == null || !row.ownerType().equals("PERSONAL")) unavailable();
        required(works.advance(row.workId(), false, time.instant()));
    }

    private Scope scope(WorkMapper.Row row) {
        return new Scope(
                type(),
                row.workId(),
                Long.toString(row.version()),
                works.ownerEligible(row.ownerPrincipalId())
                        && row.state().equals("PUBLISHED")
                        && !deleting(row));
    }

    private boolean deleting(WorkMapper.Row row) {
        var scope =
                works.access(
                        row.workId(),
                        row.ownerPrincipalId() == null
                                ? row.createdByPrincipalId()
                                : row.ownerPrincipalId(),
                        true,
                        false,
                        time.instant());
        return scope == null || scope.frozen();
    }
}
