package suite.bad;

/** BROKEN: no lock; the race is only visible if Base.value and Derived.value resolve to one field. */
public class InheritedField {
    static class Base {
        protected int value;
    }

    static class Derived extends Base {
    }

    public static void main(String[] args) throws InterruptedException {
        Derived d = new Derived();
        Base asBase = d;
        Thread a = new Thread(() -> {
            for (int i = 0; i < 1000; i++) {
                d.value++;
            }
        });
        Thread b = new Thread(() -> {
            for (int i = 0; i < 1000; i++) {
                asBase.value++;
            }
        });
        a.start();
        b.start();
        a.join();
        b.join();
        System.out.println("value = " + d.value);
    }
}
