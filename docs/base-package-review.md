# Review of the base package `org.geolatte.geom`

*Analysis of the base package (not its subpackages) as input for an improved design for 2.0: bugs, clutter, package
structure and the move to Java 25. Written 18 November 2026 on branch `2.0` (after commit 6ffdce2); revised 2 December
2026 with the design for value classes (section 6) and corrections. The review changed no code; the status column of
the bug table tracks the fixes.*

Related documents:
- [`migration.md`](migration.md): the API changes of 2.0 so far; the changes proposed here belong there too.
- [`geographic-operations.md`](geographic-operations.md): its `P extends G2D` bounds change with decision P1 (section 6).
- [`exact-cga.md`](exact-cga.md): the exact operations that the default `ProjectedGeometryOperations` uses.

At commit 6ffdce2 the base package had about 80 files and about 8,500 lines. Paths below are relative to
`geom/src/main/java/org/geolatte/geom/`. Usage was checked across `geom`, `json-core`, `json-jackson2`,
`json-jackson3` and their tests.

## 1. Confirmed bugs

Each of these was reproduced by a small program (for B10, only that the default CRS is used) against the compiled classes (see 1.1).

| # | Where | Behaviour | Status |
|---|---|---|---|
| B1 | `MeasureInterpolatingVisitor.java:58` | `sequenceIsEmpty` is never set to false, so the result is never split into parts. `locateBetween` on M = 0→10→0 with range [0, 2] gives `MULTILINESTRINGM((0 0 0,2 0 2,18 0 2,20 0 0))`: one line that joins two parts that should be separate. | open |
| B2 | `DefaultMeasureGeometryOperations.java:213` | The maximum search starts at `Double.MIN_VALUE`, the smallest *positive* double. `maximumMeasure` of M = −5, −3 returns `4.9E-324`. | open |
| B3 | `DecimalDegree.java:64,76,83` | `DMS(-3.5, …)` gives `-4° 30'W` (`floor` of a negative angle). The seconds are truncated to whole seconds (`long / 100` is an integer division), so 4.1234° shows `24.00''` instead of `24.24''`. `parseDMSLon("3° 30' 0.0'' W")` returns −2.5 instead of −3.5 (the sign applies only to the degrees). | open |
| B4 | `Position.java:117` | Positions of different classes with the same coordinates are equal: `new C2D(1,2).equals(new G2D(1,2))` and `new C2DM(1,2,3).equals(new C3D(1,2,3))` are true. | open |
| B5 | `Geometry.java:247,295` | An empty `Point` equals an empty `Polygon` (`GeometryPositionEquality` returns true for any two empties) but their hash codes differ, because `hashCode` includes the geometry type. `POINT(0 1)` equals `POINT(-0 1)` (`==` comparison) while their hashes differ (`Arrays.hashCode` uses the bit pattern). Both break the equals/hashCode contract. | open |
| B6 | `ExactPositionEquality`, via `Geometry.equals` | A geometry with a NaN coordinate is not equal to an identical copy, because `NaN == NaN` is false. This affects every `forceToCrs` to a larger dimension, which fills in NaN: `forceToCrs(p, 2DM).equals(forceToCrs(p, 2DM))` is false. | open |
| B7 | `Envelope.java:293,308` | Two empty envelopes are equal but hash differently: `new Envelope(crs)` stores empty positions, `intersect` returns positions with NaN coordinates. | open |
| B8 | `Box.java:119` | `intersect` with an empty box returns `this` instead of an empty box. | open |
| B9 | `ByteBuffer.java:191` | `get()` catches `BufferOverflowException`, but a read throws `BufferUnderflowException`, so the NIO exception reaches the caller instead of `BufferAccessException`. | open |
| B10 | `Geometry.java:142` | A polygon or collection built from zero elements (e.g. `new Polygon<C3D>()`) silently gets an EPSG:-1 **2D** CRS, so a `Polygon<C3D>` can have a `C2D` CRS. | open |

