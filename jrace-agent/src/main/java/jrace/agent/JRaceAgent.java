package jrace.agent;

import java.lang.instrument.Instrumentation;

import jrace.runtime.Engine;
import jrace.runtime.Hooks;

/**
 * Entry point for {@code java -javaagent:jrace.jar=OPTIONS -jar app.jar}.
 *
 * <p>Installs the detector, registers the class transformer before the
 * application's main class loads, and writes the race report at JVM exit.
 */
public final class JRaceAgent {
    private JRaceAgent() {
    }

    public static void premain(String args, Instrumentation inst) {
        long start = System.nanoTime();
        AgentOptions options;
        try {
            options = AgentOptions.parse(args);
        } catch (RuntimeException e) {
            System.err.println("[jrace] bad agent options '" + args + "': " + e.getMessage());
            System.err.println("[jrace] usage: -javaagent:jrace.jar=detector=fasttrack|vc|dual|none,"
                    + "include=com.example.*,out=jrace-report.json,text=stderr");
            throw e;
        }

        HeapMonitor heap = new HeapMonitor();
        Engine engine = null;
        JRaceTransformer transformer = null;
        if (!options.detector.equals("none")) {
            // premain runs on the thread that will run main().
            engine = new Engine(options.detector, Thread.currentThread(), options.fullStacks, options.depth);
            Hooks.install(engine);
            transformer = new JRaceTransformer(new ClassFilter(options.include, options.exclude), options.verbose);
            inst.addTransformer(transformer, false);
        }

        Session session = new Session(options, engine, transformer, heap, start);
        Runtime.getRuntime().addShutdownHook(new Thread(session::finish, "jrace-report"));
    }
}
