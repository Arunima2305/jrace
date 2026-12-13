package jrace.instrument;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;

/**
 * Rewrites one class file. Stack map frames are recomputed from scratch
 * (COMPUTE_FRAMES), which is why the input frames are skipped; class files
 * older than Java 6 have no frames and only need max stack recomputed.
 */
public final class Instrumenter {
    private final ClassInfoProvider provider;

    public Instrumenter(ClassInfoProvider provider) {
        this.provider = provider;
    }

    public Instrumenter() {
        this(new ClassInfoProvider());
    }

    /** @return the rewritten class, or null when nothing in it needed instrumenting */
    public byte[] instrument(byte[] classFile, ClassLoader loader) {
        ClassReader reader = new ClassReader(classFile);
        provider.register(loader, reader);
        int major = reader.readUnsignedShort(6);
        int flags = major >= (Opcodes.V1_6 & 0xFFFF) ? ClassWriter.COMPUTE_FRAMES : ClassWriter.COMPUTE_MAXS;
        ClassWriter writer = new HierarchyClassWriter(flags, provider, loader);
        ClassContext ctx = new ClassContext(provider, loader);
        reader.accept(new ClassInstrumenter(writer, ctx), ClassReader.SKIP_FRAMES);
        return ctx.changed ? writer.toByteArray() : null;
    }
}
