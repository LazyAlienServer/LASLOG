package org.las.log.storage;

import static org.las.log.storage.ContentFileStore.Variant.*;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Predicate;
import javax.imageio.*;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import org.las.log.storage.ContentFileStore.Variant;

/** One worker and a small queue for disposable cache objects; it never owns domain authority. */
final class LocalImageDerivation implements AutoCloseable {
    private static final int QUEUE = 32;
    private static final int RECENT = 1024;
    private static final long COOLDOWN = Duration.ofMinutes(5).toNanos();
    private static final long DEADLINE = Duration.ofSeconds(8).toNanos();
    private static final long MAX_SOURCE = 20_000_000;
    private static final long MAX_PIXELS = 17_000_000;
    private static final int MAX_SIDE = 8192;
    static final int MAX_ENCODED = 4_000_000;
    private final LocalContentFileStore store;
    private final Predicate<UUID> active;
    private final ThreadPoolExecutor worker =
            new ThreadPoolExecutor(
                    1,
                    1,
                    0,
                    TimeUnit.SECONDS,
                    new ArrayBlockingQueue<>(QUEUE),
                    task ->
                            Thread.ofPlatform()
                                    .daemon()
                                    .name("work-image-derivation")
                                    .unstarted(task));
    private final Set<UUID> pending = new HashSet<>();
    private final Map<UUID, Long> recent = new LinkedHashMap<>();
    private int processing;
    private long generated, skipped, failed, rejected;

    LocalImageDerivation(LocalContentFileStore store, Predicate<UUID> active) {
        this.store = store;
        this.active = active;
    }

    static boolean raster(String media) {
        return "image/jpeg".equals(media)
                || "image/png".equals(media)
                || "image/webp".equals(media)
                || "image/gif".equals(media);
    }

    synchronized void submit(UUID file, long size, String hash, String media) {
        if (size < 32
                || size > MAX_SOURCE
                || (media != null && !raster(media))
                || worker.isShutdown()) return;
        Long previous = recent.get(file);
        if ((previous != null && System.nanoTime() - previous < COOLDOWN) || !pending.add(file))
            return;
        try {
            worker.execute(() -> run(file, size, hash, media));
        } catch (RejectedExecutionException full) {
            pending.remove(file);
            rejected++;
        }
    }

    private void run(UUID file, long size, String hash, String media) {
        synchronized (this) {
            processing++;
        }
        try {
            int count = derive(file, size, hash, media);
            synchronized (this) {
                generated += count;
                if (count == 0) skipped++;
            }
        } catch (IOException | RuntimeException failure) {
            synchronized (this) {
                failed++;
            }
        } finally {
            synchronized (this) {
                pending.remove(file);
                recent.remove(file);
                if (recent.size() >= RECENT) recent.remove(recent.keySet().iterator().next());
                recent.put(file, System.nanoTime());
                processing--;
            }
        }
    }

    private int derive(UUID file, long size, String hash, String media) throws IOException {
        if (!store.ready()) return 0;
        long started = System.nanoTime();
        // The original pin covers both the worker's read and all publication/temp-file I/O.
        try (var lease = store.pinRead(file, size, hash)) {
            if (!active.test(file)) return 0;
            ImageMotion motion;
            try (var source = lease.open()) {
                motion = ImageMotion.read(source, size, store.imageHeaderLimit());
            }
            if (motion == ImageMotion.UNSAFE) return 0;
            boolean animated = motion != ImageMotion.STILL;
            try (var source = lease.open();
                    var input = new MemoryCacheImageInputStream(source)) {
                var readers = ImageIO.getImageReaders(input);
                if (!readers.hasNext()) return 0;
                var reader = readers.next();
                try {
                    String actual =
                            switch (reader.getFormatName().toLowerCase(Locale.ROOT)) {
                                case "jpeg", "jpg" -> "image/jpeg";
                                case "png" -> "image/png";
                                case "webp" -> "image/webp";
                                case "gif" -> "image/gif";
                                default -> null;
                            };
                    if (actual == null || (media != null && !actual.equals(media))) return 0;
                    reader.setInput(input, true, true);
                    int width = reader.getWidth(0), height = reader.getHeight(0);
                    int edge = Math.max(width, height);
                    if (width < 1
                            || height < 1
                            || edge > MAX_SIDE
                            || (long) width * height > MAX_PIXELS
                            || (!animated && edge <= THUMBNAIL.edge)) return 0;
                    boolean hasPreview = animated || edge > PREVIEW.edge;
                    long preview = hasPreview ? store.variantLength(file, hash, PREVIEW) : 0;
                    boolean needPreview = hasPreview && preview == 0;
                    boolean needThumb = store.variantLength(file, hash, THUMBNAIL) == 0;
                    if (!needPreview && !needThumb) return 0;
                    check(started);
                    int factor = Math.max(1, edge / (needPreview ? PREVIEW.edge : THUMBNAIL.edge));
                    var parameters = reader.getDefaultReadParam();
                    parameters.setSourceSubsampling(factor, factor, 0, 0);
                    reader.addIIOReadProgressListener(new DecodeDeadline(started));
                    BufferedImage decoded = reader.read(0, parameters);
                    if (decoded == null) return 0;
                    try {
                        check(started);
                        int count = 0;
                        if (needPreview) {
                            preview =
                                    persist(
                                            file, hash, PREVIEW, decoded, width, height, size,
                                            animated, started);
                            if (preview > 0) count++;
                        }
                        if (needThumb
                                && persist(
                                                file,
                                                hash,
                                                THUMBNAIL,
                                                decoded,
                                                width,
                                                height,
                                                preview == 0 ? size : preview,
                                                animated,
                                                started)
                                        > 0) count++;
                        return count;
                    } finally {
                        decoded.flush();
                    }
                } finally {
                    reader.dispose();
                }
            }
        }
    }

