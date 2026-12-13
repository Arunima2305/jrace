package testprogs.events;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;

/** One method per instrumented construct; InstrumentationTest checks the exact events each emits. */
public class Subject {
    public int x;
    public static int s;
    public volatile int v;
    public static volatile long sv;
    public long wide;
    public double dbl;
    public volatile double vd;
    public final int fin = Integer.parseInt("1"); // not a compile-time constant, so reads use GETFIELD

    public int readX() { return x; }
    public void writeX(int a) { x = a; }
    public int readS() { return s; }
    public void writeS(int a) { s = a; }
    public int readV() { return v; }
    public void writeV(int a) { v = a; }
    public long readSv() { return sv; }
    public void writeSv(long a) { sv = a; }
    public long readWide() { return wide; }
    public void writeWide(long a) { wide = a; }
    public double readDbl() { return dbl; }
    public void writeDbl(double a) { dbl = a; }
    public double readVd() { return vd; }
    public void writeVd(double a) { vd = a; }
    public int readFinal() { return fin; }

    public synchronized void syncWrite(int a) { x = a; }

    public synchronized void syncThrow() {
        x = 1;
        throw new IllegalStateException("boom");
    }

    public static synchronized void staticSync() { s = 9; }

    public void block(Object lock) {
        synchronized (lock) {
            x = 2;
        }
    }

    public void startJoin() throws InterruptedException {
        Thread t = new Thread(() -> { });
        t.start();
        t.join();
    }

    public void timedJoin() throws InterruptedException {
        Thread t = new Thread(() -> { });
        t.start();
        t.join(10_000);
    }

    public void reentrantLock(ReentrantLock l) {
        l.lock();
        try {
            x = 3;
        } finally {
            l.unlock();
        }
    }

    public boolean tryLockInterface(Lock l) {
        if (l.tryLock()) {
            try {
                x = 4;
            } finally {
                l.unlock();
            }
            return true;
        }
        return false;
    }

    public void waitShort() throws InterruptedException {
        synchronized (this) {
            wait(1);
        }
    }

    public int atomic(AtomicInteger a) { return a.incrementAndGet(); }
}
