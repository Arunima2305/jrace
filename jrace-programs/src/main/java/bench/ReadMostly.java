package bench;

import java.util.concurrent.locks.ReentrantLock;

/**
 * Read-mostly workload: a writer occasionally publishes a new immutable-by-
 * convention snapshot through a volatile field (under a ReentrantLock); many
 * readers read the current snapshot's fields concurrently. Every snapshot
 * field is read by all threads, so FastTrack keeps read vectors here: its
 * worst case.
 *
 * <p>Usage: {@code bench.ReadMostly [threads] [reads per thread]}
 */
public class ReadMostly {
    static final class Snapshot {
        int version;
        long a;
        long b;
        long c;
    }

    private final ReentrantLock writeLock = new ReentrantLock();
    private volatile Snapshot current;

    void publish(int version) {
        writeLock.lock();
        try {
            Snapshot s = new Snapshot();
            s.version = version;
            s.a = version * 3L;
            s.b = version * 5L;
            s.c = version * 7L;
            current = s;
        } finally {
            writeLock.unlock();
        }
    }

    public static void main(String[] args) throws InterruptedException {
        int threads = args.length > 0 ? Integer.parseInt(args[0]) : 4;
        int reads = args.length > 1 ? Integer.parseInt(args[1]) : 400_000;

        ReadMostly r = new ReadMostly();
        r.publish(1);
        Thread[] readers = new Thread[threads];
        long[] sums = new long[threads];
        for (int t = 0; t < threads; t++) {
            final int k = t;
            readers[t] = new Thread(() -> {
                long sum = 0;
                for (int i = 0; i < reads; i++) {
                    Snapshot s = r.current;
                    sum += s.a + s.b + s.c + s.version;
                    if (k == 0 && (i & 1023) == 0) {
                        r.publish(i);
                    }
                }
                sums[k] = sum;
            }, "reader-" + t);
            readers[t].start();
        }
        long total = 0;
        for (int t = 0; t < threads; t++) {
            readers[t].join();
            total += sums[t];
        }
        System.gc();
        System.out.println("ReadMostly threads=" + threads + " checksum=" + total);
    }
}
