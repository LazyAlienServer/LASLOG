package org.las.log.identity.bff;

import org.las.log.identity.access.*;
import org.las.log.identity.access.infrastructure.ReconciliationMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.*;
import org.springframework.transaction.PlatformTransactionManager;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "laslog.sso.reconciliation", name = "enabled", havingValue = "true")
@Import(SsoReconciliationStatusController.class)
public class SsoReconciliationConfiguration {
    @Bean
    org.las.log.platform.governance.ReadSsoReconciliationStatus reconciliationStatus(
            org.las.log.platform.entry.infrastructure.EntryMapper entry,
            org.las.log.identity.session.SessionTokenCustody sessions,
            SsoAccessObservationService access,
            SsoAccessProperties query,
            SsoReconciliationService service) {
        var authority =
                new org.las.log.platform.entry.BrowserLoginAuthority(
                        entry, sessions, access, query.issuer());
        return new org.las.log.platform.governance.ReadSsoReconciliationStatus(
                authority, entry, service);
    }

    private final org.las.log.time.TimeAuthority time;

    public SsoReconciliationConfiguration(org.las.log.time.TimeAuthority time) {
        this.time = time;
    }

    @Bean(initMethod = "start")
    SsoReconciliationService ssoReconciliationService(
            ReconciliationMapper mapper,
            SsoAccessObservationService access,
            SsoReconciliationProperties policy,
            SsoAccessProperties query,
            SsoQueryAdmission admission,
            PlatformTransactionManager transactions) {
        return new SsoReconciliationService(
                mapper, access, policy, query.issuer(), time, transactions);
    }

    @Bean
    SsoReconciliationScheduler ssoReconciliationScheduler(
            SsoReconciliationService service, SsoReconciliationProperties policy) {
        return new SsoReconciliationScheduler(service, policy);
    }
}
