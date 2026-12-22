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
