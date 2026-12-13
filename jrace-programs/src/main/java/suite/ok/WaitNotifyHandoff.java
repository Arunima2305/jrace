package suite.ok;

/**
 * A producer hands an item to a consumer with wait/notifyAll. wait() releases
 * the monitor and re-acquires it, which is what orders the producer's write
 * before the consumer's read.
 */
public class WaitNotifyHandoff {
    private int item;
    private boolean available;

    synchronized void put(int v) {
        item = v;
        available = true;
        notifyAll();
    }

    synchronized int take() throws InterruptedException {
        while (!available) {
            wait();
        }
        return item;
    }

    public static void main(String[] args) throws InterruptedException {
        WaitNotifyHandoff h = new WaitNotifyHandoff();
        Thread consumer = new Thread(() -> {
            try {
                System.out.println("took " + h.take());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        consumer.start();
        Thread.sleep(50); // let the consumer block in wait() first
        Thread producer = new Thread(() -> h.put(99));
        producer.start();
        consumer.join();
        producer.join();
    }
}
