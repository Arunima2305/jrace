package jrace.report;

import java.util.concurrent.atomic.LongAdder;

import jrace.detector.RaceKind;
import jrace.runtime.Metadata;

/** One distinct race: a field, a kind and the two code locations involved. */
public final class RaceRecord {
    public final int seq;
    public final int kind;
    public final int fieldId;
    public final String currentThread;
    public final StackTraceElement[] currentStack;
    public final String previousThread;
    public final StackTraceElement[] previousStack;
    final LongAdder count = new LongAdder();

    RaceRecord(int seq, int kind, int fieldId, String currentThread, StackTraceElement[] currentStack,
               String previousThread, StackTraceElement[] previousStack) {
        this.seq = seq;
        this.kind = kind;
        this.fieldId = fieldId;
        this.currentThread = currentThread;
        this.currentStack = currentStack;
        this.previousThread = previousThread;
        this.previousStack = previousStack;
    }

    public long count() {
        return count.sum();
    }

    public String kindLabel() {
        return RaceKind.label(kind);
    }

    public String fieldDisplay() {
        Metadata.FieldInfo f = Metadata.field(fieldId);
        return f == null ? "field#" + fieldId : f.display();
    }

    public boolean currentIsWrite() {
        return RaceKind.currentIsWrite(kind);
    }

    public boolean previousIsWrite() {
        return RaceKind.previousIsWrite(kind);
    }
}
