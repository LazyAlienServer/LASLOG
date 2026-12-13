package org.las.log.poll;

import static org.las.log.work.WorkCommands.*;

import java.util.*;
import org.las.log.platform.visitor.*;
import org.las.log.platform.visitor.VisitorCapability.ScopeType;
import org.las.log.project.*;
import org.las.log.server.infrastructure.ServerMapper;
import org.las.log.time.TimeAuthority;

public final class PollVisitorResourceOwner implements VisitorResourceOwner {
    private final PollMapper polls;
    private final ProjectMembershipMapper projects;
    private final ServerMapper servers;
    private final TimeAuthority time;

    public PollVisitorResourceOwner(
            PollMapper polls,
            ProjectMembershipMapper projects,
            ServerMapper servers,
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
        var p = polls.lock(id);
        if (p == null) return null;
        if (c == VisitorCapability.POLL_READ && p.projectId() != null) missing();
        return own(p, c);
    }

    public Resource resolve(UUID id, VisitorCapability c) {
        var p = polls.find(id);
        if (p == null) return null;
        Scope scope;
        boolean admitted = p.visitorAdmission();
        if (c == VisitorCapability.PROJECT_CONTENT_READ && p.projectId() != null) {
            var root = projects.share(p.projectId());
            if (root == null) return null;
            boolean suspended =
                    root.suspensionImposed()
                            && (root.suspensionUntil() == null
                                    || time.instant().isBefore(root.suspensionUntil()));
            scope =
                    new Scope(
                            ScopeType.PROJECT,
                            root.projectId(),
                            Long.toString(root.managementVersion()),
                            !suspended && !projects.executing(root.projectId()));
            admitted &= root.visitorAdmission();
        } else if (c == VisitorCapability.SERVER_CONTENT_READ && p.serverId() != null) {
            var root = servers.share(p.serverId());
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
            scope = own(p, c);
        }
        return new Resource(
                id, scope, Long.toString(p.version()), !p.state().equals("DRAFT"), admitted);
    }

    public void assignmentsChanged(
            UUID principal, VisitorCapability c, Scope scope, List<VisitorAssignment> effective) {
        if (!supports(c) || scope.type() != type() || polls.lock(scope.id()) == null) unavailable();
    }

    private Scope own(PollMapper.Row p, VisitorCapability c) {
        boolean available = !p.state().equals("DRAFT");
        if (c == VisitorCapability.POLL_VOTE)
            available =
                    p.state().equals("OPEN")
                            && (p.deadline() == null || time.instant().isBefore(p.deadline()))
                            && p.visitorVoting();
        return new Scope(type(), p.pollId(), Long.toString(p.version()), available);
    }
}
