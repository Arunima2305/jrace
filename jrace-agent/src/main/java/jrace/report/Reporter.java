package jrace.report;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.LongAdder;

import jrace.detector.RaceSink;
import jrace.runtime.StackTable;
import jrace.runtime.ThreadRegistry;
import jrace.runtime.ThreadState;

/**
 * Collects races from a detector. Reports for the same field, kind and pair of
 * code locations are merged into one record with a count; the current access's
 * full stack is captured only the first time a record is created, so repeated
 * races cost a hash lookup.
 */
public final class Reporter implements RaceSink {

    private static final class Key {
        final int kind;
        final int fieldId;
        final int curSite;
        final int prevSite;

        Key(int kind, int fieldId, int curSite, int prevSite) {
            this.kind = kind;
            this.fieldId = fieldId;
            this.curSite = curSite;
            this.prevSite = prevSite;
        }

        @Override
        public boolean equals(Object o) {
            if (!(o instanceof Key)) {
                return false;
            }
            Key k = (Key) o;
            return kind == k.kind && fieldId == k.fieldId && curSite == k.curSite && prevSite == k.prevSite;
        }

        @Override
        public int hashCode() {
            return Objects.hash(kind, fieldId, curSite, prevSite);
        }
    }

    private final ThreadRegistry threads;
    private final StackTable stacks;
    private final int maxDepth;
    private final ConcurrentHashMap<Key, RaceRecord> records = new ConcurrentHashMap<>();
    private final AtomicInteger seq = new AtomicInteger();
    private final LongAdder occurrences = new LongAdder();

    public Reporter(ThreadRegistry threads, StackTable stacks, int maxDepth) {
        this.threads = threads;
        this.stacks = stacks;
        this.maxDepth = maxDepth;
    }

    @Override
    public void race(int kind, int fieldId, Object target, ThreadState current, int curSite, int prevTid, int prevSite) {
        occurrences.increment();
        Key key = new Key(kind, fieldId, curSite, prevSite);
        RaceRecord r = records.get(key);
        if (r == null) {
            StackTraceElement[] curStack = StackTable.appStack(maxDepth);
            ThreadState prev = threads.byTid(prevTid);
            String prevName = prev == null ? "thread#" + prevTid : prev.name();
            StackTraceElement[] prevStack = prevSite == -1 ? new StackTraceElement[0] : stacks.frames(prevSite);
            RaceRecord fresh = new RaceRecord(seq.getAndIncrement(), kind, fieldId, current.name(), curStack,
                    prevName, prevStack);
            r = records.putIfAbsent(key, fresh);
            if (r == null) {
                r = fresh;
            }
        }
        r.count.increment();
    }

    /** Distinct races in the order they were first seen. */
    public List<RaceRecord> races() {
        List<RaceRecord> list = new ArrayList<>(records.values());
        list.sort(Comparator.comparingInt(r -> r.seq));
        return list;
    }

    public long occurrences() {
        return occurrences.sum();
    }
}
