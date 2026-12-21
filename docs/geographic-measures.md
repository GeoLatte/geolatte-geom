# Geographic measures and geodesic densification

*Research note for phase G2 of [`geographic-operations.md`](geographic-operations.md), 18 November 2026.
Revised 21 December 2026: §3.2 and §3.3 now prove their bounds, where they had a first-order argument.*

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
| `SPHERE` | R₁ · ∠(n₁, n₂), with R₁ = (2a + b)/3 the mean radius (6 371 008.771 m for WGS 84) and n the surface normal (cos φ cos λ, cos φ sin λ, sin φ) of geodetic latitude φ | an absolute error of a few u = 2⁻⁵³ rad in the angle (about a nanometre) |

- **The sphere** is the one PostGIS uses for `use_spheroid = false`: the same radius, with geodetic latitudes used as
  spherical ones. This resolves R6.
- **The angle** is computed as atan2(|n₁ × n₂|, n₁ · n₂), using `sincosd` and an exactly reduced longitude
  difference. This avoids the cancellation of the haversine and arccos formulas near 0 and π.
  - The error is absolute, not relative: the cross product still subtracts nearly equal products when only the
    latitudes differ. From latitude 45 to the next double on the same meridian the result is 7.07·10⁻¹⁰ m, and
    the exact value 7.90·10⁻¹⁰ m.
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

  **κ_g ≤ k = e² / (2a (1 − e²)^{3/2})**, which is 5.3010·10⁻¹⁰ m⁻¹ for WGS 84.

k is an upper bound: the largest normal curvature and the largest tilt are not reached at the same point.

### 3.2 Separation

Let X(σ), σ ∈ [0, L], be a minimizing geodesic of the oblate ellipsoid, parametrized by arc length, between two
points that are distinct and not antipodal, with L < πb. Let C be the great elliptic arc with the same endpoints.

**Setting: the stretched sphere.** With A = diag(a, a, b), the map u = A⁻¹X takes the ellipsoid to the unit sphere.
This is not the sphere of normals. Planes through the centre go to planes through the centre, so C goes to the
minor great circle arc between the images of the endpoints. Write H = A⁻² and q = |u′|².
- |u| = 1, and q ≤ 1/b², because |X′| = 1.
- The acceleration of a geodesic is normal to the surface, so X″ is parallel to A⁻²X and u″ is parallel to Hu.
  Differentiating |u|² = 1 twice gives u · u″ = −q, hence

    u″ = −q Hu / (u · Hu).

**The transverse force is small.** Let w = Hu/(u · Hu) − u and α = (a² − b²)/(2ab). Then |w| ≤ α: with m = 1/a²,
M = 1/b² and t = u_z²,

  |w|² = (M − m)² t(1 − t) / (m + (M − m)t)²,

which is largest at t = m/(m + M), where it equals (M − m)²/(4mM) = α².

**The equation.** Let v be a unit normal of the plane through the centre and the two endpoints u(0) and u(L), and
y = v · u, the sine of the angular distance from u to that plane. Then y(0) = y(L) = 0 and

  y″ + q y = −q v · w,  with |q v · w| ≤ α/b².

**Comparison.** B(σ) = α (cos((σ − L/2)/b) / cos(L/2b) − 1) is nonnegative, vanishes at the ends, and satisfies
B″ + B/b² = −α/b², so B″ + qB ≤ −α/b². For z = B ± y this gives z″ + qz ≤ 0, with z = 0 at the ends.
- Multiply by the negative part z⁻ and integrate by parts: ∫ (z⁻′)² ≤ ∫ q (z⁻)² ≤ (1/b²) ∫ (z⁻)².
- The Poincaré inequality on [0, L] gives ∫ (z⁻′)² ≥ (π²/L²) ∫ (z⁻)², and π²/L² > 1/b².
- So z⁻ = 0, and

  **|y| ≤ W = α (sec(L/2b) − 1) = Y(L)/a,  with Y(s) = (e² a² / 2b) · (sec(s / 2b) − 1)**

