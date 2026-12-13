package jrace.instrument;

import org.objectweb.asm.ClassWriter;

/**
 * A ClassWriter whose frame computation asks {@link ClassInfoProvider} for
 * common superclasses instead of loading classes with Class.forName.
 */
final class HierarchyClassWriter extends ClassWriter {
    private final ClassInfoProvider provider;
    private final ClassLoader loader;

    HierarchyClassWriter(int flags, ClassInfoProvider provider, ClassLoader loader) {
        super(flags);
        this.provider = provider;
        this.loader = loader;
    }

    @Override
    protected String getCommonSuperClass(String type1, String type2) {
        return provider.commonSuperClass(type1, type2, loader);
    }
}
