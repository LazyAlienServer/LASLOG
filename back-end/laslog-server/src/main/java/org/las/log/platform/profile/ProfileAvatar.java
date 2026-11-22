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
    private static final int MAX_OUTPUT = 320 * 1024;
    private static final int MAX_SIDE = 2048;
    private static final int SIDE = 256;
    private static final byte[] PNG = {(byte) 137, 80, 78, 71, 13, 10, 26, 10};

    static byte[] receive(InputStream input, int size) {
        byte[] source = new byte[size];
        try {
            if (input.readNBytes(source, 0, size) != size || input.read() != -1) {
                throw new ApiException(ApiErrorCode.FILE_CONTENT_INVALID);
            }
        } catch (IOException unreadable) {
            throw new ApiException(ApiErrorCode.FILE_CONTENT_INVALID);
        }
        return normalize(source);
    }

    private static byte[] normalize(byte[] source) {
        String format;
        if (source.length >= PNG.length && Arrays.equals(source, 0, PNG.length, PNG, 0, PNG.length)) {
            pngContainer(source);
            format = "PNG";
        } else if (source.length >= 4 && octet(source, 0) == 0xff && octet(source, 1) == 0xd8) {
            jpegContainer(source);
            format = "JPEG";
        } else {
            throw invalid();
        }
        try (var input = new MemoryCacheImageInputStream(new ByteArrayInputStream(source))) {
            var reader = ImageIO.getImageReadersByFormatName(format).next();
            try {
                reader.setInput(input, true, true);
                reader.addIIOReadWarningListener((ignored, warning) -> { throw invalid(); });
                int width = reader.getWidth(0), height = reader.getHeight(0);
                if (width < 1 || height < 1 || width > MAX_SIDE || height > MAX_SIDE) throw invalid();
                BufferedImage decoded = reader.read(0);
                if (decoded.getWidth() != width || decoded.getHeight() != height) throw invalid();
                var resized = new BufferedImage(SIDE, SIDE, BufferedImage.TYPE_INT_ARGB);
                int crop = Math.min(width, height), x = (width - crop) / 2, y = (height - crop) / 2;
                var graphics = resized.createGraphics();
                try {
                    graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                    graphics.drawImage(decoded, 0, 0, SIDE, SIDE, x, y, x + crop, y + crop, null);
                } finally {
                    graphics.dispose();
                }
                return encode(resized);
            } finally {
                reader.dispose();
            }
        } catch (IOException | IllegalArgumentException | IndexOutOfBoundsException | java.awt.color.CMMException bad) {
            throw invalid();
        }
    }

    private static byte[] encode(BufferedImage image) throws IOException {
        // The only input is a fixed-size, newly allocated ARGB raster. No input metadata survives.
        var bytes = new ByteArrayOutputStream();
        try (var output = new MemoryCacheImageOutputStream(bytes)) {
            if (!ImageIO.write(image, "PNG", output)) throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        }
        if (bytes.size() == 0 || bytes.size() > MAX_OUTPUT) throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        return bytes.toByteArray();
    }

    private static void pngContainer(byte[] bytes) {
        var crc = new CRC32();
        boolean data = false, dataEnded = false;
        for (int at = PNG.length; at <= bytes.length - 12;) {
            int size = word(bytes, at);
            if (size < 0 || size > bytes.length - at - 12) throw invalid();
            int type = word(bytes, at + 4);
            if ((at == PNG.length) != (type == 0x49484452) || (type == 0x49484452 && size != 13)) throw invalid();
            if (type == 0x6163544c || type == 0x6663544c || type == 0x66644154) throw invalid(); // APNG
            crc.reset();
            crc.update(bytes, at + 4, size + 4);
            if ((int) crc.getValue() != word(bytes, at + size + 8)) throw invalid();
            at += size + 12;
            if (type == 0x49454e44) { // IEND
                if (!data || size != 0 || at != bytes.length) throw invalid();
                return;
            }
            if (type == 0x49444154) { // IDAT
                if (dataEnded) throw invalid();
                data = true;
            } else if (data) dataEnded = true;
        }
        throw invalid();
    }

    private static void jpegContainer(byte[] bytes) {
        boolean inScan = false, scanned = false;
        for (int at = 2; at < bytes.length;) {
            if (octet(bytes, at++) != 0xff) {
                if (inScan) continue;
                throw invalid();
            }
            while (at < bytes.length && octet(bytes, at) == 0xff) at++;
            if (at == bytes.length) throw invalid();
            int marker = octet(bytes, at++);
            if (inScan && (marker == 0 || marker >= 0xd0 && marker <= 0xd7)) continue;
            if (marker == 0xd9 && scanned && at == bytes.length) return;
            if (marker < 0xc0 || marker >= 0xd0 && marker <= 0xd9 || at > bytes.length - 2) throw invalid();
            int size = octet(bytes, at) << 8 | octet(bytes, at + 1);
            if (size < 2 || size > bytes.length - at) throw invalid();
            at += size;
            inScan = marker == 0xda;
            scanned |= inScan;
        }
        throw invalid();
    }

    private static int octet(byte[] bytes, int at) { return bytes[at] & 0xff; }
    private static int word(byte[] bytes, int at) {
        return octet(bytes, at) << 24 | octet(bytes, at + 1) << 16 | octet(bytes, at + 2) << 8 | octet(bytes, at + 3);
    }
    private static ApiException invalid() { return new ApiException(ApiErrorCode.IMAGE_NOT_DISPLAYABLE); }
    private ProfileAvatar() { }
}
