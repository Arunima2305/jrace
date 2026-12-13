package suite.ok;

/** A writer publishes data through a volatile flag; the reader waits for the flag. */
public class VolatilePublish {
    private int data;
    private volatile boolean ready;

    public static void main(String[] args) throws InterruptedException {
        VolatilePublish p = new VolatilePublish();
        Thread reader = new Thread(() -> {
            while (!p.ready) {
                Thread.onSpinWait();
            }
            System.out.println("data = " + p.data);
        });
        Thread writer = new Thread(() -> {
            p.data = 42;
            p.ready = true;
        });
        reader.start();
        writer.start();
        reader.join();
        writer.join();
    }
}
