package org.las.log.identity.session;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/** Versioned AES-GCM custody, with length-delimited session/registration/key AAD. */
public final class TokenSnapshotCipher {
    private final String activeKeyId;
    private final Map<String, SecretKeySpec> keys;
    private final SecureRandom random = new SecureRandom();

    public TokenSnapshotCipher(String activeKeyId, Map<String, byte[]> keys) {
        if (activeKeyId == null || keys == null || keys.isEmpty() || !keys.containsKey(activeKeyId)) throw new SecurityStateException();
        var copied = new HashMap<String, SecretKeySpec>();
        keys.forEach((id, bytes) -> {
            if (id == null || !id.matches("[A-Za-z0-9._-]{1,128}") || bytes == null || bytes.length != 32) {
                throw new SecurityStateException();
            }
            copied.put(id, new SecretKeySpec(bytes.clone(), "AES"));
        });
        this.activeKeyId = activeKeyId;
        this.keys = Map.copyOf(copied);
    }

    public EncryptedTokenSnapshot encrypt(UUID generation, UUID loginId, String registrationId, TokenSnapshot snapshot) {
        byte[] plaintext = encode(snapshot);
        try {
            byte[] nonce = new byte[12];
            random.nextBytes(nonce);
            Cipher cipher = cipher(Cipher.ENCRYPT_MODE, activeKeyId, nonce, generation, loginId, registrationId);
            return new EncryptedTokenSnapshot(activeKeyId, nonce, cipher.doFinal(plaintext));
        } catch (GeneralSecurityException exception) {
            throw new SecurityStateException();
        } finally {
            Arrays.fill(plaintext, (byte) 0);
        }
    }

    public TokenSnapshot decrypt(UUID generation, UUID loginId, String registrationId, EncryptedTokenSnapshot encrypted) {
        byte[] plaintext = null;
        try {
            Cipher cipher = cipher(Cipher.DECRYPT_MODE, encrypted.keyId(), encrypted.nonce(), generation, loginId, registrationId);
            plaintext = cipher.doFinal(encrypted.ciphertext());
            return decode(plaintext);
        } catch (GeneralSecurityException | java.io.IOException | RuntimeException exception) {
            throw new SecurityStateException();
        } finally {
            if (plaintext != null) Arrays.fill(plaintext, (byte) 0);
        }
    }

