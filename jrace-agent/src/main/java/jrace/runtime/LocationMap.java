package jrace.runtime;

import java.util.concurrent.atomic.AtomicReferenceArray;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Maps a memory location to per-location state. An instance field is keyed by
 * (object identity, fieldId) with the object held weakly; a static field
 * (object == null) is keyed by fieldId alone.
 */
public final class LocationMap<V> {
    private final WeakIdentityMap<FieldSlots<V>> instances = new WeakIdentityMap<>();
    private volatile AtomicReferenceArray<V> statics = new AtomicReferenceArray<>(64);

    public V get(Object obj, int fieldId) {
        if (obj == null) {
            AtomicReferenceArray<V> s = statics;
            return fieldId < s.length() ? s.get(fieldId) : null;
        }
        FieldSlots<V> slots = instances.get(obj);
        return slots == null ? null : slots.get(fieldId);
    }

    public V getOrCreate(Object obj, int fieldId, Supplier<? extends V> factory) {
        if (obj == null) {
            AtomicReferenceArray<V> s = statics;
            if (fieldId < s.length()) {
                V v = s.get(fieldId);
                if (v != null) {
                    return v;
                }
            }
            return createStatic(fieldId, factory);
        }
        FieldSlots<V> slots = instances.get(obj);
        if (slots == null) {
            slots = instances.computeIfAbsent(obj, k -> new FieldSlots<>());
        }
        V v = slots.get(fieldId);
        return v != null ? v : slots.getOrCreate(fieldId, factory);
    }

    private synchronized V createStatic(int fieldId, Supplier<? extends V> factory) {
        AtomicReferenceArray<V> s = statics;
        if (fieldId >= s.length()) {
            AtomicReferenceArray<V> grown = new AtomicReferenceArray<>(Math.max(fieldId + 1, s.length() * 2));
            for (int i = 0; i < s.length(); i++) {
                grown.set(i, s.get(i));
            }
            statics = grown;
            s = grown;
        }
        V v = s.get(fieldId);
        if (v == null) {
            v = factory.get();
            s.set(fieldId, v);
        }
        return v;
    }

    /** Number of tracked locations (live objects' fields plus static fields). */
    public long size() {
        long[] n = {0};
        instances.forEachValue(slots -> n[0] += slots.size());
        AtomicReferenceArray<V> s = statics;
        for (int i = 0; i < s.length(); i++) {
            if (s.get(i) != null) {
                n[0]++;
            }
        }
        return n[0];
    }

    /** Number of live objects with at least one tracked field. */
    public int objects() {
        return instances.size();
    }

    public void forEach(Consumer<? super V> action) {
        instances.forEachValue(slots -> slots.forEach(action));
        AtomicReferenceArray<V> s = statics;
        for (int i = 0; i < s.length(); i++) {
            V v = s.get(i);
            if (v != null) {
                action.accept(v);
            }
        }
    }
}