(e²a²/2b = 21 420.7 m for WGS 84; αa = e²a²/2b.)

**From y to a distance on the surface.** Assume W < 1. Let U = (u − y v)/√(1 − y²), the projection of u onto the
great circle of the plane.
- U covers the minor arc. The angular distances from u to the two endpoints add up to at most L/b < π, so u has a
  positive dot product with the sum of the endpoints, and so has U. The path U therefore stays in the open
  semicircle around that sum, and it joins the endpoints.
- The angle between u and U is asin |y| ≤ asin W.
- A multiplies lengths by at most a. So every point of the geodesic is within a · asin W of the point AU of the
  great elliptic arc, and every point of the arc is AU(σ) for some σ.

**Result.** For L < πb, the geodesic and the great elliptic arc are within

  **a · asin(Y(L)/a)**

of each other, in both directions, measured on the surface. On WGS 84, asin(W)/W ≤ 1.000277 for L ≤ 19 000 km, so
the separation is at most 1.000277 · Y(L).

| Edge length s | 10 km | 100 km | 1 000 km | 3 000 km | 10 000 km |
|---|---|---|---|---|---|
| Bound Y(s) | 6.63 mm | 0.663 m | 66.4 m | 611 m | 8.91 km |
| Largest measured (1 000 random edges) | 6.55 mm | 0.657 m | 65.7 m | 602 m | 8.15 km |

The bound is reached to within 1% up to 3 000 km. The largest separation occurs for edges at about 45° latitude
running east–west, where φ − ψ is largest.

The bound is for exact endpoints and arithmetic. The position of inserted vertices and the rounding of endpoints
are separate terms (§4).

### 3.3 Length

`length` uses the geodesic length of each edge. The great elliptic arc is longer, by a bounded amount.

With the notation of §3.2, let c = √(1 − y²), c₀ = √(1 − W²), P = AU and Δ = P − X. The length of the path P is at
least the length L_C of the minor arc, because P covers it.
- Since |X′| = 1, |P′| ≤ 1 + X′ · Δ′ + |Δ′|²/2.
- ∫ X′ · Δ′ = −∫ X″ · Δ ≤ 0: Δ vanishes at the ends, X″ points inward, and P lies on the inner side of the tangent
  plane at X, because the ellipsoid is convex.
- Δ = A((1 − c)U − y v), where U, U′ and v are mutually orthogonal, |U′| ≤ 1/(bc) and c′ = −y y′/c. Hence
  |Δ′|² ≤ (a²/c₀²) ((1 − c₀)²/b² + y′²).
- ∫ y′² = −∫ y y″ ≤ L (W² + αW)/b², by the equation of §3.2.

Together:

  **0 ≤ L_C − L ≤ L a² ((1 − c₀)² + W² + αW) / (2 b² c₀²)**

| Edge length | 10 km | 100 km | 1 000 km | 3 000 km |
|---|---|---|---|---|
| Bound | 1.8·10⁻⁸ m | 1.8·10⁻⁵ m | 1.77 cm | 0.50 m |
| Largest measured | 1.2·10⁻⁸ m | 1.2·10⁻⁵ m | 1.15 cm | 0.31 m |

The relative bound increases with L. So the geodesic length is also the length of the edge in the great elliptic
model, to within a relative 1.77·10⁻⁸ for edges up to 1 000 km. This is much less than the uncertainty of typical
coordinates. (`geographic-snap-bound.md` §1.1 first estimated "millimetres for a 1 000 km edge"; it is about 1 cm,
and that note now refers here.) The numerical error of GeographicLib is separate from this model difference.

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
- **The factor 1.01** covers the step from Y to the distance on the surface, a · asin(Y/a) ≤ 1.000277 · Y (§3.2).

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
  - **Measurement:** the separation is measured as the distance in space from sampled points of the geodesic to
    the plane through the centre and the edge's endpoints, which is at most the distance on the surface. The test
    is a check of the bound, not a proof of it. It is computed as (x − p)·(p × (q − p))/|p × (q − p)|, which
    avoids the cancellation of p × q for short edges.
