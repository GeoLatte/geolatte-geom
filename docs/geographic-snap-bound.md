# Snapping to the lon/lat double grid: a bound on the displacement

*Research note for the geographic operations, 17 November 2026; section 1.1 added 18 November 2026. Implemented in
G3 (`NVector`, `LonLatGrid`). Corrected 21 December 2026: the theorem is restricted to scaled vectors and has a
subnormal case (§3, §4.3), and the constants are rounded outward. 22 December 2026: every vector that
`LonLatGrid.snap` receives is in the range of the theorem (§3), and the subnormal latitude is spelled out (§4.3).*

## 1. Context

The geographic overlay decides all topology exactly on the surface normals of the CRS ellipsoid, written as vectors
U(ℓ) (section 2). Its edges are great-circle arcs between these normals, which are exactly the great elliptic arcs
on the ellipsoid (section 1.1). It snaps its result onto the set of normals that come from lon/lat values that are
doubles (the "sites"), following S2's `S2Builder` design. `S2Builder` asks only one thing of the snap function:

> `SnapPoint(p)` returns a site within the snap radius *r* of *p*.

From that it guarantees the following, measured on the sites:
- vertices move at most *r*;
- edges stay within a bounded distance of the input edges;
- vertices are separated from other vertices and from edges;
- the input topology is preserved.

The sites are deterministic functions of the stored lon/lat, so these guarantees still hold for the result once it
is stored as lon/lat and read back.

This note derives an upper bound δ on the displacement for which a `SnapPoint` can be given, and so a lower bound
on *r*. It also describes how the bound is made unconditional with an exact runtime check.

### 1.1 Edge model: great elliptic arcs on the ellipsoid, not a sphere

S2 is designed for a sphere, but nothing here approximates the Earth by a sphere. For geodetic longitude λ and
latitude φ, U(ℓ) = (cos φ cos λ, cos φ sin λ, sin φ) is the ellipsoid's surface normal at ℓ, and its position
(ECEF, height 0) is

  P(ℓ) = N(φ) · D · U(ℓ),  D = diag(1, 1, 1 − e²),  N(φ) = a / √(1 − e² sin²φ) > 0.

D is linear with det D > 0, and N only scales by a positive factor. Hence:
- **sign det(P₁, P₂, P₃) = sign det(U₁, U₂, U₃)** for any three points. The great circle through U₁ and U₂ is
  therefore exactly the great elliptic arc through P₁ and P₂: the section of the ellipsoid by the plane through its
  centre and both endpoints.
- Every predicate made of such signs gives the same answer for the ellipsoid's great elliptic arcs: side of an
  edge, crossing of edges, order of edges around a vertex, containment.
- **Constructions carry over too.** D maps span(U₁, U₂) ∩ span(U₃, U₄) onto span(P₁, P₂) ∩ span(P₃, P₄), so the
  normal of a constructed crossing is the normal of the true crossing on the ellipsoid, and its geodetic lon/lat is
  the crossing's.

Numerically (WGS84), D applied to the plane of two normals matches the plane of the two ECEF positions within
rounding: sin ∠ ≤ 1.8·10⁻¹².

