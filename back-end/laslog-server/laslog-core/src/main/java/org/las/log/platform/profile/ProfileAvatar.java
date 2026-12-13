package org.las.log.platform.profile;

import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.zip.CRC32;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;

final class ProfileAvatar {
    static final int MAX_INPUT = 2 * 1024 * 1024;
    static final int MAX_OUTPUT = 320 * 1024;
    static final int MAX_THUMB_OUTPUT = 24 * 1024;
    static final long MAX_DECODE_BYTES = 64L * 1024 * 1024;
    private static final int MAX_SIDE = 2048;
    private static final int SIDE = 256;
    private static final int THUMB_SIDE = 64;
    private static final byte[] PNG = {(byte) 137, 80, 78, 71, 13, 10, 26, 10};

    record Images(byte[] png, byte[] thumb) {}

    static Images receive(InputStream input, int size) {
        byte[] source = new byte[size];
        try {
            if (input.readNBytes(source, 0, size) != size || input.read() != -1)
                throw new ApiException(ApiErrorCode.FILE_CONTENT_INVALID);
        } catch (IOException unreadable) {
            throw new ApiException(ApiErrorCode.FILE_CONTENT_INVALID);
        }
        return normalize(source);
    }

    static byte[] validateStored(byte[] source, byte[] thumb) {
        BufferedImage standard = stored(source, SIDE, MAX_OUTPUT);
        try {
            if (thumb != null) {
                stored(thumb, THUMB_SIDE, MAX_THUMB_OUTPUT).flush();
                return null;
            }
            BufferedImage small = thumbnail(standard);
            try {
                return encode(small, MAX_THUMB_OUTPUT);
            } finally {
                small.flush();
            }
        } catch (IOException bad) {
            throw invalid();
        } finally {
            standard.flush();
        }
    }

    private static BufferedImage stored(byte[] png, int side, int maximum) {
        if (png.length < 33
                || png.length > maximum
                || !Arrays.equals(png, 0, PNG.length, PNG, 0, PNG.length)
                || word(png, 16) != side
                || word(png, 20) != side) throw invalid();
        pngContainer(png);
        try (var input = new MemoryCacheImageInputStream(new ByteArrayInputStream(png))) {
            var reader = ImageIO.getImageReadersByFormatName("PNG").next();
            try {
                reader.setInput(input, true, true);
                reader.addIIOReadWarningListener(
                        (ignored, warning) -> {
                            throw invalid();
                        });
                return reader.read(0);
            } finally {
                reader.dispose();
            }
        } catch (IOException | IllegalArgumentException | IndexOutOfBoundsException bad) {
            throw invalid();
        }
    }

