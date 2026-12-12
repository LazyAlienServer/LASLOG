package org.las.log.identity.session;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class TokenSnapshotCipherTest {
    private final UUID generation = UUID.randomUUID();
    private final UUID login = UUID.randomUUID();
    private final TokenSnapshot snapshot = snapshot();
    private final TokenSnapshotCipher cipher = new TokenSnapshotCipher("old", Map.of("old", key(1)));

    @Test
    void roundTripHasRandomNonceAndNoPlaintextWithNullableRefresh() {
        var first = cipher.encrypt(generation, login, "las-sso", snapshot);
        var second = cipher.encrypt(generation, login, "las-sso", snapshot);
        assertThat(first.nonce()).isNotEqualTo(second.nonce());
        assertThat(cipher.decrypt(generation, login, "las-sso", first)).isEqualTo(snapshot);
        var noRefresh = new TokenSnapshot(snapshot.accessToken(), null, Set.of());
        assertThat(cipher.decrypt(generation, login, "las-sso", cipher.encrypt(generation, login, "las-sso", noRefresh)))
                .isEqualTo(noRefresh);
        assertThat(new String(first.ciphertext(), java.nio.charset.StandardCharsets.ISO_8859_1)).doesNotContain("secret-access", "secret-refresh");
    }

    @Test
    void bindingSwapAndTamperingFailWithFixedSafeError() {
        var encrypted = cipher.encrypt(generation, login, "las-sso", snapshot);
        assertSafe(() -> cipher.decrypt(UUID.randomUUID(), login, "las-sso", encrypted));
        assertSafe(() -> cipher.decrypt(generation, UUID.randomUUID(), "las-sso", encrypted));
        assertSafe(() -> cipher.decrypt(generation, login, "other", encrypted));
        var aliases = new TokenSnapshotCipher("old", Map.of("old", key(1), "alias", key(1)));
        assertSafe(() -> aliases.decrypt(generation, login, "las-sso",
                new EncryptedTokenSnapshot("alias", encrypted.nonce(), encrypted.ciphertext())));
        byte[] tampered = encrypted.ciphertext();
        tampered[0] ^= 1;
        assertSafe(() -> cipher.decrypt(generation, login, "las-sso", new EncryptedTokenSnapshot("old", encrypted.nonce(), tampered)));
    }

    @Test
    void rotationRetainsOldReadKeyAndMissingKeyRefusesRead() {
        var encrypted = cipher.encrypt(generation, login, "las-sso", snapshot);
        var rotated = new TokenSnapshotCipher("new", Map.of("old", key(1), "new", key(2)));
        assertThat(rotated.decrypt(generation, login, "las-sso", encrypted)).isEqualTo(snapshot);
        assertThat(rotated.encrypt(generation, login, "las-sso", snapshot).keyId()).isEqualTo("new");
        assertSafe(() -> new TokenSnapshotCipher("new", Map.of("new", key(2))).decrypt(generation, login, "las-sso", encrypted));
    }

    @Test
    void secretsAreRedactedAndMissingOrMalformedKeysFailClosed() {
        assertThat(snapshot.toString()).doesNotContain("secret");
        assertThat(snapshot.accessToken().toString()).doesNotContain("secret");
        var properties = new SecurityStateProperties(true, "old", Map.of("old", Base64.getEncoder().encodeToString(key(1))));
        assertThat(properties.toString()).contains("REDACTED").doesNotContain(properties.tokenKeys().get("old"));
        assertSafe(() -> new SecurityStateProperties(true, "old", Map.of("old", "bad-key")).cipher());
        assertSafe(() -> new SecurityStateProperties(true, "missing", Map.of()).cipher());
        assertSafe(() -> new TokenSnapshotCipher("old", Map.of("old", new byte[16])));
        assertSafe(() -> new TokenSnapshotCipher(null, Map.of("old", key(1))));
    }

    @Test
    void clientOwnerMetadataIsEncryptedAndParticipatesInReceiptsWithoutBreakingV1() {
        var owner = UUID.randomUUID().toString();
        var complete = new TokenSnapshot(snapshot.accessToken(), snapshot.refreshToken(), snapshot.scopes(), owner, "Bearer");
        var encrypted = cipher.encrypt(generation, login, "las-sso", complete);
        assertThat(cipher.decrypt(generation, login, "las-sso", encrypted)).isEqualTo(complete);
        assertThat(cipher.receiptDigest("old", complete)).isNotEqualTo(cipher.receiptDigest("old", snapshot));
        assertThat(new String(encrypted.ciphertext(), java.nio.charset.StandardCharsets.ISO_8859_1)).doesNotContain(owner);
        assertThat(cipher.decrypt(generation, login, "las-sso", cipher.encrypt(generation, login, "las-sso", snapshot)))
                .isEqualTo(snapshot);
    }

    @Test
    void keyedReceiptsAreCanonicalAndRemainVerifiableAcrossKeyRotation() {
        var reordered = new TokenSnapshot(snapshot.accessToken(), snapshot.refreshToken(),
                new java.util.LinkedHashSet<>(java.util.List.of("profile", "openid")));
        var rotated = new TokenSnapshotCipher("new", Map.of("old", key(1), "new", key(2)));
        String oldReceipt = cipher.receiptDigest("old", snapshot);
        assertThat(oldReceipt).hasSize(64).isEqualTo(rotated.receiptDigest("old", reordered))
                .isNotEqualTo(rotated.receiptDigest("new", snapshot));
        assertSafe(() -> new TokenSnapshotCipher("new", Map.of("new", key(2))).receiptDigest("old", snapshot));
    }

    static byte[] key(int value) {
        byte[] key = new byte[32];
        java.util.Arrays.fill(key, (byte) value);
        return key;
    }

    static TokenSnapshot snapshot() {
        Instant time = Instant.parse("2026-10-09T00:00:00.123456Z");
        return new TokenSnapshot(new TokenSnapshot.Token("secret-access", time, time.plusSeconds(300)),
                new TokenSnapshot.Token("secret-refresh", time, null), Set.of("openid", "profile"));
    }

    private static void assertSafe(org.assertj.core.api.ThrowableAssert.ThrowingCallable action) {
        assertThatThrownBy(action).isInstanceOf(SecurityStateException.class)
                .hasMessage("LASLOG security state is unavailable or no longer current").hasNoCause();
    }
}
