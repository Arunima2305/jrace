package jrace.detector;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import org.junit.jupiter.api.Test;

import jrace.runtime.ThreadState;

/**
 * Randomised differential test: thousands of random but well-formed event
 * traces (locks held by one thread at a time, threads joined only once they
 * are finished) run through the DualDetector, which fails on any DJIT+ /
 * FastTrack disagreement before a location's first race.
 */
class DifferentialTest {

    /** Override for a longer soak: mvn test -Djrace.traces=200000 -Djrace.seed=7 */
    private static final int TRACES = Integer.getInteger("jrace.traces", 3_000);

    @Test
    void djitAndFastTrackAgreeOnRandomTraces() {
        Random rnd = new Random(Long.getLong("jrace.seed", 20261208L));
        int racyTraces = 0;
        int cleanTraces = 0;
        for (int n = 0; n < TRACES; n++) {
            Trace tr = new Trace("dual");
            runRandomTrace(tr, rnd);
            assertEquals(List.of(), tr.disagreements, "trace " + n);
            if (tr.races.isEmpty()) {
                cleanTraces++;
            } else {
                racyTraces++;
            }
        }
        // The generator must exercise both outcomes, or the test proves nothing.
        assertTrue(racyTraces > TRACES / 10, "racy traces: " + racyTraces);
        assertTrue(cleanTraces > TRACES / 10, "race-free traces: " + cleanTraces);
    }

    private static void runRandomTrace(Trace tr, Random rnd) {
        Object[] objects = {new Object(), new Object(), null}; // null = static fields
        Object[] locks = {new Object(), new Object()};
        Object volatileHolder = new Object();
        Map<Object, ThreadState> owner = new HashMap<>();
        List<ThreadState> running = new ArrayList<>();
        List<ThreadState> finished = new ArrayList<>();
        Map<ThreadState, ThreadState> parentOf = new HashMap<>();
        Map<ThreadState, List<Object>> held = new HashMap<>();

        ThreadState main = tr.thread();
        running.add(main);
        held.put(main, new ArrayList<>());
        int maxThreads = 2 + rnd.nextInt(4);
        int threadsMade = 1;
        int steps = 20 + rnd.nextInt(80);

        for (int s = 0; s < steps; s++) {
            ThreadState t = running.get(rnd.nextInt(running.size()));
            int op = rnd.nextInt(100);
            if (op < 30) {
                tr.rd(t, objects[rnd.nextInt(objects.length)], 1 + rnd.nextInt(2));
            } else if (op < 55) {
                tr.wr(t, objects[rnd.nextInt(objects.length)], 1 + rnd.nextInt(2));
            } else if (op < 68) {
                Object l = locks[rnd.nextInt(locks.length)];
                if (!owner.containsKey(l)) {
                    tr.acq(t, l);
                    owner.put(l, t);
                    held.get(t).add(l);
                }
            } else if (op < 82) {
                List<Object> mine = held.get(t);
                if (!mine.isEmpty()) {
                    Object l = mine.remove(rnd.nextInt(mine.size()));
                    tr.rel(t, l);
                    owner.remove(l);
                }
            } else if (op < 88) {
                if (threadsMade < maxThreads) {
                    ThreadState c = tr.fork(t);
                    threadsMade++;
                    running.add(c);
                    held.put(c, new ArrayList<>());
                    parentOf.put(c, t);
                }
            } else if (op < 93) {
                // finish a lock-free child; a random running thread (not itself) joins it
                for (ThreadState c : new ArrayList<>(running)) {
                    if (c != main && held.get(c).isEmpty() && c != t) {
                        running.remove(c);
                        finished.add(c);
                        tr.join(t, c);
                        break;
                    }
                }
            } else if (op < 97) {
                tr.vwr(t, volatileHolder, 9);
            } else {
                tr.vrd(t, volatileHolder, 9);
            }
        }
        assertFalse(running.isEmpty());
    }

    /** The basic vector-clock detector (no time-frame fast paths) must agree with FastTrack too. */
    @Test
    void basicVectorClocksAndFastTrackAgreeOnRandomTraces() {
        Random rnd = new Random(42);
        for (int n = 0; n < TRACES; n++) {
            List<String> messages = new ArrayList<>();
            DualDetector dual = new DualDetector(new VectorClockDetector(RaceSink.NONE, false),
                    new FastTrackDetector(RaceSink.NONE), messages::add);
            runRandomTrace(new Trace(dual), rnd);
            assertEquals(List.of(), messages, "trace " + n);
        }
    }

    /** The differential check itself must catch a detector that misses races. */
    @Test
    void dualDetectorReportsADisagreement() {
        List<String> messages = new ArrayList<>();
        AccessDetector blind = new AccessDetector() {
            @Override
            public String name() {
                return "blind";
            }

            @Override
            public int read(ThreadState t, Object obj, int fieldId, int site) {
                return 0;
            }

            @Override
            public int write(ThreadState t, Object obj, int fieldId, int site) {
                return 0;
            }

            @Override
            public long locations() {
                return 0;
            }

            @Override
            public long shadowBytes() {
                return 0;
            }
        };
        DualDetector dual = new DualDetector(new VectorClockDetector(RaceSink.NONE), blind, messages::add);
        Trace tr = new Trace("vc");
        ThreadState a = tr.thread();
        ThreadState b = tr.thread();
        Object o = new Object();
        dual.write(a, o, 1, -1);
        dual.write(b, o, 1, -1);
        assertEquals(1, messages.size());
        assertTrue(messages.get(0).contains("DJIT+=write-write"), messages.get(0));
        // after the first race on the location, later differences are tolerated
        dual.write(a, o, 1, -1);
        assertEquals(1, messages.size());
    }
}
