# Package review of the `geolatte-geom` library

*A review of the `geom` module as input for the design of 2.0. It began on 18 November 2026 as a review of the base
package on branch `2.0`. This version, of 23 December 2026 at `c515958`, keeps only the work that remains: the bugs
found by the review (B1–B22) are fixed, the base-package cleanup is done, and positions store their ordinates in
fields. [`migration.md`](migration.md) records the resulting API changes. Later sections give their own review
baselines.*

Paths below are relative to `geom/src/main/java/org/geolatte/geom/`, and package names to `org.geolatte.geom`.
The `geom` module has 19 production subpackages besides the root.

Related documents:

- [Version 2 design decisions](design-decisions-version-2.md) records the adopted coordinate and equality contracts.
- [`migration.md`](migration.md): the API changes of 2.0 so far; the changes proposed here belong there too.
- [`geographic-operations.md`](geographic-operations.md): its `P extends G2D` bounds change if decision P1 is confirmed (section 3).
- [`exact-cga.md`](exact-cga.md): the exact operations that the default `ProjectedGeometryOperations` uses.

## 1. Proposed package structure

*Revised 23 December 2026 at `c515958`. This revision adds the layering, moves the operation value types into the
operations API so that the algorithm packages need no export, and supersedes two earlier entries: the move of the
segment types to `cga`, and the extraction of `EarthModel` to `cga.geographic`.*

**Recommendation.** Keep `org.geolatte.geom` as the public entry point for geometry values, construction,
and equality. Group positions, their factories, and their sequences in `org.geolatte.geom.position`.
Make `org.geolatte.geom.operations` the complete public API for computing with geometries: the operation
interfaces, their factory, and every type that appears in their signatures. Treat `cga`, `cga.exact`,
`cga.geographic`, `cga.geographic.exact`, and `geodesic` as implementation packages and stop exporting them.
Keep formats in `codec` and JTS interoperability in `jts`. Retain the current Maven artifacts.

### Layers

The packages form four layers. A package may depend on its own layer and the layers below it.

| Layer | Packages | Contents |
|---|---|---|
| 1 | `position`, `crs`, `crs.trans`, `crs.trans.projections` | Positions, sequences, units, coordinate domains, reference systems, transformations |
| 2 | `org.geolatte.geom` | Geometries, `Envelope`, `Box`, equality, visitors, segments, features |
| 3 | `operations` | Operation interfaces and the value types in their signatures |
| 4 | `cga.*`, `geodesic`, `codec.*`, `curve`, `index`, `jts`, `builder`, `generator` | Algorithms, formats, adapters, construction helpers |

Measured at `c515958`, the position family imports only `crs` (units and the CRS type), and `crs` imports
positions. That cycle is inherent, since a CRS is typed by its position class, so both sit in layer 1. Three
other imports from `crs` into the root keep layer 1 from standing alone today:

| Import | Change |
|---|---|
| `DecimalDegree.secondsToRadians` in `CoordinateFrameRotation` and `PositionVectorTransformation` | Move `DecimalDegree` to `position`. It parses and formats `G2D` values and has no other user in the library. |
| `Envelope` in `crs.trans.EnvelopeTransform` | Move `EnvelopeTransform` to the root, next to `Envelope`. It depends on `TransformOperation` and belongs to layer 2. |
| `Linear` in `CartesianCoordinateSystem2D` | Delete the import. It is unused. |

Four upward references remain, each from one named class. Keep them explicit and allow no others.

| From | To | Reason |
|---|---|---|
| `Geometry` | `codec.Wkt`, `codec.Wkb`, `codec.WkbEncoder` | `toString()` produces WKT and Java serialization uses EWKB. |
| `crs.CrsRegistry` | `codec.CrsWktDecoder` | The registry reads CRS definitions from WKT. |
| `LineString.isRing`, `LineSegment` | `cga.Simplicity`, `cga.exact.Predicates`, `cga.exact.Constructions` | The XY simplicity test and the segment intersection methods use the exact kernel. |
| `operations.GeometryOperations` | The three default implementations in `cga` and `cga.geographic` | The factory returns the default implementations. |

Add a test that fails on any other upward import. ArchUnit expresses this rule directly, and a `jdeps` check
in the build is an alternative with no new dependency.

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
  Replace the static `CoordinateDomain.of(PositionFactory)` with an accessor on `PositionFactory`, so that `crs`
  does not inspect factories. A CRS-aware factory, its positions, and its sequences share one immutable domain.
  Standalone positions can use a default domain, as `new G2D(lon, lat)` does for degrees. Position equality
  accounts for the units of every stored axis. See the [version 2 design decisions](design-decisions-version-2.md).
- **Geometries.** Keep the concrete geometries, `GeometryVisitor`, `GeometryEquality`, `Complex`, `Envelope`,
  and `Box` together in `geom`. Sealing public types and changing position inheritance are separate
  compatibility decisions. Today a caller with a `Point<C3D>` can use `point.as(C2D.class)`. Section 3
  weighs whether that call should keep working (decision P1).
- **Segments.** Keep `LineSegment`, `LineSegments`, `SegmentIntersection`, and `SegmentIntersectionResult` in
  `geom`. `LineSegment` and `LineSegments` are 1.x API in this package, so their callers need no import change.
- **Operations.** Put the three operation interfaces, their factory, and the parameter and result types of
  their methods in `operations`. The interfaces contain no algorithm code. The algorithms in `cga` use the
  same value types, for example `Grid` and `EarthModel`, and depend on `operations` for them.

### Which moves are worth making?

