package suite.ok;

/** A static counter guarded by static synchronized methods (the class object is the lock). */
public class StaticSyncCounter {
    private static long total;

    static synchronized void add(int n) {
        total += n;
    }

    public static void main(String[] args) throws InterruptedException {
        Thread[] ts = new Thread[3];
        for (int i = 0; i < ts.length; i++) {
            final int k = i + 1;
            ts[i] = new Thread(() -> { for (int j = 0; j < 1000; j++) add(k); });
            ts[i].start();
        }
        for (Thread t : ts) {
            t.join();
        }
        System.out.println("total = " + total);
    }
}
