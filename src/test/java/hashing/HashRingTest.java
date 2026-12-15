package hashing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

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
            highest = Math.max(highest, HashRing.hash(server + "#0"));
        }
        String firstOnRing = null;
        long lowest = Long.MAX_VALUE;
        for (String server : SERVERS) {
            long h = HashRing.hash(server + "#0");
            if (h < lowest) {
                lowest = h;
                firstOnRing = server;
            }
        }

        boolean sawWrap = false;
        for (int i = 0; i < KEY_COUNT; i++) {
            String key = "key-" + i;
            if (HashRing.hash(key) > highest) {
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
}
