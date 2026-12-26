package org.las.log.overview;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;
import org.las.log.announcement.AnnouncementService;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.api.PageParameters;
import org.las.log.identity.session.OwnSecurityService;
import org.las.log.platform.entry.EntryActor;
import org.las.log.platform.entry.PlatformEntryService;
import org.las.log.platform.profile.PlatformProfileService;
import org.las.log.project.ProjectQueryService;
import org.las.log.project.ProjectTaskAlerts;
import org.las.log.project.ProjectTaskQueries;
import org.las.log.server.ServerManagementService;
import org.las.log.server.ServerRulesAcceptanceService;
import org.las.log.time.TimeAuthority;
import org.las.log.work.WorkCatalogue;
import org.las.log.work.WorkService;

/** Each section runs the owner's authorized read. No shared write transaction or HTTP fan-out. */
public final class HomeOverview {
    public enum Section {
        PROFILE,
        IDENTITIES,
        SERVERS,
        PROJECTS,
        WORKS,
        ANNOUNCEMENTS,
        MANAGEMENT,
        ACTIONS
    }

    public enum Status {
        DATA,
        EMPTY,
        RESTRICTED,
        UNAVAILABLE
    }

    public record Card(
            UUID id,
            String title,
            String detail,
            Instant at,
            @JsonInclude(JsonInclude.Include.NON_NULL) String gameName,
            @JsonInclude(JsonInclude.Include.NON_NULL) Boolean defaultDisplay,
            @JsonInclude(JsonInclude.Include.NON_NULL) Boolean hasAvatar,
            @JsonInclude(JsonInclude.Include.NON_NULL)
                    ProjectQueryService.WorkspaceDetail project) {
        Card(UUID id, String title, String detail, Instant at) {
            this(id, title, detail, at, null, null, null, null);
        }
    }

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record OwnSummary(String bio, Long projects, Long works, Long likes) {}

    public record Block(
            Status status,
            List<Card> items,
            @JsonInclude(JsonInclude.Include.NON_NULL) OwnSummary summary) {
        static Block of(List<Card> items) {
            return new Block(items.isEmpty() ? Status.EMPTY : Status.DATA, items, null);
        }

        static Block missing(Status status) {
            return new Block(status, List.of(), null);
        }
    }

    public record ActionPreview(
            PersonalActions.View business,
            Status taskStatus,
            ProjectTaskAlerts.Summary tasks,
            Instant checkedAt,
            Instant validUntil) {}