    private static BufferedImage thumbnail(BufferedImage square) {
        var small = new BufferedImage(THUMB_SIDE, THUMB_SIDE, BufferedImage.TYPE_INT_ARGB);
        var graphics = small.createGraphics();
        try {
            graphics.setRenderingHint(
                    RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            graphics.drawImage(square, 0, 0, THUMB_SIDE, THUMB_SIDE, null);
            return small;
        } finally {
            graphics.dispose();
        }
    }

    private static Images normalize(byte[] source) {
        String format;
        if (source.length >= PNG.length
                && Arrays.equals(source, 0, PNG.length, PNG, 0, PNG.length)) {
            pngContainer(source);
            format = "PNG";
        } else if (source.length >= 4 && octet(source, 0) == 0xff && octet(source, 1) == 0xd8) {
            jpegContainer(source);
            format = "JPEG";
        } else throw invalid();
        try (var input = new MemoryCacheImageInputStream(new ByteArrayInputStream(source))) {
            var readers = ImageIO.getImageReadersByFormatName(format);
            if (!readers.hasNext()) throw invalid();
            var reader = readers.next();
            try {
                reader.setInput(input, true, true);
                reader.addIIOReadWarningListener(
                        (ignored, warning) -> {
                            throw invalid();
                        });
                int width = reader.getWidth(0), height = reader.getHeight(0);
                if (width < 1 || height < 1 || width > MAX_SIDE || height > MAX_SIDE)
                    throw invalid();
                BufferedImage decoded = reader.read(0);
                if (decoded == null || decoded.getWidth() != width || decoded.getHeight() != height)
                    throw invalid();
                BufferedImage square = new BufferedImage(SIDE, SIDE, BufferedImage.TYPE_INT_ARGB);
                int crop = Math.min(width, height), x = (width - crop) / 2, y = (height - crop) / 2;
                var graphics = square.createGraphics();
                try {
                    graphics.setRenderingHint(
                            RenderingHints.KEY_INTERPOLATION,
                            RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                    graphics.drawImage(decoded, 0, 0, SIDE, SIDE, x, y, x + crop, y + crop, null);
                } finally {
                    graphics.dispose();
                    decoded.flush();
                }
                BufferedImage thumbnail = thumbnail(square);
                try {
                    return new Images(
                            encode(square, MAX_OUTPUT), encode(thumbnail, MAX_THUMB_OUTPUT));
                } finally {
                    square.flush();
                    thumbnail.flush();
                }
            } finally {
                reader.dispose();
            }
        } catch (IOException
                | IllegalArgumentException
                | IndexOutOfBoundsException
                | java.awt.color.CMMException bad) {
            throw invalid();
        }
    }

    private static byte[] encode(BufferedImage image, int max) throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var output = new MemoryCacheImageOutputStream(bytes)) {
            if (!ImageIO.write(image, "PNG", output)) throw invalid();
        }
        if (bytes.size() == 0 || bytes.size() > max) throw invalid();
        return bytes.toByteArray();
    }

    private static void pngContainer(byte[] bytes) {
        var crc = new CRC32();
        boolean data = false, dataEnded = false;
        for (int at = PNG.length; at <= bytes.length - 12; ) {
            int size = word(bytes, at);
            if (size < 0 || size > bytes.length - at - 12) throw invalid();
            int type = word(bytes, at + 4);
            if ((at == PNG.length) != (type == 0x49484452) || (type == 0x49484452 && size != 13))
                throw invalid();
            if (type == 0x6163544c || type == 0x6663544c || type == 0x66644154) throw invalid();
            crc.reset();
            crc.update(bytes, at + 4, size + 4);
            if ((int) crc.getValue() != word(bytes, at + size + 8)) throw invalid();
            at += size + 12;
            if (type == 0x49454e44) {
                if (!data || size != 0 || at != bytes.length) throw invalid();
                return;
            }
            if (type == 0x49444154) {
                if (dataEnded) throw invalid();
                data = true;
            } else if (data) dataEnded = true;
        }
        throw invalid();
    }

    private static void jpegContainer(byte[] bytes) {
        boolean inScan = false, scanned = false;
        for (int at = 2; at < bytes.length; ) {
            if (octet(bytes, at++) != 0xff) {
                if (inScan) continue;
                throw invalid();
            }
            while (at < bytes.length && octet(bytes, at) == 0xff) at++;
            if (at == bytes.length) throw invalid();
            int marker = octet(bytes, at++);
            if (inScan && (marker == 0 || marker >= 0xd0 && marker <= 0xd7)) continue;
            if (marker == 0xd9 && scanned && at == bytes.length) return;
            if (marker < 0xc0 || marker >= 0xd0 && marker <= 0xd9 || at > bytes.length - 2)
                throw invalid();
            int size = octet(bytes, at) << 8 | octet(bytes, at + 1);
            if (size < 2 || size > bytes.length - at) throw invalid();
            at += size;
            inScan = marker == 0xda;
            scanned |= inScan;
        }
        throw invalid();
    }

    private static int octet(byte[] bytes, int at) {
        return bytes[at] & 0xff;
    }

    private static int word(byte[] bytes, int at) {
        return octet(bytes, at) << 24
                | octet(bytes, at + 1) << 16
                | octet(bytes, at + 2) << 8
                | octet(bytes, at + 3);
    }

    private static ApiException invalid() {
        return new ApiException(ApiErrorCode.IMAGE_NOT_DISPLAYABLE);
    }

    private ProfileAvatar() {}
}
