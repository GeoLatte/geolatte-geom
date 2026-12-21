# The ellipsoid kernel

*Research note for phase G3 of [`geographic-operations.md`](geographic-operations.md), 2 December 2026.*

This note covers layer L1 of the plan: the representation of positions, the exact predicates on positions and
edges, the exactly rounded crossing construction, and the snapping of vectors to the lon/lat grid. The code:

| Class | Package | Content |
|---|---|---|
| `NVector` | `org.geolatte.geom.cga.geographic` (shared) | toVector, toLatLon, the carried lon/lat |
| `EllipsoidPredicates` | `org.geolatte.geom.cga.geographic.exact` | orientation, equality, edge intersection, order around a position, order along an edge, distance comparisons |
| `EllipsoidConstructions` | same | the exactly rounded crossing point; the anchor point of the snap rounding (G5) |
| `SnapPredicates`, `RootSigns` | same | the predicates of the snap rounding, and exact signs of sums with square roots (G5) |
| `LonLatGrid` | same | SnapPoint |
| `Summation` (extended) | `org.geolatte.geom.cga.exact` | exact sums of products of up to four doubles, products of sums, the exponent of the exact value |

The bounds on the conversions and on snapping are derived in [`geographic-snap-bound.md`](geographic-snap-bound.md);
the bound on the crossing construction is its §8.

## 1. Positions

**Normals.** A position with geodetic longitude λ and latitude φ is represented by its surface normal
U = (cos φ cos λ, cos φ sin λ, sin φ), an n-vector. The position on the ellipsoid is a positive multiple of D·U with
D = diag(1, 1, 1 − e²), so every determinant of normals has the sign of the determinant of the positions. Planes
through the centre correspond to planes through the origin in the space of normals (`geographic-snap-bound.md`
§1.1). Everything below therefore works on the sphere of normals. It is exact for the positions that the
vectors represent, on the ellipsoid as on the sphere.

**`NVector`.** Three doubles, finite, with the largest magnitude in [1/4, 2]. The vector need not have unit length:
no predicate assumes it, since |V| − 1 reaches 3.83 u for toVector (`geographic-snap-bound.md` §4.2).
- `NVector.of(lon, lat)` is toVector. It carries its lon/lat, which `getLon()` and `getLat()` return unchanged:
  converting back does not reproduce them in about 21% of the cases, and sites must keep theirs (§5 of the snap
  note). Its largest component is at least 1/√3 − 4u.
- A vector built from components (a constructed crossing point) carries NaN. Its lon/lat is computed with
  toLatLon, with −180 and −0 replaced by 180 and 0.
- The range [1/4, 2] bounds every product in the filters, which keeps the filter bound of §3.1 simple.
  Constructions scale their result by a power of two, which is exact.

**Units.** The kernel works in degrees. A CRS in another angular unit (grads, say) needs a conversion that is not
exact, which would break the reproduction of input vertices. The topological operations of G4 and later will
therefore require degree units; the measures of G2 convert other units.

## 2. Predicates

Notation: [abc] = a · (b × c) is the determinant of a, b and c, and σ(abc) ∈ {−1, 0, 1} its sign, the
*orientation*. It is positive when c lies to the left of the great ellipse from a to b, seen from outside.
n = a × b is the normal of the plane of an edge a–b.

**Edges.** An edge is the shorter arc between two positions. Its endpoints must be different and not antipodal:
then a × b ≠ 0, and the edge is the set of positive combinations αa + βb (α, β ≥ 0, not both 0), normalised.
Positions with the same direction (the poles with different longitudes, ±180, or a vector and its double) are the
same position; `samePosition` tests a × b = 0 and the sign of the direction exactly.

### 2.1 A position on an edge

For p in the plane of a–b, write p = αa + βb. Taking cross products with b and a and dotting with n gives

  (p × b) · n = α |n|²,  (a × p) · n = β |n|².

