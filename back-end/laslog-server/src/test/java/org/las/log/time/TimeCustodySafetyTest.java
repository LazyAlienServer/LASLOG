package org.las.log.time;

import static org.assertj.core.api.Assertions.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.atomic.*;
import org.junit.jupiter.api.*;
import org.las.log.LasLogApplication;
import org.las.log.identity.session.*;
import org.las.log.identity.session.infrastructure.persistence.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.*;

@SpringBootTest(classes=LasLogApplication.class)
@Testcontainers
class TimeCustodySafetyTest {
    @Container @ServiceConnection static final PostgreSQLContainer<?> PG=new PostgreSQLContainer<>("postgres:18.4-alpine");
    @Autowired SessionCustodyMapper mapper;@Autowired PasswordEvidenceMapper passwords;@Autowired PlatformTransactionManager transactions;@Autowired JdbcClient jdbc;
    @Test void faultRefusesCurrentAndNewLoginButKeepsKnownTokenCleanupAndRestartPasswordInvalidation(){
        var wall=new AtomicReference<>(Instant.parse("2026-11-05T00:00:00Z"));var nanos=new AtomicLong();
        Clock raw=new Clock(){public Instant instant(){return wall.get();}public ZoneId getZone(){return ZoneOffset.UTC;}public Clock withZone(ZoneId zone){return this;}};
        var time=new TimeAuthority(raw,nanos::get);var cipher=new TokenSnapshotCipher("fixture",Map.of("fixture",new byte[32]));var custody=new SessionTokenCustody(mapper,cipher,transactions,time);custody.start();UUID subject=UUID.randomUUID();Instant at=time.instant();
        var handle=custody.establishInitial("fixture-browser","https://auth.example",subject,"sid",at.plusSeconds(1800),at.plusSeconds(3600),"las-sso","fixture",new TokenSnapshot(new TokenSnapshot.Token("known-access",at,at.plusSeconds(900)),new TokenSnapshot.Token("known-refresh",at,at.plusSeconds(3600)),Set.of()));
        var evidence=new PasswordEvidenceCustody(custody,passwords,time);var attempt=evidence.begin(handle,"/me/security");evidence.bind(handle,attempt.id(),"fixture-state");evidence.complete(handle,attempt.id(),"fixture-state","https://auth.example",subject,"sid",at);assertThat(evidence.status(handle).recent()).isTrue();
        wall.updateAndGet(value->value.plusMillis(1003));assertThat(time.ready()).isFalse();
        assertThatThrownBy(()->custody.isActive(handle)).isInstanceOf(SecurityStateException.class);
        assertThatThrownBy(()->custody.establish("new-browser","https://auth.example",subject,"new",at.plusSeconds(1800),at.plusSeconds(3600))).isInstanceOf(SecurityStateException.class);
        custody.end(handle);
        assertThat(jdbc.sql("SELECT state FROM laslog.local_login_sessions WHERE login_id=:id").param("id",handle.loginId()).query(String.class).single()).isEqualTo("ENDED");
        long accepted=jdbc.sql("SELECT count(*) FROM laslog.token_revocation_jobs").query(Long.class).single();assertThat(accepted).isPositive();
        assertThat(passwords.find(handle.loginId())).isNull();
        wall.updateAndGet(value->value.minusMillis(1003));var restarted=new SessionTokenCustody(mapper,cipher,transactions,new TimeAuthority(raw,nanos::get));restarted.start();
        assertThat(jdbc.sql("SELECT count(*) FROM laslog.token_revocation_jobs").query(Long.class).single()).isEqualTo(accepted);
        assertThat(restarted.isActive(handle)).isFalse();
    }
}
