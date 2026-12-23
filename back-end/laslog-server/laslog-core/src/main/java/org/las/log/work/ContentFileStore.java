package org.las.log.work;

import java.io.*;
import java.security.*;
import java.time.Instant;
import java.util.*;
import java.util.function.Function;

/** Private objects only. An owner service must authorize every receive, pin or delete. */
public interface ContentFileStore extends AutoCloseable {
    record Stored(UUID fileId, long size, String sha256) {}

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
