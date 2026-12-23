# Package review of the `geolatte-geom` library

*Sections 1–8 began as a review of the base package as input for an improved design for 2.0: bugs, clutter, package
structure and the move to Java 25. Written 18 November 2026 on branch `2.0` (after commit 6ffdce2); revised 2 December
2026 with the design for value classes (section 6) and corrections, and expanded 21 December 2026 with the JUnit 6
review (section 9) and Hegel property-based testing evaluation (section 10). The review changed no code; the status column of
the bug table tracks the fixes. Sections 2 and 3 reflect the base-package work through `313b3a9`. Later sections give their own review baselines.*

Build and release baseline checked 22 December 2026 at `b7e4ddf`. The branch POMs specify 2.0 for the parent and
geometry library and 2.0.2 for the three GeoJSON modules. The latest release tags in this checkout are
`geom-v1.13` and `geojson-v2.0.1`. The proposals below apply to the development branch.

[Section 11](#11-review-of-the-geom-subpackages) extends the review to all 19 production subpackages of the
`geom` module at the same revision. Sections 9–10 cover the test infrastructure across modules.

Related documents:

- [Version 2 design decisions](design-decisions-version-2.md) records the adopted coordinate and equality contracts.
- [`migration.md`](migration.md): the API changes of 2.0 so far; the changes proposed here belong there too.
- [`geographic-operations.md`](geographic-operations.md): its `P extends G2D` bounds change with decision P1 (section 6).
- [`exact-cga.md`](exact-cga.md): the exact operations that the default `ProjectedGeometryOperations` uses.

At commit 6ffdce2 the base package had about 80 files and about 8,500 lines. Paths below are relative to
`geom/src/main/java/org/geolatte/geom/`. Usage was checked across `geom`, `json-core`, `json-jackson2`,
`json-jackson3` and their tests.

## 1. Confirmed bugs

Section 1 tracks defects across the library and its tests. B1–B10 come from the original probe in section 1.1 (for B10 it checked the default CRS). B11–B14 were reproduced against the compiled library on 22 December 2026. B15 onward were identified by source inspection.

| # | Where | Behaviour | Status |
|---|---|---|---|
| B1 | `MeasureInterpolatingVisitor.java:58` | `sequenceIsEmpty` is never set to false, so the result is never split into parts. `locateBetween` on M = 0→10→0 with range [0, 2] gives `MULTILINESTRINGM((0 0 0,2 0 2,18 0 2,20 0 0))`: one line that joins two parts that should be separate. | fixed |
| B2 | `DefaultMeasureGeometryOperations.java:213` | The maximum search starts at `Double.MIN_VALUE`, the smallest *positive* double. `maximumMeasure` of M = −5, −3 returns `4.9E-324`. | fixed |
| B3 | `DecimalDegree.java:64,76,83` | `DMS(-3.5, …)` gives `-4° 30'W` (`floor` of a negative angle). The seconds are truncated to whole seconds (`long / 100` is an integer division), so 4.1234° shows `24.00''` instead of `24.24''`. `parseDMSLon("3° 30' 0.0'' W")` returns −2.5 instead of −3.5 (the sign applies only to the degrees). | fixed |
| B4 | `Position.java:117` | Positions of different classes with the same coordinates are equal: `new C2D(1,2).equals(new G2D(1,2))` and `new C2DM(1,2,3).equals(new C3D(1,2,3))` are true. | fixed |
| B5 | `Geometry.java:247,295` | An empty `Point` equals an empty `Polygon` (`GeometryPositionEquality` returns true for any two empties) but their hash codes differ, because `hashCode` includes the geometry type. `POINT(0 1)` equals `POINT(-0 1)` (`==` comparison) while their hashes differ (`Arrays.hashCode` uses the bit pattern). Both break the equals/hashCode contract. | fixed |
| B6 | `ExactPositionEquality`, via `Geometry.equals` | A geometry with a NaN coordinate is not equal to an identical copy, because `NaN == NaN` is false. This affects every `forceToCrs` to a larger dimension, which fills in NaN: `forceToCrs(p, 2DM).equals(forceToCrs(p, 2DM))` is false. | fixed |
| B7 | `Envelope.java:293,308` | Two empty envelopes are equal but hash differently: `new Envelope(crs)` stores empty positions, `intersect` returns positions with NaN coordinates. | fixed |
| B8 | `Box.java:119` | `intersect` with an empty box returns `this` instead of an empty box. | fixed |
| B9 | `ByteBuffer.java:191` | `get()` catches `BufferOverflowException`, but a read throws `BufferUnderflowException`, so the NIO exception reaches the caller instead of `BufferAccessException`. | fixed |
| B10 | `Geometry.java:142` | A polygon or collection built from zero elements (e.g. `new Polygon<C3D>()`) silently gets an EPSG:-1 **2D** CRS, so a `Polygon<C3D>` can have a `C2D` CRS. | fixed |
| B11 | `codec.db.db2.Db2ClobEncoder.accepts` | Encoder selection now accepts supported WKT geometry types, including collections of supported members. | fixed |
| B12 | `curve.MortonContext` constructor | Depth −1 produces zero subdivisions per axis. Depth 31 produces 2,147,483,647 instead of 2,147,483,648. Both constructors succeed with a unit-square extent. | fixed |
| B13 | `crs.trans.EnvelopeTransform.forward` and `reverse` | Transforming only two opposite corners can exclude transformed points from the returned envelope. For the unit square and the map `(x−y, x+y)`, the forward envelope has X range [0, 0] and excludes the image (1, 1) of (1, 0). The reverse envelope also excludes the inverse image (0.5, −0.5) of that corner. | fixed |
| B14 | `codec.db.db2.Db2ClobDecoder.decode` | A length-safe SRID check lets the WKT parser report empty and short malformed CLOBs as `WktDecodeException`. | fixed |
| B15 | `Polygon(PositionSequence, crs)` | An empty sequence goes through `LinearRing` validation and throws, although the geometry model supports an empty polygon in the supplied CRS. | fixed |
| B16 | `AbstractGeometryCollection.check` | A later empty member in a different CRS was accepted, while placing it first caused rejection. All members, including empty ones, must share the collection CRS. | fixed |
| B17 | `Polygon.iterator`, `AbstractGeometryCollection.iterator` | Calling `next()` after the last member accesses the backing array and throws `ArrayIndexOutOfBoundsException`. The iterator contract requires `NoSuchElementException`. | fixed |
| B18 | `NestedPositionSequence.toString` | Formatting copied the full child array once per child. Formatting, both visitors, and size calculation now read the child array directly. | fixed |
| B19 | `Box` constructor and `isEmpty` | A box with just one empty corner passes the coordinate-order checks because empty coordinates read as NaN. It then reports non-empty because `isEmpty` requires both corners to be empty. | fixed |
| B20 | `CodecUnitTestBase.test_encode_wkt` | The encoding test now skips only the excluded fixture and checks every eligible case regardless of map iteration order. | fixed |
| B21 | `TestForIssue67` | The regression test now compares the complete encoded Oracle point, including its fractional coordinates, SRID and null element-info and ordinate fields. | fixed |
| B22 | `TestSettings`, `TestForIssue67` | The settings and Oracle point tests now start with the property unset and restore its original value or absence after each test. | fixed |

**Other source findings.** The following behaviours also affect the redesign. Their intended contracts need a decision before treating them as correctness failures.

- **Resolved:** `Polygon.accept` calls `visit(Polygon)` once. The WKB writer encodes the rings inside that callback, and the transform visitor uses them to build one transformed polygon. The visitor API documents that callers can iterate the polygon to access its rings.
- **Resolved:** Built-in packed and nested sequences compare and hash by position class and ordered coordinates, independently of child boundaries. Non-empty sequences also compare coordinate domains. Nested iterators support calling `next()` before `hasNext()`.
- **Resolved:** `Position.toArray(dest)` returns a zero-length array for an empty position without allocating one per call. It reuses a zero-length destination and leaves a nonempty destination untouched.
- `SegmentIntersectionResult.point()` and `overlap()` use `Optional` for absence. Invalid collection inputs currently raise the documented `IllegalStateException`. Sections 2–4 discuss API alternatives.
- **Resolved:** `MultiLineString<P>` implements `Linear<P>`. The varargs constructors of `MultiLineString` and `MultiPolygon` are both annotated with `@SafeVarargs`.
- Section 11 records the live-list behaviour of `Choice` and the precedence of conflicting projection metadata. Both need an explicit input contract.

### 1.1 Reproduction

The probe used `geom/target/classes` and `slf4j-api` on the class path:

```java
var lsM = linestring(PROJECTED_2DM_METER, cM(0,0,0), cM(10,0,10), cM(20,0,0));
measureGeometryOperations().locateBetween(lsM, 0, 2);                       // B1
measureGeometryOperations().maximumMeasure(
        linestring(PROJECTED_2DM_METER, cM(0,0,-5), cM(10,0,-3)));          // B2
DecimalDegree.DMS(-3.5, -51.25); DecimalDegree.DMS(4.1234, 51.0);           // B3
DecimalDegree.parseDMSLon("3° 30' 0.0'' W");                                // B3
new C2D(1,2).equals(new G2D(1,2));                                          // B4
new Point<>(PROJECTED_2D_METER).equals(new Polygon<>(PROJECTED_2D_METER));  // B5 (compare hashCode too)
point(PROJECTED_2DM_METER, cM(1,2,Double.NaN))
        .equals(point(PROJECTED_2DM_METER, cM(1,2,Double.NaN)));            // B6
new Envelope<>(PROJECTED_2D_METER).hashCode() ==
        new Envelope<>(0,0,1,1,PROJECTED_2D_METER)
            .intersect(new Envelope<>(5,5,6,6,PROJECTED_2D_METER)).hashCode(); // B7
new Box<>(new C2D(0,0), new C2D(1,1), PROJECTED_2D_METER)
        .intersect(Box.mkEmpty(PROJECTED_2D_METER));                        // B8
ByteBuffer.allocate(0).get();                                               // B9
new Polygon<C2D>().getCoordinateReferenceSystem();                          // B10
```

These examples reproduce the original defects. B1–B22 are fixed. `DecimalDegreeTest` now covers western and southern hemispheres, fractional seconds, signed zero, rounding across minute and degree boundaries, longitude normalization, and invalid input.

## 2. Clutter: what to delete or merge

| Item | Finding | Outcome or remaining proposal |
|---|---|---|
| Geometry equality | Nine strategy types originally implemented exact and approximate comparison. | **Done in `c4545bb`.** `Geometry.equals` and `GeometryEquality.exact()` share one structural comparison. `withinTolerance(t)` and `withinTolerance(xy, z, m)` provide inclusive per-ordinate comparisons. The eight obsolete strategy types were removed. |
| Built-in position factories | Eight `CanMakeXxx` classes duplicated layout metadata and construction logic. The public registry allowed callers to replace a factory. | **Done in `4bdf7b8`.** `PositionType` defines the eight layouts and reads complete tuples at a packed ordinate offset. Class lookup is fixed. `PositionFactory<P>` remains the typed construction API, and each CRS caches its unit-aware factory. The migration guide covers streams naming removed factories. |
| `Envelope` and `Box` | Horizontal extents and full-dimensional bounds have different containment and intersection semantics. B8 and B19 are fixed. | **Decided and implemented.** Keep both types and geometry getters. `Envelope` stores its CRS and four XY bounds and materializes corners on demand. `Box` requires finite bounds on every axis. See the [version 2 design decisions](design-decisions-version-2.md). |
| `Vector` | `measureAt` was the sole production caller. Squared-distance cancellation could accept an off-line point at zero tolerance, and a zero-length XY segment produced an undefined projection factor. | **Implemented.** Removed the public utility. `measureAt` uses the geometry kernel for XY segment distance and interpolates M on the nearest segment. Coincident XY endpoints contribute the start measure. |
| Raw coordinate traversal | The low-level position visitor duplicated the standard array consumer. The combining visitor only forwarded tuples to a builder. | **Implemented.** `PositionSequence.forEachCoordinates(Consumer<? super double[]>)` supplies tuples in sequence order. Bounds, transformations, copying, and Oracle codecs use the callback. `builder::add` replaces the combining visitor. |
| `PositionVisitor`, `PositionSequence.accept(PositionVisitor)` | Duplicated `Iterable.forEach`. | Removed. Use `sequence.forEach(action)`. |
| `GeometryOperation<R>` | Wrapped computations invoked immediately by the measure operations. | Removed. Measure operations return their results directly. |
| `GeometryVisitor` | The visitor defines type dispatch and ordered collection entry and exit callbacks. | **Retained for Java 17.** The proposed non-preview pattern switch requires Java 21. Revisit if the minimum Java version changes and the geometry hierarchy is sealed. Any replacement must preserve traversal order. |
| `Simple`, `Complex` | `Simple` was an empty marker. `Complex` provides ordered components for CRS copying, structural equality and GeoJSON encoding. | Removed `Simple`. Retain `Complex` pending a decision on sealing the public geometry hierarchy. |
| `PositionSequence.clone()`, `splitIterator()`, `toList()` | Immutable sequences can be shared and Java provides standard traversal and list collection APIs. | Removed. Use `spliterator()` and `stream().toList()`. |
| `FixedSizePositionSequenceBuilder`, `VariableSizePositionSequenceBuilder`, `AbstractPositionSequenceBuilder` | Three classes duplicated packed coordinate storage management. | Consolidated into one packed builder. The fixed-size factory retains its exact-count contract and the variable-size factory grows as needed. |
| `Point(Point)`, `LineString(LineString)` | Copy constructors for immutable objects. | Removed. The line-to-ring constructor uses the existing positions and CRS and validates the ring. |
| `Geometry.forceToCrs` (static) and `Geometry.toCrs` (instance) | Two entry points for the same operation. | Retained the instance method with default and explicit fill overloads. |
| Axis-based position accessors | A position cannot validate CRS membership, and normal order may differ from component index. | Removed both overloads. Resolve axes using the coordinate system’s `getComponentIndex(axis)` and read the position by index. |
| `Position` constructor | The original constructor contained a dead fill of a zero-length array. | **Done.** Empty positions share a zero-length array. Non-empty horizontal ordinates are validated in their native units. |
| `GeometryType.CURVE` and `SURFACE` | Neither constant identified a concrete geometry in the library. | Removed both constants and the commented-out entries. The eight concrete types retain their names, and the `camelCased` field is final. |
| `DefaultMeasureGeometryOperations.pntEq` | Unused equality strategy field. | **Done.** The field was removed in `c4545bb`. The unused imports in `PseudoMercator` were also removed. |
| Base package documentation | The old `package.html` had empty sections on sequences and geometry construction. | Replaced it with `package-info.java`, which explains position layouts and CRS units and shows how to construct a point. |
| `as(Class)` | Callers can assign `point.as(C2D.class)` directly to a `Point<C2D>`. | Retained the covariant return types. The concrete overrides delegate to `Geometry.as`, which checks the position class and returns the same instance. |
| `M`, `V` | The linear and vertical CRSs use these classes as position type tokens. Both also have public value constructors. | Retained both classes in the base package. Their Javadocs describe standalone values, their CRS role, and the scope of the built-in position factories. |

## 3. Proposed package structure

**Recommendation.** Keep `org.geolatte.geom` as the public entry point for geometry values, construction,
and equality. Group positions, their factories, and their sequences in `org.geolatte.geom.position`,
and the operations API in `org.geolatte.geom.operations`. Keep algorithms in
`cga`, `cga.exact`, and `cga.geographic`, formats in `codec`,
and JTS interoperability in `jts`. Retain the current Maven artifacts. These packages serve distinct callers
even where their implementation dependencies run in both directions.

### What belongs together

- **Coordinate domains.** Put `CoordinateDomain` in `crs` alongside `CoordinateSystem` and `Unit`. A domain
  describes the units of the stored ordinates and the rules for validating X/Y and normalizing longitude.
  Two geographic CRSs with different datums can share a domain when all corresponding units match. Changing
  latitude from degrees to grads changes the domain even if longitude stays in degrees. Derive the domain once
  from the coordinate system's mapping of declared axes to stored components. This gives longitude its own
  unit even in a latitude-first CRS. See the [axis mapping proposal](design-proposals.md#map-declared-axes-to-stored-position-components).
- **Positions, factories, and sequences.** Move the whole family together. When `PackedPositionSequence.getPositionN`
  reads a built-in position, its factory passes the shared domain, backing array, and tuple offset to a
  package-private position constructor. Moving only the supporting classes would split this path across packages.
  Keep the factory-specific domain lookup now in `CoordinateDomain.of(PositionFactory)` with the factories
  it inspects. A CRS-aware factory, its positions, and its sequences share one immutable domain. Standalone
  positions can use a default domain, as `new G2D(lon, lat)` does for degrees. Position equality accounts for
  the units of every stored axis. See the [version 2 design decisions](design-decisions-version-2.md).
- **Geometries.** Keep the concrete geometries, `GeometryVisitor`, `GeometryEquality`, `Complex`, `Envelope`,
  and `Box` together in `geom`. Sealing public types and changing position inheritance are separate
  compatibility decisions. Today a caller with a `Point<C3D>` can use `point.as(C2D.class)`. Section 6's
  record design needs a migration for this call and a representation for empty positions and per-axis units.
- **Operations.** Keep the three operation interfaces, their factory, and their default implementations together
  in `operations`. The projected and geographic interfaces call algorithms in `cga` and expose types such as
  `Grid`, `BufferParameters`, and `IntersectionMatrix`. The geographic algorithms also use the choice between
  sphere and spheroid. Giving `EarthModel` a home in `cga.geographic` lets those algorithms use it independently
  of the operations API.

### Which moves are worth making?

| Types | Recommendation for 2.0 | Reason |
|---|---|---|
| `Position`, the eight Cartesian and geographic layouts, `M`, `V`, `Measured`, `Positions`, `PositionType`, `PositionFactory`, `PositionSequence`, `PositionSequenceBuilder`, `PositionSequenceBuilders` | **Proposed.** Move to `org.geolatte.geom.position` together with the package-private factories, sequence implementations, builder, and iterator. | These types construct, store, and traverse positions. Keeping them together preserves direct reads from packed storage and lets callers implement `PositionSequence` through its public interface. |
| `GeometryOperations`, `ProjectedGeometryOperations`, `GeographicGeometryOperations`, `MeasureGeometryOperations` | **Decided, implementation pending.** Move the factory and all three interfaces to `org.geolatte.geom.operations`. | Callers can obtain and use projected, geographic, and measure operations through one package. |
| `DefaultProjectedGeometryOperations`, `DefaultGeographicGeometryOperations`, `DefaultMeasureGeometryOperations`, `MeasureInterpolatingVisitor` | Move to `org.geolatte.geom.operations` as part of the same decision. | The factory and interfaces use the three defaults. The visitor implements measure interpolation for the measure operations. |
| `JTSGeometryOperations` | Move to `org.geolatte.geom.jts` as part of the operations move. Keep JTS optional. | This puts the explicitly selected JTS implementation alongside its adapter. |
| `GeographicGeometryOperations.EarthModel` | Extract as the public top-level enum `org.geolatte.geom.cga.geographic.EarthModel` in the same move. | Both the geographic operations API and its underlying algorithms use this type. |
| `ByteBuffer`, `ByteOrder`, `BufferAccessException` | Move together to `org.geolatte.geom.codec` in one public API change. | The buffer and byte order appear in WKB signatures. Callers can also catch the buffer exception. Preserve byte order, buffer position, hex parsing, and exception behavior. Consumers must update imports and recompile. |
| `CoordinateDomain`, `CartesianCoordinateDomain`, `GeographicCoordinateDomain` | Move together to `org.geolatte.geom.crs`. Make the immutable base type public and keep both implementations package-private. | The coordinate system interprets its axes once. Factories, positions, and sequences can then use the same domain for validation and unit compatibility. |
| `LineSegment`, `LineSegments`, `SegmentIntersection`, `SegmentIntersectionResult` | **Decided, implementation pending.** Move all four from `org.geolatte.geom` to `org.geolatte.geom.cga` together. | One package will expose segment traversal, classification, and intersection. Planar and ellipsoidal predicates share the classification enum. `LineSegment.intersection` will continue to construct planar results through `cga.exact.Constructions`. |
| `Feature`, `FeatureCollection` | Keep the interfaces in `geom`. Keep `GeoJsonFeature`, readers, and writers in `json-core`. | Features expose geometry, ID, properties, and bounds. A caller implementing a feature can do so with the geometry artifact alone. Moving the interfaces into the independently versioned GeoJSON artifact would change that dependency. |
| `DecimalDegree` | Keep in the root. | It parses a `G2D` and can use the standard geographic degree domain from `crs` to validate and format longitude and latitude. The transformation classes use only `secondsToRadians`. |

### Preparing the position package move

Introduce the following operations while the classes are still in `geom`, then move the family once geometry
code uses only the public position API.

| Caller | Change needed |
|---|---|
| Geometry constructors | Give the position package responsibility for obtaining an immutable sequence for a CRS. For a non-empty input, check its position class and all axis units. Reuse a compatible built-in sequence and snapshot an external implementation through the validating builder. This removes the constructor's dependency on `AbstractPositionSequence` and `PackedPositionSequence.copyOf`. |
| Polygons and geometry collections | Have `Geometry.nestPositionSequences` pass the member sequences to a sequence concatenation operation. Keep `NestedPositionSequence` package-private and preserve member order and empty sequences without copying ordinates into a flat array. |
| `Geometry.toCrs` | Provide a `Positions.copy` overload accepting the target CRS and fill value. It can delegate to the existing package-private factory overload, which checks retained axis units and fills newly added axes. |
| `GeometryEquality.withinTolerance` | Delegate ordered sequence comparison to the position package, where both operands can use the internal coordinate cursor. Preserve linear traversal across differently partitioned sequences and the separate XY, Z, and M tolerances. Geometry type, position class, CRS, and component structure are checked in `geom`. |
| `Envelope`, `Box`, and `measureAt` | Replace direct reads of `Position.domain` with unit-compatibility operations on `Positions`. Provide a horizontal check for `Envelope` and `measureAt`, and an all-axis check for `Box`. A 2D query position can still be used with a measured geometry. |

Before relocation, verify reuse of built-in sequences and run
`CoordinateDomainTest.geometryValidatesAndSnapshotsExternalSequence`. Exercise empty and nested sequences,
comparison across different child boundaries, and CRS copying between XYZ and XYM. After relocation, compile
the dependent modules and update the package examples and migration guide. Even a caller declaring
`Point<C2D>` will need to import `C2D` from `position`. Changes to public method signatures require
downstream binaries to be recompiled.

**Open compatibility decision.** Direct Java serialization of a position sequence records concrete sequence
and factory class names. Decide whether 2.0 must read these streams under their old names. If so, verify the
compatibility mechanism against pre-move fixtures. If support is dropped, document it in the migration guide.
Geometry serialization has its own EWKB proxy and fixtures, including custom CRSs, and needs a separate
compatibility check.

### Dependencies to preserve and how to verify the moves

`Geometry.toString()` produces WKT. Java geometry serialization uses EWKB and SRID lookup, with CRS metadata
when lookup cannot restore the definition. The registry itself reads CRS WKT through `CrsWktDecoder`.
`LineString.isRing()` delegates its XY simplicity test to `cga.Simplicity`. Keep these calls explicit within
the geometry artifact. A separately distributable model would need a design for each of these entry points.

Introducing `Positions.requireSameHorizontalUnits(crs, position)` before relocating `measureAt` lets the
operations package move proceed independently of the position and coordinate domain moves.

In a temporary source tree based on `313b3a9`, the proposed operations layout, top-level `EarthModel`,
and horizontal-unit check compiled with `javac --release 17`. All 88 tests in the projected, geographic,
measure, and JTS operation suites passed. When implementing the move, document the new imports for callers
and implementors, including static imports of factory methods and enum constants, and the need to recompile.
A separate compilation probe confirmed package access for the three buffer types in `codec`.

For the JTS move, check package dependencies with `jdeps`, run the adapter tests with JTS present, and exercise
default geometry operations without JTS on the runtime classpath. For the WKB move, check the dialect byte fixtures
and the legacy EWKB-only and custom-CRS object streams. Build the GeoJSON modules and the opt-in benchmarks against
the changed signatures. For the domain move, verify a latitude-first CRS with different longitude and latitude
units, equality for Z and M units, and reuse of the factory's domain across positions. Check directly serialized
position sequences as well, since their factories can carry a domain under its original class name.

After the segment move, `cga` will depend on `cga.exact` because `LineSegment` calls the exact kernel.
The reverse dependency comes from `Constructions.intersection`, which accepts segments and returns a
`SegmentIntersectionResult`. Both packages ship in the geometry artifact. When implementing the move,
document the import change for 1.x callers of `LineSegment` and `LineSegments` and the need to recompile.

## 4. Adapting to Java 25

The [parent POM](../pom.xml) uses Maven Compiler Plugin 3.15.0. Production sources compile with
`--release 17`, which sets the language level, available JDK APIs and class-file target. Tests default to
`--release 25`. Both publishing workflows build on JDK 25. [CI](../.github/workflows/java-ci.yml) also runs
on JDKs 17 and 21 with `-Dmaven.compiler.testRelease=17`, so shared tests must still compile at release 17.

Records, sealed types, JPMS and the proposed list storage and utility methods can be adopted at release 17.
Pattern switches and record patterns require release 21, as does using the `SequencedCollection` API.
Flexible constructor bodies require release 25. Using those features in production requires a separate
decision to raise the library's minimum Java version.

1. **Sealed hierarchies.** All subclasses of `Geometry` and `Position` live in this package, and nothing extends them
   elsewhere in `geom` or `json-*`. So:
   - `sealed abstract class Geometry permits Point, LineString, Polygon, AbstractGeometryCollection`;
   - `LineString permits LinearRing`;
   - `sealed interface Polygonal permits Polygon, MultiPolygon` (and similarly `Linear`);
   - `Position`, `Cartesian` and `Geographic`, with the coordinate classes as records (section 6).

   This replaces `Simple`, `Complex` and `getComponentType()`, and the compiler checks that switches are exhaustive.
2. **Pattern-matching `switch` over the sealed types.** This replaces:
   - type dispatch in `GeometryVisitor`, if the Java baseline is raised and collection traversal is preserved;
   - the `Class<?>`/`isAssignableFrom` dispatch in the four `Geometries.mkGeometry` overloads, with their fragile
     casts of generic arrays (used by `toCrs` and `cga.Reverse`);
   - `Geometry.toCrs`;
   - `Geometries.mkEmptyGeometry` (as a switch expression).
3. **Records.**
   - `LineSegment(P start, P end)`, which also gives it the equals/hashCode it lacks now.
   - `SegmentIntersectionResult` as a sealed interface of records
     `Disjoint | Crossing(P point) | Touching(P point) | Overlapping(LineSegment<P> overlap)`. This removes the
     `Optional`s and the hand-written equals/hashCode/toString, and supports record patterns.
   - `Envelope`, with validation in a compact constructor.
   - The coordinate classes (section 6).
4. **Flexible constructor bodies (JEP 513, final in Java 25).** `Polygon` and the collections can validate their
   arguments and compute the CRS before calling `super(...)`. That removes the static helpers
   `nestPositionSequences` and `getCrs`, from the construction path. B10 already requires an explicit CRS for zero-member construction.
5. **`List` instead of generic arrays.** Store collection members and polygon rings as `List.copyOf(...)` and return
   `List<G>`. Most of the `@SuppressWarnings("unchecked")` and raw types in the package come from `G[]`.
6. **Smaller items.**
   - `Objects.checkIndex` for index checks.
   - `java.util.HexFormat` instead of the hand-written hex code in `ByteBuffer`.
   - `@Serial` on `writeReplace`, `readResolve` and `serialVersionUID`.
   - Delete the `remove()` overrides in iterators; the default method already throws.
   - Drop the `public` modifier on interface methods.
   - `{@snippet}` or Markdown (`///`) doc comments.
   - Align the names in `PositionSequence` with `SequencedCollection`: `getFirst`, `getLast`, `reversed`.
7. **JPMS.** A real `module-info.java` with explicit `exports` and `requires static org.locationtech.jts`,
   now that JTS is optional. Today there is only an `Automatic-Module-Name` in the manifest.
8. **Preparing for value classes.** Not in Java 25; see section 6.

## 5. Other design changes

- **Equality semantics (implemented).** Exact geometry equality requires matching geometry type, position class,
  and CRS, including for empties. Non-empty geometries compare ordered vertices, rings, and members. Exact
  ordinate comparison distinguishes signed zero and matches NaN with NaN. Non-empty positions and sequences also
  compare their coordinate domains. Cartesian X/Y and optional Z/M use unit equality. Geographic X/Y use the
  angular limits derived from each axis, so distinct angular unit definitions with identical limits compare equal.
- **`NestedPositionSequence`.** Every random access walks the children linearly. Prefix sums of the child sizes plus a
  binary search make it O(log k); B18 already removed repeated child-array copies during traversal. Indexed lookup remains open.
- **`Linear`.** `MultiLineString` has `getStartPosition` and `getEndPosition`, but SQL/MM `ST_MultiCurve` has no start
  point. Consider separating "curve" (start and end, closed, ring: `LineString`) from "lineal" (the type bound used by
  `length`: `LineString` and `MultiLineString`).
- **Operations entry points.** Section 3 retains `GeometryOperations` and the existing `Default` fields
  during the package move. Replacing these entry points with `defaultOperations()` on each interface
  remains a separate API proposal.
- **`measureAt`.** It throws when the point is outside the tolerance. Decide whether it should return NaN instead, to
  follow the empty-value convention.
- **Serialization.** `AbstractPositionSequence` and `PositionFactory` are `Serializable` (the sequence with a
  `serialVersionUID` copied from `Geometry`), but `Position`, `Envelope` and `Box` are not. The geometry proxy uses EWKB and SRID lookup, with CRS metadata for definitions that lookup cannot reconstruct (`2b4c723`). Directly serialized sequences still use serializable factories. Removing that support remains an API decision.

## 6. Positions as records, prepared for value classes (JEP 401)

The hierarchy and record accessors below are design targets. At `4bdf7b8` the coordinate classes still use inheritance.

**Decision P1 (2 December 2026): `C3D` is no longer a `C2D`.** The same holds for `C2DM` and `C3DM`, and for `G2DM`,
`G3D` and `G3DM` with respect to `G2D`. 2.0 breaks the API anyway, and keeping the inheritance would force a second
break when value classes become final.

**Decision P2 (2 December 2026): for now, positions keep their accessors.** `getX()`, `getY()`, `getZ()`, `getM()`,
`getLon()`, `getLat()`, `getHeight()` and `getValue()` stay next to the record accessors (`x()`, `lon()`, ...). Existing
calls in the library and in user code keep compiling. This may be reconsidered later.

### 6.1 JEP 401 and its consequences

JEP 401 is a preview in JDK 28 (March 2027), and is reportedly still expected to be one in JDK 29 LTS (September 2027).
Classes compiled with preview features run only on that exact JDK, so 2.0 cannot depend on it. The aim is a design that
can switch later by adding the modifier `value`.

The rules below come from secondary sources (6.6); the JEP text itself could not be retrieved, and nothing was tested on
JDK 28. Check them against the JEP before relying on them.

| Rule | Consequence |
|---|---|
| Concrete value classes are final. | The inheritance between the coordinate classes has to go (P1). |
| An array remains a separate object with identity. | `Position.coords` is replaced by fields. |
| A constructor may not use `this` before all fields are set. | The `Position` constructor calls the abstract `getCoordinateDimension()`; this has to go. |
| `==` compares the contents, doubles by bit pattern. | `if (first == second) return true` was an identity shortcut in the former `AbstractPositionEquality`. Any value-class migration must preserve the exact equality contract in section 5. |
| In fields and arrays a value is generally stored inline only if it fits in 8 bytes, including a null marker. | A `C2D` (16 bytes) does not, so a `C2D[]` still holds pointers. Keep packed `double[]` storage. |
| Generics are erased; inline storage needs the concrete type. | `Geometry<P>`, `List<P>` and `LineSegment<P>` still hold pointers to positions. |
| Serializable value classes need a proxy, except records. | Records need nothing extra; `Position` is not serializable today. |
| Value objects cannot be locked, or referenced weakly. | No such use of positions was found in `geom` or `json-*`. |

### 6.2 Expected gain

Measured on JDK 25 with a simplified model of the position classes (not the library itself): the length of a path of
100,000 2D points, read through a position sequence.

| Design | Time per point | Allocated per point |
|---|---|---|
| array inside each position (today) | 5.3 ns | 80 bytes |
| positions with fields | 1.7 ns (2.5 ns when 2D and 3D are mixed) | 32 bytes |
| loop over the raw `double[]` | 1.5 ns | 0 bytes |

In this model most of the time is gained by the fields alone, on Java 25. Value classes could mainly remove the remaining
allocation, where the JIT knows the concrete type.

### 6.3 Design

```java
public sealed interface Position permits Cartesian, Geographic, V, M {
    int getCoordinateDimension();
    double getCoordinate(int index);
    boolean isEmpty();
}
public sealed interface Cartesian extends Position permits C2D, C2DM, C3D, C3DM {
    double x();
    double y();
    default double getX() { return x(); }                                                // P2
    default double getY() { return y(); }
}
public sealed interface Geographic extends Position permits G2D, G2DM, G3D, G3DM {
    double lon();
    double lat();
    default double getLon() { return lon(); }                                            // P2
    default double getLat() { return lat(); }
}
public record C2D(double x, double y) implements Cartesian { ... }                       // later: value record
public record C3DM(double x, double y, double z, double m) implements Cartesian, Measured { ... }
```

1. **Bounds.** `<P extends C2D>` becomes `<P extends Cartesian>`, `<P extends C2D & Measured>` becomes
   `<P extends Cartesian & Measured>`, and `<P extends G2D>` becomes `<P extends Geographic>`.
2. **Empty positions (decision supersedes the NaN sentinel proposal).** Empty positions have no stored ordinates.
   Non-empty horizontal ordinates must be finite. A missing Z or M can be NaN. A future record representation
   must preserve the distinction between an empty position and a position with a missing optional ordinate.
3. **Accessors (P2).** The `get` methods only return the record component. `getX()`, `getY()`, `getLon()` and `getLat()`
   are default methods of the interfaces; the others are methods of the records. `getM()` stays in `Measured`.
4. **Equality (implemented).** A future record representation must preserve runtime class, exact ordinates, and
   the coordinate domain of non-empty positions. Coordinate components alone are insufficient. See section 5.
5. **Creation (implemented).** `PositionType.read(double[] data, int offset)` reads a tuple in class-default units.
   Packed sequences use their factory's domain when reading at an offset and avoid the intermediate tuple array.
6. **Sequences.** Keep `double[]`. Add `getX(i)` and `getY(i)`, and use these instead of `getPositionN` in hot loops.
7. **Envelope.** Four horizontal bounds and a CRS (implemented). A future value-record representation must preserve the separate contracts for `Envelope` and `Box`.
8. **Geometries and sequences remain identity classes.** They gain little, and `LinearRing extends LineString` would have
   to go. They should not rely on identity beyond the shortcut in `equals`.
9. **Records in general.** Record constructors should only validate and assign: no use of `this` and no instance method
   calls. With preview features enabled, JDK 28 enforces this for all records.

### 6.4 Impact

- The bound changes affect `ProjectedGeometryOperations`, its implementations, the measure operations,
  `GeographicGeometryOperations` and `DefaultGeographicGeometryOperations`. In addition, `measureAt` takes a `C2D`
  parameter, and the `merge` and `extend` methods of `crs.CartesianCoordinateSystem2D` and `crs.EllipsoidalCoordinateSystem2D`
  return `CoordinateSystem<? extends C2D>` and `<? extends G2D>`.
- `geometry.as(C2D.class)` on a 3D or measured geometry throws a `ClassCastException`; users write
  `as(Cartesian.class)`. `CastBehaviorTest` changes, and so does the advice in [`manual.md`](manual.md) to cast decoded
  geometries with `as(G2D.class)`, which fails for decoded geometries with Z or M.
- `C2D c = someC3D` and `position instanceof C2D` no longer work for the other classes.
- Public factory registration was removed in `4bdf7b8`. Sealing `Position` remains a separate proposal.
- `docs/positions_hierarchy.puml`, [`geographic-operations.md`](geographic-operations.md) and
  [`migration.md`](migration.md) need updating.

### 6.5 When JEP 401 is final

Add `value` to the coordinate records and `Envelope`, measure, and then consider `LineSegment` and
`SegmentIntersectionResult`. Until then, an optional CI job on JDK 28, with and without `--enable-preview`, shows problems
early. Types that exclude null, which would allow larger values to be stored inline, are a separate draft JEP.

### 6.6 Sources

- [JEP 401](https://openjdk.org/jeps/401) (not retrieved)
- [HappyCoders: Project Valhalla](https://www.happycoders.eu/java/project-valhalla/) (the rules and limits)
- [InfoQ: JEP 401](https://infoq.com/news/2026/08/jep401-value-objects-preview)
- [Inside Java: JDK 28 value classes](https://inside.java/2026/10/27/quality-heads-up/)
- [JVM Weekly: Project Valhalla explained](https://www.jvm-weekly.com/p/project-valhalla-explained-how-a)
- [The Register](https://theregister.com/devops/2026/06/15/javas-project-valhalla-finally-lands-a-preview-in-jdk-28/5255557)

## 7. Design decisions and open questions

1. Section 3 records the decisions on operations and segments and the proposals for WKB types and coordinate
   domains. The use of `List` in place of arrays in public signatures is a separate question. Record package
   and signature changes in [the migration guide](migration.md) as they are implemented.
2. **Decided.** `Geometry.equals` stays exact. NaNs on optional axes compare equal. Tolerance comparisons use the separate factories in section 2.
3. Whether the features in section 4 justify raising the production release above 17 and requiring users to upgrade.

## 8. Suggested order

0. Upgrade the test infrastructure to JUnit 6 (section 9), retaining the existing regression coverage. Once the
   migration passes, introduce Hegel for selected property tests (section 10).
1. **Done.** B1–B22 in section 1 are fixed.
2. Turn the positions into Java 17 records (section 6).
3. Seal the geometry hierarchy, and introduce the other records. Defer pattern switches until the production release supports them.
4. The package moves in section 3 can proceed independently of steps 2 and 3. Include the JTS implementation,
   top-level `EarthModel`, and horizontal-unit check in the operations move.
   Coordinate the domain move with the proposed axis-to-component mapping.
5. Section 2 records the outcomes of the base-package API review.

## 9. Upgrading to JUnit 6 and modernising the tests

*Added 21 December 2026, based on the source tree at 0ed057a, with build settings and source counts refreshed at b7e4ddf. This section covers all Maven modules because the test
infrastructure belongs in the parent POM. The recommendations are based on source inspection and the JUnit documentation.*

### 9.1 Current situation

| Item | Finding |
|---|---|
| Build | All five modules (`geom`, `json-core`, both Jackson adapters and the opt-in `benchmarks`) declare JUnit 4.13.2 separately, with test scope. The parent pins Surefire 3.6.0. Section 4 describes the build and CI release settings. |
| Size | 244 Java files under `src/test` (198 in `geom`, 17 in `json-core`, 14 in each adapter and 1 in `benchmarks`). 1,520 occurrences of `@Test`, including documentation references; this is a source inventory, not the number of executed tests. |
| Migration hotspots | 89 `@Test` annotations with `expected`, 5 with `timeout` (one combines both), 3 `@RunWith(Parameterized.class)` classes, and 2 `@Ignore` uses. There are also legacy `junit.framework.Assert` imports and one `TestCase` subclass, `TestMultiLineSdoCodec`. No `@Rule` or `@ClassRule` uses were found. |
| Assertions | Mostly ordinary JUnit assertions and a handful of geometry-specific helpers. No Hamcrest matcher assertions or AssertJ dependency. |
| Shared contracts | `json-core` produces a test-jar with 13 GeoJSON specifications. Each Jackson adapter has 13 concrete subclasses and its own mapper factory. The shared specifications must be migrated together with both consumers. |

JUnit 6 supports the oldest CI runtime, Java 17. The resulting tests can serve as
regression coverage during the position/geometry redesign. JUnit 6 also requires Surefire 3.0.0 or newer.

### 9.2 Migration strategy and Maven configuration

**Recommendation:** migrate directly to JUnit Jupiter 6, using the Vintage engine for a short transition. Pin JUnit
6.1.3 as proposed in the December review and retain Surefire 3.6.0 with its unified JUnit Platform provider.
Verify the selected versions in the initial build change. All JUnit dependencies should remain test-scoped, including
those needed by the adapter modules when compiling and executing the shared test-jar.

| Approach | Evaluation |
|---|---|
| Convert the entire suite in one commit | Technically feasible given the small number of runners and absence of rules. The 89 expected-exception tests and numerous message-bearing assertions make a mechanical change hard to review, and a discovery regression could go unnoticed. |
| Use Vintage temporarily, then migrate by package/module | Preferred. First establish a working Platform build with the existing tests, then use small, reviewable conversions. Vintage is deprecated, so remove it at the end of the migration. |
| Migrate to Jupiter 5 first | Adds another dependency upgrade without addressing a compatibility requirement in this project. JDK 17 already meets the JUnit 6 baseline. |

Proposed parent POM additions (merge into the existing `properties`, `dependencyManagement` and existing Surefire configuration):

```xml
<properties>
    <junit.version>6.1.3</junit.version>
</properties>
<dependencyManagement>
    <dependencies>
        <dependency>
            <groupId>org.junit</groupId>
            <artifactId>junit-bom</artifactId>
            <version>${junit.version}</version>
            <type>pom</type>
            <scope>import</scope>
        </dependency>
    </dependencies>
</dependencyManagement>
<build>
    <plugins>
        <plugin>
            <groupId>org.apache.maven.plugins</groupId>
            <artifactId>maven-surefire-plugin</artifactId>
            <version>3.6.0</version>
            <configuration>
                <properties>
                    <configurationParameters>
                        junit.jupiter.params.argumentCountValidation = strict
                    </configurationParameters>
                </properties>
            </configuration>
        </plugin>
    </plugins>
</build>
```

Declare `org.junit.jupiter:junit-jupiter` with `test` scope in the modules, managed by the BOM. It includes the API,
parameterized-test support and engine. Alternatively inherit that dependency from the parent, since every module
uses it. During migration, retain `junit:junit:4.13.2` and add `org.junit.vintage:junit-vintage-engine` with test
scope. The BOM aligns Jupiter, Platform and Vintage versions. Consider an explicit test dependency on
`org.junit.platform:junit-platform-launcher` if needed for version alignment with the chosen Surefire/IDE. The
strict argument-count setting detects accidentally ignored fixture columns. See the [JUnit build guide](https://docs.junit.org/6.1.3/running-tests/build-support.html)
and [Surefire 3.6.0 usage](https://maven.apache.org/surefire-archives/surefire-3.6.0/maven-surefire-plugin/usage.html).

### 9.3 Source migration

| JUnit 4 | Jupiter 6 | GeoLatte considerations |
|---|---|---|
| `org.junit.Test`, `org.junit.Assert`, `junit.framework.Assert` | `org.junit.jupiter.api.Test`, `Assertions` | Move assertion messages from the first to the last argument. Check overloads, especially `assertEquals` on strings, numeric values and arrays. Incorrectly reordered strings can still compile. |
| `@Before`, `@After`, `@BeforeClass` | `@BeforeEach`, `@AfterEach`, `@BeforeAll` | Keep default per-method instances. Static `@BeforeAll` fits dataset loading in `GeodTestRegressionTest` and `SnapBoundTest`. |
| `@Test(expected = X.class)` | `assertThrows(X.class, () -> operation())` | Put setup outside the lambda. Only the operation expected to fail belongs inside it. Inspect the returned exception when its details form part of the contract. Use `assertThrowsExactly` only where exact exception type is required. |
| `@Test(timeout = 5000)` | `@Timeout(5)` | For the four timeout cases in `CircularArcLinearizerIssue171Test` and the one in `TestForIssue171`, consider `threadMode = Timeout.ThreadMode.SEPARATE_THREAD` to preserve the JUnit 4 execution model. Retain the combined timeout and exception assertion. |
| `@Ignore`, `Assume.assumeTrue` | `@Disabled`, `Assumptions.assumeTrue` | Preserve skip reasons and the sample-only reproducibility assertion in `GeodTestRegressionTest`. Review the two disabled codec tests before re-enabling them. |
| `@RunWith(Parameterized.class)` | `@ParameterizedTest` and `@MethodSource` | See 9.4 for the three runners. |
| `extends TestCase` | Ordinary Jupiter class | Remove the inheritance in `TestMultiLineSdoCodec`, replace its assertions and verify both tests execute. |

An IDE's migration inspection or the OpenRewrite JUnit migration recipes can accelerate import, annotation and
assertion rewrites. Assess the generated diff per package and manually review exception boundaries, overloads,
timeouts and fixture lifecycles. Remove unused `public` modifiers on test methods/classes where appropriate.
Keep public shared specifications and their inheritable test methods accessible to the adapter packages.

### 9.4 Opportunities to simplify tests

| Priority | Candidate | Proposed change |
|---|---|---|
| High | `TestByteBufferInvalidCharacters` | One parameterized method taking a character from a typed source, with `assertThrows(NumberFormatException.class, ...)`. Delete the constructor, field, `Object[]` wrappers and redundant `fail`. Include the character's integer value in diagnostics for control characters. Keep the existing character range and exclusions. |
| High | `TestSqlServerCodec`, `TestSqlServerGeographyCodec` | Keep the XML fixtures and their case IDs. Use two parameterized methods for encoding and decoding with a common `@MethodSource`, or consider `@ParameterizedClass` (experimental in 6.1.3) if shared setup for each fixture is worth keeping. Preserve SRID and geometry type assertions for empty geometries, along with the binary representation checks. |
| High | `CodecUnitTestBase` and `WktWkbCodecTestBase` | Replace the four fixture loops with named parameterized invocations per WKT/WKB case. The fixtures now use a typed `CodecTestInput` record. An instance `@MethodSource` for the inherited tests needs `@TestInstance(Lifecycle.PER_CLASS)`, with explicit per-invocation setup for mutable state. A static source with dialect-specific fixture rows is an alternative. Prefer fresh buffers per invocation because they are mutable. Maintain separate encode/decode assertions and filter out only the cases that cannot be encoded as the specified WKT. |
| High | `EmptyGeometryDimensionTest`, `EmptyPositionTest`, `CastBehaviorTest`, `ForceToCrsTest`, position/sequence builder tests | Express repeated cases as tables of dimension, CRS, coordinate class and expected result, using `@MethodSource` with typed records or `@EnumSource` where applicable. These tables also provide a natural place to specify the eight position types under section 6. Keep distinct behavioural cases (e.g. collections containing empty members) explicit. |
| High | `TestSettings` and `TestForIssue67` | The existing JUnit 4 rule restores the SDO point setting after each test. On migration to Jupiter, preserve this isolation and use a system-properties resource lock if the tests run in parallel. |
| Medium | `DecimalDegreeTest` | Use `@CsvSource` for small scalar cases (latitude/longitude text and expected angle). Retain the signed and fractional-second regression cases added for B3. Use a delimiter or quoting that preserves DMS notation literally. |
| Medium | `cga/exact/datasets/*DatasetTest` | Keep `CgaDatasets`, the typed fixture records, exact bit-pattern decoding, independent oracle checks and fixture completeness assertions. Replace the repeated mismatch collection/reporting code with named parameterized rows where the dataset is small, e.g. the 84 cases in `OrientationDatasetTest`. For multiple independent results on one row, `assertAll` can present all failures. |
| Medium | GeoJSON shared specs | Retain the existing test-jar contract architecture, which already isolates Jackson versions. Jupiter supports inherited test methods and tests declared on interface default methods. A possible future simplification is a contract interface per geometry type plus one implementing test class per adapter, but that loses class-per-geometry reporting and targeted test selection unless reorganised with `@Nested`. The current thin adapter classes are cheap, so leave this consolidation until there is a concrete maintenance benefit. Parameterize repeated setting and geometry cases inside the shared specs first. |
| Low | `OverlayPropertyTest`, `BufferPropertyTest`, JTS comparison tests | Keep the seeded random loops initially. Report seed, iteration, input WKT and operation on failure. Use parameterized seeds for separate reproducible runs if helpful. `@RepeatedTest` alone does not provide generation or shrinking. After the Jupiter migration, adopt Hegel for shrinkable geometric properties, preserving validity constraints and independent oracles (section 10). |

For example, the first two methods of `EmptyGeometryDimensionTest` can become one parameterized test with a
source of named geometries (using the existing `crs` and DSL imports):

```java
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.params.provider.Arguments.arguments;

// Inside EmptyGeometryDimensionTest
static Stream<Arguments> emptyGeometries() {
    return Stream.of(
            arguments("point", point(crs)),
            arguments("line string", new LineString<>(crs)),
            arguments("linear ring", new LinearRing<>(crs)),
            arguments("polygon", new Polygon<>(crs)),
            arguments("multi point", multipoint(crs)),
            arguments("multi line string", new MultiLineString<>(crs)),
            arguments("multi polygon", new MultiPolygon<>(crs)),
            arguments("geometry collection", new GeometryCollection<>(crs)));
}

@ParameterizedTest(name = "{0}")
@MethodSource("emptyGeometries")
void emptyGeometryHasDimensionMinusOne(String type, Geometry<?> geometry) {
    assertEquals(-1, geometry.getDimension());
}
```

Each geometry now has its own reported result and the remaining inputs run even if an earlier input fails. For
large datasets, keep the existing loop or partition into bounded groups. `GeodTestRegressionTest` needs particular
care because it supports both the checked-in sample and a much larger external file via `-Dgeodtest.file=...`.
Thousands of individual invocations can add allocation, execution and report overhead. Keep its cross-row
reproducibility hash and category-specific tolerances intact.

### 9.5 Assertions and test design

- Use Jupiter assertions as the standard. AssertJ could improve fluent assertions over collections, but the code
  currently has little need for another library. Prefer `assertIterableEquals`, `assertArrayEquals`,
  `assertInstanceOf` (which returns the typed object) and `assertAll` for related independent checks.
- Rename the overloaded `AssertHelpers.assertEquals` methods to express their semantics, e.g.
  `assertGeometryWithinTolerance(expected, actual, tolerance)` and `assertEnvelopeWithinTolerance(...)`.
  Make the tolerance explicit at new call sites (the current default is 0.05). Use lazy message suppliers for
  expensive WKT formatting. Keep exact coordinate/equality checks, approximate comparisons and topological
  equality distinct. Exact geometry equality checks the CRS, geometry type and position class. Separate assertions can pinpoint which property a codec changed. Never weaken an existing exact or bit-pattern assertion into a
  tolerance check as part of the framework migration.
- Continue using the existing geometry DSL and WKT fixtures for readable inputs. Prefer named local variables or
  records to complicated generic fixture hierarchies. `@Nested` can group genuinely different behaviours within
  large test classes, provided it improves readability and the existing targeted runs are updated as needed.
- Use `@Tag` selectively for long dataset/property tests if a quick developer test run is desirable. Keep the
  complete default CI run. Use `@TempDir` when tests need temporary files.
- Leave execution sequential and the default per-method test lifecycle in place initially. System properties in
  the Oracle codec tests, shared dataset buffers and seeded instance `Random` fields need review before enabling
  concurrency. After isolating shared state, measure elapsed time and report overhead before opting specific
  independent test classes into parallel execution.

### 9.6 Suggested migration order and verification

1. Capture the current per-module Surefire XML reports, including executed, failed, and skipped tests, with
   `mvn clean verify` and `mvn -Pbenchmark -pl benchmarks -am test`. Use JDK 25 with the defaults and repeat on JDKs 17 and 21 with `-Dmaven.compiler.testRelease=17`. The `verify` phase
   allows Maven to build the `json-core` test-jar before its adapter consumers. Use the same JDK and plugin versions
   when comparing individual migration steps. Record known failures separately.
2. Keep the existing Surefire version and import the BOM. Add Jupiter and temporary Vintage dependencies, run the same suite and compare
   executed classes/methods, parameterized case counts and skipped tests. Check that both Jackson adapters execute
   their inherited specs. In particular, guard against empty successful runs of adapter modules. `json-core` itself
   has abstract shared specs, so it needs no artificial standalone tests merely to satisfy a class-count check.
3. Convert the simple tests by package, including helper assertions and expected-exception tests. Then convert the
   parameterized runners, timeout tests, and system-property tests. Convert `json-core` and both adapter modules
   in the same step. Include `benchmarks/src/test/.../ShapesTest.java` in the migration. Run targeted tests after each
   batch, and repeat the full reactor build at module boundaries.
4. Remove JUnit 4 and Vintage from every module when the source tree contains no legacy imports, annotations or
   inheritance. Check test-scope dependency trees for accidental legacy JUnit and incompatible Platform versions.
   Verify the flattened POMs and published runtime dependencies as well as clean builds with the benchmark profile.
5. Modernise fixture loops, assertion helpers and case tables in follow-up commits, keeping the old cases and
   comparing the new invocations to the old fixtures. Counts will legitimately change when loops become invocations.
   Check the fix for the WKT encoding loop and the added regression assertions separately. Rerun the exact and
   geographic datasets, sample GeodTest (and full external dataset when available), JTS differential tests and
   both Jackson contracts. Keep migration and production design changes independently reviewable.
6. Use the resulting Jupiter suite for the regression tests in section 1 and for the position hierarchy changes. Retain the three CI matrix entries while the library supports Java 17.

This review did not execute a migrated suite or change the Maven/test sources. The version combination and code
examples should be verified in the migration commits.

### 9.7 Sources

- [JUnit 6.0 release notes](https://docs.junit.org/6.0.3/release-notes.html) (Java and build-tool requirements).
- [JUnit 6.1.3 release notes](https://docs.junit.org/6.1.3/release-notes.html) (stable release, new extensions and fixes).
- [JUnit 6.1.3 user guide](https://docs.junit.org/6.1.3/_exports/junit-user-guide-6.1.3.html) (migration, parameterized tests, inheritance, lifecycle, assertions, timeouts and concurrency).
- [JUnit Maven build support](https://docs.junit.org/6.1.3/running-tests/build-support.html) (BOM and engines).
- [Surefire 3.6.0 changes](https://maven.apache.org/components/surefire-archives/surefire-3.6.0/maven-surefire-plugin/whats-new-3-6-0.html) (unified Platform provider).

## 10. Property-based testing with Hegel (after JUnit 6)

### 10.1 Evaluation

GeoLatte already does substantial property-based testing. `LineStringSimplicityCasesTest.agreesWithJtsOnRandomLines`
checks 20,000 small-grid lines against JTS. `PredicatesTest` checks 100,000 adversarial orientations across scales,
`OverlayPropertyTest` compares Boolean operations on sets of grid cells, and `BufferPropertyTest` generates several
families of geometries and checks buffer invariants. These tests contain both valuable generators and independent
oracles. They also contain substantial code for drawing random values, controlling iterations and reporting
failures. A failed test can leave the developer with a long line or complicated polygon to reduce manually.

Hegel is a property-based testing framework that brings Hypothesis-style generation and shrinking to Java through
an in-process native engine (`libhegel`, written in Rust). A property is a Java method with Jupiter assertions and
values drawn from Hegel's generators. The engine explores inputs, favours interesting cases, and attempts to reduce
a failure to a smaller input that still falsifies the property. Its example database can re-use previous failures.
The Java API supports dependent draws, composite generators and record-derived generators, all particularly useful
when geometry inputs must satisfy structural constraints. See [How Hegel works](https://hegel.dev/explanation/how-hegel-works)
and the [Java API examples](https://javadoc.io/static/dev.hegel/hegel/0.4.0/dev.hegel/dev/hegel/package-summary.html).

**Recommendation:** adopt Hegel incrementally once section 9 is complete. Begin with two or three inexpensive
properties in `geom`, measure the build and inspect the quality of reduced counterexamples. Retain the explicit
regression tests, exact datasets, GeographicLib data and high-volume stress tests. Hegel can eventually take over
many of the hand-written random loops when the new properties cover their input families, checks and edge cases.

| Aspect | Assessment for GeoLatte |
|---|---|
| Shrinking | The largest potential gain. A line with many vertices may reduce to a tiny self-intersection or repeated vertex, and a polygon intersection may reduce to a few adjacent grid cells. This depends on exposing the actual coordinates and structure to the generator. |
| Generation | Composable generators can build positions, sequences, geometry types, CRS-compatible data and correlated operands. The same generator can support codec, equality and algorithm properties. |
| Reproducibility | Named draws, failure output and example replay reduce the need for seed and iteration bookkeeping. Convert significant counterexamples to ordinary regression tests so they survive changes in generators or Hegel versions. |
| Integration | `@HegelTest` uses Jupiter's extension mechanism. Existing assertion helpers remain useful. Hegel also has a programmatic `Hegel.test(...)` entry point. Confirm compatibility with the actual JUnit 6 and Surefire versions before adopting it since the available Java API documentation describes JUnit 5. |
| Maturity | The project explicitly describes its pre-1.0 API as beta, with potential changes between minor releases. Pin a release and use a small test-only generator library. This keeps future upgrades manageable. |
| Portability | There is a native library in the test JVM. The Java artifacts bundle it for supported platforms. Linux x86-64/arm64 and Apple Silicon macOS are documented targets. Check the chosen Java release's Windows support (the upstream compatibility page and older Java README differ) and Intel macOS availability. |
| Cost | Hegel adds a test dependency, native calls and testing/shrinking time. Existing seeded loops can remain particularly efficient for large stress workloads. Measure actual cases per second and wall-clock time on representative geometry properties. |

### 10.2 Dependency and build integration

The Java project has moved to [`hegeldev/hegel/frontends/java`](https://github.com/hegeldev/hegel/tree/main/frontends/java).
There are two artifacts with the same Java API:

- `dev.hegel:hegel-jna` works from Java 17 and accesses the engine through JNA. Use it for properties shared across the JDK 17, 21 and 25 CI jobs.
- `dev.hegel:hegel` requires Java 22+ and uses the Foreign Function & Memory API. It becomes an option for shared properties if every test JVM meets that minimum.

Select exactly one artifact because both contain the same frontend classes. The engine is bundled, and normal
local/CI use needs no separately installed Python/Hypothesis server or Rust toolchain. See the [Java project README](https://github.com/hegeldev/hegel-java)
and [Hegel platform/version policy](https://hegel.dev/compatibility).

After the JUnit migration, add a test dependency in `geom/pom.xml`, with the Hegel version pinned centrally in the
parent POM. The Java project's release history identifies 0.10.2 as one candidate release. Check Maven Central,
its API and JUnit dependency compatibility at implementation time and select a suitable release then.

```xml
<dependency>
    <groupId>dev.hegel</groupId>
    <artifactId>hegel-jna</artifactId>
    <version>${hegel.version}</version>
    <scope>test</scope>
</dependency>
```

Set `--enable-native-access=ALL-UNNAMED` in the Surefire forked test JVM's `argLine` while the project uses the
classpath, preserving any other JVM arguments and instrumentation. If section 4's JPMS proposal has already been
implemented, configure native access for the actual module(s) doing the native calls. Keep the JUnit BOM in charge
of Jupiter and Platform versions and inspect the dependency tree for mismatches. Hegel belongs only on the test
classpath of modules with properties. If properties are later added to the shared GeoJSON test-jar, both consuming
Jackson modules will need the Hegel test dependency as well.

Start with ordinary `*Test` class names and `@HegelTest` methods so Surefire uses its usual discovery. Run a small
passing property and a deliberately falsifiable property temporarily to verify generation, assertion failure,
shrinking, replay and reporting under JUnit 6 on JDKs 17, 21 and 25. Remove the deliberately failing probe after
verification. The examples below use the documented Java frontend API (including `testCases`, fluent generator
bounds and `composite`). They have been checked against the GeoLatte source and available API documentation, but
have not been compiled or run with Hegel. Recheck the selected release's API during implementation.

### 10.3 Example: shrink a JTS differential test

`LineStringSimplicityCasesTest.agreesWithJtsOnRandomLines()` currently draws a grid size, a vertex count, a
closed/open flag and every coordinate using `Random`. It checks agreement for each line and maintains a counter to
ensure the random suite sees simple and non-simple lines. Here is how an additional property could express the
same small-grid comparison. It retains the existing JTS consecutive-duplicate handling, including the case where
all positions coincide (which is simple according to GeoLatte's `Simplicity` implementation).

```java
import dev.hegel.Generator;
import dev.hegel.HegelTest;
import dev.hegel.TestCase;
import org.geolatte.geom.C2D;
import org.geolatte.geom.LineString;
import org.geolatte.geom.jts.JTS;
import org.locationtech.jts.geom.CoordinateArrays;
import org.locationtech.jts.operation.valid.IsSimpleOp;

import java.util.ArrayList;

import static dev.hegel.Generators.*;
import static org.geolatte.geom.builder.DSL.*;
import static org.geolatte.geom.crs.CoordinateReferenceSystems.PROJECTED_2D_METER;
import static org.junit.jupiter.api.Assertions.assertEquals;

class LineSimplicityPropertyTest {
    @HegelTest(testCases = 1000)
    void agreesWithJtsOnSmallGrid(TestCase tc) {
        int gridSize = tc.draw(integers().min(2).max(7), "gridSize");
        Generator<C2D> vertex = composite(draw -> c(
                draw.draw(integers().min(0).max(gridSize - 1)),
                draw.draw(integers().min(0).max(gridSize - 1))));
        var points = new ArrayList<>(tc.draw(lists(vertex).minSize(2).maxSize(8), "vertices"));
        if (tc.draw(booleans(), "closed")) {
            points.add(points.get(0));
        }
        LineString<C2D> line = linestring(PROJECTED_2D_METER, points.toArray(C2D[]::new));

        var jtsLine = JTS.to(line);
        var deduped = CoordinateArrays.removeRepeatedPoints(jtsLine.getCoordinates());
        boolean expected = deduped.length < 2 || new IsSimpleOp(
                jtsLine.getFactory().createLineString(deduped)).isSimple();
        assertEquals(expected, Simplicity.isSimple(line), line::toString);
    }
}
```

Place the test in `org.geolatte.geom.cga` alongside the existing test. Hegel owns the iteration and generates a
list of vertices that can shrink in both size and coordinate values. For example, a failure involving a
self-intersection in an eight-vertex line could reduce to just four vertices. The exact reduced line depends on
the bug. Keep the named hand-written examples and the old long integer-grid and dense-walk tests during the pilot.
When evaluating replacement, guarantee coverage of simple/non-simple, open/closed and degenerate cases with
explicit fixtures or distinct generator families rather than relying solely on a particular generated distribution.

### 10.4 Example: express overlay in terms of sets

`OverlayPropertyTest.unionsOfGridCellsAreExact()` already has a useful independent model: the expected area of an
operation is the number of cells satisfying the corresponding set operation. The geometry constructors (`cells`)
and the independent set-operation helper (`op`) are reusable. Inside that test class, replace the random input
and iteration machinery with a property such as this one:

```java
// Additional imports: dev.hegel.HegelTest, dev.hegel.TestCase,
// static dev.hegel.Generators.*
@HegelTest(testCases = 200)
void gridCellOverlayMatchesSetOperations(TestCase tc) {
    int n = 7;
    var cellIds = integers().min(0).max(n * n - 1);
    var ca = new HashSet<>(tc.draw(lists(cellIds).maxSize(n * n), "a"));
    var cb = new HashSet<>(tc.draw(lists(cellIds).maxSize(n * n), "b"));
    double ox = tc.draw(booleans(), "translateX") ? 152000 : 0;
    double oy = tc.draw(booleans(), "translateY") ? 212000 : 0;
    Geometry<C2D> a = Overlay.unaryUnion(cells(ca, n, ox, oy));
    Geometry<C2D> b = Overlay.unaryUnion(cells(cb, n, ox, oy));
    assertTrue(Validity.isValid(a), a::toString);
    assertTrue(Validity.isValid(b), b::toString);
    assertEquals(ca.size(), Area.of(a), 0);
    assertEquals(cb.size(), Area.of(b), 0);

    for (Overlay.Operation op : Overlay.Operation.values()) {
        Geometry<C2D> actual = Overlay.overlay(a, b, op);
        assertTrue(Validity.isValid(actual), actual::toString);
        assertEquals(op(ca, cb, op).size(), Area.of(actual), 0, op::toString);
    }
}
```

The lists allow cell IDs to disappear during shrinking, producing simpler cell sets. A set generator is another
option. The example shows the area and validity portion of the old test. Also port its direct-on-collections and
topological identity checks before removing the old loop. Hegel will potentially find sparse, empty, coincident,
and boundary-touching inputs more readily. Keep explicit dense and correlated cell cases to cover interactions
that independent draws rarely produce. The integer-cell model permits exact area comparisons, without introducing
floating-point tolerances.

### 10.5 Example: reusable position generators and exact properties

For the position classes and numerical predicates, a small generator based on integer coordinates is sufficient
to start. Here is a bounded orientation property that requires no BigDecimal arithmetic, seed bookkeeping or
special assertion helper. Put it in `org.geolatte.geom.cga.exact` with imports for `C2D`, `Generator`, `HegelTest`,
`TestCase`, Hegel's `composite`/`integers` and Jupiter's `assertEquals`.

```java
static Generator<C2D> integerPositions() {
    return composite(tc -> new C2D(
            tc.draw(integers().min(-1_000_000).max(1_000_000)),
            tc.draw(integers().min(-1_000_000).max(1_000_000))));
}

@HegelTest(testCases = 1000)
void orientationAgreesWithIntegerDeterminant(TestCase tc) {
    var a = tc.draw(integerPositions(), "a");
    var b = tc.draw(integerPositions(), "b");
    var c = tc.draw(integerPositions(), "c");
    long abx = (long) b.getX() - (long) a.getX();
    long aby = (long) b.getY() - (long) a.getY();
    long acx = (long) c.getX() - (long) a.getX();
    long acy = (long) c.getY() - (long) a.getY();
    int expected = Long.signum(abx * acy - aby * acx);
    assertEquals(expected, Predicates.orientation(a, b, c));
}
```

The coordinate bounds keep the determinant within `long` range. The existing BigDecimal oracle and exact fallback
stress tests are still necessary for much larger scales and arbitrary binary64 coordinates. Extend the generator
with a family for collinear triples (construct the third point along a direction), nearly collinear inputs
(perturb with `Math.nextUp` or `Math.nextDown`), and binary-exponent scaling. Draw the scale, direction, coefficients
and perturbation separately, so shrinking can simplify them. Preserve the existing fallback/path coverage checks
in explicitly targeted tests.

The same idea can simplify geometry constructors and codec round-trip testing: generate a list of positions of
length at least two, construct the `LineString` using its CRS and round-trip it through WKB, checking type, SRID,
coordinate dimension and individual ordinates as well as equality. Repeat for each supported dialect and
position type in domains the codec supports. Hegel's record derivation may become useful when section 6 makes
positions records, with overrides for finite coordinates and valid geographic latitude/longitude ranges. Explicit
composite generators remain appropriate when a value has constraints involving multiple components.

### 10.6 Further candidates and generator design

| Existing tests / area | Property and generation opportunity |
|---|---|
| `PositionTest`, `PositionSequenceBuilderTest`, `NestedPositionSequenceTest` | Generate compatible positions and sequences, including empty sequences and varying partition boundaries. Check order, size, coordinate access, iterator consistency and equality across packed/nested representations. Build on the B4–B7 regressions by checking equality symmetry, transitivity and equal hashes on distinct equal instances. Include signed zero and NaN deliberately where the contract permits them. |
| `cga/exact/ExactSumTest`, `PredicatesTest`, `SegmentIntersectionTest`, `IntervalTest` | Generate lists of numbers, correlated near-cancellation terms, exponents, collinear and intersecting segments. Retain exact or interval oracles. Shrinking can isolate which terms or coordinates cause a numerical failure. |
| `PackedRTreeTest`, `SegmentIndexTest` | Generate collections of bounded boxes/segments and query windows. Compare result sets with a brute-force scan, preserving original identity/index even when geometries repeat. Shrink the number of indexed elements and the query. |
| `BufferPropertyTest` | Draw geometry family, vertices, width, distance, cap and join as individually controllable values. Preserve the current independent distance/area checks and JTS comparisons. Use simpler valid lines/rectangles first, then adapt the dense and wavy geometries. Keep the existing large-offset-curve stress workload. |
| Geographic distance, area and overlay tests | Generate antimeridian crossings, polar positions, near-antipodal pairs, short distances and holes with separate constructors and reference comparisons. Respect the same domain restrictions and tolerances as each operation. Keep the external GeographicLib sample/full dataset and reproducibility hash. |
| WKT/WKB and shared GeoJSON specifications | Generate geometry and CRS together, as well as dimensions, empties and supported settings. Check the appropriate round-trip semantics and separately validate known encoded bytes/text from the existing golden fixtures. Generate malformed WKB/WKT in dedicated negative tests. |

Begin with small factories in the test source tree, e.g. a `GeometryTestGenerators` class for reusable geometry
inputs. Build valid geometries by construction, including closed rings, sufficient distinct vertices and strictly
contained holes. Generate invalid rings, self-intersecting polygons and unsupported ordinates as intentional
separate properties. For valid polygons with holes, simple rectangles with positive widths and explicit margins
are a good starting point. For complex cases use independent validators (e.g. JTS where its semantics agree with
GeoLatte) and `tc.assume(...)` sparingly. Filtering on the operation under test would hide its bugs. If too many
inputs are discarded, revise the generator rather than suppressing Hegel's health check.

Avoid adapting the existing public `org.geolatte.geom.generator` APIs by drawing only a seed and passing it to
`new Random(seed)`. That gives Hegel control of the seed but little ability to simplify the resulting geometry.
Reuse deterministic construction helpers and draw the vertices, lengths and branching choices through Hegel.
The production generators remain useful for library users and for intentional random stress tests. Hegel's
`Generator` is a test concern and should stay in test sources. Construct mutable buffers, builders and mapper
state afresh inside each property invocation so both generation and replay see equivalent initial state.

### 10.7 Reproducible operation and rollout

1. Finish section 9, including removal of Vintage and validation of the shared Jackson contracts. Add Hegel in
   a separate build change and verify regular Jupiter and Hegel tests are discovered by the same Surefire runs.
   If `@HegelTest` has an extension incompatibility with Jupiter 6, investigate the selected frontend version.
   Its programmatic `Hegel.test(tc -> { ... })` inside an ordinary `@Test` is an alternative to test discovery via
   the annotation, provided it works with the pinned versions.
2. Pilot the line-simplicity, grid-cell overlay and bounded determinant properties. Initially run alongside the
   old tests. Starting case budgets of 100–1,000 per property are reasonable for small inputs, with larger
   expensive geometry tests measured individually. A count of generated inputs is not a coverage guarantee.
3. Use Hegel's CI settings (documented deterministic generation with no persistent local example database) for
   repeatable builds, and local development settings to explore new inputs and reuse failures. Verify that the
   chosen release detects CI as expected. Add the example database directory to `.gitignore` when introducing
   the dependency. Keep the test name, generated input description, seed or reproduction data in failure reports.
   Use Hegel's replay facility as documented for the pinned release. Blob/seed reproduction may depend on engine
   version, generator code and draw order. Copy a reduced failing geometry into an ordinary regression test before
   changing the property or upgrading Hegel. Preserve exact coordinates or bit patterns as needed.
4. Add wider properties using more generator families from 10.6. For slower cases, consider a separate extended
   run with increased case budgets and varied seeds, leaving a bounded property run in ordinary CI. Report observed
   runtimes and coverage of important geometry families. Run scheduled larger budgets only if the corresponding
   workload is useful. The documented `Settings`/`@HegelTest` API supports configuring case counts and seeds.
5. Retire a hand-written random loop only after checking that the corresponding property retains its oracle,
   input families and coverage of algorithm-specific conditions. Keep the fixed high-volume numerical and
   performance-sensitive stress workloads where they serve a different purpose. A property failure found while
   evaluating Hegel should become a regression case for the actual bug.

### 10.8 Sources

- [Hegel Java repository and artifact information](https://github.com/hegeldev/hegel-java) and [current monorepo](https://github.com/hegeldev/hegel).
- [Hegel Java API guide (0.4.0)](https://javadoc.io/static/dev.hegel/hegel/0.4.0/dev.hegel/dev/hegel/package-summary.html) (generator combinators, test annotations, settings and control functions).
- [Hegel Java generator types](https://javadoc.io/static/dev.hegel/hegel/0.4.0/dev.hegel/dev/hegel/generators/package-summary.html).
- [How Hegel works](https://hegel.dev/explanation/how-hegel-works) and [Why Hegel?](https://hegel.dev/explanation/why-hegel) (engine, shrinking and example database).
- [Hegel compatibility policy](https://hegel.dev/compatibility) (beta status, versioning and native platforms).

## 11. Review of the geom subpackages

The package names below are relative to `org.geolatte.geom`. Findings in this section come from source inspection at
`b7e4ddf`. Named tests identify existing coverage or places to add a case. Sections 1–8 cover the twentieth
package, the root itself.

### 11.1 Geometry construction and interoperability

| Package | Finding | Consequence for 2.0 |
|---|---|---|
| `builder` | `DSL` has two construction paths. A CRS argument builds a geometry immediately. A token such as `ring(P...)` acquires its CRS from the enclosing call. The three-ordinate factories distinguish height (`c`, `g`) from measure (`cM`, `gM`). | When implementing P1, compile representative nested calls from `DslTest`, including measured rings and empty members. A change to overload resolution can break callers even when the resulting geometries would be identical. |
| `generator` | These are production APIs. For example, `Choice(List<T>, Random)` supports repeatable draws but retains the caller's list. Clearing it after construction leads to `nextInt(0)` on the next draw. | Decide whether a choice represents a snapshot or a live list, and specify how empty input is handled. Cover seeded selection and list mutation in `GeneratorsTest` before changing the constructor. The section 10 generators serve a separate test-only purpose. |
| `jts` | `PositionSequenceCoordinateSequence` initially reads an immutable GeoLatte sequence. Its first `setOrdinate` copies all ordinates into private storage. Its `copy()` must work both before and after that transition. | The section 2 factory redesign must preserve dimension and measure count, especially the distinction between XYZ and XYM. Exercise both copy paths in `PositionSequenceCoordinateSequenceTest`, including a write to M and a check that the source geometry retains its value. |

### 11.2 Geometry algorithms and indexes

| Package | Finding | Consequence for 2.0 |
|---|---|---|
| `cga` | `Overlay`, `Relate`, `Buffer` and their helpers implement planar operations behind the projected API. `Grid` and `SnapRounder` make precision a part of overlay behaviour. | Section 3 records the decision to move the public segment API here. Keep algorithm changes separate so that `OverlayPropertyTest` can still compare results with its independent grid-cell model and `LineStringSimplicityCasesTest` with JTS. |
| `cga.exact` | Filtered predicates, constructions and sums answer different questions. An orientation sign, a rounded intersection coordinate and a length sum each have a different correctness criterion. | Preserve the corresponding oracles when changing coordinate access. Use `OrientationDatasetTest`, `SegmentIntersectionDatasetTest` and `LengthSumDatasetTest` alongside the ordinary geometry tests. Agreement on the final geometry alone can hide a changed rounding decision. See [exact CGA](exact-cga.md). |
| `cga.geographic` | The overlay selects edges on the exact arrangement before rounding the selected result. Moving rounding earlier changes which edges can survive. The proposed user-selectable fixed grid is a further design step. | Keep `GeographicSelectionTest`, `GeographicSnapRounderTest` and `GeographicOverlayTest` at their respective levels. Use the implemented ordering when extending the API to a fixed grid. See [geographic overlay](geographic-overlay.md) and the [fixed-grid proposal](geographic-fixed-grid.md). |
| `cga.geographic.exact` | `EllipsoidPredicates` decides relations on great elliptic arcs, `EllipsoidConstructions` rounds crossing positions, and `LonLatGrid` and `SnapPredicates` implement grid decisions. These operate on the geographic representation, including `NVector`. | Moving the position hierarchy should leave these numerical inputs and their rounding rules intact. Run the predicate, construction and snap-predicate tests independently. Preserve the derivations alongside changes to the kernel. See the [geographic kernel](geographic-kernel.md). |
| `geodesic` | The package vendors GeographicLib-Java 2.1 with documented changes to transcendental functions, angle conversion and temporary storage. It is explicitly internal despite having public classes. | Preserve the upstream diff and licence when updating it. Use `VendoringTest` and `GeodTestRegressionTest` to check provenance and numerical results. Keep this package internal when deciding JPMS exports. See its [package documentation](../geom/src/main/java/org/geolatte/geom/geodesic/package-info.java). |
| `curve` | B12 fixed. `MortonContext` checks depths 0 through 31 and the resolution of both axes. Morton encoding and decoding use the same quadtree splits. | Rebuild stored keys when upgrading. Regression tests cover the root, deep grids, split ownership, outer edges, invalid contexts, empty inputs and malformed codes. |
| `index` | `PackedRTree` bulk-loads immutable 2D bounds and treats contact at an edge or corner as an intersection. Its public builder accepts numeric bounds independently of any geometry or CRS. | The numeric query API already uses horizontal bounds. For any geometry convenience overload, compare results with the existing numeric path in `PackedRTreeTest`, including point-sized bounds, duplicates and corner contact. |

### 11.3 Reference systems and transformations

| Package | Finding | Consequence for 2.0 |
|---|---|---|
| `crs` | Combining axes in `CompoundCoordinateReferenceSystem` requires a cast to the requested position type. A horizontal CRS with an added height or measure may retain its horizontal EPSG code. The code alone cannot select the correct position factory. | Carry the complete axis layout through the P1 migration. Test XY, XYZ, XYM and XYZM variants of the same horizontal CRS through registry lookup, construction and decoding. The eight built-in factories are consolidated. Factory support for standalone `V` and `M` remains open. |
| `crs.trans` | B13 fixed. `EnvelopeTransform.forward` and `reverse` enclose all four transformed corners. | This bounds the entire rectangle for affine transforms. Nonlinear projections can have extrema between the corners. |
| `crs.trans.projections` | `Projections.buildFrom` dispatches by method code **or** case-insensitive name. It selects Lambert Conformal Conic 2SP for 9802, selects Pseudo-Mercator for 1024 or the name `Mercator_1SP`, and accepts explicit `Projection.NOOP`. A conflicting name and code goes to the first matching branch. | Define precedence for conflicting metadata and verify which Mercator definitions the implementation supports. Add dispatch cases alongside `LambertCC2SPTest` and `PseudoMercatorTest`. Forward/reverse tests on a directly constructed projection cannot catch selection of the wrong method. |

### 11.4 Text, binary and database codecs

| Package | Finding | Consequence for 2.0 |
|---|---|---|
| `codec` | `Wkt` and `Wkb` select dialect-specific readers and writers. Shared parsers and visitors operate across SFA, PostGIS and other formats. Moving `ByteBuffer` changes the public binary codec API as well as implementation imports. | Inventory caller-visible signatures before the move and record replacements in the migration guide. Retain dialect fixtures for encoded bytes, dimension flags, SRID and empties. A successful round trip can conceal matching errors in a reader and writer. |
| `codec.support` | The holders and `GeometryBuilder` delay typed geometry construction until a CRS is available. Both the WKT/WKB parsers and `json-core`'s `GeoJsonGeometryReader` import this package. | Treat a visibility or signature change as a cross-artifact change. Build both Jackson adapters against the resulting core and exercise empty collections and measured coordinates through their shared specifications. |
| `codec.db` | The generic `Encoder<N>` and `Decoder<N>` each expose an `accepts` method in addition to conversion. A caller selecting a converter through this interface can therefore behave differently from a caller invoking the concrete converter directly. | Specify what acceptance guarantees for each implementation. Include dispatch through the interfaces in database adapter tests, particularly the DB2 case below. |
| `codec.db.db2` | B11 and B14 fixed. The encoder checks geometry types and the decoder uses the configured SRID when the CLOB has no explicit prefix. | The adapter tests exercise interface-based acceptance, malformed short text, and WKT with explicit and fallback SRIDs. |
| `codec.db.oracle` | SDO conversion spans JDBC object construction (`SQLTypeFactory`), element metadata (`ElemInfo`, `SDOGType`) and curved-element linearization. A fully decoded geometry loses information about how an SDO element was represented. | Preserve independent SDO ordinate and element-info fixtures alongside geometry comparisons. When replacing sequence visitors, exercise compound elements and LRS measure placement through the encoder and decoder. Use `SDOElemInfoSpecTest`, `SDOGTypeTest` and the per-geometry SDO tests. |
| `codec.db.sqlserver` | Geometry and geography have distinct entry points over the native representation. Geography stores latitude before longitude. Figures and shapes identify ranges within shared point arrays. | Preserve both entry points. Use an asymmetric longitude/latitude pair and known native bytes to detect an axis swap. Keep empty-child and multipart cases in `TestSqlServerCodecEdgeCases` alongside `TestSqlServerGeographyCodec` when changing collection storage. |

### 11.5 Order of work across packages

1. The Db2 acceptance and prefix fixes and the Morton depth fix are complete.
   Resolve the bounding guarantee for transformed envelopes before merging the two envelope types.
2. Migrate position types through CRS construction, the DSL, the JTS adapter and codec materialization together.
   Verify the independently versioned GeoJSON consumer before changing access to `codec.support`.
3. Re-run the planar, geographic and geodesic reference suites after the model changes. Retain the Java 17 production
   release throughout these steps. None of the package findings requires a higher runtime baseline.
