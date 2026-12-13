package org.las.log.announcement;

import static org.las.log.work.WorkCommands.*;

import java.util.*;
import org.las.log.api.*;
import org.las.log.authorization.infrastructure.AuthorizationFactsMapper.Facts;
import org.las.log.platform.visitor.*;
import org.las.log.project.*;
import org.las.log.server.*;
import org.las.log.server.infrastructure.ServerMapper;
import org.las.log.time.TimeAuthority;
import org.las.log.work.WorkAuthority;

/** Current scope authority. Authorship and old receipts never confer authority. */
public final class AnnouncementAuthority {
    private final AnnouncementMapper mapper;
    private final ProjectAuthority projects;
    private final ProjectMapper projectRows;
    private final ProjectMembershipMapper projectMembers;
    private final ServerAuthority servers;
    private final ServerMapper serverRows;
    private final TimeAuthority time;
    private final java.util.function.Supplier<VisitorAssignmentService> visitors;

    public AnnouncementAuthority(
            AnnouncementMapper mapper,
            ProjectAuthority projects,
            ProjectMapper projectRows,
            ProjectMembershipMapper projectMembers,
            ServerAuthority servers,
            ServerMapper serverRows,
            TimeAuthority time,
            java.util.function.Supplier<VisitorAssignmentService> visitors) {
        this.mapper = mapper;
        this.projects = projects;
        this.projectRows = projectRows;
        this.projectMembers = projectMembers;
        this.servers = servers;
        this.serverRows = serverRows;
        this.time = time;
        this.visitors = visitors;
    }

    public void manageScope(
            Facts caller,
            String kind,
            UUID id,
            boolean mutation,
            ProjectAuthority.InterventionContext intervention) {
        if (!caller.member()) missing();
        switch (kind) {
            case "PLATFORM" -> {
                if (id != null || !caller.administrator() || intervention != null) missing();
            }
            case "SERVER" -> {
                if (id == null || intervention != null) missing();
                var row = serverRows.share(id);
                var proof = servers.inspect(caller, id);
                if (row == null || !proof.candidate()) missing();
                if (mutation && !row.state().equals("ACTIVE"))
                    throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                if (proof.until() != null) time.before(proof.until());
                servers.recheck(
                        caller,
                        new org.las.log.authorization.AuthorizationRequest(
                                "server.session.read", "SERVER", id),
                        proof);
            }
            case "PROJECT" -> {
                if (id == null) invalid();
                if (mutation)
                    projects.requireCapability(
                            caller, id, "project.announcement.manage", intervention);
                else {
                    var row =
                            projectRows.access(
                                    id,
                                    caller.id(),
                                    caller.member(),
                                    caller.administrator(),
                                    time.instant());
                    if (row == null || !row.readable()) missing();
                    if (!row.owner()
                            && !(row.administrator()
                                    && projectMembers.delegated(
                                            id, "project.announcement.manage"))) {
                        if (intervention == null) missing();
                        WorkAuthority.intervention(caller, intervention);
                    }
                    if (row.authorityUntil() != null) time.before(row.authorityUntil());
                }
            }
            default -> invalid();
        }
    }

    public AnnouncementMapper.Row manage(
            Facts caller,
            UUID id,
            boolean mutation,
            ProjectAuthority.InterventionContext intervention) {
        var row = mapper.find(id);
        if (row == null) missing();
        mapper.scopeLock(row.scopeKind(), scopeId(row));
        manageScope(caller, row.scopeKind(), scopeId(row), mutation, intervention);
        row = mapper.lock(id);
        if (row == null) missing();
        if (mutation && row.state().equals("WITHDRAWN"))
            throw new ApiException(ApiErrorCode.STATE_CONFLICT);
        return row;
    }

    public boolean canManage(Facts caller, AnnouncementMapper.Row row) {
        try {
            manageScope(caller, row.scopeKind(), scopeId(row), false, null);
            return true;
        } catch (ApiException denied) {
            if (denied.code() == ApiErrorCode.RESOURCE_NOT_FOUND
                    || denied.code() == ApiErrorCode.ACCESS_DENIED) return false;
            throw denied;
        }
    }

    public AnnouncementMapper.Row read(Facts caller, UUID id) {
        var row = mapper.find(id);
        if (row == null) missing();
        if (row.state().equals("DRAFT")) {
            if (!canManage(caller, row)) missing();
            return row;
        }
        if (!audience(caller, row)) missing();
        return row;
    }

    public boolean audience(Facts caller, AnnouncementMapper.Row row) {
        if (caller == null || !caller.entered() || caller.terminal() || caller.suspended())
            return false;
        if (row.scopeKind().equals("SERVER")) {
            var parent = serverRows.share(row.serverId());
            if (parent == null || !Set.of("ACTIVE", "ARCHIVED").contains(parent.state()))
                return false;
        }
        if (row.scopeKind().equals("PROJECT")) {
            var parent =
                    projectRows.access(
                            row.projectId(),
                            caller.id(),
                            caller.member(),
                            caller.member() && caller.administrator(),
                            time.instant());
            if (parent == null || !parent.readable() || projectMembers.executing(row.projectId()))
                return false;
            if (caller.member()
                    && (caller.administrator()
                            || parent.owner()
                            || parent.member()
                            || parent.project().visibility().equals("MEMBER_VISIBLE"))) return true;
            if (!row.visitorAdmission() || !parent.project().visitorAdmission()) return false;
            return visitor(caller, row, "project.content.read");
        }
        if (caller.member()) return true;
        if (!row.visitorAdmission()) return false;
        return visitor(caller, row, "announcement.read")
                || (row.scopeKind().equals("SERVER")
                        && visitor(caller, row, "server.content.read"));
    }

    private boolean visitor(Facts caller, AnnouncementMapper.Row row, String key) {
        var service = visitors.get();
        if (service == null) unavailable();
        var proof =
                service.authorityProof(
                        caller.id(),
                        VisitorCapability.ScopeType.ANNOUNCEMENT,
                        row.announcementId(),
                        key);
        if (!proof.candidate()) return false;
        if (proof.supportUntil() != null) time.before(proof.supportUntil());
        service.recheckAuthorityProof(
                caller.id(),
                VisitorCapability.ScopeType.ANNOUNCEMENT,
                row.announcementId(),
                key,
                proof);
        return true;
    }

    public String effectiveState(AnnouncementMapper.Row row) {
        return row.state().equals("PUBLISHED")
                        && row.expiresAt() != null
                        && !time.instant().isBefore(row.expiresAt())
                ? "ARCHIVED"
                : row.state();
    }

    public static UUID scopeId(AnnouncementMapper.Row row) {
        return row.scopeKind().equals("PROJECT") ? row.projectId() : row.serverId();
    }
}