    public record View(
            PlatformEntryService.EntryState entry,
            Map<Section, Block> sections,
            @com.fasterxml.jackson.annotation.JsonInclude(
                            com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
                    ActionPreview actions) {}

    private final PlatformEntryService entry;
    private final PlatformProfileService profiles;
    private final OwnSecurityService security;
    private final ServerRulesAcceptanceService servers;
    private final ServerManagementService management;
    private final ProjectQueryService projects;
    private final ProjectTaskQueries progress;
    private final WorkService works;
    private final WorkCatalogue catalogue;
    private final AnnouncementService announcements;
    private final PersonalActions actions;
    private final ProjectTaskAlerts tasks;
    private final TimeAuthority time;

    public HomeOverview(
            PlatformEntryService entry,
            PlatformProfileService profiles,
            OwnSecurityService security,
            ServerRulesAcceptanceService servers,
            ServerManagementService management,
            ProjectQueryService projects,
            ProjectTaskQueries progress,
            WorkService works,
            WorkCatalogue catalogue,
            AnnouncementService announcements,
            PersonalActions actions,
            ProjectTaskAlerts tasks,
            TimeAuthority time) {
        this.entry = entry;
        this.profiles = profiles;
        this.security = security;
        this.servers = servers;
        this.management = management;
        this.projects = projects;
        this.progress = progress;
        this.works = works;
        this.catalogue = catalogue;
        this.announcements = announcements;
        this.actions = actions;
        this.tasks = tasks;
        this.time = time;
    }

    public View read(EntryActor actor, String requestId, Set<Section> requested) {
        var before = entry.entry(actor, requestId);
        var blocks = new EnumMap<Section, Block>(Section.class);
        boolean ready = before.initialization().state().equals("READY");
        boolean includeActions =
                requested.contains(Section.ACTIONS) && before.principalId() != null;
        for (var section : requested) {
            if (section == Section.ACTIONS) continue;
            if (!ready) {
                blocks.put(section, Block.missing(Status.RESTRICTED));
                continue;
            }
            try {
                blocks.put(section, query(actor, before, section));
            } catch (ApiException failure) {
                // Never downgrade login, SSO, platform or authorization uncertainty to a partial
                // success.
                blocks.put(
                        section,
                        switch (failure.code()) {
                            case ACCESS_DENIED, RESOURCE_NOT_FOUND ->
                                    Block.missing(Status.RESTRICTED);
                            case STATE_CONFLICT,
                                    FILE_STORAGE_UNAVAILABLE,
                                    PROFILE_LOOKUP_UNAVAILABLE ->
                                    Block.missing(Status.UNAVAILABLE);
                            default -> throw failure;
                        });
            }
        }
        var business =
                includeActions
                        ? actions.read(actor, requestId, null, new PageParameters(5, null))
                        : null;
        var taskStatus = Status.RESTRICTED;
        ProjectTaskAlerts.Snapshot snapshot = null;
        if (includeActions && ready && before.relationship().equals("MEMBER")) {
            try {
                snapshot = tasks.mine(actor);
                taskStatus = snapshot.summary().total() == 0 ? Status.EMPTY : Status.DATA;
            } catch (ApiException failure) {
                taskStatus =
                        switch (failure.code()) {
                            case ACCESS_DENIED, RESOURCE_NOT_FOUND -> Status.RESTRICTED;
                            case STATE_CONFLICT -> Status.UNAVAILABLE;
                            default -> throw failure;
                        };
            }
        }
        if ((ready || includeActions) && !before.equals(entry.entry(actor, requestId))
                || business != null && !before.principalId().equals(business.principalId()))
            throw new ApiException(ApiErrorCode.STATE_CONFLICT);
        ActionPreview preview = null;
        if (business != null) {
            Instant checked = time.instant();
            Instant validUntil = snapshot == null ? null : snapshot.validUntil();
            if (snapshot != null) snapshot.requireCurrent(checked);
            for (var group : business.groups()) {
                for (var item : group.items()) {
                    var expiry = item.expiresAt();
                    if (expiry != null && (validUntil == null || expiry.isBefore(validUntil)))
                        validUntil = expiry;
                }
            }
            if (validUntil != null && !checked.isBefore(validUntil))
                throw new ApiException(ApiErrorCode.STATE_CONFLICT);
            preview =
                    new ActionPreview(
                            business,
                            taskStatus,
                            snapshot == null ? null : snapshot.summary(),
                            checked.truncatedTo(ChronoUnit.MICROS),
                            validUntil);
        }
        return new View(before, Collections.unmodifiableMap(blocks), preview);
    }

    private static <T> T summary(java.util.function.Supplier<T> read) {
        try {
            return read.get();
        } catch (ApiException failure) {
            return switch (failure.code()) {
                case ACCESS_DENIED,
                        RESOURCE_NOT_FOUND,
                        STATE_CONFLICT,
                        FILE_STORAGE_UNAVAILABLE,
                        PROFILE_LOOKUP_UNAVAILABLE ->
                        null;
                default -> throw failure;
            };
        }
    }

    private Block query(
            EntryActor actor, PlatformEntryService.EntryState current, Section section) {
        return switch (section) {
            case ACTIONS -> throw new IllegalArgumentException("Actions use a separate projection");
            case PROFILE -> {
                var view = profiles.read(actor);
                if (!view.principalId().equals(current.principalId()))
                    throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
                Long projectCount = summary(() -> projects.workspaceCount(actor));
                var workTotals = summary(() -> catalogue.workspaceTotals(actor));
                yield new Block(
                        Status.DATA,
                        List.of(
                                new Card(
                                        view.principalId(),
                                        view.displayName(),
                                        view.handle(),
                                        view.enteredAt(),
                                        null,
                                        null,
                                        view.hasAvatar(),
                                        null)),
                        new OwnSummary(
                                view.bio(),
                                projectCount,
                                workTotals == null ? null : workTotals.works(),
                                workTotals == null ? null : workTotals.likes()));
            }
            case IDENTITIES ->
                    Block.of(
                            security.workspaceIdentities(actor).stream()
                                    .map(
                                            i ->
                                                    new Card(
                                                            i.identityUuid(),
                                                            i.mode(),
                                                            null,
                                                            i.linkedAt(),
                                                            i.gameName(),
                                                            i.defaultDisplay(),
                                                            null,
                                                            null))
                                    .toList());
            case SERVERS -> {
                var available = servers.access(actor);
                if (!available.qualificationOwnerAvailable()
                        && current.relationship().equals("VISITOR"))
                    yield Block.missing(Status.UNAVAILABLE);
                yield Block.of(
                        available.items().stream()
                                .limit(6)
                                .map(
                                        s ->
                                                new Card(
                                                        s.serverId(),
                                                        s.name(),
                                                        s.status().name(),
                                                        s.deadline()))
                                .toList());
            }
            case PROJECTS ->
                    Block.of(
                            projects.workspace(actor, progress).stream()
                                    .map(
                                            p ->
                                                    new Card(
                                                            p.projectId(),
                                                            p.name(),
                                                            p.lifecycle(),
                                                            p.activityAt(),
                                                            null,
                                                            null,
                                                            null,
                                                            p.detail()))
                                    .toList());
            case WORKS ->
                    Block.of(
                            works
                                    .list(
                                            actor,
                                            new WorkService.ListQuery(
                                                    "MINE", null, null, null, 3, null))
                                    .items()
                                    .stream()
                                    .map(
                                            w ->
                                                    new Card(
                                                            w.workId(),
                                                            w.title(),
                                                            w.state(),
                                                            w.updatedAt()))
                                    .toList());
            case ANNOUNCEMENTS ->
                    Block.of(
                            announcements.publishedPreview(actor).stream()
                                    .filter(a -> a.state().equals("PUBLISHED"))
                                    .map(
                                            a ->
                                                    new Card(
                                                            a.announcementId(),
                                                            a.title(),
                                                            a.priority(),
                                                            a.updatedAt()))
                                    .toList());
            case MANAGEMENT -> {
                var links = new ArrayList<Card>(2);
                if (current.administrator())
                    links.add(new Card(current.principalId(), "PLATFORM", null, null));
                else if (current.relationship().equals("MEMBER")) {
                    if (!management.managed(actor).items().isEmpty())
                        links.add(new Card(current.principalId(), "SERVER", null, null));
                    if (!projects.list(actor, "MANAGEABLE", 1, null).items().isEmpty())
                        links.add(new Card(current.principalId(), "PROJECT", null, null));
                }
                yield Block.of(List.copyOf(links));
            }
        };
    }
}
