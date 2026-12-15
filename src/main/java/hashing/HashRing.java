package hashing;

import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.locks.ReadWriteLock;
import java.util.concurrent.locks.ReentrantReadWriteLock;

/**
 * Consistent hash ring with virtual nodes.
 *
 * Every server is placed on the ring many times ("virtual nodes") so keys spread
 * evenly. A key belongs to the first virtual node found walking clockwise from
 * the key's hash.
 *
 * Thread-safe: lookups share a read lock, adding and removing servers take the write lock.
 */
public class HashRing {

    private final int virtualNodes;
    private final HashFunction hashFunction;

    /**
     * Position on the ring -> servers at that position, kept sorted by position.
     * A position almost always holds one server. If two virtual nodes hash to the
     * same position, the alphabetically first server owns it and the next one takes
     * over when it leaves, so the ring does not depend on the order servers were added.
     */
    private final TreeMap<Long, TreeSet<String>> ring = new TreeMap<>();

    /** Server -> number of virtual nodes it has on the ring. */
    private final Map<String, Integer> nodes = new HashMap<>();

    private final ReadWriteLock lock = new ReentrantReadWriteLock();

    public HashRing(int virtualNodes) {
        this(virtualNodes, HashFunction.MD5);
    }

    public HashRing(int virtualNodes, HashFunction hashFunction) {
        if (virtualNodes < 1) {
            throw new IllegalArgumentException("virtualNodes must be at least 1");
        }
        this.virtualNodes = virtualNodes;
        this.hashFunction = Objects.requireNonNull(hashFunction);
    }

    public void addNode(String node) {
        addNode(node, 1);
    }

    /** Adds a server with {@code weight} times the normal number of virtual nodes, so it gets about {@code weight} times the keys. */
    public void addNode(String node, int weight) {
        if (weight < 1) {
            throw new IllegalArgumentException("weight must be at least 1");
        }
        lock.writeLock().lock();
        try {
            if (nodes.containsKey(node)) {
                throw new IllegalArgumentException("already on the ring: " + node);
            }
            int count = virtualNodes * weight;
            for (int i = 0; i < count; i++) {
                ring.computeIfAbsent(position(node, i), p -> new TreeSet<>()).add(node);
            }
            nodes.put(node, count);
        } finally {
            lock.writeLock().unlock();
        }
    }

    /** Returns false if the server was not on the ring. */
    public boolean removeNode(String node) {
        lock.writeLock().lock();
        try {
            Integer count = nodes.remove(node);
            if (count == null) {
                return false;
            }
            for (int i = 0; i < count; i++) {
                ring.computeIfPresent(position(node, i), (p, owners) -> {
                    owners.remove(node);
                    return owners.isEmpty() ? null : owners;
                });
            }
            return true;
        } finally {
            lock.writeLock().unlock();
        }
    }

    public String getNode(String key) {
        lock.readLock().lock();
        try {
            if (ring.isEmpty()) {
                throw new IllegalStateException("ring is empty");
            }
            Map.Entry<Long, TreeSet<String>> entry = ring.ceilingEntry(hashFunction.hash(key));
            if (entry == null) {
                entry = ring.firstEntry(); // walked past the end: wrap around
            }
            return entry.getValue().first();
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * The first {@code count} distinct servers clockwise from the key: its owner
     * followed by the servers that should hold its replicas. Returns every server
     * if the ring has fewer than {@code count}.
     */
    public List<String> getNodes(String key, int count) {
        if (count < 1) {
            throw new IllegalArgumentException("count must be at least 1");
        }
        lock.readLock().lock();
        try {
            if (ring.isEmpty()) {
                throw new IllegalStateException("ring is empty");
            }
            int wanted = Math.min(count, nodes.size());
            Set<String> found = new LinkedHashSet<>();
            long h = hashFunction.hash(key);
            List<Collection<TreeSet<String>>> clockwise =
                    List.of(ring.tailMap(h, true).values(), ring.headMap(h, false).values());
            for (Collection<TreeSet<String>> arc : clockwise) {
                for (TreeSet<String> owners : arc) {
                    for (String node : owners) {
                        found.add(node);
                        if (found.size() == wanted) {
                            return List.copyOf(found);
                        }
                    }
                }
            }
            return List.copyOf(found);
        } finally {
            lock.readLock().unlock();
        }
    }

    /** The servers on the ring, sorted by name. */
    public Set<String> nodes() {
        lock.readLock().lock();
        try {
            return new TreeSet<>(nodes.keySet());
        } finally {
            lock.readLock().unlock();
        }
    }

    private long position(String node, int virtualNode) {
        return hashFunction.hash(node + "#" + virtualNode);
    }
}
