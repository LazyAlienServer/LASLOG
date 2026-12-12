package org.las.log.gateway.login;

import static org.assertj.core.api.Assertions.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.*;
import org.las.log.LasLogApplication;
import org.las.log.gateway.*;
import org.las.log.gateway.infrastructure.GatewayMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.*;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.*;
import tools.jackson.databind.json.JsonMapper;

/** Explicit isolated task only: launches actual pinned proxy against real application HTTP/PG, not a backend stub. */
@SpringBootTest(classes=LasLogApplication.class,webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,properties={
    "laslog.gateway.enabled=true","laslog.gateway.active-digest-key-id=fixture","laslog.gateway.digest-keys.fixture=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
    "laslog.gateway.development-loopback-http=true","laslog.gateway.login.enabled=true","laslog.gateway.login.profile-timeout=PT1S","laslog.gateway.login.profile-validity=PT20S",
    "laslog.gateway.login.attempt-validity=PT10S","laslog.gateway.login.pending-connection-validity=PT30S","laslog.gateway.login.maximum-profile-concurrency=2",
    "laslog.gateway.login.maximum-open-connections=16","laslog.gateway.login.development-loopback-profile-http=true","laslog.gateway.login.maintenance-interval=PT1H","laslog.gateway.login.maintenance-batch=100"})
@Testcontainers(disabledWithoutDocker=true)
class GatewayNativeFlowIntegrationTest {
    @Container @ServiceConnection static final PostgreSQLContainer<?> POSTGRES=new PostgreSQLContainer<>("postgres:18.4-alpine");
    @DynamicPropertySource static void profile(DynamicPropertyRegistry properties){GatewayLoginIntegrationTest.MODE.set("ABSENT");properties.add("laslog.gateway.login.profile-base-uri",()->"http://127.0.0.1:"+GatewayLoginIntegrationTest.PROFILES.getAddress().getPort()+"/profiles/");}
    @AfterAll static void stop(){GatewayLoginIntegrationTest.stop();}
    @LocalServerPort int port;@Autowired GatewayMapper gateways;@Autowired GatewayCredentials credentials;@Autowired JdbcClient jdbc;
    @Test void actualNativeProxyUsesRealHttpAttemptsResultsConnectionsAndIndependentCloseFence()throws Exception {
        String javaHome=Objects.requireNonNull(System.getProperty("laslog.native.javaHome"),"Supply -PlaslogNativeJavaHome for the exact Java25 provider experiment");
        Path pluginRoot=Path.of(System.getProperty("laslog.native.pluginRoot"));assertThat(Files.isRegularFile(pluginRoot.resolve("tools/w09-login/run_real_login.py"))).isTrue();
        UUID gateway=UUID.randomUUID();var secret=credentials.issue(gateway);Instant time=Instant.now();
        gateways.insert(new GatewayMapper.Row(gateway,"Real native integration","ACTIVE",0,1,secret.keyId(),secret.digest(),time,time,null));
        List<String> command=new ArrayList<>(List.of("python","tools/w09-login/run_real_login.py","--java-home",javaHome));
        String mode=System.getProperty("laslog.native.mode","all");command.addAll(List.of("--mode",mode));
        Path log=Files.createTempFile(Path.of("build"),"gateway-native-",".log");
        var builder=new ProcessBuilder(command).directory(pluginRoot.toFile()).redirectErrorStream(true).redirectOutput(log.toFile());
        builder.environment().put("LASLOG_W09_BACKEND_URI","http://127.0.0.1:"+port+"/api/v1/gateway/");
        builder.environment().put("LASLOG_W09_GATEWAY_CREDENTIAL",secret.token());
        Process process=builder.start();boolean complete=process.waitFor(360,TimeUnit.SECONDS);
        if(!complete){new ProcessBuilder("taskkill","/PID",Long.toString(process.pid()),"/T","/F").start().waitFor(10,TimeUnit.SECONDS);throw new AssertionError("Native flow exceeded own process deadline; see "+log);}
        String output=Files.readString(log);assertThat(process.exitValue()).as("Native flow report: "+log+"\n"+output).isZero();
        String report=output.lines().filter(line->line.startsWith("W09_RESULT ")).reduce((a,b)->b).orElseThrow().substring("W09_RESULT ".length());
        var json=JsonMapper.builder().build();var aggregate=json.readTree(Files.readString(Path.of(report)));assertThat(aggregate.get("passed").booleanValue()).isTrue();
        assertThat(aggregate.get("results").size()).isEqualTo(mode.equals("all")?10:1);
        for(var result:aggregate.get("results")) {
            String scenario=result.get("mode").stringValue();var handles=new ArrayList<UUID>();for(var handle:result.get("handles"))handles.add(UUID.fromString(handle.stringValue()));
            assertThat(handles).isNotEmpty();
            for(UUID handle:handles) {
                assertThat(jdbc.sql("SELECT ended_at IS NOT NULL FROM laslog.gateway_native_connections WHERE gateway_id=:gateway AND native_handle=:handle").param("gateway",gateway).param("handle",handle).query(Boolean.class).single()).isTrue();
                assertThat(jdbc.sql("SELECT count(*) FROM laslog.gateway_game_connections WHERE gateway_id=:gateway AND native_handle=:handle AND state<>'ENDED'").param("gateway",gateway).param("handle",handle).query(Long.class).single()).isZero();
            }
            long attempts=count("gateway_login_attempts",gateway,handles),connections=count("gateway_game_connections",gateway,handles);
            if(scenario.equals("close-before-attempt"))assertThat(attempts).isZero();else assertThat(attempts).isEqualTo(handles.size());
            if(Set.of("normal","close-registration","reconnect","lost-registration-reply").contains(scenario))assertThat(connections).isEqualTo(handles.size());else assertThat(connections).isZero();
            if(scenario.equals("reconnect"))assertThat(jdbc.sql("SELECT count(DISTINCT effective_uuid) FROM laslog.gateway_game_connections WHERE gateway_id=:gateway AND native_handle IN(:one,:two)").param("gateway",gateway).param("one",handles.get(0)).param("two",handles.get(1)).query(Long.class).single()).isOne();
        }
        System.out.println("W09_NATIVE_EVIDENCE "+report);
    }
    private long count(String table,UUID gateway,List<UUID> handles) {
        long total=0;for(UUID handle:handles)total+=jdbc.sql("SELECT count(*) FROM laslog."+table+" WHERE gateway_id=:gateway AND native_handle=:handle").param("gateway",gateway).param("handle",handle).query(Long.class).single();return total;
    }
}