    private long persist(
            UUID file,
            String hash,
            Variant variant,
            BufferedImage decoded,
            int width,
            int height,
            long limit,
            boolean animated,
            long started)
            throws IOException {
        check(started);
        int maximum =
                animated
                        ? MAX_ENCODED
                        : (int)
                                Math.min(
                                        MAX_ENCODED,
                                        limit - LocalContentFileStore.VARIANT_HEADER_BYTES - 1);
        if (maximum <= 0) return 0;
        double scale = Math.min(1, (double) variant.edge / Math.max(width, height));
        boolean alpha = decoded.getColorModel().hasAlpha();
        var resized =
                new BufferedImage(
                        Math.max(1, (int) Math.round(width * scale)),
                        Math.max(1, (int) Math.round(height * scale)),
                        alpha ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = resized.createGraphics();
        try {
            graphics.setRenderingHint(
                    RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            graphics.drawImage(decoded, 0, 0, resized.getWidth(), resized.getHeight(), null);
        } finally {
            graphics.dispose();
        }
        boolean png = animated || alpha;
        var bytes = new Encoded(maximum);
        try {
            try (var output = new MemoryCacheImageOutputStream(bytes)) {
                if (!ImageIO.write(resized, png ? "PNG" : "JPEG", output)) return 0;
            }
            check(started);
            if (!active.test(file)) return 0;
            store.publishVariant(file, hash, variant, png, animated, bytes.buffer(), bytes.size());
            return bytes.size();
        } catch (TooLarge skipped) {
            return 0;
        } finally {
            resized.flush();
        }
    }

    private static final class TooLarge extends RuntimeException {}

    private static final class Encoded extends ByteArrayOutputStream {
        private final int maximum;

        Encoded(int maximum) {
            super(Math.min(maximum, 8192));
            this.maximum = maximum;
        }

        @Override
        public synchronized void write(byte[] bytes, int offset, int length) {
            if (length > maximum - count) throw new TooLarge();
            super.write(bytes, offset, length);
        }

        @Override
        public synchronized void write(int value) {
            if (count == maximum) throw new TooLarge();
            super.write(value);
        }

        byte[] buffer() {
            return buf;
        }
    }

    private static void check(long started) throws IOException {
        if (Thread.currentThread().isInterrupted() || System.nanoTime() - started >= DEADLINE)
            throw new IOException("Image derivation deadline");
    }

    private static final class DecodeDeadline
            implements javax.imageio.event.IIOReadProgressListener {
        private final long started;

        DecodeDeadline(long started) {
            this.started = started;
        }

        public void imageProgress(ImageReader source, float percent) {
            if (Thread.currentThread().isInterrupted() || System.nanoTime() - started >= DEADLINE)
                source.abort();
        }

        public void imageStarted(ImageReader source, int index) {}

        public void imageComplete(ImageReader source) {}

        public void sequenceStarted(ImageReader source, int index) {}

        public void sequenceComplete(ImageReader source) {}

        public void thumbnailStarted(ImageReader source, int image, int thumbnail) {}

        public void thumbnailProgress(ImageReader source, float percent) {}

        public void thumbnailComplete(ImageReader source) {}

        public void readAborted(ImageReader source) {}
    }

    synchronized ContentFileStore.Derivatives snapshot(Long files, Long bytes) {
        return new ContentFileStore.Derivatives(
                worker.getQueue().size(),
                processing,
                generated,
                skipped,
                failed,
                rejected,
                files,
                bytes);
    }

    @Override
    public void close() {
        worker.shutdownNow();
        try {
            // Never release the volume's writer lock while a codec still owns a file/pin.
            if (!worker.awaitTermination(DEADLINE, TimeUnit.NANOSECONDS))
                throw new IllegalStateException("Image worker did not stop");
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Image worker did not stop", interrupted);
        }
    }
}
