package jrace.detector;

import java.util.Arrays;

import jrace.runtime.LocationMap;
import jrace.runtime.ThreadState;
import jrace.runtime.VectorClock;

/**
 * The vector-clock baseline: every location keeps full vector clocks of the
 * last write and the last read by each thread, so each check costs O(n) for n
 * threads.
 *
 * <pre>
 * read(t, x):   if not W[x] ⊑ C[t]: write-read race
 *               R[x][t] := C[t][t]
 * write(t, x):  if not W[x] ⊑ C[t]: write-write race
 *               if not R[x] ⊑ C[t]: read-write race
 *               W[x][t] := C[t][t]
 * </pre>
 *
 * Two variants:
 * <ul>
 *   <li><b>DJIT+</b> (Pozniansky and Schuster), the default: a thread's accesses
 *       within one time frame (between two of its releases) need checking only
 *       once, so a repeated read with R[x][t] == C[t][t], or a repeated write with
 *       W[x][t] == C[t][t], returns at once. The checks themselves stay O(n).</li>
 *   <li><b>basic</b>: checks every access in full, as in the pseudo-code above.
 *       This is the "traditional vector-clock detector" of the FastTrack paper.</li>
 * </ul>
 */
public final class VectorClockDetector implements AccessDetector {

    static final class Shadow {
        final VectorClock w = new VectorClock();
        final VectorClock r = new VectorClock();
        int[] wSites = NO_SITES;
        int[] rSites = NO_SITES;
    }

    private static final int[] NO_SITES = new int[0];

    private final LocationMap<Shadow> shadows = new LocationMap<>();
    private final RaceSink sink;
    private final boolean timeFrames;

    /** DJIT+, with time-frame fast paths. */
    public VectorClockDetector(RaceSink sink) {
        this(sink, true);
    }

    /** @param timeFrames true for DJIT+, false for the basic vector-clock detector */
    public VectorClockDetector(RaceSink sink, boolean timeFrames) {
        this.sink = sink;
        this.timeFrames = timeFrames;
    }

    @Override
    public String name() {
        return timeFrames ? "djit+" : "basicvc";
    }

    @Override
    public int read(ThreadState t, Object obj, int fieldId, int site) {
        Shadow s = shadows.getOrCreate(obj, fieldId, Shadow::new);
        int now = t.now();
        // Same time frame: already checked. Only thread t writes slot t, so reading it
        // without the lock can only miss (and take the slow path), never wrongly match.
        if (timeFrames && s.r.get(t.tid) == now) {
            return 0;
        }
        synchronized (s) {
            int races = 0;
            int u = s.w.firstExceeding(t.clock);
            if (u >= 0) {
                races = RaceKind.WRITE_READ;
                sink.race(RaceKind.WRITE_READ, fieldId, obj, t, site, u, siteAt(s.wSites, u));
            }
            s.r.set(t.tid, now);
            s.rSites = setSite(s.rSites, t.tid, site);
            return races;
        }
    }

    @Override
    public int write(ThreadState t, Object obj, int fieldId, int site) {
        Shadow s = shadows.getOrCreate(obj, fieldId, Shadow::new);
        int now = t.now();
        if (timeFrames && s.w.get(t.tid) == now) {
            return 0;
        }
        synchronized (s) {
            int races = 0;
            int u = s.w.firstExceeding(t.clock);
            if (u >= 0) {
                races |= RaceKind.WRITE_WRITE;
                sink.race(RaceKind.WRITE_WRITE, fieldId, obj, t, site, u, siteAt(s.wSites, u));
            }
            int v = s.r.firstExceeding(t.clock);
            if (v >= 0) {
                races |= RaceKind.READ_WRITE;
                sink.race(RaceKind.READ_WRITE, fieldId, obj, t, site, v, siteAt(s.rSites, v));
            }
            s.w.set(t.tid, now);
            s.wSites = setSite(s.wSites, t.tid, site);
            return races;
        }
    }

    static int siteAt(int[] sites, int tid) {
        return sites != null && tid < sites.length ? sites[tid] : -1;
    }

    static int[] setSite(int[] sites, int tid, int site) {
        if (tid >= sites.length) {
            int old = sites.length;
            sites = Arrays.copyOf(sites, tid + 1);
            Arrays.fill(sites, old, tid + 1, -1);
        }
        sites[tid] = site;
        return sites;
    }

    @Override
    public long locations() {
        return shadows.size();
    }

    @Override
    public long shadowBytes() {
        long[] bytes = {0};
        shadows.forEach(s -> {
            // shadow + two clock objects + four arrays (headers), plus entries sized by thread ids
            bytes[0] += 24 + 2 * 16 + 4 * 16 + 4L * (s.w.capacity() + s.r.capacity() + s.wSites.length + s.rSites.length);
        });
        return bytes[0];
    }
}
