package jrace.agent;

import java.util.ArrayList;
import java.util.List;

/**
 * Agent options, given as {@code -javaagent:jrace.jar=key=value,key=value}.
 *
 * <pre>
 * detector=fasttrack|vc|basicvc|dual|none  detector (default fasttrack); vc = DJIT+; none = measure only
 * include=com.example.*             classes to instrument; repeat the key or separate with ';'
 * exclude=com.example.gen.*         classes never to instrument (JDK and JRace are always excluded)
 * out=jrace-report.json             JSON report path, or none
 * text=stderr|stdout|none|PATH      where the readable report goes (default stderr)
 * stacks=site|full                  full = record a stack for every access (slow; full trace for both accesses)
 * depth=32                          maximum stack depth in reports
 * dualFail=exit|warn                in dual mode, exit with status 3 when the detectors disagree (default exit)
 * verbose=true                      log each instrumented class and every transform failure
 * </pre>
 */
public final class AgentOptions {
    public String detector = "fasttrack";
    public final List<String> include = new ArrayList<>();
    public final List<String> exclude = new ArrayList<>();
    public String out = "jrace-report.json";
    public String text = "stderr";
    public boolean fullStacks;
    public int depth = 32;
    public boolean dualFailExit = true;
    public boolean verbose;

    public static AgentOptions parse(String args) {
        AgentOptions o = new AgentOptions();
        if (args == null || args.isBlank()) {
            return o;
        }
        for (String part : args.split(",")) {
            part = part.trim();
            if (part.isEmpty()) {
                continue;
            }
            int eq = part.indexOf('=');
            String key = eq < 0 ? part : part.substring(0, eq).trim();
            String value = eq < 0 ? "true" : part.substring(eq + 1).trim();
            switch (key) {
                case "detector":
                    o.detector = value.toLowerCase();
                    break;
                case "include":
                    addPatterns(o.include, value);
                    break;
                case "exclude":
                    addPatterns(o.exclude, value);
                    break;
                case "out":
                    o.out = value;
                    break;
                case "text":
                    o.text = value;
                    break;
                case "stacks":
                    if (!value.equals("site") && !value.equals("full")) {
                        throw new IllegalArgumentException("stacks must be site or full");
                    }
                    o.fullStacks = value.equals("full");
                    break;
                case "depth":
                    o.depth = Integer.parseInt(value);
                    break;
                case "dualFail":
                    o.dualFailExit = !value.equals("warn");
                    break;
                case "verbose":
                    o.verbose = Boolean.parseBoolean(value);
                    break;
                default:
                    throw new IllegalArgumentException("unknown JRace option '" + key + "'");
            }
        }
        return o;
    }

    private static void addPatterns(List<String> list, String value) {
        for (String p : value.split("[;|]")) {
            if (!p.isBlank()) {
                list.add(p.trim());
            }
        }
    }
}
