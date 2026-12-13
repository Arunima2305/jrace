package testprogs.e2e;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Correctly synchronized through an executor and Future.get(), which JRace
 * does not model: the expected outcome is a (false) report flagged as
 * "may be a false alarm". This documents the known limit.
 */
public class ExecutorHandoff {
    int value;

    public static void main(String[] args) throws Exception {
        ExecutorHandoff h = new ExecutorHandoff();
        ExecutorService pool = Executors.newSingleThreadExecutor();
        Future<?> f = pool.submit(() -> { h.value = 5; });
        f.get();
        h.value++;
        pool.shutdown();
    }
}
