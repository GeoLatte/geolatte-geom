# Benchmarks

The `benchmarks` folder measures how fast the library is, and compares it with JTS. It uses
[JMH](https://github.com/openjdk/jmh), the standard Java tool for this.

It is only built on request (Maven profile `benchmark`), so normal builds and releases do not include it. It is never
published.

## Running

```
scripts/benchmark.sh --quick                  # does everything still run? (about half a minute; ignore the times)
scripts/benchmark.sh Overlay -p n=1000        # one benchmark, one size
scripts/benchmark.sh                          # everything (more than an hour)
```

Options after the benchmark name go to JMH. Useful ones:

| Option | Meaning |
|---|---|
| `-p n=1000` | only this size; `-p shape=NOISY` works the same way |
| `-prof gc` | also show how much memory each call uses |
| `-prof async:libPath=<file>;output=flamegraph` | show where the time goes (needs async-profiler) |
| `-f 5` | start Java 5 times, for results that vary a lot |

The results are also saved in `benchmarks/target/results`. `mvn clean` deletes them.

## Comparing two versions

Time the jar of another version with `--geom-jar`:

```
scripts/benchmark.sh --geom-jar old/geolatte-geom-2.0.jar Overlay -p n=10000
scripts/benchmark.sh Overlay -p n=10000
```

Run both on the same computer, right after each other, with nothing else running. The old jar must have the methods
that the benchmark calls.

## What is measured

| Benchmark | Compared with JTS |
|---|---|
| `OrientationBenchmark` | on which side of a line a point lies |
| `OverlayBenchmark` | intersection and union, and intersection on a millimetre grid |
| `RelateBenchmark` | the DE-9IM matrix, and `intersects` |
| `BufferBenchmark` | buffers of polygons and of points |
| `DelaunayBenchmark` | Delaunay triangulation |
| `WkbBenchmark` | reading and writing WKB |

Overlay and relate use three pairs of shapes: two smooth polygons (`SMOOTH`), two noisy ones that cross more often
(`NOISY`), and many small squares under a star (`SQUARES`). A change can make big rings faster and small rings slower,
so look at all three.

## Rules for new benchmarks

- **Check the answer first.** Compare with JTS in `@Setup`, using `Checks`. A fast wrong answer is worthless.
- **Check that it measures what it should.** `OrientationBenchmark` counts how many of its hard cases really need the
  slow path, and fails if any does not.
- **Never change a shape.** Add a new one. `ShapesTest` fails if a coordinate changes.
- **Warm up.** Java starts slow and gets faster as it runs. Without enough warm-up the first library timed looks bad.
