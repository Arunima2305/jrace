package jrace.detector;

import static jrace.detector.RaceKind.READ_WRITE;
import static jrace.detector.RaceKind.WRITE_READ;
import static jrace.detector.RaceKind.WRITE_WRITE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import jrace.runtime.ThreadState;

/** Hand-built traces with known answers, run against DJIT+, FastTrack and the dual detector. */
class DetectorTraceTest {
    private static final int X = 1;
    private static final int Y = 2;
    private static final int V = 3;
    private final Object obj = new Object();
    private final Object m = new Object();

    @ParameterizedTest
    @ValueSource(strings = {"basicvc", "vc", "fasttrack", "dual"})
    void sameThreadNeverRaces(String d) {
        Trace tr = new Trace(d);
        ThreadState t = tr.thread();
        assertEquals(0, tr.wr(t, obj, X));
        assertEquals(0, tr.rd(t, obj, X));
        assertEquals(0, tr.wr(t, obj, X));
        assertEquals(0, tr.wr(t, null, X)); // static field
        assertTrue(tr.races.isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"basicvc", "vc", "fasttrack", "dual"})
    void unorderedWritesRace(String d) {
        Trace tr = new Trace(d);
        ThreadState a = tr.thread();
        ThreadState b = tr.thread();
        tr.wr(a, obj, X);
        assertEquals(WRITE_WRITE, tr.wr(b, obj, X));
    }

    @ParameterizedTest
    @ValueSource(strings = {"basicvc", "vc", "fasttrack", "dual"})
    void writeThenUnorderedReadRaces(String d) {
        Trace tr = new Trace(d);
        ThreadState a = tr.thread();
        ThreadState b = tr.thread();
        tr.wr(a, obj, X);
        assertEquals(WRITE_READ, tr.rd(b, obj, X));
    }

    @ParameterizedTest
    @ValueSource(strings = {"basicvc", "vc", "fasttrack", "dual"})
    void readThenUnorderedWriteRaces(String d) {
        Trace tr = new Trace(d);
        ThreadState a = tr.thread();
        ThreadState b = tr.thread();
        tr.rd(a, obj, X);
        assertEquals(READ_WRITE, tr.wr(b, obj, X));
    }

    @ParameterizedTest
    @ValueSource(strings = {"basicvc", "vc", "fasttrack", "dual"})
    void differentFieldsAndObjectsDoNotRace(String d) {
        Trace tr = new Trace(d);
        ThreadState a = tr.thread();
        ThreadState b = tr.thread();
        tr.wr(a, obj, X);
        assertEquals(0, tr.wr(b, obj, Y));
        assertEquals(0, tr.wr(b, new Object(), X));
        assertEquals(0, tr.wr(b, null, X)); // static X is a different location from obj.X
    }

