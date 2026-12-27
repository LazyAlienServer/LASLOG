package org.las.log;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration;

@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class,
        excludeName = "org.las.sso.client.LasSsoClientAutoConfiguration")
public class LasLogApplication {

    public static void main(String[] args) {
        for (String arg : args) {
            if (arg.startsWith("--offline")) {
                System.exit(OfflineCommunityUpgrade.run(args));
                return;
            }
        }
        SpringApplication.run(LasLogApplication.class, args);
    }
}
