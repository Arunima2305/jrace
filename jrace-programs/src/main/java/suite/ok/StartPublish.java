package suite.ok;

/** The parent writes the configuration before start(); start() orders it before the child. */
public class StartPublish {
    private String config;

    public static void main(String[] args) throws InterruptedException {
        StartPublish s = new StartPublish();
        s.config = "mode=fast";
        Thread child = new Thread(() -> System.out.println("child sees " + s.config));
        child.start();
        child.join();
    }
}