Smaller defects found by reading the code:
- `new Polygon(emptySequence, crs)` throws ("Empty linear ring is not valid") instead of returning an empty polygon,
  against the convention that absence is an empty geometry.
- `SegmentIntersectionResult.point()` and `overlap()` return `Optional`, also against that convention.
- `Polygon.accept` does not visit its rings (`Polygon.java:182`, TODO).
- `MultiLineString` implements the raw type `Linear` instead of `Linear<P>`.
- `AbstractGeometryCollection.check` throws `IllegalStateException` for bad arguments (should be
  `IllegalArgumentException`). It compares the CRS of every element with that of the first, even when the first is
  empty, and skips empty elements after the first.
- The iterators of `Polygon` and `AbstractGeometryCollection` throw `ArrayIndexOutOfBoundsException` instead of
  `NoSuchElementException` after the last element.
- `NestedPositionSequence.toString` calls `getChildren()`, which copies the array, once per child; `accept` also
  copies it.
- `Position.toArray(dest)` ignores `dest` and returns a new array for an empty position.
- `MultiLineString` and `MultiPolygon` have `@SafeVarargs` commented out, so callers get unchecked warnings.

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

These are good candidates for regression tests when the bugs are fixed. The existing `DecimalDegreeTest` only covers
angles in the north-eastern quadrant.

## 2. Clutter: what to delete or merge

