package org.las.log.platform.retention;

import java.time.Clock;
import org.springframework.context.annotation.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

@Configuration(proxyBeanMethods=false)
@ConditionalOnProperty(prefix="laslog.onboarding",name="enabled",havingValue="true")
@Import(RetentionController.class)
public class RetentionRuntimeConfiguration {
    @Bean AuditExportService auditExportService(org.las.log.platform.retention.infrastructure.RetentionMapper mapper,org.las.log.platform.entry.infrastructure.EntryMapper entry,
            org.las.log.identity.access.SsoAccessObservationService access,org.las.log.identity.session.SessionTokenCustody sessions,org.las.log.identity.session.PasswordEvidenceCustody passwords,
            org.las.log.identity.access.SsoAccessProperties query,org.springframework.transaction.PlatformTransactionManager transactions){return new AuditExportService(mapper,entry,access,sessions,passwords,Clock.systemUTC(),query.issuer(),transactions);}
    @Bean RetentionScheduler retentionScheduler(SharedRetentionService service,org.las.log.identity.bff.BffProperties policy){return new RetentionScheduler(service,policy.workerInterval(),Math.min(100,policy.workerBatch()));}
}
