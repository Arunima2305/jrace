package suite.ok;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;

/** tryLock() and tryLock(timeout), called through the Lock interface; only acquired locks count. */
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

    void timedIncrement() throws InterruptedException {
        while (!lock.tryLock(10, TimeUnit.MILLISECONDS)) {
            // retry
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
        Thread b = new Thread(() -> {
            try {
                for (int i = 0; i < 1000; i++) c.timedIncrement();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        a.start();
        b.start();
        a.join();
        b.join();
        System.out.println("count = " + c.count);
    }
}
