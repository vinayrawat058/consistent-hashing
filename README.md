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

The ring is a sorted `TreeMap` from position to server, so a lookup is a single `ceilingEntry` call: **O(log V)** for `V` virtual nodes in total.

## Features

- **Virtual nodes:** a configurable number of positions per server.
- **Replication:** `getNodes(key, n)` returns the key's owner followed by the next `n - 1` *different* servers clockwise.
  This is how Dynamo and Cassandra choose where to store copies. If the owner leaves, the first replica becomes the new owner, so the data is already there.
- **Weighted servers:** `addNode(server, weight)` gives a server `weight` times as many virtual nodes, so a server with twice the capacity gets about twice the keys.
- **Pluggable hash function:** MD5 (the default) or MurmurHash3, or any `HashFunction` you provide.
- **Safe with hash collisions:** if two virtual nodes land on the same position, the alphabetically first server owns it, and removing one server never removes another server's position.
  The result is the same whatever order servers were added in.
- **Thread-safe:** lookups share a read lock and run in parallel; adding and removing servers takes the write lock.

```java
HashRing ring = new HashRing(100, HashFunction.MURMUR3);  // 100 virtual nodes per server
ring.addNode("server-A");
ring.addNode("server-B");
ring.addNode("server-C", 2);         // twice the capacity, twice the keys

ring.getNode("user:42");             // -> owner, always the same answer
ring.getNodes("user:42", 3);         // -> owner plus 2 replicas, all different servers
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

**Weighted servers get keys in proportion to their weight** (100 virtual nodes per unit of weight):

| Server | Weight | Ideal keys | Actual keys |
|---|---:|---:|---:|
| small  | 1 | 1,429 | 1,300 |
| medium | 2 | 2,857 | 2,828 |
| large  | 4 | 5,714 | 5,872 |

**Replication** places each key on 3 different servers:

```
user:42     -> [server-C, server-D, server-B]
cart:9      -> [server-B, server-C, server-A]
order:1001  -> [server-D, server-B, server-A]
```

**MD5 vs MurmurHash3** (100 virtual nodes per server):

| Hash function | server-A | server-B | server-C | server-D | Time for 1M hashes |
|---|---:|---:|---:|---:|---:|
| MD5     | 2,364 | 2,865 | 2,805 | 1,966 | 169 ms |
| Murmur3 | 2,293 | 2,489 | 2,661 | 2,557 |  47 ms |

MurmurHash3 is about 3.5x faster. It was built for hash tables rather than security, and that's all a hash ring needs.
The timings are rough measurements from one run, not a proper benchmark.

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
- replicas are always different servers, and the first replica takes over when the owner leaves
- weighted servers get proportionally more keys, and removing one removes all of its virtual nodes
- colliding positions are resolved the same way regardless of insertion order, and removing one server never removes another's position
- lookups stay correct while other threads add and remove servers

`HashFunctionTest` checks MD5 and MurmurHash3 against published reference values.

## Project layout

```
src/main/java/hashing/HashRing.java          the ring
src/main/java/hashing/HashFunction.java      hash function interface
src/main/java/hashing/Md5Hash.java           MD5 implementation
src/main/java/hashing/Murmur3Hash.java       MurmurHash3 implementation
src/main/java/hashing/Main.java              demo and measurements
src/test/java/hashing/HashRingTest.java      ring tests
src/test/java/hashing/HashFunctionTest.java  hash function tests
```
