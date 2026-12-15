package hashing;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Map;
import java.util.TreeMap;

/**
 * Consistent hash ring with virtual nodes.
 *
 * Every server is placed on the ring many times ("virtual nodes") so keys spread
 * evenly. A key belongs to the first virtual node found walking clockwise from
 * the key's hash.
 */
public class HashRing {

    private final int virtualNodes;

    /** Position on the ring -> server name, kept sorted by position. */
    private final TreeMap<Long, String> ring = new TreeMap<>();

    public HashRing(int virtualNodes) {
        this.virtualNodes = virtualNodes;
    }

    public void addNode(String node) {
        for (int i = 0; i < virtualNodes; i++) {
            ring.put(hash(node + "#" + i), node);
        }
    }

    public void removeNode(String node) {
        for (int i = 0; i < virtualNodes; i++) {
            ring.remove(hash(node + "#" + i));
        }
    }

    public String getNode(String key) {
        if (ring.isEmpty()) {
            throw new IllegalStateException("ring is empty");
        }
        Map.Entry<Long, String> entry = ring.ceilingEntry(hash(key));
        if (entry == null) {
            entry = ring.firstEntry(); // walked past the end: wrap around
        }
        return entry.getValue();
    }

    /** First 8 bytes of MD5 as a long. */
    static long hash(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("MD5").digest(value.getBytes(StandardCharsets.UTF_8));
            long h = 0;
            for (int i = 0; i < 8; i++) {
                h = (h << 8) | (digest[i] & 0xFF);
            }
            return h;
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
