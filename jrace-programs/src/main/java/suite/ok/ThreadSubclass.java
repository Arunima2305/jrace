package suite.ok;

/** start() and join() called on a Thread subclass type. */
public class ThreadSubclass {
    static class Worker extends Thread {
        int result;

        @Override
        public void run() {
            int r = 0;
            for (int i = 0; i < 100; i++) {
                r += i;
            }
            result = r;
        }
    }

    public static void main(String[] args) throws InterruptedException {
        Worker w = new Worker();
        w.start();
        w.join();
        System.out.println("result = " + w.result);
    }
}