| Item | Finding | Suggestion |
|---|---|---|
| Equality: `PositionEquality`, `AbstractPositionEquality`, `ExactPositionEquality`, `WithinTolerancePositionEquality`, `PositionSequenceEquality`, `PositionSequencePositionEquality`, `GeometryEquality`, `GeometryPositionEquality`, `ApproximateGeometryEquality` | 9 types for two behaviours, exact and within a tolerance. `ApproximateGeometryEquality` only overrides `equals` to call `super`. `PositionSequenceEquality` has one implementation. `GeometryPositionEquality` has a FIXME. | One `GeometryEquality` interface with static factories `exact()` and `withinTolerance(t)`. Topological equality already exists as `ProjectedGeometryOperations.equalsTopologically`. |
| `Positions.CanMakeXxx` (8 classes), the public **mutable** static `registeredFactoriesMap`, `PositionFactory` | About 300 lines of near-identical classes. `hasZComponent`/`hasMComponent`/`getMComponentIndex` ("required for JTS interop") are now only used by `jts.PositionSequenceCoordinateSequence`. | One enum `PositionType { C2D, C2DM, C3D, C3DM, G2D, G2DM, G3D, G3DM }` holding the class, dimension, hasZ, hasM, M index and a reader `read(double[] data, int offset)` (section 6). |
| `Envelope` and `Box` | Two bounding-box classes. `Envelope` is 2D but stores positions of full dimension with Z/M = 0; `Box` is n-D and buggy (B8; its `isEmpty` requires both corners empty). `Envelope` is used by `curve`, `cga.VoronoiDiagram`, `codec.db.oracle` and `JTSGeometryOperations`; `Box` by `Feature` and GeoJSON. | One `Envelope` record with fixed minimum and maximum fields for X, Y, Z and M (NaN when absent), and a single method on `Geometry` instead of `getEnvelope()` and `getBoundingBox()`. |
| `Vector` | Only `positionToSegment2D` is used, by `measureAt`. Contains the typo `substract`; `dot` returns NaN for empty input while `perpDot` throws. | Inline the one method or use `cga` distance code, then delete the class. |
| `LLAPositionVisitor`, `LLAPositionVisitors`, `CombiningVisitor` | The visitor is a `Consumer<double[]>`; the combining visitor is `builder::add`, used once in `codec.db.oracle.Element`. Other implementations are in `Geometry`, `codec.db.oracle.AbstractSDOEncoder` and `crs.trans.TransformVisitor`. "LLA" is an obscure name. | Replace with `PositionSequence.forEachCoordinates(Consumer<double[]>)`. |
| `PositionVisitor`, `PositionSequence.accept(PositionVisitor)` | Duplicates `Iterable.forEach`. | Delete. |
| `GeometryOperation<R>` | Only wraps trivial computations in `DefaultMeasureGeometryOperations`. | Delete. |
| `GeometryVisitor` | Four implementations: two in the measure operations, `codec.BaseWkbVisitor` and `crs.trans.TransformVisitor`. `Polygon` does not visit its rings. | A pattern-matching switch over a sealed hierarchy (section 4). |
| `Simple`, `Complex` | Marker interfaces; used only by `Geometry.forceToCrs`. | Replace with sealed types. |
| `PositionSequence.clone()`, `splitIterator()`, `toList()` | Sequences are immutable (`NestedPositionSequence.clone()` returns `this`). `splitIterator` is a misnamed duplicate of `Iterable.spliterator()`. `toList` duplicates `Stream.toList()`. | Delete. |
| `FixedSizePositionSequenceBuilder`, `VariableSizePositionSequenceBuilder`, `AbstractPositionSequenceBuilder` | Three classes for one builder. | One builder with an optional capacity hint. |
| `Point(Point)`, `LineString(LineString)` | Copy constructors for immutable objects. | Delete. |
| `Geometry.forceToCrs` (static) and `Geometry.toCrs` (instance) | Two entry points for the same operation. | Keep one. |
| `Position.getCoordinate(axis, crs)` | Deprecated. | Remove in 2.0. |
| `Position` constructor | `Arrays.fill` on a zero-length array is dead code, and the padding branch is commented "shouldn't ever be the case". | Simplify. |
| `GeometryType.CURVE`, `SURFACE` and the commented-out constants | Never used. The `camelCased` field is not final. | Remove them, or model them properly. |
| `DefaultMeasureGeometryOperations.pntEq` | Unused field. | Delete. Also delete the unused `DecimalDegree` import in `crs/trans/projections/PseudoMercator.java`. |
| `package.html` | A stub with empty headings and a TODO. | Replace with a `package-info.java` with real content. |
| `as(Class)` | Overridden in the 8 concrete geometry classes only to narrow the return type. | Keep it on `Geometry` only, or accept the boilerplate as the price of covariance. |
| `M`, `V` | Never instantiated and have no factory: they are only the position type tokens of `LinearCoordinateReferenceSystem` and `VerticalCoordinateReferenceSystem`. The javadoc of `M` talks about longitude and latitude. | Keep, but document them as type tokens, or move them next to the 1-D CRS classes. |

## 3. Proposed package structure

Today the base package depends on `cga` (`LineSegment`, `LineString.isRing`, `DefaultProjectedGeometryOperations`),
`codec` (`Geometry.toString`, serialization) and `jts` (`JTSGeometryOperations`), and each of these depends back on
it. The target is that the base package holds the model, and everything else depends on it.

```
org.geolatte.geom          (the model)
  Position, Cartesian, Geographic (sealed interfaces), Measured, PositionType (enum)
  C2D, C2DM, C3D, C3DM, G2D, G2DM, G3D, G3DM (records), V, M
  PositionSequence (sealed: packed, nested), PositionSequenceBuilder
  Geometry (sealed) + Point, LineString, LinearRing, Polygon,
           GeometryCollection, MultiPoint, MultiLineString, MultiPolygon
  Linear, Polygonal (sealed marker interfaces), GeometryType, Envelope, Geometries
  ProjectedGeometryOperations, MeasureGeometryOperations, GeographicGeometryOperations (interfaces)
  GeometryEquality

moves out of the base package:
  ByteBuffer, ByteOrder, BufferAccessException        -> codec      (WKB only)
  JTSGeometryOperations                               -> jts        (the only class that needs the optional JTS)
  DefaultProjectedGeometryOperations                  -> cga        (package-private, behind a factory method)
  DefaultMeasureGeometryOperations,
  MeasureInterpolatingVisitor (public by accident)    -> new package `measure`
  LineSegment, LineSegments, SegmentIntersection,
  SegmentIntersectionResult                           -> cga        (LineSegment already imports cga.exact)
  Feature, FeatureCollection                          -> json-core  (GeoJSON concepts: type "Feature", bbox)
  DecimalDegree                                       -> crs.trans  (only secondsToRadians is used; fix or drop DMS)
```

