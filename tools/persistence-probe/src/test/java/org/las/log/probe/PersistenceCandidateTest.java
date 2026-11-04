package org.las.log.probe;

import static org.assertj.core.api.Assertions.*;
import static org.las.log.probe.ProbeModels.*;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;
import javax.sql.DataSource;
import org.apache.ibatis.session.SqlSessionFactory;
import org.apache.ibatis.session.LocalCacheScope;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(classes = ProbeApplication.class, properties = {
        "spring.main.web-application-type=none", "spring.flyway.locations=classpath:db/probe",
        "spring.jooq.sql-dialect=POSTGRES", "mybatis.mapper-locations=classpath:mappers/ProbeMapper.xml",
        "logging.level.org.jooq=WARN", "logging.level.org.las.log.probe.ProbeMapper=WARN"})
@Testcontainers
class PersistenceCandidateTest {
    private static final Instant NOW = Instant.parse("2026-10-08T00:00:00.123456Z");
    private static final UUID MEMBER=id(1), VISITOR=id(2), ADMIN=id(3), OUTSIDER=id(4), SUSPENDED=id(5), SERVER_ADMIN=id(6);
    @Container static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:18.4-alpine");
    @DynamicPropertySource static void properties(DynamicPropertyRegistry p) {
        p.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        p.add("spring.datasource.username", POSTGRES::getUsername);
        p.add("spring.datasource.password", POSTGRES::getPassword);
    }
    @Autowired JooqCandidate jooq;
    @Autowired MyBatisCandidate mybatis;
    @Autowired DataSource dataSource;
    @Autowired PlatformTransactionManager transactions;
    @Autowired SqlSessionFactory sessions;
    @Autowired ProbeMapper mapper;
    private JdbcClient jdbc;
    private TransactionTemplate tx;
    private ProbeOperations operations;
    static Stream<String> candidates() { return Stream.of("jooq", "mybatis"); }
    private Candidate candidate(String kind) { return kind.equals("jooq") ? jooq : mybatis; }

    @BeforeEach void fixture() {
        jdbc = JdbcClient.create(dataSource);
        tx = new TransactionTemplate(transactions);
        operations = new ProbeOperations(transactions);
        jdbc.sql("TRUNCATE probe.audit,probe.outbox,probe.redemptions,probe.invitations,probe.identity_links,"
                + "probe.applications,probe.server_admins,probe.project_members,probe.visitor_grants,"
                + "probe.projects,probe.principals CASCADE").update();
        for (int n=1;n<=6;n++) jdbc.sql("INSERT INTO probe.principals VALUES (:id,:member,:admin,:suspended)")
                .param("id",id(n)).param("member",n==1||n==3||n==5||n==6)
                .param("admin",n==3||n==5).param("suspended",n==5).update();
        project(101,"Public", "MEMBER_VISIBLE", "ACTIVE",true,null,1);
        project(102,"Private admitted", "PROJECT_PRIVATE", "ACTIVE",true,null,2);
        project(103,"Private closed", "PROJECT_PRIVATE", "ACTIVE",false,null,3);
        project(104,"Archived", "MEMBER_VISIBLE", "ARCHIVED",true,null,1);
        project(105,"Expired", "MEMBER_VISIBLE", "ACTIVE",true,NOW,5);
        project(106,"Suspended", "MEMBER_VISIBLE", "SUSPENDED",true,null,6);
        jdbc.sql("INSERT INTO probe.project_members VALUES (:project,:actor,true)")
                .param("project",id(102)).param("actor",MEMBER).update();
        grant(102,NOW.plusSeconds(60)); grant(103,NOW.plusSeconds(60)); grant(104,NOW); grant(105,NOW.plusSeconds(60));
        for (int n=1;n<=3;n++) jdbc.sql("INSERT INTO probe.applications VALUES (:id,:server,:actor,'SUBMITTED',"
                        + "'statement',NULL,'restricted-not-for-dto')")
                .param("id",id(200+n)).param("server",id(n==3?302:301))
                .param("actor",n==1?MEMBER:OUTSIDER).update();
        jdbc.sql("INSERT INTO probe.server_admins VALUES (:server,:actor,true)")
                .param("server",id(301)).param("actor",SERVER_ADMIN).update();
        jdbc.sql("INSERT INTO probe.invitations VALUES (:id,1,0,:expires)")
                .param("id",id(401)).param("expires",NOW.plusSeconds(60).atOffset(ZoneOffset.UTC)).update();
    }
    private void project(int id,String name,String visibility,String lifecycle,boolean admission,Instant expiry,int time) {
        jdbc.sql("INSERT INTO probe.projects VALUES (:id,:name,CAST(:visibility AS probe.visibility),:state,"
                        + ":admission,9007199254740993,:changed,:expiry,CAST(:metadata AS jsonb))")
                .param("id",id(id)).param("name",name).param("visibility",visibility).param("state",lifecycle)
                .param("admission",admission).param("changed",NOW.plusSeconds(time).atOffset(ZoneOffset.UTC))
                .param("expiry",expiry==null?null:expiry.atOffset(ZoneOffset.UTC))
                .param("metadata","{\"kind\":\"fixture\",\"number\":7}").update();
    }
    private void grant(int project,Instant until) {
        jdbc.sql("INSERT INTO probe.visitor_grants VALUES (:id,:project,:actor,:until,false)")
                .param("id",UUID.randomUUID()).param("project",id(project)).param("actor",VISITOR)
                .param("until",until.atOffset(ZoneOffset.UTC)).update();
    }
    private ProjectQuery query(UUID actor) { return new ProjectQuery(actor,NOW,null,null,null,100); }

