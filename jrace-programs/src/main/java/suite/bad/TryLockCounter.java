package suite.bad;

import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;

/** BROKEN: the second thread increments without trying the lock at all. */
public class TryLockCounter {
    private final Lock lock = new ReentrantLock();
    private int count;

    void spinIncrement() {
        while (!lock.tryLock()) {
            Thread.yield();
        }
        try {
            count++;
        } finally {
            lock.unlock();
        }
    }

    public static void main(String[] args) throws InterruptedException {
        TryLockCounter c = new TryLockCounter();
        Thread a = new Thread(() -> { for (int i = 0; i < 1000; i++) c.spinIncrement(); });
        Thread b = new Thread(() -> { for (int i = 0; i < 1000; i++) c.count++; });
        a.start();
        b.start();
        a.join();
        b.join();
        System.out.println("count = " + c.count);
    }
}
