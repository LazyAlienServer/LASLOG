package org.las.log.api;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.regex.Pattern;

/** Shared content command inputs and exact write checks, not receipt persistence. */
public final class ContentCommandChecks {
    private static final Pattern KEY = Pattern.compile("[A-Za-z0-9._:-]{8,128}");

    private ContentCommandChecks() {}

    /** Preserves the existing persisted fingerprint: null marker or length-prefixed UTF-8. */
    public static String hash(Object... fields) {
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            for (Object field : fields) {
                digest.update((byte) (field == null ? 0 : 1));
                if (field != null) {
                    byte[] bytes = field.toString().getBytes(StandardCharsets.UTF_8);
                    int n = bytes.length;
                    digest.update((byte) (n >>> 24));
                    digest.update((byte) (n >>> 16));
                    digest.update((byte) (n >>> 8));
                    digest.update((byte) n);
                    digest.update(bytes);
                }
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    public static void validKey(String key) {
        if (key == null || !KEY.matcher(key).matches()) invalid();
    }

    public static void confirmed(boolean value) {
        if (!value) invalid();
    }

    public static void version(long actual, long expected, String match) {
        if (expected < 0) invalid();
        new ResourceVersion(actual).requireIfMatch(match);
        if (actual != expected) throw new ApiException(ApiErrorCode.PRECONDITION_FAILED);
    }

    public static void required(int count) {
        if (count != 1) unavailable();
    }

    public static void invalid() {
        throw new ApiException(ApiErrorCode.INVALID_REQUEST);
    }

    public static void missing() {
        throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
    }

    public static void unavailable() {
        throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }
}
