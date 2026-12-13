package suite.bad;

/** BROKEN: the parent sleeps instead of joining; sleeping creates no ordering. */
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
        Thread.sleep(100);
        System.out.println("result = " + j.result);
        worker.join();
    }
}
