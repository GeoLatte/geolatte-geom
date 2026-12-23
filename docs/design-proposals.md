# Design proposals

This document collects proposed changes to GeoLatte's design. Each entry describes a change that can be decided and tested independently. Accepted decisions are recorded in the [version 2 design decisions](design-decisions-version-2.md).

| Proposal | Status |
|---|---|
| [Map declared axes to stored position components](#map-declared-axes-to-stored-position-components) | Proposed |
| [Preserve axis meridians in WKT2](#preserve-axis-meridians-in-wkt2) | Proposed |

## Map declared axes to stored position components

`CoordinateSystemAxis.normalOrder` currently serves as an axis identifier, a sort key and a hint for interpreting direction. Callers need two distinct indices: the axis's position in the CRS declaration and the ordinate's index in a GeoLatte position. A longitude axis can be declared second and stored first. A measure axis has normal order 3 today, yet its stored index depends on the layout.

| Layout | Stored component order | Index of M |
|---|---|---|
| XYM | X, Y, M | 2 |
| XYZM | X, Y, Z, M | 3 |
| Measure only | M | 0 |

**Proposed design.** Construct the mapping once per coordinate system. Preserve the axes in declaration order and record which declared axis supplies each component of the position layout. Validate that each required component has exactly one axis and each declared axis has an assignment. Positions and packed sequences continue to use their existing layouts.

- `getAxis(i)` and `getAxisIndex(axis)` use declaration order. `getAxisForComponentIndex(i)` and `getComponentIndex(axis)` use stored component order. Unit lookup and coordinate transformations should use this mapping wherever they currently inspect normal order.
- Look up an actual member axis directly. For an independently constructed axis, prefer an exact definition match, then accept a unique alias with the same axis class, orientation and unit. Report ambiguity if the descriptor fits multiple members. Preserve the existing absence contracts: `getAxisIndex` returns −1 and `getComponentIndex` throws `IllegalArgumentException`.
- Keep the axis name and physical metadata in axis definition equality. Include the axis-to-component assignment in coordinate-system equality and hashing. Two systems can have the same declared axes and interpret the same stored tuple differently.
- Retire `CoordinateSystemAxis.getNormalOrder()`, `CoordinateSystem.getAxisNormalOrder()`, `CoordinateReferenceSystems.hasAxisOrder(...)`, `CoordinateSystemAxisDirection.defaultNormalOrder`, and the integer-order `StraightLineAxis` constructor. Provide a construction path for callers to specify the component assignment when ordinary axis types and directions do not determine it.

**Legacy WKT example.** The bundled ESRI:102020 definition declares `AXIS["Easting",NORTH]` and `AXIS["Northing",NORTH]`. At the South Pole, both positive axes can follow northward paths along different meridians. The labels identify which ordinate is easting and which is northing. The definition supplies no axis meridian. The decoder can assign X and Y from the recognized labels and retain the declared directions. If the definition leaves the assignment ambiguous, decoding should report it. This change can ship independently of WKT2 parsing. [Bundled CRS definitions](../geom/src/main/resources/spatial_ref_sys.txt)

**Acceptance criteria**

- In a latitude-first CRS, longitude has declaration index 1 and component index 0. Reading its unit still works when latitude and longitude use different angular units.
- M resolves to the indices in the table above. For every member, `getComponentIndex(getAxisForComponentIndex(i)) == i`.
- The bundled polar definition decodes with easting at X and northing at Y. Both member axes round-trip. An anonymous north-facing metre axis that fits both members produces an ambiguity error. A unique longitude alias still resolves.
- Coordinate systems with identical declared axes and different component assignments compare unequal. Independently constructed equal systems have equal hashes.

## Preserve axis meridians in WKT2

A polar projected axis can be specified as north or south along a particular meridian. WKT2 expresses the meridian and its angular unit inside the axis definition. This describes the physical orientation of the positive axis. The axis meridian is distinct from the CRS prime meridian and the projection's longitude of origin. [OGC WKT specification, §7.5.4](https://docs.ogc.org/is/18-010r7/18-010r7.html)

**Proposed design.** Represent the meridian qualifier as optional axis orientation metadata. When reading a WKT2 axis that supplies a `MERIDIAN`, retain the north/south direction, the meridian angle and its angular unit. A WKT2 writer should emit the qualifier when present. Reading legacy WKT with no qualifier should leave it absent. The scope of this proposal is the axis clause and its representation; broader WKT2 dialect support is a separate decision.

Use the qualified orientation in axis definition equality, hashing and alias lookup. Two north-facing axes measured in metres can then be distinguished by meridian even if their names differ. The [component mapping proposal](#map-declared-axes-to-stored-position-components) still governs where their ordinates are stored. A meridian alone does not specify a tuple index.

**Acceptance criteria**

- Read two polar axes with the same direction and linear unit but different explicit meridians. Preserve both qualifiers through a WKT2 read/write/read round trip, including the angular unit of each meridian.
- An alias carrying the matching orientation resolves to the intended member. A different meridian changes axis definition equality. An unqualified descriptor cannot silently select between two qualified axes.
- Reading the bundled ESRI:102020 WKT leaves both axis meridians unspecified. Its projection parameters and axis labels must never be used to manufacture missing meridian values.
