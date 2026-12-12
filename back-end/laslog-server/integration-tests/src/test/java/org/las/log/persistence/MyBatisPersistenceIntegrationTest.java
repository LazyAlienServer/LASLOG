package org.las.log.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import javax.sql.DataSource;
import org.apache.ibatis.logging.nologging.NoLoggingImpl;
import org.apache.ibatis.session.LocalCacheScope;
import org.apache.ibatis.session.SqlSessionFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.las.log.persistence.mybatis.UtcInstantTypeHandler;
import org.las.log.persistence.mybatis.UuidTypeHandler;
import org.mybatis.spring.mapper.MapperFactoryBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest
@Import(MyBatisPersistenceIntegrationTest.FixtureConfiguration.class)
@Testcontainers(disabledWithoutDocker = true)
class MyBatisPersistenceIntegrationTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:18.4-alpine");

    @Autowired MyBatisFixtureMapper mapper;
    @Autowired SqlSessionFactory factory;
    @Autowired JdbcClient jdbc;
    @Autowired DataSource source;
    @Autowired PlatformTransactionManager transactions;

    private static final Instant AT = Instant.parse("2026-10-09T00:00:00.123456Z");
    private static final long VERSION = 9007199254740993L;
    private TransactionTemplate tx;

    @BeforeEach
    void fixture() {
        tx = new TransactionTemplate(transactions);
        jdbc.sql("""
                CREATE TABLE IF NOT EXISTS laslog.mybatis_fixture (
                    id uuid PRIMARY KEY, changed_at timestamptz NOT NULL, expires_at timestamptz,
                    version bigint NOT NULL, state text NOT NULL CHECK (state IN ('ACTIVE','ENDED')), note text NOT NULL)
                """).update();
        jdbc.sql("TRUNCATE laslog.mybatis_fixture").update();
    }

    @Test
    void applicationUsesSharedDataSourceAndExplicitNonCachingTypeConfiguration() {
        var configuration = factory.getConfiguration();
        assertThat(configuration.getEnvironment().getDataSource()).isSameAs(source);
        assertThat(configuration.isCacheEnabled()).isFalse();
        assertThat(configuration.getLocalCacheScope()).isEqualTo(LocalCacheScope.STATEMENT);
        assertThat(configuration.getLogImpl()).isEqualTo(NoLoggingImpl.class);
        assertThat(configuration.getTypeHandlerRegistry().getTypeHandler(UUID.class)).isInstanceOf(UuidTypeHandler.class);
        assertThat(configuration.getTypeHandlerRegistry().getTypeHandler(Instant.class)).isInstanceOf(UtcInstantTypeHandler.class);
    }

    @Test
    void constructorMappingPreservesUuidUtcNullEnumAndLargeVersionWithBoundText() {
        var first = row(null);
        var second = row(AT.plusSeconds(60));
        tx.executeWithoutResult(status -> {
            assertThat(mapper.insert(first)).isOne();
            assertThat(mapper.insert(second)).isOne();
        });
        assertThat(mapper.find(first.id())).isEqualTo(first);
        assertThat(mapper.find(second.id())).isEqualTo(second);
        assertThat(Long.toString(mapper.find(first.id()).version())).isEqualTo("9007199254740993");
        assertThat(mapper.find(UUID.randomUUID())).isNull();
    }

    @Test
    void mapperAndJdbcChangesRollbackInSameSpringTransaction() {
        var row = row(null);
        assertThatThrownBy(() -> tx.executeWithoutResult(status -> {
            mapper.insert(row);
            assertThat(jdbc.sql("UPDATE laslog.mybatis_fixture SET version=version+1 WHERE id=:id")
                    .param("id", row.id()).update()).isOne();
            throw new IllegalStateException("fixture rollback");
        })).isInstanceOf(IllegalStateException.class);
        assertThat(mapper.find(row.id())).isNull();
    }

    @Test
    void returningMutationIsNotCachedAndRollsBackWithItsTransaction() {
        var row = row(null);
        assertThatThrownBy(() -> tx.executeWithoutResult(status -> {
            assertThat(mapper.insertReturning(row)).isEqualTo(row.id());
            throw new IllegalStateException("fixture rollback");
        })).isInstanceOf(IllegalStateException.class);
        assertThat(mapper.find(row.id())).isNull();
        UUID inserted = tx.execute(status -> mapper.insertReturning(row));
        assertThat(inserted).isEqualTo(row.id());
        assertThat(mapper.find(row.id())).isEqualTo(row);
    }

    @Test
    void repeatedLockReadsObserveJdbcChangesInsideCurrentTransaction() {
        var row = row(null);
        tx.executeWithoutResult(status -> mapper.insert(row));
        tx.executeWithoutResult(status -> {
            assertThat(mapper.lock(row.id()).version()).isEqualTo(VERSION);
            jdbc.sql("UPDATE laslog.mybatis_fixture SET version=version+1 WHERE id=:id")
                    .param("id", row.id()).update();
            assertThat(mapper.lock(row.id()).version()).isEqualTo(VERSION + 1);
        });
    }

    @Test
    void competingVersionedUpdatesHaveOneDatabaseWinner() throws Exception {
        var row = row(null);
        tx.executeWithoutResult(status -> mapper.insert(row));
        var start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> { await(start); return tx.execute(s -> mapper.update(row.id(), VERSION, "A")); });
            var second = executor.submit(() -> { await(start); return tx.execute(s -> mapper.update(row.id(), VERSION, "B")); });
            start.countDown();
            assertThat(List.of(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(1, 0);
        }
        assertThat(mapper.find(row.id()).version()).isEqualTo(VERSION + 1);
    }

    private static MyBatisFixtureMapper.Row row(Instant expiry) {
        return new MyBatisFixtureMapper.Row(UUID.randomUUID(), AT, expiry, VERSION,
                MyBatisFixtureMapper.State.ACTIVE, "O'Reilly_% ' OR true --");
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(10, TimeUnit.SECONDS)) throw new IllegalStateException("fixture timeout");
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(exception);
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class FixtureConfiguration {
        @Bean
        MapperFactoryBean<MyBatisFixtureMapper> myBatisFixtureMapper(SqlSessionFactory factory) {
            var bean = new MapperFactoryBean<>(MyBatisFixtureMapper.class);
            bean.setSqlSessionFactory(factory);
            return bean;
        }
    }
}
