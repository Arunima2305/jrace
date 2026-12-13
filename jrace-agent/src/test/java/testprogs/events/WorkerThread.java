package testprogs.events;

/** A Thread subclass: start()/join() calls on it must still be recognised. */
public class WorkerThread extends Thread {
    public int result;

    @Override
    public void run() {
        result = 42;
    }

    public static int runIt() throws InterruptedException {
        WorkerThread w = new WorkerThread();
        w.start();
        w.join();
        return w.result;
    }
}
