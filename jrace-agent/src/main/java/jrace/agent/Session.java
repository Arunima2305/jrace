package jrace.agent;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import jrace.report.ReportWriter;
import jrace.report.Summary;
import jrace.runtime.Engine;

/** One agent run: holds the engine and writes the reports when the JVM exits. */
final class Session {
    private final AgentOptions options;
    private final Engine engine;
    private final JRaceTransformer transformer;
    private final HeapMonitor heap;
    private final long startNanos;

    Session(AgentOptions options, Engine engine, JRaceTransformer transformer, HeapMonitor heap, long startNanos) {
        this.options = options;
        this.engine = engine;
        this.transformer = transformer;
        this.heap = heap;
        this.startNanos = startNanos;
    }

    /** Runs in a shutdown hook. */
    void finish() {
        long wallMillis = (System.nanoTime() - startNanos) / 1_000_000;
        Summary s = engine != null ? engine.summary() : new Summary();
        s.stats.put("wallMillis", wallMillis);
        if (transformer != null) {
            s.stats.put("instrumentedClasses", transformer.instrumented.get());
            s.stats.put("failedClasses", transformer.failed.get());
        }
        s.stats.put("peakLiveHeapBytes", heap.peakLiveHeap());
        s.stats.put("peakHeapUsedBytes", heap.peakHeapUsed());

        write(options.out, ReportWriter.json(s), "JSON report");
        String text = ReportWriter.text(s);
        switch (options.text) {
            case "none":
                break;
            case "stdout":
                System.out.print(text);
                System.out.flush();
                break;
            case "stderr":
                System.err.print(text);
                System.err.flush();
                break;
            default:
                write(options.text, text, "text report");
        }

        if (s.disagreementCount > 0 && options.dualFailExit) {
            System.err.println("[jrace] differential test failed: " + s.disagreementCount
                    + " DJIT+/FastTrack disagreement(s); exiting with status 3");
            System.err.flush();
            Runtime.getRuntime().halt(3);
        }
    }

    private static void write(String path, String content, String what) {
        if (path == null || path.equals("none")) {
            return;
        }
        try {
            Path p = Path.of(path).toAbsolutePath();
            if (p.getParent() != null) {
                Files.createDirectories(p.getParent());
            }
            Files.writeString(p, content, StandardCharsets.UTF_8);
        } catch (IOException | RuntimeException e) {
            System.err.println("[jrace] could not write " + what + " to " + path + ": " + e);
        }
    }
}
