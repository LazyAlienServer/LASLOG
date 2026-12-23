package org.las.log.server;

import java.time.*;
import java.util.UUID;
import org.las.log.platform.deletion.*;
import org.las.log.server.infrastructure.*;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.*;
import org.springframework.core.env.Environment;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "laslog.onboarding", name = "enabled", havingValue = "true")
@Import(ServerDeletionController.class)
public class ServerDeletionRuntimeConfiguration {
    private final org.las.log.time.TimeAuthority time;

    public ServerDeletionRuntimeConfiguration(org.las.log.time.TimeAuthority time) {
        this.time = time;
    }

    @Bean(destroyMethod = "close")
    LedgerConnection independentSuppressionLedger(Environment environment) {
        return new LedgerConnection(environment);
    }

    @Bean
    SuppressionLedger suppressionLedger(LedgerConnection ledger) {
        return ledger.client;
    }

    @Bean
    SuppressionReplay suppressionReplay(
            SuppressionLedger ledger,
            LedgerConnection connection,
            org.las.log.platform.deletion.infrastructure.SuppressionReplayMapper mapper,
            org.las.log.platform.governance.infrastructure.GovernanceMapper governance,
            org.springframework.transaction.PlatformTransactionManager transactions,
            java.util.List<SuppressionReplay.Owner> owners) {
        return new SuppressionReplay(
                ledger, connection.id(), mapper, governance, transactions, owners);
    }

    @Bean
    ServerDeletionService serverDeletion(
            ServerDeletionMapper mapper,
            org.las.log.platform.retention.BusinessTextMetadata metadata,
            ServerMapper servers,
            ServerLifecycleMapper lifecycle,
            org.las.log.platform.PlatformMutation entry,
            org.las.log.authorization.AuthorizationSubjects facts,
            org.las.log.identity.access.SsoAccessObservationService access,
            org.las.log.identity.session.SessionTokenCustody sessions,
            org.las.log.identity.session.PasswordEvidenceCustody passwords,
            org.las.log.identity.access.SsoAccessProperties query,
            org.springframework.transaction.PlatformTransactionManager transactions) {
        return new ServerDeletionService(
                mapper,
                metadata,
                servers,
                lifecycle,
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
    ServerDeletionExecutor serverDeletionExecutor(
            ServerDeletionMapper mapper,
            org.las.log.platform.governance.infrastructure.GovernanceMapper governance,
            org.las.log.platform.notification.NotificationPublisher entry,
            LedgerConnection ledger,
            org.las.log.identity.access.SsoAccessProperties query,
            org.springframework.transaction.PlatformTransactionManager transactions) {
        return new ServerDeletionExecutor(
                mapper,
                governance,
                entry,
                ledger.client,
                ledger.id,
                query.issuer(),
                time,
                transactions);
    }

    @Bean
    SmartInitializingSingleton suppressionStartup(
            SuppressionReplay replay,
            LedgerConnection ledger,
            org.springframework.jdbc.core.simple.JdbcClient business,
            Environment environment,
            org.las.log.platform.retention.SharedRetentionService retention,
            org.las.log.work.WorkAttributionService attributions,
            org.las.log.work.WorkStorageRecovery recovery,
            org.las.log.work.ContentFileMaintenance files,
            org.las.log.work.PersonalWorkDeletionExecutor personalRoots,
            org.las.log.announcement.AnnouncementMaintenance announcements,
            org.las.log.poll.PollMaintenance polls,
            org.las.log.platform.entry.PlatformEntryService entry) {
        return () -> {
            if (!environment.getProperty("laslog.onboarding.enabled", Boolean.class, false)
                    || !environment.getProperty("laslog.sso.enabled", Boolean.class, false))
                throw new IllegalStateException(
                        "Deletion requires explicit BFF/onboarding runtime");
            if (business.sql("SELECT current_database()")
                    .query(String.class)
                    .single()
                    .equals(ledger.client.database()))
                throw new IllegalStateException(
                        "Suppression requires a distinct independently restored database");
            replay.reconcile();
            personalRoots.replayTrustedMarkers();
            int roots = 0;
            while (personalRoots.runBatch(10) > 0)
                if (++roots > 10000)
                    throw new IllegalStateException(
                            "Personal work suppression startup budget exceeded");
            replay.reconcile();
            announcements.startup();
            polls.startup();
            retention.reconcileStartup();
            // Set laslog.onboarding.restored-backup=true before opening a restored business
            // database.
            // The independently replayed ledger does not prove post-backup invitation cancellation
            // or application.
            // This closes only unverifiable pending attachments; ordinary restarts leave them
            // intact.
            if (environment.getProperty("laslog.onboarding.restored-backup", Boolean.class, false))
                entry.closeUnverifiedRestoredBundles();
            int passes = 0;
            while (attributions.expireDueBatch(100) > 0)
                if (++passes > 1000)
                    throw new IllegalStateException("Work consent expiry startup budget exceeded");
            try {
                recovery.reconcile();
                files.cleanup();
            } catch (org.las.log.api.ApiException storage) {
                if (storage.code() != org.las.log.api.ApiErrorCode.FILE_STORAGE_UNAVAILABLE)
                    throw storage;
                org.slf4j.LoggerFactory.getLogger(ServerDeletionRuntimeConfiguration.class)
                        .error("Private work storage unavailable; readiness remains down");
            }
            entry.resumeActivationAfterStartup();
        };
    }

    @Bean
    ServerDeletionScheduler serverDeletionScheduler(
            ServerDeletionExecutor executor, org.las.log.identity.bff.BffProperties policy) {
        return new ServerDeletionScheduler(
                executor, policy.workerInterval(), Math.min(10, policy.workerBatch()));
    }

    public static final class LedgerConnection implements AutoCloseable {
        private final com.zaxxer.hikari.HikariDataSource pool;
        final PostgresSuppressionLedger client;
        final UUID id;

        LedgerConnection(Environment environment) {
            if (!environment.getProperty("laslog.server-deletion.enabled", Boolean.class, false))
                throw new IllegalStateException(
                        "Onboarding requires explicit independent suppression and startup replay; disabling deletion cannot bypass recovery");
            String prefix = "laslog.server-deletion.ledger.";
            id = UUID.fromString(environment.getRequiredProperty(prefix + "id"));
            int timeout =
                    environment.getRequiredProperty(prefix + "timeout-seconds", Integer.class);
            if (timeout < 1 || timeout > 30)
                throw new IllegalArgumentException("Finite ledger timeout required");
            var configuration = new com.zaxxer.hikari.HikariConfig();
            configuration.setJdbcUrl(environment.getRequiredProperty(prefix + "url"));
            configuration.setUsername(environment.getRequiredProperty(prefix + "username"));
            configuration.setPassword(environment.getRequiredProperty(prefix + "password"));
            configuration.setMaximumPoolSize(1);
            configuration.setMinimumIdle(0);
            configuration.setConnectionTimeout(timeout * 1000L);
            configuration.setValidationTimeout(Math.min(5000, timeout * 1000L));
            configuration.setInitializationFailTimeout(-1);
            configuration.setPoolName("laslog-independent-suppression");
            configuration.addDataSourceProperty("connectTimeout", timeout);
            configuration.addDataSourceProperty("socketTimeout", timeout);
            pool = new com.zaxxer.hikari.HikariDataSource(configuration);
            client = new PostgresSuppressionLedger(pool, id, timeout);
        }

        public UUID id() {
            return id;
        }

        @Override
        public void close() {
            pool.close();
        }
    }
}
