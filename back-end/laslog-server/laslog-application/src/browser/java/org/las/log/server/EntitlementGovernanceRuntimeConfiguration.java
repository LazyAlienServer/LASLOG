package org.las.log.server;

import org.las.log.authorization.AuthorizationSubjects;
import org.las.log.identity.access.*;
import org.las.log.identity.session.*;
import org.las.log.platform.PlatformMutation;
import org.las.log.server.infrastructure.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.*;
import org.springframework.transaction.PlatformTransactionManager;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "laslog.onboarding", name = "enabled", havingValue = "true")
@Import(EntitlementGovernanceController.class)
public class EntitlementGovernanceRuntimeConfiguration {
    private final org.las.log.time.TimeAuthority time;

    public EntitlementGovernanceRuntimeConfiguration(org.las.log.time.TimeAuthority time) {
        this.time = time;
    }

    @Bean
    EntitlementGovernanceService entitlementGovernance(
            EntitlementGovernanceMapper mapper,
            org.las.log.platform.retention.BusinessTextMetadata metadata,
            WhitelistReviewMapper entitlements,
            WhitelistApplicationMapper applications,
            ServerMapper servers,
            WhitelistEntitlementLifecycle lifecycle,
            ServerAuthority authority,
            PlatformMutation entry,
            AuthorizationSubjects facts,
            SsoAccessObservationService access,
            SessionTokenCustody sessions,
            PasswordEvidenceCustody passwords,
            SsoAccessProperties query,
            PlatformTransactionManager transactions,
            BanPolicy bans,
            ServerParticipationPolicy participation,
            WhitelistSupportService supports,
            MemberInvitationMapper invitations) {
        return new EntitlementGovernanceService(
                mapper,
                metadata,
                entitlements,
                applications,
                servers,
                lifecycle,
                authority,
                entry,
                facts,
                access,
                sessions,
                passwords,
                query.issuer(),
                time,
                transactions,
                bans,
                participation,
                supports,
                invitations);
    }
}
