package suite.ok;

/**
 * Happens-before is transitive: T1 writes data and signals T2 through lock l1;
 * T2 signals T3 through lock l2; T3 then reads data without any lock of its own.
 */
public class HandOffChain {
    private final Object l1 = new Object();
    private final Object l2 = new Object();
    private boolean flag1;
    private boolean flag2;
    private int data;

    public static void main(String[] args) throws InterruptedException {
        HandOffChain c = new HandOffChain();
        Thread t1 = new Thread(() -> {
            c.data = 7;
            synchronized (c.l1) {
                c.flag1 = true;
            }
        });
        Thread t2 = new Thread(() -> {
            while (true) {
                synchronized (c.l1) {
                    if (c.flag1) {
                        break;
                    }
                }
                Thread.yield();
            }
            synchronized (c.l2) {
                c.flag2 = true;
            }
        });
        Thread t3 = new Thread(() -> {
            while (true) {
                synchronized (c.l2) {
                    if (c.flag2) {
                        break;
                    }
                }
                Thread.yield();
            }
            System.out.println("data = " + c.data);
        });
        t3.start();
        t2.start();
        t1.start();
        t1.join();
        t2.join();
        t3.join();
    }
}
