package jrace.report;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Everything a run produced, ready to be written as text or JSON. */
public final class Summary {
    public String detector = "none";
    public final List<RaceRecord> races = new ArrayList<>();
    public long raceOccurrences;
    /** Unmodelled synchronization API to number of executions. */
    public final Map<String, Long> unmodelled = new LinkedHashMap<>();
    public final List<String> unforkedThreads = new ArrayList<>();
    public int unforkedThreadCount;
    public long disagreementCount;
    public final List<String> disagreements = new ArrayList<>();
    public long internalErrors;
    /** Ordered statistics: counts, times and memory. */
    public final Map<String, Object> stats = new LinkedHashMap<>();

    /** True when ordering may come from synchronization JRace did not see. */
    public boolean mayHaveFalseAlarms() {
        return !unmodelled.isEmpty() || unforkedThreadCount > 0;
    }
}
