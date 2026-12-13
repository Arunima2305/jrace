package jrace.detector;

import jrace.runtime.Epoch;
import jrace.runtime.LocationMap;
import jrace.runtime.ThreadState;
import jrace.runtime.VectorClock;

/**
 * FastTrack (Flanagan and Freund, PLDI 2009). A location's last write is always
 * a single epoch c@t, because writes are totally ordered in race-free code. Its
 * reads are an epoch too, until several threads read concurrently; only then
 * does the read history inflate to a full vector, and the next ordered write
 * shrinks it back. Almost every access is O(1).
 *
 * <pre>
 * read(t, x):
 *   if R[x] == E(t): return                                same epoch
 *   if R[x] is shared and R[x][t] == C[t][t]: return       already recorded
 *   if not W[x] ≼ C[t]: write-read race
 *   if R[x] is shared:     R[x][t] := C[t][t]
 *   elif R[x] ≼ C[t]:      R[x] := E(t)                    exclusive
 *   else:                  R[x] := vector(R[x], E(t))      inflate
 * write(t, x):
 *   if W[x] == E(t): return                                same epoch
 *   if not W[x] ≼ C[t]: write-write race
 *   if R[x] is shared:
 *       if not R[x] ⊑ C[t]: read-write race
 *       R[x] := EMPTY                                      deflate
 *   elif not R[x] ≼ C[t]: read-write race
 *   W[x] := E(t)
 * </pre>
 *
 * The same-epoch checks run without taking the shadow lock: the epoch fields are
 * volatile, only thread t can store E(t), and only thread t writes slot t of a
 * read vector.
 */
public final class FastTrackDetector implements AccessDetector {
    /** Marks a read-shared location in {@link Shadow#r}; never equal to a real epoch. */
    static final long SHARED = -1L;

    static final class Shadow {
        volatile long w = Epoch.EMPTY;
        volatile long r = Epoch.EMPTY;
        int wSite = -1;
        int rSite = -1;
        /** Non-null only while the location is read-shared. */
        volatile VectorClock rvc;
        int[] rSites;
    }

    private final LocationMap<Shadow> shadows = new LocationMap<>();
    private final RaceSink sink;

    public FastTrackDetector(RaceSink sink) {
        this.sink = sink;
    }

    @Override
    public String name() {
        return "fasttrack";
    }

    @Override
    public int read(ThreadState t, Object obj, int fieldId, int site) {
        Shadow s = shadows.getOrCreate(obj, fieldId, Shadow::new);
        long e = t.epoch();
        if (s.r == e) {
            return 0; // read same epoch
        }
        int now = Epoch.clock(e);
        VectorClock shared = s.rvc;
        if (shared != null && shared.get(t.tid) == now) {
            // Read shared, same epoch, checked without the lock. Only thread t writes
            // slot t, so a stale view can only miss (and take the slow path), never
            // wrongly match.
            return 0;
        }
        synchronized (s) {
            if (s.r == e) {
                return 0;
            }
            VectorClock rv = s.rvc;
            if (rv != null && rv.get(t.tid) == now) {
                return 0; // read shared, same epoch
            }
            int races = 0;
            long w = s.w;
            if (!Epoch.leq(w, t.clock)) {
                races = RaceKind.WRITE_READ;
                sink.race(RaceKind.WRITE_READ, fieldId, obj, t, site, Epoch.tid(w), s.wSite);
            }
            if (rv != null) {
                rv.set(t.tid, now); // read shared: update one slot
                s.rSites = VectorClockDetector.setSite(s.rSites, t.tid, site);
            } else {
                long r = s.r;
                if (Epoch.leq(r, t.clock)) {
                    s.r = e; // read exclusive: replace the epoch
                    s.rSite = site;
                } else {
                    // concurrent readers: inflate to a vector holding both reads
                    rv = new VectorClock();
                    rv.set(Epoch.tid(r), Epoch.clock(r));
                    rv.set(t.tid, now);
                    int[] sites = VectorClockDetector.setSite(new int[0], Epoch.tid(r), s.rSite);
                    s.rSites = VectorClockDetector.setSite(sites, t.tid, site);
                    s.rvc = rv;
                    s.r = SHARED;
                }
            }
            return races;
        }
    }

    @Override
    public int write(ThreadState t, Object obj, int fieldId, int site) {
        Shadow s = shadows.getOrCreate(obj, fieldId, Shadow::new);
        long e = t.epoch();
        if (s.w == e) {
            return 0; // write same epoch
        }
        synchronized (s) {
            if (s.w == e) {
                return 0;
            }
            int races = 0;
            long w = s.w;
            if (!Epoch.leq(w, t.clock)) {
                races |= RaceKind.WRITE_WRITE;
                sink.race(RaceKind.WRITE_WRITE, fieldId, obj, t, site, Epoch.tid(w), s.wSite);
            }
            VectorClock rv = s.rvc;
            if (rv != null) {
                int u = rv.firstExceeding(t.clock);
                if (u >= 0) {
                    races |= RaceKind.READ_WRITE;
                    sink.race(RaceKind.READ_WRITE, fieldId, obj, t, site, u, VectorClockDetector.siteAt(s.rSites, u));
                }
                s.r = Epoch.EMPTY; // write shared: deflate back to an epoch
                s.rSite = -1;
                s.rvc = null;
                s.rSites = null;
            } else {
                long r = s.r;
                if (!Epoch.leq(r, t.clock)) {
                    races |= RaceKind.READ_WRITE;
                    sink.race(RaceKind.READ_WRITE, fieldId, obj, t, site, Epoch.tid(r), s.rSite);
                }
            }
            s.wSite = site;
            s.w = e;
            return races;
        }
    }

    @Override
    public long locations() {
        return shadows.size();
    }

    /** Locations currently in read-shared (vector) mode. */
    public long sharedLocations() {
        long[] n = {0};
        shadows.forEach(s -> {
            if (s.rvc != null) {
                n[0]++;
            }
        });
        return n[0];
    }

    @Override
    public long shadowBytes() {
        long[] bytes = {0};
        shadows.forEach(s -> {
            bytes[0] += 40;
            VectorClock rv = s.rvc;
            if (rv != null) {
                bytes[0] += 2 * 24 + 8L * rv.capacity();
            }
        });
        return bytes[0];
    }
}
