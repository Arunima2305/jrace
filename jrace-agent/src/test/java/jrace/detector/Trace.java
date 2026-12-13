package jrace.detector;

import java.util.ArrayList;
import java.util.List;

import jrace.runtime.Engine;
import jrace.runtime.SyncEngine;
import jrace.runtime.ThreadRegistry;
import jrace.runtime.ThreadState;

/**
 * Feeds a hand-built event trace straight into a detector, independent of
 * instrumentation. Threads are detached ThreadStates: a thread created without
 * {@link #fork} is unordered with every other thread.
 */
final class Trace {
    final ThreadRegistry threads = new ThreadRegistry(null);
    final SyncEngine sync = new SyncEngine();
    final List<String> races = new ArrayList<>();
    final List<String> disagreements = new ArrayList<>();
    final AccessDetector detector;

    Trace(String detectorName) {
        detector = Engine.createDetector(detectorName,
                (kind, fieldId, target, cur, curSite, prevTid, prevSite) ->
                        races.add(RaceKind.label(kind) + " f" + fieldId + " T" + prevTid + "->T" + cur.tid),
                disagreements::add);
    }

    Trace(AccessDetector detector) {
        this.detector = detector;
    }

    ThreadState thread() {
        return threads.newDetached("T" + threads.all().size());
    }

    ThreadState fork(ThreadState parent) {
        ThreadState child = thread();
        sync.fork(parent, child);
        return child;
    }

    int rd(ThreadState t, Object obj, int field) {
        return detector.read(t, obj, field, -1);
    }

    int wr(ThreadState t, Object obj, int field) {
        return detector.write(t, obj, field, -1);
    }

    void acq(ThreadState t, Object lock) {
        sync.acquire(t, lock);
    }

    void rel(ThreadState t, Object lock) {
        sync.release(t, lock);
    }

    void join(ThreadState parent, ThreadState child) {
        sync.join(parent, child);
    }

    void vwr(ThreadState t, Object obj, int field) {
        sync.volatileWrite(t, obj, field);
    }

    void vrd(ThreadState t, Object obj, int field) {
        sync.volatileRead(t, obj, field);
    }
}
