package org.las.log.poll;

import static org.las.log.api.ContentCommandChecks.*;

import java.time.Instant;
import java.util.*;
import java.util.function.BiPredicate;
import org.las.log.api.*;
import org.las.log.authorization.AuthorizationSubjects.Facts;
import org.las.log.platform.visitor.*;
import org.las.log.project.*;
import org.las.log.server.*;
import org.las.log.server.infrastructure.*;
import org.las.log.time.TimeAuthority;

public final class PollAuthority {
    private final PollMapper polls;
    private final ProjectAuthority projects;
    private final ProjectContentAccess content;
    private final ServerAuthority servers;
    private final ServerScopes serverRows;
    private final WhitelistSupport support;
    private final BanPolicy bans;
    private final TimeAuthority time;
    private final java.util.function.Supplier<VisitorAssignmentService> visitors;

    public PollAuthority(
            PollMapper polls,
            ProjectAuthority projects,
            ProjectContentAccess content,
            ServerAuthority servers,
            ServerScopes serverRows,
            WhitelistSupport support,
            BanPolicy bans,
            TimeAuthority time,
            java.util.function.Supplier<VisitorAssignmentService> visitors) {
        this.polls = polls;
        this.projects = projects;
        this.content = content;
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
                var row = serverRows.shareScope(id);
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
                if (content.audience(c, row.projectId()) != ProjectContentAccess.Audience.MEMBER)
                    missing();
                return row;
            }
            manage(c, row.scopeKind(), scopeId(row), null);
            return row;
        }
        if (!audience(c, row)) missing();
        return row;
    }

    public boolean audience(Facts c, PollMapper.Audience row) {
        return audience(c, row, (id, capability) -> visitor(c, id, capability));
    }

    private boolean audience(
            Facts c, PollMapper.Audience row, BiPredicate<UUID, VisitorCapability> visitor) {
        if (c == null || !c.entered() || c.terminal() || c.suspended()) return false;
        if (row.projectId() != null) {
            return switch (content.audience(c, row.projectId())) {
                case MEMBER -> true;
                case CHECK_VISITOR ->
                        row.visitorAdmission()
                                && visitor.test(
                                        row.pollId(), VisitorCapability.PROJECT_CONTENT_READ);
                case HIDDEN -> false;
            };
        }
        if (row.serverId() != null) {
            var s = serverRows.shareScope(row.serverId());
            if (s == null || !Set.of("ACTIVE", "ARCHIVED").contains(s.state())) return false;
        }
        return c.member()
                || row.visitorAdmission()
                        && (visitor.test(row.pollId(), VisitorCapability.POLL_READ)
                                || row.serverId() != null
                                        && visitor.test(
                                                row.pollId(),
                                                VisitorCapability.SERVER_CONTENT_READ));
    }

    public void vote(Facts c, PollMapper.Audience row) {
        if (!audience(c, row)) missing();
        requireVoteEligibilityAfterAudience(c, row);
    }

    /** Requires a successful audience check for this poll in the same protected transaction. */
    void requireVoteEligibilityAfterAudience(Facts c, PollMapper.Audience row) {
        requireVoteEligibilityAfterAudience(c, row, (id, capability) -> visitor(c, id, capability));
    }

    private void requireVoteEligibilityAfterAudience(
            Facts c, PollMapper.Audience row, BiPredicate<UUID, VisitorCapability> visitor) {
        boolean eligible;
        if (c.member())
            eligible =
                    switch (row.scopeKind()) {
                        case "PLATFORM" -> true;
                        case "PROJECT" -> content.activeParticipant(c, row.projectId());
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
        else
            eligible =
                    row.visitorVoting() && visitor.test(row.pollId(), VisitorCapability.POLL_VOTE);
        if (!eligible) throw new ApiException(ApiErrorCode.ACCESS_DENIED);
    }

    private boolean visitor(Facts c, UUID id, VisitorCapability capability) {
        var service = visitors.get();
        if (service == null) unavailable();
        var proof =
                service.authorityProof(
                        c.id(), VisitorCapability.ScopeType.POLL, id, capability.key());
        if (!proof.candidate()) return false;
        if (proof.supportUntil() != null) time.before(proof.supportUntil());
        service.recheckAuthorityProof(
                c.id(), VisitorCapability.ScopeType.POLL, id, capability.key(), proof);
        return true;
    }

    PendingVisitors pendingVisitors(Facts caller, List<PollMapper.PendingDecision> candidates) {
        return new PendingVisitors(caller, candidates);
    }

    final class PendingVisitors implements AutoCloseable {
        private final Facts caller;
        private final List<PollMapper.PendingDecision> candidates;
        private VisitorAssignmentService.PollRead read;

        private PendingVisitors(Facts caller, List<PollMapper.PendingDecision> candidates) {
            this.caller = caller;
            this.candidates = candidates;
        }

        boolean audience(PollMapper.PendingDecision row) {
            return PollAuthority.this.audience(caller, row, this::visitor);
        }

        void requireVoteEligibility(PollMapper.PendingDecision row) {
            requireVoteEligibilityAfterAudience(caller, row, this::visitor);
        }

        private boolean visitor(UUID id, VisitorCapability capability) {
            if (read == null) {
                var service = visitors.get();
                if (service == null) unavailable();
                read =
                        service.pollRead(
                                caller.id(),
                                candidates.stream()
                                        .map(
                                                row ->
                                                        new VisitorAssignmentService.PollScope(
                                                                row.pollId(),
                                                                row.projectId(),
                                                                row.serverId()))
                                        .toList());
            }
            var proof = read.prove(id, capability);
            if (!proof.candidate()) return false;
            if (proof.supportUntil() != null) time.before(proof.supportUntil());
            read.recheck(id, capability, proof);
            return true;
        }

        @Override
        public void close() {
            if (read != null) read.close();
        }
    }

    public static UUID scopeId(PollMapper.Row r) {
        return r.projectId() == null ? r.serverId() : r.projectId();
    }

    public String state(PollMapper.Row r) {
        return deadlineReached(r, time.instant()) ? "CLOSED" : r.state();
    }

    static boolean deadlineReached(PollMapper.Row row, Instant at) {
        return row.state().equals("OPEN") && row.deadline() != null && !at.isBefore(row.deadline());
    }

    PollMapper.Row effective(PollMapper.Row row) {
        return effective(row, time.instant());
    }

    // The same closed representation and validator apply before and after the worker runs.
    static PollMapper.Row effective(PollMapper.Row row, Instant at) {
        if (!deadlineReached(row, at)) return row;
        return new PollMapper.Row(
                row.pollId(),
                row.scopeKind(),
                row.serverId(),
                row.projectId(),
                row.title(),
                row.description(),
                "CLOSED",
                row.archived(),
                row.everOpened(),
                Math.incrementExact(row.version()),
                row.privacy(),
                row.selectionMode(),
                row.maxSelections(),
                row.abstention(),
                row.resultVisibility(),
                row.outcomeType(),
                row.quorum(),
                row.ratioNumerator(),
                row.ratioDenominator(),
                row.visitorAdmission(),
                row.visitorVoting(),
                row.deadline(),
                row.openedAt(),
                row.deadline(),
                null,
                null,
                null,
                row.createdAt(),
                row.deadline(),
                row.notifyEligible());
    }
}
