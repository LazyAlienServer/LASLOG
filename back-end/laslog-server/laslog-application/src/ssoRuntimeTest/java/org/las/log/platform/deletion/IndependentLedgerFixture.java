package org.las.log.platform.deletion;

import java.sql.DriverManager;
import java.util.UUID;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.testcontainers.containers.PostgreSQLContainer;

/** Isolated real database/least-privileged runtime only. Never a production store or authority seed. */
public final class IndependentLedgerFixture {
    public static void configure(PostgreSQLContainer<?> postgres,DynamicPropertyRegistry properties){try{
        if(!postgres.isRunning())postgres.start();String base="jdbc:postgresql://"+postgres.getHost()+":"+postgres.getMappedPort(5432)+"/";
        try(var connection=DriverManager.getConnection(postgres.getJdbcUrl(),postgres.getUsername(),postgres.getPassword())){connection.createStatement().execute("CREATE DATABASE independent_suppression");connection.createStatement().execute("CREATE ROLE suppression_client LOGIN PASSWORD 'isolated-runtime-only'");}
        UUID id=UUID.randomUUID();String sql=java.nio.file.Files.readString(java.nio.file.Path.of("../../tools/deletion-ledger/schema.sql")).replace(":'ledger_id'","'"+id+"'").replace(":\"ledger_role\"","\"suppression_client\"");try(var connection=DriverManager.getConnection(base+"independent_suppression",postgres.getUsername(),postgres.getPassword())){connection.createStatement().execute(sql);}
        properties.add("laslog.server-deletion.enabled",()->true);properties.add("laslog.server-deletion.ledger.id",id::toString);properties.add("laslog.server-deletion.ledger.url",()->base+"independent_suppression");properties.add("laslog.server-deletion.ledger.username",()->"suppression_client");properties.add("laslog.server-deletion.ledger.password",()->"isolated-runtime-only");properties.add("laslog.server-deletion.ledger.timeout-seconds",()->2);
        var workRoot=java.nio.file.Files.createTempDirectory("laslog-bff-work-store-");UUID store=UUID.randomUUID();properties.add("laslog.work.storage.root",workRoot::toString);properties.add("laslog.work.storage.id",store::toString);
    }catch(Exception failure){throw new IllegalStateException("Isolated suppression fixture setup failed",failure);}}
    private IndependentLedgerFixture(){ }
}
