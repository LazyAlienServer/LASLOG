package org.las.log.bulletin;

import java.io.*;
import java.nio.*;
import java.nio.charset.*;
import java.util.*;
import org.las.log.api.*;

/** Bounded signatures and streaming UTF-8 validation. Never loads an attachment into memory. */
public final class BulletinAttachmentType {
    private static final Map<String, String> TYPES =
            Map.of(
                    "jpg",
                    "image/jpeg",
                    "jpeg",
                    "image/jpeg",
                    "png",
                    "image/png",
                    "webp",
                    "image/webp",
                    "gif",
                    "image/gif",
                    "pdf",
                    "application/pdf",
                    "txt",
                    "text/plain",
                    "md",
                    "text/markdown");

    @FunctionalInterface
    public interface OpenContent {
        InputStream open() throws IOException;
    }

    public String validate(String name, String declared, OpenContent content)
            throws IOException {
        int dot = name.lastIndexOf('.');
        String type = dot < 0 ? null : TYPES.get(name.substring(dot + 1).toLowerCase(Locale.ROOT));
        if (type == null || !type.equals(declared)) invalid();
        try (var input = content.open()) {
            byte[] prefix = input.readNBytes(16);
            boolean valid =
                    switch (type) {
                        case "image/jpeg" ->
                                prefix.length >= 3
                                        && (prefix[0] & 255) == 255
                                        && (prefix[1] & 255) == 216
                                        && (prefix[2] & 255) == 255;
                        case "image/png" ->
                                starts(prefix, new byte[] {(byte) 137, 80, 78, 71, 13, 10, 26, 10});
                        case "image/gif" ->
                                ascii(prefix, 0, "GIF87a") || ascii(prefix, 0, "GIF89a");
                        case "image/webp" -> ascii(prefix, 0, "RIFF") && ascii(prefix, 8, "WEBP");
                        case "application/pdf" -> ascii(prefix, 0, "%PDF-");
                        default -> true;
                    };
            if (!valid) invalid();
        }
        if (type.startsWith("text/")) {
            var decoder =
                    StandardCharsets.UTF_8
                            .newDecoder()
                            .onMalformedInput(CodingErrorAction.REPORT)
                            .onUnmappableCharacter(CodingErrorAction.REPORT);
            try (var reader = new InputStreamReader(content.open(), decoder)) {
                char[] buffer = new char[8192];
                for (int n; (n = reader.read(buffer)) >= 0; )
                    for (int i = 0; i < n; i++)
                        if (Character.isISOControl(buffer[i])
                                && buffer[i] != '\n'
                                && buffer[i] != '\r'
                                && buffer[i] != '\t') invalid();
            } catch (CharacterCodingException malformed) {
                invalid();
            }
        }
        return type;
    }

    private static boolean ascii(byte[] bytes, int offset, String text) {
        if (bytes.length < offset + text.length()) return false;
        for (int i = 0; i < text.length(); i++)
            if (bytes[offset + i] != text.charAt(i)) return false;
        return true;
    }

    private static boolean starts(byte[] a, byte[] b) {
        if (a.length < b.length) return false;
        for (int i = 0; i < b.length; i++) if (a[i] != b[i]) return false;
        return true;
    }

    private static void invalid() {
        throw new ApiException(ApiErrorCode.FILE_CONTENT_INVALID);
    }
}
