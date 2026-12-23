package org.las.log.server;

import org.las.log.authorization.AuthorizationSubjects;
import org.las.log.identity.access.*;
import org.las.log.identity.session.*;
import org.las.log.platform.PlatformMutation;
import org.las.log.server.infrastructure.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.*;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "laslog.onboarding", name = "enabled", havingValue = "true")
@Import(BanController.class)
public class BanRuntimeConfiguration {
    private final org.las.log.time.TimeAuthority time;

    public BanRuntimeConfiguration(org.las.log.time.TimeAuthority time) {
        this.time = time;
    }

    @Bean
    BanService bans(
            BanMapper mapper,
            org.las.log.gateway.execution.GameExecutionQuery executions,
            org.las.log.platform.retention.BusinessTextMetadata metadata,
            BanLifecycle lifecycle,
            BanPolicy policy,
            WhitelistApplicationMapper apps,
            WhitelistReviewMapper reviews,
            ServerMapper servers,
            ServerAuthority authority,
            PlatformMutation entry,
            AuthorizationSubjects facts,
            SsoAccessObservationService access,
            SessionTokenCustody sessions,
            PasswordEvidenceCustody passwords,
            SsoAccessProperties query,
            org.springframework.transaction.PlatformTransactionManager transactions) {
        return new BanService(
                mapper,
                executions,
                metadata,
                lifecycle,
                policy,
                apps,
                reviews,
                servers,
                authority,
                entry,
                facts,
                access,
                sessions,
                passwords,
                time,
                query.issuer(),
                transactions);
    }

    @Bean
    BanExpiryScheduler banExpiry(
            BanLifecycle lifecycle, org.las.log.identity.bff.BffProperties policy) {
        return new BanExpiryScheduler(
                lifecycle, policy.workerInterval(), Math.min(100, policy.workerBatch()));
    }
}
