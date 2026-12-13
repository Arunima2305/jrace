package jrace.instrument;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.Opcodes;

/**
 * Answers class-hierarchy questions during instrumentation by reading class
 * files as resources, never by loading classes: loading a class from inside a
 * ClassFileTransformer can recurse into the transformer, initialise classes too
 * early, or load them in the wrong loader.
 *
 * <p>Used to resolve which class declares a field (and whether it is volatile or
 * final), to recognise Thread and ReentrantLock subclasses, and to compute stack
 * map frames.
 */
public final class ClassInfoProvider {

    /** Header and fields of one class file. */
    public static final class ClassInfo {
        final String name;
        final String superName;
        final String[] interfaces;
        final boolean isInterface;
        /** "name:desc" to access flags */
        final Map<String, Integer> fields;

        ClassInfo(String name, String superName, String[] interfaces, boolean isInterface, Map<String, Integer> fields) {
            this.name = name;
            this.superName = superName;
            this.interfaces = interfaces == null ? new String[0] : interfaces;
            this.isInterface = isInterface;
            this.fields = fields;
        }
    }

    /** The class that declares a field, and the field's access flags. */
    public static final class ResolvedField {
        public final String owner;
        public final int access;

        ResolvedField(String owner, int access) {
            this.owner = owner;
            this.access = access;
        }

        public boolean isVolatile() {
            return (access & Opcodes.ACC_VOLATILE) != 0;
        }

        public boolean isFinal() {
            return (access & Opcodes.ACC_FINAL) != 0;
        }
    }

    private static final ClassInfo MISSING = new ClassInfo("?", null, null, false, Map.of());

    private final Map<ClassLoader, Map<String, ClassInfo>> byLoader = new WeakHashMap<>();
    private final Map<String, ClassInfo> bootstrap = new ConcurrentHashMap<>();

    private Map<String, ClassInfo> cache(ClassLoader loader) {
        if (loader == null) {
            return bootstrap;
        }
        synchronized (byLoader) {
            return byLoader.computeIfAbsent(loader, l -> new ConcurrentHashMap<>());
        }
    }

    /** Records the class being transformed, whose bytes are at hand (it may not be readable as a resource). */
    public void register(ClassLoader loader, ClassReader reader) {
        ClassInfo info = parse(reader);
        cache(loader).put(info.name, info);
    }

    /** Class info for an internal name, or null if its class file cannot be found. */
    public ClassInfo get(String name, ClassLoader loader) {
        Map<String, ClassInfo> c = cache(loader);
        ClassInfo info = c.get(name);
        if (info == null) {
            info = read(name, loader); // I/O outside any lock
            c.put(name, info == null ? MISSING : info);
        }
        return info == MISSING ? null : info;
    }

    private static ClassInfo read(String name, ClassLoader loader) {
        String resource = name + ".class";
        try (InputStream in = open(resource, loader)) {
            return in == null ? null : parse(new ClassReader(in));
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private static InputStream open(String resource, ClassLoader loader) {
        InputStream in = loader != null ? loader.getResourceAsStream(resource) : null;
        if (in == null) {
            in = ClassLoader.getSystemResourceAsStream(resource);
        }
        return in;
    }

    private static ClassInfo parse(ClassReader reader) {
        final String[] header = new String[2];
        final String[][] ifaces = new String[1][];
        final boolean[] isInterface = new boolean[1];
        final Map<String, Integer> fields = new HashMap<>();
        reader.accept(new ClassVisitor(Opcodes.ASM9) {
            @Override
            public void visit(int version, int access, String name, String signature, String superName, String[] interfaces) {
                header[0] = name;
                header[1] = superName;
                ifaces[0] = interfaces;
                isInterface[0] = (access & Opcodes.ACC_INTERFACE) != 0;
            }

            @Override
            public FieldVisitor visitField(int access, String name, String descriptor, String signature, Object value) {
                fields.put(name + ':' + descriptor, access);
                return null;
            }
        }, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        return new ClassInfo(header[0], header[1], ifaces[0], isInterface[0], fields);
    }

    /**
     * JVMS 5.4.3.2 field resolution: the class itself, then its superinterfaces
     * (recursively), then its superclass (recursively). Returns null if the
     * hierarchy cannot be read.
     */
    public ResolvedField resolveField(String owner, String name, String desc, ClassLoader loader) {
        return resolve(owner, name + ':' + desc, loader, 0);
    }

    private ResolvedField resolve(String cls, String key, ClassLoader loader, int depth) {
        if (cls == null || depth > 64) {
            return null;
        }
        ClassInfo info = get(cls, loader);
        if (info == null) {
            return null;
        }
        Integer access = info.fields.get(key);
        if (access != null) {
            return new ResolvedField(info.name, access);
        }
        for (String itf : info.interfaces) {
            ResolvedField r = resolve(itf, key, loader, depth + 1);
            if (r != null) {
                return r;
            }
        }
        return resolve(info.superName, key, loader, depth + 1);
    }

    /** True if {@code name} is {@code ancestor} or a subclass of it. */
    public boolean isSubclassOf(String name, String ancestor, ClassLoader loader) {
        String c = name;
        for (int depth = 0; c != null && depth < 64; depth++) {
            if (c.equals(ancestor)) {
                return true;
            }
            ClassInfo info = get(c, loader);
            if (info == null) {
                return false;
            }
            c = info.superName;
        }
        return false;
    }

    /** Most specific common superclass, used for stack map frames. Falls back to Object. */
    public String commonSuperClass(String a, String b, ClassLoader loader) {
        if (a.equals(b)) {
            return a;
        }
        ClassInfo ia = get(a, loader);
        ClassInfo ib = get(b, loader);
        if (ia == null || ib == null || ia.isInterface || ib.isInterface) {
            return "java/lang/Object";
        }
        java.util.Set<String> supers = new java.util.HashSet<>();
        for (String c = a; c != null; ) {
            supers.add(c);
            ClassInfo info = get(c, loader);
            c = info == null ? null : info.superName;
        }
        for (String c = b; c != null; ) {
            if (supers.contains(c)) {
                return c;
            }
            ClassInfo info = get(c, loader);
            c = info == null ? null : info.superName;
        }
        return "java/lang/Object";
    }
}
