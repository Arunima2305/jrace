package testprogs.events;

/** A constructor that writes a field after its super() call, plus a static initializer. */
public class SubjectCtor {
    static int initCount;

    static {
        initCount = 1; // <clinit> accesses are not tracked
    }

    int x;

    public SubjectCtor() {
        x = 1;
    }
}
