package suite.ok;

/**
 * Four threads read a field concurrently (FastTrack's read-shared vector case);
 * after joining them all, main writes it (which deflates the history back to an epoch).
 */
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
        for (Thread t : readers) {
            t.join();
        }
        s.config = 2;
        Thread late = new Thread(() -> System.out.println("late reader sees " + s.config));
        late.start();
        late.join();
        System.out.println("sum0 = " + sums[0]);
    }
}