    private Cipher cipher(int mode, String keyId, byte[] nonce, UUID generation, UUID loginId, String registrationId)
            throws GeneralSecurityException {
        if (generation == null || loginId == null || registrationId == null
                || !registrationId.matches("[A-Za-z0-9._-]{1,128}") || !keys.containsKey(keyId)) {
            throw new SecurityStateException();
        }
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, keys.get(keyId), new GCMParameterSpec(128, nonce));
        try {
            var bytes = new ByteArrayOutputStream();
            var output = new DataOutputStream(bytes);
            output.writeInt(1);
            output.writeUTF(keyId);
            output.writeLong(generation.getMostSignificantBits());
            output.writeLong(generation.getLeastSignificantBits());
            output.writeLong(loginId.getMostSignificantBits());
            output.writeLong(loginId.getLeastSignificantBits());
            output.writeUTF(registrationId);
            cipher.updateAAD(bytes.toByteArray());
        } catch (java.io.IOException exception) {
            throw new SecurityStateException();
        }
        return cipher;
    }

    private static byte[] encode(TokenSnapshot snapshot) {
        if (snapshot == null) throw new SecurityStateException();
        try {
            var bytes = new ByteArrayOutputStream();
            var output = new DataOutputStream(bytes);
            output.writeInt(snapshot.principalName() == null ? 1 : 2);
            writeToken(output, snapshot.accessToken());
            output.writeBoolean(snapshot.refreshToken() != null);
            if (snapshot.refreshToken() != null) writeToken(output, snapshot.refreshToken());
            output.writeInt(snapshot.scopes().size());
            for (String scope : snapshot.scopes().stream().sorted().toList()) writeText(output, scope);
            if (snapshot.principalName() != null) {
                writeText(output, snapshot.principalName());
                writeText(output, snapshot.accessTokenType());
            }
            byte[] result = bytes.toByteArray();
            if (result.length > 262128) throw new SecurityStateException();
            return result;
        } catch (java.io.IOException exception) {
            throw new SecurityStateException();
        }
    }

    public String activeKeyId() { return activeKeyId; }

    public java.util.Set<String> keyIds() { return keys.keySet(); }

    /** Separate keyed, context-bound deduplication receipt; not a plain hash of token material. */
    public String revocationDigest(String keyId, String registration, String issuer, String clientId, String hint, String token) {
        byte[] content = null;
        byte[] derived = null;
        try {
            var bytes = new ByteArrayOutputStream(); var output = new DataOutputStream(bytes);
            output.writeInt(1);
            for (String value : java.util.List.of(registration, issuer, clientId, hint, token)) writeText(output, value);
            content = bytes.toByteArray();
            if (!keys.containsKey(keyId)) throw new SecurityStateException();
            var mac = Mac.getInstance("HmacSHA256"); mac.init(keys.get(keyId));
            derived = mac.doFinal("LASLOG revocation deduplication v1".getBytes(StandardCharsets.US_ASCII));
            mac.init(new SecretKeySpec(derived, "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(content));
        } catch (GeneralSecurityException | java.io.IOException | RuntimeException exception) {
            throw new SecurityStateException();
        } finally {
            if (content != null) Arrays.fill(content, (byte)0);
            if (derived != null) Arrays.fill(derived, (byte)0);
        }
    }

    /** Keyed receipt of canonical content; old keys must remain until their receipts are retired. */
    public String receiptDigest(String keyId, TokenSnapshot snapshot) {
        byte[] plaintext = encode(snapshot);
        byte[] derived = null;
        try {
            if (!keys.containsKey(keyId)) throw new SecurityStateException();
            Mac derivation = Mac.getInstance("HmacSHA256");
            derivation.init(keys.get(keyId));
            derived = derivation.doFinal("LASLOG refresh receipt v1".getBytes(StandardCharsets.US_ASCII));
            Mac receipt = Mac.getInstance("HmacSHA256");
            receipt.init(new SecretKeySpec(derived, "HmacSHA256"));
            return HexFormat.of().formatHex(receipt.doFinal(plaintext));
        } catch (GeneralSecurityException exception) {
            throw new SecurityStateException();
        } finally {
            Arrays.fill(plaintext, (byte) 0);
            if (derived != null) Arrays.fill(derived, (byte) 0);
        }
    }

    private static TokenSnapshot decode(byte[] plaintext) throws java.io.IOException {
        var input = new DataInputStream(new ByteArrayInputStream(plaintext));
        int format = input.readInt();
        if (format != 1 && format != 2) throw new SecurityStateException();
        var access = readToken(input);
        var refresh = input.readBoolean() ? readToken(input) : null;
        int count = input.readInt();
        if (count < 0 || count > 128) throw new SecurityStateException();
        var scopes = new HashSet<String>();
        for (int index = 0; index < count; index++) {
            if (!scopes.add(readText(input))) throw new SecurityStateException();
        }
        String principal = format == 2 ? readText(input) : null;
        String tokenType = format == 2 ? readText(input) : "Bearer";
        if (input.available() != 0) throw new SecurityStateException();
        return new TokenSnapshot(access, refresh, scopes, principal, tokenType);
    }

    private static void writeToken(DataOutputStream output, TokenSnapshot.Token token) throws java.io.IOException {
        writeText(output, token.value());
        writeInstant(output, token.issuedAt());
        output.writeBoolean(token.expiresAt() != null);
        if (token.expiresAt() != null) writeInstant(output, token.expiresAt());
    }

    private static TokenSnapshot.Token readToken(DataInputStream input) throws java.io.IOException {
        String value = readText(input);
        Instant issued = readInstant(input);
        return new TokenSnapshot.Token(value, issued, input.readBoolean() ? readInstant(input) : null);
    }

    private static void writeInstant(DataOutputStream output, Instant value) throws java.io.IOException {
        output.writeLong(value.getEpochSecond());
        output.writeInt(value.getNano());
    }

    private static Instant readInstant(DataInputStream input) throws java.io.IOException {
        long seconds = input.readLong();
        int nano = input.readInt();
        if (nano < 0 || nano >= 1_000_000_000) throw new SecurityStateException();
        return Instant.ofEpochSecond(seconds, nano);
    }

    private static void writeText(DataOutputStream output, String value) throws java.io.IOException {
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        output.writeInt(bytes.length);
        output.write(bytes);
    }

    private static String readText(DataInputStream input) throws java.io.IOException {
        int size = input.readInt();
        if (size < 0 || size > 131072 || size > input.available()) throw new SecurityStateException();
        return new String(input.readNBytes(size), StandardCharsets.UTF_8);
    }

    @Override public String toString() { return "TokenSnapshotCipher[REDACTED]"; }
}
