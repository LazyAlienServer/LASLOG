package org.las.log.time;

import static org.assertj.core.api.Assertions.*;
import java.time.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import org.junit.jupiter.api.*;
import org.las.log.LasLogApplication;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.*;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.*;

@SpringBootTest(classes=LasLogApplication.class)
@Testcontainers
class TimeAuthorityPostgresTest {
    @Container @ServiceConnection static final PostgreSQLContainer<?> PG=new PostgreSQLContainer<>("postgres:18.4-alpine");
    @Autowired JdbcClient jdbc;
    @Autowired PlatformTransactionManager transactions;
    AtomicReference<Instant> wall;AtomicLong nanos;TimeAuthority time;
    @BeforeEach void setup(){
        jdbc.sql("CREATE TABLE IF NOT EXISTS public.time_barrier_fixture(id integer PRIMARY KEY)").update();
        jdbc.sql("TRUNCATE public.time_barrier_fixture").update();
        wall=new AtomicReference<>(Instant.parse("2026-11-05T00:00:00Z"));nanos=new AtomicLong();
        time=new TimeAuthority(new Clock(){public Instant instant(){return wall.get();}public ZoneId getZone(){return ZoneOffset.UTC;}public Clock withZone(ZoneId zone){return this;}},nanos::get);
    }
    @Test void earliestDeadlineCrossedAtFinalSynchronizationRollsBack() {
        var tx=new TransactionTemplate(transactions);
        assertThatThrownBy(()->tx.execute(status->{
            time.before(wall.get().plusMillis(1003));
            time.before(wall.get().plusSeconds(20));
            jdbc.sql("INSERT INTO public.time_barrier_fixture VALUES(1)").update();
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization(){
                public int getOrder(){return Integer.MAX_VALUE-1;}
                public void beforeCommit(boolean readOnly){wall.updateAndGet(value->value.plusMillis(1003));}
            });return null;
        })).isInstanceOf(org.las.log.api.ApiException.class);
        assertThat(jdbc.sql("SELECT count(*) FROM public.time_barrier_fixture").query(Long.class).single()).isZero();
    }
    @Test void adjustmentWithinDeadlineDoesNotStopConcurrentProtectedCommit() throws Exception {
        var entered=new CountDownLatch(1);var release=new CountDownLatch(1);
        try(var pool=Executors.newFixedThreadPool(2)){
            var commit=pool.submit(()->new TransactionTemplate(transactions).execute(status->{
                time.before(wall.get().plusSeconds(5));jdbc.sql("INSERT INTO public.time_barrier_fixture VALUES(1)").update();
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization(){
                    public int getOrder(){return Integer.MAX_VALUE;}
                    public void beforeCommit(boolean readOnly){entered.countDown();try{if(!release.await(10,TimeUnit.SECONDS))throw new IllegalStateException();}catch(InterruptedException failure){throw new IllegalStateException(failure);}}
                });return null;
            }));
            assertThat(entered.await(10,TimeUnit.SECONDS)).isTrue();
            wall.updateAndGet(value->value.plusMillis(1003));
            pool.submit(()->new TransactionTemplate(transactions).executeWithoutResult(status->{
                time.before(wall.get().plusSeconds(5));
                jdbc.sql("INSERT INTO public.time_barrier_fixture VALUES(2)").update();
            })).get(5,TimeUnit.SECONDS);
            release.countDown();
            commit.get(10,TimeUnit.SECONDS);
            assertThat(jdbc.sql("SELECT count(*) FROM public.time_barrier_fixture").query(Long.class).single()).isEqualTo(2);
        }finally{release.countDown();}
    }
    @Test void requiresNewSuspendsOuterResourceAndInstallsItsOwnFinalBarrier(){
        var outer=new TransactionTemplate(transactions);var inner=new TransactionTemplate(transactions);
        inner.setPropagationBehavior(org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        assertThatThrownBy(()->outer.executeWithoutResult(status->{
            time.before(wall.get().plusMillis(1003));
            jdbc.sql("INSERT INTO public.time_barrier_fixture VALUES(1)").update();
            inner.executeWithoutResult(nested->{
                time.before(wall.get().plusSeconds(10));
                jdbc.sql("INSERT INTO public.time_barrier_fixture VALUES(2)").update();
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization(){
                    public int getOrder(){return Integer.MAX_VALUE-1;}
                    public void beforeCommit(boolean readOnly){wall.updateAndGet(value->value.plusMillis(1003));}
                });
            });
        })).isInstanceOf(org.las.log.api.ApiException.class);
        assertThat(jdbc.sql("SELECT id FROM public.time_barrier_fixture").query(Integer.class).list()).containsExactly(2);
    }
    @Test void deferredCommitRowWaitDoesNotBlockAnotherDeadlineCheck() throws Exception {
        jdbc.sql("CREATE TABLE IF NOT EXISTS public.time_commit_lock(id integer PRIMARY KEY,value integer NOT NULL)").update();jdbc.sql("INSERT INTO public.time_commit_lock VALUES(1,0) ON CONFLICT(id) DO UPDATE SET value=0").update();
        jdbc.sql("CREATE OR REPLACE FUNCTION public.time_deferred_wait() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN PERFORM value FROM public.time_commit_lock WHERE id=1 FOR UPDATE;RETURN NEW;END $$").update();
        jdbc.sql("CREATE CONSTRAINT TRIGGER time_deferred_wait AFTER INSERT ON public.time_barrier_fixture DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION public.time_deferred_wait()").update();
        try(var held=PG.createConnection("");var pool=Executors.newFixedThreadPool(2)){
            held.setAutoCommit(false);held.createStatement().executeQuery("SELECT * FROM public.time_commit_lock WHERE id=1 FOR UPDATE");
            var committing=pool.submit(()->new TransactionTemplate(transactions).execute(status->{time.before(wall.get().plusMillis(1003));jdbc.sql("INSERT INTO public.time_barrier_fixture VALUES(1)").update();return null;}));
            org.awaitility.Awaitility.await().atMost(Duration.ofSeconds(5)).until(()->jdbc.sql("SELECT EXISTS(SELECT 1 FROM pg_stat_activity WHERE wait_event_type='Lock' AND query='COMMIT')").query(Boolean.class).single());
            wall.updateAndGet(value->value.plusMillis(1003));
            var observed=wall.get();
            assertThat(pool.submit(time::instant).get(2,TimeUnit.SECONDS)).isEqualTo(observed);
            assertThatThrownBy(()->time.before(observed)).isInstanceOf(org.las.log.api.ApiException.class);
            held.commit();committing.get(5,TimeUnit.SECONDS);
            assertThat(jdbc.sql("SELECT count(*) FROM public.time_barrier_fixture").query(Long.class).single()).isOne();
        }finally{jdbc.sql("DROP TRIGGER time_deferred_wait ON public.time_barrier_fixture").update();jdbc.sql("DROP FUNCTION public.time_deferred_wait()").update();}
    }
}
