package jrace.eval;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Evaluation set 4, overhead: runs each workload at several thread counts with
 * no detector, with DJIT+ (vc) and with FastTrack, and records the median wall
 * time and median peak live heap of the measured runs. Warm-up runs are
 * discarded.
 *
 * <p>The baseline runs the agent with {@code detector=none}: no class is
 * instrumented, but heap is measured the same way as in the detector runs.
 */
final class Bench {

    static int run(Args a) throws IOException, InterruptedException {
        Path dist = Proc.distDir();
        Path agent = Proc.existing(Path.of(a.get("agent", dist.resolve("jrace.jar").toString())), "agent jar");
        Path programs = Proc.existing(Path.of(a.get("programs", dist.resolve("jrace-programs.jar").toString())), "programs jar");
        List<String> workloads = Arrays.asList(a.get("workloads", "bench.Stress,bench.Bank,bench.ReadMostly,bench.Pipeline").split(","));
        List<Integer> threadCounts = new ArrayList<>();
        for (String t : a.get("threads", "2,4,8,16").split(",")) {
            threadCounts.add(Integer.parseInt(t.trim()));
        }
        List<String> modes = Arrays.asList(a.get("modes", "none,basicvc,vc,fasttrack").split(","));
        int runs = a.getInt("runs", 5);
        int warmup = a.getInt("warmup", 1);
        String size = a.get("size", null);
        List<String> jvm = Arrays.asList(a.get("jvm", "-Xmx2g").split("\\s+"));
        long timeout = a.getInt("timeout", 900);
        Path csv = Path.of(a.get("out", "results/bench.csv"));
        Path md = Path.of(a.get("md", csv.toString().replaceAll("\\.csv$", "") + ".md"));
        Path work = Files.createTempDirectory("jrace-bench");

        System.out.printf("JRace overhead: workloads=%s threads=%s modes=%s runs=%d (+%d warm-up) jvm=%s%n%n",
                workloads, threadCounts, modes, runs, warmup, String.join(" ", jvm));

        List<String> rows = new ArrayList<>();
        rows.add("workload,threads,mode,runs,median_wall_ms,median_peak_live_mb,races,shadow_locations");
        // workload|threads -> mode -> {timeMs, liveMb}
        Map<String, Map<String, double[]>> table = new LinkedHashMap<>();

        for (String w : workloads) {
            for (int threads : threadCounts) {
                List<String> main = new ArrayList<>(List.of(w.trim(), String.valueOf(threads)));
                if (size != null) {
                    main.add(size);
                }
                for (String mode : modes) {
                    List<Long> times = new ArrayList<>();
                    List<Long> live = new ArrayList<>();
                    long races = 0;
                    long locations = 0;
                    for (int i = 0; i < warmup + runs; i++) {
                        Proc.Result r = Proc.runJava(agent, "detector=" + mode + ",include=bench.*", jvm,
                                programs.toString(), main, work, timeout);
                        if (r.timedOut || r.exit != 0 || r.report == null) {
                            throw new IllegalStateException(w + " " + threads + " " + mode + " failed (exit " + r.exit
                                    + (r.timedOut ? ", timed out" : "") + "): " + r.stderr);
                        }
                        if (i < warmup) {
                            continue;
                        }
                        times.add(r.wallMillis);
                        live.add(r.stat("peakLiveHeapBytes"));
                        races = Math.max(races, r.number("raceCount"));
                        locations = Math.max(locations, r.stat("shadowLocations"));
                    }
                    double t = median(times);
                    double mb = median(live) / (1024.0 * 1024.0);
                    table.computeIfAbsent(w + "|" + threads, k -> new LinkedHashMap<>()).put(mode, new double[] {t, mb});
                    rows.add(String.format(Locale.ROOT, "%s,%d,%s,%d,%.0f,%.1f,%d,%d", w, threads, mode, runs, t, mb, races, locations));
                    System.out.printf(Locale.ROOT, "%-18s threads=%-3d %-10s median %7.0f ms  peak live heap %7.1f MB  races=%d%n",
                            w, threads, mode, t, mb, races);
                }
            }
        }

        if (csv.getParent() != null) {
            Files.createDirectories(csv.getParent());
        }
        Files.write(csv, rows, StandardCharsets.UTF_8);
        String markdown = markdown(table, runs, warmup, jvm);
        Files.writeString(md, markdown, StandardCharsets.UTF_8);
        System.out.println();
        System.out.print(markdown);
        System.out.println("\nResults written to " + csv.toAbsolutePath() + " and " + md.toAbsolutePath());
        return 0;
    }

