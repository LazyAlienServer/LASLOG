package org.las.log.overview;

import java.time.Instant;
import java.util.*;
import org.las.log.announcement.AnnouncementService;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.api.PageParameters;
import org.las.log.api.pagination.ProtectedCursor;
import org.las.log.api.pagination.VisibleWindow;
import org.las.log.platform.action.ActionItem;
import org.las.log.platform.entry.EntryActor;
import org.las.log.platform.entry.PlatformEntryService;
import org.las.log.poll.PollService;
import org.las.log.project.ProjectMembershipService;
import org.las.log.project.ProjectOwnerService;
import org.las.log.time.TimeAuthority;
import org.las.log.work.WorkAttributionQueries;

/** No task table or local HTTP fan-out. Each source owns its current eligibility decision. */
public final class PersonalActions {
    public enum Kind {
        PROJECT_INVITATION,
        OWNER_PROPOSAL,
        WORK_CREDIT,
        BUNDLE_CONSENT,
        ANNOUNCEMENT_ACK,
        POLL_VOTE
    }

    public record Group(
            Kind kind, HomeOverview.Status status, List<ActionItem> items, String nextCursor) {}

    public record View(UUID principalId, List<Group> groups) {}

    private final PlatformEntryService entry;
    private final ProjectMembershipService members;
    private final ProjectOwnerService owners;
    private final WorkAttributionQueries credits;
    private final AnnouncementService announcements;
    private final PollService polls;
    private final ProtectedCursor cursors;
    private final TimeAuthority time;

    PersonalActions(
            PlatformEntryService entry,
            ProjectMembershipService members,
            ProjectOwnerService owners,
            WorkAttributionQueries credits,
            AnnouncementService announcements,
            PollService polls,
            ProtectedCursor cursors,
            TimeAuthority time) {
        this.entry = entry;
        this.members = members;
        this.owners = owners;
        this.credits = credits;
        this.announcements = announcements;
        this.polls = polls;
        this.cursors = cursors;
        this.time = time;
    }

    public View read(EntryActor actor, String requestId, Kind selected, PageParameters params) {
        if (params.cursor() != null && selected == null)
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        var before = entry.entry(actor, requestId);
        if (before.principalId() == null) throw new ApiException(ApiErrorCode.ONBOARDING_REQUIRED);
        boolean ready = before.initialization().state().equals("READY");
        var kinds = selected == null ? EnumSet.allOf(Kind.class) : EnumSet.of(selected);
        var groups = new ArrayList<Group>(kinds.size());
        Instant earliest = null;
        for (var kind : kinds) {
            var binding =
                    new ProtectedCursor.Context(
                            "PERSONAL_ACTIONS",
                            before.principalId(),
                            actor.login().loginId(),
                            actor.login().processGeneration(),
                            "SELF",
                            kind.name(),
                            "ID_ASC",
                            params.limit());
            var page =
                    params.cursor() == null
                            ? cursors.first(binding)
                            : cursors.read(binding, params.cursor());
            if (!ready
                    && (kind == Kind.OWNER_PROPOSAL
                            || kind == Kind.ANNOUNCEMENT_ACK
                            || kind == Kind.POLL_VOTE)) {
                groups.add(new Group(kind, HomeOverview.Status.RESTRICTED, List.of(), null));
                continue;
            }
            try {
                var window = query(kind, actor, page.lastId(), params.limit(), requestId);
                for (var item : window.rows()) {
                    var until = item.expiresAt();
                    if (until != null && (earliest == null || until.isBefore(earliest)))
                        earliest = until;
                }
                groups.add(
                        new Group(
                                kind,
                                window.rows().isEmpty() && window.resumeAfter() == null
                                        ? HomeOverview.Status.EMPTY
                                        : HomeOverview.Status.DATA,
                                window.rows(),
                                window.next(cursors, binding, page)));
            } catch (ApiException failure) {
                var status =
                        switch (failure.code()) {
                            case ACCESS_DENIED, RESOURCE_NOT_FOUND ->
                                    HomeOverview.Status.RESTRICTED;
                            case STATE_CONFLICT, PROFILE_LOOKUP_UNAVAILABLE ->
                                    HomeOverview.Status.UNAVAILABLE;
                            default -> throw failure;
                        };
                groups.add(new Group(kind, status, List.of(), null));
            }
        }
        if (!before.equals(entry.entry(actor, requestId))
                || earliest != null && !time.instant().isBefore(earliest))
            throw new ApiException(ApiErrorCode.STATE_CONFLICT);
        return new View(before.principalId(), groups);
    }

    private VisibleWindow<ActionItem> query(
            Kind kind, EntryActor actor, UUID after, int limit, String request) {
        return switch (kind) {
            case PROJECT_INVITATION -> members.pendingActions(actor, after, limit);
            case OWNER_PROPOSAL -> owners.pendingActions(actor, after, limit);
            case WORK_CREDIT -> credits.pendingActions(actor, after, limit);
            case BUNDLE_CONSENT -> entry.pendingActions(actor, after, limit, request);
            case ANNOUNCEMENT_ACK -> announcements.pendingActions(actor, after, limit);
            case POLL_VOTE -> polls.pendingActions(actor, after, limit);
        };
    }
}