    @ParameterizedTest @MethodSource("candidates")
    void memberVisitorAdminUnknownAndSuspendedViewsApplyBothGatesBeforePaging(String kind) {
        var c=candidate(kind);
        assertThat(c.projects(query(MEMBER))).extracting(ProjectView::id).containsExactly(id(102),id(104),id(101));
        assertThat(c.projects(query(VISITOR))).extracting(ProjectView::id).containsExactly(id(102));
        assertThat(c.projects(query(ADMIN))).extracting(ProjectView::id).containsExactly(id(103),id(102),id(104),id(101));
        assertThat(c.projects(query(OUTSIDER))).isEmpty();
        assertThat(c.projects(query(SUSPENDED))).isEmpty();
        assertThat(c.projects(query(UUID.randomUUID()))).isEmpty();
        assertThat(c.projectCount(query(VISITOR))).isOne();
        assertThat(c.projectCount(query(SUSPENDED))).isZero();
        var active=new ProjectQuery(MEMBER,NOW,"ACTIVE",null,null,100);
        assertThat(c.projectCount(active)).isEqualTo(2);
        assertThat(c.projects(active)).hasSize(2);
    }

    @ParameterizedTest @MethodSource("candidates")
    void keysetTieBreakerAndCurrentGrantRevocationCannotLeakLaterPages(String kind) {
        var c=candidate(kind);
        List<UUID> ids=new ArrayList<>(); Position after=null;
        for (int n=0;n<4;n++) {
            var page=c.projects(new ProjectQuery(MEMBER,NOW,null,null,after,1));
            if(page.isEmpty()) break;
            ids.add(page.getFirst().id()); after=new Position(page.getFirst().changedAt(),page.getFirst().id());
        }
        assertThat(ids).containsExactly(id(102),id(104),id(101)).doesNotHaveDuplicates();
        var first=c.projects(query(VISITOR)).getFirst();
        jdbc.sql("UPDATE probe.visitor_grants SET revoked=true WHERE principal_id=:actor").param("actor",VISITOR).update();
        assertThat(c.projects(new ProjectQuery(VISITOR,NOW,null,null,new Position(first.changedAt(),first.id()),10))).isEmpty();
        assertThat(c.projectCount(query(VISITOR))).isZero();
    }

    @ParameterizedTest @MethodSource("candidates")
    void mappingPreservesUuidEnumNullUtcMicrosecondsJsonAndLargeVersion(String kind) {
        var record=candidate(kind).projects(query(VISITOR)).getFirst();
        assertThat(record.id()).isEqualTo(id(102));
        assertThat(record.visibility()).isEqualTo(Visibility.PROJECT_PRIVATE);
        assertThat(record.expiresAt()).isNull();
        assertThat(record.changedAt()).isEqualTo(NOW.plusSeconds(2));
        assertThat(record.version()).isEqualTo(9007199254740993L);
        assertThat(Long.toString(record.version())).isEqualTo("9007199254740993");
        var json=JsonMapper.builder().build().readTree(record.metadata());
        assertThat(json.get("kind").stringValue()).isEqualTo("fixture");
        assertThat(json.get("number").intValue()).isEqualTo(7);
        jdbc.sql("UPDATE probe.projects SET expires_at=:at WHERE id=:id")
                .param("at",NOW.plusSeconds(90).atOffset(ZoneOffset.UTC)).param("id",id(102)).update();
        assertThat(candidate(kind).projects(query(VISITOR)).getFirst().expiresAt()).isEqualTo(NOW.plusSeconds(90));
    }

