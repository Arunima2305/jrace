package jrace.runtime;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stack traces and the "site" encoding used in shadow memory.
 *
 * <p>A site is an int. A value &ge; 0 is a static code location from
 * {@link Metadata#siteId}, which costs nothing at run time. In {@code stacks=full}
 * mode every access instead captures its whole stack, interns it here, and
 * stores {@code -(stackId + 1)}, so the earlier access of a race can be shown
 * with a full trace too (much slower; a debugging mode).
 */
public final class StackTable {
    public static final int DEFAULT_DEPTH = 32;

    private final ConcurrentHashMap<List<StackTraceElement>, Integer> ids = new ConcurrentHashMap<>();
    private final List<StackTraceElement[]> stacks = new ArrayList<>();
    private final int maxDepth;

    public StackTable(int maxDepth) {
        this.maxDepth = maxDepth;
    }

    /** Captures the caller's application stack and returns it encoded as a (negative) site. */
    public int captureSite() {
        StackTraceElement[] frames = appStack(maxDepth);
        List<StackTraceElement> key = Arrays.asList(frames);
        Integer id = ids.get(key);
        if (id == null) {
            synchronized (stacks) {
                id = ids.get(key);
                if (id == null) {
                    id = stacks.size();
                    stacks.add(frames);
                    ids.put(key, id);
                }
            }
        }
        return -(id + 1);
    }

    /** The frames for a site: the full stack in full mode, else the single static location. */
    public StackTraceElement[] frames(int site) {
        if (site < 0) {
            synchronized (stacks) {
                int id = -site - 1;
                return id < stacks.size() ? stacks.get(id) : new StackTraceElement[0];
            }
        }
        Metadata.SiteInfo info = Metadata.site(site);
        return info == null ? new StackTraceElement[0] : new StackTraceElement[] {info.frame()};
    }

    /** The current thread's stack with JRace's own frames removed. */
    public static StackTraceElement[] appStack(int maxDepth) {
        StackTraceElement[] all = new Throwable().getStackTrace();
        List<StackTraceElement> out = new ArrayList<>(Math.min(all.length, maxDepth));
        for (StackTraceElement e : all) {
            if (e.getClassName().startsWith("jrace.")) {
                continue;
            }
            out.add(e);
            if (out.size() >= maxDepth) {
                break;
            }
        }
        return out.toArray(new StackTraceElement[0]);
    }
}
