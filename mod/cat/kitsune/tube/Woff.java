/*
 * KitsuTube (GPL-3.0). A WOFF 1.0 font unpacked into the TTF or OTF it wraps: Android reads only those.
 */
package cat.kitsune.tube;

import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

final class Woff {

    private static final int LIMIT = 64 << 20;

    static byte[] unpack(byte[] woff) {
        if (woff.length < 44 || u32(woff, 0) != 0x774F4646) throw broken();
        int flavor = u32(woff, 4), count = u16(woff, 12);
        if (count == 0 || 44 + 20L * count > woff.length) throw broken();
        long size = 12 + 16L * count;
        for (int i = 0; i < count; i++) {
            int length = u32(woff, 44 + 20 * i + 12);
            if (length < 0 || length > LIMIT) throw broken();
            size += length + 3 & ~3;
        }
        if (size > LIMIT) throw broken();
        byte[] out = new byte[(int) size];
        put32(out, 0, flavor);
        int power = Integer.highestOneBit(count);
        put16(out, 4, count);
        put16(out, 6, power * 16);
        put16(out, 8, Integer.numberOfTrailingZeros(power));
        put16(out, 10, count * 16 - power * 16);
        int at = 12 + 16 * count;
        for (int i = 0; i < count; i++) {
            int entry = 44 + 20 * i;
            int from = u32(woff, entry + 4), packed = u32(woff, entry + 8), length = u32(woff, entry + 12);
            if (from < 0 || packed < 0 || packed > length || (long) from + packed > woff.length) throw broken();
            if (packed == length) {
                System.arraycopy(woff, from, out, at, length);
            } else {
                Inflater inflater = new Inflater();
                try {
                    inflater.setInput(woff, from, packed);
                    int done = 0;
                    while (done < length) {
                        int n = inflater.inflate(out, at + done, length - done);
                        if (n == 0) throw broken();
                        done += n;
                    }
                } catch (DataFormatException bad) {
                    throw broken();
                } finally {
                    inflater.end();
                }
            }
            put32(out, 12 + 16 * i, u32(woff, entry));
            put32(out, 16 + 16 * i, u32(woff, entry + 16));
            put32(out, 20 + 16 * i, at);
            put32(out, 24 + 16 * i, length);
            at += length + 3 & ~3;
        }
        return out;
    }

    private static IllegalArgumentException broken() {
        return new IllegalArgumentException("Файл WOFF повреждён");
    }

    private static int u16(byte[] b, int at) {
        return (b[at] & 255) << 8 | b[at + 1] & 255;
    }

    private static int u32(byte[] b, int at) {
        return u16(b, at) << 16 | u16(b, at + 2);
    }

    private static void put16(byte[] b, int at, int value) {
        b[at] = (byte) (value >> 8);
        b[at + 1] = (byte) value;
    }

    private static void put32(byte[] b, int at, int value) {
        put16(b, at, value >>> 16);
        put16(b, at + 2, value);
    }
}
