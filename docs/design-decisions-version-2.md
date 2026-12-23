# Design decisions for version 2

## Require finite X and Y ordinates

Every non-empty `Position` must have finite X and Y ordinates. For geographic
positions, this rule applies to longitude and latitude. Constructors, factories,
and `PositionSequence` builders must reject NaN, positive infinity, and negative
infinity in either ordinate, including when a builder receives raw coordinates.

A non-finite X or Y cannot locate a vertex. Enforcing this requirement when
coordinates enter the model lets bounds calculations, ring closure checks, and
spatial predicates rely on finite horizontal coordinates.

An empty position has no stored ordinates. When a WKB dialect uses NaN ordinates
to encode an empty point, the codec translates between that encoding and the
model's empty point.

## Validate latitude and normalize longitude

Every non-empty geographic position, including each entry in a geographic
`PositionSequence`, follows the angular limits used by `DecimalDegree`.
The limits below are expressed in degrees.

- **Latitude** accepts values in `[-90°, 90°]`, including both poles.
- **Longitude** accepts input in `[-180°, 360°]`. Store values in
  `[-180°, 180°]` by subtracting 360° from inputs greater than 180°.
  Thus 270° becomes −90° and 360° becomes 0°. Both −180° and +180° retain
  their input sign.

Reject values outside the accepted input ranges before normalization. Apply
the same rules when a sequence builder receives raw longitude and latitude.

## Interpret geographic ordinates in the unit of their construction API

| Version 2 entry point | Unit of longitude and latitude |
| --- | --- |
| Geographic position constructors, `DSL.g`, `DSL.gM`, and factories or builders selected by position class alone | Degrees |
| `Positions.mkPosition(crs, …)` and fixed-size or variable-size sequence builders created with a CRS | Angular units of the horizontal geographic axes, including the geographic base of a compound CRS |

Coordinates are supplied in longitude, latitude order. Apply the angular limits
in the input unit and store the normalized longitude in that unit. For a CRS
in radians, latitude accepts `[-π/2, π/2]` and longitude accepts `[-π, 2π]`.
For a CRS in grads, the corresponding ranges are `[-100, 100]` and
`[-200, 400]`. Subtract one full turn from a longitude above a half turn.

Position getters, raw sequence access, and positions obtained via
`getPositionN()` or iteration must agree on both the value and the unit.
For example, adding longitude 300 to a sequence in grads yields −100 from
both the sequence and the position's `getLon()`. Copying those coordinates
into a geometry with the same CRS preserves that value and unit.

**Migration.** Callers supplying radians or grads to `new G2D(lon, lat)` or
`g(lon, lat)` should use `Positions.mkPosition(crs, lon, lat)` with the
matching CRS. When building a sequence from raw ordinates, pass the CRS to
the version 2 builder in place of its position class. This lets the library
apply the range checks even before the sequence belongs to a geometry.

## Interpret Cartesian horizontal coordinates in metres or the units of the CRS

Cartesian constructors, `DSL.c`, `DSL.cM`, and factories or builders selected
by position class use metres for X and Y. CRS-aware construction uses each
horizontal axis's linear unit, including for a compound CRS. The values stay in
those units when copied or extracted from a geometry or sequence. Supplying a
position with incompatible axis units raises `IllegalArgumentException`.

Class-only constructors and builders use metres for Z and M. CRS-aware construction
retains the vertical and measure units independently, including when M is the third
ordinate of an XYM position.

## Exact equality

Two non-empty positions are equal when they have the same runtime position
class, use equal units on every corresponding axis, and have exactly equal
stored ordinates. This includes the units of Z and M whenever those axes are present. For example, geographic positions at (0, 0) in
degrees, radians, and grads are pairwise unequal. Two empty positions compare
equal when their position classes match.

Position sequences follow the same class and unit rules. Compare positions in
iteration order, irrespective of how a sequence is stored or split into child
sequences. For empty sequences only the position class matters. Position and
sequence hash codes must follow these equality rules, including all axis
units whenever equality considers them.

For geometries, Java `equals` and `GeometryEquality.exact()` must agree.
Require the same geometry type, position class, and equal CRS. Compare
vertices, rings, and collection members in order, preserving their boundaries.
Two empty geometries with the same type, position class, and CRS compare equal.
This includes an empty collection and one of the same type containing only
empty members. Topological equality is a separate geometry operation.

Compare stored ordinates with `Double.compare`. This distinguishes signed
zeros and treats two NaNs on an optional Z or M axis as equal. Longitudes at
opposite ends of the stored range (for example, −180° and +180°) are distinct.

## Geometry equality within tolerance

Provide both `GeometryEquality.withinTolerance(double tolerance)` and
`GeometryEquality.withinTolerance(double xyTolerance, double zTolerance, double mTolerance)`.
The single-argument overload supplies the same value for all three tolerances.
Each supplied tolerance must be finite and non-negative, including tolerances
for axes absent from the geometry.

Apply the same geometry type, position class, CRS, structure, and emptiness
rules as exact equality. For each pair of corresponding finite ordinates,
accept an absolute difference up to and including the tolerance for that axis.
Apply `xyTolerance` independently to X and Y (longitude and latitude), each in
its stored unit. Apply `zTolerance` to height and `mTolerance` to measure
where present. In particular, the third ordinate of an XYM position uses
`mTolerance`. Compare longitude directly across the stored range, without
wrapping at the antimeridian.

Signed zeros are within zero tolerance. On optional axes, NaN matches only NaN,
and an infinity matches only an infinity of the same sign. Tolerance-based
comparison can be non-transitive, so it is a separate predicate from Java
`equals` and has no corresponding hash code contract.

## Keep horizontal envelopes and full-dimensional boxes

`Geometry.getEnvelope()` returns the closed, axis-aligned XY extent in the geometry's
CRS. It remains defined when a position has a missing Z or M. Store the CRS and the
four horizontal bounds directly. Corner accessors produce positions in that CRS with
zero on additional axes, or empty positions for an empty envelope.

`Geometry.getBoundingBox()` returns a closed `Box` spanning every CRS axis. A
non-empty box requires finite, ordered bounds on every axis. Two 3D points at the
same XY and different heights therefore have equal envelopes and disjoint boxes.
Keep both types and getters so callers choose the dimensions used for containment
and intersection. Both types include their boundaries and retain the CRS when empty.

## Interpolate measures at the closest XY location

`measureAt` uses horizontal distance and includes points on the tolerance boundary.
Interpolate M between the closest segment’s endpoints. When its endpoints coincide
in XY, use the start measure, including when the two measures differ. Equally distant
candidates retain the existing traversal rule: the last candidate supplies the measure.

## Resolve coordinate axes in their coordinate system

Positions expose named and indexed ordinates. Axis membership belongs to the coordinate system,
which resolves an axis to its rank among the axes present, sorted by normal order.
Lookup matches axis class, direction, unit and normal order. Axis names may vary for lookup and remain part of axis definition equality.
Declaration order remains available for CRS metadata. Positions therefore need no CRS reference
to support axis-based reads.

## Preserve each horizontal axis unit in the position domain

A factory shares one immutable Cartesian or geographic domain across its positions. Cartesian domains
validate finite X and Y. Geographic domains also cache the half-turn for longitude and the pole limit
for latitude in their respective angular units. Equality, hashing and unit compatibility use the
actual units on corresponding axes. Distinct angular units can have identical limits.
