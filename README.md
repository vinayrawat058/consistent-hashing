# Consistent Hashing

[![CI](https://github.com/vinayrawat058/consistent-hashing/actions/workflows/ci.yml/badge.svg)](https://github.com/vinayrawat058/consistent-hashing/actions/workflows/ci.yml)

A consistent hash ring with virtual nodes, written in plain Java with no runtime dependencies.
It includes a demo that measures how evenly keys are spread and how many keys move when servers join or leave.

## The problem

The simplest way to spread keys across `N` cache or database servers is `server = hash(key) % N`.
It works until `N` changes. Add one server and almost every key maps somewhere new, so nearly the whole cache misses at once.

Consistent hashing fixes this. When a server is added or removed, only about `1/N` of the keys move.
The same idea is used in Amazon Dynamo, Apache Cassandra, Riak and many memcached clients.

## How it works

Servers and keys are hashed onto the same circular space of 64-bit numbers (the "ring").
A key belongs to the first server found walking **clockwise** from the key's position, wrapping around at the end.

```mermaid
flowchart LR
    K1(["key: user:42"]) -- clockwise --> A["server-A#7"]
    K2(["key: cart:9"]) -- clockwise --> B["server-B#3"]
    K3(["key past the last node"]) -- wraps around --> F["first node on the ring"]
```

- **Adding a server** only takes keys from its clockwise neighbours. Nothing else moves.
- **Removing a server** hands its keys to the next servers clockwise. Nothing else moves.
- **Virtual nodes:** each server is placed on the ring many times (`server-A#0`, `server-A#1`, ...).
  With one point per server the ring is split into uneven arcs. With hundreds of points the arcs average out and the load evens out.

The ring is a `TreeMap<Long, String>`, so a lookup is a single `ceilingEntry` call: **O(log V)** for `V` virtual nodes in total.
Positions come from the first 8 bytes of an MD5 digest.

```java
HashRing ring = new HashRing(100);   // 100 virtual nodes per server
ring.addNode("server-A");
ring.addNode("server-B");
ring.addNode("server-C");

ring.getNode("user:42");             // -> "server-B" (always the same answer)
ring.removeNode("server-B");         // only server-B's keys move
```

## Results

Output of the demo (`Main.java`), using 10,000 keys and 4 servers.

**More virtual nodes means a more even spread** (a perfectly even split is 2,500 keys each):

| Virtual nodes per server | server-A | server-B | server-C | server-D | Max / min |
|---:|---:|---:|---:|---:|---:|
| 1    | 2,140 | 3,534 | 1,691 | 2,635 | 2.09x |
| 10   | 1,526 | 2,537 | 2,504 | 3,433 | 2.25x |
| 100  | 2,364 | 2,865 | 2,805 | 1,966 | 1.46x |
| 1000 | 2,584 | 2,512 | 2,425 | 2,479 | 1.07x |

**Changing the number of servers only moves a small share of keys:**

| Change | Keys moved with the ring | Keys moved with `hash % N` |
|---|---:|---:|
| Add `server-E` (4 → 5 servers) | 20.4% | 79.9% |
| Remove `server-B` (5 → 4 servers) | 18.6% | — |

Adding a fifth server should ideally move 1/5 = 20% of keys, and the ring moves 20.4%.
Every one of those keys goes **to** the new server. No key moves between the old servers.

## Running it

Requires Java 17 or newer. Maven is not needed; the included Maven Wrapper downloads it.

```bash
./mvnw test          # run the unit tests
./mvnw compile exec:java   # run the demo
```

On Windows, use `mvnw.cmd` instead of `./mvnw`.

## Tests

`HashRingTest` checks that:

- looking up a key on an empty ring throws an error
- the same key always maps to the same server
- rings built by adding servers in a different order give identical results
- keys that hash past the last node wrap around to the first node
- adding a server moves about 20% of keys, all of them to the new server
- removing a server moves only that server's keys
- with enough virtual nodes, every server gets close to its fair share

## Project layout

```
src/main/java/hashing/HashRing.java      the ring
src/main/java/hashing/Main.java          demo and measurements
src/test/java/hashing/HashRingTest.java  unit tests
```
