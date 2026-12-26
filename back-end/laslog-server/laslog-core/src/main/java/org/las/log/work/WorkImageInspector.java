package org.las.log.work;

import java.io.*;
import java.util.Locale;
import javax.imageio.*;
import javax.imageio.stream.MemoryCacheImageInputStream;
import org.las.log.api.*;

/** Header facts only: never decodes pixels, scans frames or loads an entire blob. */
public final class WorkImageInspector {
    public record ImageInfo(String mediaType, int width, int height) {}

    private final int maximum;

    public WorkImageInspector(WorkProperties properties) {
        maximum = properties.images().headerMaxBytes();
    }

    boolean mayAnimate(ContentFileStore.FileReadLease lease) throws java.io.IOException {
        try (var stream = lease.open()) {
            return ImageMotion.read(stream, lease.length(), maximum) != ImageMotion.STILL;
        }
    }

    public ImageInfo inspect(ContentFileStore.FileReadLease lease) {
        return inspect(lease, maximum);
    }

    public static ImageInfo inspect(ContentFileStore.FileReadLease lease, int maximum) {
        try (InputStream source = lease.open();
                var prefix = new Limited(source, maximum);
                var image = new MemoryCacheImageInputStream(prefix)) {
            var readers = ImageIO.getImageReaders(image);
            if (!readers.hasNext()) invalid();
            var reader = readers.next();
            try {
                reader.setInput(image, true, true);
                String media =
                        switch (reader.getFormatName().toLowerCase(Locale.ROOT)) {
                            case "jpeg", "jpg" -> "image/jpeg";
                            case "png" -> "image/png";
                            case "gif" -> "image/gif";
                            case "webp" -> "image/webp";
                            default -> null;
                        };
                if (media == null) invalid();
                int width = reader.getWidth(0), height = reader.getHeight(0);
                if (width <= 0 || height <= 0) invalid();
                return new ImageInfo(media, width, height);
            } finally {
                reader.dispose();
            }
        } catch (javax.imageio.IIOException | HeaderLimit invalid) {
            throw new ApiException(ApiErrorCode.IMAGE_NOT_DISPLAYABLE);
        } catch (IOException unavailable) {
            throw new ApiException(ApiErrorCode.FILE_STORAGE_UNAVAILABLE);
        }
    }

    private static final class HeaderLimit extends IOException {}

    private static final class Limited extends FilterInputStream {
        private long remaining;

        Limited(InputStream source, long maximum) {
            super(source);
            remaining = maximum;
        }

        public int read() throws IOException {
            if (remaining == 0) throw new HeaderLimit();
            int n = in.read();
            if (n >= 0) remaining--;
            return n;
        }

        public int read(byte[] bytes, int offset, int length) throws IOException {
            if (length == 0) return 0;
            if (remaining == 0) throw new HeaderLimit();
            int n = in.read(bytes, offset, (int) Math.min(length, remaining));
            if (n > 0) remaining -= n;
            return n;
        }

        public long skip(long bytes) throws IOException {
            long n = in.skip(Math.min(bytes, remaining));
            remaining -= n;
            return n;
        }
    }

    private static void invalid() {
        throw new ApiException(ApiErrorCode.IMAGE_NOT_DISPLAYABLE);
    }
}
