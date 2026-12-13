package testprogs.events;

/** Accesses an inherited field: the bytecode owner is SubjectChild, the declaring class Subject. */
public class SubjectChild extends Subject {
    public int readInherited() { return x; }
}