Two dependencies would remain, and are acceptable or can be hidden:
- `Geometry.toString()` uses the WKT codec and serialization uses WKB. Either hide them behind a small internal
  service, or accept them.
- `LineString.isRing()` calls `cga.Simplicity`. Either move it to the operations interface (SQL/MM `ST_IsRing`), or
  accept it.

## 4. Adapting to Java 25

The poms target Java 17 with maven-compiler-plugin 3.8.0. Moving to `<release>25</release>` with a current compiler
plugin makes the following available.

1. **Sealed hierarchies.** All subclasses of `Geometry` and `Position` live in this package, and nothing extends them
   elsewhere in `geom` or `json-*`. So:
   - `sealed abstract class Geometry permits Point, LineString, Polygon, AbstractGeometryCollection`;
   - `LineString permits LinearRing`;
   - `sealed interface Polygonal permits Polygon, MultiPolygon` (and similarly `Linear`);
   - `Position`, `Cartesian` and `Geographic`, with the coordinate classes as records (section 6).

   This replaces `Simple`, `Complex` and `getComponentType()`, and the compiler checks that switches are exhaustive.
2. **Pattern-matching `switch` over the sealed types.** This replaces:
   - `GeometryVisitor`;
   - the `Class<?>`/`isAssignableFrom` dispatch in the four `Geometries.mkGeometry` overloads, with their fragile
     casts of generic arrays (used by `forceToCrs` and `cga.Reverse`);
   - `Geometry.forceToCrs`;
   - the `instanceof` chains in `GeometryPositionEquality`;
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
   `nestPositionSequences` and `getCrs`, and with them the EPSG:-1 default of B10.
5. **`List` instead of generic arrays.** Store collection members and polygon rings as `List.copyOf(...)` and return
   `List<G>`. Most of the `@SuppressWarnings("unchecked")` and raw types in the package come from `G[]`. This also
   fixes the iterators and the missing `@SafeVarargs`.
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

- **Equality semantics.** Define `Geometry.equals` once: same geometry type, same CRS and the same coordinates,
  compared with `Double.compare` so that it agrees with `hashCode` for NaN and −0.0 (B5, B6). Empty geometries are
  equal only when they have the same type and CRS. Positions of different classes
  are never equal (B4), which records give by default. Equality must
  not depend on the representation of the sequence: a packed and a nested sequence with the same content currently
  differ in both `equals` and `hashCode`.
- **`NestedPositionSequence`.** Every random access walks the children linearly. Prefix sums of the child sizes plus a
  binary search make it O(log k); internal code should not copy the children array.
- **`Linear`.** `MultiLineString` has `getStartPosition` and `getEndPosition`, but SQL/MM `ST_MultiCurve` has no start
  point. Consider separating "curve" (start and end, closed, ring: `LineString`) from "lineal" (the type bound used by
  `length`: `LineString` and `MultiLineString`).
- **Operations entry points.** Replace the capitalised constant `Default` on `ProjectedGeometryOperations` and
  `MeasureGeometryOperations`, plus the class `GeometryOperations` that only returns those constants, with a static
  `defaultOperations()` method on each interface.
- **`measureAt`.** It throws when the point is outside the tolerance. Decide whether it should return NaN instead, to
  follow the empty-value convention.