So p lies on the closed edge if and only if both are ≥ 0. By the Binet–Cauchy identity
(p × q) · (r × s) = (p·r)(q·s) − (p·s)(q·r), these are polynomials of degree 4.

### 2.2 Edge intersection

Let m = c × d, and X = n × m, which spans the line in which the two planes meet. With the triple product
expansion a × (n × m) = n (a·m) − m (a·n) and a · n = 0:

  (a × X) · n = |n|² [cda],  (X × b) · n = −|n|² [cdb],
  (c × X) · m = −|m|² [abc],  (X × d) · m = |m|² [abd].

So X lies inside a–b iff [cda] > 0 > [cdb], and inside c–d iff [abd] > 0 > [abc]. For −X all four signs flip.
When no orientation is zero, the edges therefore cross if and only if

  **σ(cda) = −σ(cdb) = −σ(abc) = σ(abd) ≠ 0**,

and the crossing point is σ(cda) · X. The four determinants differ in size; only their signs are compared. The first two equalities alone are not enough: they also hold when the
great ellipses meet on the antipodal side of both edges.

The remaining cases:
- **C and D strictly on one side of the plane of a–b** (or A and B of c–d): the whole edge c–d lies in that open
  half space, so the edges are disjoint. This test comes first.
- **All four positions in one plane** (both orientations of c and d zero): the edges are arcs of one great ellipse,
  each shorter than half of it, so their intersection is connected: empty, one point, or an arc. Two arcs that
  met at both ends would together cover the whole ellipse. The endpoints that lie on the other edge (§2.1) decide
  between `DISJOINT`, `TOUCHING` (they are all the same position) and `OVERLAPPING`.
- **One endpoint on the other plane, planes different:** say [abc] = 0. The planes meet in the line through ±c. The
  edge c–d contains c but not −c, so the edges touch if and only if c lies on a–b. The four such tests cover all
  combinations, including c = a.

The result is the existing `SegmentIntersection` enum, so that the algorithms of G4 can be written like the
planar ones.

### 2.3 Directions around a position

The tangent at o in the direction of a is t(a) = a − (a·ô)ô, the projection of a onto the tangent plane. It is
zero exactly when a is o or its antipode, which is rejected. Two identities give exact tests:

  ô · (t(a) × t(b)) = [o a b] / |o|,  sign(t(a) · t(b)) = sign(|o|² (a·b) − (o·a)(o·b)).

So b turns counterclockwise from a around o iff [oab] > 0, and the angle between them is acute iff the second
expression is positive (degree 4). Directions are compared as in the planar `compareDirections`: first by the half
turn in which they lie relative to a reference direction r, then by [oab]:
- **Reference:** towards the north pole, r = (0, 0, 1). Then [ora] = o_y a_x − o_x a_y has degree 2, and the
  tangent product (o_x² + o_y²) a_z − o_z (o_x a_x + o_y a_y) has degree 3.
- **At a pole** (o_x = o_y = 0 exactly), towards (1, 0, 0), longitude 0. Then [ora] = o_z a_y, and the tangent
  product is o_z² a_x.

The order around a position is preserved by the map from normals to the ellipsoid, which preserves orientation.

### 2.4 Order along an edge

Positions p and q whose projections lie on a–b (or are less than half a turn apart) are ordered by the sign of
(p × q) · n, which is degree 4 by Binet–Cauchy. Components along n do not contribute, so no projection is computed.

Crossing points are ordered without constructing them:
- **A position p and the crossing X = s (n × m)** with c–d, where s = σ(cda):
  (p × X) · n = s ((p·m)|n|² − (m·n)(p·n)), which has degree 7.
- **Two crossings X₁ = s₁ (n × m₁) and X₂ = s₂ (n × m₂):** by (n × m₁) × (n × m₂) = [n m₁ m₂] n,

  (X₁ × X₂) · n = s₁ s₂ [n m₁ m₂] |n|²,

  so the order is the sign of a determinant of three cross products, which has degree 6 instead of the 10 of the
  direct formula.

### 2.5 Distances

