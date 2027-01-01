package org.las.log.poll;

import static org.las.log.api.ContentCommandChecks.*;

import java.util.*;
import org.las.log.platform.visitor.*;
import org.las.log.platform.visitor.VisitorCapability.ScopeType;
import org.las.log.project.*;
import org.las.log.server.ServerScopes;
import org.las.log.time.TimeAuthority;

public final class PollVisitorResourceOwner implements VisitorResourceOwner {
    private final PollMapper polls;
    private final ProjectVisitorResourceOwner projects;
    private final ServerScopes servers;
    private final TimeAuthority time;

    public PollVisitorResourceOwner(
            PollMapper polls,
            ProjectVisitorResourceOwner projects,
            ServerScopes servers,
            TimeAuthority time) {
        this.polls = polls;
        this.projects = projects;
        this.servers = servers;
        this.time = time;
    }

    public ScopeType type() {
        return ScopeType.POLL;
    }

    public boolean supports(VisitorCapability c) {
        return c == VisitorCapability.POLL_READ || c == VisitorCapability.POLL_VOTE;
    }

    public Scope assignmentScope(UUID id, VisitorCapability c) {
        if (!supports(c)) unavailable();
        var initial = polls.find(id);
        if (initial == null) return null;
        Resource parent = null;
        if (initial.projectId() != null) {
            if (c == VisitorCapability.POLL_READ) missing();
            parent = projects.shareParent(initial.projectId());
        }
        var p = polls.lock(id);
        if (p == null) return null;
        return own(p, c, parent);
    }

    public Resource resolve(UUID id, VisitorCapability c) {
        var p = polls.visitorScope(id);
        if (p == null) return null;
        Scope scope;
        boolean admitted = p.visitorAdmission();
        boolean usable = !p.state().equals("DRAFT");
        if (c == VisitorCapability.PROJECT_CONTENT_READ && p.projectId() != null) {
            var root = projects.shareParent(p.projectId());
            if (root == null) return null;
            scope = root.scope();
            admitted &= root.visitorAdmitted();
            usable &= root.usable();
        } else if (c == VisitorCapability.SERVER_CONTENT_READ && p.serverId() != null) {
            var root = servers.shareScope(p.serverId());
            if (root == null) return null;
            scope =
                    new Scope(
                            ScopeType.SERVER,
                            root.id(),
                            Long.toString(root.revision()),
                            Set.of("ACTIVE", "ARCHIVED").contains(root.state()));
        } else {
            if (!supports(c) || c == VisitorCapability.POLL_READ && p.projectId() != null)
                missing();
            var parent = p.projectId() == null ? null : projects.shareParent(p.projectId());
            scope = own(p, c, parent);
            if (c == VisitorCapability.POLL_VOTE) usable = scope.assignable();
        }
        return new Resource(id, scope, Long.toString(p.version()), usable, admitted);
    }

    public void assignmentsChanged(
            UUID principal, VisitorCapability c, Scope scope, List<VisitorAssignment> effective) {
        if (!supports(c) || scope.type() != type() || polls.lock(scope.id()) == null) unavailable();
    }

    private Scope own(PollMapper.VisitorEligibility p, VisitorCapability c, Resource parent) {
        boolean available = !p.state().equals("DRAFT") && !p.archived();
        if (c == VisitorCapability.POLL_VOTE)
            available =
                    (p.projectId() == null || parent != null && parent.scope().assignable())
                            && p.state().equals("OPEN")
                            && (p.deadline() == null || time.instant().isBefore(p.deadline()))
                            && p.visitorVoting();
        return new Scope(type(), p.pollId(), Long.toString(p.version()), available);
    }
}
