package jrace.eval;

import java.io.File;
import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import jrace.report.Json;

/** Runs a program in a child JVM, optionally under the JRace agent, and reads its JSON report. */
final class Proc {

    static final class Result {
        int exit;
        long wallMillis;
        boolean timedOut;
        String stdout = "";
        String stderr = "";
        /** The agent's JSON report, or null if none was written. */
        Map<String, Object> report;

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> races() {
            Object r = report == null ? null : report.get("races");
            return r == null ? List.of() : (List<Map<String, Object>>) r;
        }

        long number(String key) {
            Object v = report == null ? null : report.get(key);
            return v instanceof Number ? ((Number) v).longValue() : 0;
        }

        @SuppressWarnings("unchecked")
        long stat(String key) {
            Object stats = report == null ? null : report.get("stats");
            Object v = stats == null ? null : ((Map<String, Object>) stats).get(key);
            return v instanceof Number ? ((Number) v).longValue() : 0;
        }

        boolean reportedField(String field) {
            for (Map<String, Object> r : races()) {
                if (field.equals(r.get("field"))) {
                    return true;
                }
            }
            return false;
        }
    }

    private Proc() {
    }

    static String javaExecutable() {
        String exe = System.getProperty("os.name").toLowerCase().contains("win") ? "java.exe" : "java";
        return Path.of(System.getProperty("java.home"), "bin", exe).toString();
    }

    /**
     * @param agentOptions null runs the program with no agent at all
     */
    static Result runJava(Path agentJar, String agentOptions, List<String> jvmArgs, String classpath,
                          List<String> mainAndArgs, Path workDir, long timeoutSeconds) throws IOException, InterruptedException {
        Path json = Files.createTempFile(workDir, "jrace-", ".json");
        Files.delete(json);
        List<String> cmd = new ArrayList<>();
        cmd.add(javaExecutable());
        cmd.addAll(jvmArgs);
        if (agentOptions != null) {
            cmd.add("-javaagent:" + agentJar + "=" + agentOptions + ",out=" + json + ",text=none,dualFail=warn");
        }
        cmd.add("-cp");
        cmd.add(classpath);
        cmd.addAll(mainAndArgs);

        Path out = Files.createTempFile(workDir, "stdout-", ".txt");
        Path err = Files.createTempFile(workDir, "stderr-", ".txt");
        ProcessBuilder pb = new ProcessBuilder(cmd).directory(workDir.toFile())
                .redirectOutput(out.toFile()).redirectError(err.toFile());
        Result r = new Result();
        long t0 = System.nanoTime();
        Process p = pb.start();
        if (!p.waitFor(timeoutSeconds, TimeUnit.SECONDS)) {
            p.destroyForcibly();
            p.waitFor();
            r.timedOut = true;
        }
        r.wallMillis = (System.nanoTime() - t0) / 1_000_000;
        r.exit = p.exitValue();
        r.stdout = Files.readString(out, StandardCharsets.UTF_8);
        r.stderr = Files.readString(err, StandardCharsets.UTF_8);
        Files.deleteIfExists(out);
        Files.deleteIfExists(err);
        if (Files.exists(json)) {
            @SuppressWarnings("unchecked")
            Map<String, Object> report = (Map<String, Object>) Json.parse(Files.readString(json, StandardCharsets.UTF_8));
            r.report = report;
            Files.delete(json);
        }
        return r;
    }

    /** dist/ directory: where jrace.jar lives when run with java -jar, else ./dist. */
    static Path distDir() {
        try {
            Path self = Path.of(Proc.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            if (Files.isRegularFile(self)) {
                return self.getParent();
            }
        } catch (URISyntaxException | RuntimeException e) {
            // fall through
        }
        return Path.of("dist").toAbsolutePath();
    }

    static Path existing(Path p, String what) {
        if (!Files.exists(p)) {
            throw new IllegalArgumentException(what + " not found: " + p + " (build with: mvn package)");
        }
        return p.toAbsolutePath();
    }

    static String pathList(Path... paths) {
        List<String> s = new ArrayList<>();
        for (Path p : paths) {
            s.add(p.toString());
        }
        return String.join(File.pathSeparator, s);
    }
}
