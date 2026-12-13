package jrace.runtime;

/**
 * Receives the events emitted by instrumented code. Static fields are passed
 * with {@code obj == null}. Production uses {@link Engine}; tests plug in a
 * recorder to check the exact event sequence a class emits.
 */
public interface EventSink {
    void read(Object obj, int fieldId, int site);

    void write(Object obj, int fieldId, int site);

    void volatileRead(Object obj, int fieldId);

    void volatileWrite(Object obj, int fieldId);

    void acquire(Object lock);

    void release(Object lock);

    /** The current thread is about to start {@code child}. */
    void fork(Thread child);

    /** The current thread has observed {@code child} terminate. */
    void join(Thread child);

    /** Synchronization JRace does not model was executed. */
    void unmodelled(int apiId);

    EventSink NONE = new EventSink() {
        @Override
        public void read(Object obj, int fieldId, int site) {
        }

        @Override
        public void write(Object obj, int fieldId, int site) {
        }

        @Override
        public void volatileRead(Object obj, int fieldId) {
        }

        @Override
        public void volatileWrite(Object obj, int fieldId) {
        }

        @Override
        public void acquire(Object lock) {
        }

        @Override
        public void release(Object lock) {
        }

        @Override
        public void fork(Thread child) {
        }

        @Override
        public void join(Thread child) {
        }

        @Override
        public void unmodelled(int apiId) {
        }
    };
}
