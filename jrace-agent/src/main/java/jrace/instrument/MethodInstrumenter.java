package jrace.instrument;

import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.commons.AdviceAdapter;

/**
 * Rewrites one method body so that it reports its events to
 * {@code jrace.runtime.Hooks}:
 *
 * <pre>
 * GETFIELD / GETSTATIC       Hooks.read / readStatic before the read
 * PUTFIELD / PUTSTATIC       Hooks.write / writeStatic before the write
 * volatile read              Hooks.volatileRead after it (acquire semantics)
 * volatile write             Hooks.volatileWrite before it (release semantics)
 * MONITORENTER               Hooks.acquire after it
 * MONITOREXIT                Hooks.release before it
 * synchronized method        acquire at entry, release at every exit, including exceptions
 * Thread.start / join        replaced by Hooks.start / join (fork and join edges)
 * Lock.lock / unlock / ...   replaced by Hooks.lock / unlock / ...
 * Object.wait                replaced by Hooks.monitorWait (release, wait, acquire)
 * other sync APIs            Hooks.unmodelled(apiId) before the call
 * </pre>
 *
 * Final fields are not tracked (they cannot race once the object is published),
 * nor are accesses in {@code <clinit>} (class initialisation is ordered by the
 * JVM's class-init lock) or in a constructor before its super() call (the
 * object is not yet initialised, and passing it to a method would not verify).
 *
 * <p>Extends {@link AdviceAdapter} because it tracks exactly where a
 * constructor's super() call ends and calls {@link #onMethodExit} before every
 * return.
 */
final class MethodInstrumenter extends AdviceAdapter {
    private static final String HOOKS = "jrace/runtime/Hooks";

    private final ClassContext cls;
    private final String methodName;
    private final boolean isStaticMethod;
    private final boolean isSynchronizedMethod;
    private final boolean trackFields;
    private boolean bodyStarted;
    private int line = -1;
    private Label syncStart;

    MethodInstrumenter(MethodVisitor mv, int access, String name, String desc, ClassContext cls) {
        super(Opcodes.ASM9, mv, access, name, desc);
        this.cls = cls;
        this.methodName = name;
        this.isStaticMethod = (access & ACC_STATIC) != 0;
        this.isSynchronizedMethod = (access & ACC_SYNCHRONIZED) != 0;
        this.trackFields = !name.equals("<clinit>");
    }

    // ---- synchronized methods -------------------------------------------------

    @Override
    protected void onMethodEnter() {
        bodyStarted = true;
        if (isSynchronizedMethod) {
            pushMethodLock();
            hook("acquire", "(Ljava/lang/Object;)V");
            syncStart = new Label();
            super.visitLabel(syncStart);
        }
    }

    @Override
    protected void onMethodExit(int opcode) {
        // Normal returns release here. Explicit and propagated exceptions go through
        // the catch-all handler added in visitMaxs, so ATHROW is ignored.
        if (isSynchronizedMethod && opcode != ATHROW) {
            pushMethodLock();
            hook("release", "(Ljava/lang/Object;)V");
        }
    }

    @Override
    public void visitMaxs(int maxStack, int maxLocals) {
        if (isSynchronizedMethod && syncStart != null) {
            // Catch-all handler, added last so it is the outermost entry in the
            // exception table: release, then rethrow.
            Label end = new Label();
            Label handler = new Label();
            super.visitLabel(end);
            super.visitTryCatchBlock(syncStart, end, handler, null);
            super.visitLabel(handler);
            pushMethodLock();
            hook("release", "(Ljava/lang/Object;)V");
            super.visitInsn(ATHROW);
        }
        super.visitMaxs(maxStack, maxLocals);
    }

    private void pushMethodLock() {
        if (!isStaticMethod) {
            super.visitVarInsn(ALOAD, 0);
        } else if ((cls.version & 0xFFFF) >= Opcodes.V1_5) {
            super.visitLdcInsn(Type.getObjectType(cls.name));
        } else {
            // LDC of a class constant needs class-file version 49+.
            super.visitLdcInsn(cls.dottedName);
            super.visitMethodInsn(INVOKESTATIC, "java/lang/Class", "forName",
                    "(Ljava/lang/String;)Ljava/lang/Class;", false);
        }
        cls.changed = true;
    }

    // ---- monitors -------------------------------------------------------------

    @Override
    public void visitInsn(int opcode) {
        if (opcode == MONITORENTER && bodyStarted) {
            super.visitInsn(DUP);
            super.visitInsn(MONITORENTER);
            hook("acquire", "(Ljava/lang/Object;)V");
            return;
        }
        if (opcode == MONITOREXIT && bodyStarted) {
            super.visitInsn(DUP);
            hook("release", "(Ljava/lang/Object;)V");
            super.visitInsn(MONITOREXIT);
            return;
        }
        super.visitInsn(opcode);
    }

    // ---- fields ---------------------------------------------------------------

    @Override
    public void visitLineNumber(int lineNumber, Label start) {
        line = lineNumber;
        super.visitLineNumber(lineNumber, start);
    }

