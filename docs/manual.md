# Manual

This manual describes the geometry model and the main APIs of `geolatte-geom`. If you are new to the library, start
with the [Quick start](quick-start.md). If you upgrade from version 1, read [Migrating from version 1](migration.md).

The code examples assume these imports:

```java
import org.geolatte.geom.*;
import org.geolatte.geom.crs.*;

import static org.geolatte.geom.builder.DSL.*;
import static org.geolatte.geom.crs.CoordinateReferenceSystems.*;
```

Contents:

1. [Design principles](#design-principles)
2. [Positions](#positions)
3. [Coordinate Reference Systems](#coordinate-reference-systems)
4. [Geometries](#geometries)
5. [Creating geometries](#creating-geometries)
6. [Bounding boxes](#bounding-boxes)
7. [Geometry operations](#geometry-operations)
8. [Coordinate transformations](#coordinate-transformations)
9. [Encoding and decoding](#encoding-and-decoding)
10. [JTS interop](#jts-interop)
11. [Features](#features)
12. [Space-filling curves](#space-filling-curves)
13. [Spatial index](#spatial-index)
14. [Geometry generators](#geometry-generators)

## Design principles

- **Immutable.** Positions, geometries, bounding boxes and coordinate reference systems cannot be changed after
  creation. Every operation returns a new object.
- **Typed by coordinate reference system.** Every geometry has a `CoordinateReferenceSystem`, and its Java type carries
  the `Position` type of that system. A `Point<G2D>` (longitude/latitude) and a `Point<C2D>` (projected x/y) are
  different types, so the compiler stops you from mixing them.
- **Operations are separate from the model.** Spatial analysis lives in operation classes, not in methods on
  `Geometry`. This allows different implementations for projected and geographic coordinates (see
  [Geometry operations](#geometry-operations)).
- **Based on the standards.** The model follows the
  [Simple Feature Access (1.2.1) specification](https://portal.ogc.org/files/?artifact_id=25355) and ISO 19107.

## Positions

A `Position` is a tuple of coordinates that specify a position relative to a coordinate reference system. It corresponds
to the concept of **direct position** in the Simple Feature and ISO-19107 specifications.

The coordinate space can be 2-, 3- or 4-dimensional. The first two dimensions are used to specify a point on the earth's
surface. The third dimension usually represents altitude or elevation, and the fourth a measurement.

There are two major types of 2D coordinate reference systems. `GeographicCoordinateReferenceSystem`s specify points on
the earth's surface using geodetic coordinates (longitude and latitude). `ProjectedCoordinateReferenceSystem`s use
cartesian coordinates (x and y) on a projected plane.

From these 2D base systems we can construct higher-dimensional systems by adding a
`VerticalCoordinateReferenceSystem` for elevation and/or a `LinearCoordinateReferenceSystem` for a (user-defined)
measurement (see [Coordinate Reference Systems](#coordinate-reference-systems)).

Consequently, the instantiable (2D) types of `Position` are `G2D` (geodetic coordinates) and `C2D` (cartesian
coordinates) in a geographic, resp. projected coordinate reference system. Subtypes of `G2D` for the higher dimensional
coordinate reference systems are `G3D` (position + elevation), `G2DM` (position + measure), and `G3DM`. For `C2D` a
parallel hierarchy exists. This leads to the following class hierarchy.

![Position Class Diagram](resources/positions_hierarchy.png)

### Creating positions

The DSL has a short factory method for each position type:

| Method                 | Position type |
|------------------------|---------------|
| `g(lon, lat)`          | `G2D`         |
| `g(lon, lat, h)`       | `G3D`         |
| `gM(lon, lat, m)`      | `G2DM`        |
| `g(lon, lat, h, m)`    | `G3DM`        |
| `c(x, y)`              | `C2D`         |
| `c(x, y, z)`           | `C3D`         |
| `cM(x, y, m)`          | `C2DM`        |
| `c(x, y, z, m)`        | `C3DM`        |

When the position type is only known at run time, use `Positions.mkPosition`, which picks the position type of the
coordinate reference system:

```java
G2D pos = Positions.mkPosition(WGS84, 4.35, 50.85);
```

### Empty positions

A position created without coordinates (e.g. `new G2D()`) is *empty*: `isEmpty()` returns `true` and all its
coordinates are `Double.NaN`. Empty positions are used for empty bounding boxes and similar "no value" cases.

## Coordinate Reference Systems

For many operations a `CoordinateReferenceSystem` is required. The most important ways to create or get hold of a
`CoordinateReferenceSystem` instance are:

- Using one of the statically declared systems in the `CoordinateReferenceSystems` class
- Finding the system by its [EPSG](https://epsg.org/home.html) code in the `CrsRegistry`
- Building one yourself with the factory methods in `CoordinateReferenceSystems`

### Predefined systems

`CoordinateReferenceSystems` declares:

| Constant              | Position type | Description                                                   |
|-----------------------|---------------|---------------------------------------------------------------|
| `WGS84`               | `G2D`         | WGS 84 longitude/latitude (EPSG:4326)                         |
| `ETRS89`              | `G2D`         | ETRS89 longitude/latitude (EPSG:4258)                         |
| `WEB_MERCATOR`        | `C2D`         | WGS 84 / Pseudo-Mercator (EPSG:3857)                          |
| `PROJECTED_2D_METER`  | `C2D`         | A generic projected system in meters, without an EPSG code    |
| `PROJECTED_2DM_METER` | `C2DM`        | `PROJECTED_2D_METER` with a measure axis                      |
| `PROJECTED_3D_METER`  | `C3D`         | `PROJECTED_2D_METER` with a vertical axis                     |
| `PROJECTED_3DM_METER` | `C3DM`        | `PROJECTED_2D_METER` with a vertical and a measure axis       |

The generic `PROJECTED_*` systems have SRID -1. They are what you get when you decode WKT or WKB without an SRID, and
they are convenient for working with plain cartesian coordinates.

### The CRS registry

`CrsRegistry` holds the definitions of more than 8000 coordinate reference systems from the EPSG database, loaded from
the `spatial_ref_sys.txt` resource included in the library.

```java
// typed lookups
ProjectedCoordinateReferenceSystem lambert72 = CrsRegistry.getProjectedCoordinateReferenceSystemForEPSG(31370);
Geographic2DCoordinateReferenceSystem etrs89 = CrsRegistry.getGeographicCoordinateReferenceSystemForEPSG(4258);

// untyped lookup, with a fallback for unknown codes (pass null to get null instead)
CoordinateReferenceSystem<?> crs = CrsRegistry.getCoordinateReferenceSystemForEPSG(31370, WGS84);

boolean known = CrsRegistry.hasCoordinateReferenceSystemForEPSG(31370);
```

Coordinate reference systems are identified by a `CrsId`, which combines an authority and a code (`CrsId.valueOf(4326)`
is `EPSG:4326`). You can register your own systems with `CrsRegistry.registerCoordinateReferenceSystem(crs)`, after
which they can be looked up like the built-in ones.

### Adding vertical and measure axes

You can create higher-dimensional coordinate reference systems by adding a vertical or linear system. The result is a
`CompoundCoordinateReferenceSystem`.

```java
CoordinateReferenceSystem<C2D> crs2D = CrsRegistry.getProjectedCoordinateReferenceSystemForEPSG(31370);
CoordinateReferenceSystem<C3D> crsZ = crs2D.addVerticalSystem(LinearUnit.METER, C3D.class);
CoordinateReferenceSystem<C3DM> crsZM = crsZ.addLinearSystem(LinearUnit.METER, C3DM.class);
```

When you only know the required dimensions at run time, `CoordinateReferenceSystems.adjustTo(crs, hasZ, hasM)` adds or
removes the vertical and measure axes as needed. `crs.hasZ()` and `crs.hasM()` tell you which axes a system has.

### Building systems yourself

The factory methods `mkProjected`, `mkGeographic`, `mkVertical` and `mkLinear` in `CoordinateReferenceSystems` create
simple systems with a given unit (and optionally a `CrsId`), and `combine` builds compound systems from them.

To create a system from a Well-Known Text definition, use the `CrsWktDecoder`. It reads the WKT format for spatial
reference systems defined in OGC Simple Features and ISO/IEC 13249-3 (SQL/MM Spatial, subclause 14.1.9), which is
also the format of the `srtext` column in the Postgis `spatial_ref_sys` table. The second argument is the SRID to
assign to the decoded system.

```java
import org.geolatte.geom.codec.CrsWktDecoder;

String wktDefinition = """
        PROJCS["Belge 1972 / Belgian Lambert 72",
            GEOGCS["Belge 1972",
                DATUM["Reseau_National_Belge_1972",
                    SPHEROID["International 1924", 6378388, 297]],
                PRIMEM["Greenwich", 0],
                UNIT["degree", 0.0174532925199433]],
            PROJECTION["Lambert_Conformal_Conic_2SP"],
            PARAMETER["standard_parallel_1", 51.16666723333333],
            PARAMETER["standard_parallel_2", 49.8333339],
            PARAMETER["latitude_of_origin", 90],
            PARAMETER["central_meridian", 4.367486666666666],
            PARAMETER["false_easting", 150000.013],
            PARAMETER["false_northing", 5400088.438],
            UNIT["metre", 1]]
        """;

CoordinateReferenceSystem<?> fromWkt = new CrsWktDecoder().decode(wktDefinition, 31370);
// a ProjectedCoordinateReferenceSystem with CrsId EPSG:31370 and position type C2D
```

The decoder also accepts the common extensions to this grammar that are used in the EPSG definitions: `AUTHORITY`,
`AXIS`, and `TOWGS84` in the `DATUM`. Include the `TOWGS84` parameters if you need
[datum shifts](#coordinate-transformations) for the system. A decoded system is not registered automatically; call
`CrsRegistry.registerCoordinateReferenceSystem(crs)` if you want to look it up by its code later.

## Geometries

A `Geometry` is a topologically closed set (in the mathematical sense) of `Position`s. The instantiable `Geometry`
subclasses all specify this set using one or more boundaries. The boundaries in turn are specified by interpolation
between consecutive elements in a list of `Position`s. These `Position`s are called the _vertices_ of the
`Geometry`.

A distinctive feature of this library is that the `Geometry` class is parameterized by `Position` type. This means
that e.g. a `Point<C2D>` is a different type than `Point<G2D>`. This ensures that it is always explicit what the
coordinates mean (projected or geodetic), and what types of operation make sense. E.g. the Euclidean distance on the
plane works for projected coordinates, but makes no sense for geodetic coordinates.

The instantiable subclasses of `Geometry` are:

- `Point`: a single position
- `LineString`: a 1-dimensional curve specified by linear interpolation between its vertices
- `LinearRing`: a closed `LineString`, used for the boundaries of polygons
- `Polygon`: a 2-dimensional space enclosed by an outer `LinearRing`, minus the space enclosed by any inner
  `LinearRing`s
- `MultiPoint`: a collection of `Point`s
- `MultiLineString`: a collection of `LineString`s
- `MultiPolygon`: a collection of `Polygon`s
- `GeometryCollection`: a collection of `Geometry`s

### Common properties

Every geometry offers:

| Method                                        | Returns                                                         |
|-----------------------------------------------|-----------------------------------------------------------------|
| `getCoordinateReferenceSystem()`, `getSRID()` | the coordinate reference system and its EPSG code               |
| `getGeometryType()`                           | the `GeometryType` (`POINT`, `LINESTRING`, …)                   |
| `getDimension()`                              | the topological dimension (0 for points, 1 for lines, 2 for areas, -1 for empty geometries) |
| `getCoordinateDimension()`, `hasZ()`, `hasM()` | the number of coordinates per position, and which axes exist   |
| `isEmpty()`                                   | whether the geometry has no positions                           |
| `getNumPositions()`, `getPositionN(i)`, `getPositions()` | the vertices                                         |
| `getBoundingBox()`                            | the bounding box (see [Bounding boxes](#bounding-boxes))       |
| `getPositionClass()`                          | the `Position` type                                             |

The subclasses add type-specific accessors:

- `Point`: `getPosition()`
- `LineString` and `MultiLineString`: `getStartPosition()`, `getEndPosition()`, `getStartPoint()`, `getEndPoint()`,
  `isClosed()`, `is3DClosed()`; `LineString` also has `isRing()` (closed and simple)
- `Polygon`: `getExteriorRing()`, `getNumInteriorRing()`, `getInteriorRingN(i)`
- `MultiPoint`, `MultiLineString`, `MultiPolygon`, `GeometryCollection`: `getNumGeometries()`, `getGeometryN(i)`,
  `components()`, and they are `Iterable` over their components

### Empty geometries

Every geometry type has an empty variant (`POINT EMPTY`, `LINESTRING EMPTY`, …), created with the `Geometries.mkEmpty*`
methods. The semantics of empty geometries follow ISO/IEC 13249-3 (SQL/MM Spatial): an empty geometry is the empty
set. Where SQL/MM returns the null value, the library returns an empty value of the corresponding kind, never `null`:

- geometry-valued accessors return an empty geometry: `LineString.getStartPoint()` on an empty line is an empty
  `Point`, and `Polygon.getExteriorRing()` on an empty polygon is an empty ring;
- position-valued accessors return an [empty position](#empty-positions): `Point.getPosition()`,
  `LineString.getStartPosition()` and `getEndPosition()` on an empty geometry return a position of the right class
  with `isEmpty()` true and `NaN` coordinates;
- `getDimension()` returns -1, and `isClosed()`, `isRing()` and `is3DClosed()` return `false`.

Only indexed access with an index out of range throws: `getPositionN(i)`, `getGeometryN(i)` and
`getInteriorRingN(i)` throw an `IndexOutOfBoundsException` naming the index and the size.

A collection whose members are all empty, such as `MULTIPOINT(EMPTY,EMPTY)` or `GEOMETRYCOLLECTION(POINT EMPTY)`, is
itself empty (`isEmpty()` is `true` and `getDimension()` is -1), but keeps its members: `getNumGeometries()` counts
them, and they are written in WKT and WKB.

`isClosed()` on a `MultiLineString` is `true` only when it is non-empty and all its members are closed. `isClosed()`
ignores Z and M coordinates; `is3DClosed()` also compares the Z coordinate.

### Casting and changing the coordinate reference system

Decoders and other generic code often return a `Geometry<?>`. Use `as(Class)` to cast it to the expected position type;
it throws a `ClassCastException` if the position type doesn't match.

```java
Geometry<?> decoded = Wkt.fromWkt("SRID=4326;POINT(4.35 50.85)");
Geometry<G2D> geometry = decoded.as(G2D.class);
```

`toCrs(crs, defaultValue)` and the static `Geometry.forceToCrs(geometry, crs, defaultValue)` return a copy of a
geometry with a different coordinate reference system, **without transforming the coordinates**. Use them to
relabel a geometry, or to add or drop coordinate axes; new axes are filled with the default value. To actually
convert coordinates between systems, see [Coordinate transformations](#coordinate-transformations).

```java
Point<G2D> pnt = point(WGS84, g(4.35, 50.85));
CoordinateReferenceSystem<G3D> wgs84Z = WGS84.addVerticalSystem(LinearUnit.METER, G3D.class);
Geometry<G3D> pntZ = Geometry.forceToCrs(pnt, wgs84Z, 10.0);
// SRID=4326;POINT(4.35 50.85 10)
```

### Equality

`Geometry.equals()` returns `true` when two geometries have the same position type, the same coordinate reference
system, the same geometry type and exactly the same coordinates. Two empty geometries with the same position type are
always equal.

For other notions of equality, use a `GeometryEquality` implementation:

- `GeometryPositionEquality` compares geometries position by position, using a pluggable `PositionEquality`
  (`ExactPositionEquality` or `WithinTolerancePositionEquality`)
- `ApproximateGeometryEquality` is a shorthand for a `GeometryPositionEquality` that compares coordinates within a
  given tolerance

```java
GeometryEquality approx = new ApproximateGeometryEquality(0.01);
approx.equals(point(WGS84, g(1, 1)), point(WGS84, g(1.001, 1)));   // true
point(WGS84, g(1, 1)).equals(point(WGS84, g(1.001, 1)));            // false
```

Topological equality (the same point set, whatever the vertices or their order) is a spatial predicate:
`equalsTopologically` in [Geometry operations](#geometry-operations).

### Visitors

`Geometry.accept(GeometryVisitor)` walks a geometry's structure. A `GeometryVisitor` has a `visit` method for `Point`,
`LineString`, `Polygon` and geometry collections. To process individual vertices, call `accept(PositionVisitor)` on the
geometry's `PositionSequence`.

## Creating geometries

### The DSL

The `DSL` class is the most concise way to create geometries. Pass the coordinate reference system to the outer method;
nested elements (rings, the parts of multi-geometries) are written without it.

```java
Point<G2D> pnt = point(WGS84, g(4.33, 53.21));

LineString<G2D> line = linestring(WGS84, g(4.43, 53.21), g(4.44, 53.20), g(4.45, 53.19));

// a polygon with a hole
Polygon<C2D> withHole = polygon(PROJECTED_2D_METER,
        ring(c(0, 0), c(10, 0), c(10, 10), c(0, 10), c(0, 0)),
        ring(c(2, 2), c(4, 2), c(4, 4), c(2, 4), c(2, 2)));

MultiPoint<G2D> points = multipoint(WGS84, g(1, 1), g(2, 2));

MultiLineString<G2D> lines = multilinestring(WGS84,
        linestring(g(1, 1), g(2, 2)),
        linestring(g(3, 3), g(4, 4)));

MultiPolygon<C2D> polygons = multipolygon(PROJECTED_2D_METER,
        polygon(ring(c(0, 0), c(1, 0), c(1, 1), c(0, 0))),
        polygon(ring(c(5, 5), c(6, 5), c(6, 6), c(5, 5))));

GeometryCollection<G2D> collection = geometrycollection(WGS84,
        point(g(1, 1)),
        linestring(g(1, 1), g(2, 2)));
```

`point(crs)`, `linestring(crs)`, `multipoint(crs)` etc. without positions create empty geometries.

### The `Geometries` factory

When the DSL doesn't fit, for instance when the parts are created separately, use the static `mk*` methods of
`Geometries`: `mkPoint`, `mkLineString`, `mkLinearRing`, `mkPolygon`, `mkMultiPoint`, `mkMultiLineString`,
`mkMultiPolygon`, `mkGeometryCollection`, and `mkEmpty*` for each type. `mkGeometry(Class, parts)` creates a geometry
whose type is only known at run time.

### Position sequences

To build geometries from your own data, collect the coordinates in a `PositionSequence` with a
`PositionSequenceBuilder`. Use `fixedSized(n, positionClass)` when you know the number of positions in advance, and
`variableSized(positionClass)` otherwise.

```java
PositionSequence<C2D> seq = PositionSequenceBuilders.variableSized(C2D.class)
        .add(0, 0)
        .add(1, 1)
        .toPositionSequence();
LineString<C2D> fromSeq = Geometries.mkLineString(seq, PROJECTED_2D_METER);
```

## Bounding boxes

`Geometry.getBoundingBox()` returns a `Box`: the smallest axis-aligned box that contains all positions of the
geometry, in **all** its coordinate dimensions. A `Box` supports `union`, `intersect`, `contains`, `intersects` and
`within`. An empty geometry has an empty box (`isEmpty()` returns `true`, the corner positions are empty).

```java
Polygon<C2D> square = polygon(PROJECTED_2D_METER, ring(c(0, 0), c(10, 0), c(10, 10), c(0, 10), c(0, 0)));
Box<C2D> box = square.getBoundingBox();
// lower-left (0, 0), upper-right (10, 10)
```

> **`Box` or `Envelope`?** The library also has an older `Envelope` class, returned by `Geometry.getEnvelope()`.
> `Envelope` is a 2D (XY) envelope: it only takes the first two coordinates into account. For geometries with Z or M
> coordinates, the Z and M values of an `Envelope` are meaningless, and `contains`/`intersects` ignore them. Use `Box`
> unless an API requires an `Envelope`, as the JTS envelope conversion and the
> [space-filling curves](#space-filling-curves) do.

Neither class handles bounding boxes that cross the antimeridian.

## Geometry operations

The [Simple Feature specification](https://portal.ogc.org/files/?artifact_id=25355) specifies a number of spatial query
and analysis operations as methods on the `Geometry` classes. From a design standpoint, declaring these operations as
methods has several drawbacks:

- Some operations need very different implementations in case of projected vs. geographic coordinate reference systems.
- It precludes the possibility of having alternative implementations for the operations with perhaps very different
  performance or correctness properties

For these reasons the spatial operations are separated into their own classes. Three types are supported:

- `ProjectedGeometryOperations`: operations on projected (planar) geometries (i.e. `C2D` and subtypes)
- `GeographicGeometryOperations`: operations on geographic (longitude/latitude) geometries (i.e. `G2D` and
  subtypes), on the ellipsoid (see [Operations on geographic geometries](#operations-on-geographic-geometries))
- `MeasureGeometryOperations`: operations specific to projected (planar) geometries with a Measure (i.e. `C2DM`,
  `C3DM`)

You get an implementation from the `GeometryOperations` factory class. For projected geometries there are two:

- `DefaultProjectedGeometryOperations`, the default. It computes the predicates, `isSimple`, `isValid`, `boundary`
  and `convexHull` exactly, `pointOnSurface` with an exact check that the point is inside, and `distance`,
  `centroid`, `exactArea`, `exactLength` and `exactPerimeter` correctly rounded (see
  [Exact computations](#exact-computations)). It computes the set operations (`intersection`, `union`,
  `difference`, `symmetricDifference` and `unaryUnion`) exactly, with the result snap rounded to the double grid,
  or to a fixed grid (and `reducePrecision`), and `buffer` with exact noding, so its result is always valid.
  `area`, `length` and `perimeter` are computed in plain floating point. It does not use JTS.
- `JTSGeometryOperations` delegates the operations to JTS (`reverse` excepted, which needs no JTS). Create one with `new JTSGeometryOperations()` if you
  need the results of version 1 (see [Migrating from version 1](migration.md)).

### Operations on projected geometries

| Kind           | Methods                                                                                     |
|----------------|---------------------------------------------------------------------------------------------|
| Predicates     | `intersects`, `disjoint`, `touches`, `crosses`, `within`, `contains`, `overlaps`, `covers`, `coveredBy`, `equalsTopologically`, `relates` (with a DE-9IM pattern) |
| Well-formedness | `isSimple`, `isValid`                                                                      |
| Set operations | `intersection`, `union`, `difference`, `symmetricDifference`, `unaryUnion`, each also with a `Grid`; `reducePrecision` |
| Measurements   | `distance`, `length` and `exactLength` (linear geometries), `area`, `exactArea`, `perimeter` and `exactPerimeter` (polygonal geometries) |
| Constructions  | `buffer` (also with `BufferParameters` and a `Grid`), `convexHull`, `centroid` and `pointOnSurface` (polygonal geometries), `boundary`, `reverse` |

`length` and `exactLength` accept only linear geometries (`LineString`, `MultiLineString`), and `area` and `centroid` only polygonal
ones (`Polygon`, `MultiPolygon`), as do `perimeter`, `exactPerimeter` and `pointOnSurface`; this is enforced at
compile time.

`area` is computed in plain floating point: it is fast, but its error is not bounded, and can be large for
slivers and other nearly degenerate polygons. `exactArea` returns the same area correctly rounded (the double
nearest to the exact value); it is about ten times slower. Likewise, `length` is the floating point sum of the
segment lengths (as in JTS), and `exactLength` the correctly rounded length, about five times slower.

`perimeter` and `exactPerimeter` are the sum of the lengths of all rings, computed like `length` and
`exactLength`; they are NaN for an empty geometry.

`distance` is correctly rounded. It is 0 for geometries that intersect, and NaN if a geometry is empty.

`pointOnSurface` returns a point in the interior of a polygonal geometry (an empty point if it is empty).

The set operations return the point set for which the operation holds, so the result can mix dimensions: the
intersection of two squares that share a side is a `LineString`, and the union of a polygon and a point outside
it is a `GeometryCollection`. The operands can be geometry collections, whose members may overlap; `unaryUnion`
merges the members of one geometry. The result is always valid, its vertices are input vertices or the doubles
nearest to crossing points, and it keeps the Z and M of the operands (interpolated at new vertices). An empty
result is an empty geometry of the dimension of the result, such as `POLYGON EMPTY` for the intersection of two
disjoint polygons.

To round the result to a fixed precision, pass a `Grid` (from `org.geolatte.geom.cga`): `Grid.fixed("0.001")` (or
`Grid.ofScale(1000)`) rounds every vertex to a millimetre grid. Snapping to the grid can make operands meet, and
parts thinner than a cell are dropped; the result is still valid. `reducePrecision(geometry, grid)` rounds a
single geometry to a grid and makes it valid.

```java
Grid mm = Grid.fixed("0.001");
Geometry<C2D> union = ops.union(a, b, mm);
Geometry<C2D> reduced = ops.reducePrecision(geometry, mm);
```

A predicate with an empty operand is false, except `disjoint`, which is then true, and `equalsTopologically`, which
is true for two empty geometries. The operands must have the same coordinate reference system; otherwise an
`IllegalArgumentException` is thrown.

```java
ProjectedGeometryOperations pgo = GeometryOperations.projectedGeometryOperations();

Polygon<C2D> sq = polygon(PROJECTED_2D_METER, ring(c(0, 0), c(10, 0), c(10, 10), c(0, 10), c(0, 0)));
Point<C2D> center = point(PROJECTED_2D_METER, c(5, 5));

boolean inside = pgo.contains(sq, center);              // true
boolean within = pgo.within(center, sq);                // true
boolean viaMatrix = pgo.relates(sq, center, "T*****FF*"); // true: the DE-9IM pattern for "contains"
boolean valid = pgo.isValid(sq);                         // true
double area = pgo.area(sq);                              // 100.0
double distance = pgo.distance(sq, point(PROJECTED_2D_METER, c(13, 14)));   // 5.0
Point<C2D> centroid = pgo.centroid(sq);                  // POINT(5 5)
Geometry<C2D> buffered = pgo.buffer(center, 1.0);        // a polygon approximating a circle
Geometry<C2D> shrunk = pgo.buffer(sq, -1.0);             // the square shrunk by 1 on each side
Geometry<C2D> flat = pgo.buffer(linestring(PROJECTED_2D_METER, c(0, 0), c(10, 0)), 1.0,
        BufferParameters.DEFAULT.withEndCap(EndCap.FLAT));   // the rectangle (0 -1, 10 -1, 10 1, 0 1)
```

#### Exact computations

The exact operations decide every result for the coordinates as given, treating each double as an exact number. No
intersection point is rounded to decide a topological relation, so the answer does not depend on rounding errors,
even for nearly degenerate data such as vertices within a few ulps of a segment. NaN and infinite coordinates are
rejected with an `IllegalArgumentException`.

The predicates treat a geometry as the union of its elements. This matters for a `GeometryCollection` (or an
invalid multi geometry) whose elements touch or overlap: adjacent polygons form one area, with their shared edge in
the interior, and points and lines that lie in an area are part of its interior.

```java
Geometry<C2D> twoSquares = geometrycollection(PROJECTED_2D_METER,
        polygon(ring(c(0, 0), c(2, 0), c(2, 2), c(0, 2), c(0, 0))),
        polygon(ring(c(2, 0), c(4, 0), c(4, 2), c(2, 2), c(2, 0))));
LineString<C2D> line = linestring(PROJECTED_2D_METER, c(1, 1), c(3, 1));   // crosses the shared edge

pgo.contains(twoSquares, line);   // true
```

The exact algorithms are also available directly, in the `org.geolatte.geom.cga` package:

- `Relate` computes the DE-9IM `IntersectionMatrix` of two geometries, and the predicates;
- `PreparedRelate` tests one geometry against many others, reusing its index;
- `PointLocator` locates a point (interior, boundary or exterior) of a geometry;
- `Validity.of(geometry)` tells why a geometry is invalid, and where;
- `Simplicity`, `Boundary` and `ConvexHull` back `isSimple`, `boundary` and `convexHull`;
- `Area` and `Centroid` compute the area and centroid of any geometry, correctly rounded (the double nearest to
  the exact value); `Area.fast` computes the area in plain floating point;
- `PointOnSurface` computes a point in the interior of any geometry with polygons (and a vertex of lines or a
  point otherwise);
- `Distance` computes the correctly rounded distance between two geometries, and `Length` the length of any
  geometry (the perimeter of polygons), correctly rounded with `Length.of` or in floating point with
  `Length.fast`;
- `Overlay` computes the set operations, snap rounded to the double grid or to a fixed `Grid`, and
  `reducePrecision`;
- `Buffer` computes the buffer, with the style of `BufferParameters`, as a valid polygon. With round joins it first
  simplifies the input by 1 % of the distance (`withSimplifyFactor`, 0 to turn it off); the result stays inside the
  exact buffer.

```java
import org.geolatte.geom.cga.*;

PreparedRelate prepared = PreparedRelate.of(sq);
boolean hit = prepared.intersects(center);             // true

Polygon<C2D> bowTie = polygon(PROJECTED_2D_METER, ring(c(0, 0), c(2, 2), c(2, 0), c(0, 2), c(0, 0)));
Validity validity = Validity.of(bowTie);
validity.getProblem();                                 // RING_SELF_INTERSECTION
validity.getX();                                       // 1.0: the self-intersection at (1, 1)
```

See [Exact computational geometry](exact-cga.md) for the guarantees, the algorithms and their performance.

### Operations on geographic geometries

`GeographicGeometryOperations` computes on the ellipsoid of the coordinate reference system (WGS 84 if the CRS has
no datum), in metres and square metres. It is the counterpart of `ProjectedGeometryOperations`, with the same
guarantees: the topological decisions are exact for the positions as represented (see *Positions* below), and the
constructions are valid.

```java
GeographicGeometryOperations ggo = GeometryOperations.geographicGeometryOperations();
```

| Kind           | Methods                                                                                     |
|----------------|---------------------------------------------------------------------------------------------|
| Predicates     | `intersects`, `disjoint`, `touches`, `crosses`, `within`, `contains`, `overlaps`, `covers`, `coveredBy`, `equalsTopologically`, `relate` (the DE-9IM matrix), `relates` (with a pattern) |
| Well-formedness | `isSimple`, `isValid`                                                                      |
| Set operations | `intersection`, `union`, `difference`, `symmetricDifference`, `unaryUnion`, `complement`, each also with a `Grid`; `reducePrecision` |
| Measurements   | `length` (linear geometries), `area` and `perimeter` (polygonal geometries), `distance`; each also with an `EarthModel` |
| Constructions  | `buffer` (also with `BufferParameters`, an `EarthModel` and a `Grid`), `convexHull`, `pointOnSurface` (polygonal geometries), `boundary`, `reverse` |
| Utilities      | `densifyGeodesic`, `fromPostGisOrientation`                                                 |

#### The model

**Edges.** An edge between two vertices is the shorter *great elliptic arc*: the section of the ellipsoid by the
plane through its centre and the two vertices (`getEdgeModel()` returns `GREAT_ELLIPTIC`). It is the edge model of
SQL Server's `geography` type, and in effect that of PostGIS `geography` and BigQuery, which apply spherical
formulas to geodetic coordinates. For this model every topological decision can be made exactly (`getPrecision()`
returns `Precision.EXACT`). A great elliptic arc lies close to the geodesic between the same vertices: at most 6.6 mm
away for a 10 km edge, 0.66 m for 100 km and 66 m for 1,000 km. If your edges are meant as geodesics, densify them
first: `densifyGeodesic(geometry, 0.01)` inserts vertices so that every edge lies within 1 cm of the geodesic.

**Polygons** follow the *orientation rule*: the interior lies to the left of each ring, seen from outside the
ellipsoid. So the exterior ring is counterclockwise and the holes are clockwise, and a polygon can be larger than a
hemisphere: a clockwise exterior ring encloses the complement of the region it bounds counterclockwise, and
`reverse` turns a polygon without holes into the closure of its complement. (The complement of a polygon with holes
is a multipolygon, which `complement` computes; the `reverse` of such a polygon is not valid.) A polygon can contain a pole or cross the
antimeridian without special treatment. Data that follows the PostGIS convention (each ring bounds the smaller of its two
regions, whatever its orientation) is converted with `fromPostGisOrientation`.

**Positions.** Two positions are the same if they are the same point on the ellipsoid: the poles at any longitude,
and the longitudes −180 and 180. Consecutive positions must not be antipodal, as the edge between them is not
defined. Latitudes must be in [−90, 90]; longitudes wrap around. Z and M play no role in the decisions; the set
operations carry them to their result.

A position is represented by a vector that is computed from its longitude and latitude, in the direction of the
normal of the ellipsoid to within 5·10⁻¹⁶ rad (3 nm). The decisions are exact for these vectors.
- Positions with the same longitude lie exactly on one meridian, and positions with latitude 0 exactly on the
  equator: the points (10, 10), (10, 20) and (10, 30) are collinear, and a point on a meridian edge intersects it.
  Tiles on a grid of degrees whose edges are meridians share those edges exactly.
- Positions that are on another great ellipse in real arithmetic can be found slightly off it.
- A parallel other than the equator is not a great ellipse: an edge between two positions of the same latitude
  bulges towards the pole, and tiles do not share such edges unless they have the same vertices on them.

**The CRS.** `length`, `perimeter`, `area` and the `distance` between points convert other angular units to
degrees. The topological operations (the predicates,
`isSimple`, `isValid`, `boundary`, the set operations, `buffer`, `convexHull`, `pointOnSurface`, and `distance`
between geometries other than two points) require a CRS in degrees, because converting another unit would move the vertices. Operations on two
geometries with different CRSs throw an `IllegalArgumentException`.

**Earth models.** The measures and `buffer` take an optional `EarthModel`. `SPHEROID`, the default, uses the
ellipsoid: lengths and distances are geodesic distances, computed with
[GeographicLib](https://geographiclib.sourceforge.io/) to within 15 nm. `SPHERE` uses the sphere of radius
(2a + b)/3 (6,371,008.8 m for WGS 84) with the geodetic latitude, as PostGIS does with `use_spheroid = false`.
Topology is the same for both.

#### Measures

- `length` and `perimeter` sum the geodesic lengths of the edges. This is also the length of the great elliptic
  edges, to within 2·10⁻⁸ relative for edges up to 1,000 km.
- `area` is the area enclosed by the great elliptic edges, to within 1.2·10⁻⁸ m² per metre of perimeter plus a
  relative 10⁻¹⁵.
- `distance` is the minimum geodesic distance between the geometries, to within max(1 µm, 10⁻⁹ × distance), and 0
  if they intersect. Between two points it is the geodesic distance.

These accuracies hold for every edge, also one that is nearly half a turn long. Such an edge is sensitive to its
endpoints, though. The operations represent a position to within 3 nm. If the endpoints of an edge are within 1 m
of being antipodal, a change of an endpoint by that much can move the middle of the edge by about 2 cm, and by about
20 m if they are within 1 mm. All operations use the same representation, so their results agree with each other.

The length and area of an empty geometry are 0, its perimeter and the distance to it are NaN.

#### Topological operations

The predicates, `relate`, `isSimple`, `isValid` and `boundary` behave as for projected geometries: a geometry is the
union of its elements, and the boundary of lines follows the Mod-2 rule. The set operations return the point set
for which the operation holds, possibly as a `GeometryCollection` of mixed dimensions. The results are closed: the
difference of a line and a point on it is the whole line. A result that is the whole ellipsoid cannot be
represented as a `Polygon`, and throws an `IllegalArgumentException`.

`complement` returns the rest of the ellipsoid: the closure of the points that are not in the geometry, which is
the ellipsoid minus the interior of its polygons, as a `Polygon` or `MultiPolygon`. Lines and points do not change
it, and a geometry without polygons throws, since its complement is the whole ellipsoid. For a polygon without
holes it is the same as `reverse`; the complement of a polygon with a hole consists of two polygons, the outside
of the exterior ring and the hole.

The operation is decided exactly, on the geometries as given: geometries that are disjoint have an empty
intersection, however close they are, and a part of one geometry that is not in the result leaves no trace in it.
The result is then snap rounded to double longitudes and latitudes. Its vertices are the vertices of the input
that lie on it, which do not move, and the points where its parts cross or end on each other, which move at most
6.4 nm. Every part of its boundary and of its lines stays within 7 nm of where it is exactly, and the result is
valid. Two effects of the rounding remain: parts of the result that are within 6.4 nm of each other without
touching can be joined (the union of two such lines), and parts thinner than that can vanish.

`buffer` returns the points within a distance in metres of the geometry (|d| between 1 µm and 5,000 km, or 0; on a
body smaller than the earth also at most 0.8 b²/a), with the styles of
`BufferParameters`. A negative distance erodes the polygons. Round joins and caps are chords of true geodesic
circles, built slightly inside: the result lies within the distance of the geometry, and contains the points
within (1 − 10⁻³) d cos(3π/8q) − 2h − 10⁻⁷ m of it, with q the segments per quadrant and h the simplification
tolerance.
As in the plane, round joins first simplify the input by 1 % of the distance (`withSimplifyFactor`, 0 to turn it
off), so with the defaults the result contains the points within 96.8 % of d; without simplification, 98.8 %.

`convexHull` is exact, as in the plane: its vertices are positions of the geometry. Convex means convex for the
edges of this model: the hull contains, with any two of its points, the great elliptic arc between them, not the
geodesic. It is only defined for a geometry within an open hemisphere. Otherwise, for example for antipodal
positions, positions spread around the globe, or a polygon larger than a hemisphere, the smallest convex set that
contains it is the whole ellipsoid, which a polygon cannot represent, and `convexHull` throws an
`IllegalArgumentException`.

`pointOnSurface` returns a point in the interior of a polygonal geometry, decided exactly as in the plane, also
for a polygon that contains a pole, crosses the antimeridian or is larger than a hemisphere (an empty point if the
geometry is empty).

```java
import org.geolatte.geom.GeographicGeometryOperations.EarthModel;

Polygon<G2D> belgium = polygon(WGS84, ring(g(2.5, 49.5), g(6.4, 49.5), g(6.4, 51.5), g(2.5, 51.5), g(2.5, 49.5)));
Point<G2D> brussels = point(WGS84, g(4.35, 50.85));
Point<G2D> paris = point(WGS84, g(2.35, 48.86));

boolean in = ggo.contains(belgium, brussels);          // true
double d = ggo.distance(brussels, paris);              // 263,940 m: the geodesic distance
double ds = ggo.distance(brussels, paris, EarthModel.SPHERE);   // 263,647 m
double a = ggo.area(belgium);                          // 6.2·10¹⁰ m²
double toBox = ggo.distance(paris, belgium);           // 72,012 m: to the southern edge
Geometry<G2D> zone = ggo.buffer(brussels, 10_000);    // a 32-gon inside the 10 km geodesic circle
Geometry<G2D> rest = ggo.difference(belgium, zone);    // a polygon with a hole

// a polygon around the north pole, and its complement
Polygon<G2D> arctic = polygon(WGS84, ring(g(0, 66.5), g(90, 66.5), g(180, 66.5), g(-90, 66.5), g(0, 66.5)));
boolean pole = ggo.contains(arctic, point(WGS84, g(0, 90)));    // true
Polygon<G2D> south = ggo.reverse(arctic);              // everything south of the ring

// a polygon with a lake: its complement is the rest of the world, and the lake
Polygon<G2D> island = polygon(WGS84, ring(g(0, 0), g(8, 0), g(8, 8), g(0, 8), g(0, 0)),
        ring(g(2, 2), g(2, 6), g(6, 6), g(6, 2), g(2, 2)));
Geometry<G2D> water = ggo.complement(island);          // a MultiPolygon of two polygons

// the triangle of three cities; the hull of south would be the whole ellipsoid, and throws
Geometry<G2D> hull = ggo.convexHull(multipoint(WGS84, g(4.35, 50.85), g(2.35, 48.86), g(6.13, 49.61)));
Point<G2D> label = ggo.pointOnSurface(south);           // a point south of the ring
```

Note that the ring of `arctic` has edges of about 3,700 km. As great elliptic arcs, they bend away from the
parallel of 66.5° towards the pole, to 72.9° in the middle; densify such edges (or use more vertices) if you
mean the parallel.

#### Fixed grids

The set operations and `buffer` have overloads with a `Grid`, as for projected geometries, and `reducePrecision`
rounds a single geometry to a grid and makes it valid. `Grid.DOUBLE` is the snap rounding described above, and
the default. A fixed grid such as `Grid.fixed("0.000001")` rounds the result to longitudes and latitudes that are
multiples of the cell size g, read in degrees (the doubles nearest to them, as for projected grids). The cell size
must lie between 10⁻¹⁰ and 1 and divide 90, so that the poles and the antimeridian are nodes of the grid; other
cell sizes throw an `IllegalArgumentException`.

The operation is still decided exactly on the input, and only its result is rounded, now with a snap radius ρ of
0.71 g degrees of arc: half the diagonal of a cell at the equator, and about the same distance on the ground at
every latitude. For g = 10⁻⁶ it is 7.9 cm.
- The result is valid, and every vertex is a node of the grid. At the poles the longitude is 0, and a longitude
  of −180 becomes 180.
- Each vertex of the exact result moves to its *owner*, the nearest vertex of the rounded result, at most ρ away.
  That is usually the node of its own longitude and latitude, but not always: near the poles the cells narrow, and
  another node can be nearer.
- The boundary, lines and points of the result lie within 1.1 ρ (8.7 cm for g = 10⁻⁶) of those of the exact
  result, and the other way round.
- Parts of the result within ρ of each other can be joined, and parts thinner than about a cell are dropped.

Rounding a result again can change it, as in the plane: an edge of the result can pass within ρ of a vertex. The
rounding uses caps of radius ρ around the nodes instead of the cells of the grid, because a cell bounded by
parallels is not convex on the ellipsoid; see [Geographic fixed grids](geographic-fixed-grid.md).

`buffer` on a fixed grid is the buffer on the double grid, rounded as by `reducePrecision`. It can therefore reach
up to 1.1 ρ beyond the distance, as the projected buffer on a fixed grid can. The rounding needs a position farther
than 2.2 ρ from the input; on a coarse grid, input that covers the globe densely may leave none, and the operation
throws an `IllegalArgumentException`.

```java
import org.geolatte.geom.cga.BufferParameters;
import org.geolatte.geom.cga.Grid;

Grid micro = Grid.fixed("0.000001");                   // 10⁻⁶ degrees: ρ is 7.9 cm
Geometry<G2D> restOnGrid = ggo.difference(belgium, zone, micro);   // vertices with at most 6 decimals
Geometry<G2D> p = ggo.reducePrecision(point(WGS84, g(4.3517103, 50.8466123)), micro);  // POINT(4.35171 50.846612)
Geometry<G2D> pole = ggo.reducePrecision(point(WGS84, g(37.25, 89.9999996)), micro);  // POINT(0 90)
Geometry<G2D> zoneOnGrid = ggo.buffer(brussels, 10_000, BufferParameters.DEFAULT, EarthModel.SPHEROID, micro);
```

On a fixed grid the set operations take up to 1.7 times as long as on the double grid, and `buffer` up to a
quarter longer.

The algorithms are also available directly, in `org.geolatte.geom.cga.geographic`: `GeographicRelate`,
`GeographicValidity` (which tells why a geometry is invalid, and where), `GeographicSimplicity`,
`GeographicBoundary`, `GeographicOverlay`, `GeographicArea`, `GeographicDistance`, `GeographicBuffer`,
`GeodesicMeasures`, `GeodesicDensifier` and `PostGisOrientation`. The design, the proofs of the guarantees and
measurements of the performance against the projected operations are described in
[Geographic operations](geographic-operations.md) and the notes it links to.

### Operations on measured geometries

Measured geometries carry an M value at each vertex, for instance a distance along a road (linear referencing).

| Method                                             | Result                                                                  |
|----------------------------------------------------|-------------------------------------------------------------------------|
| `locateAlong(geometry, m)`                         | the points with measure `m`                                             |
| `locateBetween(geometry, m1, m2)`                  | the parts with measures between `m1` and `m2`                           |
| `measureAt(geometry, position, tolerance)`         | the measure at a position on (or within tolerance of) the geometry      |
| `measureOnLength(geometry, mClass, keepBeginMeasure)` | a copy of a geometry with measures set to the length along the geometry |
| `minimumMeasure(geometry)`, `maximumMeasure(geometry)` | the smallest and largest measure                                    |

```java
MeasureGeometryOperations mgo = GeometryOperations.measureGeometryOperations();
LineString<C2DM> road = linestring(PROJECTED_2DM_METER, cM(0, 0, 0), cM(10, 0, 1), cM(20, 0, 2));

Geometry<C2DM> section = mgo.locateBetween(road, 1.5, 1.8);  // MULTILINESTRINGM((15 0 1.5,18 0 1.8))
Geometry<C2DM> atM = mgo.locateAlong(road, 1.5);             // MULTIPOINTM((15 0 1.5))
double m = mgo.measureAt(road, new C2D(15, 0), 0.01);        // 1.5

LineString<C2D> unmeasured = linestring(PROJECTED_2D_METER, c(0, 0), c(10, 0), c(20, 0));
Geometry<C2DM> measured = mgo.measureOnLength(unmeasured, C2DM.class, false);
// LINESTRINGM(0 0 0,10 0 10,20 0 20)
```

## Coordinate transformations

`TransformOperations.from(source, target)` creates a `TransformOperation` that converts positions from one coordinate
reference system to another. Apply it to positions with `forward` (and `reverse` for the other direction), or to whole
geometries with a `TransformVisitor`.

```java
import org.geolatte.geom.crs.trans.*;

CoordinateReferenceSystem<C2D> lambert72 = CrsRegistry.getProjectedCoordinateReferenceSystemForEPSG(31370);
TransformOperation<G2D, C2D> op = TransformOperations.from(WGS84, lambert72);

// a single position
C2D projected = op.forward(g(4.35, 50.85));

// a whole geometry
Point<G2D> brussels = point(WGS84, g(4.35, 50.85));
TransformVisitor<G2D, C2D> visitor = new TransformVisitor<>(op);
brussels.accept(visitor);
Geometry<C2D> transformed = visitor.getTransformed();
// SRID=31370;POINT(148679.448... 171066.810...)
```

`EnvelopeTransform.forward` and `reverse` return the XY bounds of all four transformed corners.
For affine operations, these bounds enclose the entire transformed rectangle, including after a
rotation or shear. With a nonlinear projection, an edge can curve beyond the corner bounds.

Supported transformations:

- **Map projections:** Lambert Conformal Conic (2SP), as used by e.g. Belgian Lambert 72 (EPSG:31370) and
  Lambert-93 (EPSG:2154), and Pseudo-Mercator (EPSG:3857, `WEB_MERCATOR`).
- **Datum shifts:** between geographic systems, using the 7-parameter `TOWGS84` (position vector) values from the
  system definitions. Both systems must have `TOWGS84` parameters, or be WGS 84; otherwise `TransformOperations.from`
  throws an `IllegalArgumentException`.
- Vertical and measure axes are carried over unchanged.

Other projections are not supported. Creating a transformation to or from a system with any other projection (for
example the UTM zones, which use Transverse Mercator) with `TransformOperations.from` or
`CoordinateOperations.transform` throws an `UnsupportedTransformException`.

> **Warning.** Systems declaring the `Mercator_1SP` projection, such as World Mercator (EPSG:3395), are computed with
> the spherical Pseudo-Mercator formulas, which is only correct for EPSG:3857.

## Encoding and decoding

### WKT and WKB

The `Wkt` and `Wkb` classes convert geometries to and from Well-Known Text and Well-Known Binary.

```java
import org.geolatte.geom.codec.*;

Point<G2D> pnt = point(WGS84, g(4.35, 50.85));

String wkt = Wkt.toWkt(pnt);                              // "SRID=4326;POINT(4.35 50.85)"
Geometry<?> parsed = Wkt.fromWkt("SRID=4326;POINT(4.35 50.85)");
Geometry<G2D> withCrs = Wkt.fromWkt("POINT(4.35 50.85)", WGS84);

ByteBuffer wkb = Wkb.toWkb(pnt);                          // Postgis EWKB, little-endian
String hex = wkb.toString();                              // "0101000020E6100000..."
Geometry<?> decoded = Wkb.fromWkb(ByteBuffer.from(hex));
ByteBuffer sfaBigEndian = Wkb.toWkb(pnt, ByteOrder.XDR, Wkb.Dialect.SFA_1_2_1);
```

`ByteBuffer` and `ByteOrder` are the library's own classes (in `org.geolatte.geom`), not those from `java.nio`. Create a
`ByteBuffer` from a byte array or a hex string with `ByteBuffer.from(...)`.

Text or bytes without an SRID decode to one of the generic `PROJECTED_*` systems, unless you pass a coordinate
reference system to `fromWkt`/`fromWkb`. For repeated conversions, you can create a reusable encoder or decoder with
`Wkt.newEncoder(dialect)`, `Wkt.newDecoder(dialect)` and the `Wkb` equivalents.

Empty geometries are written as `POINT EMPTY`, `MULTIPOINT EMPTY`, etc. Empty members of a collection are kept, as
in `MULTIPOINT((1 2),EMPTY)` or `GEOMETRYCOLLECTION(POINT EMPTY)`, and the decoders accept these forms in every dialect.
In WKB an empty point is encoded as a point with `NaN` coordinates, except in the Postgis EWKB v1 and SAP HANA
dialects, which have no such representation: there a top-level `POINT EMPTY` decodes as an empty `GeometryCollection`
(Postgis) or `MultiPoint` (HANA), while an empty point inside a `MultiPoint` is restored as an empty `Point`. MySQL has
no representation for empty geometries at all; its encoder writes an empty `GeometryCollection` instead.

### Dialects

| WKT dialect (`Wkt.Dialect`) | WKB dialect (`Wkb.Dialect`)       | Used by                                        |
|-----------------------------|-----------------------------------|------------------------------------------------|
| `POSTGIS_EWKT_1` (default)  | `POSTGIS_EWKB_1`, `POSTGIS_EWKB_2` (default) | Postgis (EWKT/EWKB, with an embedded SRID) |
| `SFA_1_1_0`                 | `SFA_1_1_0`                       | OGC Simple Features 1.1.0 (2D only: Z and M are dropped) |
| `SFA_1_2_1`                 | `SFA_1_2_1`                       | OGC Simple Features 1.2.1 (`POINT Z`, `POINT M`, …) |
| `MYSQL_WKT`                 | `MYSQL_WKB`                       | MySQL                                          |
| `HANA_EWKT`                 | `HANA_EWKB`                       | SAP HANA                                       |
| `DB2_WKT`                   |                                   | IBM DB2                                        |

For historical and practical reasons, the defaults are the Postgis dialects.

### Database formats

For databases that use their own storage format, the `org.geolatte.geom.codec.db` packages contain dedicated codecs.
These are mainly used by [Hibernate Spatial](https://hibernate.org/orm/), but can be used directly.

| Database                        | Encode                                            | Decode                                      |
|---------------------------------|---------------------------------------------------|---------------------------------------------|
| Oracle (`SDO_GEOMETRY`)         | `oracle.Encoders.encode(geometry)` → `SDOGeometry`, or `encode(geometry, connection, typeFactory)` → JDBC `Struct` | `oracle.Decoders.decode(struct)` |
| SQL Server (`GEOMETRY`)         | `sqlserver.Encoders.encode(geometry)` → `byte[]`  | `sqlserver.Decoders.decode(bytes)`          |
| SQL Server (`GEOGRAPHY`)        | `sqlserver.GeographyEncoders.encode(geometry)` → `byte[]` | `sqlserver.GeographyDecoders.decode(bytes)` |
| DB2 (CLOB with EWKT)            | `new db2.Db2ClobEncoder().encode(geometry)` → `String` | `new db2.Db2ClobDecoder(srid).decode(clob)` |
| Postgis, MySQL, SAP HANA        | `Wkb.toWkb(geometry, dialect)`                    | `Wkb.fromWkb(bytes, dialect)`               |

## JTS interop

Because JTS has been the dominant geometry library in the Java ecosystem, JTS interoperability has been a major concern.
The `JTS` class supports conversion from/to JTS `Geometry` instances.

JTS is an optional dependency of geolatte-geom: only the `org.geolatte.geom.jts` package and `JTSGeometryOperations`
use it. To use them, add `org.locationtech.jts:jts-core` (1.19.0) to your own dependencies.

```java
import org.geolatte.geom.jts.JTS;

// Geolatte to JTS
org.locationtech.jts.geom.Point jtsPoint = JTS.to(point(WGS84, g(4.32, 53.12)));
// ... and back
org.geolatte.geom.Point<?> glPnt = JTS.from(jtsPoint);
// or if you know the CRS in advance
org.geolatte.geom.Point<G2D> glPnt2 = JTS.from(jtsPoint, WGS84);
```

- `JTS.to(geometry)` sets the SRID of the JTS geometry to the SRID of the coordinate reference system, and reuses
  one JTS `GeometryFactory` per SRID. Pass your own factory with `JTS.to(geometry, geometryFactory)`.
- `JTS.from(jtsGeometry)` looks up the JTS SRID in the `CrsRegistry`. If the SRID is not registered, it creates a
  generic projected 2D system with that SRID and registers it (SRID 0 maps to the generic `PROJECTED_*` systems).
  Vertical and measure axes are added when the JTS coordinates have Z or M values.
- `JTS.from(jtsGeometry, crs)` uses the given coordinate reference system instead.
- `JTS.to(envelope)` and `JTS.from(jtsEnvelope, crs)` convert between `Envelope` and the JTS `Envelope`.
- `JTS.to(geometry)` copies no coordinates: the JTS geometry reads them from the positions of the geolatte geometry.
  When JTS changes coordinates in place (for example `Geometry.apply(CoordinateSequenceFilter)`), the JTS sequence
  first copies them, so the geolatte geometry never changes. `JTS.from` of a JTS geometry made by `JTS.to` (or by
  JTS operations through its geometry factory) shares the positions again, unless JTS changed them.

## Features

The `Feature` and `FeatureCollection` interfaces model the GeoJSON concepts of a feature (a geometry, an id, a map of
properties and an optional bounding box) and a collection of features.

```java
public interface Feature<P extends Position, ID> {
    Geometry<P> getGeometry();
    ID getId();
    Map<String, Object> getProperties();
    Box<P> getBbox();
}
```

`geolatte-geom` only defines these interfaces. The GeoJSON modules provide implementations (`GeoJsonFeature` and
`GeoJsonFeatureCollection` in `geolatte-geojson-core`) and serialize them; see the
[`geolatte-geojson-jackson2`](../json-jackson2/README.md) and [`geolatte-geojson-jackson3`](../json-jackson3/README.md)
modules. You can also implement the interfaces on your own domain classes.

## Space-filling curves

A Morton code (Z-order code) labels a cell in a rectangular quadtree. A `MortonContext` defines
the projected extent, its CRS, and a depth from 0 through 31. Both axis spans must be finite and
positive. On each axis, the nominal leaf size (span divided by 2<sup>depth</sup>) must be at least
the largest spacing between adjacent `double` coordinates inside that interval. Choose a shallower
depth if the requested grid exceeds this resolution.

Each digit selects a child, starting at the root: `0` southwest, `1` northwest, `2` southeast,
and `3` northeast. Leading zeros are significant. The empty string denotes the entire extent.
`ofPosition` uses only X and Y and returns exactly `depth` digits. Supply positions in the
context's CRS, since a bare position carries no CRS identifier. At each split, the east or north
child owns the dividing line. Points on the extent's maximum X or Y belong to the last column or row.

```java
import org.geolatte.geom.curve.*;

MortonContext<C2D> ctx = new MortonContext<>(new Envelope<>(0, 0, 100, 100, PROJECTED_2D_METER), 4);
MortonCode<C2D> morton = new MortonCode<>(ctx);

Polygon<C2D> sq = polygon(PROJECTED_2D_METER, ring(c(0, 0), c(10, 0), c(10, 10), c(0, 10), c(0, 0)));
morton.ofGeometry(sq);                 // "000"
morton.ofPosition(new C2D(90, 90));    // "3330"
morton.envelopeOf("3");                // the upper-right quadrant: (50, 50) - (100, 100)
```

`ofEnvelope` returns the deepest cell whose **closed bounds** contain the entire envelope.
An envelope can touch a child's edge and still fit in that child. If it lies entirely on a dividing
line, it goes east or north on that axis, just as a point does. `ofGeometry` applies this rule to
the geometry's XY envelope. Both require non-empty inputs in the context's CRS and extent.

For every valid code `s`, `morton.ofEnvelope(morton.envelopeOf(s))` equals `s`, including
`"0"` and the root `""`. In the opposite direction, `morton.envelopeOf(morton.ofEnvelope(e))`
returns a cell containing `e`. It equals `e` exactly when `e` is already a cell's bounds.
At depth zero every valid spatial input encodes as `""`. Codes may contain only digits `0`
through `3`, up to the context depth. Invalid inputs raise `IllegalArgumentException`.

Codes can serve as sortable spatial-index keys when generated in the same context. A prefix
identifies a node and its descendants. Nearby points on opposite sides of a root split can differ
in their first digit. For intersection queries, visit cells whose closed bounds intersect the
query envelope, including cells that touch it only at an edge or corner. Check geometries stored
at each visited node, including ancestors, and filter candidates by the actual geometry predicate.

`HilbertCurve` maps the cells of a 2<sup>order</sup> × 2<sup>order</sup> grid to their position along a Hilbert
curve, which visits every cell once and always moves to an adjacent cell. Sorting along it keeps nearby items
together better than the Morton order, which jumps between quadrants; that helps to bulk load an index, to batch
spatial work, or to insert points into a triangulation. The exact computations of `org.geolatte.geom.cga` use it
for their R-trees and triangulations.

```java
HilbertCurve.index(1, 1, 1);           // 2: the order 1 curve visits (0, 0), (0, 1), (1, 1), (1, 0)
HilbertCurve.cell(2, 1);               // {1, 1}

// the indices of points, sorted along a curve over their bounding box
int[] order = HilbertCurve.order(xs, ys);

// or sort a list in place, here geometries by the centre of their envelope
HilbertCurve.sort(geometries,
        g -> (g.getEnvelope().lowerLeft().getX() + g.getEnvelope().upperRight().getX()) / 2,
        g -> (g.getEnvelope().lowerLeft().getY() + g.getEnvelope().upperRight().getY()) / 2);
```

`order` and `sort` use a grid of 2<sup>16</sup> × 2<sup>16</sup> cells over the bounding box; points in the same
cell keep their original order. `index` and `cell` take orders up to 31.

## Spatial index

`PackedRTree` in `org.geolatte.geom.index` is a static R-tree over items with 2D bounding boxes, for fast lookup of
the items whose box intersects a query box. The tree is bulk-loaded with the Sort-Tile-Recursive algorithm, which
gives a balanced tree with nearly full nodes. Once built it is immutable and can be queried from several threads.

```java
import org.geolatte.geom.index.PackedRTree;

PackedRTree<Feature<C2D, String>> index = PackedRTree.<Feature<C2D, String>>builder()
        .add(feature1, 0, 0, 10, 10)
        .add(feature2, 5, 5, 20, 20)
        .build();

List<Feature<C2D, String>> hits = index.query(8, 8, 9, 9);     // both features
index.query(8, 8, 9, 9, hit -> { visit(hit); return true; }); // visitor form; return false to stop early
```

The bounding box of a geometry comes from `getBoundingBox()` (see [Bounding boxes](#bounding-boxes)); the index itself
only deals with coordinates and is independent of the geometry model. Boxes are closed: items that touch the query
box along an edge or at a corner are hits. `builder(nodeCapacity)` sets the maximum number of children per node
(default 16).

## Geometry generators

The `org.geolatte.geom.generator` package generates random geometries, which is useful for tests and benchmarks.
`GeometryGenerators` creates a `Generator` for each geometry type, producing geometries within a given `Box`:

```java
import org.geolatte.geom.generator.*;

Box<C2D> extent = new Box<>(new C2D(0, 0), new C2D(100, 100), PROJECTED_2D_METER);

Generator<Point<C2D>> pointGen = GeometryGenerators.point(extent);
Generator<LineString<C2D>> lineGen = GeometryGenerators.lineString(5, extent);   // 5 positions
Generator<Polygon<C2D>> polygonGen = GeometryGenerators.polygon(6, extent);

LineString<C2D> randomLine = lineGen.generate();
```

There are also generators for `multiPoint`, `multiLineString`, `multiPolygon` and `geometryCollection`, and
`combine(...)` mixes several generators. Every factory method has a variant that takes a `java.util.Random`, so
you can use a fixed seed for reproducible test data.

To generate random feature properties, use `PropertyMapGenerator` together with the value generators of
`ValueGeneratorFactory` (strings, integers, doubles and instants) and `Choice`.
