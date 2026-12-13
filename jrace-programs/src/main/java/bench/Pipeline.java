package bench;

/**
 * Producer/consumer pipeline over a bounded buffer built with wait/notifyAll.
 * Producers fill Item objects and hand them to consumers, so each item's
 * fields are written by one thread and read by another: ordered only through
 * the buffer's monitor.
 *
 * <p>Usage: {@code bench.Pipeline [threads] [items per producer]} (half producers, half consumers)
 */
public class Pipeline {
    static final class Item {
        int id;
        long payload;
        long checksum;
    }

    static final class Buffer {
        private final Item[] slots;
        private int head;
        private int tail;
        private int size;

        Buffer(int capacity) {
            slots = new Item[capacity];
        }

        synchronized void put(Item item) throws InterruptedException {
            while (size == slots.length) {
                wait();
            }
            slots[tail] = item;
            tail = (tail + 1) % slots.length;
            size++;
            notifyAll();
        }

        synchronized Item take() throws InterruptedException {
            while (size == 0) {
                wait();
            }
            Item item = slots[head];
            slots[head] = null;
            head = (head + 1) % slots.length;
            size--;
            notifyAll();
            return item;
        }
    }

    public static void main(String[] args) throws InterruptedException {
        int threads = Math.max(2, args.length > 0 ? Integer.parseInt(args[0]) : 4);
        int itemsPerProducer = args.length > 1 ? Integer.parseInt(args[1]) : 50_000;
        int producers = threads / 2;
        int consumers = threads - producers;
        int total = producers * itemsPerProducer;

        Buffer buffer = new Buffer(256);
        Thread[] all = new Thread[threads];
        long[] consumed = new long[consumers];
        for (int p = 0; p < producers; p++) {
            final int base = p * itemsPerProducer;
            all[p] = new Thread(() -> {
                try {
                    for (int i = 0; i < itemsPerProducer; i++) {
                        Item it = new Item();
                        it.id = base + i;
                        it.payload = (long) it.id * 31;
                        it.checksum = it.payload ^ it.id;
                        buffer.put(it);
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }, "producer-" + p);
        }
        for (int c = 0; c < consumers; c++) {
            final int k = c;
            final int quota = total / consumers + (c < total % consumers ? 1 : 0);
            all[producers + c] = new Thread(() -> {
                try {
                    long sum = 0;
                    for (int i = 0; i < quota; i++) {
                        Item it = buffer.take();
                        if ((it.payload ^ it.id) != it.checksum) {
                            throw new IllegalStateException("corrupt item " + it.id);
                        }
                        sum += it.payload;
                    }
                    consumed[k] = sum;
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }, "consumer-" + c);
        }
        for (Thread t : all) {
            t.start();
        }
        long sum = 0;
        for (int i = 0; i < all.length; i++) {
            all[i].join();
        }
        for (long s : consumed) {
            sum += s;
        }
        System.gc();
        System.out.println("Pipeline threads=" + threads + " items=" + total + " sum=" + sum);
    }
}
