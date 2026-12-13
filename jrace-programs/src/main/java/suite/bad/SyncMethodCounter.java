package suite.bad;

/** BROKEN: get() is not synchronized, so main's progress read races with the increments. */
public class SyncMethodCounter {
    private int count;

    synchronized void increment() {
        count++;
    }

    int get() {
        return count;
    }

    public static void main(String[] args) throws InterruptedException {
        SyncMethodCounter c = new SyncMethodCounter();
        Thread a = new Thread(() -> { for (int i = 0; i < 2000; i++) c.increment(); });
        Thread b = new Thread(() -> { for (int i = 0; i < 2000; i++) c.increment(); });
        a.start();
        b.start();
        System.out.println("progress = " + c.get());
        a.join();
        b.join();
        System.out.println("count = " + c.get());
    }
}