Distances are angles between normals. They are compared, never computed:
- **Two distances,** ∠(x, a) against ∠(x, b): compare (x·a)/|a| with (x·b)/|b|. If the signs of x·a and x·b
  differ, they decide. Otherwise compare (x·a)²|b|² with (x·b)²|a|², with the inequality reversed when both dot
  products are negative. This has degree 6.
- **A distance and a radius r ∈ [0, π/2],** given as the double s = sin²r: if x·y < 0 the angle is larger; if
  x·y = 0 it is π/2. Otherwise compare |x × y|² with s |x|²|y|² (degree 4, times s). The radius is defined by s
  exactly, so the caller chooses its rounding.
- **The distance from x to an edge:** the projection of x onto the plane is αa + βb with the signs of §2.1, computed
  with x in place of p, since components along n drop out. If α, β ≥ 0 the distance is the angle between x and
  the plane, with sin² = (x·n)² / (|x|²|n|²) (degree 6). Otherwise the nearest point of the edge is an endpoint,
  because the distance from x to the points of a great circle grows with their angle from the projection.

### 2.6 Directions at a crossing point (added in G4)

Where two edges a–b and c–d cross at X = s (n × m), with n = a × b, m = c × d and s = σ(cda), the relate engine
orders the four ends without constructing X (`compareDirectionsAtCrossing`). An end lies on a great ellipse with
normal u = p × q, and it leaves X in the tangent direction t(u) = u × X. With
(A × X) × (B × X) = [A B X] X and n · X = 0:
- **Side of the reference** t(n), the direction a→b: X · (t(n) × t(u)) = |X|² s ((n·n)(u·m) − (n·m)(u·n)).
- **Same or opposite direction as the reference:** t(n) · t(u) = |X|² (n·u).
- **Two ends in the same half turn:** X · (t(u₁) × t(u₂)) = |X|² s ((u₁·n)(u₂·m) − (u₁·m)(u₂·n)), positive if
  u₂ is counterclockwise from u₁.

All factors are dot products of cross products (degree 4 each), so the expressions have degree 8. They are filtered
with `Interval` and decided with `Summation`. The half turns are those of the planar `compareDirections`.

### 2.7 Predicates of the snap rounding (added in G5)

The snap rounding ([`geographic-snap-rounding.md`](geographic-snap-rounding.md)) decides which sites near an edge
a–d are nearest to its points. With n = a × d, a site s has a height above the plane of the edge and a foot F_s
(the point of the great ellipse at its azimuth). `SnapPredicates` provides:
- **`envelopeOrientation(a, d, x, y, z)`:** whether y beats x and z at their equidistant point, the sign of
  |x|[y z n] + |y|[z x n] + |z|[x y n]. This is the orientation of the projections of the unit vectors onto the
  plane of the edge.
- **`compareHeight`, `compareHeights`:** (s·n)² against sin²r |s|²|n|², and the heights of two sites.
- **`compareFootDistances(a, d, s, t)`:** whether s is nearer to F_s than t, the sign of (F·s)|t| − (F·t)|s|.
- **`compareBisectorDistance(a, d, x, y, sin²r)`:** the distance from x to the point n × (x̂ − ŷ) against r. With
  g = [n x y], S = |x|², U = |y|², it is within r iff g > 0 and g² ≥ (1 − sin²r)(X + √(SU)·Y), where
  X = 2|n|²SU − U(n·x)² − S(n·y)² and Y = 2(n·x)(n·y) − 2|n|²(x·y).
- **`belowChord(a, d, b, c, q)`:** whether q lies on the chord b–c, or between the edge and the chord, at its
  azimuth (the empty-sliver test; polynomial, degree 7).
- **`chordExceeds(a, d, b, c, sin²r)`:** whether the chord leaves the band of half-width r around the great
  ellipse of the edge. The height along the chord has an interior extremum iff [m b n] and [m c n] (m = b × c)
  have opposite signs; its square is then |m × n|²/(|m|²|n|²).

