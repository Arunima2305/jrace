package jrace.agent;

import java.util.ArrayList;
import java.util.List;

/**
 * Decides which classes get instrumented, by internal name. JDK classes and
 * JRace's own classes are never instrumented.
 *
 * <p>Patterns use dotted names: {@code com.example.*} matches the package and
 * its subpackages, {@code com.example.Foo*} is a prefix, {@code com.example.Foo}
 * matches that class and its nested classes, and {@code *} matches everything.
 */
public final class ClassFilter {
    private static final String[] ALWAYS_EXCLUDED = {
        "java/", "javax/", "jdk/", "sun/", "com/sun/", "jrace/",
    };

    private final List<String[]> include = new ArrayList<>();
    private final List<String[]> exclude = new ArrayList<>();

    public ClassFilter(List<String> includePatterns, List<String> excludePatterns) {
        for (String p : includePatterns) {
            include.add(compile(p));
        }
        for (String p : excludePatterns) {
            exclude.add(compile(p));
        }
    }

    /** A pattern as {prefix, exact-or-null}. */
    private static String[] compile(String pattern) {
        String p = pattern.replace('.', '/');
        if (p.equals("*") || p.equals("**")) {
            return new String[] {"", null};
        }
        if (p.endsWith("/**")) {
            return new String[] {p.substring(0, p.length() - 2), null};
        }
        if (p.endsWith("*")) {
            return new String[] {p.substring(0, p.length() - 1), null};
        }
        return new String[] {p + "$", p};
    }

    private static boolean matches(String[] pattern, String name) {
        return name.startsWith(pattern[0]) || name.equals(pattern[1]);
    }

    public boolean accept(String internalName) {
        for (String prefix : ALWAYS_EXCLUDED) {
            if (internalName.startsWith(prefix)) {
                return false;
            }
        }
        for (String[] p : exclude) {
            if (matches(p, internalName)) {
                return false;
            }
        }
        if (include.isEmpty()) {
            return true;
        }
        for (String[] p : include) {
            if (matches(p, internalName)) {
                return true;
            }
        }
        return false;
    }
}
