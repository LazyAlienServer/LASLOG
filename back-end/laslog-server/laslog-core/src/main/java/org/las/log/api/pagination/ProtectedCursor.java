package org.las.log.api.pagination;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.*;
import java.util.*;
import javax.crypto.*;
import javax.crypto.spec.*;
import org.las.log.api.*;
import org.las.log.identity.session.SecurityStateProperties;
import org.las.log.time.TimeAuthority;

/** One authenticated/confidential keyset cursor for current-authorized human consumers. */
public final class ProtectedCursor {
    public record Context(
            String purpose,
            UUID principal,
            UUID login,
            UUID processGeneration,
            String scope,
            String filter,
            String order,
            int limit,
            boolean loginLifetime) {
        public Context(
                String purpose,
                UUID principal,
                UUID login,
                UUID processGeneration,
                String scope,
                String filter,
                String order,
                int limit) {
            this(purpose, principal, login, processGeneration, scope, filter, order, limit, false);
        }

        /** Only for ordinary content whose owning read reauthorizes the exact current login. */
        public Context forLoginLifetime() {
            return new Context(
                    purpose,
                    principal,
                    login,
                    processGeneration,
                    scope,
                    filter,
                    order,
                    limit,
                    true);
        }
    }

    public record Page(Instant issuedAt, Instant expiresAt, String lastTime, UUID lastId) {}

    private static final byte[] DOMAIN =
            "LASLOG protected human cursor v1".getBytes(StandardCharsets.US_ASCII);
    private final String activeKey;
    private final Map<String, SecretKeySpec> keys;
    private final TimeAuthority time;
    private final SecureRandom random = new SecureRandom();

    public ProtectedCursor(SecurityStateProperties policy, TimeAuthority time) {
        this.time = time;
        activeKey = policy.activeKeyId();
        var derived = new HashMap<String, SecretKeySpec>();
        try {
            if (!policy.enabled()
                    || policy.tokenKeys() == null
                    || !policy.tokenKeys().containsKey(activeKey))
                throw new GeneralSecurityException();
            for (var entry : policy.tokenKeys().entrySet()) {
                if (!entry.getKey().matches("[A-Za-z0-9._-]{1,128}"))
                    throw new GeneralSecurityException();
                byte[] raw = Base64.getDecoder().decode(entry.getValue());
                try {
                    if (raw.length != 32) throw new GeneralSecurityException();
                    var mac = Mac.getInstance("HmacSHA256");
                    mac.init(new SecretKeySpec(raw, "HmacSHA256"));
                    derived.put(entry.getKey(), new SecretKeySpec(mac.doFinal(DOMAIN), "AES"));
                } finally {
                    Arrays.fill(raw, (byte) 0);
                }
            }
        } catch (GeneralSecurityException | RuntimeException failure) {
            throw new IllegalArgumentException("Invalid protected cursor key configuration");
        }
        keys = Map.copyOf(derived);
    }

    public Page first(Context context) {
        validate(context);
        Instant issued = time.instant();
        var page =
                new Page(
                        issued,
                        context.loginLifetime() ? Instant.MAX : issued.plusSeconds(300),
                        null,
                        null);
        validatePage(context, page);
        return page;
    }

    public String next(Context context, Page page, String lastTime, UUID lastId) {
        validate(context);
        validatePage(context, page);
        if (lastTime == null || lastTime.length() > 64 || lastId == null) invalid();
        byte[] plain = null;
        try {
            var bytes = new ByteArrayOutputStream();
            var out = new DataOutputStream(bytes);
            out.writeInt(1);
            writeInstant(out, page.issuedAt());
            writeInstant(out, page.expiresAt());
            out.writeUTF(lastTime);
            uuid(out, lastId);
            plain = bytes.toByteArray();
            byte[] nonce = new byte[12];
            random.nextBytes(nonce);
            var cipher = cipher(Cipher.ENCRYPT_MODE, activeKey, nonce, context);
            byte[] encrypted = cipher.doFinal(plain);
            bytes = new ByteArrayOutputStream();
            out = new DataOutputStream(bytes);
            out.writeUTF(activeKey);
            out.write(nonce);
            out.write(encrypted);
            String token =
                    Base64.getUrlEncoder().withoutPadding().encodeToString(bytes.toByteArray());
            if (token.length() > 2048) invalid();
            return token;
        } catch (GeneralSecurityException | IOException failure) {
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        } finally {
            if (plain != null) Arrays.fill(plain, (byte) 0);
        }
    }

