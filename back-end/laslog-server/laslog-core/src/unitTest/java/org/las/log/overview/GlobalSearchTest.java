package org.las.log.overview;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.las.log.announcement.AnnouncementService;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.api.text.SearchTerms;
import org.las.log.overview.GlobalSearch.Section;
import org.las.log.platform.entry.EntryActor;
import org.las.log.platform.entry.PlatformEntryService;
import org.las.log.platform.profile.PlatformProfileService;
import org.las.log.project.ProjectQueryService;
import org.las.log.project.ProjectTaskQueries;
import org.las.log.server.ServerRulesAcceptanceService;
import org.las.log.work.WorkService;

class GlobalSearchTest {
    private final EntryActor actor = new EntryActor("https://example.test", new UUID(0, 10), null);
    private final SearchTerms terms = SearchTerms.require("车站");
    private final PlatformEntryService entry = mock(PlatformEntryService.class);
    private final PlatformProfileService people = mock(PlatformProfileService.class);
    private final ServerRulesAcceptanceService servers = mock(ServerRulesAcceptanceService.class);
    private final ProjectQueryService projects = mock(ProjectQueryService.class);
    private final ProjectTaskQueries tasks = mock(ProjectTaskQueries.class);
    private final WorkService works = mock(WorkService.class);
    private final AnnouncementService announcements = mock(AnnouncementService.class);
    private final GlobalSearch search =
            new GlobalSearch(entry, people, servers, projects, tasks, works, announcements);

    @Test
    void keepsTheAuthorizedPreviewWhenOnlyOneRequestedOwnerIsUnavailable() {
        when(entry.entry(actor, "request")).thenReturn(ready("MEMBER"));
        when(projects.search(actor, terms, 4))
                .thenReturn(List.of(project(1), project(2), project(3), project(4)));
        when(works.search(actor, "车站", 4))
                .thenThrow(new ApiException(ApiErrorCode.SEARCH_SECTION_UNAVAILABLE));
        when(people.searchMembers(actor, terms, 4))
                .thenThrow(new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE));

        var result =
                search.read(actor, "request", terms, Set.of(Section.PROJECTS, Section.WORKS))
                        .sections();
        assertEquals(Set.of(Section.PROJECTS, Section.WORKS), result.keySet());
        assertEquals(HomeOverview.Status.DATA, result.get(Section.PROJECTS).status());
        assertEquals(
                List.of(project(1).projectId(), project(2).projectId(), project(3).projectId()),
                result.get(Section.PROJECTS).items().stream().map(GlobalSearch.Hit::id).toList());
        assertTrue(result.get(Section.PROJECTS).hasMore());
        assertEquals(HomeOverview.Status.UNAVAILABLE, result.get(Section.WORKS).status());
        assertEquals(List.of(), result.get(Section.WORKS).items());
        assertFalse(result.get(Section.WORKS).hasMore());
    }

    @Test
    void failsAsAWholeOnUncertainCallerAuthorityOrAnEntryChange() {
        when(entry.entry(actor, "request")).thenReturn(ready("MEMBER"));
        when(projects.search(actor, terms, 4)).thenReturn(List.of(project(1)));
        when(works.search(actor, "车站", 4))
                .thenThrow(new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE));
        assertEquals(
                ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE,
                assertThrows(
                                ApiException.class,
                                () ->
                                        search.read(
                                                actor,
                                                "request",
                                                terms,
                                                Set.of(Section.PROJECTS, Section.WORKS)))
                        .code());
        when(entry.entry(actor, "request")).thenReturn(ready("MEMBER"), ready("VISITOR"));
        assertEquals(
                ApiErrorCode.STATE_CONFLICT,
                assertThrows(
                                ApiException.class,
                                () ->
                                        search.read(
                                                actor, "request", terms, Set.of(Section.PROJECTS)))
                        .code());
    }

    @Test
    void visitorGetsRestrictedAndEmptyAsDifferentOutcomesEvenWhenQueryMatchesMemberTitles() {
        when(entry.entry(actor, "request")).thenReturn(ready("VISITOR"));
        when(people.searchMembers(actor, terms, 4))
                .thenThrow(new AssertionError("a visitor must not query the member directory"));
        when(tasks.search(actor, terms, 4))
                .thenThrow(new AssertionError("a visitor must not query project tasks"));
        when(servers.search(actor, terms, 4))
                .thenReturn(new ServerRulesAcceptanceService.SearchAvailable(true, List.of()));
        var result =
                search.read(
                                actor,
                                "request",
                                terms,
                                Set.of(Section.PEOPLE, Section.TASKS, Section.SERVERS))
                        .sections();
        assertEquals(HomeOverview.Status.EMPTY, result.get(Section.SERVERS).status());
        for (Section section : List.of(Section.PEOPLE, Section.TASKS)) {
            var block = result.get(section);
            assertEquals(HomeOverview.Status.RESTRICTED, block.status());
            assertTrue(block.items().isEmpty());
            assertFalse(block.hasMore());
        }
    }

    private PlatformEntryService.EntryState ready(String relationship) {
        return new PlatformEntryService.EntryState(
                relationship,
                actor.subject(),
                false,
                "1",
                new PlatformEntryService.Initialization("READY", List.of()));
    }

    private static ProjectQueryService.SearchHit project(long id) {
        return new ProjectQueryService.SearchHit(
                new UUID(0, id), "中央车站 " + id, null, "ENGINEERING", "IN_PROGRESS", "ACTIVE", 2);
    }
}