    private static String label(String mode) {
        switch (mode) {
            case "basicvc":
                return "Basic VC";
            case "vc":
                return "DJIT+";
            case "fasttrack":
                return "FastTrack";
            default:
                return mode;
        }
    }

    private static String markdown(Map<String, Map<String, double[]>> table, int runs, int warmup, List<String> jvm) {
        List<String> detectors = new ArrayList<>();
        for (Map<String, double[]> m : table.values()) {
            for (String mode : m.keySet()) {
                if (!mode.equals("none") && !detectors.contains(mode)) {
                    detectors.add(mode);
                }
            }
        }
        StringBuilder sb = new StringBuilder();
        StringBuilder rule = new StringBuilder("|---|---:|---:|");
        sb.append("| Program | Threads | Baseline time |");
        for (String d : detectors) {
            sb.append(' ').append(label(d)).append(": slowdown |");
            rule.append("---:|");
        }
        sb.append(" Baseline memory |");
        rule.append("---:|");
        for (String d : detectors) {
            sb.append(' ').append(label(d)).append(": memory |");
            rule.append("---:|");
        }
        boolean saving = detectors.contains("vc") && detectors.contains("fasttrack");
        if (saving) {
            sb.append(" FastTrack vs DJIT+ memory |");
            rule.append("---:|");
        }
        sb.append('\n').append(rule).append('\n');
        for (Map.Entry<String, Map<String, double[]>> e : table.entrySet()) {
            String[] key = e.getKey().split("\\|");
            Map<String, double[]> m = e.getValue();
            double[] base = m.get("none");
            sb.append("| ").append(key[0].replace("bench.", "")).append(" | ").append(key[1]).append(" | ");
            sb.append(base == null ? "-" : String.format(Locale.ROOT, "%.2f s", base[0] / 1000)).append(" |");
            for (String d : detectors) {
                sb.append(' ').append(ratio(m.get(d), base)).append(" |");
            }
            sb.append(' ').append(mb(base)).append(" |");
            for (String d : detectors) {
                sb.append(' ').append(mb(m.get(d))).append(" |");
            }
            if (saving) {
                double[] vc = m.get("vc");
                double[] ft = m.get("fasttrack");
                sb.append(' ').append(vc != null && ft != null && vc[1] > 0
                        ? String.format(Locale.ROOT, "%+.0f%%", 100 * (ft[1] - vc[1]) / vc[1]) : "-").append(" |");
            }
            sb.append('\n');
        }
        sb.append(String.format(Locale.ROOT, "%nMedian of %d runs after %d discarded warm-up run(s); JVM flags: %s."
                + " Time is the child JVM's wall time; memory is its peak heap occupancy measured right after GC.%n",
                runs, warmup, String.join(" ", jvm)));
        return sb.toString();
    }

    private static String ratio(double[] x, double[] base) {
        return x == null || base == null ? "-" : String.format(Locale.ROOT, "%.2f×", x[0] / base[0]);
    }

    private static String mb(double[] x) {
        return x == null ? "-" : String.format(Locale.ROOT, "%.1f MB", x[1]);
    }

    static double median(List<Long> values) {
        List<Long> v = new ArrayList<>(values);
        Collections.sort(v);
        int n = v.size();
        if (n == 0) {
            return 0;
        }
        return n % 2 == 1 ? v.get(n / 2) : (v.get(n / 2 - 1) + v.get(n / 2)) / 2.0;
    }
}
