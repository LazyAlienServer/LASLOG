package org.las.log.platform.visitor;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "laslog.onboarding", name = "enabled", havingValue = "true")
@Import(VisitorController.class)
public class VisitorRuntimeConfiguration {
    private final org.las.log.time.TimeAuthority time;

    public VisitorRuntimeConfiguration(org.las.log.time.TimeAuthority time) {
        this.time = time;
    }

    @Bean
    VisitorResourceRegistry visitorResources(
            org.las.log.platform.visitor.infrastructure.VisitorMapper mapper,
            org.springframework.beans.factory.ObjectProvider<VisitorResourceOwner> owners) {
        return new VisitorResourceRegistry(mapper, owners.orderedStream().toList());
    }

    @Bean
    VisitorAssignmentService visitorAssignments(
            org.las.log.platform.visitor.infrastructure.VisitorMapper mapper,
            org.las.log.gateway.execution.GameExecutionQuery executions,
            org.las.log.platform.entry.infrastructure.EntryMapper entry,
            org.las.log.platform.governance.infrastructure.GovernanceMapper governance,
            VisitorResourceRegistry resources,
            org.las.log.identity.access.SsoAccessObservationService access,
            org.las.log.identity.session.SessionTokenCustody sessions,
            org.las.log.identity.session.PasswordEvidenceCustody passwords,
            org.las.log.identity.bff.BffProperties bff,
            org.springframework.transaction.PlatformTransactionManager transactions) {
        return new VisitorAssignmentService(
                mapper,
                executions,
                entry,
                governance,
                resources,
                access,
                sessions,
                passwords,
                time,
                bff.issuer().toString(),
                transactions);
    }

    @Bean
    VisitorExpiryScheduler visitorExpiry(
            VisitorAssignmentService service,
            org.las.log.identity.bff.BffProperties bff,
            org.springframework.core.env.Environment environment) {
        var bounds =
                org.las.log.server.AccessExpiryScheduling.resolve(
                        environment,
                        "visitor",
                        bff.workerInterval(),
                        Math.min(100, bff.workerBatch()));
        return new VisitorExpiryScheduler(service, bounds.interval(), bounds.batch());
    }
}
