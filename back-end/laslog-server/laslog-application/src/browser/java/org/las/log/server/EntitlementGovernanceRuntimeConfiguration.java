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
    EntitlementAccess entitlementAccess(
            ServerAuthority authority,
            PlatformMutation entry,
            AuthorizationSubjects facts,
            SessionTokenCustody sessions,
            SsoAccessObservationService access,
            SsoAccessProperties query,
            PlatformTransactionManager transactions,
            org.las.log.platform.retention.BusinessTextMetadata metadata) {
        return new EntitlementAccess(
                authority,
                entry,
                facts,
                sessions,
                access,
                query.issuer(),
                time,
                transactions,
                metadata);
    }

    @Bean
    WhitelistCooldown whitelistCooldown(
            EntitlementGovernanceMapper mapper,
            WhitelistReviewMapper entitlements,
            ServerMapper servers,
            org.las.log.platform.PlatformJournal journal,
            EntitlementAccess guard,
            PasswordEvidenceCustody passwords) {
        return new WhitelistCooldown(mapper, entitlements, servers, journal, guard, passwords);
    }

    @Bean
    EntitlementGovernanceService entitlementGovernance(
            EntitlementGovernanceMapper mapper,
            WhitelistReviewMapper entitlements,
            WhitelistApplicationMapper applications,
            ServerMapper servers,
            WhitelistEntitlementLifecycle lifecycle,
            EntitlementAccess guard,
            AuthorizationSubjects facts,
            SsoAccessObservationService access,
            PasswordEvidenceCustody passwords,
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
                guard,
                facts,
                access,
                passwords,
                bans,
                participation,
                supports,
                invitations);
    }
}