The norms make some of these signs of sums with square roots. `RootSigns` decides A + B√C, α√X + β√Y and
α√X + β√Y + γ√Z exactly:
- from the signs of the terms where they agree;
- otherwise from the sign of a difference of squares, A² − B²C;
- a sum of three roots is first reduced to the form A + B√C by squaring once more.

The interval filters bound the square roots with a correctly rounded `Math.sqrt`, widened by one ulp.

## 3. Arithmetic

Each predicate evaluates its polynomial with a floating point filter, and only when the filter cannot decide
computes the exact sign with `Summation`. `Summation` is exact for any magnitudes: a product whose rounding error
would underflow goes to a BigInteger part. So the predicates need no further fallback.

### 3.1 The orientation filter

Orientation is the most frequent predicate, so its filter is a static error bound instead of interval arithmetic.
The determinant is evaluated as

  m_i = fl(fl(p_i) − fl(q_i)),  det = fl(fl(fl(a_x m₁) + fl(a_y m₂)) + fl(a_z m₃)),

with p₁ = b_y c_z, q₁ = b_z c_y and cyclically. Let S_i = |p_i| + |q_i| and P = Σ |a_i| S_i (the permanent).
When no product underflows:
- |m_i − M_i| ≤ u|M_i| + u(1 + u)S_i ≤ (2u + u²) S_i, where M_i is the exact minor.
- The products a_i m_i and the two additions add at most γ₃ Σ|a_i m_i| with γ₃ = 3u/(1 − 3u). And
  |a_i m_i| ≤ (1 + 2u + u²)|a_i| S_i.
- Together: |det − exact| ≤ (2u + u² + γ₃(1 + 2u + u²)) P ≤ (5u + 18u²) P.
- The computed permanent P̂ is a sum of positive rounded terms with at most five roundings each, so
  P ≤ (1 − u)⁻⁵ P̂ ≤ (1 + 5u + 16u²) P̂.

The bound used is fl(E·P̂) with **E = (5 + 64u) u**, which covers (5u + 46u²) P̂ including its own rounding.

**Underflow.** A product that underflows has an absolute error of at most 2⁻¹⁰⁷⁵. With components of magnitude at
most 2 (§1), the nine products contribute less than 2⁻¹⁰⁷⁰. The margin 2⁻¹⁰⁶⁰ is added to the bound, so the filter
never decides a determinant that is zero or tiny; those go to the exact stage.

### 3.2 The other filters

The other predicates use machine interval arithmetic (`Interval`), which needs no derivation: each operation
encloses the exact result. They are called less often. G6 benchmarks will show whether a static bound is worth
deriving for any of them.

Two additions from the G4 benchmarks, where edges that share a vertex are compared all the time:
- **Equal coordinates.** When the filter does not decide, and two of the vectors have identical coordinates (a
  shared vertex), the result is exact without the exact stage. A determinant with two equal rows is 0, as is a cross
  product of equal vectors, and an endpoint lies on its closed edge. Before this, every pair of consecutive edges went
  to `Summation`, because a filter cannot certify an exact zero.
- **The 2×2 minors** of the same-position test: with p = aᵢbⱼ and q = aⱼbᵢ rounded,
  |fl(p − q) − (p − q)| ≤ (2u + u²)(|p| + |q|) + 3·2⁻¹⁰⁷⁵. A minor whose computed value exceeds
  3u(|p̂| + |q̂|) + 2⁻¹⁰⁶⁰ is not zero. For distinct positions, one minor nearly always passes this test, so the
  interval stage is skipped.

Together these made relate about three times faster.

One more from the G5 benchmarks: **cross products of nearby vectors.** The normal n = a × d of a short edge is much
smaller than its terms. Subtracting two product intervals leaves an absolute width of about one ulp of 1, which for
a 0.01° edge is a relative error of 10⁻¹². No height of order 10⁻¹⁵ could then be decided by the filter.
- `crossI` now writes each product as p q = x + e, with the exact error e = fma(p, q, −x).
- It encloses (x − y) + (e_x − e_y) with two narrowest differences, which is accurate to about one ulp of the
  result.
