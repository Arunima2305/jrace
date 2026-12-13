package suite.bad;

/** BROKEN: bump() is not synchronized. */
public class ExceptionInSyncMethod {
    private int count;

    void bump() {
        count++;
        if (count % 2 == 0) {
            throw new IllegalStateException("even");
        }
    }

    public static void main(String[] args) throws InterruptedException {
        ExceptionInSyncMethod e = new ExceptionInSyncMethod();
        Runnable r = () -> {
            for (int i = 0; i < 1000; i++) {
                try {
                    e.bump();
                } catch (IllegalStateException ignored) {
                    // expected on every other call
                }
            }
        };
        Thread a = new Thread(r);
        Thread b = new Thread(r);
        a.start();
        b.start();
        a.join();
        b.join();
        System.out.println("count = " + e.count);
    }
}
