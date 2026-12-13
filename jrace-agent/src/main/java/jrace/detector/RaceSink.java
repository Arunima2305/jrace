package jrace.detector;

import jrace.runtime.ThreadState;

/** Where detectors send the races they find. */
@FunctionalInterface
public interface RaceSink {
    /**
     * @param kind      one {@link RaceKind} flag
     * @param fieldId   the racing field
     * @param target    the object holding the field, or null for a static field
     * @param current   the thread performing the current access (the calling thread)
     * @param curSite   site of the current access
     * @param prevTid   thread id of the earlier, conflicting access
     * @param prevSite  site of the earlier access
     */
    void race(int kind, int fieldId, Object target, ThreadState current, int curSite, int prevTid, int prevSite);

    RaceSink NONE = (kind, fieldId, target, current, curSite, prevTid, prevSite) -> {
    };
}
