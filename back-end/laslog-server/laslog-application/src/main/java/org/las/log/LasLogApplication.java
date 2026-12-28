package org.las.log;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.flywaydb.core.api.MigrationState;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration;

@SpringBootApplication(
        exclude = UserDetailsServiceAutoConfiguration.class,
        excludeName = "org.las.sso.client.LasSsoClientAutoConfiguration")
public class LasLogApplication {
    private static final String OFFLINE_COMMUNITY_UPGRADE = "--offline-community-upgrade";

    public static void main(String[] args) {
        for (String arg : args) {
            if (arg.startsWith("--offline")) {
                System.exit(runOfflineCommunityUpgrade(args));
                return;
            }
        }
        SpringApplication.run(LasLogApplication.class, args);
    }

    /** Internal JAR entry used by the verified bundle's offline operator command. */
    private static int runOfflineCommunityUpgrade(String[] args) {
        if (args.length != 2 || !OFFLINE_COMMUNITY_UPGRADE.equals(args[0])) {
            return 2;
        }
        String target = args[1];
        String source =
                switch (target) {
                    case "93" -> "88";
                    case "94" -> "93";
                    case "102" -> "94";
                    case "105" -> "102";
                    default -> null;
                };
        if (source == null) {
            return 2;
        }
        try {
            // No Spring configuration, external Flyway config, DSN options or credentials in argv.
            byte[] input = System.in.readNBytes(4097);
            String[] lines = new String(input, StandardCharsets.US_ASCII).split("\n", -1);
            if (input.length > 4096
                    || lines.length != 6
                    || !lines[5].isEmpty()
                    || !lines[0].matches(
                            "jdbc:postgresql://(?:127\\.0\\.0\\.1|\\[::1\\]):[1-9][0-9]{3,4}/[a-z_][a-z0-9_]{0,62}")
                    || !lines[1].matches("[a-z_][a-z0-9_]{0,62}")
                    || !lines[2].matches("[!-~]{1,512}")) {
                return 2;
            }
            boolean approved = !lines[3].isEmpty() || !lines[4].isEmpty();
            boolean policyStage = target.equals("94");
            if (approved
                    && (!policyStage
                            || !lines[3].matches("[0-9a-f]{64}")
                            || !lines[4].matches("[A-Za-z0-9][A-Za-z0-9._:/-]{0,127}"))) {
                return 2;
            }
            String url = lines[0];
            if (policyStage) {
                // Empty settings explicitly discard any stale database/role defaults.
                String options =
                        "-c laslog.fixed_policy_review_digest="
                                + lines[3]
                                + " -c laslog.fixed_policy_review_reference="
                                + lines[4];
                url +=
                        "?options="
                                + URLEncoder.encode(options, StandardCharsets.UTF_8)
                                        .replace("+", "%20");
            }
            // Use the application's Flyway and packaged db/migration location (Flyway's default).
            // Group this fixed hop so PostgreSQL rolls back to the previous supported stop on
            // failure.
            Flyway flyway =
                    Flyway.configure(LasLogApplication.class.getClassLoader())
                            .dataSource(url, lines[1], lines[2])
                            .defaultSchema("public")
                            .target(target)
                            .group(true)
                            .load();
            var current = flyway.info().current();
            if (current == null
                    || current.getState() != MigrationState.SUCCESS
                    || !source.equals(current.getVersion().getVersion())) {
                return 3;
            }
            return flyway.migrate().migrationsExecuted
                            == Integer.parseInt(target) - Integer.parseInt(source)
                    ? 0
                    : 4;
        } catch (IOException | FlywayException failure) {
            // The caller reports only fixed messages; no JDBC exception or SQL is exported.
            return 4;
        }
    }
}
