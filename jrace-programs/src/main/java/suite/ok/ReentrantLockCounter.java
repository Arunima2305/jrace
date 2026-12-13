package suite.ok;

import java.util.concurrent.locks.ReentrantLock;

/** A ReentrantLock in the lock/try/finally/unlock idiom protects the counter. */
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

    public static void main(String[] args) throws InterruptedException {
        ReentrantLockCounter c = new ReentrantLockCounter();
        Thread a = new Thread(() -> { for (int i = 0; i < 2000; i++) c.increment(); });
        Thread b = new Thread(() -> { for (int i = 0; i < 2000; i++) c.increment(); });
        a.start();
        b.start();
        a.join();
        b.join();
        System.out.println("count = " + c.count);
    }
}
