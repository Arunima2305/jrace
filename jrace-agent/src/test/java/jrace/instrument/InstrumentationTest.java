package jrace.instrument;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.util.CheckClassAdapter;

import jrace.runtime.EventSink;
import jrace.runtime.Hooks;
import jrace.runtime.Metadata;

/**
 * One test per construct in the scope table: an instrumented method must emit
 * exactly the expected event sequence, and must still compute the same result.
 */
class InstrumentationTest {

    /** Records events as short strings, e.g. "write x" or "acquire". */
    static final class Recorder implements EventSink {
        final List<String> events = Collections.synchronizedList(new ArrayList<>());

        private static String name(int fieldId) {
            return Metadata.field(fieldId).name;
        }

        @Override
        public void read(Object obj, int fieldId, int site) {
            events.add("read " + name(fieldId));
        }

        @Override
        public void write(Object obj, int fieldId, int site) {
            events.add("write " + name(fieldId));
        }

        @Override
        public void volatileRead(Object obj, int fieldId) {
            events.add("vread " + name(fieldId));
        }

        @Override
        public void volatileWrite(Object obj, int fieldId) {
            events.add("vwrite " + name(fieldId));
        }

        @Override
        public void acquire(Object lock) {
            events.add("acquire");
        }

        @Override
        public void release(Object lock) {
            events.add("release");
        }

        @Override
        public void fork(Thread child) {
            events.add("fork");
        }

        @Override
        public void join(Thread child) {
            events.add("join");
        }

        @Override
        public void unmodelled(int apiId) {
            events.add("unmodelled " + Metadata.api(apiId));
        }
    }

    private Recorder rec;
    private InstrumentingClassLoader loader;
    private Object subject;

    @BeforeEach
    void setUp() throws Exception {
        rec = new Recorder();
        Hooks.install(rec);
        loader = new InstrumentingClassLoader("testprogs.events.");
        subject = loader.loadClass("testprogs.events.Subject").getConstructor().newInstance();
        rec.events.clear();
    }

    @AfterEach
    void tearDown() {
        Hooks.install(null);
    }

    private Object call(String method, Object... args) throws Exception {
        for (Method m : subject.getClass().getMethods()) {
            if (m.getName().equals(method) && m.getParameterCount() == args.length) {
                try {
                    return m.invoke(java.lang.reflect.Modifier.isStatic(m.getModifiers()) ? null : subject, args);
                } catch (InvocationTargetException e) {
                    throw (Exception) e.getCause();
                }
            }
        }
        throw new NoSuchMethodException(method);
    }

    private void expect(String... events) {
        assertEquals(List.of(events), new ArrayList<>(rec.events));
        rec.events.clear();
    }

    @Test
    void getfieldAndPutfield() throws Exception {
        call("writeX", 7);
        expect("write x");
        assertEquals(7, call("readX"));
        expect("read x");
    }

    @Test
    void getstaticAndPutstatic() throws Exception {
        call("writeS", 11);
        expect("write s");
        assertEquals(11, call("readS"));
        expect("read s");
    }

    @Test
    void volatileInstanceField() throws Exception {
        call("writeV", 5);
        expect("vwrite v");
        assertEquals(5, call("readV"));
        expect("vread v");
    }

    @Test
    void volatileStaticLong() throws Exception {
        call("writeSv", 1L << 40);
        expect("vwrite sv");
        assertEquals(1L << 40, call("readSv"));
        expect("vread sv");
    }

    @Test
    void wideFieldsKeepTheirValues() throws Exception {
        call("writeWide", 0x1234_5678_9ABCL);
        call("writeDbl", 2.5);
        call("writeVd", -1.75);
        expect("write wide", "write dbl", "vwrite vd");
        assertEquals(0x1234_5678_9ABCL, call("readWide"));
        assertEquals(2.5, call("readDbl"));
        assertEquals(-1.75, call("readVd"));
        expect("read wide", "read dbl", "vread vd");
    }

    @Test
    void finalFieldsAreNotTracked() throws Exception {
        assertEquals(1, call("readFinal"));
        expect();
    }

    @Test
    void synchronizedMethod() throws Exception {
        call("syncWrite", 3);
        expect("acquire", "write x", "release");
    }

    @Test
    void synchronizedMethodReleasesOnException() throws Exception {
        assertThrows(IllegalStateException.class, () -> call("syncThrow"));
        expect("acquire", "write x", "release");
    }

    @Test
    void staticSynchronizedMethod() throws Exception {
        call("staticSync");
        expect("acquire", "write s", "release");
    }

    @Test
    void synchronizedBlock() throws Exception {
        call("block", new Object());
        expect("acquire", "write x", "release");
    }

    @Test
    void threadStartAndJoin() throws Exception {
        call("startJoin");
        expect("fork", "join");
        call("timedJoin");
        expect("fork", "join");
    }

    @Test
    void threadSubclassStartAndJoin() throws Exception {
        Class<?> w = loader.loadClass("testprogs.events.WorkerThread");
        assertEquals(42, w.getMethod("runIt").invoke(null));
        assertEquals(List.of("fork", "write result", "join", "read result"), new ArrayList<>(rec.events));
    }

    @Test
    void reentrantLock() throws Exception {
        call("reentrantLock", new ReentrantLock());
        expect("acquire", "write x", "release");
    }

    @Test
    void tryLockThroughLockInterface() throws Exception {
        assertEquals(true, call("tryLockInterface", (Lock) new ReentrantLock()));
        expect("acquire", "write x", "release");
    }

    @Test
    void waitReleasesAndReacquiresTheMonitor() throws Exception {
        call("waitShort");
        expect("acquire", "release", "acquire", "release");
    }

    @Test
    void unmodelledSynchronizationIsCounted() throws Exception {
        assertEquals(1, call("atomic", new AtomicInteger()));
        expect("unmodelled java/util/concurrent/atomic/AtomicInteger.incrementAndGet");
    }

    @Test
    void constructorWritesAfterSuperAreTrackedButClinitIsNot() throws Exception {
        loader.loadClass("testprogs.events.SubjectCtor").getConstructor().newInstance();
        expect("write x");
    }

    @Test
    void inheritedFieldResolvesToDeclaringClass() throws Exception {
        Object child = loader.loadClass("testprogs.events.SubjectChild").getConstructor().newInstance();
        rec.events.clear();
        child.getClass().getMethod("readInherited").invoke(child);
        expect("read x");
        int viaChild = Metadata.fieldId("testprogs/events/Subject", "x", "I", false, false);
        assertEquals("testprogs/events/Subject", Metadata.field(viaChild).owner);
    }

    @Test
    void everyRewrittenClassPassesAsmVerification() throws Exception {
        for (String c : List.of("Subject", "SubjectChild", "SubjectCtor", "WorkerThread")) {
            loader.loadClass("testprogs.events." + c);
        }
        assertTrue(loader.rewritten.size() >= 4, "classes were rewritten: " + loader.rewritten.keySet());
        for (Map.Entry<String, byte[]> e : loader.rewritten.entrySet()) {
            StringWriter sw = new StringWriter();
            CheckClassAdapter.verify(new ClassReader(e.getValue()), loader, false, new PrintWriter(sw));
            assertEquals("", sw.toString(), "verification of " + e.getKey());
        }
    }
}
