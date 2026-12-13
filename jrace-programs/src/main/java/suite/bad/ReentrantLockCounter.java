package suite.bad;

import java.util.concurrent.locks.ReentrantLock;

/** BROKEN: the second thread increments without taking the lock. */
public class ReentrantLockCounter {
    private final ReentrantLock lock = new ReentrantLock();
    private int count;

    void increment() {
        lock.lock();
        try {
            count++;
        } finally {
            lock.unlock();
        }
    }

    void incrementUnlocked() {
        count++;
    }

    public static void main(String[] args) throws InterruptedException {
        ReentrantLockCounter c = new ReentrantLockCounter();
        Thread a = new Thread(() -> { for (int i = 0; i < 2000; i++) c.increment(); });
        Thread b = new Thread(() -> { for (int i = 0; i < 2000; i++) c.incrementUnlocked(); });
        a.start();
        b.start();
        a.join();
        b.join();
        System.out.println("count = " + c.count);
    }
}
