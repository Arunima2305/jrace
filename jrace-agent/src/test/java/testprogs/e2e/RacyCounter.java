package testprogs.e2e;

public class RacyCounter {
    int count;

    public static void main(String[] args) throws InterruptedException {
        RacyCounter c = new RacyCounter();
        Thread a = new Thread(() -> { for (int i = 0; i < 500; i++) c.count++; });
        Thread b = new Thread(() -> { for (int i = 0; i < 500; i++) c.count++; });
        a.start();
        b.start();
        a.join();
        b.join();
    }
}
