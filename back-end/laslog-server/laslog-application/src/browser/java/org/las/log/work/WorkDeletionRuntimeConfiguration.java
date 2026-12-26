package org.las.log.work;

import java.time.*;
import org.las.log.authorization.ContentAccess;
import org.las.log.identity.access.SsoAccessProperties;
import org.las.log.identity.bff.BffProperties;
import org.las.log.identity.session.PasswordEvidenceCustody;
import org.las.log.platform.ContentCommandAudit;
import org.las.log.platform.deletion.SuppressionLedger;
import org.las.log.platform.governance.AuthorityRevision;
import org.las.log.platform.notification.NotificationPublisher;
import org.las.log.project.ProjectAuthority;
import org.las.log.server.ServerDeletionRuntimeConfiguration.LedgerConnection;
import org.las.log.time.TimeAuthority;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.*;
import org.springframework.context.annotation.*;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.transaction.PlatformTransactionManager;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(
        name = {"laslog.onboarding.enabled", "laslog.sso.enabled"},
        havingValue = "true")
@Import(WorkDeletionController.class)
public class WorkDeletionRuntimeConfiguration {
    @Bean
    WorkDeletionService workDeletion(
            ContentAccess access,
            WorkAuthority authority,
            ProjectAuthority projects,
            WorkMapper works,
            WorkDeletionMapper mapper,
            WorkCommands commands,
            ContentCommandAudit commandAudit,
            PasswordEvidenceCustody passwords) {
        return new WorkDeletionService(
                access, authority, projects, works, mapper, commands, commandAudit, passwords);
    }

    @Bean
    WorkDeletionExecutor workDeletionExecutor(
            WorkDeletionMapper mapper,
            WorkMapper works,
            AuthorityRevision governance,
            NotificationPublisher entry,
            SuppressionLedger ledger,
            LedgerConnection connection,
            TimeAuthority time,
            SsoAccessProperties query,
            PlatformTransactionManager transactions) {
        return new WorkDeletionExecutor(
                mapper,
                works,
                governance,
                entry,
                ledger,
                connection.id(),
                time,
                query.issuer(),
                transactions);
    }

    @Bean
    PersonalWorkDeletionExecutor personalWorkDeletionExecutor(
            WorkDeletionMapper mapper,
            AuthorityRevision governance,
            SuppressionLedger ledger,
            LedgerConnection connection,
            TimeAuthority time,
            SsoAccessProperties query,
            PlatformTransactionManager transactions) {
        return new PersonalWorkDeletionExecutor(
                mapper, governance, ledger, connection.id(), time, query.issuer(), transactions);
    }

    @Bean
    Roots workDeletionScheduler(
            WorkDeletionExecutor works,
            PersonalWorkDeletionExecutor principals,
            BffProperties policy) {
        return new Roots(
                works, principals, policy.workerInterval(), Math.min(10, policy.workerBatch()));
    }

    public static final class Roots implements SmartLifecycle, DisposableBean {
        private final WorkDeletionExecutor works;
        private final PersonalWorkDeletionExecutor principals;
        private final Duration interval;
        private final int batch;
        private final ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        private volatile boolean running;

        Roots(
                WorkDeletionExecutor works,
                PersonalWorkDeletionExecutor principals,
                Duration interval,
                int batch) {
            this.works = works;
            this.principals = principals;
            this.interval = interval;
            this.batch = batch;
        }

        public void start() {
            if (running) return;
            scheduler.setPoolSize(1);
            scheduler.setThreadNamePrefix("laslog-work-deletion-");
            scheduler.setWaitForTasksToCompleteOnShutdown(true);
            scheduler.initialize();
            running = true;
            scheduler.scheduleWithFixedDelay(
                    () -> {
                        try {
                            works.runBatch(batch);
                            principals.replayTrustedMarkers();
                            principals.runBatch(batch);
                        } catch (RuntimeException unavailable) {
                            org.slf4j.LoggerFactory.getLogger(Roots.class)
                                    .warn(
                                            "Work deletion pending; suppression or cleanup unavailable");
                        }
                    },
                    Instant.now().plus(interval),
                    interval);
        }

        public void stop() {
            running = false;
            scheduler.shutdown();
        }

        public boolean isRunning() {
            return running;
        }

        public void destroy() {
            stop();
        }
    }
}
