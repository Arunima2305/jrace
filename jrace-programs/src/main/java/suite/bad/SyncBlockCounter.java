package suite.bad;

/** BROKEN: the synchronized block is missing, so increments race. */
public class SyncBlockCounter {
    private int count;

    void increment() {
        count++;
    }

    public static void main(String[] args) throws InterruptedException {
        SyncBlockCounter c = new SyncBlockCounter();
        Thread[] ts = new Thread[4];
        for (int i = 0; i < ts.length; i++) {
            ts[i] = new Thread(() -> {
                for (int j = 0; j < 1000; j++) {
                    c.increment();
                }
            });
            ts[i].start();
        }
        for (Thread t : ts) {
            t.join();
        }
        System.out.println("count = " + c.count);
    }
}
