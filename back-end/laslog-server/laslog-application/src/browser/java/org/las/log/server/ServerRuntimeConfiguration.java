package org.las.log.server;

import org.las.log.authorization.AuthorizationSubjects;
import org.las.log.identity.access.*;
import org.las.log.identity.session.*;
import org.las.log.platform.PlatformMutation;
import org.las.log.server.infrastructure.ServerMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.*;
import org.springframework.transaction.PlatformTransactionManager;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "laslog.onboarding", name = "enabled", havingValue = "true")
@Import(ServerController.class)
public class ServerRuntimeConfiguration {
    private final org.las.log.time.TimeAuthority time;

    public ServerRuntimeConfiguration(org.las.log.time.TimeAuthority time) {
        this.time = time;
    }

    @Bean
    WhitelistReminderScheduler whitelistReminderScheduler(
            WhitelistReminderService service, org.las.log.identity.bff.BffProperties policy) {
        return new WhitelistReminderScheduler(
                service, policy.workerInterval(), Math.min(100, policy.workerBatch()));
    }

    @Bean
    ServerLifecycleService serverLifecycle(
            org.las.log.server.infrastructure.ServerLifecycleMapper mapper,
            org.las.log.gateway.execution.GameExecutionQuery executions,
            org.las.log.platform.retention.BusinessTextMetadata metadata,
            ServerMapper servers,
            org.las.log.server.infrastructure.WhitelistApplicationMapper applications,
            WhitelistApplicationLifecycle applicationLifecycle,
            ServerAuthority authority,
            PlatformMutation entry,
            AuthorizationSubjects facts,
            SsoAccessObservationService access,
            SessionTokenCustody sessions,
            PasswordEvidenceCustody passwords,
            SsoAccessProperties query,
            PlatformTransactionManager transactions) {
        return new ServerLifecycleService(
                mapper,
                executions,
                metadata,
                servers,
                applications,
                applicationLifecycle,
                authority,
                entry,
                facts,
                access,
                sessions,
                passwords,
                time,
                query.issuer(),
                transactions);
    }

    @Bean
    ServerAuthority serverAuthority(ServerMapper mapper) {
        return new ServerAuthority(mapper, time);
    }

    @Bean
    ServerManagementService serverManagement(
            ServerMapper mapper,
            PlatformMutation entry,
            AuthorizationSubjects facts,
            ServerAuthority authority,
            ServerAssignmentLifecycle lifecycle,
            SsoAccessObservationService access,
            SessionTokenCustody sessions,
            PasswordEvidenceCustody passwords,
            SsoAccessProperties query,
            PlatformTransactionManager transactions) {
        return new ServerManagementService(
                mapper,
                entry,
                facts,
                authority,
                lifecycle,
                access,
                sessions,
                passwords,
                time,
                query.issuer(),
                transactions);
    }

    @Bean
    ServerQueueService serverQueues(
            ServerMapper servers,
            org.las.log.server.infrastructure.ServerQueueMapper queues,
            PlatformMutation entry,
            AuthorizationSubjects facts,
            SessionTokenCustody sessions,
            SsoAccessObservationService access,
            SsoAccessProperties query,
            org.las.log.platform.retention.BusinessTextMetadata metadata,
            org.las.log.api.pagination.ProtectedCursor cursors) {
        return new ServerQueueService(
                servers,
                queues,
                entry,
                facts,
                sessions,
                access,
                query.issuer(),
                new org.las.log.platform.retention.BusinessTextProjection(metadata, time),
                cursors,
                time);
    }

    @Bean
    ServerRoleExpiryScheduler serverRoleExpiry(
            ServerAssignmentLifecycle lifecycle, org.las.log.identity.bff.BffProperties policy) {
        return new ServerRoleExpiryScheduler(
                lifecycle, policy.workerInterval(), Math.min(100, policy.workerBatch()));
    }
}
