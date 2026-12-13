package jrace.runtime;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * JVM-wide registries filled at instrumentation time: compact integer ids for
 * fields, code sites and unmodelled synchronization APIs. The ids are baked into
 * rewritten bytecode as constants, and mapped back to names only when a report
 * is written, so the hot path never touches this class.
 */
public final class Metadata {
    private Metadata() {
    }

    public static final class FieldInfo {
        public final int id;
        /** Internal name of the declaring class, e.g. {@code com/example/Counter}. */
        public final String owner;
        public final String name;
        public final String desc;
        public final boolean isStatic;
        public final boolean isVolatile;

        FieldInfo(int id, String owner, String name, String desc, boolean isStatic, boolean isVolatile) {
            this.id = id;
            this.owner = owner;
            this.name = name;
            this.desc = desc;
            this.isStatic = isStatic;
            this.isVolatile = isVolatile;
        }

        public String className() {
            return owner.replace('/', '.');
        }

        /** e.g. {@code com.example.Counter.count} */
        public String display() {
            return className() + "." + name;
        }
    }

    public static final class SiteInfo {
        public final int id;
        public final String className;
        public final String method;
        public final String file;
        public final int line;

        SiteInfo(int id, String className, String method, String file, int line) {
            this.id = id;
            this.className = className;
            this.method = method;
            this.file = file;
            this.line = line;
        }

        public StackTraceElement frame() {
            return new StackTraceElement(className, method, file, line);
        }
    }

    private static final List<FieldInfo> FIELDS = new ArrayList<>();
    private static final Map<String, Integer> FIELD_IDS = new HashMap<>();
    private static final List<SiteInfo> SITES = new ArrayList<>();
    private static final Map<String, Integer> SITE_IDS = new HashMap<>();
    private static final List<String> APIS = new ArrayList<>();
    private static final Map<String, Integer> API_IDS = new HashMap<>();

    public static synchronized int fieldId(String owner, String name, String desc, boolean isStatic, boolean isVolatile) {
        String key = owner + '.' + name + ':' + desc;
        Integer id = FIELD_IDS.get(key);
        if (id == null) {
            id = FIELDS.size();
            FIELDS.add(new FieldInfo(id, owner, name, desc, isStatic, isVolatile));
            FIELD_IDS.put(key, id);
        }
        return id;
    }

    public static synchronized FieldInfo field(int id) {
        return id >= 0 && id < FIELDS.size() ? FIELDS.get(id) : null;
    }

    public static synchronized int fieldCount() {
        return FIELDS.size();
    }

    /** @param className dotted class name */
    public static synchronized int siteId(String className, String method, String file, int line) {
        String key = className + '#' + method + '#' + line;
        Integer id = SITE_IDS.get(key);
        if (id == null) {
            id = SITES.size();
            SITES.add(new SiteInfo(id, className, method, file, line));
            SITE_IDS.put(key, id);
        }
        return id;
    }

    public static synchronized SiteInfo site(int id) {
        return id >= 0 && id < SITES.size() ? SITES.get(id) : null;
    }

    public static synchronized int apiId(String api) {
        Integer id = API_IDS.get(api);
        if (id == null) {
            id = APIS.size();
            APIS.add(api);
            API_IDS.put(api, id);
        }
        return id;
    }

    public static synchronized String api(int id) {
        return id >= 0 && id < APIS.size() ? APIS.get(id) : "?";
    }
}
