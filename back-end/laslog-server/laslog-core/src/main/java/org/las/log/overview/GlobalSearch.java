package org.las.log.overview;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.las.log.announcement.AnnouncementService;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.api.text.SearchTerms;
import org.las.log.platform.entry.EntryActor;
import org.las.log.platform.entry.PlatformEntryService;
import org.las.log.platform.profile.PlatformProfileService;
import org.las.log.project.ProjectQueryService;
import org.las.log.project.ProjectTaskQueries;
import org.las.log.server.ServerRulesAcceptanceService;
import org.las.log.work.WorkService;

/** View-only orchestration. Each call performs the owning domain's current authorization. */
public final class GlobalSearch {
    public enum Section {
        PEOPLE,
        SERVERS,
        PROJECTS,
        TASKS,
        WORKS,
        ANNOUNCEMENTS
    }

    private static final int VISIBLE = 3;
    private static final int LOOK_AHEAD = VISIBLE + 1;

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public sealed interface Hit permits Person, Server, Project, Task, Work, Announcement {
        UUID id();

        String title();
    }

    public record Person(
            UUID id, String title, String handle, String defaultGameName, boolean hasAvatar)
            implements Hit {}

    public record Server(UUID id, String title, String summary) implements Hit {}

    public record Project(
            UUID id,
            String title,
            String projectType,
            String businessStatus,
            String lifecycle,
            String snippet)
            implements Hit {}

    public record Task(
            UUID id,
            String title,
            UUID projectId,
            String projectName,
            ProjectTaskQueries.State state)
            implements Hit {}

    public record Work(
            UUID id,
            String title,
            UUID coverFileId,
            String authorLabel,
            String projectName,
            String snippet)
            implements Hit {}

    public record Announcement(
            UUID id,
            String title,
            String scopeKind,
            String scopeName,
            Instant publishedAt,
            String snippet)
            implements Hit {}

    public record SectionPreview(
            HomeOverview.Status status, List<? extends Hit> items, boolean hasMore) {
        static SectionPreview of(List<? extends Hit> matches) {
            if (matches.isEmpty()) return without(HomeOverview.Status.EMPTY);
            boolean more = matches.size() > VISIBLE;
            return new SectionPreview(
                    HomeOverview.Status.DATA,
                    more ? List.copyOf(matches.subList(0, VISIBLE)) : matches,
                    more);
        }

        static SectionPreview without(HomeOverview.Status status) {
            return new SectionPreview(status, List.of(), false);
        }
    }

    public record View(Map<Section, SectionPreview> sections) {}

    private final PlatformEntryService entry;
    private final PlatformProfileService people;
    private final ServerRulesAcceptanceService servers;
    private final ProjectQueryService projects;
    private final ProjectTaskQueries tasks;
    private final WorkService works;
    private final AnnouncementService announcements;

    public GlobalSearch(
            PlatformEntryService entry,
            PlatformProfileService people,
            ServerRulesAcceptanceService servers,
            ProjectQueryService projects,
            ProjectTaskQueries tasks,
            WorkService works,
            AnnouncementService announcements) {
        this.entry = entry;
        this.people = people;
        this.servers = servers;
        this.projects = projects;
        this.tasks = tasks;
        this.works = works;
        this.announcements = announcements;
    }

    public View read(
            EntryActor actor, String requestId, SearchTerms query, Set<Section> requested) {
        var before = entry.entry(actor, requestId);
        if (before.relationship().equals("UNENTERED"))
            throw new ApiException(ApiErrorCode.ONBOARDING_REQUIRED);
        if (!before.initialization().state().equals("READY"))
            throw new ApiException(ApiErrorCode.PROFILE_INITIALIZATION_REQUIRED);
        boolean member = before.relationship().equals("MEMBER");
        var output = new EnumMap<Section, SectionPreview>(Section.class);
        for (Section section : requested) {
            if (!member && (section == Section.PEOPLE || section == Section.TASKS)) {
                output.put(section, SectionPreview.without(HomeOverview.Status.RESTRICTED));
                continue;
            }
            try {
                output.put(section, read(actor, query, section, member));
            } catch (ApiException failure) {
                // Never reinterpret an auth failure or a caller-generation conflict as
                // empty/partial.
                if (failure.code() != ApiErrorCode.SEARCH_SECTION_UNAVAILABLE) throw failure;
                output.put(section, SectionPreview.without(HomeOverview.Status.UNAVAILABLE));
            }
        }
        if (!before.equals(entry.entry(actor, requestId)))
            throw new ApiException(ApiErrorCode.STATE_CONFLICT);
        return new View(Collections.unmodifiableMap(output));
    }

    private SectionPreview read(
            EntryActor actor, SearchTerms query, Section section, boolean member) {
        return switch (section) {
            case PEOPLE ->
                    SectionPreview.of(
                            people.searchMembers(actor, query, LOOK_AHEAD).stream()
                                    .map(
                                            r ->
                                                    new Person(
                                                            r.principalId(),
                                                            r.displayName() != null
                                                                    ? r.displayName()
                                                                    : "@" + r.handle(),
                                                            r.handle(),
                                                            r.defaultGameName(),
                                                            r.hasAvatar()))
                                    .toList());
            case SERVERS -> {
                var found = servers.search(actor, query, LOOK_AHEAD);
                if (!member && !found.qualificationOwnerAvailable())
                    yield SectionPreview.without(HomeOverview.Status.UNAVAILABLE);
                yield SectionPreview.of(
                        found.items().stream()
                                .map(
                                        r ->
                                                new Server(
                                                        r.serverId(),
                                                        r.name(),
                                                        query.snippet(r.summary())))
                                .toList());
            }
            case PROJECTS ->
                    SectionPreview.of(
                            projects.search(actor, query, LOOK_AHEAD).stream()
                                    .map(
                                            r ->
                                                    new Project(
                                                            r.projectId(),
                                                            r.name(),
                                                            r.projectType(),
                                                            r.businessStatus(),
                                                            r.lifecycle(),
                                                            r.rank() == 4
                                                                    ? query.snippet(r.summary())
                                                                    : null))
                                    .toList());
            case TASKS ->
                    SectionPreview.of(
                            tasks.search(actor, query, LOOK_AHEAD).stream()
                                    .map(
                                            r ->
                                                    new Task(
                                                            r.taskId(),
                                                            r.title(),
                                                            r.projectId(),
                                                            r.projectName(),
                                                            r.state()))
                                    .toList());
            case WORKS ->
                    SectionPreview.of(
                            works.search(actor, query.getPhrase(), LOOK_AHEAD).stream()
                                    .map(
                                            r ->
                                                    new Work(
                                                            r.workId(),
                                                            r.title(),
                                                            r.coverFileId(),
                                                            r.authorLabel(),
                                                            r.projectName(),
                                                            r.matchRank() == 4
                                                                    ? query.snippet(r.summary())
                                                                    : null))
                                    .toList());
            case ANNOUNCEMENTS ->
                    SectionPreview.of(
                            announcements.search(actor, query, LOOK_AHEAD).stream()
                                    .map(
                                            r ->
                                                    new Announcement(
                                                            r.id(),
                                                            r.title(),
                                                            r.scopeKind(),
                                                            r.scopeName(),
                                                            r.publishedAt(),
                                                            r.rank() == 4
                                                                    ? query.snippet(r.summary())
                                                                    : null))
                                    .toList());
        };
    }
}
