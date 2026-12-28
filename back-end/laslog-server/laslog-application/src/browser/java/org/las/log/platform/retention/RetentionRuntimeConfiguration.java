package org.las.log.platform.retention;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.*;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "laslog.onboarding", name = "enabled", havingValue = "true")
@Import({RetentionController.class, AuditTrailController.class})
public class RetentionRuntimeConfiguration {
    private final org.las.log.time.TimeAuthority time;

    public RetentionRuntimeConfiguration(org.las.log.time.TimeAuthority time) {
        this.time = time;
    }

    @Bean
    AuditExportService auditExportService(
            org.las.log.platform.retention.infrastructure.RetentionMapper mapper,
            org.las.log.platform.entry.infrastructure.EntryMapper entry,
            org.las.log.identity.access.SsoAccessObservationService access,
            org.las.log.identity.session.SessionTokenCustody sessions,
            org.las.log.identity.session.PasswordEvidenceCustody passwords,
            org.las.log.identity.access.SsoAccessProperties query,
            org.springframework.transaction.PlatformTransactionManager transactions) {
        return new AuditExportService(
                mapper, entry, access, sessions, passwords, time, query.issuer(), transactions);
    }

    @Bean
    AuditTrailRead auditTrailRead(
            org.las.log.authorization.ContentAccess access,
            org.las.log.platform.retention.infrastructure.AuditTrailMapper mapper,
            org.las.log.api.pagination.ProtectedCursor cursors) {
        return new AuditTrailRead(access, mapper, cursors, time);
    }

    @Bean
    RetentionScheduler retentionScheduler(
            SharedRetentionService service,
            org.las.log.identity.bff.BffProperties policy,
            org.las.log.poll.PollMaintenance polls,
            org.las.log.platform.entry.PlatformEntryService entry) {
        return new RetentionScheduler(
                service,
                policy.workerInterval(),
                Math.min(100, policy.workerBatch()),
                polls::reconcileOverdue,
                entry);
    }
}
