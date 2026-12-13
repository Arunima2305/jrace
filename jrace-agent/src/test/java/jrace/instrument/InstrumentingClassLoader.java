package jrace.instrument;

import java.io.IOException;
import java.io.InputStream;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Child-first loader that instruments classes under one package prefix with
 * the real {@link Instrumenter}, exactly as the agent would, and delegates
 * everything else (including jrace.runtime.Hooks) to the test class loader.
 * Defining the classes through a normal loader also runs the JVM's bytecode
 * verifier on the rewritten code.
 */
public final class InstrumentingClassLoader extends ClassLoader {
    private final String prefix;
    private final Instrumenter instrumenter = new Instrumenter();
    public final Map<String, byte[]> rewritten = new ConcurrentHashMap<>();

    public InstrumentingClassLoader(String prefix) {
        super(InstrumentingClassLoader.class.getClassLoader());
        this.prefix = prefix;
    }

    @Override
    protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
        if (!name.startsWith(prefix)) {
            return super.loadClass(name, resolve);
        }
        synchronized (getClassLoadingLock(name)) {
            Class<?> c = findLoadedClass(name);
            if (c == null) {
                byte[] original = bytes(name);
                byte[] out = instrumenter.instrument(original, this);
                if (out == null) {
                    out = original;
                } else {
                    rewritten.put(name, out);
                }
                c = defineClass(name, out, 0, out.length);
            }
            if (resolve) {
                resolveClass(c);
            }
            return c;
        }
    }

    private byte[] bytes(String name) throws ClassNotFoundException {
        try (InputStream in = getParent().getResourceAsStream(name.replace('.', '/') + ".class")) {
            if (in == null) {
                throw new ClassNotFoundException(name);
            }
            return in.readAllBytes();
        } catch (IOException e) {
            throw new ClassNotFoundException(name, e);
        }
    }
}
