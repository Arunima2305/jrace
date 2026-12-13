package jrace.runtime;

import java.lang.ref.WeakReference;
import java.util.Arrays;

/**
 * Per-thread detector state: a small integer id, the thread's vector clock C_t
 * and its current epoch E(t) = C_t[t]@t.
 *
 * <p>Only the owning thread mutates its clock, except that a parent updates the
 * child's clock before {@code start()} and after {@code join()}; the JVM orders
 * both.
 */
public final class ThreadState {
    public final int tid;
    public final VectorClock clock = new VectorClock();
    /** True when the thread was started through an instrumented Thread.start(). */
    public final boolean forked;

    private long epoch;
    private final WeakReference<Thread> thread;
    private volatile String name;

    // Event counters, written only by the owning thread on every event and summed at exit.
    // They live in the middle of their own array so that counters of different threads
    // never share a cache line (ThreadStates are allocated next to each other).
    private static final int READS = 8;
    private static final int WRITES = 9;
    private static final int SYNCS = 10;
    private final long[] counters = new long[19];
    private long[] unmodelled = new long[0];

    ThreadState(int tid, Thread thread, String name, boolean forked) {
        this.tid = tid;
        this.thread = new WeakReference<>(thread);
        this.name = name;
        this.forked = forked;
        clock.set(tid, 1);
        epoch = Epoch.of(1, tid);
    }

    /** E(t): the current epoch of this thread. */
    public long epoch() {
        return epoch;
    }

    /** C_t[t]: this thread's own clock entry. */
    public int now() {
        return Epoch.clock(epoch);
    }

    /** C_t[t] += 1, after a release-like operation. */
    public void tick() {
        clock.inc(tid);
        epoch = Epoch.of(clock.get(tid), tid);
    }

    /** The thread's current name if it is still reachable, else the last known name. */
    public String name() {
        Thread t = thread.get();
        if (t != null) {
            name = t.getName();
        }
        return name;
    }

    void countRead() {
        counters[READS]++;
    }

    void countWrite() {
        counters[WRITES]++;
    }

    void countSync() {
        counters[SYNCS]++;
    }

    public long reads() {
        return counters[READS];
    }

    public long writes() {
        return counters[WRITES];
    }

    public long syncs() {
        return counters[SYNCS];
    }

    void countUnmodelled(int apiId) {
        if (apiId >= unmodelled.length) {
            unmodelled = Arrays.copyOf(unmodelled, Math.max(apiId + 1, unmodelled.length * 2));
        }
        unmodelled[apiId]++;
    }

    long[] unmodelledCounts() {
        return unmodelled;
    }

    @Override
    public String toString() {
        return "T" + tid + "(" + name + ") " + clock;
    }
}
