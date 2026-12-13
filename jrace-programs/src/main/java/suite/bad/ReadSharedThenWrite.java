package suite.bad;

/** BROKEN: main writes while the concurrent readers are still running. */
public class ReadSharedThenWrite {
    private int config = 1;

    public static void main(String[] args) throws InterruptedException {
        ReadSharedThenWrite s = new ReadSharedThenWrite();
        Thread[] readers = new Thread[4];
        long[] sums = new long[readers.length];
        for (int i = 0; i < readers.length; i++) {
            final int k = i;
            readers[i] = new Thread(() -> {
                for (int j = 0; j < 1000; j++) {
                    sums[k] += s.config;
                }
            });
            readers[i].start();
        }
        s.config = 2;
        for (Thread t : readers) {
            t.join();
        }
        System.out.println("sum0 = " + sums[0]);
    }
}
