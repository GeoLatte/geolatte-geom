# Migrating from version 1

This guide lists the changes in behaviour between version 1 of `geolatte-geom` (the `main` branch, 1.13.x) and
version 2.0. Version 2.0 aligns the geometry model with ISO/IEC 13249-3 (SQL/MM Spatial), in particular for empty
geometries, and adds exact computational geometry (see [Exact computational geometry](exact-cga.md)). Most code
keeps working without changes, but some results differ, and two interfaces have new methods.

## Checklist

1. If you implement `ProjectedGeometryOperations` yourself, add the six new methods
   ([details](#projectedgeometryoperations-has-new-methods)).
2. The default `ProjectedGeometryOperations` is no longer `JTSGeometryOperations`. Predicates, `isSimple`,
   `boundary`, `convexHull`, `centroid` and `distance` are now exact or correctly rounded, and give different
   results in some cases; `distance` returns NaN for an empty geometry, where it returned 0. `intersection`,
   `union`, `difference` and `symmetricDifference` are exact and snap rounded; they accept geometry collections,
   keep M, and return typed empty results. `buffer` no longer uses JTS; its vertices differ slightly. No operation
   uses JTS any more ([details](#the-default-projectedgeometryoperations-changed)). To keep the old results, use
   `new JTSGeometryOperations()` explicitly.
3. `LineString.isRing()` now also requires the line string to be simple
   ([details](#linestringisring-requires-simplicity)). Use `isClosed()` for the old meaning.
4. The predicates of `NumericalMethods` are exact, and reject NaN and infinite coordinates
   ([details](#numericalmethods-is-exact)).
5. Empty geometries follow SQL/MM: `getDimension()` is -1, and accessors such as `getStartPosition()` and
   `Point.getPosition()` return an empty position instead of throwing
   ([details](#empty-geometries-follow-sqlmm)).
6. `LineString.isClosed()` ignores Z and M, and a non-empty `LinearRing` needs at least 4 positions
   ([details](#closedness-and-linear-rings)).
7. The WKT and WKB codecs keep empty members of collections
   ([details](#empty-members-of-collections-are-kept-in-wkt-and-wkb)).
8. The unused class `org.geolatte.geom.Circle`, whose API used the JTS `Coordinate`, is removed
   ([details](#orggeolattegeomcircle-is-removed)).
9. Position sequences no longer implement the JTS `CoordinateSequence`; `JTS.to` gives JTS a copy-on-write view
   ([details](#position-sequences-are-no-longer-jts-coordinate-sequences)).
10. JTS is an optional dependency: if you use `JTS.to`/`JTS.from` or `JTSGeometryOperations`, add `jts-core` to
    your own dependencies ([details](#jts-is-an-optional-dependency)).
11. Geometries in a geographic CRS have their own operations, `GeographicGeometryOperations`. If you projected them
    to analyse them, or port queries on PostGIS `geography`, note that polygons follow the orientation rule
    ([details](#operations-on-geographic-geometries-are-new)).
12. `DecimalDegree` accepts longitudes from −180° through 360° and latitudes from −90° through 90°.
    DMS formatting and parsing normalize longitudes above 180° by subtracting 360°. Positive zero uses
    E/N and negative zero uses W/S. Parsers now require complete input with minutes and seconds below 60.
    Malformed and out-of-range values throw `IllegalArgumentException`.
13. `Position.equals` requires the same runtime class and equal coordinates. For example, a
    `C2DM` and a `C3D` with identical numeric coordinates are now distinct keys in a hash map.
    Non-empty positions and sequences also distinguish the units of every axis, including Z and M. Class-only Z and M ordinates use metres.
    Cartesian constructors default to metres. For axes in feet or other units, construct
    positions and sequences with their CRS.
    Replace direct construction of a `Positions.CanMakeXxx` factory with
    `Positions.getFactoryFor(C3DM.class)` (substituting the desired class).
    `PositionType.C3DM.read(data, offset)` reads a complete tuple at an ordinate offset
    in the default units. Use a CRS-aware factory for other units. Class lookup supports
    the eight built-in layouts. Code that registered a custom factory through
    `Positions.registeredFactoriesMap` must now pass its `PositionFactory<P>` explicitly
    to APIs that accept one, such as `PositionSequenceBuilders.variableSized(factory)`.
    Older Java object streams that contain a `Positions.CanMakeXxx` factory, including
    directly serialized position sequences, now fail to read with `ClassNotFoundException`.
14. Empty geometries compare equal only when their geometry type and CRS match. Exact coordinate
    equality follows `Double.compare`, so positive and negative zero are distinct and NaN equals
    NaN. This lets two geometries with the same missing measure compare equal.
    Replace the former comparison strategy classes with `GeometryEquality.exact()`,
    `GeometryEquality.withinTolerance(t)`, or `GeometryEquality.withinTolerance(xy, z, m)`.
15. Box operations check the CRS even for empty operands. An empty box is within every box in its
    CRS, including itself. Box corners must both be empty or specify finite, ordered bounds on every axis.
    NaN and infinite bounds raise `IllegalArgumentException`. This also applies to `Geometry.getBoundingBox()`
    when a position has a non-finite ordinate, including a missing Z or M. Use `getEnvelope()` for an extent in X and Y alone.
    Operations on two envelopes also require equal CRSs, including for empty operands.
    In a shared CRS, the union of an empty envelope and a non-empty envelope returns the
    non-empty extent in either operand order. Corner accessors now materialize positions
    on demand. Use `equals` for corner comparisons. For a non-empty corner, Z and M are
    zero when those axes exist in the CRS.

16. When creating a polygon or collection with zero members, pass the CRS explicitly, for example
    `new Polygon<>(crs)`. The ring constructor now requires an exterior ring, as in
    `new Polygon<>(shell, hole1, hole2)`. Recompile callers of the old varargs constructor.
    For an array or list of rings, use `Geometries.mkPolygon(rings)`. An empty ring array or list
    passed to that factory raises `IllegalArgumentException`, as does a zero-member collection
    constructed without a CRS. Passing an empty position sequence to `new Polygon<>(positions, crs)`
    creates an empty polygon in that CRS.
17. `MortonContext` requires depths 0 through 31 and finite, positive axis spans that support the
    requested grid resolution. Encoding empty inputs raises `IllegalArgumentException`. An envelope
    ending on a split can now encode to a deeper cell, and every decoded cell re-encodes to its original key.
    Rebuild stored Morton keys when upgrading. Codes near split lines can change at any positive depth,
    and depths 17 through 31 also receive corrected high-order digits. See [Morton codes](manual.md#space-filling-curves).
18. Every member of a geometry collection must share its CRS, including empty members of multi-geometries.
    When adding an empty member, construct it with the collection's CRS.

19. Non-empty positions and sequences require finite X and Y. Geographic positions also validate latitude
    and normalize longitude in the angular units of the construction API.
20. `GeometryType.CURVE` and `GeometryType.SURFACE` were removed. No built-in geometry returned either
    value. Remove those cases from switches and recompile. If you persisted enum ordinals, migrate them
    using the version 1 mapping, since ordinals after `POINT` have shifted. The surviving names are unchanged.
21. When constructing a `PseudoMercator` with explicit projection parameters, drop the latitude-of-origin
    argument and recompile. The constructor now takes `(baseCrs, lonOfNatOrigin, falseE, falseN)`.
    The old latitude argument had no effect on the projection.

## Constructing geographic positions and sequences

Standalone geographic constructors, the DSL, and builders taking a position class use degrees.
Latitude accepts −90° through 90° and longitude accepts −180° through 360°, inclusive. A longitude
above 180° wraps by one full turn. Both signs of 180° retain their sign.

When supplying coordinates in another angular unit, pass the CRS to the factory or builder.
For example, EPSG:4807 uses grads. Its latitude range is −100 to 100 and its longitude input range
is −200 to 400. Raw ordinates and materialized positions use the same units.

```java
var crs = CrsRegistry.getGeographicCoordinateReferenceSystemForEPSG(4807);
var p = Positions.mkPosition(crs, 300, 99);  // longitude −100 grads
var line = PositionSequenceBuilders.fixedSized(2, crs).add(p).add(200, 100).toPositionSequence();
```

Use an empty position, an empty point in the desired CRS, or `new Envelope<>(crs)` for a missing
location or extent. NaN remains available for missing Z and M ordinates. WKB dialects that encode
an empty point with NaNs require every ordinate of that point to be NaN. A line vertex with
a missing X or Y is invalid. Position subclasses can read ordinates through `getCoordinate`
or obtain a copy with `toArray`.

## Reading a position by axis

Replace the five `CoordinateSystemAxis` factories `mkLonAxis()`, `mkLatAxis()`, `mkXAxis()`,
`mkYAxis()` and `mkZAxis()` with the shared constants `CoordinateSystemAxes.LONGITUDE`, `CoordinateSystemAxes.LATITUDE`,
`CoordinateSystemAxes.X`, `CoordinateSystemAxes.Y` and `CoordinateSystemAxes.Z`, respectively, and recompile callers.

Both `position.getCoordinate(axis)` and `position.getCoordinate(axis, crs)` were removed.
Use a named accessor such as `getM()` for a known layout. For an arbitrary axis, resolve
its component index once against the geometry's coordinate system and reuse it across positions:

```java
var cs = geometry.getCoordinateReferenceSystem().getCoordinateSystem();
int component = cs.getComponentIndex(axis);
double ordinate = geometry.getPositionN(0).getCoordinate(component);
```

Lookup accepts aliases: the axis class, direction, unit and normalized order must match.
The name may differ. An unrelated axis raises `IllegalArgumentException` from `getComponentIndex`.
Axis definition equality still includes the name.
`getAxisIndex(axis)` gives declaration order. `getAxisForComponentIndex(i)` is the inverse
of `getComponentIndex(axis)` and now respects normalized tuple order even for latitude-first systems.

## Custom positions, sequences and equality strategies

Positions store their ordinates in fields of the layout class. The protected `Position.coords` array
and the protected constructors that took an array of ordinates (`Position(double...)`, `C2D(double...)`,
`C3D(double...)`, `G2D(double...)`, `G3D(double...)`, `M(double...)` and `V(double...)`) were removed.
Read individual ordinates with `getCoordinate(index)` or copy them with `toArray`. A class that extends
`Position` directly stores its own ordinates and implements `isEmpty()` and `getCoordinate(int)`, which
are now abstract. A geometry constructed from an external
`PositionSequence` takes a validated snapshot. For a non-empty sequence, its position class and
axis units must match the geometry CRS. Build it with `PositionSequenceBuilders.variableSized(crs)`
or the corresponding fixed-size factory.

Use `Position.equals` and the built-in sequences’ `equals` for exact value comparisons. Packed and
nested sequences compare and hash alike when their position classes, axis units and ordered ordinates
match, regardless of child boundaries. This can merge formerly distinct keys in sets or maps.

For geometry comparisons, replace `GeometryPositionEquality` with `GeometryEquality.exact()`
and `ApproximateGeometryEquality` with `GeometryEquality.withinTolerance(t)`. Tolerances are
finite, non-negative and inclusive, in the stored units of each axis. The three-argument overload
accepts separate XY, Z and M tolerances. Custom implementations of `GeometryEquality` now implement
`boolean equals(Geometry<?> first, Geometry<?> second)`.
The position-level types `PositionEquality`, `AbstractPositionEquality`, `ExactPositionEquality`
and `WithinTolerancePositionEquality`, and the sequence-level types `PositionSequenceEquality`
and `PositionSequencePositionEquality`, were removed. For application-specific comparisons such
as XY-only equality, supply your own predicate.

Geographic positions now retain the longitude and latitude unit definitions independently.
Unit equality includes the identifier and exact conversion factor. Two definitions that produce
the same angular limits can therefore produce distinct position and sequence keys. The class-only
degree uses the conversion factor in the bundled WGS84 definition.

Predefined units now live in `org.geolatte.geom.crs.Units`. Replace `Unit.DEGREE`,
`Unit.RADIAN`, `Unit.METER`, and `Unit.UNKNOWN_LINEAR` with the corresponding fields on
`Units`. Replace `Unit.UNKNOWN_Angular` with `Units.UNKNOWN_ANGULAR`. Update static imports
and references through subclasses (for example, `LinearUnit.METER` becomes `Units.METER`),
then recompile callers.

`Unit.getFundamentalUnit()` and its subclass overrides were removed. Use `Units.RADIAN` for
angular units and `Units.METER` for linear units. When converting a numeric value, multiply
by `unit.getConversionFactor()` to obtain radians or metres, respectively.

## Copying, transforming and serializing CRS-aware geometries

Replace `Geometry.forceToCrs(geometry, crs)` with `geometry.toCrs(crs)`. If the source can be null,
use `geometry == null ? null : geometry.toCrs(crs)` to preserve the former null result.
Use `geometry.toCrs(crs, fill)` for an explicit fill value. It applies to newly added axes
in every component, including polygon rings. The default fill is NaN.
The method copies ordinates and requires compatible units on retained axes. Use a
coordinate transformation to change units. Forward and reverse transforms expect positions in the
corresponding source and target units. Pass coordinates in the geographic CRS’s native angular units
and remove any manual conversion to degrees that previously compensated for the transform.

Java geometry serialization still reads the older EWKB-only geometry proxy. New streams also store
CRS information when the SRID lookup cannot reconstruct the geometry’s CRS. Readers predating that
proxy need to be upgraded before exchanging such streams. This is separate from the removed
position factory classes that affect directly serialized sequences (checklist item 13).

## Coordinate decoding and Db2 dispatch

* GeoJSON requires numeric X and Y. Supply JSON numbers for horizontal ordinates. A null Z or M
  ordinate is read as NaN.
* The no-argument `PostgisWkbDecoder` uses current PostGIS EWKB rules. Use
  `Wkb.newDecoder(Wkb.Dialect.POSTGIS_EWKB_1)` for the older dialect. PostGIS collection members
  must match the parent’s Z and M flags, and an explicitly encoded member SRID must agree with the
  parent. MySQL WKB and PostGIS EWKB 1 represent an empty point as an empty geometry collection,
  so decoding it yields that collection type.
* `Db2ClobEncoder.accepts` now recognizes supported geometries, including collections whose members
  are all supported. Code selecting encoders through `accepts` can therefore select the Db2 writer.
  `Db2ClobDecoder` recognizes an `SRID=` prefix case-insensitively after leading whitespace.
  Its constructor SRID supplies the fallback for unprefixed input.

## `ProjectedGeometryOperations` has new methods

The interface has six new abstract methods:

| Method | Meaning |
|---|---|
| `within(a, b)` | `a` lies within `b` |
| `disjoint(a, b)` | `a` and `b` have no point in common (the negation of `intersects`) |
| `equalsTopologically(a, b)` | `a` and `b` are the same point set; two empty geometries are equal |
| `covers(a, b)` | no point of `b` lies in the exterior of `a` |
| `coveredBy(a, b)` | no point of `a` lies in the exterior of `b` |
| `isValid(g)` | `g` is well formed (`ST_IsValid`); an empty geometry is valid |

It also has new default methods, which implementations inherit:

| Method | Meaning |
|---|---|
| `exactArea(g)` | the area, correctly rounded (the double nearest to the exact area); about ten times slower than `area` |
| `exactLength(g)` | the length, correctly rounded (faithfully in extremely rare cases); about five times slower than `length` |
| `perimeter(g)` | the sum of the lengths of the rings of a polygonal geometry (`ST_Perimeter`), in floating point; NaN if empty |
| `exactPerimeter(g)` | the perimeter, correctly rounded as `exactLength`; NaN if empty |
| `pointOnSurface(g)` | a point in the interior of a polygonal geometry (`ST_PointOnSurface`); an empty point if empty |
| `unaryUnion(g)` | the union of the elements of `g` (e.g. the overlapping members of a collection), as a valid geometry |

`JTSGeometryOperations` implements `perimeter`, `pointOnSurface` and `unaryUnion` with JTS (`getLength()`,
`getInteriorPoint()` and `UnaryUnionOp`).

The interface also has new default methods, which need no implementation: overloads of `intersection`, `union`,
`difference`, `symmetricDifference` and `unaryUnion` with a `Grid` parameter, and `reducePrecision(g, grid)` (see
[Fixed grids](#fixed-grids-replace-jts-precision-models)); and overloads of `buffer` with `BufferParameters` and
with a `Grid` (see [`buffer`](#buffer-is-exact-and-has-a-style)). `JTSGeometryOperations` implements them with JTS
`OverlayNG`, `UnaryUnionNG`, `GeometryPrecisionReducer` and `BufferOp`.

The six abstract methods only break classes that implement the interface. Callers are not affected. Both
implementations in the library, `DefaultProjectedGeometryOperations` and `JTSGeometryOperations`, have them. A
custom implementation can extend either one, or implement the methods itself.

## The default `ProjectedGeometryOperations` changed

`ProjectedGeometryOperations.Default`, and so `GeometryOperations.projectedGeometryOperations()`, is now a
`DefaultProjectedGeometryOperations`. In version 1 it was a `JTSGeometryOperations`, which delegates everything to
JTS.

The new default computes these operations exactly, with the classes in `org.geolatte.geom.cga`:

- the predicates `intersects`, `disjoint`, `touches`, `crosses`, `within`, `contains`, `overlaps`, `covers`,
  `coveredBy`, `equalsTopologically` and `relates`, with `Relate`;
- `isSimple`, with `Simplicity`;
- `isValid`, with `Validity`;
- `boundary`, with `Boundary`;
- `convexHull`, with `ConvexHull`;
- `centroid`, correctly rounded, with `Centroid`;
- `distance`, correctly rounded, with `Distance`;
- `intersection`, `union`, `difference` and `symmetricDifference`, exactly and snap rounded, with `Overlay`.

`area` is computed with `Area.fast`, in plain floating point arithmetic, as fast as JTS and with the same kind
of rounding errors. The results can differ from those of JTS in the last bits. The new `exactArea` returns the
correctly rounded area.

`length` is computed with `Length.fast`, which sums the same floating point segment lengths in the same order as
JTS, and gives the same results. The new `exactLength` returns the correctly rounded length.

`reverse` no longer goes through `JTSGeometryOperations`, and keeps the exterior ring of a polygon first
([details](#reverse-keeps-the-exterior-ring-of-a-polygon-first)).

`JTSGeometryOperations` itself is unchanged, apart from the new methods. To get the version 1 behaviour for all
operations, use it directly:

```java
ProjectedGeometryOperations ops = new JTSGeometryOperations();
```

The sections below describe where the new default gives different results.

### Predicates are exact

The predicates are decided exactly for the coordinates as given: no intersection point is rounded to decide the
topology. JTS `RelateOp`, used in version 1, rounds intersection points. It agrees with the exact result on
well-behaved data, but can differ:

- when vertices lie very close to (within a few ulps of) other segments or vertices, or segments cross very
  close to a vertex;
- for line strings that intersect themselves.

For example, the interiors of these two multi line strings share a segment. The exact DE-9IM matrix is
`101F00102`; JTS `RelateOp` computes `001F00102`:

```
MULTILINESTRING ((1 4, 2 5, 0 1, 2 3), (3 5, 5 5, 1 4, 3 4))
MULTILINESTRING ((6 2, 2 2, 1 1), (1 4, 5 5))
```

Unchanged from version 1:

- A predicate with an empty operand is false, except `disjoint`, and `equalsTopologically`, which is true for two
  empty geometries.
- Geometries with different coordinate reference systems are rejected with an `IllegalArgumentException`.

New: a NaN or infinite coordinate is rejected with an `IllegalArgumentException`. In version 1, JTS returned an
unspecified result.

### Geometry collections have union semantics

A geometry is now the union of its elements. This applies to `GeometryCollection`s with members of different
dimensions, and to members that overlap or touch:

- adjacent or overlapping polygons merge into one area, so a shared edge lies in the interior;
- lines and points that lie in an area are part of its interior;
- points that lie on a line are part of the line.

This is the semantics of the JTS 1.20 `RelateNG` engine, and coincides with the usual definition for geometries
that are valid by the Simple Features rules. Version 1 used JTS `RelateOp`, which has no union semantics: there,
the shared edge of two adjacent polygons in a collection is part of the boundary.

```java
Geometry<C2D> twoSquares = Wkt.fromWkt("GEOMETRYCOLLECTION (POLYGON ((0 0, 2 0, 2 2, 0 2, 0 0)), "
        + "POLYGON ((2 0, 4 0, 4 2, 2 2, 2 0)))", crs);
Geometry<C2D> line = Wkt.fromWkt("LINESTRING (1 1, 3 1)", crs);   // crosses the shared edge

ops.contains(twoSquares, line);   // version 1: false; now: true
```

The dimension of a collection, used by `crosses` and `overlaps`, is the highest dimension of its members, as
before.

### `convexHull` returns a counterclockwise polygon

Every turn of the convex hull is now decided with an exact orientation test. As before, the vertices are input
positions, with their Z and M values.

- The polygon is now **counterclockwise**, starting at the vertex with the smallest X (then Y) coordinate. JTS
  returned it clockwise. Code that depends on the order or orientation of the hull's vertices must be adapted;
  topological comparisons are not affected.
- As before, the result is an empty `GeometryCollection` for an empty geometry, a `Point` if all positions
  coincide, and a `LineString` between the two extreme positions if all positions are collinear.

```
convexHull(MULTIPOINT ((0 0), (4 0), (2 1), (4 4), (0 4)))
  version 1: POLYGON ((0 0, 0 4, 4 4, 4 0, 0 0))
  now:       POLYGON ((0 0, 4 0, 4 4, 0 4, 0 0))
```

### `boundary` orders the endpoints of a multi line string differently

The result of `boundary` has the same type and the same points as in version 1, with one difference: the boundary
of a `MultiLineString` lists its points in the order in which they first occur in the line strings. JTS sorted
them by X and then Y.

```
boundary(MULTILINESTRING ((5 5, 1 1), (3 3, 0 0)))
  version 1: MULTIPOINT ((0 0), (1 1), (3 3), (5 5))
  now:       MULTIPOINT ((5 5), (1 1), (3 3), (0 0))
```

The boundary of a heterogeneous `GeometryCollection` is still rejected with an `IllegalArgumentException` (with a
different message).

### `isSimple` detects overlapping elements of a multi line string

`isSimple` is exact. Version 1 used the deprecated `org.locationtech.jts.operation.IsSimpleOp`, which misses
elements of a `MultiLineString` that overlap another element completely (a duplicate, possibly reversed, or with
repeated positions). Such a multi line string is not simple: its elements meet in more than their endpoints.

```
isSimple(MULTILINESTRING ((3 1, 0 1), (3 3, 0 2, 1 3), (3 1, 0 1)))
  version 1: true
  now:       false
```

In a comparison on 20,000 random small line strings, multi line strings and multipoints, this was the only kind of
difference. As before, repeated consecutive positions are
ignored, and polygons are simple if their rings are simple.

### `centroid` is correctly rounded

The centroid of a polygonal geometry is now the double nearest to the exact value. JTS computes it in floating
point, so results can differ in the last bits; for nearly degenerate polygons (slivers) they can differ more, and
the JTS result is then the inaccurate one. The definition is unchanged: holes subtract from the area whatever the
orientation of the rings, and a polygon with zero area has the centroid of its rings.

The point returned by `centroid` has changed type:

- It now has the coordinate reference system of the geometry, with NaN for the coordinates other than X and Y.
  In version 1 it was a 2D point in the coordinate reference system registered for the SRID, even when the
  geometry had Z or M coordinates. Such a point was typed as `Point<P>` but held `C2D` positions, so that, for
  example, reading its Z coordinate as `C3D` failed with a `ClassCastException`.

```
centroid(POLYGON Z ((0 0 1, 4 0 1, 4 4 1, 0 4 1, 0 0 1)))   (SRID 31370 with a vertical axis)
  version 1: SRID=31370;POINT(2 2)       a C2D position
  now:       SRID=31370;POINT(2 2 NaN)   a C3D position
```

### `distance` is correctly rounded, and NaN for empty geometries

`distance` now returns the double nearest to the exact distance. JTS computes it in floating point, so results
can differ in the last bits. It is also much faster for large geometries: JTS `DistanceOp` compares all pairs of
segments, while `Distance` searches two R-trees (two polygons of 100,000 vertices: ≈ 3 ms instead of ≈ 1 s).

Two other changes:

- The distance to or from an empty geometry is NaN (in SQL/MM, `ST_Distance` is null). In version 1 it was 0,
  which cannot be told apart from the distance of intersecting geometries.
- The operands must have the same coordinate reference system, as for the predicates; otherwise `distance`
  throws an `IllegalArgumentException`. In version 1 the coordinates were compared regardless.

```
distance(POINT EMPTY, POINT (1 1))
  version 1: 0.0
  now:       NaN
```

### The set operations are exact and snap rounded

`intersection`, `union`, `difference` and `symmetricDifference` now use `Overlay` instead of the legacy JTS
`OverlayOp` (with snapping if needed). Every topological decision is exact, and the result is snap rounded to the
double grid, so it is always valid (see [Exact computational geometry](exact-cga.md#overlay)). The point set
semantics are the same, so in ordinary cases the results are the same point sets. The differences:

- **Geometry collections are accepted**, with union semantics: their members may overlap. Version 1 rejected
  collections with overlapping members (JTS throws a `TopologyException`).
- **Empty results are typed by the dimension of the result.** Version 1 returned an empty `Point` when an operand
  was empty. Now the intersection of a polygon with an empty polygon is an empty `Polygon`.
- **The result is normalised also when an operand is empty.** In version 1, the union with an empty geometry
  returned the other operand unchanged. Now it is the union of its elements: a multipolygon with overlapping
  members becomes a valid polygon. The new `unaryUnion` does the same for one geometry.
- **Z and M are kept.** A vertex keeps the Z and M of the input vertex (of the first operand if both have one),
  and a new vertex gets them interpolated along the segment of the first operand. Version 1 averaged the Z values
  of the two segments at a crossing, and lost M.
- **Shells are counterclockwise and holes clockwise**; JTS returns the reverse. Rings may start at another
  vertex.
- **Coordinates can differ in the last bits.** A crossing point is now the double nearest to the exact crossing.
- **Lines are merged** through nodes where only two result edges meet, except at the endpoints of input lines.

The polygons of the operands must be valid, as for the predicates. Invalid input does not throw, but the result is
then undefined.

The operations are about 1.5 to 2.5 times slower than JTS OverlayNG on large inputs, and comparable to the legacy
`OverlayOp` (see [Performance](exact-cga.md#overlay)).

### Fixed grids replace JTS precision models

Version 1 had no way to round results to a fixed precision, other than through JTS. The set operations now have
overloads with a `org.geolatte.geom.cga.Grid`, and there is a new `reducePrecision`:

```java
Grid mm = Grid.fixed("0.001");           // or Grid.fixed(0.001), or Grid.ofScale(1000)
Geometry<C2D> i = ops.intersection(a, b, mm);
Geometry<C2D> r = ops.reducePrecision(g, mm);
```

| JTS | geolatte-geom 2 |
|---|---|
| `new PrecisionModel(1000)` | `Grid.ofScale(1000)` or `Grid.fixed("0.001")` |
| `new PrecisionModel(-10)` (grid size 10) | `Grid.fixed(10)` |
| `new PrecisionModel()` (floating) | `Grid.DOUBLE` |
| `OverlayNG.overlay(a, b, op, pm)` | `ops.intersection(a, b, grid)`, etc., or `Overlay.overlay(a, b, op, grid)` |
| `GeometryPrecisionReducer.reduce(g, pm)` | `ops.reducePrecision(g, grid)` |

`JTS.toPrecisionModel(grid)` converts a `Grid` to a JTS `PrecisionModel`, for code that still calls JTS.

The cell size is an exact decimal, and coordinates are rounded exactly: halves round up as in JTS, but JTS
rounds `x * scale` in floating point, so a coordinate within an ulp of a half can round the other way (JTS rounds
0.0045 to 0.005 at scale 1000; the double 0.0045 is just below 0.0045, so `Grid` gives 0.004). A scale whose
reciprocal is not a finite decimal (such as 3) is rejected; use `Grid.fixed` with the cell size instead. Results
are valid, with every vertex on the grid; parts thinner than a cell are dropped, as in OverlayNG. See
[Fixed grids](exact-cga.md#overlay).

### `buffer` is exact, and has a style

`buffer` is computed with `org.geolatte.geom.cga.Buffer` instead of JTS `BufferOp`. The arcs are approximated in the
same way (8 segments per quadrant by default, vertices on the circle), but the noding and the union of the offset
curves are exact, so the result is always valid. New overloads take the style of the buffer and a grid:

```java
BufferParameters style = BufferParameters.DEFAULT.withEndCap(EndCap.FLAT).withJoin(Join.MITRE);
Geometry<C2D> b = ops.buffer(line, 2.5, style);
Geometry<C2D> onGrid = ops.buffer(line, 2.5, style, Grid.fixed("0.001"));
```

| JTS `BufferParameters` | geolatte-geom 2 `BufferParameters` |
|---|---|
| `setQuadrantSegments(q)` | `withQuadrantSegments(q)` (at least 1) |
| `CAP_ROUND`, `CAP_FLAT`, `CAP_SQUARE` | `EndCap.ROUND`, `EndCap.FLAT`, `EndCap.SQUARE` |
| `JOIN_ROUND`, `JOIN_MITRE`, `JOIN_BEVEL` | `Join.ROUND`, `Join.MITRE`, `Join.BEVEL` |
| `setMitreLimit(m)` | `withMitreLimit(m)` |
| `setSimplifyFactor(f)` (default 0.01) | `withSimplifyFactor(f)` (default 0.01, at most 0.1; only used with round joins) |
| `setSingleSided(true)` | not supported |
| `BufferOp.bufferOp(g, d, params)` | `ops.buffer(g, d, parameters)` or `Buffer.buffer(g, d, parameters)` |

`JTS.toBufferParameters(parameters)` converts them for code that still calls JTS.

The results differ from those of JTS:

- Both simplify the input by 1 % of the distance, but differently. `Buffer` uses exact Douglas-Peucker and
  offsets a chord that cut off vertices on the inside by d − h, so the result stays inside the exact buffer (and
  contains everything within d cos(3π / 8q) − 2h); JTS drops only vertices that turn toward the buffer, checks a
  sample of them, and offsets by d, so it can reach up to h beyond the buffer. JTS also skips offset points that lie
  very close together. The vertices therefore differ slightly (the areas typically agree to within 0.3 % of the
  distance × the length of the geometry).
- A buffer with a negative distance of a `GeometryCollection` unites its polygons first; JTS shrinks overlapping
  polygons separately.
- JTS drops the offset curve of a hole that the buffer closes, and with it the mitres of the hole's corners; `Buffer`
  keeps them, so a mitre at a sharp point of the polygon can reach beyond the hole.
- JTS can leave a hole in the buffer of a closed line string that crosses itself; `Buffer` does not.
- Where the input curves more tightly than the distance, JTS joins the offset segments with short "closing segments"
  near the vertex, which is fast but not guaranteed to cover the buffer. `Buffer` handles those vertices exactly,
  locally (see the timings in [exact-cga.md](exact-cga.md#buffer)).
- Z and M are not kept by either; the result has the coordinate reference system of the geometry, with NaN for Z
  and M if it has them.

### `isValid` is new

`isValid` follows the Simple Features rules, as JTS `IsValidOp` does, and is exact. `Validity.of(geometry)` also
reports the first problem found and its location.

### `reverse` keeps the exterior ring of a polygon first

`reverse` (now `cga.Reverse`, in both implementations; it never used JTS) reverses the positions of each ring of a
polygon and keeps the exterior ring first. In version 1 it also reversed the order of the rings, so a polygon with
holes came back with a hole as its exterior ring. Collections still get their elements in reverse order.

The SQL Server encoder, `Encoders.encode(geometry, true)`, now decides validity with the exact `cga.Validity`
instead of JTS, so it only marks a geometry differently where JTS got the validity wrong.

## `LineString.isRing()` requires simplicity

`LineString.isRing()` now follows `ST_IsRing`: a ring is a line string that is closed **and simple**. In version 1
it only checked that the line string was closed and not empty, so a closed line string that crosses itself was a
ring. It now returns false for such a line string, and for one with a NaN or infinite coordinate.

```java
LineString<C2D> bowTie = (LineString<C2D>) Wkt.fromWkt("LINESTRING (0 0, 2 2, 2 0, 0 2, 0 0)", crs);
bowTie.isRing();     // version 1: true; now: false
bowTie.isClosed();   // true, as before
```

Use `isClosed()` where only closure matters. `isRing()` now tests all segment pairs, which takes O(n log n) time
in the number of positions, where it took constant time before.

## Empty geometries follow SQL/MM

An empty geometry is the empty set. Where SQL/MM returns the null value, the library now returns an empty value of
the corresponding kind, never `null` (see the [manual](manual.md#empty-geometries)):

| | version 1 | now |
|---|---|---|
| `getDimension()` of an empty geometry | the dimension of its type (0 for an empty collection) | -1 |
| `Point.getPosition()`, `getStartPosition()`, `getEndPosition()` on an empty geometry | `IndexOutOfBoundsException` (or `ArrayIndexOutOfBoundsException`) | an empty position (`isEmpty()` true, NaN coordinates) |
| `getPositionN(i)`, `getGeometryN(i)`, `getInteriorRingN(i)` out of range | an exception exposing the internal layout | `IndexOutOfBoundsException` naming the index and the size |
| `locateAlong`, `locateBetween` without a matching measure, on a geometry with Z or M | `ArrayIndexOutOfBoundsException` | an empty `Point` |
| a collection of only empty members, e.g. `GEOMETRYCOLLECTION (POINT EMPTY)` | not empty, and `getCoordinateDimension()` threw a `NullPointerException` | empty, and it keeps its members |

Related changes to positions:

- Position sequence builders reject an empty position. In version 1 it was stored as a vertex with stale
  coordinates.
- An empty position equals only an empty position of the same class (an empty `C2D` used to equal an empty
  `G2D`). `Positions.equals2D` treats two empty positions as equal.

`Linear` (implemented by `LineString` and `MultiLineString`) has two new methods, `getStartPoint()` and
`getEndPoint()` (`ST_StartPoint`, `ST_EndPoint`). They return a `Point` with the Z and M values, which is empty for
an empty geometry. A class that implements `Linear` itself must add them.

## Closedness and linear rings

- `LineString.isClosed()` compares only the X and Y coordinates of the start and end position, as `ST_IsClosed`
  does. In version 1 it also compared Z and M, so a line whose ends differed only in M was not closed, and could
  not be used as a `LinearRing`. The new `is3DClosed()` also compares Z (`ST_3DIsClosed`).
- `MultiLineString` has `isClosed()` and `is3DClosed()`: true when it is not empty and all its elements are
  closed.
- A non-empty `LinearRing` needs at least 4 positions, as its error message already said; version 1 accepted 3.
  A `LinearRing` is still not required to be simple, so that invalid polygons can be decoded.

## Empty members of collections are kept in WKT and WKB

Empty members of a `MultiPoint`, `MultiLineString`, `MultiPolygon` or `GeometryCollection` are now written and read
back, as in `MULTIPOINT((1 2),EMPTY)` or `GEOMETRYCOLLECTION(POINT EMPTY)`:

- The WKB decoder reads the members of the multi types as full geometries. In version 1 an empty point in a
  `MultiPoint` was decoded as a NaN vertex (SFA, Postgis EWKB v2) or failed (Postgis EWKB v1, SAP HANA).
- The WKT decoder accepts `EMPTY` members in every dialect, and the SFA 1.1.0 encoder no longer drops empty
  points (it wrote `MULTIPOINT()` for a multipoint of empty points).
- In the Postgis EWKB v1 and SAP HANA dialects, which cannot represent an empty point, a top-level `POINT EMPTY`
  decodes as an empty `GeometryCollection` (Postgis) or `MultiPoint` (HANA). MySQL has no empty geometries; its
  encoder writes an empty `GeometryCollection`, as before.

## `NumericalMethods` is exact

`NumericalMethods.orientation`, `collinear`, `orient2d` and `isCounterClockwise` now use exact predicates (see
`cga.exact.Predicates`). In version 1 they used floating point determinants of the raw coordinates, which often got
the result wrong for nearly collinear positions with large coordinates (about 77% wrong in a test with projected
coordinates near (150000, 200000)). The results only change where the old ones were wrong.

- A NaN or infinite coordinate is now rejected with an `IllegalArgumentException`. In version 1, `orientation`
  then returned `Clockwise`, `collinear` returned false, and `orient2d` returned NaN, which made
  `isCounterClockwise` return false.
- `orient2d` returns -1, 0 or 1, also for very large coordinates, where the old computation could overflow.
- `isCounterClockwise` still throws an `IllegalArgumentException` for a ring with zero area.

These methods are also used by the Oracle SDO encoder (to orient the rings of polygons) and by the linearization of
circular arcs. Both now orient nearly degenerate rings and arcs correctly.

## Measured segment projection

The public `org.geolatte.geom.Vector` utility was removed. Use `MeasureGeometryOperations.measureAt`
for measure interpolation on measured points and lines. The query must use the geometry’s horizontal
units. For a non-empty geometry, an empty query position or a horizontal unit mismatch
raises `IllegalArgumentException`. A segment whose XY endpoints coincide contributes its
start measure. A point slightly off a long segment can now fall outside a zero tolerance
where rounding previously gave a distance of zero.

## `org.geolatte.geom.Circle` is removed

The class `org.geolatte.geom.Circle` was not used by the library, and its API was built on the JTS `Coordinate` and
`PrecisionModel`. Use `cga.CircularArcLinearizer` to linearize circular arcs, and `cga.Circle` for the circle
through three positions.

## Point and line string copy constructors

Reuse the immutable point wherever you previously called `new Point<>(point)`.
In a `Point` or `LineString` subclass whose constructor called `super(source)`, use
`super(source.getPositions(), source.getCoordinateReferenceSystem())` and recompile.
Use `new LinearRing<>(line)` to turn a line string into a ring with the same positions and CRS.
The constructor checks closure and minimum size for non-empty rings.

## Components are lists

`Polygon.components()` and the `components()` method of the geometry collections return an unmodifiable
`List` in place of an array: `List<LinearRing<P>>` for a polygon and `List<G>` for a collection of `G`.
The list is not a copy. Replace `components().length` with `components().size()` and `components()[i]`
with `components().get(i)`. To change the components, copy the list first, for example with
`new ArrayList<>(polygon.components())`.

`Polygon`, `MultiPoint`, `MultiLineString`, `MultiPolygon` and `GeometryCollection` each have a
constructor that takes a `List`. For a polygon the first ring of the list is the exterior ring. An
empty list is rejected, as an empty argument list is: use the constructor that takes a CRS.
A null member of a collection now throws `IllegalStateException`, where it threw
`NullPointerException` before.

The protected field `AbstractGeometryCollection.geometries` is private. The protected static methods
`Geometry.nestPositionSequences` and `Geometry.getCrs` take a `List` in place of an array.

## Simple geometry marker removal

For the built-in geometries, replace `geometry instanceof Simple` with
`!(geometry instanceof Complex<?, ?>)` to identify a point or line string, including a linear ring.

## GeometryOperation removal

Measure methods return their results directly. If your code used `GeometryOperation<R>`
to defer a calculation, use `Supplier<R>` and invoke it with `get()`.

## Position sequence builders

The fixed-size and variable-size builders now share one internal implementation.
Existing calls to the public factories work as before. Use `PositionSequenceBuilders.fixedSized(n, crs)`
when the sequence must contain exactly `n` positions. Building it early throws
`IllegalStateException`, and adding another position once it is full throws `IndexOutOfBoundsException`.
Use `PositionSequenceBuilders.variableSized(crs)` when the count is unknown. You can continue adding
positions after building a sequence, and each previously built sequence retains its contents.

## Position sequence copies and traversal

Reuse an immutable position sequence wherever you previously called `sequence.clone()`.
Use `sequence.spliterator()` in place of `sequence.splitIterator()`.
Replace `sequence.toList()` with `sequence.stream().toList()` for an unmodifiable list.
If the caller modifies the list, use `sequence.stream().collect(Collectors.toCollection(ArrayList::new))`.

## Visiting positions

Replace `sequence.accept(visitor)` with `sequence.forEach(action)`. An existing
`visit(Position)` method can be passed as `sequence.forEach(visitor::visit)`
after removing the `PositionVisitor` interface from the visitor class.

## Visiting raw coordinate tuples

The `LLAPositionVisitor` interface and `LLAPositionVisitors` utility were removed.
Replace `sequence.accept(llaVisitor)` with `sequence.forEachCoordinates(action)`.
To reuse an existing `visit(double[])` implementation, pass `visitor::visit`.
The action is a Java `Consumer` that receives one `double[]` per position, in sequence
order. Arrays contain ordinates in native units and may be reused. Copy the array
inside the callback if you need to keep the tuple. Replace
`sequence.accept(LLAPositionVisitors.mkCombiningVisitor(builder))` with
`sequence.forEachCoordinates(builder::add)` for a builder with the same layout and axis units.

## Position sequences are no longer JTS coordinate sequences

In version 1 the position sequences of a geometry implemented the JTS `CoordinateSequence`, and `JTS.to` handed
them to JTS as they were. So JTS code that changed coordinates in place, such as
`JTS.to(geometry).apply(filter)`, changed the geolatte geometry (and its `equals` and `hashCode`), although
geometries are immutable. Now `JTS.to` wraps the positions in a view that still copies no coordinates, but copies
them on the first write. JTS sees the same coordinates as before.

- Code that casts `geometry.getPositions()` to `CoordinateSequence` must use `JTS.to(geometry)` and take the
  coordinate sequence of the JTS geometry, or read the positions directly. The JTS-only methods (`getX(int)`,
  `getOrdinate`, `getCoordinate(int)` returning a JTS `Coordinate`, `setOrdinate`, `toCoordinateArray`,
  `expandEnvelope`, `getMeasures`) are gone from the position sequences; the new
  `PositionSequence.getCoordinate(position, index)` returns one coordinate without creating a position.
- Only the `org.geolatte.geom.jts` package and `JTSGeometryOperations` still use JTS: the rest of the library runs
  without JTS on the class path.

## JTS is an optional dependency

Only the `org.geolatte.geom.jts` package and `JTSGeometryOperations` use JTS; the rest of the library runs without
JTS on the class path. So `jts-core` is now an optional dependency of `geolatte-geom`, and no longer comes with it.
If you use `JTS`, `JTSGeometryOperations` or JTS itself, declare it yourself, in a version compatible with the one
geolatte-geom is built against (1.19.0):

```xml
<dependency>
    <groupId>org.locationtech.jts</groupId>
    <artifactId>jts-core</artifactId>
    <version>1.19.0</version>
</dependency>
```

Without it, these classes fail with a `NoClassDefFoundError` when they are first used.

## Operations on geographic geometries are new

Version 1 had no operations for geometries in a geographic coordinate reference system: they had to be transformed
to a projected system first. Version 2.0 adds `GeographicGeometryOperations` (from
`GeometryOperations.geographicGeometryOperations()`), with the predicates, `relate`, `isSimple`, `isValid`,
`boundary`, the set operations, `buffer`, `convexHull`, `pointOnSurface`, and `length`, `perimeter`, `area` and
`distance` on the ellipsoid, in metres (see the [manual](manual.md#operations-on-geographic-geometries)). As for
projected geometries, the set operations and `buffer` have overloads with a `Grid`, here a fixed grid in degrees
such as `Grid.fixed("0.000001")`, and `reducePrecision` rounds a geometry to such a grid
([Fixed grids](manual.md#fixed-grids)). Nothing existing changes. If you replace queries on PostGIS `geography` with these operations, these are the differences:

| | PostGIS `geography` | `GeographicGeometryOperations` |
|---|---|---|
| Edges | great circle arcs on a sphere, applied to geodetic coordinates | great elliptic arcs on the ellipsoid: the same edges |
| Polygon interior | each ring bounds the smaller of its two regions, whatever its orientation | to the left of each ring (the orientation rule); a polygon can be larger than a hemisphere |
| Topological decisions | floating point | exact |
| `ST_Length`, `ST_Perimeter`, `ST_Distance` of points | geodesic distances on the spheroid (or on the sphere with `use_spheroid = false`) | the same, with `EarthModel.SPHEROID` (default) or `SPHERE` |
| `ST_Area` | with geodesic edges (GeographicLib) | with great elliptic edges |
| `ST_Buffer`, `ST_Intersection`, `ST_Union`, `ST_Difference` | computed in a planar projection chosen for the input ("best SRID") | computed on the ellipsoid |
| `ST_SnapToGrid`, `ST_ReducePrecision` | for `geometry` only: cast, and round longitude and latitude as planar coordinates; `ST_SnapToGrid` can return invalid geometries | `reducePrecision`, and the set operations and `buffer` with a `Grid` in degrees: valid results, rounded on the ellipsoid |

**The orientation rule.** A ring that PostGIS reads as a small region can, when it is clockwise, mean the rest of
the world here. Convert PostGIS data with `fromPostGisOrientation`, which orients each ring so that it bounds its
smaller region. The other way round, polygons that the operations return are always oriented correctly, but a
polygon larger than a hemisphere (for instance the difference of the whole world and a country) cannot be stored as
such in PostGIS `geography`, which reads it as the smaller region.

**Area.** The area between a great elliptic arc and the geodesic with the same endpoints makes the two areas
differ, by up to about ⅔ × length × separation per edge: 4·10⁴ m² for a 100 km edge, and 4·10⁷ m² for a 1,000 km
edge. Measured at 45° N, a triangle with a 100 km edge differs by 2.8·10⁴ m² (a relative 2·10⁻⁵), one with a
1,000 km edge by 2.9·10⁷ m² (2·10⁻⁴), and a 1° square by 1.1·10³ m² (10⁻⁷). If your edges are meant as geodesics,
densify them first with `densifyGeodesic`.

**Overlay and buffer.** PostGIS transforms the operands to a projection, computes there, and transforms back, so its
results depend on the projection, and its edges are straight in the projection. The geographic operations compute
with the edges on the ellipsoid: the results differ in their vertices and, for large geometries, near the poles or
across the antimeridian, in their shape.

## New API

The following is new and does not change existing behaviour:

- `org.geolatte.geom.cga.exact`:
  - `Predicates`: exact orientation, in-circle, segment intersection, distance comparisons and ring orientation;
  - `Constructions`: correctly rounded segment intersections and circumcenters;
  - `Summation`: exact sums of (products of) doubles, with correctly rounded values and quotients;
  - `PolygonMoments`: the correctly rounded area and centroid of polygon rings;
  - `MinimumDistance` and `LengthSum`: the correctly rounded distance and length;
  - `RoundingCell`: exact predicates on the rounding cells of double points, for snap rounding;
  - `GridCell`: exact predicates on the cells of a fixed decimal grid, and exact rounding to it;
  - building blocks: `Interval`, `ExactSum`, `Essa`.
- `org.geolatte.geom.cga`:
  - `Relate`, `PreparedRelate`, `IntersectionMatrix`, `Location` and `PointLocator`;
  - `Simplicity`, `Validity` and `Boundary`;
  - `Area`, `Centroid`, `Distance`, `Length` and `PointOnSurface`;
  - `Overlay`: intersection, union, difference, symmetric difference, unary union and precision reduction, on the
    double grid or a fixed `Grid`;
  - `Grid`: the double grid, and fixed grids with a decimal cell size (`Grid.fixed`, `Grid.ofScale`);
  - `Buffer` and `BufferParameters`: the buffer, with the JTS and PostGIS styles, on the double grid or a fixed
    `Grid`;
  - `ConvexHull`, `DouglasPeucker` (optionally preserving topology), `DelaunayTriangulation` and
    `VoronoiDiagram`.
- `LineSegment.classifyIntersection`, `intersects` and `intersection`, with the new `SegmentIntersection` and
  `SegmentIntersectionResult`.
- `GeographicGeometryOperations` and `DefaultGeographicGeometryOperations`, and
  `GeometryOperations.geographicGeometryOperations()`: operations on geographic geometries (see
  [above](#operations-on-geographic-geometries-are-new)).
- `org.geolatte.geom.cga.geographic`: `GeographicRelate`, `GeographicValidity`, `GeographicSimplicity`,
  `GeographicBoundary`, `GeographicOverlay` (with `reducePrecision`), `GeographicBuffer`, `GeographicArea`,
  `GeographicDistance`, `GeodesicMeasures`, `GeodesicDensifier`, `PostGisOrientation` and `NVector`, with the set
  operations and the buffer also on fixed grids of longitudes and latitudes; and in
  `org.geolatte.geom.geodesic`, a modified copy of GeographicLib-Java 2.1, which keeps its MIT licence (see
  [Licensing](licensing.md)).
- `org.geolatte.geom.index.PackedRTree`: a static R-tree over 2D bounding boxes (see the
  [manual](manual.md#spatial-index)).
- `LineString.is3DClosed()`, `MultiLineString.isClosed()` and `is3DClosed()`, and `Linear.getStartPoint()` and
  `getEndPoint()`.
- `PositionSequence.getCoordinate(position, index)`: one coordinate of a position, without creating the position.

The dependencies are unchanged: GeographicLib is included in the library, not a dependency.
