# Geographic measures and geodesic densification

*Research note for phase G2 of [`geographic-operations.md`](geographic-operations.md), 18 November 2026.*

This note covers:
- the measures of `GeographicGeometryOperations`: length, perimeter, and the distance between points;
- the geodesic densification `densifyGeodesic`;
- the bounds that relate the edge model (great elliptic arcs, D1) to geodesics.

The code is in `org.geolatte.geom.cga.geographic` (`GeodesicMeasures`, `GeodesicDensifier`, `Frame`).

## 1. The surface and the coordinates

- **Ellipsoid.** The ellipsoid of the CRS's datum, with semi-major axis a and flattening f = 1/ivf; an inverse
  flattening of 0 means a sphere. A CRS without a datum, such as a generic geographic CRS, uses WGS 84, as PostGIS
  and GeoJSON do. Prolate ellipsoids (f < 0) are not supported by the densification.
- **Units.** Coordinates in another angular unit than the degree are converted to degrees with the unit's
  conversion factor. An example is NTF (Paris), EPSG:4807, in grads. A factor within a relative 10⁻¹⁰ of π/180 counts
  as exactly a degree; this covers the registry's `0.0174532925199433`.
- **Compound CRSs.** The geographic base CRS is used, and heights and measures are ignored.
- **Validation.** A latitude outside [−90°, 90°] or a NaN or infinite coordinate throws an
  `IllegalArgumentException`. Longitudes wrap around.

Notation: b = a(1 − f) and e² = f(2 − f). For WGS 84, a = 6 378 137 m, b = 6 356 752.314 m and e² = 0.006 694 380.

## 2. Earth models for the measures

| `EarthModel` | Distance between two points | Accuracy |
|---|---|---|
| `SPHEROID` | The geodesic distance, from the vendored GeographicLib | 15 nm (Karney; measured ≤ 11.2 nm on `GeodTest.dat`) |
| `SPHERE` | R₁ · ∠(n₁, n₂), with R₁ = (2a + b)/3 the mean radius (6 371 008.771 m for WGS 84) and n the surface normal (cos φ cos λ, cos φ sin λ, sin φ) of geodetic latitude φ | a few ulps of the angle |

- **The sphere** is the one PostGIS uses for `use_spheroid = false`: the same radius, with geodetic latitudes used as
  spherical ones. This resolves R6.
- **The angle** is computed as atan2(|n₁ × n₂|, n₁ · n₂), using `sincosd` and an exactly reduced longitude
  difference. This avoids the cancellation of the haversine and arccos formulas near 0 and π.
