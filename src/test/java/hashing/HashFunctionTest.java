package hashing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import org.junit.jupiter.api.Test;

class HashFunctionTest {

    // Expected values are the first 8 bytes of Guava's Hashing.murmur3_128(), read little-endian.

    @Test
    void murmur3MatchesReferenceForEmptyString() {
        assertEquals(0L, HashFunction.MURMUR3.hash(""));
    }

    @Test
    void murmur3MatchesReferenceForShortInput() {
        assertEquals(0xcbd8a7b341bd9b02L, HashFunction.MURMUR3.hash("hello"));
    }

    @Test
    void murmur3MatchesReferenceForInputLongerThanOneBlock() {
        assertEquals(0xe34bbc7bbc071b6cL, HashFunction.MURMUR3.hash("The quick brown fox jumps over the lazy dog"));
    }

    @Test
    void md5MatchesReference() {
        // MD5("hello") = 5d41402abc4b2a76b9719d911017c592
        assertEquals(0x5d41402abc4b2a76L, HashFunction.MD5.hash("hello"));
    }

    @Test
    void hashFunctionsAreDeterministicAndDiffer() {
        assertEquals(HashFunction.MURMUR3.hash("user:42"), HashFunction.MURMUR3.hash("user:42"));
        assertNotEquals(HashFunction.MURMUR3.hash("user:42"), HashFunction.MD5.hash("user:42"));
    }
}