- **Serialization.** `AbstractPositionSequence` and `PositionFactory` are `Serializable` (the sequence with a
  `serialVersionUID` copied from `Geometry`), but `Position`, `Envelope` and `Box` are not. Since `Geometry` serializes
  through a WKB proxy, only `Geometry` needs to be `Serializable`.

## 6. Positions as records, prepared for value classes (JEP 401)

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
| `==` compares the contents, doubles by bit pattern. | `if (first == second) return true` in `AbstractPositionEquality` would change the result for positions with NaN. Never use `==` on positions. |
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
2. **Empty positions.** A `Cartesian` or `Geographic` position is empty when its first two coordinates are both NaN; `V`
   and `M` when their only coordinate is NaN. Z and M are ignored, because `forceToCrs` fills them with NaN. So
   `new C2D(NaN, NaN)` becomes empty, and the sequence builders reject it.
3. **Accessors (P2).** The `get` methods only return the record component. `getX()`, `getY()`, `getLon()` and `getLat()`
   are default methods of the interfaces; the others are methods of the records. `getM()` stays in `Measured`.
4. **Equality.** The `equals` of the record: same class, coordinates compared as by `Double.compare`. NaN equals NaN, and
   0.0 differs from −0.0. This fixes B4. `Positions.equals2D` keeps its numerical comparison.
5. **Creation.** `PositionType.read(double[] data, int offset)` reads directly from the packed array, without the
   temporary arrays of `getPositionN` and `mkPosition(double...)`.
6. **Sequences.** Keep `double[]`. Add `getX(i)` and `getY(i)`, and use these instead of `getPositionN` in hot loops.
7. **Envelope.** One record with fixed fields (section 2), which can become a value record later.
8. **Geometries and sequences remain identity classes.** They gain little, and `LinearRing extends LineString` would have
   to go. They should not rely on identity beyond the shortcut in `equals`.
9. **Records in general.** Record constructors should only validate and assign: no use of `this` and no instance method
   calls. With preview features enabled, JDK 28 enforces this for all records.

### 6.4 Impact

- About 126 source lines have a `C2D` bound and about 10 a `G2D` bound, mostly in `ProjectedGeometryOperations`, its two
  implementations, the measure operations and `GeographicGeometryOperations`. In addition, `measureAt` takes a `C2D`
  parameter, and the `merge` and `extend` methods of `crs.CartesianCoordinateSystem2D` and `crs.EllipsoidalCoordinateSystem2D`
  return `CoordinateSystem<? extends C2D>` and `<? extends G2D>`.
- `geometry.as(C2D.class)` on a 3D or measured geometry throws a `ClassCastException`; users write
  `as(Cartesian.class)`. `CastBehaviorTest` changes, and so does the advice in [`manual.md`](manual.md) to cast decoded
  geometries with `as(G2D.class)`, which fails for decoded geometries with Z or M.
- `C2D c = someC3D` and `position instanceof C2D` no longer work for the other classes.
- Sealing `Position` removes the possibility to register one's own position class in `registeredFactoriesMap`.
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

## 7. Open decisions

1. How far 2.0 may break the API: moving `ByteBuffer`, `ByteOrder` and `Feature` out of the base package, merging
   `Box` into `Envelope`, and using `List` instead of arrays in public signatures. All of these need entries in
   [`migration.md`](migration.md).
2. Whether `Geometry.equals` stays exact or uses a tolerance, and whether NaN coordinates count as
   equal. For positions, 6.3 proposes exact, with NaN equal to NaN.
3. Whether to target `<release>25</release>` directly, or release 21 with 25 as the tested JDK. Flexible constructor
   bodies need 25.

## 8. Suggested order

1. Fix the bugs of section 1, with regression tests.
2. Move to Java 25 and turn the positions into records (section 6).
3. Seal the geometry hierarchy, and introduce the other records and pattern-matching switches.
4. Move classes to their new packages (section 3).
5. Remove the clutter (section 2).
