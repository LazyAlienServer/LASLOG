package org.las.log.server;

import java.time.*;
import java.util.UUID;
import org.las.log.platform.deletion.*;
import org.las.log.server.infrastructure.*;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.*;
import org.springframework.core.env.Environment;

@Configuration(proxyBeanMethods=false)
@ConditionalOnProperty(prefix="laslog.onboarding",name="enabled",havingValue="true")
@Import(ServerDeletionController.class)
public class ServerDeletionRuntimeConfiguration {
    @Bean(destroyMethod="close") LedgerConnection independentSuppressionLedger(Environment environment){return new LedgerConnection(environment);}
    @Bean ServerDeletionService serverDeletion(ServerDeletionMapper mapper,ServerMapper servers,ServerLifecycleMapper lifecycle,org.las.log.platform.entry.infrastructure.EntryMapper entry,
            org.las.log.authorization.infrastructure.AuthorizationFactsMapper facts,org.las.log.identity.access.SsoAccessObservationService access,org.las.log.identity.session.SessionTokenCustody sessions,
            org.las.log.identity.session.PasswordEvidenceCustody passwords,org.las.log.identity.access.SsoAccessProperties query,org.springframework.transaction.PlatformTransactionManager transactions){return new ServerDeletionService(mapper,servers,lifecycle,entry,facts,access,sessions,passwords,Clock.systemUTC(),query.issuer(),transactions);}
    @Bean ServerDeletionExecutor serverDeletionExecutor(ServerDeletionMapper mapper,org.las.log.platform.governance.infrastructure.GovernanceMapper governance,org.las.log.platform.entry.infrastructure.EntryMapper entry,LedgerConnection ledger,
            org.las.log.identity.access.SsoAccessProperties query,org.springframework.transaction.PlatformTransactionManager transactions){return new ServerDeletionExecutor(mapper,governance,entry,ledger.client,ledger.id,query.issuer(),Clock.systemUTC(),transactions);}
    @Bean SmartInitializingSingleton suppressionStartup(ServerDeletionExecutor executor,LedgerConnection ledger,org.springframework.jdbc.core.simple.JdbcClient business,Environment environment,org.las.log.platform.retention.SharedRetentionService retention){return ()->{
        if(!environment.getProperty("laslog.onboarding.enabled",Boolean.class,false) || !environment.getProperty("laslog.bff.enabled",Boolean.class,false))throw new IllegalStateException("Deletion requires explicit BFF/onboarding runtime");
        if(business.sql("SELECT current_database()").query(String.class).single().equals(ledger.client.database()))throw new IllegalStateException("Suppression requires a distinct independently restored database");executor.reconcile();retention.reconcileStartup();
    };}
    @Bean ServerDeletionScheduler serverDeletionScheduler(ServerDeletionExecutor executor,org.las.log.identity.bff.BffProperties policy){return new ServerDeletionScheduler(executor,policy.workerInterval(),Math.min(10,policy.workerBatch()));}
    public static final class LedgerConnection implements AutoCloseable {
        private final com.zaxxer.hikari.HikariDataSource pool;final PostgresSuppressionLedger client;final UUID id;
        LedgerConnection(Environment environment){if(!environment.getProperty("laslog.server-deletion.enabled",Boolean.class,false))throw new IllegalStateException("Onboarding requires explicit independent suppression and startup replay; disabling deletion cannot bypass recovery");String prefix="laslog.server-deletion.ledger.";id=UUID.fromString(environment.getRequiredProperty(prefix+"id"));int timeout=environment.getRequiredProperty(prefix+"timeout-seconds",Integer.class);if(timeout<1 || timeout>30)throw new IllegalArgumentException("Finite ledger timeout required");
            var configuration=new com.zaxxer.hikari.HikariConfig();configuration.setJdbcUrl(environment.getRequiredProperty(prefix+"url"));configuration.setUsername(environment.getRequiredProperty(prefix+"username"));configuration.setPassword(environment.getRequiredProperty(prefix+"password"));configuration.setMaximumPoolSize(1);configuration.setMinimumIdle(0);configuration.setConnectionTimeout(timeout*1000L);configuration.setValidationTimeout(Math.min(5000,timeout*1000L));configuration.setInitializationFailTimeout(-1);configuration.setPoolName("laslog-independent-suppression");configuration.addDataSourceProperty("connectTimeout",timeout);configuration.addDataSourceProperty("socketTimeout",timeout);pool=new com.zaxxer.hikari.HikariDataSource(configuration);client=new PostgresSuppressionLedger(pool,id,timeout);
        }
        @Override public void close(){pool.close();}
    }
}
