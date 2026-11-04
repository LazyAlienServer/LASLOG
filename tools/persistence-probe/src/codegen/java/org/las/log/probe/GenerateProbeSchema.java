package org.las.log.probe;

import org.flywaydb.core.Flyway;
import org.jooq.codegen.GenerationTool;
import org.jooq.meta.jaxb.Configuration;
import org.jooq.meta.jaxb.Database;
import org.jooq.meta.jaxb.Generate;
import org.jooq.meta.jaxb.Generator;
import org.jooq.meta.jaxb.Jdbc;
import org.jooq.meta.jaxb.Target;
import org.testcontainers.containers.PostgreSQLContainer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Map;
import java.util.TreeMap;

/** Generate from the same migration as acceptance tests, never a shared/production database. */
public final class GenerateProbeSchema {
    public static void main(String[] args) throws Exception {
        try (var database = new PostgreSQLContainer<>("postgres:18.4-alpine")) {
            database.start();
            Flyway.configure().dataSource(database.getJdbcUrl(), database.getUsername(), database.getPassword())
                    .locations("filesystem:" + args[0]).load().migrate();
            GenerationTool.generate(configuration(database, args[1]));
            var first = hashes(Path.of(args[1]));
            GenerationTool.generate(configuration(database, args[1]));
            if (!first.equals(hashes(Path.of(args[1])))) throw new IllegalStateException("Non-reproducible probe codegen");
            System.out.println("Verified identical generated sources across two executions: " + first.size() + " files");
        }
    }
    private static Configuration configuration(PostgreSQLContainer<?> database, String output) {
        return new Configuration()
                    .withJdbc(new Jdbc().withDriver("org.postgresql.Driver").withUrl(database.getJdbcUrl())
                            .withUser(database.getUsername()).withPassword(database.getPassword()))
                    .withGenerator(new Generator().withName("org.jooq.codegen.JavaGenerator")
                            .withDatabase(new Database().withName("org.jooq.meta.postgres.PostgresDatabase")
                                    .withInputSchema("probe").withIncludes(".*"))
                            .withGenerate(new Generate().withPojos(false).withDaos(false))
                            .withTarget(new Target().withPackageName("org.las.log.probe.generated")
                                    .withDirectory(output)));
    }
    private static Map<String,String> hashes(Path root) throws Exception {
        var result = new TreeMap<String,String>();
        try (var files = Files.walk(root)) {
            for (Path path : files.filter(Files::isRegularFile).toList()) {
                result.put(root.relativize(path).toString(), java.util.HexFormat.of().formatHex(
                        MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(path))));
            }
        }
        return result;
    }
}
