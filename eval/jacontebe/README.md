# Evaluation set 1: real bugs from JaConTeBe

JaConTeBe (Lin et al., ASE 2015) collects 47 confirmed concurrency bugs from 8
open-source Java projects, each with a test case that reproduces it. Not all
of them are data races, so only the data-race subset is in scope for JRace.

This directory holds the harness input. **No JaConTeBe results are checked in
yet**: the headline claim "[N] of [M] in-scope races detected" is filled from
the output of the steps below.

## Steps

1. **Get the benchmark.** Download JaConTeBe and build each bug's reproducer.
   Many reproducers target old JDKs and old library versions. Record which ones
   run on the chosen JDK (design doc risk table: "evaluate on the runnable
   subset").

2. **Classify every bug** from its bug report into `race`, `deadlock`,
   `atomicity` or `other`. Fill in [classification.csv](classification.csv)
   with one row per bug, including the bug-report link and the racing field for
   `race` bugs. M is the number of `race` rows whose reproducer runs.

3. **Write `spec.txt`**, one line per bug (format in
   [spec.example.txt](spec.example.txt)). Use the reproducer's classpath and
   main class, and an `include` pattern for the project's packages, e.g.
   `org.apache.commons.pool.*`.

4. **Run** each reproducer 10 times, because a race shows up only in some
   interleavings:

   ```
   java -jar dist/jrace.jar detect --spec eval/jacontebe/spec.txt --runs 10 --out results/jacontebe.csv
   ```

   A bug counts as detected when JRace reports a race on the field named in
   the bug report. The CSV records how many of the 10 runs caught it (the
   detection rate), and whether the run used synchronization JRace does not
   model (`may_have_false_alarms`).

5. **Optional differential check** on the real programs:
   `--detector dual` makes any DJIT+/FastTrack disagreement show up as a
   failure in the run's report.

## Things to expect

- Reproducers that use `java.util.concurrent` beyond `ReentrantLock`
  (executors, latches, atomics) can produce false alarms; the report flags
  them as "may be a false alarm" and the CSV column records it.
- JRace never instruments JDK classes, so a race whose two accesses are both
  inside the JDK (e.g. inside a `HashMap` used unsafely) is reported only if the
  application's own code touches the racing field.

## Try the harness first

The example spec runs two broken programs from this repository and lists one
out-of-scope bug:

```
java -jar dist/jrace.jar detect --spec eval/jacontebe/spec.example.txt --runs 10
```
