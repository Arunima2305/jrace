package jrace.runtime;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;

/**
 * The static entry points that rewritten bytecode calls. Every method here is
 * referenced by name and descriptor from {@code jrace.instrument.MethodInstrumenter},
 * so their signatures are part of the instrumentation contract.
 *
 * <p>Calls such as {@code thread.start()} or {@code lock.unlock()} are replaced
 * by a call to the matching static helper below, which records the event and
 * then performs the original operation. The receiver becomes the first
 * argument, so the operand stack is unchanged.
 */
public final class Hooks {
    private static final int NON_REENTRANT_LOCK =
            Metadata.apiId("java/util/concurrent/locks/Lock (not a ReentrantLock)");

    private static volatile EventSink sink = EventSink.NONE;

    private Hooks() {
    }

    public static void install(EventSink s) {
        sink = s == null ? EventSink.NONE : s;
    }

    public static EventSink sink() {
        return sink;
    }

    // ---- memory accesses ---------------------------------------------------

    public static void read(Object obj, int fieldId, int site) {
        if (obj != null) { // a null receiver throws NullPointerException in the real access
            sink.read(obj, fieldId, site);
        }
    }

    public static void write(Object obj, int fieldId, int site) {
        if (obj != null) {
            sink.write(obj, fieldId, site);
        }
    }

    public static void readStatic(int fieldId, int site) {
        sink.read(null, fieldId, site);
    }

    public static void writeStatic(int fieldId, int site) {
        sink.write(null, fieldId, site);
    }

    // ---- volatile fields: release / acquire semantics -----------------------

    public static void volatileRead(Object obj, int fieldId) {
        if (obj != null) {
            sink.volatileRead(obj, fieldId);
        }
    }

    public static void volatileWrite(Object obj, int fieldId) {
        if (obj != null) {
            sink.volatileWrite(obj, fieldId);
        }
    }

    public static void volatileReadStatic(int fieldId) {
        sink.volatileRead(null, fieldId);
    }

    public static void volatileWriteStatic(int fieldId) {
        sink.volatileWrite(null, fieldId);
    }

    // ---- monitors -----------------------------------------------------------

    public static void acquire(Object lock) {
        if (lock != null) {
            sink.acquire(lock);
        }
    }

    public static void release(Object lock) {
        if (lock != null) {
            sink.release(lock);
        }
    }

    /** Object.wait() releases the monitor and re-acquires it before returning. */
    public static void monitorWait(Object o) throws InterruptedException {
        boolean held = Thread.holdsLock(o);
        if (held) {
            sink.release(o);
        }
        try {
            o.wait();
        } finally {
            if (held) {
                sink.acquire(o);
            }
        }
    }

    public static void monitorWait(Object o, long millis) throws InterruptedException {
        boolean held = Thread.holdsLock(o);
        if (held) {
            sink.release(o);
        }
        try {
            o.wait(millis);
        } finally {
            if (held) {
                sink.acquire(o);
            }
        }
    }

    public static void monitorWait(Object o, long millis, int nanos) throws InterruptedException {
        boolean held = Thread.holdsLock(o);
        if (held) {
            sink.release(o);
        }
        try {
            o.wait(millis, nanos);
        } finally {
            if (held) {
                sink.acquire(o);
            }
        }
    }

    // ---- thread lifecycle ---------------------------------------------------

    public static void start(Thread t) {
        sink.fork(t);
        t.start();
    }

    public static void join(Thread t) throws InterruptedException {
        t.join();
        sink.join(t);
    }

    public static void join(Thread t, long millis) throws InterruptedException {
        t.join(millis);
        if (!t.isAlive()) { // a timed join may return early: only a terminated thread gives an edge
            sink.join(t);
        }
    }

    public static void join(Thread t, long millis, int nanos) throws InterruptedException {
        t.join(millis, nanos);
        if (!t.isAlive()) {
            sink.join(t);
        }
    }

    // ---- ReentrantLock --------------------------------------------------------

    public static void lock(Lock l) {
        l.lock();
        acquired(l);
    }

    public static void lockInterruptibly(Lock l) throws InterruptedException {
        l.lockInterruptibly();
        acquired(l);
    }

    public static boolean tryLock(Lock l) {
        boolean ok = l.tryLock();
        if (ok) {
            acquired(l);
        }
        return ok;
    }

    public static boolean tryLock(Lock l, long time, TimeUnit unit) throws InterruptedException {
        boolean ok = l.tryLock(time, unit);
        if (ok) {
            acquired(l);
        }
        return ok;
    }

    public static void unlock(Lock l) {
        if (l instanceof ReentrantLock) {
            // Only a real release creates an edge; an illegal unlock just throws below.
            if (((ReentrantLock) l).isHeldByCurrentThread()) {
                sink.release(l);
            }
        } else {
            sink.unmodelled(NON_REENTRANT_LOCK);
        }
        l.unlock();
    }

    private static void acquired(Lock l) {
        if (l instanceof ReentrantLock) {
            sink.acquire(l);
        } else {
            sink.unmodelled(NON_REENTRANT_LOCK);
        }
    }

    // ---- everything else --------------------------------------------------------

    public static void unmodelled(int apiId) {
        sink.unmodelled(apiId);
    }
}
