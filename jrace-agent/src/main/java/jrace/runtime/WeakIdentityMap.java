package jrace.runtime;

import java.lang.ref.Reference;
import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.atomic.AtomicReferenceArray;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * A concurrent map keyed by object identity that holds its keys weakly, so
 * tracking an object never keeps it alive.
 *
 * <p>Identity matters: application classes may override equals/hashCode, and a
 * mutable hashCode would lose entries in a {@link java.util.WeakHashMap}.
 *
 * <p>Reads are lock-free (immutable chained entries published through an
 * {@link AtomicReferenceArray}); inserts and cleanup lock one of 64 segments.
 */
public final class WeakIdentityMap<V> {
    private static final int SEGMENT_BITS = 6;
    private static final int SEGMENTS = 1 << SEGMENT_BITS;

    /** Every live map, so a background thread can drop entries of collected keys promptly. */
    private static final List<WeakReference<WeakIdentityMap<?>>> MAPS = new ArrayList<>();
    private static final long CLEAN_INTERVAL_MS = 100;

    static {
        Thread cleaner = new Thread(WeakIdentityMap::cleanLoop, "jrace-cleaner");
        cleaner.setDaemon(true);
        cleaner.start();
    }

    private final Segment<V>[] segments;

    @SuppressWarnings("unchecked")
    public WeakIdentityMap() {
        segments = new Segment[SEGMENTS];
        for (int i = 0; i < SEGMENTS; i++) {
            segments[i] = new Segment<>();
        }
        synchronized (MAPS) {
            MAPS.add(new WeakReference<>(this));
        }
    }

    /**
     * Inserts also expunge, but a segment that sees no inserts would otherwise keep
     * the shadow state of dead objects until the next one.
     */
    private static void cleanLoop() {
        while (true) {
            try {
                Thread.sleep(CLEAN_INTERVAL_MS);
            } catch (InterruptedException e) {
                return;
            }
            List<WeakIdentityMap<?>> live = new ArrayList<>();
            synchronized (MAPS) {
                for (Iterator<WeakReference<WeakIdentityMap<?>>> it = MAPS.iterator(); it.hasNext(); ) {
                    WeakIdentityMap<?> m = it.next().get();
                    if (m == null) {
                        it.remove();
                    } else {
                        live.add(m);
                    }
                }
            }
            for (WeakIdentityMap<?> m : live) {
                for (Segment<?> s : m.segments) {
                    s.expungeIfPending();
                }
            }
        }
    }

    static int hash(Object key) {
        int h = System.identityHashCode(key);
        h ^= h >>> 16;
        h *= 0x85EBCA6B;
        h ^= h >>> 13;
        return h;
    }

    public V get(Object key) {
        int h = hash(key);
        return segments[h & (SEGMENTS - 1)].get(key, h);
    }

    public V computeIfAbsent(Object key, Function<Object, ? extends V> factory) {
        int h = hash(key);
        Segment<V> s = segments[h & (SEGMENTS - 1)];
        V v = s.get(key, h);
        return v != null ? v : s.putIfAbsent(key, h, factory);
    }

    /** Number of live keys (approximate under concurrent updates). */
    public int size() {
        int n = 0;
        for (Segment<V> s : segments) {
            n += s.size();
        }
        return n;
    }

    public void forEachValue(Consumer<? super V> action) {
        for (Segment<V> s : segments) {
            s.forEach(action);
        }
    }

    private static final class Entry<V> extends WeakReference<Object> {
        final int hash;
        final V value;
        final Entry<V> next;

        Entry(Object key, int hash, V value, Entry<V> next, ReferenceQueue<Object> queue) {
            super(key, queue);
            this.hash = hash;
            this.value = value;
            this.next = next;
        }
    }

    private static final class Segment<V> {
        private final ReferenceQueue<Object> queue = new ReferenceQueue<>();
        private volatile AtomicReferenceArray<Entry<V>> table = new AtomicReferenceArray<>(4);
        private int count;

        private static int index(int h, int length) {
            return (h >>> SEGMENT_BITS) & (length - 1);
        }

        V get(Object key, int h) {
            AtomicReferenceArray<Entry<V>> tab = table;
            for (Entry<V> e = tab.get(index(h, tab.length())); e != null; e = e.next) {
                if (e.hash == h && e.get() == key) {
                    return e.value;
                }
            }
            return null;
        }

        synchronized V putIfAbsent(Object key, int h, Function<Object, ? extends V> factory) {
            expunge();
            V existing = get(key, h);
            if (existing != null) {
                return existing;
            }
            V v = factory.apply(key);
            AtomicReferenceArray<Entry<V>> tab = table;
            if (count + 1 > tab.length() * 3 / 4) {
                tab = resize(tab);
            }
            int i = index(h, tab.length());
            tab.set(i, new Entry<>(key, h, v, tab.get(i), queue));
            count++;
            return v;
        }

        synchronized int size() {
            expunge();
            return count;
        }

        synchronized void expungeIfPending() {
            expunge();
        }

        void forEach(Consumer<? super V> action) {
            AtomicReferenceArray<Entry<V>> tab = table;
            for (int i = 0; i < tab.length(); i++) {
                for (Entry<V> e = tab.get(i); e != null; e = e.next) {
                    if (e.get() != null) {
                        action.accept(e.value);
                    }
                }
            }
        }

        private AtomicReferenceArray<Entry<V>> resize(AtomicReferenceArray<Entry<V>> old) {
            int n = old.length() * 2;
            AtomicReferenceArray<Entry<V>> tab = new AtomicReferenceArray<>(n);
            int live = 0;
            for (int i = 0; i < old.length(); i++) {
                for (Entry<V> e = old.get(i); e != null; e = e.next) {
                    Object k = e.get();
                    if (k == null) {
                        continue;
                    }
                    int j = index(e.hash, n);
                    tab.set(j, new Entry<>(k, e.hash, e.value, tab.get(j), queue));
                    live++;
                }
            }
            count = live;
            table = tab;
            return tab;
        }

        /** Drops entries whose keys were garbage-collected. Called with the segment lock held. */
        private void expunge() {
            Reference<?> r;
            while ((r = queue.poll()) != null) {
                @SuppressWarnings("unchecked")
                Entry<V> dead = (Entry<V>) r;
                AtomicReferenceArray<Entry<V>> tab = table;
                int i = index(dead.hash, tab.length());
                Entry<V> head = tab.get(i);
                boolean found = false;
                for (Entry<V> e = head; e != null; e = e.next) {
                    if (e == dead) {
                        found = true;
                        break;
                    }
                }
                if (!found) {
                    continue; // already dropped by a resize or an earlier unlink
                }
                // Entries are immutable, so rebuild the prefix of the chain in front of the dead one.
                Entry<V> newHead = dead.next;
                for (Entry<V> e = head; e != dead; e = e.next) {
                    Object k = e.get();
                    if (k == null) {
                        count--;
                        continue;
                    }
                    newHead = new Entry<>(k, e.hash, e.value, newHead, queue);
                }
                tab.set(i, newHead);
                count--;
            }
        }
    }
}
