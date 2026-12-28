package org.las.log.server;

import org.las.log.authorization.AuthorizationSubjects;
import org.las.log.identity.access.*;
import org.las.log.identity.session.SessionTokenCustody;
import org.las.log.platform.PlatformMutation;
import org.las.log.server.infrastructure.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.*;
import org.springframework.transaction.PlatformTransactionManager;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "laslog.onboarding", name = "enabled", havingValue = "true")
@Import(WhitelistReviewController.class)
public class WhitelistReviewRuntimeConfiguration {
    private final org.las.log.time.TimeAuthority time;

    public WhitelistReviewRuntimeConfiguration(org.las.log.time.TimeAuthority time) {
        this.time = time;
    }

    @Bean
    WhitelistReviewService whitelistReviews(
            WhitelistReviewMapper mapper,
            org.las.log.platform.retention.BusinessTextMetadata metadata,
            WhitelistApplicationMapper applications,
            ServerMapper servers,
            WhitelistEntitlementLifecycle lifecycle,
            ServerAuthority authority,
            PlatformMutation entry,
            AuthorizationSubjects facts,
            SsoAccessObservationService access,
            SessionTokenCustody sessions,
            SsoAccessProperties query,
            PlatformTransactionManager transactions,
            BanPolicy bans,
            ServerParticipationPolicy participation) {
        return new WhitelistReviewService(
                mapper,
                metadata,
                applications,
                servers,
                lifecycle,
                authority,
                entry,
                facts,
                access,
                sessions,
                query.issuer(),
                time,
                transactions,
                bans,
                participation);
    }

    @Bean
    WhitelistEntitlementExpiryScheduler whitelistEntitlementExpiry(
            WhitelistEntitlementLifecycle lifecycle,
            org.las.log.identity.bff.BffProperties policy,
            org.springframework.core.env.Environment environment) {
        var bounds =
                AccessExpiryScheduling.resolve(
                        environment,
                        "entitlement",
                        policy.workerInterval(),
                        Math.min(100, policy.workerBatch()));
        return new WhitelistEntitlementExpiryScheduler(
                lifecycle, bounds.interval(), bounds.batch());
    }
}