    @ParameterizedTest @MethodSource("candidates")
    void filtersBindLiteralInputAndProjectionExecutesOneQueryWithoutRestrictedField(String kind) {
        var c=candidate(kind); var counter=(CountingDataSource)dataSource;
        String text="O'Reilly_%";
        jdbc.sql("UPDATE probe.projects SET name=:name WHERE id=:id").param("name",text).param("id",id(101)).update();
        counter.startCapture(); List<String> statements;
        try {
            assertThat(c.projects(new ProjectQuery(MEMBER,NOW,null,text,null,10))).extracting(ProjectView::id).containsExactly(id(101));
        } finally { statements=counter.endCapture(); }
        assertThat(statements).hasSize(1).allMatch(sql -> !sql.contains(text));
        assertThat(c.projects(new ProjectQuery(MEMBER,NOW,null,"' OR true --",null,100))).isEmpty();
        counter.startCapture();
        try { assertThat(c.applications(SERVER_ADMIN)).hasSize(2); }
        finally { statements=counter.endCapture(); }
        assertThat(statements).hasSize(1).allMatch(sql -> !sql.contains("restricted_evidence"));
        assertThat(c.applications(MEMBER)).extracting(ApplicationView::id).containsExactly(id(201));
        assertThat(c.applications(ADMIN)).hasSize(3);
        assertThat(c.applications(SUSPENDED)).isEmpty();
    }

    @ParameterizedTest @MethodSource("candidates")
    void overlappingGrantsDoNotDuplicateRowsAndRevokingOneStillAllowsRemainingGrant(String kind) {
        var c=candidate(kind);
        grant(102,NOW.plusSeconds(120));
        assertThat(c.projects(query(VISITOR))).extracting(ProjectView::id).containsExactly(id(102));
        assertThat(c.projectCount(query(VISITOR))).isOne();
        jdbc.sql("UPDATE probe.visitor_grants SET revoked=true WHERE principal_id=:actor AND project_id=:project "
                        + "AND valid_until=:at")
                .param("actor",VISITOR).param("project",id(102)).param("at",NOW.plusSeconds(60).atOffset(ZoneOffset.UTC)).update();
        assertThat(c.projectCount(query(VISITOR))).isOne();
        jdbc.sql("UPDATE probe.projects SET visitor_admission=false WHERE id=:project").param("project",id(102)).update();
        assertThat(c.projects(query(VISITOR))).isEmpty();
        assertThat(c.projectCount(query(VISITOR))).isZero();
    }

    @ParameterizedTest @MethodSource("candidates")
    void repeatedLockSelectActuallyReexecutesAfterJdbcWriteInsideSameTransaction(String kind) {
        var c=candidate(kind); var counter=(CountingDataSource)dataSource;
        List<String> statements;
        counter.startCapture();
        try {
            tx.executeWithoutResult(status -> {
                assertThat(c.lockInvitation(id(401)).capacity()).isOne();
                jdbc.sql("UPDATE probe.invitations SET capacity=2 WHERE id=:id").param("id",id(401)).update();
                assertThat(c.lockInvitation(id(401)).capacity()).isEqualTo(2);
            });
        } finally { statements=counter.endCapture(); }
        assertThat(statements.stream().filter(sql -> sql.toLowerCase().contains("for update"))).hasSize(2);
    }

    @ParameterizedTest @MethodSource("candidates")
    void finalInvitationPlaceHasOneWinnerAndCompletedRetryDoesNotConsumeAgain(String kind) throws Exception {
        var c=candidate(kind); var start=new CountDownLatch(1);
        try(var executor=Executors.newFixedThreadPool(2)) {
            var a=executor.submit(() -> { await(start); return operations.redeem(c,id(401),MEMBER,()->NOW,false); });
            var b=executor.submit(() -> { await(start); return operations.redeem(c,id(401),VISITOR,()->NOW,false); });
            start.countDown();
            assertThat(List.of(a.get(10,TimeUnit.SECONDS),b.get(10,TimeUnit.SECONDS))).containsExactlyInAnyOrder("CREATED","EXHAUSTED");
        }
        UUID winner=jdbc.sql("SELECT principal_id FROM probe.redemptions").query(UUID.class).single();
        assertThat(operations.redeem(c,id(401),winner,()->NOW,false)).isEqualTo("EXISTING");
        assertThat(count("redemptions")).isOne(); assertThat(count("audit")).isOne(); assertThat(count("outbox")).isOne();
    }

