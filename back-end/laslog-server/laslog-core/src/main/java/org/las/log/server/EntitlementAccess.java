package org.las.log.server;

import java.time.*;
import java.util.UUID;
import org.las.log.api.*;
import org.las.log.api.text.InputText;
import org.las.log.authorization.*;
import org.las.log.authorization.AuthorizationSubjects.Facts;
import org.las.log.identity.access.SsoAccessObservationService;
import org.las.log.identity.session.SessionTokenCustody;
import org.las.log.platform.PlatformMutation;
import org.las.log.platform.retention.BusinessTextMetadata;
import org.las.log.platform.retention.BusinessTextProjection;
import org.las.log.server.WhitelistAccess.Context;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * Shared entitlement guards. The calling use case chooses the operation, locks and recheck points.
 */
final class EntitlementAccess {
    private final ServerAuthority authority;
    private final AuthorizationSubjects facts;
    private final String issuer;
    private final Clock clock;
    final WhitelistAccess browser;
    final WhitelistMutationAudit audit;
    final BusinessTextProjection text;

    EntitlementAccess(
            ServerAuthority authority,
            PlatformMutation entry,
            AuthorizationSubjects facts,
            SessionTokenCustody sessions,
            SsoAccessObservationService access,
            String issuer,
            Clock clock,
            PlatformTransactionManager transactions,
            BusinessTextMetadata metadata) {
        this.authority = authority;
        this.facts = facts;
        this.issuer = issuer;
        this.clock = clock;
        text = new BusinessTextProjection(metadata, clock);
        browser = new WhitelistAccess(entry, facts, sessions, access, issuer, text);
        audit =
                new WhitelistMutationAudit(
                        "ENTITLEMENT_GOVERNANCE_ATTEMPT", entry, clock, transactions);
    }

    void recheck(Context context, UUID server, String key, DomainAuthority.Proof proof) {
        authority.recheck(context.caller(), request(server, key), proof);
    }

    DomainAuthority.Proof management(Context context, UUID server, String key) {
        var proof = authority.resolve(context.caller(), request(server, key));
        if (!proof.candidate() || (proof.until() != null && !now().isBefore(proof.until())))
            throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
        return proof;
    }

    private static AuthorizationRequest request(UUID server, String key) {
        return new AuthorizationRequest(key, "SERVER", server);
    }

    Facts known(UUID id) {
        return known(id, false);
    }

    Facts known(UUID id, boolean ordinary) {
        var target =
                id == null ? null : ordinary ? facts.targetWithReadiness(id) : facts.target(id);
        if (target == null || !target.entered() || !issuer.equals(target.issuer()))
            throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
        return target;
    }

    static String reason(String value, boolean confirmed) {
        if (!confirmed || value == null || value.length() > 512)
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        return InputText.text(value, 512, true, false);
    }

    Instant now() {
        return precision(clock.instant());
    }

    static Instant precision(Instant value) {
        return value == null ? null : value.truncatedTo(java.time.temporal.ChronoUnit.MICROS);
    }
}
