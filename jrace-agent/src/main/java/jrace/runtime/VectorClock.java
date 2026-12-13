package jrace.runtime;

import java.util.Arrays;

/**
 * A vector clock: one logical clock value per thread id. Entries beyond the
 * array length are implicitly zero, so the array only grows as far as the
 * largest thread id it has actually seen.
 *
 * <p>Not thread-safe: callers guard shared clocks (lock, volatile and shadow
 * clocks) with their own synchronization. A thread's own clock is only touched
 * by that thread, or by a parent before start / after join, which the JVM
 * already orders.
 */
public final class VectorClock {
    private static final int[] EMPTY = new int[0];

    private int[] v;

    public VectorClock() {
        v = EMPTY;
    }

    public VectorClock(VectorClock other) {
        v = other.v.clone();
    }

    public int get(int tid) {
        int[] a = v;
        return tid < a.length ? a[tid] : 0;
    }

    public void set(int tid, int clock) {
        ensure(tid);
        v[tid] = clock;
    }

    public void inc(int tid) {
        ensure(tid);
        v[tid]++;
    }

    private void ensure(int tid) {
        if (tid >= v.length) {
            v = Arrays.copyOf(v, tid + 1); // exact size: memory use stays proportional to threads seen
        }
    }

    /** this := this ⊔ other (element-wise maximum). */
    public void join(VectorClock other) {
        int[] o = other.v;
        if (o.length > v.length) {
            v = Arrays.copyOf(v, o.length);
        }
        int[] a = v;
        for (int i = 0; i < o.length; i++) {
            if (o[i] > a[i]) {
                a[i] = o[i];
            }
        }
    }

    /** this := copy(other). */
    public void assign(VectorClock other) {
        v = other.v.clone();
    }

    /** this ⊑ other: every entry of this is at most the matching entry of other. */
    public boolean leq(VectorClock other) {
        return firstExceeding(other) < 0;
    }

    /**
     * The smallest thread id u with this[u] &gt; other[u], or -1 when this ⊑ other.
     * Detectors use it both to test happens-before and to name the earlier access.
     */
    public int firstExceeding(VectorClock other) {
        int[] a = v;
        for (int i = 0; i < a.length; i++) {
            if (a[i] > other.get(i)) {
                return i;
            }
        }
        return -1;
    }

    /** Number of allocated entries; used for memory accounting. */
    public int capacity() {
        return v.length;
    }

    @Override
    public String toString() {
        return Arrays.toString(v);
    }
}
