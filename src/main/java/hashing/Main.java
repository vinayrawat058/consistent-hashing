package hashing;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

public class Main {

    static final int KEY_COUNT = 10_000;

    public static void main(String[] args) {
        List<String> servers = List.of("server-A", "server-B", "server-C", "server-D");

        System.out.println("=== 1. Why virtual nodes matter ===");
        for (int vnodes : new int[] {1, 10, 100, 1000}) {
            HashRing ring = buildRing(servers, vnodes);
            System.out.printf("%4d virtual node(s) per server -> %s%n", vnodes, countKeys(ring));
        }

        HashRing ring = buildRing(servers, 100);
        Map<String, String> before = assignAll(ring);

        System.out.println("\n=== 2. Add server-E ===");
        ring.addNode("server-E");
        Map<String, String> afterAdd = assignAll(ring);
        printMoves(before, afterAdd);

        System.out.println("\n=== 3. Remove server-B ===");
        ring.removeNode("server-B");
        Map<String, String> afterRemove = assignAll(ring);
        printMoves(afterAdd, afterRemove);

        System.out.println("\n=== 4. Compare with plain hash % N (4 -> 5 servers) ===");
        int moved = 0;
        for (int i = 0; i < KEY_COUNT; i++) {
            long h = HashRing.hash("key-" + i);
            if (Math.floorMod(h, 4) != Math.floorMod(h, 5)) {
                moved++;
            }
        }
        System.out.printf("hash %% N moved %.1f%% of keys; the ring moved only ~1/5 (20%%).%n",
                100.0 * moved / KEY_COUNT);
    }

    static HashRing buildRing(List<String> servers, int vnodes) {
        HashRing ring = new HashRing(vnodes);
        servers.forEach(ring::addNode);
        return ring;
    }

    /** key -> server, for every test key. */
    static Map<String, String> assignAll(HashRing ring) {
        Map<String, String> owners = new HashMap<>();
        for (int i = 0; i < KEY_COUNT; i++) {
            String key = "key-" + i;
            owners.put(key, ring.getNode(key));
        }
        return owners;
    }

    static Map<String, Integer> countKeys(HashRing ring) {
        Map<String, Integer> counts = new TreeMap<>();
        assignAll(ring).values().forEach(server -> counts.merge(server, 1, Integer::sum));
        return counts;
    }

    /** Prints how many keys changed server, and from where to where. */
    static void printMoves(Map<String, String> before, Map<String, String> after) {
        Map<String, Integer> moves = new TreeMap<>();
        for (String key : before.keySet()) {
            String from = before.get(key);
            String to = after.get(key);
            if (!from.equals(to)) {
                moves.merge(from + " -> " + to, 1, Integer::sum);
            }
        }
        int total = moves.values().stream().mapToInt(Integer::intValue).sum();
        System.out.printf("%d of %d keys moved (%.1f%%)%n", total, KEY_COUNT, 100.0 * total / KEY_COUNT);
        moves.forEach((move, count) -> System.out.printf("  %-22s %d%n", move, count));
    }
}
