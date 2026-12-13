package jrace.detector;

import jrace.runtime.LocationMap;
import jrace.runtime.Metadata;
import jrace.runtime.ThreadState;

/**
 * Runs DJIT+ and FastTrack on the same event stream and fails loudly when they
 * disagree: the built-in differential test.
 *
 * <p>What must agree (the FastTrack precision theorem): up to and including the
 * first race on each location, every access gets the same verdict from both
 * detectors, race or no race. At that first racing access FastTrack may name
 * fewer race kinds: once a write deflates a read vector, FastTrack forgets reads
 * that were ordered before that write, so when a later write races with that
 * write it reports write-write while DJIT+ also reports read-write. FastTrack
 * must never report a kind that DJIT+ does not. After a location has raced,
 * FastTrack deliberately keeps less history, so later reports on that location
 * may legitimately differ and are not compared.
 *
 * <p>Each location's two checks run under one lock, so both detectors see the
 * accesses to it in the same order.
 */
public final class DualDetector implements AccessDetector {

    /** Receives a description of each disagreement. */
    @FunctionalInterface
    public interface DisagreementListener {
        void disagreement(String message);
    }

    private static final class Flag {
        boolean raced;
    }

    private final AccessDetector vc;
    private final AccessDetector ft;
    private final LocationMap<Flag> flags = new LocationMap<>();
    private final DisagreementListener listener;

    /**
     * @param vc DJIT+ (its races are compared, not reported)
     * @param ft FastTrack (its races are the ones reported)
     */
    public DualDetector(AccessDetector vc, AccessDetector ft, DisagreementListener listener) {
        this.vc = vc;
        this.ft = ft;
        this.listener = listener;
    }

    @Override
    public String name() {
        return "dual";
    }

    @Override
    public int read(ThreadState t, Object obj, int fieldId, int site) {
        Flag f = flags.getOrCreate(obj, fieldId, Flag::new);
        synchronized (f) {
            int a = vc.read(t, obj, fieldId, site);
            int b = ft.read(t, obj, fieldId, site);
            compare("read", a, b, f, t, fieldId);
            return b;
        }
    }

    @Override
    public int write(ThreadState t, Object obj, int fieldId, int site) {
        Flag f = flags.getOrCreate(obj, fieldId, Flag::new);
        synchronized (f) {
            int a = vc.write(t, obj, fieldId, site);
            int b = ft.write(t, obj, fieldId, site);
            compare("write", a, b, f, t, fieldId);
            return b;
        }
    }

    private void compare(String op, int a, int b, Flag f, ThreadState t, int fieldId) {
        boolean verdictDiffers = (a == 0) != (b == 0);
        boolean fastTrackOnlyKind = (b & ~a) != 0;
        if ((verdictDiffers || fastTrackOnlyKind) && !f.raced) {
            Metadata.FieldInfo info = Metadata.field(fieldId);
            String field = info == null ? "field#" + fieldId : info.display();
            listener.disagreement("DJIT+ and FastTrack disagree on a " + op + " of " + field
                    + " by thread \"" + t.name() + "\": DJIT+=" + RaceKind.label(a)
                    + ", FastTrack=" + RaceKind.label(b));
        }
        if ((a | b) != 0) {
            f.raced = true;
        }
    }

    @Override
    public long locations() {
        return ft.locations();
    }

    @Override
    public long shadowBytes() {
        return vc.shadowBytes() + ft.shadowBytes();
    }
}
