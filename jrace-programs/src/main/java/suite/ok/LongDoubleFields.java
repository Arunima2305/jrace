package suite.ok;

/** long and double fields (two stack slots each) updated under a lock. */
public class LongDoubleFields {
    private long total;
    private double sum;

    synchronized void add(long n) {
        total += n;
        sum += n / 2.0;
    }

    public static void main(String[] args) throws InterruptedException {
        LongDoubleFields f = new LongDoubleFields();
        Thread a = new Thread(() -> { for (int i = 0; i < 1000; i++) f.add(i); });
        Thread b = new Thread(() -> { for (int i = 0; i < 1000; i++) f.add(2L * i); });
        a.start();
        b.start();
        a.join();
        b.join();
        System.out.println("total = " + f.total + " sum = " + f.sum);
    }
}
