package org.las.log.time;

import static org.assertj.core.api.Assertions.*;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.las.log.LasLogApplication;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.*;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.*;

@SpringBootTest(classes=LasLogApplication.class)
@Testcontainers
class TimeProofGenerationUpgradeTest {
    @Container @ServiceConnection static final PostgreSQLContainer<?> PG=new PostgreSQLContainer<>("postgres:18.4-alpine");
    @Autowired JdbcClient jdbc;@Autowired TimeProofMapper mapper;@Autowired org.springframework.transaction.PlatformTransactionManager transactions;
    @Test void actualV45UpgradePreservesConnectionCommandClosureAndHighWaterWhileOldProofsStayUnusable()throws Exception{
        String database="time_upgrade_"+UUID.randomUUID().toString().replace("-","");
        try(var c=PG.createConnection("")){c.createStatement().execute("CREATE DATABASE "+database);}
        String url="jdbc:postgresql://"+PG.getHost()+":"+PG.getMappedPort(5432)+"/"+database;
        try {
            org.flywaydb.core.Flyway.configure().dataSource(url,PG.getUsername(),PG.getPassword()).target("45").load().migrate();
            var data=new DriverManagerDataSource(url,PG.getUsername(),PG.getPassword());var db=JdbcClient.create(data);
            UUID gateway=UUID.randomUUID(),handle=UUID.randomUUID(),attempt=UUID.randomUUID(),connection=UUID.randomUUID(),target=UUID.randomUUID(),transfer=UUID.randomUUID(),decision=UUID.randomUUID(),command=UUID.randomUUID();
            db.sql("INSERT INTO laslog.gateway_service_principals VALUES(:g,'Upgrade','ACTIVE',0,1,'fixture',repeat('a',64),now(),now(),NULL)").param("g",gateway).update();
            db.sql("INSERT INTO laslog.managed_servers(server_id,name,state,application_intake,revision,rules_version,created_at,updated_at) VALUES(:s,'Upgrade','ACTIVE','PAUSED',0,0,now(),now())").param("s",target).update();
            db.sql("INSERT INTO laslog.gateway_native_connections VALUES(:g,:h,now(),NULL,NULL)").param("g",gateway).param("h",handle).update();
            db.sql("INSERT INTO laslog.gateway_login_attempts(attempt_id,gateway_id,native_handle,operation_id,fingerprint,exact_name,name_key,client_protocol,effective_protocol,uuid_source,state,routing_method,issued_at,expires_at) VALUES(:a,:g,:h,:op,repeat('a',64),'Upgrade','upgrade',758,758,'ABSENT','ROUTING','LEGACY_NAME',now(),now()+interval '5 minutes')").param("a",attempt).param("g",gateway).param("h",handle).param("op",UUID.randomUUID()).update();
            UUID principal=UUID.randomUUID();db.sql("INSERT INTO laslog.platform_principals(principal_id,issuer,subject,terminal) VALUES(:p,'https://auth.example',:s,false)").param("p",principal).param("s",UUID.randomUUID()).update();
            db.sql("INSERT INTO laslog.gateway_game_connections(connection_id,gateway_id,native_handle,attempt_id,operation_id,fingerprint,mode,effective_uuid,exact_name,confirmation_requirement,state,state_version,created_at,expires_at,principal_id) VALUES(:c,:g,:h,:a,:op,repeat('b',64),'OFFLINE',:u,'Upgrade','BIND_IDENTITY','AWAITING_CONFIRMATION',1,now(),now()+interval '10 minutes',:p)").param("c",connection).param("g",gateway).param("h",handle).param("a",attempt).param("op",UUID.randomUUID()).param("u",UUID.randomUUID()).param("p",principal).update();
            UUID link=UUID.randomUUID(),identity=UUID.randomUUID(),challenge=UUID.randomUUID();
            db.sql("INSERT INTO laslog.platform_profiles(principal_id,member,revision,entered_at) VALUES(:p,true,0,now())").param("p",principal).update();
            db.sql("INSERT INTO laslog.minecraft_identity_links(link_id,mode,identity_uuid,principal_id,created_at,ended_at,state) VALUES(:l,'OFFLINE',:u,:p,now(),NULL,'ACTIVE')").param("l",link).param("u",identity).param("p",principal).update();
            db.sql("INSERT INTO laslog.minecraft_binding_challenges(challenge_id,gateway_id,native_handle,connection_id,operation_id,purpose,mode,exact_name,created_at,expires_at,digest_key_id,secret_digest,state) VALUES(:id,:g,:h,:c,:op,'BIND_IDENTITY','OFFLINE','Upgrade',now(),now()+interval '5 minutes','fixture',repeat('d',64),'PENDING')").param("id",challenge).param("g",gateway).param("h",handle).param("c",connection).param("op",UUID.randomUUID()).update();
            db.sql("UPDATE laslog.gateway_game_connections SET state='IDENTITY_CONFIRMED',state_version=2,link_id=:l,principal_id=:p,confirmed_at=now(),confirmed_sso_epoch='fixture' WHERE connection_id=:c").param("l",link).param("p",principal).param("c",connection).update();
            UUID closedHandle=UUID.randomUUID();db.sql("INSERT INTO laslog.gateway_physical_closures VALUES(:g,:h,now())").param("g",gateway).param("h",closedHandle).update();
            db.sql("INSERT INTO laslog.gateway_admission_operation_keys VALUES(:g,:t,:c,1,:s,:d)").param("g",gateway).param("t",transfer).param("c",connection).param("s",target).param("d",decision).update();
            db.sql("INSERT INTO laslog.gateway_admission_decisions VALUES(:g,:t,:c,1,:s,:d,'ALLOW',NULL,repeat('c',64),now(),now()+interval '30 seconds',0)").param("g",gateway).param("t",transfer).param("c",connection).param("s",target).param("d",decision).update();
            db.sql("INSERT INTO laslog.gateway_execution_heads VALUES(:c,:g,:h,1)").param("c",connection).param("g",gateway).param("h",handle).update();
            db.sql("INSERT INTO laslog.gateway_execution_commands(command_id,gateway_id,connection_id,native_handle,execution_version,action,reason_code,source_type,source_id,created_at,state) VALUES(:id,:g,:c,:h,1,'END_CONNECTION','FIXTURE','LINK',:source,now(),'PENDING')").param("id",command).param("g",gateway).param("c",connection).param("h",handle).param("source",UUID.randomUUID()).update();
            db.sql("UPDATE laslog.gateway_login_clock SET high_water_at='2030-01-01T00:00:00Z'").update();
            var before=db.sql("SELECT (SELECT row_to_json(c)::text FROM laslog.gateway_game_connections c WHERE connection_id=:c)||(SELECT row_to_json(x)::text FROM laslog.gateway_execution_commands x WHERE command_id=:id)||(SELECT high_water_at::text FROM laslog.gateway_login_clock)||(SELECT string_agg(row_to_json(p)::text,',' ORDER BY native_handle) FROM laslog.gateway_physical_closures p)").param("c",connection).param("id",command).query(String.class).single();
            org.flywaydb.core.Flyway.configure().dataSource(url,PG.getUsername(),PG.getPassword()).load().migrate();
            var after=db.sql("SELECT (SELECT row_to_json(c)::text FROM laslog.gateway_game_connections c WHERE connection_id=:c)||(SELECT row_to_json(x)::text FROM laslog.gateway_execution_commands x WHERE command_id=:id)||(SELECT high_water_at::text FROM laslog.gateway_login_clock)||(SELECT string_agg(row_to_json(p)::text,',' ORDER BY native_handle) FROM laslog.gateway_physical_closures p)").param("c",connection).param("id",command).query(String.class).single();
            assertThat(after).isEqualTo(before);
            assertThat(db.sql("SELECT time_generation IS NULL FROM laslog.gateway_login_attempts WHERE attempt_id=:a").param("a",attempt).query(Boolean.class).single()).isTrue();
            assertThat(db.sql("SELECT time_generation IS NULL FROM laslog.gateway_admission_decisions WHERE decision_id=:d").param("d",decision).query(Boolean.class).single()).isTrue();
            assertThat(db.sql("SELECT time_generation IS NULL FROM laslog.minecraft_binding_challenges WHERE challenge_id=:id").param("id",challenge).query(Boolean.class).single()).isTrue();
            var sessions=new org.apache.ibatis.session.Configuration();sessions.getTypeHandlerRegistry().register(UUID.class,org.las.log.persistence.mybatis.UuidTypeHandler.class);sessions.addMapper(TimeProofMapper.class);
            var environment=new org.apache.ibatis.mapping.Environment("fixture",new org.mybatis.spring.transaction.SpringManagedTransactionFactory(),data);sessions.setEnvironment(environment);
            var factory=new org.apache.ibatis.session.SqlSessionFactoryBuilder().build(sessions);var template=new org.mybatis.spring.SqlSessionTemplate(factory);var proofMapper=template.getMapper(TimeProofMapper.class);
            var manager=new DataSourceTransactionManager(data);var active=new GatewayTimeProofs(new TimeAuthority(Clock.systemUTC(),System::nanoTime),proofMapper,manager);active.start();
            var transaction=new TransactionTemplate(manager);
            assertThatThrownBy(()->transaction.execute(status->{active.attempt(attempt);return null;})).isInstanceOf(org.las.log.api.ApiException.class);
            assertThatThrownBy(()->transaction.execute(status->{active.challenge(challenge);return null;})).isInstanceOf(org.las.log.api.ApiException.class);
            assertThatThrownBy(()->transaction.execute(status->{active.admission(decision);return null;})).isInstanceOf(org.las.log.api.ApiException.class);
            assertThat(db.sql("SELECT state FROM laslog.gateway_game_connections WHERE connection_id=:id").param("id",connection).query(String.class).single()).isEqualTo("IDENTITY_CONFIRMED");
            assertThat(db.sql("SELECT state FROM laslog.gateway_execution_commands WHERE command_id=:id").param("id",command).query(String.class).single()).isEqualTo("PENDING");
            assertThat(db.sql("SELECT count(*) FROM laslog.gateway_physical_closures WHERE gateway_id=:g AND native_handle=:h").param("g",gateway).param("h",closedHandle).query(Long.class).single()).isOne();
        }finally{try(var c=PG.createConnection("")){c.createStatement().execute("DROP DATABASE "+database+" WITH (FORCE)");}}
    }
    @Test void restartChangesOnlyProofFenceAndNeverRewritesPendingCommandOrPhysicalLedger(){
        var first=new GatewayTimeProofs(new TimeAuthority(Clock.systemUTC(),System::nanoTime),mapper,transactions);first.start();
        UUID before=new TransactionTemplate(transactions).execute(status->mapper.current());
        long commands=jdbc.sql("SELECT count(*) FROM laslog.gateway_execution_commands").query(Long.class).single();
        var high=jdbc.sql("SELECT high_water_at FROM laslog.gateway_login_clock").query(Instant.class).single();
        var second=new GatewayTimeProofs(new TimeAuthority(Clock.systemUTC(),System::nanoTime),mapper,transactions);second.start();
        UUID after=new TransactionTemplate(transactions).execute(status->mapper.current());assertThat(after).isNotEqualTo(before);
        assertThatThrownBy(()->new TransactionTemplate(transactions).execute(status->{first.current();return null;})).isInstanceOf(org.las.log.api.ApiException.class);
        assertThat(jdbc.sql("SELECT count(*) FROM laslog.gateway_execution_commands").query(Long.class).single()).isEqualTo(commands);
        assertThat(jdbc.sql("SELECT high_water_at FROM laslog.gateway_login_clock").query(Instant.class).single()).isEqualTo(high);
    }
}
