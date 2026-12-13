package jrace.eval;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.jar.JarFile;
import java.util.zip.ZipEntry;

/**
 * Evaluation sets 2 and 3: runs every program of the correctness suite under
 * the agent, by default with the DualDetector so each run is also a
 * DJIT+/FastTrack differential test, and checks the known answers:
 * zero reports on every correct program, a report on the expected field for
 * every broken one, and zero detector disagreements anywhere.
 */
final class SuiteRunner {

    private static final class Entry {
        final boolean expectRace;
        final String mainClass;
        final String field;

        Entry(boolean expectRace, String mainClass, String field) {
            this.expectRace = expectRace;
            this.mainClass = mainClass;
            this.field = field;
        }
    }

    static int run(Args a) throws IOException, InterruptedException {
        Path dist = Proc.distDir();
        Path agent = Proc.existing(Path.of(a.get("agent", dist.resolve("jrace.jar").toString())), "agent jar");
        Path programs = Proc.existing(Path.of(a.get("programs", dist.resolve("jrace-programs.jar").toString())), "programs jar");
        String detector = a.get("detector", "dual");
        int runs = a.getInt("runs", 3);
        long timeout = a.getInt("timeout", 120);
        Path csv = Path.of(a.get("out", "results/suite.csv"));
        List<Entry> entries = manifest(a.get("manifest", null), programs);

        Path work = Files.createTempDirectory("jrace-suite");
        System.out.printf("JRace suite: %d programs x %d runs, detector=%s%n%n", entries.size(), runs, detector);
        List<String> rows = new ArrayList<>();
        rows.add("program,expect,field,runs,runs_passed,races_reported,disagreements,may_have_false_alarms");
        int cleanTotal = 0;
        int cleanPassed = 0;
        int raceTotal = 0;
        int racePassed = 0;
        long disagreements = 0;

        for (Entry e : entries) {
            int passed = 0;
            long races = 0;
            long dis = 0;
            boolean falseAlarmNote = false;
            String failure = null;
            for (int i = 0; i < runs; i++) {
                Proc.Result r = Proc.runJava(agent, "detector=" + detector + ",include=suite.*", List.of(),
                        programs.toString(), List.of(e.mainClass), work, timeout);
                races = Math.max(races, r.number("raceCount"));
                dis += r.number("disagreements");
                falseAlarmNote |= Boolean.TRUE.equals(r.report == null ? null : r.report.get("mayHaveFalseAlarms"));
                String why = check(e, r);
                if (why == null) {
                    passed++;
                } else if (failure == null) {
                    failure = why;
                }
            }
            disagreements += dis;
            boolean ok = passed == runs;
            if (e.expectRace) {
                raceTotal++;
                racePassed += ok ? 1 : 0;
            } else {
                cleanTotal++;
                cleanPassed += ok ? 1 : 0;
            }
            System.out.printf("%s  %-5s %-36s races=%d  %d/%d runs%s%n", ok ? "PASS" : "FAIL",
                    e.expectRace ? "race" : "clean", e.mainClass, races, passed, runs,
                    failure == null ? "" : "   <- " + failure);
            rows.add(String.join(",", e.mainClass, e.expectRace ? "race" : "clean", e.field == null ? "" : e.field,
                    String.valueOf(runs), String.valueOf(passed), String.valueOf(races), String.valueOf(dis),
                    String.valueOf(falseAlarmNote)));
        }

        if (csv.getParent() != null) {
            Files.createDirectories(csv.getParent());
        }
        Files.write(csv, rows, StandardCharsets.UTF_8);
        System.out.println();
        System.out.printf("Correctly synchronized programs with zero reports: %d/%d%n", cleanPassed, cleanTotal);
        System.out.printf("Broken programs reported on the expected field:    %d/%d%n", racePassed, raceTotal);
        System.out.printf("DJIT+/FastTrack disagreements:                      %d%n", disagreements);
        System.out.println("Results written to " + csv.toAbsolutePath());
        return cleanPassed == cleanTotal && racePassed == raceTotal && disagreements == 0 ? 0 : 1;
    }

    /** null if the run matches the expectation, else the reason it does not. */
    private static String check(Entry e, Proc.Result r) {
        if (r.timedOut) {
            return "timed out";
        }
        if (r.report == null) {
            return "no report written (exit " + r.exit + "): " + firstLine(r.stderr);
        }
        if (r.exit != 0) {
            return "exit status " + r.exit + ": " + firstLine(r.stderr);
        }
        if (r.number("disagreements") > 0) {
            return "detectors disagreed";
        }
        if (r.number("internalErrors") > 0) {
            return "JRace internal error";
        }
        if (e.expectRace) {
            return r.reportedField(e.field) ? null : "no race reported on " + e.field;
        }
        if (r.number("raceCount") != 0) {
            return "false alarm on " + r.races().get(0).get("field");
        }
        return null;
    }

    private static String firstLine(String s) {
        String t = s.strip();
        int nl = t.indexOf('\n');
        return nl < 0 ? t : t.substring(0, nl).strip();
    }

    private static List<Entry> manifest(String path, Path programsJar) throws IOException {
        String text;
        if (path != null) {
            text = Files.readString(Path.of(path), StandardCharsets.UTF_8);
        } else {
            try (JarFile jar = new JarFile(programsJar.toFile())) {
                ZipEntry ze = jar.getEntry("suite/manifest.txt");
                if (ze == null) {
                    throw new IllegalArgumentException("suite/manifest.txt not found in " + programsJar);
                }
                try (InputStream in = jar.getInputStream(ze)) {
                    text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                }
            }
        }
        List<Entry> list = new ArrayList<>();
        for (String line : text.split("\\R")) {
            line = line.strip();
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            List<String> parts = new ArrayList<>(Arrays.asList(line.split("\\s+")));
            if (parts.get(0).equals("clean") && parts.size() == 2) {
                list.add(new Entry(false, parts.get(1), null));
            } else if (parts.get(0).equals("race") && parts.size() == 3) {
                list.add(new Entry(true, parts.get(1), parts.get(2)));
            } else {
                throw new IllegalArgumentException("bad manifest line: " + line);
            }
        }
        return list;
    }
}
