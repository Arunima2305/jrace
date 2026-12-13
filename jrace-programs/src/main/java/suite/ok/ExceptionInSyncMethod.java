package suite.ok;

/**
 * A synchronized method throws after writing. The JVM releases the monitor on
 * the exception path, and so must the detector: otherwise the next thread to
 * take the lock would see a false race.
 */
public class ExceptionInSyncMethod {
    private int count;

    synchronized void bump() {
        count++;
        if (count % 2 == 0) {
            throw new IllegalStateException("even");
        }
    }

    public static void main(String[] args) throws InterruptedException {
        ExceptionInSyncMethod e = new ExceptionInSyncMethod();
        Runnable r = () -> {
            for (int i = 0; i < 1000; i++) {
                try {
                    e.bump();
                } catch (IllegalStateException ignored) {
                    // expected on every other call
                }
            }
        };
        Thread a = new Thread(r);
        Thread b = new Thread(r);
        a.start();
        b.start();
        a.join();
        b.join();
        System.out.println("count = " + e.count);
    }
}