    @ParameterizedTest @MethodSource("candidates")
    void competingFirstClaimsEnforcePartialUniqueOwnerAndReturnOneInsert(String kind) throws Exception {
        var c=candidate(kind); var start=new CountDownLatch(1); UUID identity=UUID.randomUUID();
        try(var executor=Executors.newFixedThreadPool(2)) {
            var a=executor.submit(() -> { await(start); return operations.claim(c,identity,MEMBER); });
            var b=executor.submit(() -> { await(start); return operations.claim(c,identity,VISITOR); });
            start.countDown();
            assertThat(List.of(a.get(10,TimeUnit.SECONDS),b.get(10,TimeUnit.SECONDS))).containsExactlyInAnyOrder(true,false);
        }
        assertThat(count("identity_links")).isOne(); assertThat(count("audit")).isOne(); assertThat(count("outbox")).isOne();
        jdbc.sql("UPDATE probe.identity_links SET active=false").update();
        assertThat(operations.claim(c,identity,OUTSIDER)).isTrue();
        assertThat(count("identity_links")).isEqualTo(2);
    }

    @ParameterizedTest @MethodSource("candidates")
    void factAuditOutboxRollbackTogetherAndNextRetryWorks(String kind) {
        var c=candidate(kind);
        assertThatThrownBy(() -> operations.redeem(c,id(401),MEMBER,()->NOW,true)).isInstanceOf(IllegalStateException.class);
        assertThat(count("redemptions")).isZero(); assertThat(count("audit")).isZero(); assertThat(count("outbox")).isZero();
        assertThat(jdbc.sql("SELECT redeemed FROM probe.invitations").query(Integer.class).single()).isZero();
        assertThat(operations.redeem(c,id(401),MEMBER,()->NOW,false)).isEqualTo("CREATED");
    }

    @ParameterizedTest @MethodSource("candidates")
    void candidateAndPlainJdbcParticipateInSameSpringRollback(String kind) {
        var c=candidate(kind);
        assertThatThrownBy(() -> tx.executeWithoutResult(status -> {
            assertThat(c.rename(id(101),9007199254740993L,"changed")).isOne();
            jdbc.sql("INSERT INTO probe.audit VALUES (:id,'JDBC',:target)").param("id",UUID.randomUUID()).param("target",id(101)).update();
            c.outbox(id(101)); throw new IllegalStateException("rollback");
        })).isInstanceOf(IllegalStateException.class);
        assertThat(count("audit")).isZero(); assertThat(count("outbox")).isZero();
        assertThat(jdbc.sql("SELECT name FROM probe.projects WHERE id=:id").param("id",id(101)).query(String.class).single()).isEqualTo("Public");
    }

    @ParameterizedTest @MethodSource("candidates")
    void competingConditionalVersionUpdatesHaveOneWinner(String kind) throws Exception {
        var c=candidate(kind);var start=new CountDownLatch(1);
        try(var executor=Executors.newFixedThreadPool(2)) {
            var a=executor.submit(() -> { await(start); return tx.execute(s->c.rename(id(101),9007199254740993L,"A")); });
            var b=executor.submit(() -> { await(start); return tx.execute(s->c.rename(id(101),9007199254740993L,"B")); });
            start.countDown();
            assertThat(List.of(a.get(10,TimeUnit.SECONDS),b.get(10,TimeUnit.SECONDS))).containsExactlyInAnyOrder(1,0);
        }
        assertThat(jdbc.sql("SELECT version FROM probe.projects WHERE id=:id").param("id",id(101)).query(Long.class).single()).isEqualTo(9007199254740994L);
    }

