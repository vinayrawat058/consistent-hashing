package hashing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;

class HashRingTest {

    private static final List<String> SERVERS = List.of("server-A", "server-B", "server-C", "server-D");
    private static final int KEY_COUNT = 10_000;

    private static HashRing ringOf(List<String> servers, int virtualNodes) {
        HashRing ring = new HashRing(virtualNodes);
        servers.forEach(ring::addNode);
        return ring;
    }

    private static Map<String, String> assignAll(HashRing ring) {
        Map<String, String> owners = new HashMap<>();
        for (int i = 0; i < KEY_COUNT; i++) {
            owners.put("key-" + i, ring.getNode("key-" + i));
        }
        return owners;
    }

    @Test
    void emptyRingThrows() {
        assertThrows(IllegalStateException.class, () -> new HashRing(10).getNode("key"));
    }

    @Test
    void singleNodeOwnsEveryKey() {
        HashRing ring = ringOf(List.of("only"), 10);
        assignAll(ring).values().forEach(owner -> assertEquals("only", owner));
    }

    @Test
    void sameKeyAlwaysMapsToSameNode() {
        HashRing ring = ringOf(SERVERS, 100);
        String first = ring.getNode("user:42");
        for (int i = 0; i < 100; i++) {
            assertEquals(first, ring.getNode("user:42"));
        }
    }

    @Test
    void ringsBuiltInDifferentOrderAgree() {
        HashRing forward = ringOf(SERVERS, 100);
        HashRing reversed = ringOf(List.of("server-D", "server-C", "server-B", "server-A"), 100);
        assertEquals(assignAll(forward), assignAll(reversed));
    }

    @Test
    void keysPastTheLastPositionWrapAroundToTheFirstNode() {
        HashRing ring = ringOf(SERVERS, 1);
        long highest = Long.MIN_VALUE;
        for (String server : SERVERS) {
            highest = Math.max(highest, HashFunction.MD5.hash(server + "#0"));
        }
        String firstOnRing = null;
        long lowest = Long.MAX_VALUE;
        for (String server : SERVERS) {
            long h = HashFunction.MD5.hash(server + "#0");
            if (h < lowest) {
                lowest = h;
                firstOnRing = server;
            }
        }

        boolean sawWrap = false;
        for (int i = 0; i < KEY_COUNT; i++) {
            String key = "key-" + i;
            if (HashFunction.MD5.hash(key) > highest) {
                assertEquals(firstOnRing, ring.getNode(key));
                sawWrap = true;
            }
        }
        assertTrue(sawWrap, "expected at least one key to hash past the last node");
    }

    @Test
    void addingANodeOnlyMovesKeysToTheNewNode() {
        HashRing ring = ringOf(SERVERS, 100);
        Map<String, String> before = assignAll(ring);
        ring.addNode("server-E");
        Map<String, String> after = assignAll(ring);

        int moved = 0;
        for (String key : before.keySet()) {
            if (!before.get(key).equals(after.get(key))) {
                assertEquals("server-E", after.get(key));
                moved++;
            }
        }
        double fraction = (double) moved / KEY_COUNT;
        assertTrue(fraction > 0.10 && fraction < 0.30, "expected ~20% of keys to move, got " + fraction);
    }

    @Test
    void removingANodeOnlyMovesThatNodesKeys() {
        HashRing ring = ringOf(SERVERS, 100);
        Map<String, String> before = assignAll(ring);
        ring.removeNode("server-B");
        Map<String, String> after = assignAll(ring);

        for (String key : before.keySet()) {
            if (before.get(key).equals("server-B")) {
                assertNotEquals("server-B", after.get(key));
            } else {
                assertEquals(before.get(key), after.get(key));
            }
        }
        assertTrue(Set.of("server-A", "server-C", "server-D").containsAll(after.values()));
    }

    @Test
    void virtualNodesSpreadKeysEvenly() {
        Map<String, Integer> counts = new HashMap<>();
        assignAll(ringOf(SERVERS, 200)).values().forEach(s -> counts.merge(s, 1, Integer::sum));

        int fairShare = KEY_COUNT / SERVERS.size();
        counts.values().forEach(count ->
                assertTrue(Math.abs(count - fairShare) < fairShare * 0.25,
                        "server got " + count + " keys, fair share is " + fairShare));
    }

    @Test
    void addingTheSameNodeTwiceIsRejected() {
        HashRing ring = ringOf(SERVERS, 10);
        assertThrows(IllegalArgumentException.class, () -> ring.addNode("server-A"));
    }

    @Test
    void removingAnUnknownNodeReturnsFalse() {
        HashRing ring = ringOf(SERVERS, 10);
        assertFalse(ring.removeNode("server-Z"));
        assertTrue(ring.removeNode("server-A"));
        assertEquals(Set.of("server-B", "server-C", "server-D"), ring.nodes());
    }

