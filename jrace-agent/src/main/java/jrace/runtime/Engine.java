package jrace.runtime;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicLong;

import jrace.detector.AccessDetector;
import jrace.detector.DualDetector;
import jrace.detector.FastTrackDetector;
import jrace.detector.RaceSink;
import jrace.detector.VectorClockDetector;
import jrace.report.Reporter;
import jrace.report.Summary;

/**
 * The production {@link EventSink}: looks up the calling thread's state,
 * applies synchronization rules in {@link SyncEngine}, and hands memory accesses
 * to the chosen {@link AccessDetector}. Events are processed inline in the
 * thread that caused them, so the analysis sees true program order.
 *
 * <p>No exception from JRace itself ever reaches the application: errors are
 * counted and the first few are printed.
 */
public final class Engine implements EventSink {
    private static final int MAX_MESSAGES = 20;

    private final ThreadRegistry threads;
    private final SyncEngine sync = new SyncEngine();
    private final AccessDetector detector;
    private final Reporter reporter;
    private final StackTable stacks;
    private final boolean fullStacks;
    private final AtomicLong internalErrors = new AtomicLong();
    private final AtomicLong disagreementCount = new AtomicLong();
    private final List<String> disagreements = new ArrayList<>();

    /**
     * @param detectorName fasttrack, vc (DJIT+), basicvc (vector clocks without time frames) or dual
     * @param mainThread   the program's main thread (not reported as started outside instrumented code)
     * @param fullStacks   capture a full stack for every access (slow; shows full traces for both accesses)
     * @param maxDepth     maximum stack depth kept in reports
     */
    public Engine(String detectorName, Thread mainThread, boolean fullStacks, int maxDepth) {
        this.threads = new ThreadRegistry(mainThread);
        this.stacks = new StackTable(maxDepth);
        this.fullStacks = fullStacks;
        this.reporter = new Reporter(threads, stacks, maxDepth);
        this.detector = createDetector(detectorName, reporter, this::onDisagreement);
    }

    public static AccessDetector createDetector(String name, RaceSink sink, DualDetector.DisagreementListener listener) {
        switch (name.toLowerCase()) {
            case "fasttrack":
            case "ft":
                return new FastTrackDetector(sink);
            case "vc":
            case "djit":
            case "djit+":
                return new VectorClockDetector(sink, true);
            case "basicvc":
                return new VectorClockDetector(sink, false);
            case "dual":
                return new DualDetector(new VectorClockDetector(RaceSink.NONE, true), new FastTrackDetector(sink), listener);
            default:
                throw new IllegalArgumentException(
                        "unknown detector '" + name + "' (use fasttrack, vc (DJIT+), basicvc or dual)");
        }
    }

    private void onDisagreement(String message) {
        disagreementCount.incrementAndGet();
        synchronized (disagreements) {
            if (disagreements.size() < MAX_MESSAGES) {
                disagreements.add(message);
                System.err.println("[jrace] " + message);
            }
        }
    }

    private void internal(Throwable t) {
        if (t instanceof VirtualMachineError) {
            throw (VirtualMachineError) t;
        }
        if (internalErrors.incrementAndGet() <= 5) {
            System.err.println("[jrace] internal error (the program continues): " + t);
            t.printStackTrace();
        }
    }

    private int site(int staticSite) {
        return fullStacks ? stacks.captureSite() : staticSite;
    }

    @Override
    public void read(Object obj, int fieldId, int site) {
        try {
            ThreadState t = threads.current();
            t.countRead();
            detector.read(t, obj, fieldId, site(site));
        } catch (Throwable e) {
            internal(e);
        }
    }

    @Override
    public void write(Object obj, int fieldId, int site) {
        try {
            ThreadState t = threads.current();
            t.countWrite();
            detector.write(t, obj, fieldId, site(site));
        } catch (Throwable e) {
            internal(e);
        }
    }

    @Override
    public void volatileRead(Object obj, int fieldId) {
        try {
            ThreadState t = threads.current();
            t.countSync();
            sync.volatileRead(t, obj, fieldId);
        } catch (Throwable e) {
            internal(e);
        }
    }

    @Override
    public void volatileWrite(Object obj, int fieldId) {
        try {
            ThreadState t = threads.current();
            t.countSync();
            sync.volatileWrite(t, obj, fieldId);
        } catch (Throwable e) {
            internal(e);
        }
    }

    @Override
    public void acquire(Object lock) {
        try {
            ThreadState t = threads.current();
            t.countSync();
            sync.acquire(t, lock);
        } catch (Throwable e) {
            internal(e);
        }
    }

    @Override
    public void release(Object lock) {
        try {
            ThreadState t = threads.current();
            t.countSync();
            sync.release(t, lock);
        } catch (Throwable e) {
            internal(e);
        }
    }

    @Override
    public void fork(Thread child) {
        try {
            ThreadState t = threads.current();
            t.countSync();
            sync.fork(t, threads.forThread(child));
        } catch (Throwable e) {
            internal(e);
        }
    }

    @Override
    public void join(Thread child) {
        try {
            ThreadState t = threads.current();
            t.countSync();
            ThreadState c = threads.lookup(child);
            if (c != null) {
                sync.join(t, c);
            }
        } catch (Throwable e) {
            internal(e);
        }
    }

    @Override
    public void unmodelled(int apiId) {
        try {
            threads.current().countUnmodelled(apiId);
        } catch (Throwable e) {
            internal(e);
        }
    }

    public AccessDetector detector() {
        return detector;
    }

    public ThreadRegistry threads() {
        return threads;
    }

    /** Builds the run summary. Safe to call while other threads are still running. */
    public Summary summary() {
        Summary s = new Summary();
        s.detector = detector.name();
        s.races.addAll(reporter.races());
        s.raceOccurrences = reporter.occurrences();
        s.unforkedThreads.addAll(threads.unforkedNames());
        s.unforkedThreadCount = threads.unforkedCount();
        s.disagreementCount = disagreementCount.get();
        synchronized (disagreements) {
            s.disagreements.addAll(disagreements);
        }
        s.internalErrors = internalErrors.get();

        long reads = 0;
        long writes = 0;
        long syncs = 0;
        Map<String, Long> unmodelled = new TreeMap<>();
        List<ThreadState> all = threads.all();
        for (ThreadState t : all) {
            reads += t.reads();
            writes += t.writes();
            syncs += t.syncs();
            long[] counts = t.unmodelledCounts();
            for (int i = 0; i < counts.length; i++) {
                if (counts[i] > 0) {
                    unmodelled.merge(Metadata.api(i), counts[i], Long::sum);
                }
            }
        }
        s.unmodelled.putAll(unmodelled);
        s.stats.put("threads", all.size());
        s.stats.put("reads", reads);
        s.stats.put("writes", writes);
        s.stats.put("syncEvents", syncs);
        s.stats.put("shadowLocations", detector.locations());
        s.stats.put("shadowBytesEstimate", detector.shadowBytes());
        if (detector instanceof FastTrackDetector) {
            s.stats.put("readSharedLocations", ((FastTrackDetector) detector).sharedLocations());
        }
        s.stats.put("locks", sync.trackedLocks());
        return s;
    }
}