- Products below 2⁻⁹⁶⁸, whose fma error may be inexact, keep the plain interval product.

Together with a better hash set in the snap rounder, this halved the time of the snap rounding on 100 000-vertex
rings with many crossings. Relate was unaffected.

### 3.3 Degrees

| Predicate | Degree | Exact stage |
|---|---|---|
| orientation | 3 | 6 products of 3 doubles |
| same position | 2 | 3 minors of degree 2 |
| on an edge, order of positions along an edge | 4 | Binet–Cauchy |
| direction around a position | 2–4 | the half, then orientation |
| position against a crossing, along an edge | 7 | products of sums |
| two crossings along an edge | 6 | [n m₁ m₂] |
| two distances | 6 | (x·a)²|b|² − (x·b)²|a|² |
| distance against a radius | 4 (+ s) | |x × y|² − s|x|²|y|² |
| distance to an edge against a radius | 6 (+ s) | (x·n)² − s|x|²|n|² |
| envelope test (snap rounding) | 4 per term, with √ of degree 2 | three roots; 20 after squaring |
| foot comparison | 6, with √ of degree 2 | two roots; 14 after squaring |
| distance of an equidistant point against a radius | 8, with √ of degree 4 | A + B√C; 16 after squaring |
| below a chord, chord against a band | 7, 8 | polynomial |
| crossing point (construction) | 4 per component | correctly rounded, §4 |

## 4. The crossing construction

`EllipsoidConstructions.crossing(a, b, c, d)` requires a crossing (§2.2). It computes X = s (a × b) × (c × d),
with the sign s = σ(cda), exactly as three `Summation`s. Each component is a polynomial of degree 4. It then finds the
exponent e of the largest component, and returns the components multiplied by 2⁻ᵉ and correctly rounded
(`Summation.round(−e)`).
- The largest component lies in [1, 2], so the result satisfies the range of §1.
- Every component has a relative error of at most u, or an absolute error of at most 2⁻¹⁰⁷⁵ if it is subnormal.
- So the direction is within **e_X = 1.1103·10⁻¹⁶ rad**, about 0.71 nm on WGS 84. The derivation is in §8 of the
  snap note.

Snapping the result moves it by at most `SNAP_RADIUS` = 7.4·10⁻¹⁶ more. A site made from a crossing is therefore
within r = e_X + 7.4·10⁻¹⁶ = 8.51·10⁻¹⁶ rad of the exact crossing, at most 5.45 nm on WGS 84.

**The anchor point** of the snap rounding, `EllipsoidConstructions.bisector(a, d, b, c)`, is the point of the edge
a–d equidistant from b and c: ±n × (b̂ − ĉ). For nearby b and c, b̂ − ĉ cancels to the size of their distance, so
it is computed with `BigDecimal` at 80 digits (anchors are rare), normalised, and rounded to doubles once.

**The accuracy of the anchor point is not certified.** `BISECTOR_ERROR` = 1.12·10⁻¹⁶ is the error of the final
rounding. It bounds the result only when 80 digits resolve b̂ − ĉ, and no fixed precision does that for all
doubles:
- Take the equator from (−45, 0) to (45, 0), b = (0, 10⁻⁶⁰) and c = (10⁻¹²², 0), with vectors (1, 0, z) and
  (1, y, 0). The equidistant longitude β satisfies tan β = (√(1 + y²)/√(1 + z²) − 1)/y ≈ −z²/2y, so
  β ≈ −0.7175 rad. At 80 digits both lengths round to 1, and the construction returns longitude 0.
- This pair is not known to occur as an anchor: anchors are requested for chain sites about ρ apart, for which
  80 digits are ample. A bound on the conditioning for the pairs that the snap rounding requests, or a
  precision that is raised until the error is certified, is open (R11 of the plan). The termination proof of the
  snap rounding depends on it (`geographic-snap-rounding.md` §7).

