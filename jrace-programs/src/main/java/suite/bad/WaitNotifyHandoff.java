package suite.bad;

/** BROKEN: the producer writes the item after leaving the synchronized block. */
public class WaitNotifyHandoff {
    private int item;
    private boolean available;

    void put(int v) {
        synchronized (this) {
            available = true;
            notifyAll();
        }
        item = v;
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
        Thread.sleep(50);
        Thread producer = new Thread(() -> h.put(99));
        producer.start();
        consumer.join();
        producer.join();
    }
}
