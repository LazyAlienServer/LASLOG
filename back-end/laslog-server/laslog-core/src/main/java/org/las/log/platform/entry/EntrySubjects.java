package org.las.log.platform.entry;

import java.time.Instant;
import java.util.UUID;
import org.las.log.platform.BrowserGate;
import org.las.log.platform.PlatformGate;
import org.las.log.platform.PlatformMutation;

/** Current entry facts only: never tokens, contacts or an authorization outcome. */
public interface EntrySubjects {
    record Principal(UUID id, String issuer, UUID subject, boolean terminal) {}

    record Profile(UUID id, Instant enteredAt, boolean member, boolean suspended, long revision) {}

    record ProfileWithReadiness(
            UUID id,
            Instant enteredAt,
            boolean member,
            boolean suspended,
            long revision,
            boolean ready) {
        public Profile base() {
            return new Profile(id, enteredAt, member, suspended, revision);
        }
    }

    Principal findPrincipal(String issuer, UUID subject);

    Profile profile(UUID id);

    interface Visibility extends PlatformGate {
        boolean profileSuppressed(UUID id);
    }

    interface Browser extends EntrySubjects, BrowserGate {}

    interface Command extends Browser, PlatformMutation {
        ProfileWithReadiness profileWithReadiness(UUID id);

        boolean shareProfile(UUID id);

        boolean activeAdministrator(UUID id);
    }
}
