package jrace.e2e;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import jrace.instrument.InstrumentingClassLoader;
import jrace.report.RaceRecord;
import jrace.report.ReportWriter;
import jrace.report.Summary;
import jrace.runtime.Engine;
import jrace.runtime.Hooks;

/**
 * The whole pipeline in one JVM: real instrumentation, real threads, the real
 * engine with the dual detector, and the report writers.
 */
class EndToEndTest {

    @AfterEach
    void tearDown() {
        Hooks.install(null);
    }

    private static Summary run(String mainClass) throws Exception {
        Engine engine = new Engine("dual", Thread.currentThread(), false, 32);
        Hooks.install(engine);
        try {
            InstrumentingClassLoader loader = new InstrumentingClassLoader("testprogs.e2e.");
            loader.loadClass(mainClass).getMethod("main", String[].class).invoke(null, (Object) new String[0]);
        } finally {
            Hooks.install(null);
        }
        return engine.summary();
    }

    @Test
    void racyCounterIsReportedWithBothAccesses() throws Exception {
        Summary s = run("testprogs.e2e.RacyCounter");
        assertFalse(s.races.isEmpty());
        assertEquals(0, s.disagreementCount);
        for (RaceRecord r : s.races) {
            assertEquals("testprogs.e2e.RacyCounter.count", r.fieldDisplay());
            assertTrue(r.currentStack.length > 0);
            assertTrue(r.currentStack[0].getClassName().startsWith("testprogs.e2e.RacyCounter"));
            assertTrue(r.previousStack.length > 0);
            assertTrue(r.previousStack[0].getLineNumber() > 0, "earlier access has a source line");
            assertTrue(r.currentThread.startsWith("Thread-") && r.previousThread.startsWith("Thread-"));
        }
        String text = ReportWriter.text(s);
        assertTrue(text.contains("race on field testprogs.e2e.RacyCounter.count"), text);
        String json = ReportWriter.json(s);
        assertTrue(json.contains("\"field\": \"testprogs.e2e.RacyCounter.count\""), json);
    }

    @Test
    void lockedCounterIsSilentAndStillCorrect() throws Exception {
        Summary s = run("testprogs.e2e.LockedCounter"); // the program itself asserts count == 1000
        assertEquals(0, s.races.size(), ReportWriter.text(s));
        assertEquals(0, s.disagreementCount);
        assertFalse(s.mayHaveFalseAlarms());
    }

    @Test
    void unmodelledExecutorIsFlaggedAsPossibleFalseAlarm() throws Exception {
        Summary s = run("testprogs.e2e.ExecutorHandoff");
        assertTrue(s.mayHaveFalseAlarms());
        assertTrue(s.unforkedThreadCount >= 1, "the pool thread was not started by instrumented code");
        assertTrue(s.unmodelled.keySet().stream().anyMatch(k -> k.contains("ExecutorService")), s.unmodelled.toString());
        assertTrue(ReportWriter.text(s).contains("may be a false alarm"));
    }
}
