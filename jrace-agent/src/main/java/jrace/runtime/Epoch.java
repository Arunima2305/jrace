package jrace.runtime;

/**
 * An epoch c@t packed into one long: the clock in the high 32 bits and the
 * thread id in the low 32 bits. {@link #EMPTY} is 0@0, which happens before
 * every vector clock, so it stands for "no access yet".
 */
public final class Epoch {
    public static final long EMPTY = 0L;

    private Epoch() {
    }

    public static long of(int clock, int tid) {
        return ((long) clock << 32) | (tid & 0xFFFF_FFFFL);
    }

    public static int clock(long epoch) {
        return (int) (epoch >>> 32);
    }

    public static int tid(long epoch) {
        return (int) epoch;
    }

    /** c@t ≼ V  iff  c ≤ V(t). One comparison: the O(1) check FastTrack is built on. */
    public static boolean leq(long epoch, VectorClock v) {
        return clock(epoch) <= v.get(tid(epoch));
    }

    public static String toString(long epoch) {
        return clock(epoch) + "@" + tid(epoch);
    }
}
