package org.las.log.project;

import static org.las.log.project.ProjectProfileAccess.platform;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.platform.entry.BrowserLoginAuthority;
import org.las.log.platform.entry.EntryActor;

/** Authorized current project detail and owner-only classification inspection. */
public final class ProjectProfileQueries {
    public record Profile(
            UUID projectId,
            String name,
            @JsonInclude(JsonInclude.Include.ALWAYS) String summary,
            String revision,
            @JsonInclude(JsonInclude.Include.ALWAYS) String projectType,
            @JsonInclude(JsonInclude.Include.ALWAYS) String businessStatus) {}

    public record AffectedTerm(
            Instant startsAt,
            @JsonInclude(JsonInclude.Include.ALWAYS) Instant expiresAt,
            boolean locallyEligible) {}

    public record ClassificationPreview(
            UUID projectId,
            String managementVersion,
            String ownerSetVersion,
            String impact,
            List<AffectedTerm> affectedTerms) {}

    private final ProjectProfileAccess access;
    private final ProjectClassificationImpact classificationImpact;

    ProjectProfileQueries(
            ProjectProfileAccess access, ProjectClassificationImpact classificationImpact) {
        this.access = access;
        this.classificationImpact = classificationImpact;
    }

    public Profile profile(EntryActor actor, UUID project) {
        return access.review(
                actor,
                (c, qualified) -> {
                    var ordinary = access.scope(c, project, false);
                    if ((ordinary == null || !ordinary.readable()) && platform(c))
                        BrowserLoginAuthority.requireQualification(qualified);
                    boolean inherited = qualified && platform(c);
                    var row = access.readable(c, project, inherited).project();
                    var value =
                            new Profile(
                                    row.projectId(),
                                    row.name(),
                                    row.summary(),
                                    Long.toString(row.managementVersion()),
                                    row.projectType(),
                                    row.businessStatus());
                    access.readable(c, project, inherited);
                    return value;
                });
    }

    public ClassificationPreview classificationPreview(EntryActor actor, UUID project) {
        return access.qualifiedRead(
                actor,
                c -> {
                    var row = access.stateScope(c, project, true).project();
                    if (row.projectType() != null)
                        throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                    var impact = classificationImpact.capture(row);
                    return new ClassificationPreview(
                            project,
                            Long.toString(row.managementVersion()),
                            Long.toString(row.ownerSetVersion()),
                            impact.digest(),
                            impact.terms().stream()
                                    .map(
                                            term ->
                                                    new AffectedTerm(
                                                            term.startsAt(),
                                                            term.expiresAt(),
                                                            term.locallyEligible()))
                                    .toList());
                });
    }
}
