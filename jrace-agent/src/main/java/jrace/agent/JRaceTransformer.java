package jrace.agent;

import java.lang.instrument.ClassFileTransformer;
import java.security.ProtectionDomain;
import java.util.concurrent.atomic.AtomicInteger;

import jrace.instrument.Instrumenter;

/**
 * Rewrites application classes as they load. A class that fails to instrument
 * (for example, a method grown past the 64 KB limit) is loaded unchanged and
 * counted, never allowed to break the program.
 */
final class JRaceTransformer implements ClassFileTransformer {
    private final ClassFilter filter;
    private final Instrumenter instrumenter = new Instrumenter();
    private final boolean verbose;
    private final ClassLoader platformLoader = ClassLoader.getPlatformClassLoader();
    final AtomicInteger instrumented = new AtomicInteger();
    final AtomicInteger failed = new AtomicInteger();

    JRaceTransformer(ClassFilter filter, boolean verbose) {
        this.filter = filter;
        this.verbose = verbose;
    }

    @Override
    public byte[] transform(ClassLoader loader, String className, Class<?> classBeingRedefined,
                            ProtectionDomain protectionDomain, byte[] classfileBuffer) {
        // Hidden classes (lambdas) have no name; bootstrap and platform classes are the JDK.
        if (className == null || loader == null || loader == platformLoader || !filter.accept(className)) {
            return null;
        }
        try {
            byte[] out = instrumenter.instrument(classfileBuffer, loader);
            if (out != null) {
                instrumented.incrementAndGet();
                if (verbose) {
                    System.err.println("[jrace] instrumented " + className);
                }
            }
            return out;
        } catch (Throwable t) {
            int n = failed.incrementAndGet();
            if (verbose || n <= 5) {
                System.err.println("[jrace] could not instrument " + className + ", loading it unchanged: " + t);
            }
            return null;
        }
    }
}
