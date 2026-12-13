package suite.ok;

/** A worker computes a result; join() orders it before the parent's read. */
public class JoinCollect {
    private long result;

    public static void main(String[] args) throws InterruptedException {
        JoinCollect j = new JoinCollect();
        Thread worker = new Thread(() -> {
            long sum = 0;
            for (int i = 1; i <= 1000; i++) {
                sum += i;
            }
            j.result = sum;
        });
        worker.start();
        worker.join();
        System.out.println("result = " + j.result);
    }
}
