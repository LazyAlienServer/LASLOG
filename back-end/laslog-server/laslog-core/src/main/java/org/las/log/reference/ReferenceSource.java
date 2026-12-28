package org.las.log.reference;

import java.util.UUID;

/**
 * Logical documents use the stable owner id; immutable documents additionally use a revision id.
 */
public record ReferenceSource(Field field, UUID id, UUID revision, UUID projectId) {
    public enum Field {
        WORK_BODY,
        PROJECT_DESCRIPTION,
        ANNOUNCEMENT_BODY,
        POLL_DESCRIPTION,
        TASK_DESCRIPTION,
        TASK_COMPLETION,
        STAGE_DESCRIPTION,
        MILESTONE_DESCRIPTION,
        PROJECT_COMPLETION
    }

    public ReferenceSource(Field field, UUID id, UUID revision) {
        this(field, id, revision, null);
    }

    public static ReferenceSource inProject(Field field, UUID projectId, UUID id) {
        return new ReferenceSource(field, id, null, projectId);
    }

    public ReferenceSource {
        boolean scoped =
                field == Field.TASK_DESCRIPTION
                        || field == Field.TASK_COMPLETION
                        || field == Field.STAGE_DESCRIPTION
                        || field == Field.MILESTONE_DESCRIPTION
                        || field == Field.PROJECT_COMPLETION;
        if (field == null
                || id == null
                || (revision != null && field != Field.ANNOUNCEMENT_BODY)
                || (scoped != (projectId != null))) {
            throw new IllegalArgumentException("Invalid reference document identity");
        }
    }
}
