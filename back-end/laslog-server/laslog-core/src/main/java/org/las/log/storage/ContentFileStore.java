package org.las.log.storage;

import java.io.*;
import java.security.*;
import java.time.Instant;
import java.util.*;
import java.util.function.Function;
import org.las.log.api.*;

/** Private objects only. An owner service must authorize every receive, pin or delete. */
public interface ContentFileStore extends AutoCloseable {
    record Stored(UUID fileId, long size, String sha256) {}

    enum Variant {
        THUMBNAIL("thumb", 480),
        PREVIEW("preview", 1600);

        final String suffix;
        final int edge;

        Variant(String suffix, int edge) {
            this.suffix = suffix;
            this.edge = edge;
        }

        public static Variant parse(String value) {
            if (value == null) return null;
            return switch (value) {
                case "thumbnail" -> THUMBNAIL;
                case "preview" -> PREVIEW;
                default -> throw new ApiException(ApiErrorCode.INVALID_REQUEST);
            };
        }
    }

    /** The only read leases that qualify for the derivative transfer reservation. */
    interface VariantReadLease extends FileReadLease {
        String mediaType();

        boolean animatedSource();
    }

    record Derivatives(
            int queued,
            int processing,
            long generated,
            long skipped,
            long failed,
            long queueRejected,
            Long lastScanFiles,
            Long lastScanBytes) {}

    interface FileReadLease extends AutoCloseable {
        UUID fileId();

        long length();

        String sha256();

        InputStream open() throws IOException;

        @Override
        void close() throws IOException;
    }

    UUID storeId();

    boolean ready();

    String failure();

    void fail();

    void requireReady();

    long usableSpace();

    Stored receive(UUID file, long declared, InputStream source) throws IOException;

    FileReadLease pinRead(UUID file, long expectedLength, String expectedSha256);

    /** After domain authorization. Null variant preserves the unmodified original read path. */
    FileReadLease selectRead(UUID file, long size, String sha256, String media, Variant variant);

    /** A best-effort submission, only after the original transaction has committed. */
    void queueVariants(UUID file, long size, String sha256, String media);

    Derivatives derivatives();

    long totalSpace();

    boolean delete(UUID file) throws IOException;

    int cleanupOrphans(Instant before, Function<List<UUID>, Set<UUID>> active, int maximum)
            throws IOException;

    @Override
    void close();

    static MessageDigest sha() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
