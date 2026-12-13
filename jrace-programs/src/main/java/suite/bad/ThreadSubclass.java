package suite.bad;

/** BROKEN: the parent reads the result after sleeping, without join(). */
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
        Thread.sleep(100);
        System.out.println("result = " + w.result);
        w.join();
    }
}
