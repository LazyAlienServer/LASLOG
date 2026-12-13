package org.las.log.announcement;

import static org.las.log.work.WorkCommands.*;

import java.util.*;
import org.las.log.platform.visitor.*;
import org.las.log.platform.visitor.VisitorCapability.ScopeType;
import org.las.log.project.*;
import org.las.log.server.infrastructure.ServerMapper;
import org.las.log.time.TimeAuthority;

public final class AnnouncementVisitorResourceOwner implements VisitorResourceOwner {
    private final AnnouncementMapper announcements;
    private final ProjectMembershipMapper projects;
    private final ServerMapper servers;
    private final TimeAuthority time;

    public AnnouncementVisitorResourceOwner(
            AnnouncementMapper announcements,
            ProjectMembershipMapper projects,
            ServerMapper servers,
            TimeAuthority time) {
        this.announcements = announcements;
        this.projects = projects;
        this.servers = servers;
        this.time = time;
    }

    public ScopeType type() {
        return ScopeType.ANNOUNCEMENT;
    }

    public boolean supports(VisitorCapability capability) {
        return capability == VisitorCapability.ANNOUNCEMENT_READ;
    }

    public Scope assignmentScope(UUID id, VisitorCapability capability) {
        if (!supports(capability)) unavailable();
        var row = announcements.lock(id);
        if (row != null && row.projectId() != null) missing();
        return row == null ? null : scope(row);
    }

    public Resource resolve(UUID id, VisitorCapability capability) {
        var row = announcements.find(id);
        if (row == null) return null;
        Scope parent;
        if (capability == VisitorCapability.ANNOUNCEMENT_READ) {
            if (row.projectId() != null) missing();
            parent = scope(row);
        } else if (capability == VisitorCapability.PROJECT_CONTENT_READ
                && row.projectId() != null) {
            var p = projects.share(row.projectId());
            if (p == null) return null;
            boolean suspended =
                    p.suspensionImposed()
                            && (p.suspensionUntil() == null
                                    || time.instant().isBefore(p.suspensionUntil()));
            parent =
                    new Scope(
                            ScopeType.PROJECT,
                            p.projectId(),
                            Long.toString(p.managementVersion()),
                            !suspended && !projects.executing(p.projectId()));
            return new Resource(
                    id,
                    parent,
                    Long.toString(row.version()),
                    available(row) && parent.assignable(),
                    row.visitorAdmission() && p.visitorAdmission());
        } else if (capability == VisitorCapability.SERVER_CONTENT_READ && row.serverId() != null) {
            var s = servers.share(row.serverId());
            if (s == null) return null;
            parent =
                    new Scope(
                            ScopeType.SERVER,
                            s.id(),
                            Long.toString(s.revision()),
                            s.state().equals("ACTIVE") || s.state().equals("ARCHIVED"));
        } else {
            missing();
            return null;
        }
        return new Resource(
                id,
                parent,
                Long.toString(row.version()),
                available(row) && parent.assignable(),
                row.visitorAdmission());
    }

    public void assignmentsChanged(
            UUID principal,
            VisitorCapability capability,
            Scope scope,
            List<VisitorAssignment> effective) {
        if (!supports(capability) || scope.type() != type()) unavailable();
        var row = announcements.lock(scope.id());
        if (row == null) unavailable();
        required(announcements.pin(row.announcementId(), row.pinPosition(), time.instant()));
    }

    private Scope scope(AnnouncementMapper.Row row) {
        return new Scope(
                type(), row.announcementId(), Long.toString(row.version()), available(row));
    }

    private boolean available(AnnouncementMapper.Row row) {
        return !row.state().equals("DRAFT") && !row.state().equals("WITHDRAWN");
    }
}
