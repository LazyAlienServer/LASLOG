package org.las.log.authorization;

import java.util.List;
import java.util.UUID;
import org.las.log.api.ResourceReader;

/**
 * Current local authorization inputs. Callers still establish identity and decide resource access.
 */
public interface AuthorizationSubjects {
    /** ready is populated only by the protected readiness projections. */
    record Facts(
            UUID id,
            String issuer,
            UUID subject,
            boolean terminal,
            boolean entered,
            boolean member,
            boolean suspended,
            long revision,
            boolean administrator,
            Boolean ready)
            implements ResourceReader {
        public boolean sameAuthorization(Facts other) {
            return id.equals(other.id)
                    && issuer.equals(other.issuer)
                    && subject.equals(other.subject)
                    && terminal == other.terminal
                    && entered == other.entered
                    && member == other.member
                    && suspended == other.suspended
                    && revision == other.revision
                    && administrator == other.administrator;
        }
    }

    Facts own(String issuer, UUID subject);

    Facts target(UUID id);

    /** Readiness must be requested explicitly and must not be inferred from membership. */
    Facts ownWithReadiness(String issuer, UUID subject);

    Facts targetWithReadiness(UUID id);

    /**
     * In the caller's transaction, acquire shared locks in principal ID order. Compare the returned
     * set.
     */
    List<UUID> shareProfiles(List<UUID> ids);

    long platformRevision();

    /**
     * Ordered audience candidates, not permission to disclose them. Apply resource policy before
     * paging.
     */
    List<Facts> activeProfilesAfter(UUID after, int limit);
}
