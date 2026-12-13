package jrace.report;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Renders a {@link Summary} as a readable text report or as JSON for the evaluation scripts. */
public final class ReportWriter {
    private ReportWriter() {
    }

    public static String text(Summary s) {
        StringBuilder sb = new StringBuilder();
        String rule = "=".repeat(72);
        sb.append(rule).append('\n');
        sb.append("JRace report  (detector: ").append(s.detector).append(")\n");
        sb.append(rule).append('\n');

        if (s.races.isEmpty()) {
            sb.append("No data races detected.\n");
        } else {
            sb.append(s.races.size()).append(s.races.size() == 1 ? " distinct data race" : " distinct data races")
              .append(" (").append(s.raceOccurrences).append(" occurrences)\n");
            int i = 1;
            for (RaceRecord r : s.races) {
                sb.append('\n');
                sb.append("Race ").append(i++).append(" of ").append(s.races.size()).append(": ")
                  .append(r.kindLabel().toUpperCase()).append(" race on field ").append(r.fieldDisplay());
                if (r.count() > 1) {
                    sb.append("   (seen ").append(r.count()).append(" times)");
                }
                sb.append('\n');
                access(sb, "current ", r.currentIsWrite(), r.currentThread, r.currentStack);
                access(sb, "previous", r.previousIsWrite(), r.previousThread, r.previousStack);
            }
        }

        if (s.mayHaveFalseAlarms()) {
            sb.append('\n');
            sb.append("Note: this program used synchronization that JRace does not model, so a\n");
            sb.append("report above may be a false alarm if that synchronization ordered the accesses.\n");
            for (Map.Entry<String, Long> e : s.unmodelled.entrySet()) {
                sb.append("  ").append(e.getKey()).append("  (executed ").append(e.getValue()).append("x)\n");
            }
            if (s.unforkedThreadCount > 0) {
                sb.append("  ").append(s.unforkedThreadCount)
                  .append(" thread(s) started outside instrumented code, e.g. by an executor: ")
                  .append(String.join(", ", s.unforkedThreads)).append('\n');
            }
        }

        if (s.disagreementCount > 0) {
            sb.append('\n');
            sb.append("!!! DIFFERENTIAL TEST FAILED: ").append(s.disagreementCount)
              .append(" disagreement(s) between DJIT+ and FastTrack\n");
            for (String d : s.disagreements) {
                sb.append("  ").append(d).append('\n');
            }
        }
        if (s.internalErrors > 0) {
            sb.append('\n').append("JRace internal errors: ").append(s.internalErrors).append('\n');
        }

        sb.append('\n');
        List<String> parts = new ArrayList<>();
        for (Map.Entry<String, Object> e : s.stats.entrySet()) {
            parts.add(e.getKey() + "=" + e.getValue());
        }
        sb.append("stats: ").append(String.join(", ", parts)).append('\n');
        sb.append(rule).append('\n');
        return sb.toString();
    }

    private static void access(StringBuilder sb, String label, boolean write, String thread, StackTraceElement[] stack) {
        sb.append("  ").append(label).append(": ").append(write ? "write" : "read")
          .append(" by thread \"").append(thread).append("\"\n");
        if (stack.length == 0) {
            sb.append("      at <unknown location>\n");
        }
        for (StackTraceElement e : stack) {
            sb.append("      at ").append(e).append('\n');
        }
    }

    public static String json(Summary s) {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("tool", "jrace");
        root.put("detector", s.detector);
        root.put("raceCount", s.races.size());
        root.put("raceOccurrences", s.raceOccurrences);
        List<Object> races = new ArrayList<>();
        for (RaceRecord r : s.races) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("kind", r.kindLabel());
            m.put("field", r.fieldDisplay());
            m.put("count", r.count());
            m.put("current", access(r.currentIsWrite(), r.currentThread, r.currentStack));
            m.put("previous", access(r.previousIsWrite(), r.previousThread, r.previousStack));
            races.add(m);
        }
        root.put("races", races);
        root.put("mayHaveFalseAlarms", s.mayHaveFalseAlarms());
        List<Object> unmodelled = new ArrayList<>();
        for (Map.Entry<String, Long> e : s.unmodelled.entrySet()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("api", e.getKey());
            m.put("count", e.getValue());
            unmodelled.add(m);
        }
        root.put("unmodelledSync", unmodelled);
        root.put("unforkedThreadCount", s.unforkedThreadCount);
        root.put("unforkedThreads", new ArrayList<Object>(s.unforkedThreads));
        root.put("disagreements", s.disagreementCount);
        root.put("disagreementMessages", new ArrayList<Object>(s.disagreements));
        root.put("internalErrors", s.internalErrors);
        root.put("stats", new LinkedHashMap<>(s.stats));
        return Json.write(root);
    }

    private static Map<String, Object> access(boolean write, String thread, StackTraceElement[] stack) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("thread", thread);
        m.put("access", write ? "write" : "read");
        if (stack.length > 0) {
            StackTraceElement top = stack[0];
            m.put("class", top.getClassName());
            m.put("method", top.getMethodName());
            m.put("file", top.getFileName());
            m.put("line", top.getLineNumber());
        }
        List<Object> frames = new ArrayList<>();
        for (StackTraceElement e : stack) {
            frames.add(e.toString());
        }
        m.put("stack", frames);
        return m;
    }
}
