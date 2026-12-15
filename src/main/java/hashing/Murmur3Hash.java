package hashing;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

/**
 * MurmurHash3 x64 128-bit with seed 0, returning the first 64 bits (h1).
 * Matches the reference implementation and Guava's {@code murmur3_128()}.
 */
final class Murmur3Hash implements HashFunction {

    private static final long C1 = 0x87c37b91114253d5L;
    private static final long C2 = 0x4cf5ad432745937fL;

    @Override
    public long hash(String value) {
        byte[] data = value.getBytes(StandardCharsets.UTF_8);
        ByteBuffer buffer = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        int length = data.length;
        int blocks = length / 16;
        long h1 = 0;
        long h2 = 0;

        for (int i = 0; i < blocks; i++) {
            h1 ^= mixK1(buffer.getLong(i * 16));
            h1 = Long.rotateLeft(h1, 27) + h2;
            h1 = h1 * 5 + 0x52dce729;

            h2 ^= mixK2(buffer.getLong(i * 16 + 8));
            h2 = Long.rotateLeft(h2, 31) + h1;
            h2 = h2 * 5 + 0x38495ab5;
        }

        int tail = blocks * 16;
        int remaining = length - tail;
        long k1 = 0;
        long k2 = 0;
        for (int i = 0; i < remaining; i++) {
            long b = data[tail + i] & 0xFFL;
            if (i < 8) {
                k1 |= b << (8 * i);
            } else {
                k2 |= b << (8 * (i - 8));
            }
        }
        if (remaining > 8) {
            h2 ^= mixK2(k2);
        }
        if (remaining > 0) {
            h1 ^= mixK1(k1);
        }

        h1 ^= length;
        h2 ^= length;
        h1 += h2;
        h2 += h1;
        h1 = fmix64(h1);
        h2 = fmix64(h2);
        h1 += h2;
        return h1;
    }

    private static long mixK1(long k1) {
        return Long.rotateLeft(k1 * C1, 31) * C2;
    }

    private static long mixK2(long k2) {
        return Long.rotateLeft(k2 * C2, 33) * C1;
    }

    private static long fmix64(long k) {
        k ^= k >>> 33;
        k *= 0xff51afd7ed558ccdL;
        k ^= k >>> 33;
        k *= 0xc4ceb9fe1a85ec53L;
        k ^= k >>> 33;
        return k;
    }
}
