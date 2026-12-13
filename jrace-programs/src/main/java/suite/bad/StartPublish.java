package suite.bad;

/** BROKEN: the parent writes the configuration after start(), concurrently with the child's read. */
public class StartPublish {
    private String config = null;

    public static void main(String[] args) throws InterruptedException {
        StartPublish s = new StartPublish();
        Thread child = new Thread(() -> System.out.println("child sees " + s.config));
        child.start();
        s.config = "mode=fast";
        child.join();
    }
}
