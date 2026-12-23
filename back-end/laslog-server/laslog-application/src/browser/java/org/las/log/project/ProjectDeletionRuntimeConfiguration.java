package org.las.log.project;

import org.las.log.authorization.AuthorizationSubjects;
import org.las.log.identity.access.*;
import org.las.log.identity.session.*;
import org.las.log.platform.PlatformMutation;
import org.las.log.platform.deletion.SuppressionLedger;
import org.las.log.platform.governance.infrastructure.GovernanceMapper;
import org.las.log.platform.notification.NotificationPublisher;
import org.las.log.server.ServerDeletionRuntimeConfiguration.LedgerConnection;
import org.las.log.time.TimeAuthority;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.*;
import org.springframework.transaction.PlatformTransactionManager;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "laslog.onboarding", name = "enabled", havingValue = "true")
@Import(ProjectDeletionController.class)
public class ProjectDeletionRuntimeConfiguration {
    @Bean
    ProjectDeletionService projectDeletion(
            ProjectDeletionMapper deletions,
            ProjectMembershipMapper members,
            ProjectMapper projects,
            PlatformMutation entry,
            AuthorizationSubjects facts,
            SessionTokenCustody sessions,
            PasswordEvidenceCustody passwords,
            SsoAccessObservationService access,
            TimeAuthority time,
            SsoAccessProperties query) {
        return new ProjectDeletionService(
                deletions,
                members,
                projects,
                entry,
                facts,
                sessions,
                passwords,
                access,
                time,
                query.issuer());
    }

    // Existing suppressionStartup reconciles the one shared ledger and dispatches this actual Owner
    // before traffic.
    @Bean
    ProjectDeletionExecutor projectDeletionExecutor(
            ProjectDeletionMapper deletions,
            ProjectMembershipMapper members,
            GovernanceMapper governance,
            NotificationPublisher entry,
            SuppressionLedger ledger,
            LedgerConnection connection,
            SsoAccessProperties query,
            TimeAuthority time,
            PlatformTransactionManager transactions) {
        return new ProjectDeletionExecutor(
                deletions,
                members,
                governance,
                entry,
                ledger,
                connection.id(),
                query.issuer(),
                time,
                transactions);
    }

    @Bean
    ProjectDeletionScheduler projectDeletionScheduler(
            ProjectDeletionExecutor executor, org.las.log.identity.bff.BffProperties policy) {
        return new ProjectDeletionScheduler(
                executor, policy.workerInterval(), Math.min(10, policy.workerBatch()));
    }
}
