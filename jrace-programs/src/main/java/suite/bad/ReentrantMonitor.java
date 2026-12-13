package suite.bad;

/** BROKEN: the second thread uses an unsynchronized helper. */
public class ReentrantMonitor {
    private int count;

    synchronized void incrementTwice() {
        add();
        add();
    }

    synchronized void add() {
        count++;
    }

    void addUnsafe() {
        count++;
    }

    public static void main(String[] args) throws InterruptedException {
        ReentrantMonitor m = new ReentrantMonitor();
        Thread a = new Thread(() -> { for (int i = 0; i < 1000; i++) m.incrementTwice(); });
        Thread b = new Thread(() -> { for (int i = 0; i < 1000; i++) m.addUnsafe(); });
        a.start();
        b.start();
        a.join();
        b.join();
        System.out.println("count = " + m.count);
    }
}
