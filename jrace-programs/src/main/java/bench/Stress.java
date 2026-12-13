package bench;

/**
 * Synthetic overhead workload whose thread count varies, so the O(n) cost of
 * vector clocks shows against FastTrack's O(1) epochs as threads grow.
 *
 * <p>Each thread, per iteration:
 * <ul>
 *   <li>updates a node it owns (thread-local data: FastTrack same-epoch fast path),</li>
 *   <li>reads a configuration object shared read-only by all threads (read-shared),</li>
 *   <li>every 64 iterations, updates a shared total under a lock (synchronization).</li>
 * </ul>
 * Nodes stay reachable until the end so their shadow state counts toward memory.
 *
 * <p>Usage: {@code bench.Stress [threads] [iterations per thread] [nodes per thread]}
 */
public class Stress {
    static final class Config {
        int scale = 3;
        int offset = 1;
        int mask = 0xFFFF;
    }

    static final class Node {
        long value;
        int hits;
    }

    static final class Totals {
        long total;
    }

    public static void main(String[] args) throws InterruptedException {
        int threads = args.length > 0 ? Integer.parseInt(args[0]) : 4;
        int iterations = args.length > 1 ? Integer.parseInt(args[1]) : 400_000;
        int nodesPerThread = args.length > 2 ? Integer.parseInt(args[2]) : 4_000;

        Config config = new Config();
        Totals totals = new Totals();
        Object lock = new Object();
        Node[][] nodes = new Node[threads][nodesPerThread];
        for (int t = 0; t < threads; t++) {
            for (int i = 0; i < nodesPerThread; i++) {
                nodes[t][i] = new Node();
            }
        }

        long start = System.nanoTime();
        Thread[] workers = new Thread[threads];
        for (int t = 0; t < threads; t++) {
            final Node[] mine = nodes[t];
            workers[t] = new Thread(() -> {
                long local = 0;
                for (int i = 0; i < iterations; i++) {
                    Node n = mine[i % mine.length];
                    n.value = (n.value * config.scale + config.offset) & config.mask;
                    n.hits++;
                    local += n.value;
                    if ((i & 63) == 0) {
                        synchronized (lock) {
                            totals.total += local;
                        }
                        local = 0;
                    }
                }
            }, "worker-" + t);
            workers[t].start();
        }
        for (Thread w : workers) {
            w.join();
        }
        long ms = (System.nanoTime() - start) / 1_000_000;
        System.gc(); // measurement point: all nodes (and their shadow state) are still live
        System.out.println("Stress threads=" + threads + " total=" + totals.total + " time=" + ms + "ms"
                + " nodes=" + nodes.length * nodesPerThread);
    }
}
