package jrace.instrument;

import jrace.runtime.Metadata;

/** State shared by the visitors of one class being instrumented. */
final class ClassContext {
    final ClassInfoProvider provider;
    final ClassLoader loader;
    String name;
    String dottedName;
    String source;
    int version;
    boolean isInterface;
    /** Set when any instruction was rewritten; otherwise the original bytes are kept. */
    boolean changed;

    ClassContext(ClassInfoProvider provider, ClassLoader loader) {
        this.provider = provider;
        this.loader = loader;
    }

    /**
     * Resolves the field an instruction refers to. The id is keyed by the
     * declaring class, so {@code Sub.x} and {@code Base.x} share one id.
     */
    FieldTarget field(String owner, String fieldName, String desc, boolean isStatic) {
        ClassInfoProvider.ResolvedField r = provider.resolveField(owner, fieldName, desc, loader);
        String declaring = r == null ? owner : r.owner;
        boolean isVolatile = r != null && r.isVolatile();
        boolean isFinal = r != null && r.isFinal();
        int id = Metadata.fieldId(declaring, fieldName, desc, isStatic, isVolatile);
        return new FieldTarget(id, isVolatile, isFinal);
    }

    int site(String method, int line) {
        return Metadata.siteId(dottedName, method, source, line);
    }

    boolean isThread(String owner) {
        return owner.equals(SyncApis.THREAD) || provider.isSubclassOf(owner, SyncApis.THREAD, loader);
    }

    boolean isReentrantLock(String owner) {
        return owner.equals(SyncApis.REENTRANT_LOCK) || provider.isSubclassOf(owner, SyncApis.REENTRANT_LOCK, loader);
    }

    static final class FieldTarget {
        final int id;
        final boolean isVolatile;
        final boolean isFinal;

        FieldTarget(int id, boolean isVolatile, boolean isFinal) {
            this.id = id;
            this.isVolatile = isVolatile;
            this.isFinal = isFinal;
        }
    }
}
