package org.las.log.server;

import org.las.log.authorization.infrastructure.AuthorizationFactsMapper;
import org.las.log.identity.access.*;
import org.las.log.identity.session.*;
import org.las.log.platform.entry.infrastructure.EntryMapper;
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
            WhitelistReviewMapper entitlements,
            WhitelistApplicationMapper applications,
            ServerMapper servers,
            WhitelistEntitlementLifecycle lifecycle,
            ServerAuthority authority,
            EntryMapper entry,
            AuthorizationFactsMapper facts,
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