    @Test
    void murmur3RingWorksLikeTheMd5Ring() {
        HashRing ring = new HashRing(200, HashFunction.MURMUR3);
        SERVERS.forEach(ring::addNode);
        Map<String, Integer> counts = new HashMap<>();
        assignAll(ring).values().forEach(s -> counts.merge(s, 1, Integer::sum));
        assertEquals(new HashSet<>(SERVERS), counts.keySet());
    }

    // Replication

    @Test
    void getNodesReturnsDistinctServersStartingWithTheOwner() {
        HashRing ring = ringOf(SERVERS, 100);
        for (int i = 0; i < 1_000; i++) {
            String key = "key-" + i;
            List<String> replicas = ring.getNodes(key, 3);
            assertEquals(3, replicas.size());
            assertEquals(3, new HashSet<>(replicas).size(), "replicas must be different servers");
            assertEquals(ring.getNode(key), replicas.get(0));
        }
    }

    @Test
    void getNodesReturnsEveryServerWhenAskedForMore() {
        HashRing ring = ringOf(SERVERS, 100);
        assertEquals(new HashSet<>(SERVERS), new HashSet<>(ring.getNodes("key", 10)));
    }

    @Test
    void replicasSurviveTheOwnerLeaving() {
        HashRing ring = ringOf(SERVERS, 100);
        List<String> before = ring.getNodes("user:42", 3);
        ring.removeNode(before.get(0));
        assertEquals(before.get(1), ring.getNode("user:42"),
                "the first replica should become the new owner");
    }

    @Test
    void getNodesRejectsBadArguments() {
        assertThrows(IllegalArgumentException.class, () -> ringOf(SERVERS, 10).getNodes("key", 0));
        assertThrows(IllegalStateException.class, () -> new HashRing(10).getNodes("key", 1));
    }

    // Weights

    @Test
    void weightedNodesGetProportionallyMoreKeys() {
        HashRing ring = new HashRing(200);
        ring.addNode("small", 1);
        ring.addNode("large", 3);
        Map<String, Integer> counts = new HashMap<>();
        assignAll(ring).values().forEach(s -> counts.merge(s, 1, Integer::sum));

        double ratio = (double) counts.get("large") / counts.get("small");
        assertTrue(ratio > 2.4 && ratio < 3.6, "expected about 3x the keys, got " + ratio);
    }

    @Test
    void removingAWeightedNodeRemovesAllItsVirtualNodes() {
        HashRing ring = new HashRing(50);
        ring.addNode("small", 1);
        ring.addNode("large", 4);
        ring.removeNode("large");
        assignAll(ring).values().forEach(owner -> assertEquals("small", owner));
    }

    // Collisions

    @Test
    void collidingPositionsGoToTheFirstServerByNameRegardlessOfOrder() {
        HashFunction everythingCollides = value -> 0L;
        HashRing ab = new HashRing(5, everythingCollides);
        ab.addNode("a");
        ab.addNode("b");
        HashRing ba = new HashRing(5, everythingCollides);
        ba.addNode("b");
        ba.addNode("a");

        assertEquals("a", ab.getNode("key"));
        assertEquals("a", ba.getNode("key"));
        assertEquals(List.of("a", "b"), ab.getNodes("key", 2));
    }

    @Test
    void removingAServerDoesNotRemoveAnotherServerAtTheSamePosition() {
        HashRing ring = new HashRing(5, value -> 0L);
        ring.addNode("a");
        ring.addNode("b");
        ring.removeNode("a");
        assertEquals("b", ring.getNode("key"));
    }

    // Thread safety

    @Test
    void lookupsAreSafeWhileServersJoinAndLeave() throws Exception {
        HashRing ring = ringOf(SERVERS, 100);
        ExecutorService pool = Executors.newFixedThreadPool(4);
        try {
            List<Future<?>> readers = new ArrayList<>();
            for (int t = 0; t < 3; t++) {
                readers.add(pool.submit(() -> {
                    for (int i = 0; i < 20_000; i++) {
                        String owner = ring.getNode("key-" + i);
                        assertTrue(owner.startsWith("server-"));
                        assertEquals(2, ring.getNodes("key-" + i, 2).size());
                    }
                }));
            }
            Future<?> writer = pool.submit(() -> {
                for (int i = 0; i < 200; i++) {
                    ring.addNode("server-temp");
                    ring.removeNode("server-temp");
                }
            });
            writer.get(30, TimeUnit.SECONDS);
            for (Future<?> reader : readers) {
                reader.get(30, TimeUnit.SECONDS); // rethrows any assertion failure from the thread
            }
        } finally {
            pool.shutdownNow();
        }
        assertEquals(new HashSet<>(SERVERS), ring.nodes());
    }
}