This is the edge model SQL Server documents for `geography` ("a short great elliptic arc between the two
vertices"). PostGIS geography and BigQuery feed geodetic lon/lat into spherical formulas, so by the same argument
their edges are great elliptic arcs as well, although they describe them as great circles on a sphere.

**Geodesic edges are not used.** A geodesic has no closed form; the side of a geodesic can only be decided within
the accuracy of a series evaluation, and crossings need iteration. Exact predicates, and with them the `S2Builder`
guarantees, are only available for great elliptic arcs. Lateral separation between the geodesic and the great
elliptic arc with the same endpoints on WGS84 (2000 random edges per length):

| Edge length | 1 km | 10 km | 100 km | 1 000 km | 10 000 km |
|---|---|---|---|---|---|
| Max separation | 66 µm | 6.6 mm | 0.66 m | 66 m | 8.4 km |
| Mean separation | 28 µm | 2.8 mm | 0.28 m | 29 m | 3.7 km |

The separation grows as the square of the edge length. Consequences:
- **Length:** the geodesic length of an edge differs from the length of the great elliptic arc only to second
  order (at most 1.8 cm for a 1 000 km edge, a relative 2·10⁻⁸; derived in `geographic-measures.md` §3.3), so it
  can be computed with GeographicLib.
- **Area must follow the edge model.** The area between the geodesic and the great elliptic arc is about
  ⅔ · length · separation per edge: about 0.04 km² for a 100 km edge and 44 km² for a 1 000 km edge. A geodesic
  polygon area (GeographicLib `PolygonArea`) is therefore not the area of the region the topology works with.
- **Geodesic semantics on request:** a geodesic densification with a tolerance gives a provable maximum edge length
  (separation ∝ length²), after which the overlay is exact again.

**Angles and ground distances.** All angles in this note are angles between normals. A small displacement ds on the
ellipsoid turns the normal by ds/ρ, with ρ the radius of curvature in that direction, between a(1 − e²) = 6 335 km
and a²/b = 6 399.6 km on WGS84. So an angle α corresponds to a ground distance of at most α · a²/b.

## 2. Definitions and assumptions

**Notation.**
- u = 2⁻⁵³ ≈ 1.11·10⁻¹⁶, the unit roundoff.
- fl(·) is rounding to nearest, so |fl(a) − a| ≤ ½ ulp(a) ≤ u|a|.
- ulp(a) = 2^(⌊log₂|a|⌋−52) is the gap between the doubles that bracket a.
- Angles are in radians unless they are marked °.
- ∠(a, b) is the angle between the directions of two non-zero vectors.

**Grid and maps.** ℓ = (λ, φ) is a grid point: two doubles with |λ| ≤ 180 and |φ| ≤ 90, in degrees.
- U(ℓ) = (cos φ cos λ, cos φ sin λ, sin φ) is the exact direction: the ellipsoid's surface normal at ℓ.
- V(ℓ) = **toVector**(ℓ), defined as follows:
  ```
  (sλ, cλ) = sincosd(λ);  (sφ, cφ) = sincosd(φ)          // GeographicLib 2.1, StrictMath
  V = (cφ·cλ, cφ·sλ, sφ)                                 // exact products, since G12
  ```
  The products are kept as their factors (`geographic-kernel.md` §1). Until G12 they were rounded to doubles;
  the bounds of this note were derived for the rounded products and hold for the exact ones (§4.2).
- **toLatLon**(p) = (atan2d(y, x), atan2d(z, fl(√fl(fl(x²) + fl(y²))))), also GeographicLib 2.1.

**Assumptions.**
- **A1:** `StrictMath.sin` and `cos` are within 1 ulp of the exact result, and `StrictMath.atan2` within 2 ulps.
  - This is an assumption about `StrictMath` (fdlibm). The error bounds in the Javadoc are those of `Math`; that
    `Math` may delegate to `StrictMath` does not prove them for `StrictMath`. §7 measures 0.80 and 1.44 ulp.
  - Section 5 removes the dependence on A1 for correctness.
- **A2:** `sqrt` is correctly rounded (IEEE 754). Since Java 17 all floating point is strict (JEP 306): no FMA
  contraction and no extended precision.
- **A3:** degrees and radians are converted by multiplying with the doubles K = `0.017453292519943295` and
  M = `57.29577951308232`.
  - This is what the JDK's `Math.toRadians` and `toDegrees` do (JDK 9 and later).
  - The specification only says "approximately", so **the vendored code must multiply by these constants
    explicitly** instead of calling `toRadians` and `toDegrees`.
  - Their relative errors are κ = (K − π/180)/(π/180) = −0.1522 u and μ = (M − 180/π)/(180/π) = +0.3125 u.

## 3. Result

**Theorem.** Let p be a vector of doubles whose largest component has a magnitude in [1/4, 2], as `NVector`
requires. Let ℓ̂ = toLatLon(p), and W the window of grid points whose longitude is within k_λ = 6 doubles of λ̂ and
whose latitude is within k_φ = 8 doubles of φ̂, clipped to the range. Then

  min over ℓ ∈ W of ∠(p, V(ℓ)) ≤ δ = c + e_V,

where:

| Constant | rad | u | nm on WGS84, at most (ρ ≤ a²/b) |
|---|---|---|---|
| c, covering radius of the grid | 2.4803·10⁻¹⁶ | 2.2341 | 1.59 |
| e_V, error of toVector | 4.9166·10⁻¹⁶ | 4.4285 | 3.15 |
| **δ** | **7.3968·10⁻¹⁶** | **6.663** | **4.74** |

The constants are upper bounds, rounded up in the last digit shown.

**The restriction matters.** The theorem is false for arbitrary finite vectors: for p = (10⁻²⁰⁰, 0, 10⁻²⁰⁰) the
latitude is 45°, but both squares in toLatLon underflow and it returns 90°. Vectors made by `NVector.of`, and
constructed vectors, whose largest component is ±1, are in the range.

**Every input of `snap` is in the range.** `LonLatGrid.snap` returns a vector that carries a lon/lat unchanged,
and every `NVector` that does not carry one is made by its public constructor, which throws unless the largest
magnitude of the components is in [1/4, 2]. The vectors that the snap rounding constructs are in it by
construction: crossing points and quarter points have a largest component of ±1 or in [1, 2), and anchors are
unit vectors (`geographic-kernel.md` §4). So under A1–A3 the theorem holds for every call, and `snap` never throws.

Measured maxima, for comparison: 3.18·10⁻¹⁶ for the window search, and 4.71·10⁻¹⁶ for the plain conversion with
no search (section 7).

**Proof.** Let ℓₙ = (λₙ, φₙ) consist of the doubles nearest to the exact longitude and latitude of p. Section 4.3
shows ℓₙ ∈ W, or, in its subnormal case, a point of W that is as good. Then

  min over W ≤ ∠(p, V(ℓₙ)) ≤ ∠(p, U(ℓₙ)) + ∠(U(ℓₙ), V(ℓₙ)) ≤ c + e_V,

using sections 4.1 and 4.2. ∎

The analysis is first order in u. The neglected terms are of order 10·u² ≈ 10⁻³¹ rad, and the margins absorb them:
the factor 1 + 10⁻⁵ on e_V, and the distance of k_λ and k_φ from the next integer.

## 4. Derivation

### 4.1 Covering radius c

Let (λ\*, φ\*) be the exact longitude and latitude of p, and (λₙ, φₙ) the nearest doubles. These exist because ±180
and ±90 are doubles. Below 256 the gap between consecutive doubles is at most 2⁻⁴⁵, so |λ\* − λₙ| ≤ h_λ/2 with
h_λ = 2⁻⁴⁵°.

Let |φ\*| lie in the binade [2^e, 2^(e+1)]. Then |φ\* − φₙ| ≤ h_φ/2 with h_φ = 2^(e−52)°, and cos φ\* cos φₙ ≤
cos²(2^e°). The haversine formula, with sin x ≤ x, gives

  ∠ ≤ ½ · (π/180) · √(h_φ² + cos²(2^e°)·h_λ²) · (1 + 10⁻³⁰).

On [0, π/2], sin x ≥ (2/π)x. So sin(2^e°) ≥ 2^e/90 > 2^(e−7), which means h_φ = 2^(e−52) < sin(2^e°)·2⁻⁴⁵ =
sin(2^e°)·h_λ. Hence h_φ² + cos²·h_λ² ≤ h_λ² in every binade, and

  **c = ½·h_λ·π/180 = 2⁻⁴⁶·π/180 = 2.4803·10⁻¹⁶ rad.**

The worst case is |λ| ∈ [128°, 180°] near the equator. The test also checks the inequality numerically for every
binade from −1074 to 6.

### 4.2 Error of toVector, e_V

**sincosd(x) for |x| ≤ 180.**

1. `d = x % 360 = x`, which is exact.
2. `q = round(d/90)`, then `d′ = d − 90q`. This is exact:
   - 90q is an integer, so it is a multiple of ulp(d);
   - if q ≠ 0, then |d| ≥ 45(1 − 2u), and |d′| ≤ 45 + 180u lies below 2^(⌊log₂|d|⌋+1).

   So the reduced argument is exact: r\* = d′·π/180 with |r\*| ≤ (π/4)(1 + 4u).
3. `r = fl(d′·K) = r*(1+κ)(1+δ₁)`, so the argument error is |r − r\*| ≤ (|κ| + u)·|r\*|.
4. `s = sin r`, `c = cos r` are each within 1 ulp of the exact value (A1). Both exact values are below 1, so the
   error is at most u. For |sin r| < ½ it is at most u/2.
   - The special cases |d′| = 45 and 30 use the correctly rounded √0.5, √0.75 and 0.5, and fall within these
     bounds.
5. The quadrant swaps and negations are exact.

Write the computed pair as (Ĉ, Ŝ) = (1 + ρ)·(cos θ̃, sin θ̃). Then:
- the angular error is
  |θ̃ − x·π/180| ≤ (|κ| + u)·(π/4)(1 + 4u) + max over r of [ulp(sin r)·cos r + ulp(cos r)·sin r]
  ≤ **A = 2.3192 u**;
- the radial error is |ρ| ≤ ulp(sin r)|sin r| + ulp(cos r)|cos r| ≤ √2·u.

**The products.** In V = (fl(Ĉ_φĈ_λ), fl(Ĉ_φŜ_λ), Ŝ_φ):
- the common factor (1 + ρ_φ) does not change the direction;
- the factor (1 + ρ_λ) on the horizontal part, and the at most u relative change of its length from rounding, move
  the latitude by at most (√2u + u)·|sin φ cos φ|;
- rounding x and y with relative errors δ_x and δ_y turns the longitude by |δ_y − δ_x|·|sin λ cos λ| ≤ u.

So the displacement on the unit sphere of normals has two components:
- east: E ≤ (A + u)·cos φ
- north: N ≤ A + (√2 + 1)·u·|sin φ cos φ|

and ∠(U, V) ≤ √(E² + N²). Its maximum over φ is reached near 28°:

  **e_V = 4.4285 u = 4.9166·10⁻¹⁶ rad** (with the 10⁻⁵ margin; both rounded up).

**With exact products (G12)** the rounding terms drop out: E ≤ A·cos φ and N ≤ A + √2·u·|sin φ cos φ|, with the
maximum near 28.4°:

  ∠(U, V) ≤ 3.5547 u = 3.9465·10⁻¹⁶ rad.

This note and the code keep e_V = 4.4285 u, which is an upper bound for both definitions. So δ, the window and the
radii below are unchanged, and conservative by 0.87 u.

**Unit length.** By the same terms, | |V| − 1 | ≤ ρ_φ + ρ_λ + u ≤ (2√2 + 1)·u = 3.83 u, at most 7.66 u in |V|²
(2.83 u and 5.66 u with exact products).
- S2's predicate filters assume |p| = 1 within 4 u (`s2predicates.cc:600-608`). That holds, but with little to
  spare.
- Our own predicates must therefore not assume unit length. Orientation does not need it, and distance tests
  against r should include |p|² exactly.

### 4.3 Window: atan2d

`atan2d(Y, X)` does the following:
1. It swaps the arguments if |Y| > |X| and negates X if X < 0. Both steps are exact.
2. It computes t = atan2(Y′, X′) ∈ [−π/4, π/4], within 2 ulps by A1, which is a relative error ≤ 4u.
3. It computes ang = fl(t·M), adding relative errors u and |μ|.
4. It maps the result back to its quadrant with one rounded operation: C ± ang, with C ∈ {±180, ±90}.

With ρ_a = 4 + 1 + |μ|/u = **5.3125**, the result has error ≤ ρ_a·u·|ang\*| + ½ ulp(result), where ang\* is the
exact reduced angle.

For latitude, h = fl(√(fl(x²) + fl(y²))) has relative error |η| ≤ 2u. This moves the exact angle by at most
|η|·|sin φ cos φ| ≤ 2u·|φ| (radians).

The number of doubles between the computed λ̂ (or φ̂) and the nearest value λₙ (or φₙ) is at most the distance
between them divided by the smallest gap in between. With g the gap in the binade [2^E, 2^(E+1)) of the exact value:

| Case | Bound on the number of doubles |
|---|---|
| \|λ\*\| ≤ 45 (no quadrant change) | ρ_a + ½ within the binade; ρ_a + 1 when the value crosses 2^E downwards, where the gap is g/2 → **6** |
| \|λ\*\| ∈ [45, 135] (C = ±90) | (45/64)·ρ_a + 1 = 4.73 in [45, 64); smaller above 64 |
| \|λ\*\| ∈ [135, 180] (C = ±180) | (45/256)·ρ_a + 1 = 1.94 |
| \|φ\*\| ≤ 45 | relative error (ρ_a + 2)·u → ρ_a + 3 → **8** |
| \|φ\*\| ∈ (45, 90] | ((45·ρ_a + 57.3)/64) + 1 = 5.63 in [45, 64); smaller above |

So k_λ = ⌊ρ_a + 1⌋ = **6** and k_φ = ⌊ρ_a + 3⌋ = **8**.

**Special cases.**
- If |x| and |y| are below about 2⁻⁵¹¹, their squares underflow. The largest component is then z, with
  |z| ≥ 1/4, so p lies within 10⁻¹⁵⁰ rad of a pole, φ̂ and φₙ are both ±90, and nothing goes wrong. This uses the
  range of the theorem.
- **Subnormal angles.** The counts above assume that the gap between doubles is proportional to the value. Below
  2⁻¹⁰²² the gap is the constant 2⁻¹⁰⁷⁴, and a relative error of ρ_a·u is a small fraction of a gap, but the
  conversion to degrees multiplies the gap count by 180/π. For p = (2, 2⁻¹⁰⁷⁴, 0) the exact longitude is
  28.65·2⁻¹⁰⁷⁴°, `atan2` returns 0, and the nearest double is 29 doubles from λ̂ = 0, outside the window. The
  theorem holds all the same, with λ̂ in place of λₙ in the proof: when the exact reduced angle is below 2⁻¹⁰²⁰°,
  the computed one is too, so |λ̂ − λ\*| < 2⁻¹⁰¹⁹° < h_λ/2, and §4.1 only uses that bound. For a subnormal
  latitude, φ̂ replaces φₙ in the same way: |φ̂ − φ\*| < 2⁻¹⁰¹⁹°, which exceeds h_φ/2, but in the haversine bound
  of §4.1 it adds at most a relative 2⁻¹⁹⁴⁷ to c, less than the rounding up of c. A1 is assumed in absolute terms
  there: an error of at most a few units of 2⁻¹⁰⁷⁴.
- At φ = ±90°, sincosd gives cos φ = 0 exactly, so every longitude gives the same V = (0, 0, ±1). The longitude
  window does not matter there.
- λ = 180 and λ = −180 give the same V, so they count as one value.

## 5. SnapPoint, and an unconditional guarantee

```
SnapPoint(p):
  if p carries a lon/lat ℓ (input vertex, or a site from earlier):  return ℓ        // fixpoint
  ℓ0 = toLatLon(p)
  if exact: ∠(p, V(ℓ0)) ≤ r:  return ℓ0                                              // all measured cases
  ℓ = argmin over ℓ ∈ W(ℓ0) of ∠(p, V(ℓ)), compared exactly
  if exact: ∠(p, V(ℓ)) ≤ r:  return ℓ                                                // the theorem: always
  throw                                                                                // an assumption failed
```

- **Exact distance test.** ∠(p, q) ≤ r is decided exactly on the doubles: p·q > 0 and
  |p×q|² ≤ sin²r · |p|²|q|², with sin²r a double rounded up. `EllipsoidPredicates.compareDistance` does this with an
  interval filter and `Summation`.
- **Implementation.** `LonLatGrid.snap` checks against sin²r = (7.397·10⁻¹⁶)², which is at least sin²δ, and
  guarantees `SNAP_RADIUS` = 7.4·10⁻¹⁶ rad (`geographic-kernel.md` §5).
- **The guarantee S2Builder needs** (the site is within r) is therefore always checked exactly, so the validity of
  the output never depends on A1–A3. The theorem only shows that the `throw` is unreachable, and it justifies
  choosing **r ≥ δ = 7.40·10⁻¹⁶ rad**.
- **Fixpoint.** lon/lat → V → lon/lat does not reproduce the lon/lat in about 21% of the cases. So sites must carry
  their lon/lat. A conversion back from the vector would make `S2Builder` see a site that differs from the vertex,
  and it would lose idempotency.
- **Cost.** The window W has 13 × 17 = 221 candidates. It is only a fallback: in the test, the plain conversion was
  always within δ.

## 6. Consequences for the implementation

1. **Use GeographicLib's `sincosd` and `atan2d`.** The exact reduction gives:
   - V = (0, 0, ±1) exactly at the poles;
   - V(±180, φ) identical;
   - z = 0 exactly on the equator;
   - a smaller e_V.
2. **Multiply by K and M explicitly** (A3), and use `StrictMath`.
3. **Snap radius r ≥ 7.40·10⁻¹⁶ rad**, at most 4.74 nm on the WGS84 ellipsoid.
   - It is separate from the error of intersection points. S2 uses kIntersectionError = 8u = 8.9·10⁻¹⁶ rad, which
     would dominate.
   - An exactly rounded crossing construction (exact components, one rounding) brings that down to about u. It is
     implemented in G3, with e_X = 1.1103·10⁻¹⁶ rad (section 8).
4. **Sites carry their lon/lat** (section 5).
5. **Predicates include |p|² exactly** instead of assuming unit length (section 4.2).
6. **Document the edge model as great elliptic arcs on the CRS ellipsoid** (section 1.1), compute areas for that
   model, and offer geodesic densification for users who need geodesic edges.

## 7. Verification

`SnapBoundTest` began as a scratch program and is now part of the test suite (G3), where it runs the production
conversions of `NVector` and `LonLatGrid.snap`. It uses 1 500 samples per set by default; the run with
`-Dsnapbound.samples=40000` passes as well (75 s). It computes κ, μ, c, e_V, δ, k_λ and k_φ, and checks them
against references computed with BigDecimal (70 digits):
- **T1:** toVector, on random grid points and on constructed worst cases: reduced arguments near ±45° and ±30°,
  longitude near 135° with latitude 20–40°, binade edges, and the arguments around π/6 where ulp(sin) changes.
- **T2:** the window, on random directions and on adversarial ones:
  - octant boundaries |x| ≈ |y| and |z| ≈ h;
  - ±180;
  - binade edges of λ and φ;
  - the poles, including horizontal components of 2⁻⁶⁰⁰ that underflow;
  - inputs scaled by 2^±300.
- **T3:** SnapPoint end to end, at grid cell centres in the worst regions: |λ| ∈ [128°, 180°] near the equator, and
  λ ≈ 135° with φ ≈ 20–40°.

Results of the scratch program with 40 000 samples per set and seed 7 (`run-40000-seed7.txt`). The vendored
GeographicLib is bit-identical to the one it used (G1), so these hold for the production code:

| Check | n | Max observed | Bound | % |
|---|---|---|---|---|
| ∠(V(ℓ), U(ℓ)) | 240 000 | 2.138·10⁻¹⁶ | e_V = 4.917·10⁻¹⁶ | 43 |
| \| \|V\| − 1 \| | 240 000 | 1.80 u | 3.83 u | 47 |
| StrictMath sin / cos error | 480 000 | 0.72 / 0.80 ulp | 1 ulp | 72 / 80 |
| Longitude steps to λₙ | 320 000 | 2 | 6 | 33 |
| Latitude steps to φₙ | 320 000 | 3 | 8 | 38 |
| StrictMath atan2 error | 320 000 | 1.44 ulp | 2 ulps | 72 |
| SnapPoint, window | 10 000 | 3.179·10⁻¹⁶ | δ = 7.397·10⁻¹⁶ | 43 |
| SnapPoint, plain | 10 000 | 4.711·10⁻¹⁶ | (δ) | 64 |

There were no violations, and the plain conversion never needed the window fallback. The bounds are within a factor
of about 2.3 of what is observed.

A tighter analysis could lower δ towards the observed 3.2·10⁻¹⁶. It would need the error per argument instead of the
global maxima A and ρ, and the actual errors of `StrictMath` instead of the 1 and 2 ulp of the specification. That
is not needed for correctness, because the snap radius only has to be at least δ.

The separations in section 1.1 come from a second scratch program, `GreatEllipse`. It samples each geodesic at 63
interior points with GeographicLib and takes the largest distance to the plane through the centre and the ECEF
endpoints. Because that plane cuts the surface almost at right angles, this distance equals the lateral separation
on the surface to within a relative O(f).

## 8. Crossing points: the construction error e_X

A site made from the crossing of two edges is displaced by the error of the crossing construction plus the snap
displacement. `EllipsoidConstructions.crossing` (`geographic-kernel.md` §4) makes the first term as small as
rounding allows.

**Construction.** For a crossing of a–b and c–d, the exact crossing direction is X = s (a × b) × (c × d) with
the sign s = σ(cda) of the determinant [cda]. Its components are polynomials of degree 4 in the input doubles and are computed exactly. With m the
largest |X_i|, let X′ = X / m, whose largest component is ±1. The result is X̂_i = fl(X′_i), each quotient
correctly rounded (`EllipsoidConstructions.round`). X′ depends on the ray of X only, so the result is the same
whichever edges through the crossing point define it. (Until G15 the scaling was by a power of two, which is
exact but leaves a factor in [1, 2) that depends on the edges.)

**Bound.** For each component:
- if |X′_i| ≥ 2⁻¹⁰²², then |X̂_i − X′_i| ≤ u |X′_i|;
- otherwise X̂_i is subnormal or zero, and |X̂_i − X′_i| ≤ 2⁻¹⁰⁷⁵.

So the error vector has length |X̂ − X′| ≤ u |X′| + √3 · 2⁻¹⁰⁷⁵. Every vector within a distance ε of X′ makes an
angle of at most asin(ε / |X′|) with it, and |X′| ≥ 1, so

  ∠(X̂, X) ≤ asin(u + 2⁻¹⁰⁷⁴) ≤ **e_X = 1.1103·10⁻¹⁶ rad** = 1.0001 u,

at most 0.711 nm on the WGS 84 ellipsoid (ρ ≤ a²/b).

**Comparison.** S2's `GetIntersection` has kIntersectionError = 8u = 8.9·10⁻¹⁶ rad. A site made from a crossing is
within r = e_X + `SNAP_RADIUS` = 1.1103·10⁻¹⁶ + 7.4·10⁻¹⁶ = 8.51·10⁻¹⁶ rad of the exact crossing: at most 5.45 nm on
WGS 84, against 10.4 nm with S2's construction.

**Verification.** `EllipsoidConstructionsTest` constructs 5 000 random crossings of edges from 10⁻¹² to 30 degrees:
- every component is bit-identical to the BigDecimal value, scaled and correctly rounded by an independent routine;
- the largest observed error exceeds 0.5 e_X, so the bound is nearly tight;
- every snapped crossing lies within e_X + `SNAP_RADIUS` of the exact crossing.