| Types | Recommendation for 2.0 | Reason |
|---|---|---|
| `Position`, the eight Cartesian and geographic layouts, `M`, `V`, `Measured`, `Positions`, `PositionType`, `PositionFactory`, `PositionSequence`, `PositionSequenceBuilder`, `PositionSequenceBuilders`, `DecimalDegree` | **Proposed.** Move to `org.geolatte.geom.position` together with the package-private factories, sequence implementations, builder, and iterator. This move does not depend on decision P1 (section 3). | These types construct, store, and traverse positions. In this repository 175 files import a position type by name and 121 more through a wildcard. P1 would change bounds, and this move changes imports. Either can be made first. |
| `GeometryOperations`, `ProjectedGeometryOperations`, `GeographicGeometryOperations`, `MeasureGeometryOperations` | **Decided, implementation pending.** Move the factory and all three interfaces to `org.geolatte.geom.operations`. | Callers can obtain and use projected, geographic, and measure operations through one package. |
| `Grid`, `BufferParameters`, `IntersectionMatrix`, `Location` | **Proposed.** Move from `cga` to `operations`. | They are parameters and results of the operation interfaces. See [the operations API](#the-operations-api). |
| `GeographicGeometryOperations.EarthModel` | **Proposed, supersedes the move to `cga.geographic`.** Extract as the top-level enum `org.geolatte.geom.operations.EarthModel`. | Five algorithm classes import it from the interface today. As a top-level type in `operations` it is public API and the algorithms depend on it from above. |
| `DefaultProjectedGeometryOperations`, `DefaultMeasureGeometryOperations`, `MeasureInterpolatingVisitor` | **Proposed.** Move to `cga`. Remove the `Default` constants from the interfaces. | They dispatch to the algorithms. Callers obtain them from `GeometryOperations`. Constructing or extending them directly is no longer supported. |
| `DefaultGeographicGeometryOperations` | **Proposed.** Move to `cga.geographic`. | As above. |
| `JTSGeometryOperations` | Move to `org.geolatte.geom.jts` as part of the operations move. Keep JTS optional. | This puts the explicitly selected JTS implementation alongside its adapter. |
| `ByteBuffer`, `ByteOrder`, `BufferAccessException` | Move together to `org.geolatte.geom.codec` in one public API change. | The buffer and byte order appear in WKB signatures. Callers can also catch the buffer exception. Preserve byte order, buffer position, hex parsing, and exception behavior. Consumers must update imports and recompile. |
| `CoordinateDomain`, `CartesianCoordinateDomain`, `GeographicCoordinateDomain` | Move together to `org.geolatte.geom.crs`. Make the immutable base type public and keep both implementations package-private. | The coordinate system interprets its axes once. Factories, positions, and sequences can then use the same domain for validation and unit compatibility. |
| `LineSegment`, `LineSegments`, `SegmentIntersection`, `SegmentIntersectionResult` | **Supersedes the decision to move them to `cga`.** Keep all four in `org.geolatte.geom`. | A public type cannot live in a package that is not exported. Staying in the root also preserves the 1.x imports. `cga.exact.Constructions` continues to accept segments and return a `SegmentIntersectionResult`. |
| `EnvelopeTransform` | Move from `crs.trans` to `org.geolatte.geom`. | See [Layers](#layers). |
| `Feature`, `FeatureCollection` | Keep the interfaces in `geom`. Keep `GeoJsonFeature`, readers, and writers in `json-core`. | Features expose geometry, ID, properties, and bounds. A caller implementing a feature can do so with the geometry artifact alone. Moving the interfaces into the independently versioned GeoJSON artifact would change that dependency. |

### The operations API

At `c515958` a caller reaches the following capabilities only through classes in `cga` or `cga.geographic`.
Each needs a home in `operations` before those packages stop being exported.

| Capability | Today | In `operations` |
|---|---|---|
| DE-9IM matrix of two projected geometries | `cga.Relate.relate` | `ProjectedGeometryOperations.relate`, as the geographic interface already has |
| One geometry tested against many | `cga.PreparedRelate` | `PreparedGeometry`, from `ProjectedGeometryOperations.prepare` |
| Location of a point in a geometry | `cga.PointLocator` | `PreparedGeometry.locate` |
| Reason and location of invalidity | `cga.Validity.of`, `cga.geographic.GeographicValidity.of` | `ValidityReport`, from `validity` on both interfaces |
| Simplification, optionally preserving topology | `cga.DouglasPeucker` | `simplify` and `simplifyPreservingTopology` |
| Delaunay triangulation and Voronoi diagram | `cga.DelaunayTriangulation`, `cga.VoronoiDiagram` | `Triangulation` and `VoronoiDiagram`, from `delaunayTriangulation` and `voronoiDiagram` |
| Orientation of three positions and of a ring | `cga.NumericalMethods` (1.x API) | `orientation` and `isCounterClockwise`, with the enum `Orientation` |
| Circle through three positions, linearized arcs | `cga.Circle`, `cga.CircularArcLinearizer` (1.x API) | `Circle`, from `circleThrough`, and `linearizeArc` |
| Centroid of a point or line geometry | `cga.Centroid.of` | Widen `centroid` from polygonal geometries to any geometry |

The following stay internal without a replacement. Adding an export later is a compatible change, and removing
one is not, so 2.0 starts with the smaller API.

- `Overlay.overlay(a, b, Operation)`: the four named set operations cover it.
- `DouglasPeucker.keptPositions` and the `PositionSequence` overload of `simplify`.
- `NumericalMethods.determinant`, `crossProduct`, and `TwoSum`.
- `GeodesicDensifier.maxSeparation` and `maxEdgeLength`.
- `Area.fast` and `Length.fast`: `area` and `length` on the interface already return these.
- `NVector` and all of `cga.exact` and `cga.geographic.exact`. The migration guide currently lists these
  packages as new API. Withdraw that listing before 2.0 is released.

**Value types.** `operations` holds these public types in addition to the three interfaces and the factory:

| Type | Kind | Origin |
|---|---|---|
| `Grid` | final class | `cga.Grid`, reduced to a value. See below. |
| `BufferParameters`, with `EndCap` and `Join` | final class | `cga.BufferParameters`, unchanged |
| `IntersectionMatrix` | final class | `cga.IntersectionMatrix`, unchanged |
| `Location` | enum | `cga.Location`, unchanged |
| `EarthModel` | enum | nested in `GeographicGeometryOperations` |
| `EdgeModel`, `Precision` | nested in `GeographicGeometryOperations` | unchanged; no algorithm class uses them |
| `ValidityProblem` | enum | merges `Validity.Problem` and `GeographicValidity.Problem` |
| `ValidityReport<H>` | record | replaces the instances of `Validity` and `GeographicValidity` |
| `Orientation` | enum | replaces `NumericalMethods.Orientation` |
| `Circle` | record | `cga.Circle` |
| `PreparedGeometry<P>`, `Triangulation<P>`, `VoronoiDiagram<P>` | interfaces | implemented by the classes in `cga` |

`Grid` needs the most work. Today it is an abstract class whose package-private methods (`roundCrossing`,
`intersects`, `compareAlong`, `boxHalfWidth`, `checkRange`) are the snap-rounding kernel, and its fixed
implementation holds a `cga.exact.GridCell`. Split it. The public `Grid` keeps the factories `fixed` and
`ofScale`, the double grid, `isFixed()`, `cellSize()`, `round(double)`, equality, and `toString()`. The kernel
methods move to a package-private class in `cga` that is created from a `Grid`. `Grid.round` must then round
without `GridCell`. Verify with the existing fixed-grid datasets that it returns the same doubles as
`GridCell` does today.

**New types.** The bounds below use today's position classes. If decision P1 is confirmed (section 3) they become `Cartesian` and
`Geographic`, in the same mechanical pass as the existing bounds. The additions do not wait for that decision.

```java
public enum ValidityProblem {
    NONE, INVALID_COORDINATE, ANTIPODAL_EDGE /* geographic only */, TOO_FEW_POINTS, RING_NOT_CLOSED,
    RING_SELF_INTERSECTION, SELF_INTERSECTION, HOLE_OUTSIDE_SHELL, NESTED_HOLES, NESTED_SHELLS,
    DISCONNECTED_INTERIOR
}

/** H is C2D for projected and G2D for geographic geometries. The location is an empty position when valid. */
public record ValidityReport<H extends Position>(ValidityProblem problem, H location) {
    public boolean isValid() { return problem == ValidityProblem.NONE; }
}

public interface PreparedGeometry<P extends C2D> {
    Geometry<P> getGeometry();
    IntersectionMatrix relate(Geometry<P> other);
    boolean relates(Geometry<P> other, String matrix);
    boolean intersects(Geometry<P> other);   // and touches, crosses, contains, overlaps, within, disjoint,
                                             // equalsTopologically, covers, coveredBy
    Location locate(C2D position);
    Location locate(double x, double y);
}

public interface Triangulation<P extends C2D> {
    List<P> getVertices();
    int getNumTriangles();
    int[] getTriangleIndices();
    int[] getEdgeIndices();
    GeometryCollection<P> getTriangles();
    MultiLineString<P> getEdges();
    VoronoiDiagram<P> voronoiDiagram(Envelope<P> clip);
}

public interface VoronoiDiagram<P extends C2D> {
    List<P> getSites();
    List<Polygon<P>> getCells();
    GeometryCollection<P> getDiagram();
}

public enum Orientation { CLOCKWISE, COUNTERCLOCKWISE, COLLINEAR }

public record Circle(double x, double y, double radius) { }
```

The empty location follows the library's convention of an empty position in place of `null` or `Optional`.
`PreparedGeometry` builds the relate index and the point locator on first use, so a caller that only locates
points pays for one of them. The existing classes accept `Geometry<?>` and any `Position`. The interface
methods take the bounds of the interface they belong to.

**Additions to `ProjectedGeometryOperations`.**

```java
<P extends C2D> IntersectionMatrix relate(Geometry<P> geometry, Geometry<P> other);
<P extends C2D> PreparedGeometry<P> prepare(Geometry<P> geometry);
<P extends C2D> ValidityReport<C2D> validity(Geometry<P> geometry);
<P extends C2D, G extends Geometry<P>> G simplify(G geometry, double tolerance);
<P extends C2D, G extends Geometry<P>> G simplifyPreservingTopology(G geometry, double tolerance);
<P extends C2D> Triangulation<P> delaunayTriangulation(Geometry<P> sites);
<P extends C2D> VoronoiDiagram<P> voronoiDiagram(Geometry<P> sites);
<P extends C2D> VoronoiDiagram<P> voronoiDiagram(Geometry<P> sites, Envelope<P> clip);
<P extends C2D> Orientation orientation(P p0, P p1, P p2);
<P extends C2D> boolean isCounterClockwise(LinearRing<P> ring);
<P extends C2D> Circle circleThrough(P p0, P p1, P p2);
<P extends C2D> PositionSequence<P> linearizeArc(P p0, P p1, P p2, double threshold);
<P extends C2D> Point<P> centroid(Geometry<P> geometry);            // widened from Polygonal
```

**Addition to `GeographicGeometryOperations`.**

```java
<P extends G2D> ValidityReport<G2D> validity(Geometry<P> geometry);
```

`isValid` stays on both interfaces and can become a default method that returns `validity(geometry).isValid()`.
Prepared relate, point location, simplification, and triangulation exist only for projected geometries today,
so the geographic interface gains nothing else.

**Default methods.** The interfaces must not call algorithm classes. A default method remains only where the
other methods of the same interface express it.

| Interface | Stay default | Become abstract |
|---|---|---|
| `ProjectedGeometryOperations` | `relates`, as `relate(...).matches(matrix)`; `isValid` | The `buffer` overloads with parameters or a grid, `unaryUnion`, the five overlay overloads with a grid, `reducePrecision`, `exactLength`, `exactArea`, `perimeter`, `exactPerimeter`, `pointOnSurface` |
| `GeographicGeometryOperations` | Every overload that only supplies `EarthModel.SPHEROID` or default buffer parameters; `relates`; `isValid` | `length` and `perimeter` with a model, `distance` between points with a model, `densifyGeodesic`, `reverse`, `fromPostGisOrientation` |

An implementation that does not provide one of these itself delegates to the instance returned by
`GeometryOperations`. `JTSGeometryOperations` already overrides most of the list. It does this for the remainder
and for the additions above.

### What the build exports

Today the artifact has only an `Automatic-Module-Name`. A module descriptor (`module-info.java`, with
`requires static` for the optional JTS dependency) can state the public API. With the API above it reads as
follows.

| Status | Packages |
|---|---|
| Exported | `org.geolatte.geom`, `position`, `crs`, `crs.trans`, `crs.trans.projections`, `operations`, `codec`, `codec.db`, `codec.db.db2`, `codec.db.oracle`, `codec.db.sqlserver`, `jts`, `builder`, `generator`, `curve`, `index` |
| Exported to the GeoJSON core module only | `codec.support` |
| Not exported | `cga`, `cga.exact`, `cga.geographic`, `cga.geographic.exact`, `geodesic` |

A module descriptor restricts only consumers on the module path. A consumer on the class path can still import
every public class. Support the descriptor with three further measures:

1. State in each `package-info.java` of the five packages that the package is internal and can change in any
   release. `geodesic` already says so.
2. Exclude the five packages from the published Javadoc.
3. Exclude them from any binary-compatibility check that is added for 2.x.

**Open decision.** Renaming the five packages under `org.geolatte.geom.internal` would make their status
visible in every import, including on the class path. It touches 94 production files and their tests, and
changes the package names used throughout [`exact-cga.md`](exact-cga.md) and the geographic design documents.
The recommendation is to keep the names and rely on the three measures above.

Within the artifact, code can use the internal packages freely. The Oracle and SQL Server codecs keep calling
`CircularArcLinearizer`, `NumericalMethods.isCounterClockwise`, and `Validity.isValid`. Tests of the `geom`
module are unaffected. The benchmarks module imports algorithm classes such as `Relate`, `Overlay`, and `EllipsoidPredicates` directly.
It keeps working on the class path, and needs `--add-exports` if it is ever run on the module path.

### Preparing the position package move

Introduce the following operations while the classes are still in `geom`, then move the family once geometry
code uses only the public position API. Positions store their ordinates in fields and are still constructed from packed storage through a
package-private constructor, which is the reason given above for moving the family as a whole.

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

Publish the import changes of all moves in machine-readable form with the migration guide, for example as a
list of OpenRewrite `ChangeType` entries, so that callers can apply them mechanically.

**Open compatibility decision.** Direct Java serialization of a position sequence records concrete sequence
and factory class names. Decide whether 2.0 must read these streams under their old names. If so, verify the
compatibility mechanism against pre-move fixtures. If support is dropped, document it in the migration guide.
Geometry serialization has its own EWKB proxy and fixtures, including custom CRSs, and needs a separate
compatibility check.

### Order and verification

1. **Layer 1 imports.** Delete the unused `Linear` import and move `EnvelopeTransform`. `DecimalDegree` moves
   with the position family.
2. **Operations package.** Move the interfaces and the factory, extract `EarthModel`, and move
   `JTSGeometryOperations`. Introduce `Positions.requireSameHorizontalUnits(crs, position)` before relocating
   `measureAt`, so that this step does not depend on the position and coordinate domain moves. An earlier
   probe in a temporary source tree based on `313b3a9` compiled the interface and JTS moves with
   `javac --release 17` and passed all 88 tests in the projected, geographic, measure, and JTS operation
   suites. That probe placed `EarthModel` in `cga.geographic` and the default implementations in `operations`,
   so repeat it for the layout above.
3. **Value types.** Move `BufferParameters`, `IntersectionMatrix`, and `Location`, then split `Grid`.
4. **API additions.** Add the new types and methods, then move the default method bodies into the default
   implementations and move those into `cga` and `cga.geographic`.
5. **Callers.** Change the manual, the migration guide, and the tests of the public behaviour to use
   `operations` only. Tests of the algorithms themselves keep using the internal classes.
6. **Exports.** Add the module descriptor and the layering test.

Steps 2 to 6 are independent of the position move and the buffer move to `codec`.

For the JTS move, check package dependencies with `jdeps`, run the adapter tests with JTS present, and exercise
default geometry operations without JTS on the runtime classpath. For the WKB move, check the dialect byte fixtures
and the legacy EWKB-only and custom-CRS object streams. A separate compilation probe confirmed package access for
the three buffer types in `codec`. Build the GeoJSON modules and the opt-in benchmarks against
the changed signatures. For the domain move, verify a latitude-first CRS with different longitude and latitude
units, equality for Z and M units, and reuse of the factory's domain across positions. Check directly serialized
position sequences as well, since their factories can carry a domain under its original class name.

For the API additions, compare each new method with the internal class it replaces on the existing test
inputs: `RelateTest` for `relate` and `PreparedGeometry`, the validity tests for both `ValidityReport`
variants, and the simplification, triangulation, and Voronoi tests. When implementing each step, document the
new imports for callers and implementors, including static imports of factory methods and enum constants, and
the need to recompile.

## 2. Other design changes

- **`NestedPositionSequence`.** Every random access walks the children linearly. Prefix sums of the child sizes plus a
  binary search make it O(log k).
- **`Linear`.** `MultiLineString` has `getStartPosition` and `getEndPosition`, but SQL/MM `ST_MultiCurve` has no start
  point. Consider separating "curve" (start and end, closed, ring: `LineString`) from "lineal" (the type bound used by
  `length`: `LineString` and `MultiLineString`).
- **`measureAt`.** It throws when the point is outside the tolerance. Decide whether it should return NaN instead, to
  follow the empty-value convention.
- **`SegmentIntersectionResult`.** `point()` and `overlap()` return `Optional`. The library's convention for an absent
  result is an empty position, an empty geometry or NaN.
- **Serialization.** `AbstractPositionSequence` and `PositionFactory` are `Serializable` (the sequence with a
  `serialVersionUID` copied from `Geometry`), but `Position`, `Envelope` and `Box` are not. The geometry proxy uses
  EWKB and SRID lookup, with CRS metadata for definitions that lookup cannot reconstruct. Directly serialized
  sequences still use serializable factories. Removing that support remains an API decision.

## 3. Position representation and decision P1

Positions store their ordinates in `double` fields, and `C3D` extends `C2D` as in 1.x. On 2 December 2026 it was
decided that `C3D` would no longer be a `C2D`, and likewise for the other layouts (decision P1), with the positions
as records in preparation for value classes. Two findings of 23 December 2026 reopen that decision:

- **JEP 401 is not a design driver.** Value classes offer this library little. See 3.1.
- **Positions cannot be records.** A record's state is exactly its components. A position also carries its
  coordinate domain, which takes part in equality, and it can be empty.

P1 was decided mainly to avoid a second API break when value classes arrive. That reason no longer carries the
decision. Section 3.2 sets out the arguments on both sides. Decision P2 stands: positions keep `getX()`,
`getY()`, `getZ()`, `getM()`, `getLon()`, `getLat()`, `getHeight()` and `getValue()`.

### 3.1 Why JEP 401 is not a design driver

JEP 401, Value Objects (Preview), is integrated for JDK 28. Classes compiled with preview features run only
on that JDK, so 2.0 could not depend on it in any case. The rules below are taken from the JEP text.

| Rule in the JEP | Consequence for this library |
|---|---|
| A flattened reference in a mutable field or an array element is limited to 64 bits on common hardware. | A `C2D` holds 128 bits of ordinates. A `C2D[]` stays an array of pointers. Geometries keep packed `double[]` storage, where nothing remains to flatten. |
| Flattening and scalarization need a variable of a specific value class. A variable of type `Object`, a type parameter `T` or another supertype usually does not qualify. | `PositionSequence<P>.getPositionN`, iteration, `LineSegment<P>` and `List<P>` are generic in `P`. The value object is then allocated unless the call is inlined, as with escape analysis today. |
| Specialized generics are future work (JEP 218). | Generic holders of positions gain nothing from this JEP. |
| A concrete value class is final. An abstract value class may have fields and may be extended. | `Position` could remain an abstract class. Only the inheritance between concrete layouts conflicts with value classes. |
| If a class is final or abstract and has only final fields, adding or removing `value` is binary compatible. | Any final layout class keeps the option open at no further cost. |
| A value class constructor may not call instance methods or use `this` before all fields are set. With preview features enabled the same holds for every record. | The position constructors already satisfy this. |
| A serializable value class that is not a record needs `writeReplace` and `readResolve`. | Positions are not serializable. |
| Synchronizing on a value object, or referencing one weakly, throws `IdentityException`. | No such use of positions, `Envelope`, `Box` or `LineSegment` exists in `geom` or `json-*`. |

Storing the ordinates in fields already took a read through `getPositionN` from 12.7 ns and 56 bytes per point
to 3.5 ns and 32 bytes (JDK 25, a sequence of 100,000 `C2D` positions). Value classes could remove the remaining
32 bytes per point, and only where the compiled code names the concrete class. Inside the library that case hardly occurs. A run
of the benchmarks module on a JDK 28 early-access build, with `value` added to the layout classes and
`--enable-preview`, would measure this directly. It has not been done.

### 3.2 Decision P1: should `C3D` remain a `C2D`?

Three designs are possible.

| | A. Flat (P1) | B. Inheritance, sealed | C. Inheritance, open (today) |
|---|---|---|---|
| Hierarchy | Eight final classes that extend `Position`. Interfaces `Cartesian` and `Geographic` carry `getX()`/`getY()` and `getLon()`/`getLat()`. | `C3D` and `C2DM` extend `C2D`, `C3DM` extends `C3D`, and likewise for the geographic layouts. Every class is sealed or final. | As B, with every class open to subclassing. |
| Bound for projected operations | `<P extends Cartesian>` | `<P extends C2D>` | `<P extends C2D>` |
| User subclasses | Rejected by the compiler | Rejected by the compiler | Compile, then fail in `Positions.getFactoryFor` at run time |
| `point3d.as(C2D.class)` | `ClassCastException` | Returns the same geometry | Returns the same geometry |

**Arguments for A.**

1. **The type states the layout.** Under B and C a `Geometry<C2D>` can hold three-dimensional positions and a
   three-dimensional CRS. `Geometry.as` documents this: the result of `point3d.as(C2D.class)` still has all
   three ordinates. Code that receives a `Geometry<C2D>` and builds its result with `new C2D(x, y)` drops
   ordinates or mixes layouts. Under A the position class, the CRS and the stored dimension always agree.
2. **2.0 is the only inexpensive moment.** Going from B to A later is another breaking change. Going from A to
   B later is mostly compatible: a final class may become non-final, and `C3D` may gain `C2D` as a superclass.
   A is the choice that can be revisited.
3. **One rule for all four variants.** Inheritance models the step from 2D to 3D as a subclass and the step to
   a measure as the interface `Measured`. A `C3DM` is a `C3D` and not a `C2DM`. Under A every capability is an
   interface.
4. **Exhaustive switches.** A flat sealed hierarchy needs no ordering of cases. Under B a `case C2D` placed
   before `case C3D` matches both. This matters only once the production release allows pattern switches
   (Java 21).
5. **Value classes remain possible.** Under B the four non-leaf classes `C2D`, `C3D`, `G2D` and `G3D` can never
   become value classes. Section 3.1 rates the expected gain as small.

**Arguments against A.**

1. **Breadth of the API break.** Production code in `geom` has about 120 occurrences of the bound
   `extends C2D` in 11 files and about 83 of `extends G2D` in 6 files. Every caller with a generic method over
   projected or geographic positions changes its bounds. The change is mechanical. It comes on top of the
   package moves in section 1.
2. **Narrowing fails at run time.** `geometry.as(C2D.class)` on a geometry with Z or M compiles and then throws.
   [`manual.md`](manual.md) advises exactly this call for decoded geometries. The tests use it 6 times and the
   documentation 5 times.
3. **The replacement for narrowing is unresolved.** `as(Cartesian.class)` returns a `Geometry<Cartesian>`.
   `Cartesian` is no layout: it has no position factory and no CRS constant, and `getPositionClass()` still
   reports the concrete class. A needs a design for "a projected geometry of unknown layout", either such a
   wildcard-like type or operations that take `Geometry<? extends Cartesian>`.
4. **Parameters typed with a class stop accepting other layouts.** `measureAt(geometry, C2D pos, tolerance)`
   accepts a `C3D` today. Under A it takes a `Cartesian`, or callers convert.
5. **No measured benefit.** The speed of reading positions is the same under all three designs. Under B and C `getX()` is
   one method declared in `C2D`. Under A it is an interface method with eight implementations. The effect on
   call sites that see several layouts has not been measured for either design.

**What B gives without P1.** B closes the hierarchy, which removes the run-time failure for user subclasses,
and keeps every existing bound and every `as` call. It gives up arguments 1 to 3 for A. The six
`isAssignableFrom` tests on `C2D.class` and `G2D.class` in `PositionType`, `CoordinateDomain`, `Positions` and
`DefaultMeasureGeometryOperations` work unchanged under B, and test the interfaces under A.

**What would settle it.**

- Whether a `Geometry<C2D>` that holds 3D positions is a feature to keep or a defect to remove. This is
  argument 1 for A against arguments 2 to 4 against it, and it is a judgement about the API.
- A design for point 3 against A. Without one, A replaces a convenient call with an awkward one.
- The JDK 28 measurement of 3.1, only if value classes are to count at all.

### 3.3 Impact of each outcome

- **B.** Adds `sealed` and `final` modifiers. A user subclass of a layout class no longer compiles.
- **A.** The bound changes affect `ProjectedGeometryOperations`, its implementations, the measure operations,
  `GeographicGeometryOperations` and `DefaultGeographicGeometryOperations`. The `merge` and `extend` methods of
  `crs.CartesianCoordinateSystem2D` and `crs.EllipsoidalCoordinateSystem2D` return
  `CoordinateSystem<? extends C2D>` and `<? extends G2D>`. `C2D c = someC3D` and `position instanceof C2D` no
  longer hold for the other classes. `CastBehaviorTest`, `docs/positions_hierarchy.puml`,
  [`geographic-operations.md`](geographic-operations.md), [`manual.md`](manual.md) and
  [`migration.md`](migration.md) need updating. The new operations API of section 1 uses the same
  bounds and changes in the same pass.

### 3.4 If value classes are adopted later

Under A, add `value` to the layout classes and to `Position`, and measure. The sequences keep packed `double[]`
storage in any case. `Envelope`, `Box`, `LineSegment`
and `Circle` are candidates as well. They are public non-final classes today and would have to become final
first, which is itself a breaking change after 2.0. Making them final in 2.0 costs nothing if no subclass is
intended.

### 3.5 Sources

- [JEP 401: Value Objects (Preview)](https://openjdk.org/jeps/401), status Integrated for release 28, updated
  22 December 2026. Retrieved 23 December 2026.

## 4. Open questions

1. **To settle before the 2.0 release.** Decision P1 (section 3.2): whether `C3D` remains a `C2D`. The
   reorganisation of section 1 does not wait for it.
2. Whether to rename the internal packages under `org.geolatte.geom.internal` (section 1).
3. Whether 2.0 must read directly serialized position sequences under their old class names (section 1).
4. Whether public signatures use `List` in place of arrays, for example for polygon rings and collection members.
5. Whether `Complex` stays. It provides ordered components for CRS copying, structural equality and GeoJSON
   encoding.
6. The items of section 2.
7. The input contracts recorded in section 8: the live list held by `Choice`, and the precedence of conflicting
   projection metadata.

Record package and signature changes in [the migration guide](migration.md) as they are implemented.

## 5. Suggested order

1. Upgrade the test infrastructure to JUnit 6 (section 6), retaining the existing regression coverage. Once the
   migration passes, introduce Hegel for selected property tests (section 7). Avoid doing this at the same time
   as the package moves, since both rewrite the imports of every test file.
2. The reorganisation in section 1, including the position package move and the new operations API, in the
   order given there. It does not depend on decision P1.
   Coordinate the domain move with the proposed axis-to-component mapping.
3. Settle decision P1 (section 3.2) before 2.0 is released. After the release, either outcome is a breaking
   change. If P1 is confirmed, its bound changes are one mechanical pass over the operations API.

## 6. Upgrading to JUnit 6 and modernising the tests

*Added 21 December 2026, based on the source tree at 0ed057a, with build settings and source counts refreshed at b7e4ddf. This section covers all Maven modules because the test
infrastructure belongs in the parent POM. The recommendations are based on source inspection and the JUnit documentation.*

### 6.1 Current situation

| Item | Finding |
|---|---|
| Build | All five modules (`geom`, `json-core`, both Jackson adapters and the opt-in `benchmarks`) declare JUnit 4.13.2 separately, with test scope. The parent pins Surefire 3.6.0. |
| Size | 244 Java files under `src/test` (198 in `geom`, 17 in `json-core`, 14 in each adapter and 1 in `benchmarks`). 1,520 occurrences of `@Test`, including documentation references; this is a source inventory, not the number of executed tests. |
| Migration hotspots | 89 `@Test` annotations with `expected`, 5 with `timeout` (one combines both), 3 `@RunWith(Parameterized.class)` classes, and 2 `@Ignore` uses. There are also legacy `junit.framework.Assert` imports and one `TestCase` subclass, `TestMultiLineSdoCodec`. No `@Rule` or `@ClassRule` uses were found. |
| Assertions | Mostly ordinary JUnit assertions and a handful of geometry-specific helpers. No Hamcrest matcher assertions or AssertJ dependency. |
| Shared contracts | `json-core` produces a test-jar with 13 GeoJSON specifications. Each Jackson adapter has 13 concrete subclasses and its own mapper factory. The shared specifications must be migrated together with both consumers. |

The [parent POM](../pom.xml) uses Maven Compiler Plugin 3.15.0. Production sources compile with
`--release 17`, which sets the language level, available JDK APIs and class-file target. Tests default to
`--release 25`. Both publishing workflows build on JDK 25. [CI](../.github/workflows/java-ci.yml) also runs
on JDKs 17 and 21 with `-Dmaven.compiler.testRelease=17`, so shared tests must still compile at release 17.

JUnit 6 supports the oldest CI runtime, Java 17. The resulting tests can serve as
regression coverage during the position/geometry redesign. JUnit 6 also requires Surefire 3.0.0 or newer.

### 6.2 Migration strategy and Maven configuration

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

### 6.3 Source migration

| JUnit 4 | Jupiter 6 | GeoLatte considerations |
|---|---|---|
| `org.junit.Test`, `org.junit.Assert`, `junit.framework.Assert` | `org.junit.jupiter.api.Test`, `Assertions` | Move assertion messages from the first to the last argument. Check overloads, especially `assertEquals` on strings, numeric values and arrays. Incorrectly reordered strings can still compile. |
| `@Before`, `@After`, `@BeforeClass` | `@BeforeEach`, `@AfterEach`, `@BeforeAll` | Keep default per-method instances. Static `@BeforeAll` fits dataset loading in `GeodTestRegressionTest` and `SnapBoundTest`. |
| `@Test(expected = X.class)` | `assertThrows(X.class, () -> operation())` | Put setup outside the lambda. Only the operation expected to fail belongs inside it. Inspect the returned exception when its details form part of the contract. Use `assertThrowsExactly` only where exact exception type is required. |
| `@Test(timeout = 5000)` | `@Timeout(5)` | For the four timeout cases in `CircularArcLinearizerIssue171Test` and the one in `TestForIssue171`, consider `threadMode = Timeout.ThreadMode.SEPARATE_THREAD` to preserve the JUnit 4 execution model. Retain the combined timeout and exception assertion. |
| `@Ignore`, `Assume.assumeTrue` | `@Disabled`, `Assumptions.assumeTrue` | Preserve skip reasons and the sample-only reproducibility assertion in `GeodTestRegressionTest`. Review the two disabled codec tests before re-enabling them. |
| `@RunWith(Parameterized.class)` | `@ParameterizedTest` and `@MethodSource` | See 6.4 for the three runners. |
| `extends TestCase` | Ordinary Jupiter class | Remove the inheritance in `TestMultiLineSdoCodec`, replace its assertions and verify both tests execute. |

An IDE's migration inspection or the OpenRewrite JUnit migration recipes can accelerate import, annotation and
assertion rewrites. Assess the generated diff per package and manually review exception boundaries, overloads,
timeouts and fixture lifecycles. Remove unused `public` modifiers on test methods/classes where appropriate.
Keep public shared specifications and their inheritable test methods accessible to the adapter packages.

### 6.4 Opportunities to simplify tests

| Priority | Candidate | Proposed change |
|---|---|---|
| High | `TestByteBufferInvalidCharacters` | One parameterized method taking a character from a typed source, with `assertThrows(NumberFormatException.class, ...)`. Delete the constructor, field, `Object[]` wrappers and redundant `fail`. Include the character's integer value in diagnostics for control characters. Keep the existing character range and exclusions. |
| High | `TestSqlServerCodec`, `TestSqlServerGeographyCodec` | Keep the XML fixtures and their case IDs. Use two parameterized methods for encoding and decoding with a common `@MethodSource`, or consider `@ParameterizedClass` (experimental in 6.1.3) if shared setup for each fixture is worth keeping. Preserve SRID and geometry type assertions for empty geometries, along with the binary representation checks. |
| High | `CodecUnitTestBase` and `WktWkbCodecTestBase` | Replace the four fixture loops with named parameterized invocations per WKT/WKB case. The fixtures now use a typed `CodecTestInput` record. An instance `@MethodSource` for the inherited tests needs `@TestInstance(Lifecycle.PER_CLASS)`, with explicit per-invocation setup for mutable state. A static source with dialect-specific fixture rows is an alternative. Prefer fresh buffers per invocation because they are mutable. Maintain separate encode/decode assertions and filter out only the cases that cannot be encoded as the specified WKT. |
| High | `EmptyGeometryDimensionTest`, `EmptyPositionTest`, `CastBehaviorTest`, `ForceToCrsTest`, position/sequence builder tests | Express repeated cases as tables of dimension, CRS, coordinate class and expected result, using `@MethodSource` with typed records or `@EnumSource` where applicable. These tables also provide a natural place to specify the eight position types under section 3. Keep distinct behavioural cases (e.g. collections containing empty members) explicit. |
| High | `TestSettings` and `TestForIssue67` | The existing JUnit 4 rule restores the SDO point setting after each test. On migration to Jupiter, preserve this isolation and use a system-properties resource lock if the tests run in parallel. |
| Medium | `DecimalDegreeTest` | Use `@CsvSource` for small scalar cases (latitude/longitude text and expected angle). Retain the signed and fractional-second regression cases. Use a delimiter or quoting that preserves DMS notation literally. |
| Medium | `cga/exact/datasets/*DatasetTest` | Keep `CgaDatasets`, the typed fixture records, exact bit-pattern decoding, independent oracle checks and fixture completeness assertions. Replace the repeated mismatch collection/reporting code with named parameterized rows where the dataset is small, e.g. the 84 cases in `OrientationDatasetTest`. For multiple independent results on one row, `assertAll` can present all failures. |
| Medium | GeoJSON shared specs | Retain the existing test-jar contract architecture, which already isolates Jackson versions. Jupiter supports inherited test methods and tests declared on interface default methods. A possible future simplification is a contract interface per geometry type plus one implementing test class per adapter, but that loses class-per-geometry reporting and targeted test selection unless reorganised with `@Nested`. The current thin adapter classes are cheap, so leave this consolidation until there is a concrete maintenance benefit. Parameterize repeated setting and geometry cases inside the shared specs first. |
| Low | `OverlayPropertyTest`, `BufferPropertyTest`, JTS comparison tests | Keep the seeded random loops initially. Report seed, iteration, input WKT and operation on failure. Use parameterized seeds for separate reproducible runs if helpful. `@RepeatedTest` alone does not provide generation or shrinking. After the Jupiter migration, adopt Hegel for shrinkable geometric properties, preserving validity constraints and independent oracles (section 7). |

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

### 6.5 Assertions and test design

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

### 6.6 Suggested migration order and verification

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
6. Use the resulting Jupiter suite as regression coverage for the reorganisation and for any change to the position hierarchy. Retain the three CI matrix entries while the library supports Java 17.

This review did not execute a migrated suite or change the Maven/test sources. The version combination and code
examples should be verified in the migration commits.

### 6.7 Sources

- [JUnit 6.0 release notes](https://docs.junit.org/6.0.3/release-notes.html) (Java and build-tool requirements).
- [JUnit 6.1.3 release notes](https://docs.junit.org/6.1.3/release-notes.html) (stable release, new extensions and fixes).
- [JUnit 6.1.3 user guide](https://docs.junit.org/6.1.3/_exports/junit-user-guide-6.1.3.html) (migration, parameterized tests, inheritance, lifecycle, assertions, timeouts and concurrency).
- [JUnit Maven build support](https://docs.junit.org/6.1.3/running-tests/build-support.html) (BOM and engines).
- [Surefire 3.6.0 changes](https://maven.apache.org/components/surefire-archives/surefire-3.6.0/maven-surefire-plugin/whats-new-3-6-0.html) (unified Platform provider).

## 7. Property-based testing with Hegel (after JUnit 6)

### 7.1 Evaluation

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

**Recommendation:** adopt Hegel incrementally once section 6 is complete. Begin with two or three inexpensive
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

### 7.2 Dependency and build integration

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
classpath, preserving any other JVM arguments and instrumentation. If the module descriptor of section 1 has already been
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

### 7.3 Example: shrink a JTS differential test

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

### 7.4 Example: express overlay in terms of sets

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

### 7.5 Example: reusable position generators and exact properties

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
position type in domains the codec supports. Hegel's record derivation does not apply to positions, which are not records
(section 3). Use explicit composite generators that produce finite coordinates and valid geographic latitude and
longitude ranges. Explicit
composite generators remain appropriate when a value has constraints involving multiple components.

### 7.6 Further candidates and generator design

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

### 7.7 Reproducible operation and rollout

1. Finish section 6, including removal of Vintage and validation of the shared Jackson contracts. Add Hegel in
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
4. Add wider properties using more generator families from 7.6. For slower cases, consider a separate extended
   run with increased case budgets and varied seeds, leaving a bounded property run in ordinary CI. Report observed
   runtimes and coverage of important geometry families. Run scheduled larger budgets only if the corresponding
   workload is useful. The documented `Settings`/`@HegelTest` API supports configuring case counts and seeds.
5. Retire a hand-written random loop only after checking that the corresponding property retains its oracle,
   input families and coverage of algorithm-specific conditions. Keep the fixed high-volume numerical and
   performance-sensitive stress workloads where they serve a different purpose. A property failure found while
   evaluating Hegel should become a regression case for the actual bug.

### 7.8 Sources

- [Hegel Java repository and artifact information](https://github.com/hegeldev/hegel-java) and [current monorepo](https://github.com/hegeldev/hegel).
- [Hegel Java API guide (0.4.0)](https://javadoc.io/static/dev.hegel/hegel/0.4.0/dev.hegel/dev/hegel/package-summary.html) (generator combinators, test annotations, settings and control functions).
- [Hegel Java generator types](https://javadoc.io/static/dev.hegel/hegel/0.4.0/dev.hegel/dev/hegel/generators/package-summary.html).
- [How Hegel works](https://hegel.dev/explanation/how-hegel-works) and [Why Hegel?](https://hegel.dev/explanation/why-hegel) (engine, shrinking and example database).
- [Hegel compatibility policy](https://hegel.dev/compatibility) (beta status, versioning and native platforms).

## 8. Review of the geom subpackages

The package names below are relative to `org.geolatte.geom`. Findings in this section come from source inspection at
`b7e4ddf`. Named tests identify existing coverage or places to add a case. The earlier sections cover the twentieth
package, the root itself.

### 8.1 Geometry construction and interoperability

| Package | Finding | Consequence for 2.0 |
|---|---|---|
| `builder` | `DSL` has two construction paths. A CRS argument builds a geometry immediately. A token such as `ring(P...)` acquires its CRS from the enclosing call. The three-ordinate factories distinguish height (`c`, `g`) from measure (`cM`, `gM`). | If decision P1 is confirmed, compile representative nested calls from `DslTest`, including measured rings and empty members. A change to overload resolution can break callers even when the resulting geometries would be identical. |
| `generator` | These are production APIs. For example, `Choice(List<T>, Random)` supports repeatable draws but retains the caller's list. Clearing it after construction leads to `nextInt(0)` on the next draw. | Decide whether a choice represents a snapshot or a live list, and specify how empty input is handled. Cover seeded selection and list mutation in `GeneratorsTest` before changing the constructor. The section 7 generators serve a separate test-only purpose. |
| `jts` | `PositionSequenceCoordinateSequence` initially reads an immutable GeoLatte sequence. Its first `setOrdinate` copies all ordinates into private storage. Its `copy()` must work both before and after that transition. | Changes to the position factories must preserve dimension and measure count, especially the distinction between XYZ and XYM. Exercise both copy paths in `PositionSequenceCoordinateSequenceTest`, including a write to M and a check that the source geometry retains its value. |

### 8.2 Geometry algorithms and indexes

| Package | Finding | Consequence for 2.0 |
|---|---|---|
| `cga` | `Overlay`, `Relate`, `Buffer` and their helpers implement planar operations behind the projected API. `Grid` and `SnapRounder` make precision a part of overlay behaviour. | Section 1 makes this package internal and moves its public value types to `operations`. Keep algorithm changes separate so that `OverlayPropertyTest` can still compare results with its independent grid-cell model and `LineStringSimplicityCasesTest` with JTS. |
| `cga.exact` | Filtered predicates, constructions and sums answer different questions. An orientation sign, a rounded intersection coordinate and a length sum each have a different correctness criterion. | Preserve the corresponding oracles when changing coordinate access. Use `OrientationDatasetTest`, `SegmentIntersectionDatasetTest` and `LengthSumDatasetTest` alongside the ordinary geometry tests. Agreement on the final geometry alone can hide a changed rounding decision. See [exact CGA](exact-cga.md). |
| `cga.geographic` | The overlay selects edges on the exact arrangement before rounding the selected result. Moving rounding earlier changes which edges can survive. The proposed user-selectable fixed grid is a further design step. | Keep `GeographicSelectionTest`, `GeographicSnapRounderTest` and `GeographicOverlayTest` at their respective levels. Use the implemented ordering when extending the API to a fixed grid. See [geographic overlay](geographic-overlay.md) and the [fixed-grid proposal](geographic-fixed-grid.md). |
| `cga.geographic.exact` | `EllipsoidPredicates` decides relations on great elliptic arcs, `EllipsoidConstructions` rounds crossing positions, and `LonLatGrid` and `SnapPredicates` implement grid decisions. These operate on the geographic representation, including `NVector`. | Moving the position hierarchy should leave these numerical inputs and their rounding rules intact. Run the predicate, construction and snap-predicate tests independently. Preserve the derivations alongside changes to the kernel. See the [geographic kernel](geographic-kernel.md). |
| `geodesic` | The package vendors GeographicLib-Java 2.1 with documented changes to transcendental functions, angle conversion and temporary storage. It is explicitly internal despite having public classes. | Preserve the upstream diff and licence when updating it. Use `VendoringTest` and `GeodTestRegressionTest` to check provenance and numerical results. Section 1 lists it among the packages that are not exported. See its [package documentation](../geom/src/main/java/org/geolatte/geom/geodesic/package-info.java). |
| `index` | `PackedRTree` bulk-loads immutable 2D bounds and treats contact at an edge or corner as an intersection. Its public builder accepts numeric bounds independently of any geometry or CRS. | The numeric query API already uses horizontal bounds. For any geometry convenience overload, compare results with the existing numeric path in `PackedRTreeTest`, including point-sized bounds, duplicates and corner contact. |

### 8.3 Reference systems and transformations

| Package | Finding | Consequence for 2.0 |
|---|---|---|
| `crs` | Combining axes in `CompoundCoordinateReferenceSystem` requires a cast to the requested position type. A horizontal CRS with an added height or measure may retain its horizontal EPSG code. The code alone cannot select the correct position factory. | Carry the complete axis layout through any change to the position classes (section 3). Test XY, XYZ, XYM and XYZM variants of the same horizontal CRS through registry lookup, construction and decoding. Factory support for standalone `V` and `M` remains open. |
| `crs.trans` | `EnvelopeTransform.forward` and `reverse` enclose the four transformed corners. This bounds the entire rectangle for affine transforms only. | Nonlinear projections can have extrema between the corners. Decide whether the transformed envelope must bound the whole rectangle. |
| `crs.trans.projections` | `Projections.buildFrom` dispatches by method code **or** case-insensitive name. It selects Lambert Conformal Conic 2SP for 9802, selects Pseudo-Mercator for 1024 or the name `Mercator_1SP`, and accepts explicit `Projection.NOOP`. A conflicting name and code goes to the first matching branch. | Define precedence for conflicting metadata and verify which Mercator definitions the implementation supports. Add dispatch cases alongside `LambertCC2SPTest` and `PseudoMercatorTest`. Forward/reverse tests on a directly constructed projection cannot catch selection of the wrong method. |

### 8.4 Text, binary and database codecs

| Package | Finding | Consequence for 2.0 |
|---|---|---|
| `codec` | `Wkt` and `Wkb` select dialect-specific readers and writers. Shared parsers and visitors operate across SFA, PostGIS and other formats. Moving `ByteBuffer` changes the public binary codec API as well as implementation imports. | Inventory caller-visible signatures before the move and record replacements in the migration guide. Retain dialect fixtures for encoded bytes, dimension flags, SRID and empties. A successful round trip can conceal matching errors in a reader and writer. |
| `codec.support` | The holders and `GeometryBuilder` delay typed geometry construction until a CRS is available. Both the WKT/WKB parsers and `json-core`'s `GeoJsonGeometryReader` import this package. | Treat a visibility or signature change as a cross-artifact change. Build both Jackson adapters against the resulting core and exercise empty collections and measured coordinates through their shared specifications. |
| `codec.db` | The generic `Encoder<N>` and `Decoder<N>` each expose an `accepts` method in addition to conversion. A caller selecting a converter through this interface can therefore behave differently from a caller invoking the concrete converter directly. | Specify what acceptance guarantees for each implementation. Include dispatch through the interfaces in database adapter tests. |
| `codec.db.oracle` | SDO conversion spans JDBC object construction (`SQLTypeFactory`), element metadata (`ElemInfo`, `SDOGType`) and curved-element linearization. A fully decoded geometry loses information about how an SDO element was represented. | Preserve independent SDO ordinate and element-info fixtures alongside geometry comparisons. When replacing sequence visitors, exercise compound elements and LRS measure placement through the encoder and decoder. Use `SDOElemInfoSpecTest`, `SDOGTypeTest` and the per-geometry SDO tests. |
| `codec.db.sqlserver` | Geometry and geography have distinct entry points over the native representation. Geography stores latitude before longitude. Figures and shapes identify ranges within shared point arrays. | Preserve both entry points. Use an asymmetric longitude/latitude pair and known native bytes to detect an axis swap. Keep empty-child and multipart cases in `TestSqlServerCodecEdgeCases` alongside `TestSqlServerGeographyCodec` when changing collection storage. |

### 8.5 Order of work across packages

1. If decision P1 is confirmed, migrate position types through CRS construction, the DSL, the JTS adapter and
   codec materialization together.
2. Verify the independently versioned GeoJSON consumer before changing access to `codec.support`.
3. Re-run the planar, geographic and geodesic reference suites after the model changes. Retain the Java 17 production
   release throughout these steps. None of the package findings requires a higher runtime baseline.
