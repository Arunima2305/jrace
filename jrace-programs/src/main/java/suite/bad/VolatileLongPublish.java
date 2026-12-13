package suite.bad;

/** BROKEN: the long stamp is not volatile, so the double is read without ordering. */
public class VolatileLongPublish {
    private double value;
    private long stamp;

    public static void main(String[] args) throws InterruptedException {
        VolatileLongPublish p = new VolatileLongPublish();
        Thread writer = new Thread(() -> {
            p.value = 3.25;
            p.stamp = 7L;
        });
        Thread reader = new Thread(() -> {
            long deadline = System.nanoTime() + 2_000_000_000L;
            while (p.stamp == 0L && System.nanoTime() < deadline) {
                Thread.yield();
            }
            System.out.println("value = " + p.value + " stamp = " + p.stamp);
        });
        reader.start();
        writer.start();
        writer.join();
        reader.join();
    }
}
