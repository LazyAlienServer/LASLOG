package org.las.log.overview;

import java.util.List;
import java.util.UUID;
import org.las.log.platform.entry.EntryActor;
import org.las.log.platform.profile.ProfileDirectory;
import org.las.log.project.ProjectPersonQueries;
import org.las.log.project.ProjectQueryService;
import org.las.log.work.WorkCatalogue;

/** The profile gate identifies the viewer and person; each content owner proves its own reads. */
public final class PersonOverview {
    public record Totals(
            long personalWorks, long participatingWorks, long projects, long receivedLikes) {}

    public record Summary(
            Totals totals,
            List<WorkCatalogue.Card> works,
            List<ProjectPersonQueries.PersonProject> projects) {}

    private final ProfileDirectory profiles;
    private final ProjectPersonQueries projects;
    private final WorkCatalogue works;

    public PersonOverview(
            ProfileDirectory profiles, ProjectPersonQueries projects, WorkCatalogue works) {
        this.profiles = profiles;
        this.projects = projects;
        this.works = works;
    }

    public Summary read(EntryActor actor, UUID person, boolean previews) {
        return profiles.withCommunityScope(
                actor,
                person,
                scope -> {
                    var projectTotals = projects.profileTotals(scope);
                    var projectRows =
                            previews
                                    ? projects.profilePreview(scope)
                                    : List.<ProjectPersonQueries.PersonProject>of();
                    var workTotals = works.profileTotals(scope);
                    var workRows =
                            previews ? works.profilePreview(scope) : List.<WorkCatalogue.Card>of();
                    return new Summary(
                            new Totals(
                                    workTotals.personal(),
                                    workTotals.participating(),
                                    projectTotals.projects(),
                                    Math.addExact(workTotals.likes(), projectTotals.postLikes())),
                            workRows,
                            projectRows);
                });
    }

    public ProjectQueryService.Page<ProjectPersonQueries.PersonProject> projects(
            EntryActor actor,
            UUID person,
            String lifecycle,
            String type,
            String status,
            String relationship,
            Integer limit,
            String cursor) {
        return profiles.withCommunityScope(
                actor,
                person,
                scope ->
                        projects.profileProjects(
                                scope, lifecycle, type, status, relationship, limit, cursor));
    }
}
