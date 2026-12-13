package jrace.eval;

/**
 * {@code java -jar jrace.jar <command>}: the evaluation harness.
 *
 * <pre>
 * suite   correctness suite: zero false alarms, every broken program caught, DJIT+ = FastTrack
 * bench   overhead: slowdown and memory of DJIT+ vs FastTrack across thread counts
 * detect  real bugs: run each reproducer N times, count runs that report the expected field
 * </pre>
 */
public final class Main {
    private Main() {
    }

    public static void main(String[] args) throws Exception {
        if (args.length == 0 || args[0].equals("help") || args[0].equals("--help")) {
            usage();
            return;
        }
        Args a = new Args(args, 1);
        int status;
        switch (args[0]) {
            case "suite":
                status = SuiteRunner.run(a);
                break;
            case "bench":
                status = Bench.run(a);
                break;
            case "detect":
                status = Detect.run(a);
                break;
            default:
                usage();
                status = 2;
        }
        System.exit(status);
    }

    private static void usage() {
        System.out.println(String.join("\n",
                "JRace: dynamic data race detector for the JVM",
                "",
                "As an agent:",
                "  java -javaagent:jrace.jar=detector=fasttrack,include=com.example.* -jar app.jar",
                "    detector=fasttrack|vc|basicvc|dual|none  include=PATTERNS  exclude=PATTERNS  out=FILE.json",
                "    text=stderr|stdout|none|FILE  stacks=site|full  depth=N  dualFail=exit|warn  verbose=true",
                "",
                "Evaluation harness:",
                "  java -jar jrace.jar suite  [--detector dual] [--runs 3] [--out results/suite.csv]",
                "  java -jar jrace.jar bench  [--workloads bench.Stress,...] [--threads 2,4,8,16] [--runs 5]",
                "                             [--warmup 1] [--modes none,basicvc,vc,fasttrack] [--jvm \"-Xmx2g\"] [--size N]",
                "  java -jar jrace.jar detect --spec eval/jacontebe/spec.txt [--runs 10] [--detector fasttrack]",
                "",
                "  --agent and --programs default to jrace.jar and jrace-programs.jar next to this jar."));
    }
}
