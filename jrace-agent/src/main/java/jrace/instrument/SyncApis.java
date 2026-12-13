package jrace.instrument;

/**
 * Classifies method calls into synchronization JRace models (rewritten into
 * {@code Hooks} calls) and synchronization it does not model (counted, so a
 * report can warn that a race may be a false alarm).
 */
final class SyncApis {
    static final String THREAD = "java/lang/Thread";
    static final String LOCK = "java/util/concurrent/locks/Lock";
    static final String REENTRANT_LOCK = "java/util/concurrent/locks/ReentrantLock";

    private SyncApis() {
    }

    /** Hooks descriptor for a Thread.join overload, or null if not modelled. */
    static String joinHook(String desc) {
        switch (desc) {
            case "()V":
                return "(Ljava/lang/Thread;)V";
            case "(J)V":
                return "(Ljava/lang/Thread;J)V";
            case "(JI)V":
                return "(Ljava/lang/Thread;JI)V";
            default:
                return null;
        }
    }

    /** Hooks method name for a Lock method, or null. The descriptor is {@link #lockHookDesc}. */
    static String lockHook(String name, String desc) {
        switch (name + desc) {
            case "lock()V":
                return "lock";
            case "lockInterruptibly()V":
                return "lockInterruptibly";
            case "unlock()V":
                return "unlock";
            case "tryLock()Z":
            case "tryLock(JLjava/util/concurrent/TimeUnit;)Z":
                return "tryLock";
            default:
                return null;
        }
    }

    static String lockHookDesc(String desc) {
        return "(L" + LOCK + ";" + desc.substring(1);
    }

    /** Hooks descriptor for Object.wait overloads, or null. */
    static String waitHook(String name, String desc) {
        if (!name.equals("wait")) {
            return null;
        }
        switch (desc) {
            case "()V":
            case "(J)V":
            case "(JI)V":
                return "(Ljava/lang/Object;" + desc.substring(1);
            default:
                return null;
        }
    }

    /**
     * A name for a call to synchronization JRace does not model, or null.
     * Over-reporting is harmless: it only adds a "may be a false alarm" note.
     */
    static String unmodelled(String owner, String name) {
        if (owner.startsWith("java/util/concurrent/")) {
            if (owner.equals("java/util/concurrent/TimeUnit")
                    || owner.equals("java/util/concurrent/ThreadLocalRandom")
                    || owner.startsWith("java/util/concurrent/TimeoutException")) {
                return null;
            }
            return owner + "." + name;
        }
        switch (owner) {
            case "java/lang/invoke/VarHandle":
            case "sun/misc/Unsafe":
            case "jdk/internal/misc/Unsafe":
            case "java/util/Vector":
            case "java/util/Hashtable":
            case "java/lang/Thread$Builder":
            case "java/lang/Thread$Builder$OfPlatform":
            case "java/lang/Thread$Builder$OfVirtual":
                return owner + "." + name;
            case "java/util/Collections":
                return name.startsWith("synchronized") ? owner + "." + name : null;
            case THREAD:
                // Thread.join(Duration) and virtual-thread factories are not modelled.
                return name.equals("join") || name.startsWith("ofVirtual") || name.startsWith("startVirtualThread")
                        ? owner + "." + name : null;
            default:
                return null;
        }
    }
}
