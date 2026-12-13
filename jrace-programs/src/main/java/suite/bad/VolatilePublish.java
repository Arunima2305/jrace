package suite.bad;

/** BROKEN: the flag is not volatile, so nothing orders the data write before the read. */
public class VolatilePublish {
    private int data;
    private boolean ready;

    public static void main(String[] args) throws InterruptedException {
        VolatilePublish p = new VolatilePublish();
        Thread reader = new Thread(() -> {
            long deadline = System.nanoTime() + 2_000_000_000L; // without volatile the loop may never see the flag
            while (!p.ready && System.nanoTime() < deadline) {
                Thread.yield();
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
