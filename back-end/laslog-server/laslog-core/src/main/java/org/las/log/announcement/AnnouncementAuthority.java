package org.las.log.announcement;

import static org.las.log.api.ContentCommandChecks.*;

import java.time.Instant;
import java.util.*;
import org.las.log.api.*;
import org.las.log.authorization.AuthorizationSubjects.Facts;
import org.las.log.platform.visitor.*;
import org.las.log.project.*;
import org.las.log.server.*;
import org.las.log.server.ServerScopes;
import org.las.log.time.TimeAuthority;

/** Current scope authority. Authorship and old receipts never confer authority. */
public final class AnnouncementAuthority {
    private final AnnouncementMapper mapper;
    private final ProjectAuthority projects;
    private final ProjectContentAccess content;
    private final ServerAuthority servers;
    private final ServerScopes serverRows;
    private final TimeAuthority time;
    private final java.util.function.Supplier<VisitorAssignmentService> visitors;

    public AnnouncementAuthority(
            AnnouncementMapper mapper,
            ProjectAuthority projects,
            ProjectContentAccess content,
            ServerAuthority servers,
            ServerScopes serverRows,
            TimeAuthority time,
            java.util.function.Supplier<VisitorAssignmentService> visitors) {
        this.mapper = mapper;
        this.projects = projects;
        this.content = content;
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
                var row = serverRows.shareScope(id);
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
                    var management = content.announcementManagement(caller, id);
                    if (management == null) missing();
                    if (!management.direct()) {
                        if (intervention == null) missing();
                        ProjectAuthority.requireIntervention(caller, intervention);
                    }
                    if (management.until() != null) time.before(management.until());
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

    public boolean audience(Facts caller, AnnouncementMapper.Audience row) {
        if (caller == null || !caller.entered() || caller.terminal() || caller.suspended())
            return false;
        if (row.scopeKind().equals("SERVER")) {
            var parent = serverRows.shareScope(row.serverId());
            if (parent == null || !Set.of("ACTIVE", "ARCHIVED").contains(parent.state()))
                return false;
        }
        if (row.scopeKind().equals("PROJECT")) {
            return switch (content.audience(caller, row.projectId())) {
                case MEMBER -> true;
                case CHECK_VISITOR ->
                        row.visitorAdmission() && visitor(caller, row, "project.content.read");
                case HIDDEN -> false;
            };
        }
        if (caller.member()) return true;
        if (!row.visitorAdmission()) return false;
        return visitor(caller, row, "announcement.read")
                || (row.scopeKind().equals("SERVER")
                        && visitor(caller, row, "server.content.read"));
    }

    private boolean visitor(Facts caller, AnnouncementMapper.Audience row, String key) {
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
        return row.state().equals("PUBLISHED") && !unexpired(row.expiresAt())
                ? "ARCHIVED"
                : row.state();
    }

    boolean unexpired(Instant expiresAt) {
        return expiresAt == null || time.instant().isBefore(expiresAt);
    }

    public static UUID scopeId(AnnouncementMapper.Row row) {
        return row.scopeKind().equals("PROJECT") ? row.projectId() : row.serverId();
    }
}
