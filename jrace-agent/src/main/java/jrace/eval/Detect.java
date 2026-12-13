package jrace.eval;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Evaluation set 1, real bugs (e.g. the JaConTeBe data-race subset): runs each
 * bug's reproducer N times under the agent and counts the runs in which JRace
 * reported a race on the field named in the bug report.
 *
 * <p>Spec file, one bug per line, fields separated by {@code |}:
 * <pre>
 * id | category | expected field | classpath (';'-separated) | main class and args | include patterns | extra JVM args (optional)
 * </pre>
 * Only lines whose category is {@code race} are run; the rest are listed as
 * out of scope, so the classification stays in one file.
 */
final class Detect {

    static int run(Args a) throws IOException, InterruptedException {
        Path dist = Proc.distDir();
        Path agent = Proc.existing(Path.of(a.get("agent", dist.resolve("jrace.jar").toString())), "agent jar");
        Path spec = Proc.existing(Path.of(a.get("spec", "eval/jacontebe/spec.txt")), "spec file");
        int runs = a.getInt("runs", 10);
        String detector = a.get("detector", "fasttrack");
        long timeout = a.getInt("timeout", 300);
        Path csv = Path.of(a.get("out", "results/detect.csv"));
        Path base = spec.getParent();
        Path work = Files.createTempDirectory("jrace-detect");

        List<String> rows = new ArrayList<>();
        rows.add("id,category,field,runs,detected_runs,max_races_reported,may_have_false_alarms");
        int inScope = 0;
        int detected = 0;
        for (String line : Files.readAllLines(spec, StandardCharsets.UTF_8)) {
            line = line.strip();
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            String[] f = line.split("\\|", -1);
            for (int i = 0; i < f.length; i++) {
                f[i] = f[i].strip();
            }
            if (f.length < 6) {
                throw new IllegalArgumentException("spec line needs at least 6 fields: " + line);
            }
            String id = f[0];
            String category = f[1];
            if (!category.equals("race")) {
                System.out.printf("SKIP  %-24s category=%s (out of scope)%n", id, category);
                rows.add(String.join(",", id, category, "", "0", "0", "0", ""));
                continue;
            }
            inScope++;
            String field = f[2];
            String classpath = resolveClasspath(base, f[3]);
            List<String> main = Arrays.asList(f[4].split("\\s+"));
            String include = f[5];
            List<String> jvm = f.length > 6 && !f[6].isEmpty() ? Arrays.asList(f[6].split("\\s+")) : List.of();
            int hits = 0;
            long maxRaces = 0;
            boolean note = false;
            for (int i = 0; i < runs; i++) {
                Proc.Result r = Proc.runJava(agent, "detector=" + detector + ",include=" + include, jvm, classpath, main,
                        work, timeout);
                if (r.reportedField(field)) {
                    hits++;
                }
                maxRaces = Math.max(maxRaces, r.number("raceCount"));
                note |= Boolean.TRUE.equals(r.report == null ? null : r.report.get("mayHaveFalseAlarms"));
            }
            if (hits > 0) {
                detected++;
            }
            System.out.printf("%s  %-24s %-48s detected in %d/%d runs%n", hits > 0 ? "HIT " : "MISS", id, field, hits, runs);
            rows.add(String.join(",", id, category, field, String.valueOf(runs), String.valueOf(hits),
                    String.valueOf(maxRaces), String.valueOf(note)));
        }
        if (csv.getParent() != null) {
            Files.createDirectories(csv.getParent());
        }
        Files.write(csv, rows, StandardCharsets.UTF_8);
        System.out.printf("%nDetected %d of %d in-scope races (detector=%s, %d runs each).%n", detected, inScope, detector, runs);
        System.out.println("Results written to " + csv.toAbsolutePath());
        return 0;
    }

    /**
     * Classpath entries are separated by ';' on every platform (so the spec file is
     * portable) and resolved relative to the spec file's directory.
     */
    private static String resolveClasspath(Path base, String cp) {
        List<String> out = new ArrayList<>();
        for (String entry : cp.split(";")) {
            if (entry.isBlank()) {
                continue;
            }
            Path p = Path.of(entry.strip());
            out.add((p.isAbsolute() || base == null ? p : base.resolve(p)).normalize().toString());
        }
        return String.join(java.io.File.pathSeparator, out);
    }
}
