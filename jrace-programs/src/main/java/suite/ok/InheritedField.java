package suite.ok;

/**
 * A field declared in a base class is accessed through both the base and the
 * subclass type. The bytecode names different owners (Base.value, Derived.value);
 * both must map to the same location.
 */
public class InheritedField {
    static class Base {
        protected int value;
    }

    static class Derived extends Base {
    }

    public static void main(String[] args) throws InterruptedException {
        Derived d = new Derived();
        Base asBase = d;
        Object lock = new Object();
        Thread a = new Thread(() -> {
            for (int i = 0; i < 1000; i++) {
                synchronized (lock) {
                    d.value++;
                }
            }
        });
        Thread b = new Thread(() -> {
            for (int i = 0; i < 1000; i++) {
                synchronized (lock) {
                    asBase.value++;
                }
            }
        });
        a.start();
        b.start();
        a.join();
        b.join();
        System.out.println("value = " + d.value);
    }
}
