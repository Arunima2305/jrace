# JRace

**A dynamic data race detector for the JVM.**

JRace is a Java agent that finds data races in running Java programs. You
attach it at launch with `-javaagent`; it needs no source changes and no
recompilation. As classes load, JRace rewrites their bytecode to observe every
field access and every synchronization operation. It then applies a
happens-before analysis to report each pair of accesses that the program
leaves unordered.

JRace implements three detectors over one shared event stream, so they can
be compared directly:

- **FastTrack** (Flanagan and Freund, PLDI 2009): the epoch-based algorithm,
  with O(1) checks in the common case.
- **DJIT+** (Pozniansky and Schuster, PPoPP 2003): the classic
  vector-clock detector.
- **Basic vector clocks**: a full O(n) check on every access, kept as a
  baseline.

A **differential mode** runs DJIT+ and FastTrack side by side on the same
execution and fails the run if they ever disagree. This makes FastTrack's
precision guarantee a property that is checked on every access.

```
java -javaagent:jrace.jar=detector=fasttrack,include=com.example.* -jar app.jar
```

```
Race 1 of 1: WRITE-WRITE race on field com.example.Counter.count   (seen 3014 times)
  current : write by thread "Thread-0"
      at com.example.Counter.increment(Counter.java:8)
      at com.example.Main.lambda$main$0(Main.java:17)
      at java.base/java.lang.Thread.run(Thread.java:1583)
  previous: write by thread "Thread-3"
      at com.example.Counter.increment(Counter.java:8)
```

---

## Contents

