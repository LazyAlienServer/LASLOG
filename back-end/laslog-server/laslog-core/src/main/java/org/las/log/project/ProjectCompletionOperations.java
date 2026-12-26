package org.las.log.project;

import static org.las.log.project.ProjectProfileAccess.platform;
import static org.las.log.project.ProjectProfileService.validate;
import static org.las.log.project.ProjectProfileService.versions;

import java.io.InputStream;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import org.las.log.api.*;
import org.las.log.platform.entry.BrowserLoginAuthority;
import org.las.log.platform.entry.EntryActor;
import org.las.log.project.ProjectProfileAccess.Context;
import org.las.log.project.ProjectProfileService.Guard;
import org.las.log.reference.ReferenceKey;
import org.las.log.reference.ReferenceProjection;
import org.las.log.time.TimeAuthority;

/** Authorizes exact completion history and staged media without changing the status transaction. */
public final class ProjectCompletionOperations {
    private final ProjectProfileAccess callerAccess;
    private final ProjectProfileMapper profiles;
    private final ProjectMembershipMapper members;
    private final ProjectMapper projects;
    private final ProjectCompletions completions;
    private final TimeAuthority time;

    ProjectCompletionOperations(
            ProjectProfileAccess callerAccess, ProjectProfileMapper profiles,
            ProjectMembershipMapper members, ProjectMapper projects,
            ProjectCompletions completions, TimeAuthority time) {
        this.callerAccess = callerAccess;
        this.profiles = profiles;
        this.members = members;
        this.projects = projects;
        this.completions = completions;
        this.time = time;
    }

    public NumberedPage<ProjectCompletions.Item> completionHistory(
            EntryActor actor, UUID project, NumberedPageParameters page) {
        return completionRead(actor, project, c -> completions.history(project, page));
    }

    public ProjectCompletions.Detail completion(EntryActor actor, UUID project, UUID completion) {
        return completionRead(
                actor, project, c -> completions.read(c.caller(), project, completion));
    }

    public List<ReferenceProjection> qualifyCompletionTargets(
            EntryActor actor, UUID project, List<ReferenceKey> targets) {
        return callerAccess.qualifiedRead(
                actor,
                c -> {
                var before = callerAccess.stateScope(c, project, false);
                if (before.project().businessStatus().equals("COMPLETED"))
                    conflict();
                var visible = completions.qualify(c.caller(), targets);
                if (!before.equals(callerAccess.stateScope(c, project, false))) conflict();
                return visible;
                });
    }

    public <T> T completionImage(
            EntryActor actor,
            UUID project,
            UUID completion,
            UUID image,
            Function<ProjectMediaService.Read, T> open) {
        return completionRead(
                actor,
                project,
                c -> {
                    var pinned = time.proof();
                    return open.apply(
                            new ProjectMediaService.Read(
                                    c.caller().id(),
                                    completions.published(project, completion, image),
                                    c.deadline(),
                                    pinned));
                });
    }

    public ProjectCompletions.Upload stageCompletionImage(
            EntryActor actor,
            UUID project,
            Guard guard,
            String match,
            UUID attempt,
            UUID uploadKey,
            long size,
            InputStream input) {
        validate(guard, uploadKey.toString());
        var plan =
                callerAccess.write(
                        actor,
                        true,
                        c -> {
                            completionUploadScope(c, project, guard, match);
                            return completions.prepare(
                                    c.caller(), project, guard, attempt, uploadKey, size, now());
                        });
        return completions.stage(
                plan,
                input,
                commit ->
                        callerAccess.write(
                                actor,
                                true,
                                c -> {
                                    completionUploadScope(c, project, guard, match);
                                    if (!c.caller().id().equals(plan.principal())) missing();
                                    return commit.apply(now());
                                }));
    }

    public ProjectCompletions.Upload completionUpload(
            EntryActor actor,
            UUID project,
            Guard guard,
            String match,
            UUID attempt,
            UUID uploadKey) {
        validate(guard, uploadKey.toString());
        return callerAccess.write(
                actor,
                true,
                c -> {
                    completionUploadScope(c, project, guard, match);
                    return completions.uploaded(
                            c.caller(), project, guard, attempt, uploadKey, now());
                });
    }

    private void completionUploadScope(Context c, UUID project, Guard guard, String match) {
        var locked = members.lock(project);
        if (locked == null) missing();
        var row = callerAccess.stateScope(c, project, false).project();
        versions(locked, guard, match);
        if (row.businessStatus().equals("COMPLETED")) conflict();
    }

    private <T> T completionRead(EntryActor actor, UUID project, Function<Context, T> work) {
        return callerAccess.review(
                actor,
                (c, qualified) -> {
                if (members.share(project) == null
                        || profiles.suppressed(project)) missing();
                var ordinary =
                        projects.access(
                                project,
                                c.caller().id(),
                                c.caller().member(),
                                false,
                                now());
                if ((ordinary == null || !ordinary.readable()) && platform(c))
                    BrowserLoginAuthority.requireQualification(qualified);
                var proof = callerAccess.readable(c, project, qualified && platform(c));
                if (proof.project().deletionExecuting()) missing();
                Instant support = proof.authorityUntil();
                var current =
                        support != null && support.isBefore(c.deadline())
                                ? new Context(c.actor(), c.caller(), support)
                                : c;
                T result = work.apply(current);
                callerAccess.readable(c, project, qualified && platform(c));
                return result;
                });
    }

    private Instant now() {
        return time.instant().truncatedTo(ChronoUnit.MICROS);
    }

    private static void missing() {
        throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
    }

    private static void conflict() {
        throw new ApiException(ApiErrorCode.STATE_CONFLICT);
    }
}
