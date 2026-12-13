package bench;

/**
 * Lock-heavy workload: threads transfer money between random accounts, locking
 * both accounts in a fixed order. Every access is protected, so it must report
 * no races; the cost is dominated by acquire/release (O(n) in both detectors).
 *
 * <p>Usage: {@code bench.Bank [threads] [transfers per thread] [accounts]}
 */
public class Bank {
    static final class Account {
        final int id;
        long balance;
        int transfers;

        Account(int id, long balance) {
            this.id = id;
            this.balance = balance;
        }
    }

    public static void main(String[] args) throws InterruptedException {
        int threads = args.length > 0 ? Integer.parseInt(args[0]) : 4;
        int transfers = args.length > 1 ? Integer.parseInt(args[1]) : 200_000;
        int accountCount = args.length > 2 ? Integer.parseInt(args[2]) : 1_000;

        Account[] accounts = new Account[accountCount];
        for (int i = 0; i < accountCount; i++) {
            accounts[i] = new Account(i, 1_000);
        }
        Thread[] workers = new Thread[threads];
        for (int t = 0; t < threads; t++) {
            final int seed = t * 7919 + 1;
            workers[t] = new Thread(() -> {
                int x = seed;
                for (int i = 0; i < transfers; i++) {
                    x = x * 1103515245 + 12345;
                    int a = (x >>> 8) % accountCount;
                    x = x * 1103515245 + 12345;
                    int b = (x >>> 8) % accountCount;
                    if (a == b) {
                        continue;
                    }
                    Account first = accounts[Math.min(a, b)];
                    Account second = accounts[Math.max(a, b)];
                    synchronized (first) {
                        synchronized (second) {
                            long amount = Math.min(10, accounts[a].balance);
                            accounts[a].balance -= amount;
                            accounts[b].balance += amount;
                            first.transfers++;
                            second.transfers++;
                        }
                    }
                }
            }, "teller-" + t);
            workers[t].start();
        }
        for (Thread w : workers) {
            w.join();
        }
        long total = 0;
        for (Account a : accounts) {
            total += a.balance;
        }
        System.gc();
        System.out.println("Bank threads=" + threads + " total=" + total + " (expected " + 1_000L * accountCount + ")");
    }
}
