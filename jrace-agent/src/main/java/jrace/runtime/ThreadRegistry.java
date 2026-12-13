package jrace.runtime;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Owns every {@link ThreadState}. A thread started through an instrumented
 * {@code Thread.start()} gets its state from the parent at fork time; any other
 * thread (main, or one created by uninstrumented JDK code such as an executor)
 * gets a fresh state the first time it runs instrumented code.
 */
public final class ThreadRegistry {
    private static final int MAX_UNFORKED_NAMES = 50;

    private final List<ThreadState> byTid = new ArrayList<>();
    // Thread does not override equals/hashCode, so WeakHashMap behaves as an identity map here.
    private final Map<Thread, ThreadState> byThread = new WeakHashMap<>();
    private final ThreadLocal<ThreadState> current = ThreadLocal.withInitial(this::attachCurrent);
    private final Thread mainThread;
    private final List<String> unforked = new ArrayList<>();
    private int unforkedCount;

    /** @param mainThread the thread that runs main(); it is not reported as unforked. May be null. */
    public ThreadRegistry(Thread mainThread) {
        this.mainThread = mainThread;
    }

    /** The state of the calling thread. This is the per-event hot path: one ThreadLocal lookup. */
    public ThreadState current() {
        return current.get();
    }

    private synchronized ThreadState attachCurrent() {
        Thread t = Thread.currentThread();
        ThreadState s = byThread.get(t);
        if (s == null) {
            s = create(t, t.getName(), false);
            if (t != mainThread) {
                unforkedCount++;
                if (unforked.size() < MAX_UNFORKED_NAMES) {
                    unforked.add(t.getName());
                }
            }
        }
        return s;
    }

    /** The state for a thread about to be started by the current thread (fork). */
    public synchronized ThreadState forThread(Thread t) {
        ThreadState s = byThread.get(t);
        return s != null ? s : create(t, t.getName(), true);
    }

    /** The state of a thread, or null if it never ran instrumented code and was never forked. */
    public synchronized ThreadState lookup(Thread t) {
        return byThread.get(t);
    }

    /** A state not bound to any real thread; used by hand-built event traces in tests. */
    public synchronized ThreadState newDetached(String name) {
        ThreadState s = new ThreadState(byTid.size(), null, name, true);
        byTid.add(s);
        return s;
    }

    private ThreadState create(Thread t, String name, boolean forked) {
        ThreadState s = new ThreadState(byTid.size(), t, name, forked);
        byTid.add(s);
        byThread.put(t, s);
        return s;
    }

    public synchronized ThreadState byTid(int tid) {
        return tid >= 0 && tid < byTid.size() ? byTid.get(tid) : null;
    }

    public synchronized List<ThreadState> all() {
        return new ArrayList<>(byTid);
    }

    public synchronized List<String> unforkedNames() {
        return new ArrayList<>(unforked);
    }

    public synchronized int unforkedCount() {
        return unforkedCount;
    }
}
