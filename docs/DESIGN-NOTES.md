# JRace: implementation notes

How the implementation maps onto the design doc, and every place where it
refines or departs from it, with the reason.

## Component map

| Design doc component | Code |
|---|---|
| 1. Java agent | `jrace.agent`: `JRaceAgent` (premain), `AgentOptions`, `ClassFilter`, `JRaceTransformer`, `Session` (reports at exit), `HeapMonitor` |
| 2. Instrumentation (ASM) | `jrace.instrument`: `Instrumenter`, `ClassInstrumenter`, `MethodInstrumenter`, `ClassInfoProvider`, `HierarchyClassWriter`, `SyncApis` |
| 3. Runtime and thread state | `jrace.runtime`: `Hooks` (called by rewritten bytecode), `Engine`, `ThreadState`, `ThreadRegistry`, `SyncEngine`, `VectorClock`, `Epoch`, `Metadata` |
| 4. Shadow memory | `jrace.runtime`: `LocationMap`, `WeakIdentityMap`, `FieldSlots` |
| 5. Detectors | `jrace.detector`: `VectorClockDetector` (DJIT+ / basic), `FastTrackDetector`, `DualDetector` |
| 6. Race reports | `jrace.report`: `Reporter`, `RaceRecord`, `Summary`, `ReportWriter`, `Json` |
| 7. Evaluation harness | `jrace.eval`: `Main`, `SuiteRunner`, `Bench`, `Detect`; programs in `jrace-programs` |

## Departures from the design doc

### Synchronization rules are shared; detectors only check accesses

The doc gives the `Detector` interface all eight methods. The doc also says
that "both detectors share the same synchronization rules and differ only in
how they store and check a field's read and write history". The code follows
the second statement: `SyncEngine` implements the sync-rule table once, and
`AccessDetector` has only `read` and `write`.

The benefit: the `DualDetector` differential test compares exactly the part
that differs between the algorithms, and the thread clocks C_t are computed
once instead of twice.

### Three detectors instead of two

- `fasttrack`: FastTrack, as in the doc.
- `vc`: **DJIT+**, including the optimisation that makes it DJIT+ (Pozniansky
  and Schuster): a thread's accesses inside one *time frame* (between two of
  its releases) are checked only once, so a repeat read with
  `R[x][t] == C[t][t]` or a repeat write with `W[x][t] == C[t][t]` returns
  immediately.
- `basicvc`: the doc's pseudo-code verbatim, a full O(n) check on every
  access. The FastTrack paper calls this "a traditional vector-clock detector".

The doc's pseudo-code is labelled DJIT+ but is really the basic detector.
Benchmarking both keeps the comparison honest: "FastTrack vs DJIT+" is the
stronger baseline, while "FastTrack vs basic vector clocks" is the larger
reported speed-up.

### What "the detectors agree" means precisely

The randomised differential test (`DifferentialTest`, 600,000 random traces
in a soak run) found that "identical races on every access" is too strong.
FastTrack's precision theorem guarantees the following, and `DualDetector`
checks exactly this:

1. Up to and including the first race on each location, every access gets the
   **same verdict** from both detectors (race or no race).
2. At that first race FastTrack may report **fewer race kinds**, never one
   that DJIT+ does not report.

The one case where (2) matters: a write that is ordered after all earlier
reads deflates FastTrack's read vector, so FastTrack forgets those reads. A
later write that races with that write is reported by both detectors, as
write-write; DJIT+ also reports read-write against the forgotten reads.
`DetectorTraceTest.fastTrackForgetsReadsOrderedBeforeADeflatingWrite` pins
this down.

After a location's first race, FastTrack deliberately keeps less history, so
later reports on that location are not compared.

At the level of a whole run (which fields have races) the two detectors agree
on every program in the suite.

### wait/notify is modelled

The doc lists wait/notify as a non-goal and as an open question. It turned
out to be nearly free: `Object.wait()` releases the monitor and re-acquires
it before returning, so the instrumentation replaces `wait` with
`Hooks.monitorWait`, which does release → wait → acquire. `notify` needs
nothing: the notifier's later monitor exit is the release.
`suite.ok.WaitNotifyHandoff` raises a false alarm without this and passes
with it.

