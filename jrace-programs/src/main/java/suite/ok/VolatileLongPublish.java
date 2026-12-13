package suite.ok;

/** Like VolatilePublish but with two-slot types: a volatile long flag publishes a double. */
public class VolatileLongPublish {
    private double value;
    private volatile long stamp;

    public static void main(String[] args) throws InterruptedException {
        VolatileLongPublish p = new VolatileLongPublish();
        Thread writer = new Thread(() -> {
            p.value = 3.25;
            p.stamp = 7L;
        });
        Thread reader = new Thread(() -> {
            while (p.stamp == 0L) {
                Thread.onSpinWait();
            }
            System.out.println("value = " + p.value + " stamp = " + p.stamp);
        });
        reader.start();
        writer.start();
        writer.join();
        reader.join();
    }
}
