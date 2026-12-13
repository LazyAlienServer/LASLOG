package org.las.log.poll;

import static org.las.log.work.WorkCommands.*;

import java.util.*;
import org.las.log.api.*;
import org.las.log.authorization.infrastructure.AuthorizationFactsMapper.Facts;
import org.las.log.platform.visitor.*;
import org.las.log.project.*;
import org.las.log.server.*;
import org.las.log.server.infrastructure.*;
import org.las.log.time.TimeAuthority;

public final class PollAuthority {
    private final PollMapper polls;
    private final ProjectAuthority projects;
    private final ProjectMapper projectRows;
    private final ProjectMembershipMapper members;
    private final ServerAuthority servers;
    private final ServerMapper serverRows;
    private final WhitelistSupportMapper support;
    private final BanPolicy bans;
    private final TimeAuthority time;
    private final java.util.function.Supplier<VisitorAssignmentService> visitors;

    public PollAuthority(
            PollMapper polls,
            ProjectAuthority projects,
            ProjectMapper projectRows,
            ProjectMembershipMapper members,
            ServerAuthority servers,
            ServerMapper serverRows,
            WhitelistSupportMapper support,
            BanPolicy bans,
            TimeAuthority time,
            java.util.function.Supplier<VisitorAssignmentService> visitors) {
        this.polls = polls;
        this.projects = projects;
        this.projectRows = projectRows;
        this.members = members;
        this.servers = servers;
        this.serverRows = serverRows;
        this.support = support;
        this.bans = bans;
        this.time = time;
        this.visitors = visitors;
    }

    public void manage(
            Facts c, String kind, UUID id, ProjectAuthority.InterventionContext intervention) {
        if (!c.member()) missing();
        switch (kind) {
            case "PLATFORM" -> {
                if (id != null || !c.administrator() || intervention != null) missing();
            }
            case "SERVER" -> {
                if (id == null || intervention != null) missing();
                var row = serverRows.share(id);
                var proof = servers.inspect(c, id);
                if (row == null || !row.state().equals("ACTIVE") || !proof.candidate()) missing();
                if (proof.until() != null) time.before(proof.until());
            }
            case "PROJECT" ->
                    projects.requireCapability(c, id, "project.poll.manage", intervention);
            default -> invalid();
        }
    }

    public PollMapper.Row manage(
            Facts c, UUID id, ProjectAuthority.InterventionContext intervention) {
        var row = polls.find(id);
        if (row == null) missing();
        manage(c, row.scopeKind(), scopeId(row), intervention);
        row = polls.lock(id);
        if (row == null) missing();
        return row;
    }

    public boolean canManage(Facts caller, PollMapper.Row row) {
        try {
            manage(caller, row.scopeKind(), scopeId(row), null);
            return true;
        } catch (ApiException denied) {
            if (denied.code() == ApiErrorCode.RESOURCE_NOT_FOUND
                    || denied.code() == ApiErrorCode.ACCESS_DENIED) return false;
            throw denied;
        }
    }

    public PollMapper.Row read(Facts c, UUID id) {
        var row = polls.find(id);
        if (row == null) missing();
        if (row.state().equals("DRAFT")) {
            if (c.member() && c.administrator() && row.projectId() != null) {
                var access =
                        projectRows.access(row.projectId(), c.id(), true, true, time.instant());
                if (access == null || !access.readable() || members.executing(row.projectId()))
                    missing();
                return row;
            }
            manage(c, row.scopeKind(), scopeId(row), null);
            return row;
        }
        if (!audience(c, row)) missing();
        return row;
    }

    public boolean audience(Facts c, PollMapper.Row row) {
        if (c == null || !c.entered() || c.terminal() || c.suspended()) return false;
        if (row.projectId() != null) {
            var p =
                    projectRows.access(
                            row.projectId(),
                            c.id(),
                            c.member(),
                            c.member() && c.administrator(),
                            time.instant());
            if (p == null || !p.readable() || members.executing(row.projectId())) return false;
            if (c.member()
                    && (p.member()
                            || p.owner()
                            || c.administrator()
                            || p.project().visibility().equals("MEMBER_VISIBLE"))) return true;
            return row.visitorAdmission()
                    && p.project().visitorAdmission()
                    && visitor(c, row, "project.content.read");
        }
        if (row.serverId() != null) {
            var s = serverRows.share(row.serverId());
            if (s == null || !Set.of("ACTIVE", "ARCHIVED").contains(s.state())) return false;
        }
        return c.member()
                || row.visitorAdmission()
                        && (visitor(c, row, "poll.read")
                                || row.serverId() != null
                                        && visitor(c, row, "server.content.read"));
    }

    public void vote(Facts c, PollMapper.Row row) {
        if (!audience(c, row)) missing();
        boolean eligible;
        if (c.member())
            eligible =
                    switch (row.scopeKind()) {
                        case "PLATFORM" -> true;
                        case "PROJECT" -> {
                            var p =
                                    projectRows.access(
                                            row.projectId(),
                                            c.id(),
                                            true,
                                            c.administrator(),
                                            time.instant());
                            yield p != null
                                    && p.member()
                                    && !p.suspended()
                                    && p.project().lifecycle().equals("ACTIVE");
                        }
                        case "SERVER" -> {
                            bans.requireNotBanned(c.id(), row.serverId());
                            var sources = support.sources(c.id(), row.serverId(), time.instant());
                            for (var source : sources)
                                if (source.supportedUntil() != null)
                                    time.before(source.supportedUntil());
                            yield !sources.isEmpty();
                        }
                        default -> false;
                    };
        else eligible = row.visitorVoting() && visitor(c, row, "poll.vote");
        if (!eligible) throw new ApiException(ApiErrorCode.ACCESS_DENIED);
    }

    private boolean visitor(Facts c, PollMapper.Row row, String key) {
        var service = visitors.get();
        if (service == null) unavailable();
        var proof =
                service.authorityProof(c.id(), VisitorCapability.ScopeType.POLL, row.pollId(), key);
        if (!proof.candidate()) return false;
        if (proof.supportUntil() != null) time.before(proof.supportUntil());
        service.recheckAuthorityProof(
                c.id(), VisitorCapability.ScopeType.POLL, row.pollId(), key, proof);
        return true;
    }

    public static UUID scopeId(PollMapper.Row r) {
        return r.projectId() == null ? r.serverId() : r.projectId();
    }

    public String state(PollMapper.Row r) {
        return r.state().equals("OPEN")
                        && r.deadline() != null
                        && !time.instant().isBefore(r.deadline())
                ? "CLOSED"
                : r.state();
    }
}