- **The length** of a line string or ring is the sum of its edge lengths. The sum is taken in double-double
  arithmetic (GeographicLib's `Accumulator`), so summation adds no error worth mentioning.

The earth model affects only measures. Topology is the same for both (`geographic-snap-bound.md` §1.1).

The area of polygons and the distance between geometries other than two points are in
[`geographic-area-distance.md`](geographic-area-distance.md) (G7).

## 3. Great elliptic arcs and geodesics

Edges are great elliptic arcs (D1), but the measures and densification work with geodesics. This section bounds the
difference between the two.

### 3.1 Geodesic curvature of a great ellipse

Take a plane section of a surface: a curve in a plane Π. Its curvature vector lies in Π, perpendicular to the tangent
T. In the plane perpendicular to T it makes an angle θ with the surface normal N, where θ is the angle between N and
Π. Splitting the curvature vector into normal and geodesic parts gives

  κ_g = κ_n · tan θ.

For a great ellipse, Π contains the centre, so Π contains the radius vector r̂ of each of its points. Then
|N · n_Π| ≤ |N − (N·r̂) r̂| = sin ∠(N, r̂). So θ is at most the angle between the geodetic and the geocentric
direction, φ − ψ, where tan ψ = (1 − e²) tan φ. Its maximum is at tan φ = 1/√(1 − e²), where

  tan(φ − ψ)_max = e² / (2√(1 − e²)).

The normal curvature is at most 1/M(0) = 1/(a(1 − e²)). Hence

  **k = max κ_g = e² / (2a (1 − e²)^{3/2})**, which is 5.3010·10⁻¹⁰ m⁻¹ for WGS 84.

### 3.2 Separation

Let γ be the geodesic from P₁ to P₂, of length s, and C the great elliptic arc with the same endpoints.
- **Setting.** In Fermi coordinates along γ (arc length x, signed normal offset y), write C as y = Y(x), with
  Y(0) = Y(s) = 0.
- **Linearised equation.** To first order in Y, C has geodesic curvature Y″ + K Y, where K is the Gaussian
  curvature. So Y″ + K(x) Y = κ_g(x), with |κ_g| ≤ k.
- **Comparison function.** The Gaussian curvature of the ellipsoid is at most K_max = 1/b², at the equator. The
  solution of w″ + K_max w = −1 with w(0) = w(s) = 0 is
  w(x) = (cos(√K_max (x − s/2)) / cos(√K_max s/2) − 1) / K_max ≥ 0.
- **Comparison.** Then z = k w − Y satisfies z″ + K z = −k − k(K_max − K) w − κ_g ≤ 0. The positive function
  h = cos(√K_max (x − s/2)) satisfies h″ + K h ≤ 0 for √K_max · s < π. By the maximum principle, z ≥ 0.
- **Symmetry.** The same holds for −Y, so |Y| ≤ k w ≤ k w(s/2).

The result, for s < πb:

  **Y(s) = (e² a² / 2b) · (sec(s / 2b) − 1)**  (e²a²/2b = 21 420.7 m for WGS 84)

| Edge length s | 10 km | 100 km | 1 000 km | 3 000 km | 10 000 km |
|---|---|---|---|---|---|
| Bound Y(s) | 6.63 mm | 0.663 m | 66.4 m | 611 m | 8.91 km |
| Largest measured (1 000 random edges) | 6.55 mm | 0.657 m | 65.7 m | 602 m | 8.15 km |

The bound is reached to within 1% up to 3 000 km. The largest separation occurs for edges at about 45° latitude
running east–west, where φ − ψ is largest.

The bound is first order in Y. The neglected terms are of relative size K·Y² and Y′². That is below 10⁻⁵ up to
1 000 km, and below 10⁻³ at 10 000 km.

### 3.3 Length

`length` uses the geodesic length of each edge. The great elliptic arc is longer. To first order,

  L_C − L_γ = ½ ∫ (Y′² − K Y²) dx ≤ ½ ∫ Y′² dx.

Integrating by parts with Y(0) = Y(s) = 0 gives

  ∫ Y′² = −∫ Y Y″ = −∫ Y (κ_g − K Y) ≤ k s Y_max + K_max s Y_max².

So

  **L_C − L_γ ≤ ½ (k s Y(s) + s Y(s)² / b²)**.

| Edge length | 10 km | 100 km | 1 000 km | 3 000 km |
|---|---|---|---|---|
| Bound | 1.8·10⁻⁸ m | 1.8·10⁻⁵ m | 1.77 cm | 0.49 m |
| Largest measured | 1.2·10⁻⁸ m | 1.2·10⁻⁵ m | 1.15 cm | 0.31 m |

So the geodesic length is also the length of the edge in the great elliptic model, to within a relative 2·10⁻⁸ for
edges up to 1 000 km. This is much less than the uncertainty of typical coordinates. (`geographic-snap-bound.md` §1.1
first estimated "millimetres for a 1 000 km edge"; it is about 1 cm, and that note now refers here.)

## 4. Geodesic densification

`densifyGeodesic(geometry, t)` is for data whose edges are meant as geodesics. It inserts vertices so that every
resulting edge, as a great elliptic arc, lies within t of the geodesic between the original vertices.

**Algorithm.**
1. Let t′ = (t − 100 nm) / 1.01, and let s_max solve Y(s_max) = t′. Computed without cancellation, this is
   s_max = 4b · asin(√(y / (2(1 + y)))) with y = t′ / (e²a²/2b).
2. For each edge, compute its geodesic with GeographicLib (`InverseLine`). If the length s exceeds s_max, insert
   n − 1 vertices with n = ⌈s / s_max⌉, at equal geodesic distances s/n (`GeodesicLine.Position`).
3. Interpolate heights and measures linearly along the geodesic. Normalise inserted longitudes to [−180°, 180°].
4. Keep the original vertices unchanged. Return a geometry that needs no insertion as the same instance.

**Guarantee.** Each new edge spans a sub-arc of the original geodesic, which is itself a geodesic of length
s/n ≤ s_max. Its great elliptic arc therefore lies within Y(s/n) ≤ t′ of that sub-arc (§3.2). Two margins cover the
remaining effects:
- **100 nm** covers the position error of the inserted vertices (GeographicLib: 15 nm) and their rounding to doubles.
- **The factor 1.01** covers the neglected higher-order terms of §3.2.

The smallest accepted t is 1 µm. For a sphere (f = 0), great elliptic arcs are geodesics, and nothing is inserted.

| t | 1 µm | 1 mm | 1 m | 100 m |
|---|---|---|---|---|
| s_max (WGS 84) | 116 m | 3.87 km | 122 km | 1 220 km |

## 5. Verification

- **`GeographicGeometryOperationsTest`:**
  - lengths along the equator (a·Δλ) and a meridian (the quarter meridian 10 001 965.7293 m) on WGS 84, and the
    same on NAD27 (Clarke 1866) and NTF (Paris) in grads;
  - the antimeridian;
  - the sphere (R₁·π/2, antipodes, a 10⁻⁹° edge);
  - perimeters with holes, distances, empty geometries, invalid coordinates, a CRS without a datum, and heights.
- **`GeodesicDensifierTest`:**
  - **Separation bound:** on random edges from 10 km to 19 000 km, the bound always holds, and up to 3 000 km it is
    within 3% of the measured maximum.
  - **Densification:** for t from 1 µm to 100 m, the inserted vertices lie on the geodesic (within 100 nm), and every
    new edge stays within t.
  - **Other cases:** short edges, preserved types, the antimeridian, and interpolated heights.
  - **Measurement:** the separation is measured as the distance to the plane through the centre and the edge's
    endpoints, computed as (x − p)·(p × (q − p))/|p × (q − p)|. This avoids the cancellation of p × q for short
    edges.
