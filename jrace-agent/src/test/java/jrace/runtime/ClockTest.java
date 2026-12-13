package jrace.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

/** Vector clock and epoch operations, plus the weak identity map the shadow memory relies on. */
class ClockTest {

    private static VectorClock vc(int... values) {
        VectorClock v = new VectorClock();
        for (int i = 0; i < values.length; i++) {
            v.set(i, values[i]);
        }
        return v;
    }

    @Test
    void missingEntriesAreZero() {
        VectorClock v = vc(3);
        assertEquals(3, v.get(0));
        assertEquals(0, v.get(5));
    }

    @Test
    void joinTakesElementWiseMaximum() {
        VectorClock a = vc(1, 5, 0);
        a.join(vc(4, 2, 0, 7));
        assertEquals(4, a.get(0));
        assertEquals(5, a.get(1));
        assertEquals(0, a.get(2));
        assertEquals(7, a.get(3));
    }

    @Test
    void leqIsPartialOrder() {
        assertTrue(vc(1, 2).leq(vc(1, 2)));
        assertTrue(vc(1, 2).leq(vc(2, 2, 1)));
        assertFalse(vc(1, 3).leq(vc(2, 2)));
        assertFalse(vc(2, 2).leq(vc(1, 3))); // concurrent: neither is ⊑ the other
        assertTrue(new VectorClock().leq(vc(0)));
        assertFalse(vc(0, 0, 1).leq(vc(5, 5)));
    }

    @Test
    void firstExceedingNamesTheOffendingThread() {
        assertEquals(-1, vc(1, 2).firstExceeding(vc(1, 2)));
        assertEquals(1, vc(1, 3, 4).firstExceeding(vc(1, 2, 3)));
    }

    @Test
    void assignCopiesInsteadOfAliasing() {
        VectorClock src = vc(1, 2);
        VectorClock dst = new VectorClock();
        dst.assign(src);
        src.inc(0);
        assertEquals(1, dst.get(0));
    }

    @Test
    void epochPacksClockAndThread() {
        long e = Epoch.of(123_456, 77);
        assertEquals(123_456, Epoch.clock(e));
        assertEquals(77, Epoch.tid(e));
        assertEquals("123456@77", Epoch.toString(e));
    }

    @Test
    void epochHappensBeforeChecksOneEntry() {
        VectorClock v = vc(0, 4, 9);
        assertTrue(Epoch.leq(Epoch.of(4, 1), v));
        assertFalse(Epoch.leq(Epoch.of(5, 1), v));
        assertTrue(Epoch.leq(Epoch.EMPTY, v));
        assertTrue(Epoch.leq(Epoch.EMPTY, new VectorClock()));
    }

    @Test
    void threadTickAdvancesEpoch() {
        ThreadRegistry r = new ThreadRegistry(null);
        ThreadState t = r.newDetached("t");
        long before = t.epoch();
        assertEquals(1, t.now());
        t.tick();
        assertEquals(2, t.now());
        assertEquals(Epoch.of(2, t.tid), t.epoch());
        assertTrue(before != t.epoch());
    }

    /** Equal but distinct keys must not collide, even if equals/hashCode are overridden. */
    @Test
    void weakIdentityMapUsesIdentity() {
        WeakIdentityMap<String> m = new WeakIdentityMap<>();
        String a = new String("same");
        String b = new String("same");
        assertNotSame(a, b);
        m.computeIfAbsent(a, k -> "A");
        m.computeIfAbsent(b, k -> "B");
        assertEquals("A", m.get(a));
        assertEquals("B", m.get(b));
        assertNull(m.get(new String("same")));
    }

    @Test
    void weakIdentityMapGrowsAndKeepsEntries() {
        WeakIdentityMap<Integer> m = new WeakIdentityMap<>();
        List<Object> keys = new ArrayList<>();
        for (int i = 0; i < 20_000; i++) {
            Object k = new Object();
            keys.add(k);
            m.computeIfAbsent(k, x -> keys.size());
        }
        assertEquals(20_000, m.size());
        for (int i = 0; i < keys.size(); i++) {
            assertEquals(i + 1, m.get(keys.get(i)));
        }
    }

    @Test
    void weakIdentityMapDropsCollectedKeys() throws InterruptedException {
        WeakIdentityMap<long[]> m = new WeakIdentityMap<>();
        for (int i = 0; i < 10_000; i++) {
            m.computeIfAbsent(new Object(), x -> new long[4]);
        }
        for (int i = 0; i < 50 && m.size() > 0; i++) {
            System.gc();
            Thread.sleep(20);
        }
        assertEquals(0, m.size(), "entries of unreachable keys must be expunged");
    }

    @Test
    void locationMapSeparatesObjectsFieldsAndStatics() {
        LocationMap<Object> m = new LocationMap<>();
        Object o1 = new Object();
        Object o2 = new Object();
        Object a = m.getOrCreate(o1, 1, Object::new);
        assertSame(a, m.getOrCreate(o1, 1, Object::new));
        assertNotSame(a, m.getOrCreate(o1, 2, Object::new));
        assertNotSame(a, m.getOrCreate(o2, 1, Object::new));
        Object s = m.getOrCreate(null, 1, Object::new);
        assertNotSame(a, s);
        assertSame(s, m.getOrCreate(null, 1, Object::new));
        assertSame(s, m.get(null, 1));
        m.getOrCreate(null, 500, Object::new); // statics array grows
        assertEquals(5, m.size());
        assertEquals(2, m.objects());
    }
}
