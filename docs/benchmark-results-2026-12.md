# Benchmark results, December 2026

The first full run of the benchmarks (see [benchmarks.md](benchmarks.md)): GeoLatte against JTS, GEOS and CGAL, at
1,000 and 10,000 vertices. It is meant as the starting point for finding where GeoLatte loses time. It also covers
what came out of building the benchmarks: a slowdown in overlay, and the stale timings in
[exact-cga.md](exact-cga.md).

The raw results are not kept: the commands under [Setup](#setup) regenerate them.

> **Update, 21 December 2026:** the overlay slowdown of commit `1d58571` is fixed by the commit "Sort whole chains
> along the Hilbert curve in snap rounding". Overlay is now 18–30% faster than in the tables below, and buffers 1–21%
> faster. See [the fix](#the-fix). The tables are kept as measured.

## In short

- **GeoLatte is fastest at writing WKB** (11–20×), at easy orientation tests, and at Delaunay triangulation
  (2–3× faster than JTS and GEOS; CGAL is 1.7–2.7× faster still).
- **Overlay is the biggest gap.** On smooth and noisy shapes GeoLatte is 11–22× slower than JTS and GEOS at 1,000
  vertices, and 3–4× at 10,000. **CGAL, which is exact like GeoLatte, is 2–5× slower than GeoLatte.** So exactness
  alone does not explain the gap.
- **The best clue for overlay:** GeoLatte takes as long without a grid as with one. JTS and GEOS are 15× faster without
  a grid than with one. On a grid, GeoLatte is close to them (1.2–1.6×).
- **`intersects` costs GeoLatte almost as much as the full DE-9IM matrix** (60%). JTS and GEOS answer `intersects`
  7–13× faster than their matrix. GeoLatte is 12–15× slower than JTS here, at both sizes.
- **Buffer** is 10–12× slower than JTS at 1,000 vertices. At 10,000 vertices it is 2–5× slower, or even faster than
  JTS on the noisy shape.
- **Hard orientation tests** (near-collinear points) take 66 ns, against 12 ns in JTS.
- **A known slowdown inflated every overlay number by about 40%.** It came from commit `1d58571`, and is now fixed
  (see the update above).

## Setup

| | |
|---|---|
| Computer | AMD Ryzen Threadripper 9970X (32 cores, 64 threads), 62 GB, Linux |
| Java | OpenJDK 25.0.5, `-Xmx4g` |
| JTS | 1.20.0 (`OverlayNGRobust`, `RelateNG`, `BufferOp`, `DelaunayTriangulationBuilder`) |
| GEOS, CGAL | GEOS 3.13.1 (C API), CGAL 6.0.1, from Debian trixie in Docker; g++ 14.2, `-O2 -DNDEBUG -DCGAL_NDEBUG` |
| GeoLatte code | the library as on branch `performance-benchmark`, which equals `467a08f` (benchmark code `448fc48`) |
| Java settings | 2 forks per case, 5 warm-up and 5 measured iterations of 1 s each; the median is reported |
| C++ settings | 1 s warm-up, 5 repetitions of at least 1 s, in random order; the median is reported |
| Date | 21 December 2026 |

Reproduce it with:

```
scripts/benchmark.sh -f 2 -p n=1000,10000
scripts/benchmark-native.sh '--benchmark_filter=/n:(1000|10000)/|Orientation'
scripts/benchmark-table.py <java result> <native result>
```

The shapes are described in [benchmarks.md](benchmarks.md#what-is-measured). In short:

- `SMOOTH` and `NOISY` are two wavy polygons that overlap; the noisy ones cross more often.
- `SQUARES` is many small squares under a star.
- For buffers, `SMOOTH_OUTWARD`, `SMOOTH_INWARD` and `NOISY_OUTWARD` are one polygon buffered outward or inward, and
  `POINTS` is a set of points buffered at 5 m.

Every library's answer was checked before timing: the same area, matrix, triangle count or orientation as JTS.

## How far the numbers can be trusted

- **Noise:** I compared the current code with itself, 6 forks each, with `benchmark-compare.sh`. All overlay cases
  agreed within 0.4%. Within this run, the spread between forks is under 2% for almost every case. The exceptions are
  the 10,000-point buffers of `NOISY_OUTWARD` (JTS ±3%) and `POINTS` (GeoLatte 533–681 ms).
- **Detecting a slowdown:** on the same overlay cases, the compare script marked the known slowdown as SLOWER in 6 of
  6 cases (+36% to +40%), and found no difference when comparing the code with itself.
- **Fair input:** JTS runs on geometries that JTS read itself from WKB. Earlier runs used `JTS.to`, which stores the
  coordinates in a GeoLatte class. That made JTS up to 6× slower (`intersects`), and up to 30% slower in overlay. All
  numbers here are after the fix.
- **Limits:**
  - One computer and one run.
  - GEOS goes through its C API, so for orientation the cost of a function call is included.
  - The C++ code is compiled without `-march=native`, while the JVM compiles for this processor.
  - CGAL's overlay starts from polygon sets that were built beforehand; copying a set and extracting the result
    polygons is timed.
  - 100,000 vertices were not run.

## All results

"GeoLatte ÷ best other" is GeoLatte's time divided by the fastest of the others; above 1 means GeoLatte is slower.

| Benchmark | Parameters | GeoLatte | JTS | GEOS | CGAL | GeoLatte ÷ best other |
|---|---|---|---|---|---|---|
| Buffer | input=NOISY_OUTWARD n=1000 | 4.2 ms | 416 µs | 566 µs | – | 10× |
| Buffer | input=NOISY_OUTWARD n=10000 | 62.8 ms | 163 ms | 778 ms | – | 0.39× |
| Buffer | input=POINTS n=1000 | 20.6 ms | 4.85 ms | 31.3 ms | – | 4.2× |
| Buffer | input=POINTS n=10000 | 657 ms | 340 ms | 2.58 s | – | 1.9× |
| Buffer | input=SMOOTH_INWARD n=1000 | 1.31 ms | 126 µs | 224 µs | – | 10× |
| Buffer | input=SMOOTH_INWARD n=10000 | 4 ms | 770 µs | 1.56 ms | – | 5.2× |
| Buffer | input=SMOOTH_OUTWARD n=1000 | 5.75 ms | 494 µs | 586 µs | – | 12× |
| Buffer | input=SMOOTH_OUTWARD n=10000 | 5.05 ms | 2.23 ms | 4.56 ms | – | 2.3× |
| Delaunay | input=GRID n=1000 | 373 µs | 950 µs | 1.27 ms | 222 µs | 1.7× |
| Delaunay | input=GRID n=10000 | 5.77 ms | 18.3 ms | 28 ms | 3.46 ms | 1.7× |
| Delaunay | input=RANDOM n=1000 | 364 µs | 818 µs | 1.07 ms | 136 µs | 2.7× |
| Delaunay | input=RANDOM n=10000 | 4.67 ms | 12.3 ms | 12.8 ms | 2.82 ms | 1.7× |
| Orientation | kind=EASY | 0.988 ns | 1.08 ns | 3.96 ns | 2.48 ns | 0.91× |
| Orientation | kind=HARD | 65.5 ns | 12.1 ns | 70 ns | 57 ns | 5.4× |
| Overlay.intersection | n=1000 shape=NOISY | 1.02 ms | 106 µs | 91.7 µs | 3.13 ms | 11× |
| Overlay.intersection | n=1000 shape=SMOOTH | 775 µs | 39.4 µs | 41.4 µs | 2.9 ms | 20× |
| Overlay.intersection | n=1000 shape=SQUARES | 1.46 ms | 692 µs | 802 µs | 4.15 ms | 2.1× |
| Overlay.intersection | n=10000 shape=NOISY | 13 ms | 6.13 ms | 4.28 ms | 55.2 ms | 3× |
| Overlay.intersection | n=10000 shape=SMOOTH | 10.5 ms | 3.82 ms | 2.59 ms | 49.1 ms | 4.1× |
| Overlay.intersection | n=10000 shape=SQUARES | 13.2 ms | 6.2 ms | 6.76 ms | 45.4 ms | 2.1× |
| Overlay.intersectionOnGrid | n=1000 shape=NOISY | 1.03 ms | 1.06 ms | 839 µs | – | 1.2× |
| Overlay.intersectionOnGrid | n=1000 shape=SMOOTH | 792 µs | 606 µs | 539 µs | – | 1.5× |
| Overlay.intersectionOnGrid | n=1000 shape=SQUARES | 1.47 ms | 1.27 ms | 3.4 ms | – | 1.2× |
| Overlay.intersectionOnGrid | n=10000 shape=NOISY | 13.1 ms | 14.1 ms | 9.85 ms | – | 1.3× |
| Overlay.intersectionOnGrid | n=10000 shape=SMOOTH | 10.8 ms | 9.07 ms | 6.69 ms | – | 1.6× |
| Overlay.intersectionOnGrid | n=10000 shape=SQUARES | 13.3 ms | 8.92 ms | 36.9 ms | – | 1.5× |
| Overlay.union | n=1000 shape=NOISY | 1.03 ms | 102 µs | 88 µs | 3.03 ms | 12× |
| Overlay.union | n=1000 shape=SMOOTH | 788 µs | 37.1 µs | 35.7 µs | 2.85 ms | 22× |
| Overlay.union | n=1000 shape=SQUARES | 1.47 ms | 679 µs | 793 µs | 4.04 ms | 2.2× |
| Overlay.union | n=10000 shape=NOISY | 12.9 ms | 5.96 ms | 4.22 ms | 56 ms | 3.1× |
| Overlay.union | n=10000 shape=SMOOTH | 10.8 ms | 3.82 ms | 2.53 ms | 51 ms | 4.3× |
| Overlay.union | n=10000 shape=SQUARES | 13.3 ms | 6.1 ms | 6.71 ms | 46.8 ms | 2.2× |
| Relate.intersects | n=1000 shape=NOISY | 10.8 µs | 754 ns | 1.73 µs | 1.78 ms | 14× |
| Relate.intersects | n=1000 shape=SMOOTH | 10.8 µs | 807 ns | 1.73 µs | 1.66 ms | 13× |
| Relate.intersects | n=1000 shape=SQUARES | 40.1 µs | 9.54 µs | 17 µs | 2.25 ms | 4.2× |
| Relate.intersects | n=10000 shape=NOISY | 114 µs | 8.08 µs | 14.8 µs | 34 ms | 14× |
| Relate.intersects | n=10000 shape=SMOOTH | 114 µs | 7.88 µs | 14.8 µs | 31.4 ms | 15× |
| Relate.intersects | n=10000 shape=SQUARES | 337 µs | 29 µs | 54.5 µs | 15 ms | 12× |
| Relate.matrix | n=1000 shape=NOISY | 25.7 µs | 18.5 µs | 36.1 µs | – | 1.4× |
| Relate.matrix | n=1000 shape=SMOOTH | 18 µs | 10.1 µs | 13.5 µs | – | 1.8× |
| Relate.matrix | n=1000 shape=SQUARES | 307 µs | 191 µs | 449 µs | – | 1.6× |
| Relate.matrix | n=10000 shape=NOISY | 261 µs | 701 µs | 462 µs | – | 0.57× |
| Relate.matrix | n=10000 shape=SMOOTH | 237 µs | 270 µs | 211 µs | – | 1.1× |
| Relate.matrix | n=10000 shape=SQUARES | 5.7 ms | 1.75 ms | 3.65 ms | – | 3.3× |
| Wkb.read | n=1000 | 24.9 µs | 19.1 µs | 8.54 µs | – | 2.9× |
| Wkb.read | n=10000 | 233 µs | 190 µs | – | – | 1.2× |
| Wkb.write | n=1000 | 1.17 µs | 22.3 µs | 13.7 µs | – | 0.085× |
| Wkb.write | n=10000 | 12 µs | 235 µs | – | – | 0.051× |

CGAL has no buffer, WKB or DE-9IM matrix that can be compared, and no overlay on a grid. GEOS did not run WKB at
10,000 vertices, because that size is not among the exported shapes.

## Findings from building the benchmarks

### The overlay slowdown of commit 1d58571

The timings in [exact-cga.md](exact-cga.md) are far from what the benchmarks measure. There are three reasons:

1. **The code got slower.** Commit `1d58571` (the buffer work, 15 November 2026) added Hilbert sorts in
   `SnapRounder.snapAll` and in `SegmentContacts`, used when there is more than one chain. They make overlay of large
   polygons 36–45% slower. With both sorts turned off, the old speed returns at 1,000 and 10,000 vertices, but the
   buffer of 10,000 points goes from 0.5 s to 5.8 s. So the sorts help buffer and hurt overlay.
2. **Different shapes.** The benchmark shapes cross each other more often than those in exact-cga.md.
3. **No warm-up.** The 1,000-vertex row of exact-cga.md was measured without warming up the JVM. JTS took about 1 ms
   there; warmed up, it takes 0.04–0.05 ms.

Measured with the compare script (6 forks per side, 1,000 vertices):

| Case | Before 1d58571 (05b1abf) | Now | Change |
|---|---|---|---|
| Intersection, SMOOTH | 556 µs | 776 µs | +39.5% |
| Intersection, SQUARES | 1,069 µs | 1,462 µs | +36.7% |
| Intersection on grid, SMOOTH | 566 µs | 794 µs | +40.3% |
| Intersection on grid, SQUARES | 1,089 µs | 1,485 µs | +36.3% |
| Union, SMOOTH | 565 µs | 791 µs | +40.0% |
| Union, SQUARES | 1,077 µs | 1,473 µs | +36.8% |

#### Why the sorts made overlay slower

Profiling (async-profiler) and counting gave two causes, for the SMOOTH shapes:

1. **The sort itself.** Each overlay sorted all hot pixels (2,002 at 1,000 vertices, 20,002 at 10,000) and twice all
   monotone chains. Most of that time goes into the Hilbert key: `HilbertCurve.indexOf` walks 16 levels with branches
   that depend on the coordinate bits, which costs 44–55 ns per point on fresh data. This was about 60% of the
   slowdown.
2. **Worse search trees.** `EnvelopeTree` groups elements that are next to each other in the given order. Along a
   long ring that order is already local; a Hilbert order mixes the parts of both rings, which run close together. At
   10,000 vertices the trees needed 52% more box tests to find segment contacts, and 33% more to find hot pixels.
   For many small rings (SQUARES) it was the other way round: 39% fewer.

#### The fix

The commit "Sort whole chains along the Hilbert curve in snap rounding" sorts whole chains instead of their parts: `SegmentContacts.chainOrder` orders the chains by the
Hilbert key of the centres of their bounding boxes, and keeps the order along each chain. The snap rounder takes the
hot pixels chain by chain in that order, by the chain that created each one, with a counting sort instead of a Hilbert
sort. For two polygons only two items are sorted, and the order is that of before `1d58571`.

Measured with the compare script (6 forks per side), against the commit before the fix:

| Case | Before | After | Change |
|---|---|---|---|
| Intersection SMOOTH, 1k | 780 µs | 572 µs | −27% |
| Intersection NOISY, 1k | 1,044 µs | 797 µs | −24% |
| Intersection SQUARES, 1k | 1,474 µs | 1,168 µs | −21% |
| Intersection SMOOTH, 10k | 10.7 ms | 7.6 ms | −29% |
| Intersection NOISY, 10k | 13.1 ms | 9.2 ms | −30% |
| Intersection SQUARES, 10k | 13.2 ms | 10.5 ms | −21% |
| Union and intersection on the grid | | | −18% to −29% |
| Buffer of points, 1k | 20.9 ms | 16.6 ms | −21% |
| Buffer of points, 10k | 604 ms | 552 ms | −9% (forks overlap) |
| Buffers of polygons | | | −1% to −14% |

SMOOTH is back at its speed before `1d58571` (556 µs and 7.4 ms then). SQUARES is still about 9% slower than then
(1,168 against 1,069 µs); that has not been looked into.

Still open: computing the Hilbert key could be made cheaper (a lookup table, or bit operations, instead of 16
unpredictable branches per point). That would also help Delaunay triangulation and relate, which use the same sort.

### JTS geometries made with `JTS.to` are slower

`JTS.to` stores the coordinates in GeoLatte's `PointSequenceCoordinateSequenceFactory`, and JTS then builds its
results with that class too. For JTS this was up to 6× slower than its own storage (`intersects` 5.2 against
0.8 µs), and 11–32% slower in overlay. This matters beyond the benchmarks: users who convert with `JTS.to` and then
call JTS get this slower path. It may be worth a look in itself.

## Leads to examine

The leads are ordered by expected gain. Each one gives the evidence, a guess (not checked), and a way to check it.

### 1. Overlay without a grid always pays for robustness

**Evidence:**
- GeoLatte's overlay takes the same time with a grid and without one (775 against 792 µs, SMOOTH at 1,000).
- JTS's plain overlay is 15× cheaper than its overlay on a grid (39 against 606 µs), and GEOS's is 13× cheaper.
- On a grid, GeoLatte is only 1.2–1.6× slower than JTS.

**Guess:** JTS's `OverlayNGRobust` first tries fast floating-point noding and only falls back to snapping when that
fails. On well-behaved input it never pays for robustness. GeoLatte always does the full snap-rounding work: exact
overlay rounded to doubles is snap rounding on the grid of doubles.

**Check:** profile `Overlay.intersection` at 1,000 vertices (`-prof async`), and see how the time splits between
finding intersections, snapping, and building the result.

A possible direction is a fast path that is exact when it succeeds: for example, rounding only where segments
actually come close, and showing cheaply that nowhere else needs work. Any shortcut must keep the result provably
correct; a heuristic is only worth it as an option, and only if it is much faster. CGAL shows that exactness need not
cost this much: it is exact too, and GeoLatte's overlay is already 2–5× faster than CGAL's.

### 2. The overlay slowdown of 1d58571

**Evidence:** +36% to +40% on all overlay cases (see above).

**Done:** fixed, see [the fix](#the-fix).

### 3. `intersects` does nearly the full work of the matrix

**Evidence:**
- GeoLatte's `intersects` takes 60% of the time of its full matrix (10.8 against 18 µs), while JTS's takes 8% (0.8
  against 10.1 µs).
- Both libraries take 10× longer at 10× the vertices, so JTS does not simply stop at the first hit. It does far less
  work per vertex.

**Guess:** GeoLatte computes `intersects` largely the way it computes the matrix: it builds the same structures and
classifies all contacts. JTS's `RelateNG` has shortcuts per predicate. For overlapping polygons it can decide
`intersects` early, for example from one point in the other polygon, or from the first crossing found while walking
an index.

**Check:** profile `Relate.intersects`, and compare with `RelateNG`'s strategy for `intersects`.

### 4. Buffer at small sizes

**Evidence:**
- GeoLatte is 10–12× slower than JTS at 1,000 vertices, but only 2–5× slower at 10,000.
- On `NOISY_OUTWARD` at 10,000, GeoLatte is faster than JTS.
- `SMOOTH_OUTWARD` takes *less* time at 10,000 vertices (5.05 ms) than at 1,000 (5.75 ms). The forks agree within
  2%, so this is not noise.

**Guess:** the work depends more on how many arc vertices the buffer adds, or how many pieces must be joined, than on
the input size. At 1,000 vertices with a distance of 50 m, the arcs may dominate.

**Check:** count the vertices of the input and of the result for each case, and profile `Buffer` for `SMOOTH_OUTWARD`
at both sizes.

### 5. Hard orientation tests

**Evidence:** 66 ns for near-collinear points, against 12 ns in JTS. GEOS (70 ns) and CGAL (57 ns) are as slow as
GeoLatte. Easy cases are the fastest of all (1.0 ns).

**Guess:** JTS uses double-double arithmetic: about 32 digits, which is enough for these coordinates but not exact in
general. GeoLatte's exact fallback stage (`Predicates.orientation`) is several times more expensive.

**Check:** profile `OrientationBenchmark.geolatte` with `kind=HARD`. A faster exact stage, such as Shewchuk's adaptive
expansions instead of the current one, might close most of the gap. It is unclear how much this matters in practice:
an overlay only calls the slow stage when points are nearly collinear.

### 6. Overlay grows differently with size

**Evidence:** from 1,000 to 10,000 vertices, GeoLatte's overlay time grows 13.5× (SMOOTH). Over the same step, JTS's
grows 97× and GEOS's 63×. On SQUARES all grow about 9×.

**Guess:** the wavy shapes may cross each other more often as they get more vertices, which would cost JTS and GEOS
more than GeoLatte. Not checked. Earlier I described this as a large fixed cost per call in GeoLatte; that was
wrong. The gap at 1,000 vertices is GeoLatte's cost per vertex (lead 1), not a fixed cost.

**Check:** count the crossings and result vertices per case, and run 100,000 vertices.

### Smaller points

- **WKB read** is 1.3× slower than JTS and 2.9× slower than GEOS. Writing is 11–20× faster than both.
- **Relate matrix on SQUARES at 10,000** is 3.3× slower than JTS. The other matrix cases are within 2×, and on NOISY
  at 10,000 GeoLatte is fastest.
- **Delaunay:** CGAL is 1.7–2.7× faster. It may be worth comparing how points are inserted (CGAL sorts them on a
  Hilbert curve first).
- **GEOS point buffers** are 4–8× slower than JTS. This is not relevant for GeoLatte, but it shows that GEOS and JTS
  are not always alike.

## Next steps

1. Profile leads 1, 3 and 4 with async-profiler. The command is in [benchmarks.md](benchmarks.md#running); on Linux
   with `perf_event_paranoid` above 1, add `event=itimer`.
2. ~~Decide on the fix for the 1d58571 slowdown~~: done. Still open: a cheaper Hilbert key.
3. Count crossings and result vertices per case, to explain leads 4 and 6.
4. Run 100,000 vertices, with more forks.
5. Update the timings in [exact-cga.md](exact-cga.md) or point them to this report.
