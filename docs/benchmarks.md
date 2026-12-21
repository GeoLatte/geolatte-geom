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

`benchmark-compare.sh` times two commits and tells you what got slower:

```
scripts/benchmark-compare.sh main                                  # main vs the current code
scripts/benchmark-compare.sh v2.0 main -- Overlay -p n=10000       # two commits, one benchmark, one size
scripts/benchmark-compare.sh --quick HEAD~1                        # does it all run? (times mean nothing)
```

It builds the geolatte-geom jar of each commit in a temporary worktree, and runs the benchmarks of the current code
against both jars. So both versions are measured in exactly the same way, but each must have the methods that the
benchmarks call. Arguments after `--` go to JMH.

Base and head take turns (`--rounds`, default 2), so a computer that slowly warms up or gets busy hurts both alike.
Only the GeoLatte benchmarks run, unless you add `--with-jts`. The JTS times should stay the same, so they are a check
on the computer itself.

The table shows each benchmark's change, using the median. Each fork (each start of Java) counts as one
measurement. Forks differ more than the iterations within one fork, because the JIT sometimes compiles worse in one
of them. **SLOWER** means two things:

- the change is over 5% (`--threshold`), and
- a statistical test (one-sided Mann–Whitney, p < 0.01) is sure that the new forks are slower. With 5 forks of
  each version, every new fork must be slower than every old one; with more, a few may overlap.

**noise?** means the change is big but the forks overlap too much to be sure. **few forks** means there were fewer
than 5 forks of a version, which is too few to tell. In both cases, run again with more forks (`-- -f 5`). The
default gives 6 forks each: 3 per run, 2 rounds.

The exit status is 1 when something got slower or failed, so the script can serve as a check. The table is saved in
`benchmarks/target/compare/<time>-<base>-vs-<head>/report.md`, next to the raw JMH results and logs. The jars it
built are kept in `benchmarks/target/compare/jars` and reused.

Run it with nothing else running on the computer. To time a jar you already have, use `--geom-jar`:

```
scripts/benchmark.sh --geom-jar old/geolatte-geom-2.0.jar Overlay -p n=10000
```

`scripts/benchmark-compare.py` makes the table from any JMH result files: `--base a.json --head b.json`.

## What is measured

| Benchmark | Compared with JTS |
|---|---|
| `OrientationBenchmark` | on which side of a line a point lies |
| `OverlayBenchmark` | intersection and union, and intersection on a millimetre grid |
| `RelateBenchmark` | the DE-9IM matrix, and `intersects` |
| `BufferBenchmark` | buffers of polygons and of points |
| `DelaunayBenchmark` | Delaunay triangulation |
| `WkbBenchmark` | reading and writing WKB |
| `GeographicBenchmark` | nothing (JTS has no operations on longitude and latitude): relate, `intersects`, intersection, union and buffer |
| `GeographicOrientationBenchmark` | nothing: on which side of an edge on the ellipsoid a position lies |

Overlay and relate use three pairs of shapes: two smooth polygons (`SMOOTH`), two noisy ones that cross more often
(`NOISY`), and many small squares under a star (`SQUARES`). A change can make big rings faster and small rings slower,
so look at all three.

The geographic benchmarks use two pairs: two noisy polygons whose coordinates have no special values (`NOISY`), and
two tiles of one degree that share an edge on a meridian and lie on the equator (`TILES`). Vertices of data on a grid
of degrees lie exactly on the edges of other shapes, which the exact predicates handle in another way than the
general case. The orientation benchmark has the same distinction (`RANDOM`, `NEAR`, `MERIDIAN`, `EQUATOR`). These
benchmarks have no other library to compare with: use them with `benchmark-compare.sh`.

## Comparing with GEOS and CGAL

GEOS and CGAL are C++ libraries. `benchmark-native.sh` times them in Docker, on exactly the same shapes:

```
scripts/benchmark-native.sh --quick                                # does it all run? (about a minute)
scripts/benchmark-native.sh --benchmark_filter='/n:(1000|10000)/'   # two sizes
scripts/benchmark-table.py benchmarks/target/results/<java>.json benchmarks/target/results/<time>-native.json
```

It works in three steps:

1. **Export the shapes.** `ExportShapes` writes the shapes of the Java benchmarks as WKB files, with the answers JTS
   gives, to `benchmarks/target/shapes`.
2. **Time GEOS and CGAL.** The Docker image (`benchmarks/native`) holds the GEOS and CGAL versions of Debian trixie,
   and a harness that uses [Google Benchmark](https://github.com/google/benchmark). The harness first checks every
   answer, as the Java benchmarks do, and stops if one is wrong. Then it times 5 repetitions of each case, in random
   order.
3. **Make the table.** `benchmark-table.py` puts GeoLatte, JTS, GEOS and CGAL side by side, with how many times slower
   GeoLatte is than the fastest of the others.

What each library does:

| Benchmark | GEOS | CGAL |
|---|---|---|
| Orientation | `GEOSOrientationIndex_r` | `CGAL::orientation`, exact predicates |
| Overlay | intersection, union, on the grid | intersection and union, exact (`Polygon_set_2`, exact constructions); no grid |
| Relate | matrix and `intersects` | `do_intersect` only; CGAL has no DE-9IM matrix |
| Buffer | `GEOSBuffer_r`, 8 segments per quadrant like JTS | none: CGAL's offsets are curves, not comparable |
| Delaunay | `GEOSDelaunayTriangulation_r` | `Delaunay_triangulation_2`, exact predicates |
| WKB | read and write | none: CGAL has no WKB |

Things to keep in mind when reading the table:

- **Input preparation is not timed.** CGAL's overlay starts from polygon sets built beforehand, just as GEOS starts
  from geometries already read. The time includes copying the set and producing the result polygons.
- **Function calls:** GEOS goes through its C API. For orientation, that is one function call per orientation, which
  the JVM can avoid for Java code. So GEOS looks slower there than its C++ code is.
- **Compiler flags:** the harness is built with `-O2` and without `-march`, like Debian's packages. The JVM compiles
  for the processor it runs on, which may give Java a small advantage.
- **Debug warning:** Google Benchmark warns that Debian built it in debug mode. That only affects its timing loop,
  which is negligible next to operations of microseconds.

## Rules for new benchmarks

- **Check the answer first.** Compare with JTS in `@Setup`, using `Checks`. A fast wrong answer is worthless.
- **Check that it measures what it should.** `OrientationBenchmark` counts how many of its hard cases really need the
  slow path, and fails if any does not.
- **Give JTS its own geometries.** Make them with `JtsShapes.of`, not `JTS.to`. `JTS.to` gives JTS geometries that
  store their coordinates in a GeoLatte class, which is not how JTS users have them.
- **Add it for GEOS and CGAL too**, if they can do it: a line in `ExportShapes`, and a function in
  `benchmarks/native/native-bench.cpp` named like the Java benchmark, so the table can match them.
- **Never change a shape.** Add a new one. `ShapesTest` fails if a coordinate changes.
- **Warm up.** Java starts slow and gets faster as it runs. Without enough warm-up the first library timed looks bad.