- [Highlights](#highlights)
- [What is a data race?](#what-is-a-data-race)
- [Requirements](#requirements)
- [Building](#building)
- [Quick start](#quick-start)
- [Usage](#usage)
- [Reading the report](#reading-the-report)
- [What JRace models](#what-jrace-models)
- [How it works](#how-it-works)
- [The detectors](#the-detectors)
- [Evaluation](#evaluation)
- [Testing](#testing)
- [Project layout](#project-layout)
- [Limitations](#limitations)
- [Further reading](#further-reading)

---

## Highlights

| | |
|---|---|
| **Zero-change attach** | One `-javaagent` flag. Works on any Java 17+ program. |
| **No false alarms on the suite** | 18 of 18 correctly synchronized programs produce no report. |
| **Catches every broken copy** | 18 of 18 programs with one synchronization removed are reported on the expected field. |
| **Detectors verified against each other** | 0 DJIT+/FastTrack disagreements on the suite and on 600,000 randomized event traces. |
| **Low memory** | FastTrack uses 39–68% less memory than DJIT+ on object-heavy workloads, and the gap grows with the thread count. |
| **Faster than vector clocks** | At 16 threads, FastTrack's slowdown is 7.6× against 15.0× for basic vector clocks on the Stress workload. |
| **Actionable reports** | Both accesses of every race are reported with thread, access type, class, field, source line and stack trace. |
| **Honest about its blind spots** | Synchronization JRace does not model is detected, and the report warns when a race may be a false alarm. |

---

## What is a data race?

A **data race** occurs when two threads access the same memory location, at
least one access is a write, and no synchronization orders the two accesses.
The Java Memory Model gives racy programs very weak guarantees: they can lose
updates, read stale or half-published values, and behave differently on
different hardware, JIT compilers and runs.

```java
class Counter {
    int count;                       // shared, unprotected
    void increment() { count++; }    // read + write, called from 4 threads
}
```

Races are hard to find by testing because they appear only in some thread
interleavings. JRace does not depend on the bad interleaving occurring. It
tracks the **happens-before** relation, the partial order created by locks,
`volatile`, `Thread.start` and `Thread.join`. Two accesses that are not
ordered by happens-before are reported even when the run happened to produce
the right answer.

---

## Requirements

| Component | Version |
|---|---|
| JDK | 17 or newer. The bytecode targets Java 17; tested on Temurin 21. |
| Maven | 3.8 or newer. Only needed for building; tested on 3.9.9. |
| JVM | 64-bit HotSpot or a compatible JVM |

The only runtime dependency, ASM 9.7.1, is shaded into the agent jar as
`jrace.shaded.asm`, so it cannot conflict with an ASM version your
application uses.

---

## Building

```
mvn clean package
```

The build compiles both modules, runs the full test suite (109 tests) and
writes two jars to `dist/`:

| Artifact | Contents |
|---|---|
| `dist/jrace.jar` | The agent (`Premain-Class: jrace.agent.JRaceAgent`) and the evaluation harness (`Main-Class: jrace.eval.Main`), with ASM shaded inside |
| `dist/jrace-programs.jar` | The correctness suite (`suite.ok`, `suite.bad`) and the benchmark workloads (`bench`) |

To build without running the tests, use `mvn clean package -DskipTests`.

<details>
<summary><b>Windows: using a JDK and Maven that are not on <code>PATH</code></b></summary>

If Java and Maven are installed in a local folder rather than system-wide,
point the current PowerShell session at them before building:

```powershell
$env:JAVA_HOME = "$HOME\.jdks\jdk-21.0.13.1+2"
$env:Path = "$env:JAVA_HOME\bin;$HOME\.tools\apache-maven-3.9.9\bin;$env:Path"
```

To make this permanent, add `JAVA_HOME` and both `bin` folders under
**Settings → System → About → Advanced system settings → Environment
Variables**.

</details>

---

## Quick start

Run one of the bundled broken programs. It increments a counter from four
threads without a lock:

```
java -javaagent:dist/jrace.jar=include=suite.* -cp dist/jrace-programs.jar suite.bad.SyncBlockCounter
```

JRace reports the read-write, write-read and write-write races on
`suite.bad.SyncBlockCounter.count`. Now run the correct version, which is the
same program with the `synchronized` block in place:

```
java -javaagent:dist/jrace.jar=include=suite.* -cp dist/jrace-programs.jar suite.ok.SyncBlockCounter
```

It prints **`No data races detected.`**

---

## Usage

```
java -javaagent:path/to/jrace.jar[=OPTIONS] <your usual java arguments>
```

`OPTIONS` is a comma-separated list of `key=value` pairs, for example
`detector=dual,include=com.acme.*,out=races.json`.

### Agent options

| Option | Default | Description |
|---|---|---|
| `detector` | `fasttrack` | `fasttrack`: FastTrack.<br>`vc`: DJIT+. `djit` and `djit+` are aliases.<br>`basicvc`: basic vector clocks.<br>`dual`: DJIT+ and FastTrack compared on every access.<br>`none`: instrument nothing; only collect time and memory. |
| `include` | *(all application classes)* | Classes to instrument. Separate several patterns with `;`. Keeping this to your own packages is strongly recommended for speed. |
| `exclude` | *(none)* | Classes to skip, even if they match `include` |
| `out` | `jrace-report.json` | Path of the JSON report, or `none` |
| `text` | `stderr` | Where the readable report goes: `stderr`, `stdout`, `none` or a file path |
| `stacks` | `site` | `site` stores the earlier access as a code location. `full` stores a full stack trace for every access; it is slow and meant for debugging. |
| `depth` | `32` | Maximum stack depth captured in reports |
| `dualFail` | `exit` | With `detector=dual`, a disagreement ends the JVM with exit status **3**. `warn` only reports it. |
| `verbose` | `false` | Log every instrumented class and every transformation failure |

### Class patterns

| Pattern | Matches |
|---|---|
| `com.example.*` | The package and all its subpackages |
| `com.example.Foo*` | Every class whose name starts with `com.example.Foo` |
| `com.example.Foo` | That class and its nested classes (`Foo$Bar`) |
| `*` | Everything |

JDK classes (`java.*`, `javax.*`, `jdk.*`, `sun.*`, `com.sun.*`) and
JRace's own classes are never instrumented, whatever the patterns say.

### Examples

```bash
# Default detector, only your own packages
java -javaagent:jrace.jar=include=com.acme.* -jar app.jar

# Run a test suite under JRace (Maven Surefire)
mvn test -DargLine="-javaagent:/path/to/jrace.jar=include=com.acme.*,out=target/jrace.json"

# Cross-check DJIT+ and FastTrack; exit status 3 on any disagreement
java -javaagent:jrace.jar=detector=dual,include=com.acme.* -jar app.jar

# Machine-readable output only
java -javaagent:jrace.jar=include=com.acme.*,text=none,out=races.json -jar app.jar

# Full stack traces for both accesses (slow, for debugging)
java -javaagent:jrace.jar=include=com.acme.*,stacks=full -jar app.jar
```

### Exit status

JRace does not change your program's exit status when it finds races. The
only exception is `detector=dual` with `dualFail=exit`: a disagreement
between the detectors ends the JVM with status **3**. To fail a CI job on
races, read `raceCount` from the JSON report.

---

## Reading the report

When the JVM exits, JRace writes a readable report (`text=`) and a JSON
report (`out=`).

### Text report

```
========================================================================
JRace report  (detector: fasttrack)
========================================================================
3 distinct data races (3201 occurrences)

Race 3 of 3: WRITE-WRITE race on field suite.bad.SyncBlockCounter.count   (seen 1390 times)
  current : write by thread "Thread-0"
      at suite.bad.SyncBlockCounter.increment(SyncBlockCounter.java:8)
      at suite.bad.SyncBlockCounter.lambda$main$0(SyncBlockCounter.java:17)
      at java.base/java.lang.Thread.run(Thread.java:1583)
  previous: write by thread "Thread-1"
      at suite.bad.SyncBlockCounter.increment(SyncBlockCounter.java:8)

stats: threads=5, reads=4001, writes=4000, syncEvents=8, shadowLocations=1, ...
========================================================================
```

- **Race kind** names the earlier access, then the current one:
  - `WRITE-WRITE`: two unordered writes.
  - `WRITE-READ`: a read that is not ordered after an earlier write.
  - `READ-WRITE`: a write that is not ordered after an earlier read.
- **current** is the access at which the race was detected. It always
  carries a full stack trace.
- **previous** is the earlier, unordered access it conflicts with. By
  default it is shown as a code site (class, method, file, line); with
  `stacks=full` it gets a full stack trace too.
- **Duplicates are merged.** Races with the same kind, field, current site
  and previous site are reported once, with a `seen N times` count.

### "May be a false alarm"

When the program used synchronization that JRace does not model, the report
says so and names the cause. Examples are executors, `CountDownLatch`,
atomics, `VarHandle` or threads started outside instrumented code. Races
reported in such a run can be false alarms, because the unmodelled
operation may in fact have ordered the accesses. JRace never guesses at the
missing edges; it records that they may exist.

### JSON report

```json
{
  "tool": "jrace",
  "detector": "fasttrack",
  "raceCount": 2,
  "raceOccurrences": 2,
  "races": [
    {
      "kind": "write-read",
      "field": "suite.bad.VolatilePublish.data",
      "count": 1,
      "current":  { "thread": "Thread-0", "access": "read",  "class": "suite.bad.VolatilePublish",
                    "method": "lambda$main$0", "file": "VolatilePublish.java", "line": 15, "stack": ["..."] },
      "previous": { "thread": "Thread-1", "access": "write", "class": "suite.bad.VolatilePublish",
                    "method": "lambda$main$1", "file": "VolatilePublish.java", "line": 18, "stack": ["..."] }
    }
  ],
  "mayHaveFalseAlarms": false,
  "unmodelledSync": [],
  "unforkedThreadCount": 0,
  "unforkedThreads": [],
  "disagreements": 0,
  "disagreementMessages": [],
  "internalErrors": 0,
  "stats": {
    "threads": 3, "reads": 396, "writes": 2, "syncEvents": 4,
    "shadowLocations": 2, "shadowBytesEstimate": 80, "readSharedLocations": 0, "locks": 0,
    "wallMillis": 116, "instrumentedClasses": 1, "failedClasses": 0,
    "peakLiveHeapBytes": 0, "peakHeapUsedBytes": 6291456
  }
}
```

| Field | Meaning |
|---|---|
| `raceCount` / `raceOccurrences` | Distinct races, and the total number of racy accesses |
| `mayHaveFalseAlarms` | `true` if `unmodelledSync` or `unforkedThreads` is non-empty |
| `unmodelledSync` | Unmodelled synchronization APIs the program called, with call counts |
| `unforkedThreads` | Threads that ran instrumented code without an instrumented `Thread.start()`, such as pool threads |
| `disagreements` | `dual` mode only: accesses where DJIT+ and FastTrack disagreed. Should always be 0. |
| `internalErrors` | Errors inside JRace. They are contained, so the application never sees them. |
| `failedClasses` | Classes that could not be instrumented. They are loaded unchanged. |

---

## What JRace models

### Synchronization (happens-before edges)

| Primitive | Edge created |
|---|---|
| `synchronized` blocks and methods, including exits by exception | Release of a monitor → the next acquire of the same monitor |
| `volatile` field write and read | Write → every later read of that field |
| `Thread.start()` | Everything the parent did before `start` → the child's first action |
| `Thread.join()`, including timed joins once the thread has ended | The child's last action → the parent after `join` returns |
| `ReentrantLock`: `lock`, `lockInterruptibly`, `tryLock`, `tryLock(timeout)`, `unlock` | `unlock` → the next successful acquire of the same lock |
| `Object.wait()` (all overloads) | Treated as release, then wait, then re-acquire of the monitor. `notify` needs nothing: the notifier's own monitor exit is the release. |

### Memory accesses

| Tracked | Not tracked |
|---|---|
| Instance field reads and writes (`GETFIELD`, `PUTFIELD`) | `final` fields: they cannot race after safe construction |
| Static field reads and writes (`GETSTATIC`, `PUTSTATIC`) | Code in `<clinit>`: class initialization is ordered by the JVM |
| `long` and `double` fields, including inherited fields | Constructor code before `super()`: the object cannot be shared yet |
| | Array elements (see [Limitations](#limitations)) |
| | Code inside JDK classes |

---

## How it works

```
                 ┌───────────────────────────────────────────────────────────┐
 class bytes ──► │ 1. Agent + Transformer   (jrace.agent)                    │
                 │    filters classes, hands them to the instrumenter        │
                 └──────────────┬────────────────────────────────────────────┘
                                ▼
                 ┌───────────────────────────────────────────────────────────┐
                 │ 2. Instrumenter   (jrace.instrument, ASM)                 │
                 │    inserts calls to jrace.runtime.Hooks around every      │
                 │    field access, monitor, volatile, start/join, lock      │
                 └──────────────┬────────────────────────────────────────────┘
                                ▼   at run time
                 ┌───────────────────────────────────────────────────────────┐
                 │ 3. Runtime   (jrace.runtime)                              │
                 │    ThreadState: per-thread vector clock C_t               │
                 │    SyncEngine: lock clocks L_m, volatile clocks V_v,      │
                 │                fork/join edges (shared by all detectors)  │
                 └──────────────┬────────────────────────────────────────────┘
                                ▼
                 ┌───────────────────────────────────────────────────────────┐
                 │ 4. Shadow memory   (WeakIdentityMap → FieldSlots)         │
                 │    per (object, field): access history, freed by GC       │
                 └──────────────┬────────────────────────────────────────────┘
                                ▼
                 ┌───────────────────────────────────────────────────────────┐
                 │ 5. Detector: FastTrack | DJIT+ | basic VC | Dual          │
                 │    checks each read/write against its shadow history      │
                 └──────────────┬────────────────────────────────────────────┘
                                ▼
                 ┌───────────────────────────────────────────────────────────┐
                 │ 6. Reporter   (jrace.report)                              │
                 │    de-duplicates, writes text + JSON at JVM exit          │
                 └───────────────────────────────────────────────────────────┘
```

### 1. Agent

`JRaceAgent.premain` parses the options, builds the selected detector and
registers a `ClassFileTransformer`. A shutdown hook writes the reports at
exit. `HeapMonitor` listens to GC notifications to record peak post-GC heap
occupancy, which the benchmarks use to measure memory.

### 2. Bytecode instrumentation

Classes are rewritten with ASM's `AdviceAdapter`:

- **Field accesses.** `GETFIELD`, `PUTFIELD`, `GETSTATIC` and `PUTSTATIC`
  get a call to `Hooks.read`/`Hooks.write` with the object and an integer
  field id. Stack values are shuffled with `DUP`, `DUP2_X1` and similar
  instructions, so 64-bit `long` and `double` values work unchanged.
- **Volatile fields.** These use separate hooks: release *before* a write
  and acquire *after* a read.
- **`synchronized` methods.** These get an acquire on entry and a release on
  every return. A catch-all exception handler adds a release on exceptional
  exits and rethrows.
- **`MONITORENTER` and `MONITOREXIT`** become acquire and release hooks.
- **Thread and lock APIs.** Calls to `Thread.start`, `Thread.join`,
  `Lock`/`ReentrantLock` methods and `Object.wait` are replaced by static
  helpers in `Hooks`. The helpers perform the real call and record the
  happens-before edge.
- **Unmodelled APIs.** Calls into unmodelled synchronization APIs
  (`java.util.concurrent`, atomics, `VarHandle`, `Unsafe`, synchronized
  collections and more) are counted, so the report can flag possible false
  alarms.

Stack map frames are recomputed by a `ClassWriter` subclass. Its
`getCommonSuperClass` reads class files as resources instead of loading
classes, so instrumentation never triggers class loading or initialization
in the middle of a transformation. A class that fails to instrument is
loaded unchanged and counted. JRace never breaks the application.

### 3. Runtime and the shared synchronization rules

Every thread has a vector clock `C_t`. Synchronization updates clocks in the
same way for every detector, so the detectors differ only in how they store
and check access history:

| Event | Rule |
|---|---|
| release of lock `m` | `L_m := C_t`; `C_t[t]++` |
| acquire of lock `m` | `C_t := C_t ⊔ L_m` |
| volatile write of `v` | `V_v := V_v ⊔ C_t`; `C_t[t]++` |
| volatile read of `v` | `C_t := C_t ⊔ V_v` |
| `u.start()` by `t` | `C_u := C_u ⊔ C_t`; `C_t[t]++` |
| `t.join(u)` | `C_t := C_t ⊔ C_u`; `C_u[u]++` |

Volatile clocks are copy-on-write snapshots, so a volatile read joins a
snapshot without taking a lock.

### 4. Shadow memory

Each tracked location (object and field) maps to a shadow record holding its
access history:

- **Instance fields** live in a custom `WeakIdentityMap`: 64 segments,
  identity hashing, lock-free reads and weak keys. When an object is
  garbage-collected, its shadow state is reclaimed too, by a daemon
  `jrace-cleaner` thread that drains the reference queue every 100 ms.
- **Per object**, a small copy-on-write `FieldSlots` array maps field ids to
  shadow records.
- **Static fields** live in a flat array indexed by field id.

### 5–6. Detection and reporting

On every read and write, the detector compares the shadow history with the
current thread's clock. A race is passed to the `Reporter`, which
de-duplicates by (kind, field, current site, previous site), captures the
current access's stack trace once per distinct race, and writes everything at
JVM exit.

---

## The detectors

All three detectors implement the same `AccessDetector` interface (`read` and
`write`). They share the clocks and synchronization rules above.

### Basic vector clocks (`basicvc`)

Each location keeps two full vector clocks, `R_x` (last read per thread) and
`W_x` (last write per thread). Every read checks `W_x ⊑ C_t`. Every write
checks `W_x ⊑ C_t` and `R_x ⊑ C_t`. These are O(n) comparisons on every
access, where n is the number of threads.

### DJIT+ (`vc`)

The same state as basic vector clocks, plus DJIT+'s *time-frame*
optimization. Within one time frame (between two releases by the same
thread), only the first read and the first write of a location need a full
check. A repeat access with `R_x[t] = C_t[t]` or `W_x[t] = C_t[t]` returns
in O(1). Memory is still two thread-sized vectors per location.

### FastTrack (`fasttrack`)

FastTrack's observation is that most accesses do not need a full vector
clock:

- **Writes** to a race-free location are totally ordered, so the last write
  is stored as a single **epoch** `c@t`: thread `t` at clock `c`. In JRace
  an epoch is packed into one `long`.
- **Reads** are usually ordered too, so the last read is also a single
  epoch. Only when two threads read *concurrently* does the read history
  **inflate** to a vector clock (the "read-shared" state). The next write
  that is ordered after all those reads **deflates** it back to an epoch.

| Case | Cost |
|---|---|
| Same-epoch read or write (the most common case) | O(1), no state change |
| Read or write ordered after an exclusive epoch | O(1) |
| Read in the read-shared state | O(1) update, without taking a lock |
| Write after shared reads | O(n), once, then deflate |

### Differential mode (`dual`)

`DualDetector` feeds every access to DJIT+ and FastTrack and compares their
answers. Following FastTrack's precision theorem, it checks the two
conditions below:

1. Up to and including the **first race on each location**, both detectors
   give the **same verdict** (race or no race) on every access.
2. At that first race, the race kinds FastTrack reports are a **subset** of
   DJIT+'s.

Condition 2 matters in exactly one case. A write that is ordered after all
earlier reads deflates FastTrack's read history, so FastTrack forgets those
reads. If a later write races, both detectors report write-write, and DJIT+
also reports read-write against the reads FastTrack has forgotten. After a
location's first race, FastTrack deliberately keeps less history, so later
reports on that location are not compared. A randomized differential test
found this subtlety, and a dedicated unit test now pins it down.

---

## Evaluation

The evaluation harness is built into `jrace.jar`. Each experiment is one
command:

```
java -jar dist/jrace.jar suite   [--detector dual] [--runs 3] [--out results/suite.csv]
java -jar dist/jrace.jar bench   [--workloads bench.Stress,...] [--threads 2,4,8,16] [--runs 5]
                                 [--warmup 1] [--modes none,basicvc,vc,fasttrack] [--jvm "-Xmx2g"] [--size N]
java -jar dist/jrace.jar detect  --spec eval/jacontebe/spec.txt [--runs 10] [--detector fasttrack]
```

Every program runs in a fresh child JVM. The harness finds `jrace.jar` and
`jrace-programs.jar` in the same directory; `--agent` and `--programs`
override those paths.

### 1. Correctness: no false alarms, every broken program caught

The suite in
[`jrace-programs/src/main/java/suite`](jrace-programs/src/main/java/suite)
holds **18 correctly synchronized programs** (`suite.ok`), at least one for
every primitive in scope. Each has a **broken copy** (`suite.bad`) that
differs only in the removed synchronization. The expected answers are in
[`manifest.txt`](jrace-programs/src/main/resources/suite/manifest.txt).

| Program | Synchronization exercised |
|---|---|
| `SyncBlockCounter`, `SyncMethodCounter`, `StaticSyncCounter` | `synchronized` blocks, instance and static methods |
| `ReentrantMonitor`, `NestedLocks` | Re-entrant and nested monitors |
| `ExceptionInSyncMethod` | Monitor release on exceptional exit |
| `VolatilePublish`, `VolatileLongPublish` | `volatile` publication, including 64-bit values |
| `StartPublish`, `JoinCollect`, `ThreadSubclass` | `Thread.start` / `Thread.join`, including `Thread` subclasses |
| `ReentrantLockCounter`, `TryLockCounter` | `ReentrantLock`: `lock`, `tryLock`, `unlock` |
| `WaitNotifyHandoff`, `HandOffChain` | `wait`/`notify`, and transitive hand-offs |
| `ReadSharedThenWrite` | FastTrack's read-shared state, then a write |
| `LongDoubleFields`, `InheritedField` | Wide fields; fields declared in a superclass |

```
java -jar dist/jrace.jar suite --runs 3
```

**Result** (detector `dual`, 3 runs per program, JDK 21):

```
Correctly synchronized programs with zero reports: 18/18
Broken programs reported on the expected field:    18/18
DJIT+/FastTrack disagreements:                      0
```

Per-program results: [`results/suite.csv`](results/suite.csv).

### 2. Overhead: basic vector clocks vs DJIT+ vs FastTrack

| Workload | Character |
|---|---|
| `Stress` | Thread-local updates, read-shared configuration and a shared lock |
| `Bank` | Lock-heavy transfers between accounts |
| `ReadMostly` | Snapshots published through `volatile` and read by every thread |
| `Pipeline` | `wait`/`notify` producer-consumer queue with many short-lived objects |

```
java -jar dist/jrace.jar bench --runs 5 --warmup 1
```

**Setup.** 12-hardware-thread Windows machine, JDK 21, `-Xmx2g`. Each figure
is the median of 5 runs after 1 discarded warm-up. **Time** is the wall time
of the whole child JVM, including about 0.2 s of JVM startup, so slowdowns
are conservative. **Memory** is the peak heap occupancy measured right after
a GC.

| Program | Threads | Baseline time | Basic VC | DJIT+ | FastTrack | Baseline mem | Basic VC mem | DJIT+ mem | FastTrack mem | FastTrack vs DJIT+ mem |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| Stress | 2 | 0.19 s | 3.66× | 3.31× | 2.93× | 1.1 MB | 5.0 MB | 5.0 MB | 3.0 MB | −39% |
| Stress | 4 | 0.21 s | 4.46× | 3.80× | 3.70× | 1.3 MB | 9.4 MB | 9.4 MB | 5.0 MB | −47% |
| Stress | 8 | 0.24 s | 6.37× | 5.03× | 4.74× | 1.7 MB | 19.8 MB | 19.8 MB | 9.0 MB | −55% |
| Stress | 16 | 0.26 s | 15.00× | 8.19× | **7.58×** | 2.6 MB | 49.0 MB | 48.5 MB | **20.1 MB** | **−58%** |
| Bank | 2 | 0.22 s | 3.51× | 3.34× | 3.28× | 0.9 MB | 1.8 MB | 1.8 MB | 1.5 MB | −19% |
| Bank | 4 | 0.25 s | 3.65× | 3.66× | 3.48× | 0.9 MB | 2.0 MB | 2.0 MB | 1.6 MB | −19% |
| Bank | 8 | 0.28 s | 4.03× | 4.01× | 3.77× | 0.9 MB | 2.2 MB | 2.1 MB | 1.6 MB | −24% |
| Bank | 16 | 0.31 s | 5.51× | 6.20× | 5.54× | 0.9 MB | 2.5 MB | 2.5 MB | 1.7 MB | −32% |
| ReadMostly | 2 | 0.21 s | 2.45× | 1.76× | 1.81× | 0.9 MB | 1.3 MB | 1.3 MB | 1.3 MB | −6% |
| ReadMostly | 4 | 0.22 s | 3.59× | 1.89× | 1.95× | 0.9 MB | 1.4 MB | 1.4 MB | 1.3 MB | −7% |
| ReadMostly | 8 | 0.25 s | 5.58× | 1.70× | 1.93× | 0.9 MB | 1.4 MB | 1.4 MB | 1.3 MB | −5% |
| ReadMostly | 16 | 0.27 s | 9.40× | 1.75× | 2.08× | 0.9 MB | 1.5 MB | 1.4 MB | 1.3 MB | −9% |
| Pipeline | 2 | 0.26 s | 2.16× | 2.18× | 2.02× | 0.9 MB | 29.3 MB | 29.3 MB | 13.3 MB | −55% |
| Pipeline | 4 | 0.24 s | 3.50× | 3.61× | 3.21× | 0.9 MB | 61.8 MB | 61.6 MB | 25.5 MB | −59% |
| Pipeline | 8 | 0.30 s | 4.78× | 4.58× | 4.01× | 0.9 MB | 141.5 MB | 141.9 MB | 60.5 MB | −57% |
| Pipeline | 16 | 0.45 s | 5.46× | 5.46× | **4.64×** | 0.9 MB | 319.5 MB | 333.5 MB | **106.5 MB** | **−68%** |

**What the numbers show**

- **Memory is FastTrack's clear win.** Its shadow memory is 39–68% smaller
  than DJIT+'s on workloads with many tracked objects, and the gap widens as
  threads are added. DJIT+ stores two thread-sized vectors per location;
  FastTrack usually stores two epochs.
- **FastTrack is about 2–4.5× faster than basic vector clocks at 16
  threads.** The slowdown drops from 15.0× to 7.6× on Stress and from 9.4× to
  2.1× on ReadMostly.
- **Against DJIT+, the time gain is modest**: 8.2× → 7.6× on Stress and
  5.5× → 4.6× on Pipeline. On ReadMostly, DJIT+ is slightly faster. DJIT+'s
  time-frame check already makes repeat accesses O(1). Profiling shows that
  the remaining cost per access is dominated by the shadow-memory lookup,
  which both detectors pay. The FastTrack paper's tool stored shadow state
  inline in objects, which made the O(n) vs O(1) difference more visible in
  time.
- **Pipeline's large memory figures** come from many short-lived objects.
  Java has no ephemerons, so a dead object's shadow state is reclaimed one GC
  after the object itself. This affects all detectors in the same way.

Raw data: [`results/bench.csv`](results/bench.csv),
[`results/bench.md`](results/bench.md).

### 3. Real-world bugs (JaConTeBe)

The `detect` harness runs real-bug reproducers from the JaConTeBe benchmark
(Lin et al., ASE 2015) several times each. It counts a bug as detected when
JRace reports a race on the field named in the bug report.

```
java -jar dist/jrace.jar detect --spec eval/jacontebe/spec.txt --runs 10 --out results/jacontebe.csv
```

> **Status:** the harness is complete and tested on an example spec (2 of 2
> detected). JaConTeBe results have not been collected yet. Collecting them
> requires downloading the benchmark, building its reproducers and
> classifying each bug from its bug report.
> [`eval/jacontebe/README.md`](eval/jacontebe/README.md) has the
> step-by-step procedure and the spec format.

Try the harness on the bundled example:

```
java -jar dist/jrace.jar detect --spec eval/jacontebe/spec.example.txt --runs 10
```

---

## Testing

```
mvn test
```

**109 tests** in five groups:

| Group | Tests | What it checks |
|---|---:|---|
| `ClockTest` | 12 | Vector-clock and epoch operations: join, ordering, packing, growth |
| `DetectorTraceTest` | 68 | Hand-built event traces with known answers, run against every detector, including FastTrack's inflate and deflate edge cases |
| `DifferentialTest` | 3 | Randomized traces fed to DJIT+ and FastTrack, which must agree under the precision criterion |
| `InstrumentationTest` | 19 | One test per instrumented bytecode or API: checks the exact event sequence, and verifies every rewritten class with ASM's `CheckClassAdapter` |
| `EndToEndTest`, `OptionsAndReportTest` | 7 | In-process end-to-end runs, option parsing, and report de-duplication and JSON round-trips |

The randomized test defaults to 3,000 traces. For a longer soak run, pass
the trace count and seed as system properties:

```
mvn test -Dtest=DifferentialTest -Djrace.traces=200000 -Djrace.seed=42
```

A 600,000-trace soak run has shown no disagreements.

---

## Project layout

```
jrace/
├── pom.xml                         parent POM (Java 17, ASM 9.7.1, JUnit 5)
├── jrace-agent/                    the agent and the evaluation harness
│   └── src/main/java/jrace/
│       ├── agent/                  premain, options, class filter, transformer, session, heap monitor
│       ├── instrument/             ASM class and method rewriting, sync API table, frame computation
│       ├── runtime/                Hooks, Engine, thread state, vector clocks, epochs, shadow memory
│       ├── detector/               FastTrack, DJIT+ / basic VC, DualDetector
│       ├── report/                 de-duplication, text and JSON writers
│       └── eval/                   suite, bench and detect harness commands
│   └── src/test/java/              unit, trace, differential, instrumentation and end-to-end tests
├── jrace-programs/                 evaluation programs
│   └── src/main/java/
│       ├── suite/ok/               18 correctly synchronized programs
│       ├── suite/bad/              18 broken copies (one synchronization removed)
│       └── bench/                  Stress, Bank, ReadMostly, Pipeline
├── eval/jacontebe/                 real-bug evaluation: procedure, spec format, classification template
├── results/                        harness output (CSV and Markdown)
├── docs/DESIGN-NOTES.md            design decisions, departures from the design doc, known limits
└── dist/                           built jars (generated by mvn package)
```

---

## Limitations

JRace is a **dynamic** detector. It is precise for the executions it
observes. It makes no claims about executions it does not observe.

- **Only observed executions are analysed.** A race on a code path that never
  runs is not reported, and nothing is predicted.
- **Arrays are not tracked.** Races on array elements are missed.
- **Higher-level `java.util.concurrent` synchronization is not modelled.**
  This includes executors, `CountDownLatch`, `Semaphore`, atomics,
  `Condition.await`, `ReadWriteLock`, `VarHandle` and concurrent
  collections. Programs that use them are detected and their reports are
  flagged as possible false alarms, but those false alarms can still occur.
- **JDK classes are never instrumented.** A race whose accesses are both
  inside the JDK, such as inside an unsafely shared `HashMap`, is invisible
  unless application code touches the racing field.
- **Launch-time attach only.** Attaching to a running JVM (`agentmain`) is
  not supported.
- **64-bit JVMs.** Epochs are read without locks as volatile `long` values.
- **Overhead.** Expect a 2–8× slowdown when only your own packages are
  instrumented. Broad `include` patterns increase it.

---

## Further reading

- [`docs/DESIGN-NOTES.md`](docs/DESIGN-NOTES.md): how the code maps to the
  design, every design decision with its reason, and known limits.
- [`eval/jacontebe/README.md`](eval/jacontebe/README.md): procedure for the
  real-bug evaluation.
- C. Flanagan and S. N. Freund. *FastTrack: Efficient and Precise Dynamic
  Race Detection.* PLDI 2009.
- E. Pozniansky and A. Schuster. *Efficient On-the-Fly Data Race Detection in
  Multithreaded C++ Programs.* PPoPP 2003 (DJIT+).
- L. Lamport. *Time, Clocks, and the Ordering of Events in a Distributed
  System.* CACM 1978.
- Z. Lin, D. Marinov, H. Zhong, Y. Chen and J. Zhao. *JaConTeBe: A Benchmark
  Suite of Real-World Java Concurrency Bugs.* ASE 2015.
- J. Manson, W. Pugh and S. V. Adve. *The Java Memory Model.* POPL 2005.
