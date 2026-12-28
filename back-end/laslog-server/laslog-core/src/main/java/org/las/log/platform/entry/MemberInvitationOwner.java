package org.las.log.platform.entry;

import java.time.Instant;
import java.util.*;
import org.las.log.platform.PlatformJournal;

/**
 * Owning server operations join the verified invitation transaction; no detached authority or
 * remote I/O.
 */
public interface MemberInvitationOwner {
    record Issue(UUID id, UUID issuerId, String kind) {}

    interface Eligibility extends EntrySubjects, PlatformJournal {
        Issue membershipIssue(UUID id);

        boolean redeemed(UUID invitation, UUID principal);
    }

    record Grant(UUID serverId, Instant expiresAt, String expectedServerRevision) {}

    record SealedServer(UUID serverId, Instant expiresAt) {}

    record Consent(UUID serverId, UUID rulesId, String rulesVersion, String serverRevision) {}

    record Offer(
            UUID serverId,
            Instant expiresAt,
            boolean usable,
            String name,
            String serverRevision,
            UUID rulesId,
            String rulesVersion,
            String rules) {
        @Override
        public String toString() {
            return "MemberServerOffer[REDACTED]";
        }
    }

    void capture(UUID invitation, List<Grant> grants, String reason);

    void recheckIssue(UUID invitation, List<Grant> grants);

    List<Offer> offers(UUID invitation);

    void preflight(EntryActor actor, UUID principal, Issue invitation, List<Consent> consents);

    List<UUID> apply(
            EntryActor actor,
            UUID principal,
            Issue invitation,
            List<Consent> consents,
            String requestId);

    void recheck(UUID invitation, UUID principal, List<Consent> consents);

    List<UUID> granted(UUID invitation, UUID principal);

    List<SealedServer> sealedServers(UUID invitation);

    List<Consent> currentConsents(UUID invitation);

    static List<Grant> canonical(List<Grant> grants) {
        if (grants == null || grants.size() > 10)
            throw new org.las.log.api.ApiException(org.las.log.api.ApiErrorCode.INVALID_REQUEST);
        for (var grant : grants)
            if (grant == null
                    || grant.serverId() == null
                    || grant.expectedServerRevision() == null
                    || !grant.expectedServerRevision().matches("0|[1-9][0-9]{0,18}"))
                throw new org.las.log.api.ApiException(
                        org.las.log.api.ApiErrorCode.INVALID_REQUEST);
        if (grants.stream().map(Grant::serverId).distinct().count() != grants.size())
            throw new org.las.log.api.ApiException(org.las.log.api.ApiErrorCode.INVALID_REQUEST);
        return grants.stream()
                .map(
                        g ->
                                new Grant(
                                        g.serverId(),
                                        g.expiresAt() == null
                                                ? null
                                                : g.expiresAt()
                                                        .truncatedTo(
                                                                java.time.temporal.ChronoUnit
                                                                        .MICROS),
                                        g.expectedServerRevision()))
                .sorted(Comparator.comparing(g -> g.serverId().toString()))
                .toList();
    }
}