### Accesses that are deliberately not tracked

- **Final fields.** They cannot race once the object is published; skipping
  them removes a large share of events.
- **`<clinit>`**, as the doc says. Class initialisation is ordered by the
  JVM's class-init lock.
- **Constructor code before `super()`.** The object is uninitialised there.
  Passing it to a hook would fail verification, and it cannot be shared yet.
  `AdviceAdapter` tracks exactly where `super()` returns.

### Details of the synchronization model

- **Volatile write**: the hook runs *before* the write, so a reader that sees
  the new value also sees the writer's clock. **Volatile read**: the hook runs
  *after* the read, for the same reason. Volatile clocks are copy-on-write
  snapshots, so readers join them without a lock.
- **Lock release** copies C_t into L_m, as in the doc. A **volatile write**
  joins into V_v, because several writers may contribute to it.
- **Re-entrant monitors** are not depth-tracked. A nested release/acquire on
  a lock the thread still holds only adds harmless clock ticks: no other
  thread can acquire the lock in between.
- **`ReentrantLock`**: calls through `Lock` or `ReentrantLock` (including
  subclasses) are rewritten. The happens-before edge is created only when the
  runtime object really is a `ReentrantLock`, and `unlock` creates an edge
  only if the lock is held. Other `Lock` implementations, such as the views of
  a `ReentrantReadWriteLock`, are counted as unmodelled.
- **Timed `join(ms)`** creates an edge only if the thread has really
  terminated (`!isAlive()`).

### "May be a false alarm"

Synchronization outside the model is recorded, never guessed at:

- Calls into `java.util.concurrent` (other than the modelled lock calls),
  `VarHandle`, `Unsafe`, `Vector`, `Hashtable`, `Collections.synchronized*`,
  virtual-thread factories and `Thread.join(Duration)` are counted when they
  execute.
- Threads that run instrumented code but were not started by an instrumented
  `Thread.start()` (for example executor pool threads) are counted as
  "unforked".

If either count is non-zero, the report says that a race may be a false alarm
and lists the cause.

### Reports

- Each report shows the current access's full stack, captured once per
  distinct race. The earlier access is shown by its code site (class,
  method, file, line), stored as an int in shadow memory. `stacks=full`
  stores an interned full stack for every access instead; this is a slow
  debugging mode.
- Duplicates are merged per (race kind, field, current site, earlier site)
  with a count. Race kind is part of the key, so write-write and read-write
  on the same line appear as separate entries.

### Shadow memory

The doc's design is kept: weak keys, identity semantics, static fields by
id. Implementation choices:

- `WeakIdentityMap` uses 64 segments, immutable hash chains and lock-free
  reads. Writes lock a single segment.
- Per object, `FieldSlots` is a small copy-on-write array from field id to
  shadow.
- Statics live in an array indexed by field id.
- A daemon `jrace-cleaner` thread drops entries of collected keys every
  100 ms.

Java has no ephemerons, so a dead object's shadow state is reclaimed one GC
after the object itself. "Peak live heap" therefore includes the shadow state
of objects that died since the previous GC. This is real memory JRace holds,
and it affects all detectors the same way.

### Robustness

- Classes are inspected by reading class files as resources, never by loading
  them inside the transformer.
- Frames are recomputed with `COMPUTE_FRAMES`, using a `getCommonSuperClass`
  that reads class files instead of calling `Class.forName`.
- A class that fails to instrument is loaded unchanged and counted.
- No exception from JRace code ever reaches the application: hook errors are
  counted and the first few are printed.
- ASM is shaded to `jrace.shaded.asm`.

## Known limits

All of these are documented non-goals or open questions in the design doc.

- Only observed executions are analysed. No prediction.
- Arrays are not tracked (stretch goal).
- Executors, latches, atomics, `Condition.await`, `ReadWriteLock` and
  similar are not modelled. Programs that use them are flagged, but can
  still receive false alarms.
- JDK classes are never instrumented.
- Agent jars attached to a JVM that is already running (`agentmain`) are not
  supported. Classes that are already loaded would need retransformation,
  and threads that were already started would lack their fork edges.
- Measurements assume a 64-bit JVM: epochs are read without locks as plain
  volatile longs.
