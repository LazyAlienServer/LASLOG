package org.las.log.identity.session;

import java.time.Instant;
import java.util.Set;

final class TokenSnapshotFixtures {
    private TokenSnapshotFixtures() {}

    static byte[] key(int value) {
        byte[] key = new byte[32];
        java.util.Arrays.fill(key, (byte) value);
        return key;
    }

    static TokenSnapshot snapshot() {
        Instant time = Instant.parse("2026-10-09T00:00:00.123456Z");
        return new TokenSnapshot(
                new TokenSnapshot.Token("secret-access", time, time.plusSeconds(300)),
                new TokenSnapshot.Token("secret-refresh", time, null),
                Set.of("openid", "profile"));
    }
}
