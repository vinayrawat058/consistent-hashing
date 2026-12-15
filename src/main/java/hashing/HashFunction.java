package hashing;

/** Maps a string to a position on the ring. */
@FunctionalInterface
public interface HashFunction {

    /** First 8 bytes of MD5. Slow but well known. */
    HashFunction MD5 = new Md5Hash();

    /** First 64 bits of MurmurHash3 (x64, 128-bit variant). Much faster than MD5. */
    HashFunction MURMUR3 = new Murmur3Hash();

    long hash(String value);
}