    @ParameterizedTest @MethodSource("candidates")
    void skipLockedWorkersClaimDisjointPendingRows(String kind) throws Exception {
        var c=candidate(kind); for(int n=1;n<=3;n++) c.outbox(id(500+n));
        var locked=new CountDownLatch(1);var release=new CountDownLatch(1);
        try(var executor=Executors.newSingleThreadExecutor()) {
            var first=executor.submit(() -> tx.execute(status -> {
                var rows=c.lockPending(2);locked.countDown();await(release);
                rows.forEach(c::markClaimed);return rows;
            }));
            List<UUID> second;
            try {
                assertThat(locked.await(10,TimeUnit.SECONDS)).isTrue();
                second=tx.execute(status -> { var rows=c.lockPending(2);rows.forEach(c::markClaimed);return rows; });
                assertThat(second).hasSize(1);
            } finally { release.countDown(); }
            assertThat(first.get(10,TimeUnit.SECONDS)).hasSize(2).doesNotContainAnyElementsOf(second);
        }
        assertThat(jdbc.sql("SELECT count(*) FROM probe.outbox WHERE state='CLAIMED'").query(Long.class).single()).isEqualTo(3);
    }

    @ParameterizedTest @MethodSource("candidates")
    void deadlineAtEqualityRejectsWithoutMutation(String kind) {
        assertThat(operations.redeem(candidate(kind),id(401),MEMBER,()->NOW.plusSeconds(60),false)).isEqualTo("EXPIRED");
        assertThat(count("redemptions")).isZero(); assertThat(count("audit")).isZero();
    }

    @ParameterizedTest @MethodSource("candidates")
    void expiryIsRecheckedAfterActualDatabaseLockWait(String kind) throws Exception {
        var c=candidate(kind); var now=new AtomicReference<>(NOW); var requested=new CountDownLatch(1);
        try(var executor=Executors.newSingleThreadExecutor()) {
            AtomicReference<Future<String>> result=new AtomicReference<>();
            tx.executeWithoutResult(status -> {
                jdbc.sql("SELECT id FROM probe.invitations WHERE id=:id FOR UPDATE")
                        .param("id",id(401)).query(UUID.class).single();
                result.set(executor.submit(() -> {
                    requested.countDown(); return operations.redeem(c,id(401),MEMBER,now::get,false);
                }));
                await(requested);
                long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(10); boolean waiting=false;
                while(!waiting && System.nanoTime()<deadline) {
                    jdbc.sql("SELECT pg_stat_clear_snapshot()").query(Object.class).list();
                    waiting=jdbc.sql("""
                            SELECT EXISTS (SELECT 1 FROM pg_stat_activity
                              WHERE wait_event_type='Lock' AND pid<>pg_backend_pid()
                                AND lower(query) LIKE '%invitations%for update%')
                            """).query(Boolean.class).single();
                    if(!waiting) {
                        try { Thread.sleep(10); }
                        catch(InterruptedException e) {Thread.currentThread().interrupt();throw new IllegalStateException(e);}
                    }
                }
                assertThat(waiting).isTrue();
                now.set(NOW.plusSeconds(60));
            });
            assertThat(result.get().get(10,TimeUnit.SECONDS)).isEqualTo("EXPIRED");
        }
        assertThat(count("redemptions")).isZero();assertThat(count("audit")).isZero();assertThat(count("outbox")).isZero();
    }

    @Test void myBatisMapperSqlColumnDriftIsCaughtAtDatabaseExecutionNotMapperCompilation() {
        assertThat(sessions.getConfiguration().hasStatement(ProbeMapper.class.getName()+".brokenProjection")).isTrue();
        assertThatThrownBy(mapper::brokenProjection).isInstanceOf(org.springframework.jdbc.BadSqlGrammarException.class);
    }

    @Test void autoConfiguredMyBatisUsesExplicitTypesAndNoAuthorityCache() {
        var config=sessions.getConfiguration();
        assertThat(config.isCacheEnabled()).isFalse();
        assertThat(config.getLocalCacheScope()).isEqualTo(LocalCacheScope.STATEMENT);
        assertThat(config.getTypeHandlerRegistry().getTypeHandler(UUID.class)).isInstanceOf(UuidHandler.class);
        assertThat(config.getTypeHandlerRegistry().getTypeHandler(Instant.class)).isInstanceOf(InstantHandler.class);
    }
    private long count(String table) {
        if(!Set.of("audit","outbox","redemptions","identity_links").contains(table)) throw new IllegalArgumentException();
        return jdbc.sql("SELECT count(*) FROM probe."+table).query(Long.class).single();
    }
    private static UUID id(int n) { return new UUID(0,n); }
    private static void await(CountDownLatch latch) {
        try { if(!latch.await(10,TimeUnit.SECONDS)) throw new IllegalStateException("fixture timeout"); }
        catch(InterruptedException e) {Thread.currentThread().interrupt();throw new IllegalStateException(e);}
    }
}
