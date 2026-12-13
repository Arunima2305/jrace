package jrace.agent;

import java.lang.management.ManagementFactory;
import java.lang.management.MemoryPoolMXBean;
import java.lang.management.MemoryType;
import java.lang.management.MemoryUsage;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

import javax.management.NotificationEmitter;
import javax.management.openmbean.CompositeData;

import com.sun.management.GarbageCollectionNotificationInfo;
import com.sun.management.GcInfo;

/**
 * Measures memory for the overhead evaluation.
 *
 * <ul>
 *   <li><b>peakLiveHeap</b>: the largest heap occupancy seen right after any GC.
 *       After a GC only live objects remain, so this measures the memory a run
 *       really needs (program data plus shadow state), not garbage awaiting
 *       collection.</li>
 *   <li><b>peakHeapUsed</b>: the sum of the heap pools' peak usage, garbage included.</li>
 * </ul>
 */
final class HeapMonitor {
    private final AtomicLong peakLive = new AtomicLong();
    private final Set<String> heapPools = new HashSet<>();

    HeapMonitor() {
        for (MemoryPoolMXBean pool : ManagementFactory.getMemoryPoolMXBeans()) {
            if (pool.getType() == MemoryType.HEAP) {
                heapPools.add(pool.getName());
            }
        }
        for (java.lang.management.GarbageCollectorMXBean gc : ManagementFactory.getGarbageCollectorMXBeans()) {
            if (gc instanceof NotificationEmitter) {
                ((NotificationEmitter) gc).addNotificationListener((n, handback) -> {
                    if (GarbageCollectionNotificationInfo.GARBAGE_COLLECTION_NOTIFICATION.equals(n.getType())) {
                        GarbageCollectionNotificationInfo info =
                                GarbageCollectionNotificationInfo.from((CompositeData) n.getUserData());
                        record(info.getGcInfo());
                    }
                }, null, null);
            }
        }
    }

    private void record(GcInfo info) {
        if (info == null) {
            return;
        }
        long used = 0;
        for (Map.Entry<String, MemoryUsage> e : info.getMemoryUsageAfterGc().entrySet()) {
            if (heapPools.contains(e.getKey())) {
                used += e.getValue().getUsed();
            }
        }
        peakLive.accumulateAndGet(used, Math::max);
    }

    /** Peak post-GC heap occupancy, including each collector's most recent GC (synchronously). */
    long peakLiveHeap() {
        for (java.lang.management.GarbageCollectorMXBean gc : ManagementFactory.getGarbageCollectorMXBeans()) {
            if (gc instanceof com.sun.management.GarbageCollectorMXBean) {
                record(((com.sun.management.GarbageCollectorMXBean) gc).getLastGcInfo());
            }
        }
        return peakLive.get();
    }

    long peakHeapUsed() {
        long sum = 0;
        for (MemoryPoolMXBean pool : ManagementFactory.getMemoryPoolMXBeans()) {
            if (pool.getType() == MemoryType.HEAP && pool.getPeakUsage() != null) {
                sum += pool.getPeakUsage().getUsed();
            }
        }
        return sum;
    }
}