    public Page read(Context context, String token) {
        validate(context);
        if (token == null || !token.matches("[A-Za-z0-9_-]{1,2048}")) invalid();
        byte[] plain = null;
        try {
            byte[] encoded = Base64.getUrlDecoder().decode(token);
            if (!Base64.getUrlEncoder().withoutPadding().encodeToString(encoded).equals(token))
                invalid();
            var input = new DataInputStream(new ByteArrayInputStream(encoded));
            String key = input.readUTF();
            byte[] nonce = input.readNBytes(12);
            if (nonce.length != 12) invalid();
            byte[] encrypted = input.readAllBytes();
            if (encrypted.length < 16) invalid();
            plain = cipher(Cipher.DECRYPT_MODE, key, nonce, context).doFinal(encrypted);
            input = new DataInputStream(new ByteArrayInputStream(plain));
            if (input.readInt() != 1) invalid();
            Instant issued = readInstant(input), expires = readInstant(input);
            String last = input.readUTF();
            UUID id = uuid(input);
            if (input.available() != 0 || last.length() > 64) invalid();
            var page = new Page(issued, expires, last, id);
            validatePage(context, page);
            return page;
        } catch (GeneralSecurityException
                | IOException
                | IllegalArgumentException
                | DateTimeException failure) {
            invalid();
            return null;
        } finally {
            if (plain != null) Arrays.fill(plain, (byte) 0);
        }
    }

    private Cipher cipher(int mode, String key, byte[] nonce, Context context)
            throws GeneralSecurityException, IOException {
        var material = keys.get(key);
        if (material == null) throw new GeneralSecurityException();
        var cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, material, new GCMParameterSpec(128, nonce));
        var bytes = new ByteArrayOutputStream();
        var out = new DataOutputStream(bytes);
        out.write(DOMAIN);
        out.writeUTF(key);
        out.writeUTF(context.purpose());
        uuid(out, context.principal());
        uuid(out, context.login());
        uuid(out, context.processGeneration());
        uuid(out, time.generation());
        out.writeUTF(context.scope());
        out.writeUTF(context.filter());
        out.writeUTF(context.order());
        out.writeInt(context.limit());
        cipher.updateAAD(bytes.toByteArray());
        return cipher;
    }

    private static void validate(Context c) {
        if (c == null
                || c.purpose() == null
                || c.purpose().length() > 64
                || c.principal() == null
                || c.login() == null
                || c.processGeneration() == null
                || c.scope() == null
                || c.scope().length() > 256
                || c.filter() == null
                || c.filter().length() > 512
                || c.order() == null
                || c.order().length() > 64
                || c.limit() < 1
                || c.limit() > 100) invalid();
    }

    private void validatePage(Context context, Page page) {
        try {
            Instant now = time.instant();
            if (page == null
                    || page.issuedAt() == null
                    || page.expiresAt() == null
                    || !page.expiresAt()
                            .equals(
                                    context.loginLifetime()
                                            ? Instant.MAX
                                            : page.issuedAt().plusSeconds(300))
                    || now.isBefore(page.issuedAt())
                    || !now.isBefore(page.expiresAt())) invalid();
            if (!context.loginLifetime()) time.before(page.expiresAt());
        } catch (DateTimeException failure) {
            invalid();
        }
    }

    private static void uuid(DataOutputStream out, UUID id) throws IOException {
        out.writeLong(id.getMostSignificantBits());
        out.writeLong(id.getLeastSignificantBits());
    }

    private static UUID uuid(DataInputStream in) throws IOException {
        return new UUID(in.readLong(), in.readLong());
    }

    private static void writeInstant(DataOutputStream out, Instant value) throws IOException {
        out.writeLong(value.getEpochSecond());
        out.writeInt(value.getNano());
    }

    private static Instant readInstant(DataInputStream in) throws IOException {
        return Instant.ofEpochSecond(in.readLong(), in.readInt());
    }

    private static void invalid() {
        throw new ApiException(ApiErrorCode.INVALID_REQUEST);
    }
}