    @ParameterizedTest
    @ValueSource(strings = {"basicvc", "vc", "fasttrack", "dual"})
    void concurrentReadsDoNotRace(String d) {
        Trace tr = new Trace(d);
        ThreadState main = tr.thread();
        tr.wr(main, obj, X);
        ThreadState[] readers = new ThreadState[4];
        for (int i = 0; i < readers.length; i++) {
            readers[i] = tr.fork(main);
        }
        for (int round = 0; round < 3; round++) {
            for (ThreadState r : readers) {
                assertEquals(0, tr.rd(r, obj, X));
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"basicvc", "vc", "fasttrack", "dual"})
    void lockReleaseAcquireOrdersAccesses(String d) {
        Trace tr = new Trace(d);
        ThreadState a = tr.thread();
        ThreadState b = tr.thread();
        tr.acq(a, m);
        tr.wr(a, obj, X);
        tr.rel(a, m);
        tr.acq(b, m);
        assertEquals(0, tr.rd(b, obj, X));
        assertEquals(0, tr.wr(b, obj, X));
        tr.rel(b, m);
    }

    @ParameterizedTest
    @ValueSource(strings = {"basicvc", "vc", "fasttrack", "dual"})
    void differentLocksDoNotOrder(String d) {
        Trace tr = new Trace(d);
        ThreadState a = tr.thread();
        ThreadState b = tr.thread();
        tr.acq(a, m);
        tr.wr(a, obj, X);
        tr.rel(a, m);
        Object other = new Object();
        tr.acq(b, other);
        assertEquals(WRITE_WRITE, tr.wr(b, obj, X));
    }

    @ParameterizedTest
    @ValueSource(strings = {"basicvc", "vc", "fasttrack", "dual"})
    void lockOrderingIsTransitive(String d) {
        Trace tr = new Trace(d);
        Object m2 = new Object();
        ThreadState a = tr.thread();
        ThreadState b = tr.thread();
        ThreadState c = tr.thread();
        tr.wr(a, obj, X);
        tr.acq(a, m);
        tr.rel(a, m);
        tr.acq(b, m);
        tr.rel(b, m);
        tr.acq(b, m2);
        tr.rel(b, m2);
        tr.acq(c, m2);
        assertEquals(0, tr.rd(c, obj, X));
    }

    @ParameterizedTest
    @ValueSource(strings = {"basicvc", "vc", "fasttrack", "dual"})
    void forkOrdersParentsPastBeforeChild(String d) {
        Trace tr = new Trace(d);
        ThreadState parent = tr.thread();
        tr.wr(parent, obj, X);
        ThreadState child = tr.fork(parent);
        assertEquals(0, tr.rd(child, obj, X));
        assertEquals(0, tr.wr(child, obj, X));
        // ...but the parent's later accesses are concurrent with the child's read and write
        assertEquals(WRITE_WRITE | READ_WRITE, tr.wr(parent, obj, X));
    }

    @ParameterizedTest
    @ValueSource(strings = {"basicvc", "vc", "fasttrack", "dual"})
    void joinOrdersChildBeforeParent(String d) {
        Trace tr = new Trace(d);
        ThreadState parent = tr.thread();
        ThreadState child = tr.fork(parent);
        tr.wr(child, obj, X);
        tr.join(parent, child);
        assertEquals(0, tr.rd(parent, obj, X));
        assertEquals(0, tr.wr(parent, obj, X));
    }

    @ParameterizedTest
    @ValueSource(strings = {"basicvc", "vc", "fasttrack", "dual"})
    void volatileWriteThenReadPublishes(String d) {
        Trace tr = new Trace(d);
        ThreadState a = tr.thread();
        ThreadState b = tr.thread();
        tr.wr(a, obj, X);
        tr.vwr(a, obj, V);
        tr.vrd(b, obj, V);
        assertEquals(0, tr.rd(b, obj, X));
    }

    @ParameterizedTest
    @ValueSource(strings = {"basicvc", "vc", "fasttrack", "dual"})
    void volatileReadBeforeTheWriteDoesNotPublish(String d) {
        Trace tr = new Trace(d);
        ThreadState a = tr.thread();
        ThreadState b = tr.thread();
        tr.vrd(b, obj, V);
        tr.wr(a, obj, X);
        tr.vwr(a, obj, V);
        assertEquals(WRITE_READ, tr.rd(b, obj, X));
    }

    /** FastTrack inflates to a read vector here; the ordered write must check every reader, then deflate. */
    @ParameterizedTest
    @ValueSource(strings = {"basicvc", "vc", "fasttrack", "dual"})
    void readSharedThenOrderedWrite(String d) {
        Trace tr = new Trace(d);
        ThreadState main = tr.thread();
        ThreadState r1 = tr.fork(main);
        ThreadState r2 = tr.fork(main);
        ThreadState r3 = tr.fork(main);
        tr.rd(r1, obj, X);
        tr.rd(r2, obj, X);
        tr.rd(r3, obj, X);
        tr.join(main, r1);
        tr.join(main, r2);
        tr.join(main, r3);
        assertEquals(0, tr.wr(main, obj, X));
        // after the deflating write, a new unordered reader races with it
        ThreadState late = tr.thread();
        assertEquals(WRITE_READ, tr.rd(late, obj, X));
    }

    @ParameterizedTest
    @ValueSource(strings = {"basicvc", "vc", "fasttrack", "dual"})
    void readSharedWithOneUnjoinedReaderRaces(String d) {
        Trace tr = new Trace(d);
        ThreadState main = tr.thread();
        ThreadState r1 = tr.fork(main);
        ThreadState r2 = tr.fork(main);
        tr.rd(r1, obj, X);
        tr.rd(r2, obj, X);
        tr.join(main, r1); // r2 is never joined
        assertEquals(READ_WRITE, tr.wr(main, obj, X));
    }

    @ParameterizedTest
    @ValueSource(strings = {"basicvc", "vc", "fasttrack", "dual"})
    void writeRacingWithBothWriteAndReadReportsBoth(String d) {
        Trace tr = new Trace(d);
        ThreadState a = tr.thread();
        ThreadState b = tr.thread();
        ThreadState c = tr.thread();
        tr.wr(a, obj, X);
        tr.acq(a, m);
        tr.rel(a, m);
        tr.acq(b, m);
        tr.rd(b, obj, X); // ordered after a's write: no race
        assertEquals(WRITE_WRITE | READ_WRITE, tr.wr(c, obj, X));
    }

    /**
     * The one documented difference at a first race: after a write deflates the
     * read vector, FastTrack forgets the earlier reads. A write that races with
     * that write is reported by both, but only DJIT+ also names the reads.
     */
    @org.junit.jupiter.api.Test
    void fastTrackForgetsReadsOrderedBeforeADeflatingWrite() {
        int[] kinds = new int[2];
        String[] names = {"vc", "fasttrack"};
        for (int i = 0; i < 2; i++) {
            Trace tr = new Trace(names[i]);
            ThreadState main = tr.thread();
            ThreadState r1 = tr.fork(main);
            ThreadState r2 = tr.fork(main);
            tr.rd(r1, obj, X);
            tr.rd(r2, obj, X);
            tr.join(main, r1);
            tr.join(main, r2);
            assertEquals(0, tr.wr(main, obj, X)); // ordered after both reads; FastTrack deflates
            kinds[i] = tr.wr(tr.thread(), obj, X); // unordered with everything
        }
        assertEquals(WRITE_WRITE | READ_WRITE, kinds[0]);
        assertEquals(WRITE_WRITE, kinds[1]);
        // The dual detector accepts this: same verdict, FastTrack's kinds are a subset.
        Trace dual = new Trace("dual");
        ThreadState main = dual.thread();
        ThreadState r1 = dual.fork(main);
        ThreadState r2 = dual.fork(main);
        dual.rd(r1, obj, X);
        dual.rd(r2, obj, X);
        dual.join(main, r1);
        dual.join(main, r2);
        dual.wr(main, obj, X);
        dual.wr(dual.thread(), obj, X);
        assertTrue(dual.disagreements.isEmpty(), dual.disagreements.toString());
    }

    @ParameterizedTest
    @ValueSource(strings = {"basicvc", "vc", "fasttrack"})
    void reportNamesTheEarlierThread(String d) {
        Trace tr = new Trace(d);
        ThreadState a = tr.thread();
        ThreadState b = tr.thread();
        tr.wr(a, obj, X);
        tr.wr(b, obj, X);
        assertEquals("write-write f" + X + " T" + a.tid + "->T" + b.tid, tr.races.get(0));
    }
}
