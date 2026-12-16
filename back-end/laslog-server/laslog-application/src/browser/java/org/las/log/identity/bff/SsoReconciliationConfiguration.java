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
