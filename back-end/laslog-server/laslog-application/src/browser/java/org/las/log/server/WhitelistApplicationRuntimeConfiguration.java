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
@Import(WhitelistApplicationController.class)
public class WhitelistApplicationRuntimeConfiguration {
    private final org.las.log.time.TimeAuthority time;

    public WhitelistApplicationRuntimeConfiguration(org.las.log.time.TimeAuthority time) {
        this.time = time;
    }

    @Bean
    WhitelistApplicationAuthority whitelistApplicationAuthority(
            ServerMapper servers, ServerParticipationPolicy participation) {
        return new WhitelistApplicationAuthority(servers, participation);
    }

    @Bean
    WhitelistApplicationService whitelistApplications(
            WhitelistApplicationMapper mapper,
            org.las.log.platform.retention.BusinessTextMetadata metadata,
            ServerMapper servers,
            RuleAcceptanceMapper acceptances,
            WhitelistApplicationLifecycle lifecycle,
            PlatformMutation entry,
            AuthorizationSubjects facts,
            SsoAccessObservationService access,
            SessionTokenCustody sessions,
            SsoAccessProperties query,
            PlatformTransactionManager transactions,
            WhitelistReviewMapper reviews,
            BanPolicy bans,
            ServerParticipationPolicy participation,
            WhitelistSupportService supports) {
        return new WhitelistApplicationService(
                mapper,
                metadata,
                servers,
                acceptances,
                lifecycle,
                entry,
                facts,
                access,
                sessions,
                query.issuer(),
                time,
                transactions,
                reviews,
                bans,
                participation,
                supports);
    }
}
