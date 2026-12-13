package jrace.runtime;

import java.util.Arrays;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * The per-object part of a {@link LocationMap}: field id to value. Objects have
 * few tracked fields, so this is a small copy-on-write array with lock-free reads.
 */
final class FieldSlots<V> {
    private static final Table EMPTY = new Table(new int[0], new Object[0]);

    private static final class Table {
        final int[] keys;
        final Object[] vals;

        Table(int[] keys, Object[] vals) {
            this.keys = keys;
            this.vals = vals;
        }
    }

    private volatile Table table = EMPTY;

    @SuppressWarnings("unchecked")
    V get(int fieldId) {
        Table t = table;
        int[] k = t.keys;
        for (int i = 0; i < k.length; i++) {
            if (k[i] == fieldId) {
                return (V) t.vals[i];
            }
        }
        return null;
    }

    synchronized V getOrCreate(int fieldId, Supplier<? extends V> factory) {
        V v = get(fieldId);
        if (v != null) {
            return v;
        }
        v = factory.get();
        Table t = table;
        int n = t.keys.length;
        int[] k = Arrays.copyOf(t.keys, n + 1);
        Object[] vs = Arrays.copyOf(t.vals, n + 1);
        k[n] = fieldId;
        vs[n] = v;
        table = new Table(k, vs);
        return v;
    }

    int size() {
        return table.keys.length;
    }

    @SuppressWarnings("unchecked")
    void forEach(Consumer<? super V> action) {
        for (Object v : table.vals) {
            action.accept((V) v);
        }
    }
}
