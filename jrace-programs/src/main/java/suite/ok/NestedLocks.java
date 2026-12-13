package suite.ok;

/** One thread holds two nested locks, the other only the inner one; both hold the guarding lock b. */
public class NestedLocks {
    private final Object a = new Object();
    private final Object b = new Object();
    private int shared;

    public static void main(String[] args) throws InterruptedException {
        NestedLocks n = new NestedLocks();
        Thread t1 = new Thread(() -> {
            for (int i = 0; i < 1000; i++) {
                synchronized (n.a) {
                    synchronized (n.b) {
                        n.shared++;
                    }
                }
            }
        });
        Thread t2 = new Thread(() -> {
            for (int i = 0; i < 1000; i++) {
                synchronized (n.b) {
                    n.shared++;
                }
            }
        });
        t1.start();
        t2.start();
        t1.join();
        t2.join();
        System.out.println("shared = " + n.shared);
    }
}
