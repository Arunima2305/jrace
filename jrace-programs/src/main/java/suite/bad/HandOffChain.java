package suite.bad;

/** BROKEN: T3 reads the data without waiting for T2's signal. */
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
        Thread t3 = new Thread(() -> System.out.println("data = " + c.data));
        t3.start();
        t2.start();
        t1.start();
        t1.join();
        t2.join();
        t3.join();
    }
}
