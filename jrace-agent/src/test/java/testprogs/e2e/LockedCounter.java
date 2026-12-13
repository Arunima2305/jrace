package testprogs.e2e;

public class LockedCounter {
    int count;

    synchronized void inc() { count++; }

    public static void main(String[] args) throws InterruptedException {
        LockedCounter c = new LockedCounter();
        Thread a = new Thread(() -> { for (int i = 0; i < 500; i++) c.inc(); });
        Thread b = new Thread(() -> { for (int i = 0; i < 500; i++) c.inc(); });
        a.start();
        b.start();
        a.join();
        b.join();
        if (c.count != 1000) {
            throw new AssertionError("instrumentation changed program behaviour: " + c.count);
        }
    }
}
