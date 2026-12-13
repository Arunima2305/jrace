package jrace.runtime;

/**
 * The synchronization rules, shared by both detectors. Each rule creates a
 * happens-before edge:
 *
 * <pre>
 * acquire(t, m)        C_t := C_t ⊔ L_m
 * release(t, m)        L_m := copy(C_t);  C_t[t] += 1
 * fork(t, u)           C_u := C_u ⊔ C_t;  C_t[t] += 1
 * join(t, u)           C_t := C_t ⊔ C_u;  C_u[u] += 1
 * volatile write(t,v)  V_v := V_v ⊔ C_t;  C_t[t] += 1
 * volatile read(t, v)  C_t := C_t ⊔ V_v
 * </pre>
 *
 * Lock and volatile clocks live in weak identity maps, so they never keep a
 * lock object or volatile-holding object alive.
 */
public final class SyncEngine {
    /**
     * V_v for one volatile location, copy-on-write: a write publishes a fresh
     * snapshot, so the far more frequent reads join it without taking a lock.
     */
    private static final class VolatileClock {
        volatile VectorClock snapshot;
    }

    private final WeakIdentityMap<VectorClock> locks = new WeakIdentityMap<>();
    private final LocationMap<VolatileClock> volatiles = new LocationMap<>();

    public void acquire(ThreadState t, Object lock) {
        VectorClock l = locks.get(lock);
        if (l != null) {
            synchronized (l) {
                t.clock.join(l);
            }
        }
    }

    public void release(ThreadState t, Object lock) {
        VectorClock l = locks.computeIfAbsent(lock, k -> new VectorClock());
        synchronized (l) {
            l.assign(t.clock);
        }
        t.tick();
    }

    public void fork(ThreadState parent, ThreadState child) {
        synchronized (child) {
            child.clock.join(parent.clock);
        }
        parent.tick();
    }

    public void join(ThreadState parent, ThreadState child) {
        synchronized (child) {
            parent.clock.join(child.clock);
            child.tick();
        }
    }

    /** Called before the volatile write, so a reader that sees the new value also sees this clock. */
    public void volatileWrite(ThreadState t, Object obj, int fieldId) {
        VolatileClock v = volatiles.getOrCreate(obj, fieldId, VolatileClock::new);
        synchronized (v) {
            VectorClock old = v.snapshot;
            VectorClock next = old == null ? new VectorClock() : new VectorClock(old);
            next.join(t.clock);
            v.snapshot = next; // never mutated after publication
        }
        t.tick();
    }

    /** Called after the volatile read, for the same reason. */
    public void volatileRead(ThreadState t, Object obj, int fieldId) {
        VolatileClock v = volatiles.get(obj, fieldId);
        VectorClock snap = v == null ? null : v.snapshot;
        if (snap != null) {
            t.clock.join(snap);
        }
    }

    public int trackedLocks() {
        return locks.size();
    }
}