    @Override
    public void visitFieldInsn(int opcode, String owner, String name, String desc) {
        if (!trackFields || !bodyStarted) {
            super.visitFieldInsn(opcode, owner, name, desc);
            return;
        }
        boolean isStatic = opcode == GETSTATIC || opcode == PUTSTATIC;
        ClassContext.FieldTarget f = cls.field(owner, name, desc, isStatic);
        if (f.isFinal) {
            super.visitFieldInsn(opcode, owner, name, desc);
            return;
        }
        boolean wide = desc.equals("J") || desc.equals("D");
        switch (opcode) {
            case GETFIELD:
                if (f.isVolatile) {
                    super.visitInsn(DUP);                          // obj obj
                    super.visitFieldInsn(opcode, owner, name, desc); // obj value
                    if (wide) {
                        super.visitInsn(DUP2_X1);                  // value obj value
                        super.visitInsn(POP2);                     // value obj
                    } else {
                        super.visitInsn(SWAP);                     // value obj
                    }
                    push(f.id);
                    hook("volatileRead", "(Ljava/lang/Object;I)V"); // value
                } else {
                    super.visitInsn(DUP);
                    push(f.id);
                    push(site());
                    hook("read", "(Ljava/lang/Object;II)V");
                    super.visitFieldInsn(opcode, owner, name, desc);
                }
                return;
            case PUTFIELD:
                copyReceiverOverValue(wide);                       // obj value obj
                push(f.id);
                if (f.isVolatile) {
                    hook("volatileWrite", "(Ljava/lang/Object;I)V");
                } else {
                    push(site());
                    hook("write", "(Ljava/lang/Object;II)V");
                }
                super.visitFieldInsn(opcode, owner, name, desc);
                return;
            case GETSTATIC:
                if (f.isVolatile) {
                    super.visitFieldInsn(opcode, owner, name, desc);
                    push(f.id);
                    hook("volatileReadStatic", "(I)V");
                } else {
                    push(f.id);
                    push(site());
                    hook("readStatic", "(II)V");
                    super.visitFieldInsn(opcode, owner, name, desc);
                }
                return;
            case PUTSTATIC:
                push(f.id);
                if (f.isVolatile) {
                    hook("volatileWriteStatic", "(I)V");
                } else {
                    push(site());
                    hook("writeStatic", "(II)V");
                }
                super.visitFieldInsn(opcode, owner, name, desc);
                return;
            default:
                super.visitFieldInsn(opcode, owner, name, desc);
        }
    }

    /** Stack: obj value  ->  obj value obj. */
    private void copyReceiverOverValue(boolean wideValue) {
        if (wideValue) {
            super.visitInsn(DUP2_X1); // value obj value
            super.visitInsn(POP2);    // value obj
            super.visitInsn(DUP_X2);  // obj value obj
        } else {
            super.visitInsn(DUP2);    // obj value obj value
            super.visitInsn(POP);     // obj value obj
        }
    }

    // ---- calls ------------------------------------------------------------------

    @Override
    public void visitMethodInsn(int opcode, String owner, String name, String desc, boolean itf) {
        if (owner.charAt(0) != '[' && rewriteCall(opcode, owner, name, desc)) {
            return;
        }
        super.visitMethodInsn(opcode, owner, name, desc, itf);
    }

    private boolean rewriteCall(int opcode, String owner, String name, String desc) {
        if (opcode == INVOKEVIRTUAL && (name.equals("start") || name.equals("join")) && cls.isThread(owner)) {
            if (name.equals("start") && desc.equals("()V")) {
                hook("start", "(Ljava/lang/Thread;)V");
                return true;
            }
            String joinDesc = name.equals("join") ? SyncApis.joinHook(desc) : null;
            if (joinDesc != null) {
                hook("join", joinDesc);
                return true;
            }
        }

        String lockHook = SyncApis.lockHook(name, desc);
        if (lockHook != null
                && ((opcode == INVOKEINTERFACE && owner.equals(SyncApis.LOCK))
                    || (opcode == INVOKEVIRTUAL && cls.isReentrantLock(owner)))) {
            hook(lockHook, SyncApis.lockHookDesc(desc));
            return true;
        }

        String waitDesc = SyncApis.waitHook(name, desc);
        if (waitDesc != null && (opcode == INVOKEVIRTUAL || opcode == INVOKEINTERFACE)) {
            hook("monitorWait", waitDesc);
            return true;
        }

        String api = SyncApis.unmodelled(owner, name);
        if (api != null) {
            push(jrace.runtime.Metadata.apiId(api));
            hook("unmodelled", "(I)V");
        }
        return false;
    }

    // ---- helpers ------------------------------------------------------------------

    private int site() {
        return cls.site(methodName, line);
    }

    private void hook(String name, String desc) {
        super.visitMethodInsn(INVOKESTATIC, HOOKS, name, desc, false);
        cls.changed = true;
    }

    @Override
    public void push(int value) {
        if (value >= -1 && value <= 5) {
            super.visitInsn(ICONST_0 + value);
        } else if (value >= Byte.MIN_VALUE && value <= Byte.MAX_VALUE) {
            super.visitIntInsn(BIPUSH, value);
        } else if (value >= Short.MIN_VALUE && value <= Short.MAX_VALUE) {
            super.visitIntInsn(SIPUSH, value);
        } else {
            super.visitLdcInsn(value);
        }
    }
}
