package org.las.log.platform.entry;

import org.las.log.identity.access.SsoAccessObservationService;
import org.las.log.identity.access.SsoAccessProperties;
import org.las.log.identity.session.SecurityStateProperties;
import org.las.log.identity.session.SessionTokenCustody;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.PlatformTransactionManager;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "laslog.onboarding", name = "enabled", havingValue = "true")
@Import(EntryController.class)
public class EntryRuntimeConfiguration {
    private final org.las.log.time.TimeAuthority time;

    public EntryRuntimeConfiguration(org.las.log.time.TimeAuthority time) {
        this.time = time;
    }

    @Bean
    MemberInvitationOwner memberInvitationOwner(
            org.las.log.server.infrastructure.MemberInvitationMapper mapper,
            MemberInvitationOwner.Eligibility entry,
            org.las.log.server.infrastructure.ServerMapper servers,
            org.las.log.server.infrastructure.RuleAcceptanceMapper acceptances,
            org.las.log.server.infrastructure.WhitelistApplicationMapper applications,
            org.las.log.server.infrastructure.WhitelistReviewMapper entitlements,
            org.las.log.server.WhitelistEntitlementLifecycle lifecycle,
            org.las.log.server.BanPolicy bans) {
        return new org.las.log.server.MemberInvitationEntitlementOwner(
                mapper,
                entry,
                servers,
                acceptances,
                applications,
                entitlements,
                lifecycle,
                bans,
                time);
    }

    @Bean
    InvitationGrantService invitationGrantService(
            org.las.log.platform.entry.infrastructure.InvitationGrantMapper mapper,
            org.las.log.platform.visitor.VisitorResourceRegistry resources,
            org.las.log.platform.visitor.VisitorAssignmentService assignments) {
        return new InvitationGrantService(mapper, resources, assignments, time);
    }

    @Bean
    InvitationSecrets invitationSecrets(SecurityStateProperties keys) {
        return new InvitationSecrets(keys);
    }

    @Bean
    PlatformEntryService platformEntryService(
            EntryMapper mapper,
            SsoAccessObservationService access,
            SessionTokenCustody sessions,
            InvitationSecrets secrets,
            PlatformTransactionManager transactions,
            SsoAccessProperties policy,
            org.las.log.identity.bff.BffProperties bff,
            InvitationGrantService grants,
            org.las.log.identity.session.PasswordEvidenceCustody passwords,
            MemberInvitationOwner members) {
        if (!bff.enabled()
                || !policy.enabled()
                || !bff.issuer().toString().equals(policy.issuer())) {
            throw new IllegalStateException(
                    "Onboarding requires matching configured BFF/service-access issuer");
        }
        var service =
                new PlatformEntryService(
                        mapper,
                        access,
                        sessions,
                        secrets,
                        time,
                        transactions,
                        grants,
                        passwords,
                        members);
        service.pauseActivationForStartup();
        return service;
    }

    @Bean
    EntrySessionGuard entrySessionGuard(
            SsoAccessObservationService access,
            SessionTokenCustody sessions,
            org.las.log.identity.bff.BrowserSessionAccess browserSession,
            EntryMapper mapper,
            SsoAccessProperties policy) {
        return new EntrySessionGuard(access, sessions, browserSession, mapper, policy.issuer());
    }
}
