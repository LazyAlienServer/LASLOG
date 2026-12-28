package org.las.log.project;

import static org.las.log.api.ContentCommandChecks.hash;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.time.TimeAuthority;

/** Exact affected terms shared by classification inspection and the locked mutation. */
final class ProjectClassificationImpact {
    record Snapshot(String digest, List<ProjectProfileMapper.Term> terms) {}

    private final ProjectProfileMapper profiles;
    private final TimeAuthority time;

    ProjectClassificationImpact(ProjectProfileMapper profiles, TimeAuthority time) {
        this.profiles = profiles;
        this.time = time;
    }

    Snapshot capture(ProjectMapper.Row row) {
        var terms = affectedTerms(row.projectId());
        Instant earliest = null;
        for (var term : terms)
            if (term.expiresAt() != null
                    && (earliest == null || term.expiresAt().isBefore(earliest)))
                earliest = term.expiresAt();
        if (earliest != null) time.before(earliest);
        return new Snapshot(
                hash(
                        "PROJECT_CLASSIFICATION_IMPACT",
                        row.projectId(),
                        row.managementVersion(),
                        row.ownerSetVersion(),
                        terms),
                terms);
    }

    void requireUnchanged(UUID project, Snapshot snapshot) {
        if (!snapshot.terms().equals(affectedTerms(project)))
            throw new ApiException(ApiErrorCode.PRECONDITION_FAILED);
    }

    private List<ProjectProfileMapper.Term> affectedTerms(UUID project) {
        return profiles.affectedTerms(project, time.instant().truncatedTo(ChronoUnit.MICROS));
    }
}