The rounding uses BigInteger arithmetic. That is simple and provably correct, but not fast. A first rough timing
(a plain loop, no JMH, one machine) gives 2.2 µs per crossing and 0.4 µs more for snapping it, against 3 ns for an
orientation decided by the filter and 16 ns for an edge intersection. G6 will benchmark properly.

## 5. SnapPoint

`LonLatGrid.snap(p)` implements §5 of the snap note:
1. A vector that carries a lon/lat is returned unchanged. This makes snapping idempotent, and keeps input vertices.
2. Otherwise it tries the grid position of toLatLon(p).
3. If that is too far, it searches the window of 13 × 17 grid positions, comparing distances exactly.

The result must be within the radius whose squared sine is `SNAP_SIN2` = (7.397·10⁻¹⁶)². That is at least sin²δ,
and the angle is at most `SNAP_RADIUS` = 7.4·10⁻¹⁶. The check is exact, so the guarantee holds whatever the accuracy
of `StrictMath`. The theorem of the snap note only shows that the final `IllegalStateException` cannot be thrown.

The window is centred on the raw result of `atan2d`, which can be −180. The longitude of the returned site is
normalised to (−180, 180] afterwards, which does not change the vector.

## 6. Verification

- **`EllipsoidPredicatesTest`:**
  - **Exact configurations:** on the equator, on the meridians 0, 90 and 180 and the plane x = y (the only
    meridian planes that are exact in doubles), poles, the antimeridian, antipodal positions, edges of 10⁻³⁰⁰°.
  - **The exact stage against BigDecimal:** 20 000 random triples, half of them with the third position rounded
    from a combination of the first two, so that more than 1 000 cases are beyond the filter.
  - **The crossing rule against an independent formulation:** the edges cross iff ±X is a positive combination of
    the endpoints of both edges. Tested on 20 000 configurations, including shared endpoints, near-coplanar
    positions and overlapping edges on the equator.
  - **Directions** against tangent angles computed in doubles, and the order along an edge against BigDecimal.
  - **Directions at a crossing:** exact planes through (1, 0, 0), and 2 000 random crossings, half of them between
    nearly coplanar edges. The four ends must sort to a→b, the end to its left, b→a, and the end to its right.
  - **Distances against BigDecimal** on near ties: mirrored positions, and radii within 10⁻¹⁵ of the distance.
    Edge distances are also checked against a golden-section search along the edge.
- **`SnapPredicatesTest`:** each snap predicate against a BigDecimal reference at 300 digits that uses the geometric
  definition (unit vectors, projections, azimuths, angles), not the polynomial. The inputs are near ties: sites
  about ρ apart for the envelope test, equidistant points at the radius, sites at the height of the chord. The
  reference is checked on the exact planes (equator, meridian 90, plane x = y) and on random edges.
  - Most cases reach the exact stage of `RootSigns`: about 1 500 of the 2 000 envelope tests (three roots), all
    4 000 foot comparisons (two roots), and 3 960 of the 4 000 distances of equidistant points (A + B√C).
  - The bisector construction is checked to be on the edge and within `BISECTOR_ERROR` of the exact point.
- **`EllipsoidConstructionsTest`:**
  - 5 000 random crossings, from edges of 10⁻¹² to 30 degrees, are bit-identical to the BigDecimal reference
    scaled and correctly rounded by an independent routine.
  - The largest error is above half of e_X, so the bound is nearly tight.
  - Every snapped crossing is within e_X + `SNAP_RADIUS` of the exact one.
- **`SnapBoundTest`:** the former scratch program, now in the suite with 1 500 samples per set, or more with
  `-Dsnapbound.samples`. It recomputes the constants, checks T1–T3 against BigDecimal, and runs
  `LonLatGrid.snap` itself at grid cell centres.
- **`NVectorTest`** and **`SummationTest`** cover the conversions, the carried lon/lat, the range check, and the new
  `Summation` operations against BigDecimal.
