package jrace.detector;

import jrace.runtime.ThreadState;

/**
 * Checks memory accesses against the access history of each location.
 *
 * <p>Synchronization events are not part of this interface: both detectors use
 * the same rules ({@link jrace.runtime.SyncEngine}), which keep every thread's
 * vector clock C_t up to date. A detector differs only in how it stores and
 * checks a location's read and write history, which is exactly what the
 * {@link DualDetector} differential test compares.
 *
 * <p>{@code obj == null} means a static field.
 *
 * @return the bitwise OR of the {@link RaceKind}s this access raced with (0 if none)
 */
public interface AccessDetector {
    String name();

    int read(ThreadState t, Object obj, int fieldId, int site);

    int write(ThreadState t, Object obj, int fieldId, int site);

    /** Number of shadow locations currently tracked. */
    long locations();

    /** Rough bytes of shadow state, from the detector's own data structures. */
    long shadowBytes();
}
