package org.las.log.storage;

import java.io.*;
import java.util.zip.CRC32;

/** Classify the stored bytes, not the client file name or the previously recorded MIME type. */
enum ImageMotion {
    STILL,
    ANIMATED,
    POSSIBLY_ANIMATED,
    UNSAFE;

    static ImageMotion read(InputStream source, long length, int headerLimit) throws IOException {
        if (length < 8) return UNSAFE;
        var input = new DataInputStream(new BufferedInputStream(source, 8192));
        long signature = input.readLong();
        if (signature >>> 40 == 0xffd8ffL) return STILL;
        if (signature >>> 16 == 0x474946383761L || signature >>> 16 == 0x474946383961L)
            return POSSIBLY_ANIMATED;
        if (signature == 0x89504e470d0a1a0aL) return png(input, length, headerLimit);
        if (length >= 12
                && signature >>> 32 == 0x52494646L
                && input.readInt() == 0x57454250
                && Integer.toUnsignedLong(Integer.reverseBytes((int) signature)) == length - 8)
            return webp(input, length, headerLimit);
        return UNSAFE;
    }

    private static ImageMotion png(DataInputStream input, long length, int headerLimit)
            throws IOException {
        boolean animated = false, defaultFrame = false;
        for (long offset = 8; offset + 12 <= Math.min(length, headerLimit); ) {
            long size = Integer.toUnsignedLong(input.readInt());
            int kind = input.readInt();
            long next = offset + size + 12;
            if (next > length) return UNSAFE;
            if (offset == 8 && (kind != 0x49484452 || size != 13)) return UNSAFE;
            // IDAT is the full PNG default image: the first frame with an earlier fcTL,
            // or a separate static poster otherwise. Both can be decoded as a still.
            if (kind == 0x49444154) return animated ? ANIMATED : STILL;
            if (kind == 0x49454e44 || next > headerLimit) return UNSAFE;
            if (kind == 0x6163544c) {
                if (animated || size != 8) return UNSAFE;
                var control = input.readNBytes(8);
                if (control.length != 8 || (control[0] | control[1] | control[2] | control[3]) == 0)
                    return UNSAFE;
                var crc = new CRC32();
                crc.update(new byte[] {'a', 'c', 'T', 'L'});
                crc.update(control);
                if ((int) crc.getValue() != input.readInt()) return UNSAFE;
                animated = true;
                offset = next;
                continue;
            }
            if (kind == 0x6663544c) {
                if (!animated || defaultFrame || size != 26) return UNSAFE;
                defaultFrame = true;
            }
            input.skipNBytes(size + 4);
            offset = next;
        }
        return UNSAFE;
    }

    private static ImageMotion webp(DataInputStream input, long length, int headerLimit)
            throws IOException {
        int budget = headerLimit - 12;
        boolean image = false, animated = false, control = false;
        long offset = 12;
        while (offset + 8 <= length && budget >= 8) {
            int kind = input.readInt();
            long size = Integer.toUnsignedLong(Integer.reverseBytes(input.readInt()));
            long padded = size + (size & 1);
            budget -= 8;
            if (offset + 8 + padded > length) return UNSAFE;
            switch (kind) {
                case 0x56503858 -> { // VP8X
                    if (offset != 12 || size != 10 || budget < 1) return UNSAFE;
                    animated = (input.readUnsignedByte() & 2) != 0;
                    budget--;
                    input.skipNBytes(padded - 1);
                }
                case 0x414e494d -> { // ANIM
                    if (!animated || control || size != 6) return UNSAFE;
                    control = true;
                    input.skipNBytes(padded);
                }
                case 0x414e4d46 -> { // ANMF includes its frame header and nested image chunk.
                    return animated && control && size >= 24 ? ANIMATED : UNSAFE;
                }
                default -> {
                    if (kind == 0x56503820 || kind == 0x5650384c) image = true; // VP8, VP8L
                    input.skipNBytes(padded);
                }
            }
            offset += 8 + padded;
        }
        return !animated && image && offset == length ? STILL : UNSAFE;
    }
}
