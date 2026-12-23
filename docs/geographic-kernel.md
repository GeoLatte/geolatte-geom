# The ellipsoid kernel

*Research note for phase G3 of [`geographic-operations.md`](geographic-operations.md), 2 December 2026. Since 23
December 2026 `Summation` multiplies two sums as integers (§3.3), and the envelope orientation and the foot
distances of the snap rounding have floating point filters with proven bounds (§3.5).*

This note covers layer L1 of the plan: the representation of positions, the exact predicates on positions and
edges, the exactly rounded crossing construction, and the snapping of vectors to the lon/lat grid. The code:

| Class | Package | Content |
|---|---|---|
| `NVector` | `org.geolatte.geom.cga.geographic` (shared) | toVector, toLatLon, the carried lon/lat, the factors of the vector |
| `EllipsoidPredicates` | `org.geolatte.geom.cga.geographic.exact` | orientation, equality, edge intersection, order around a position, order along an edge, distance comparisons |
| `EllipsoidConstructions` | same | the exactly rounded crossing point; the anchor point of the snap rounding (G5) |
| `SnapPredicates`, `RootSigns` | same | the predicates of the snap rounding, and exact signs of sums with square roots (G5) |
| `HeightFilter` | same | a floating point filter for heights above the plane of an edge, and for distances (fixed grids) |
| `SnapFilter` | same | floating point filters for the envelope orientation and the foot distances of the snap rounding |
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

**`NVector`: the vector is a product of factors (G12).** A position is the vector

  V = (r·c, r·s, z),

with four doubles r ≥ 0, c, s and z, and **exact** products. The predicates decide on V.
- `NVector.of(lon, lat)` is toVector: r = cφ, c = cλ, s = sλ and z = sφ, the values that `sincosd` computes. It
  carries its lon/lat, which `getLon()` and `getLat()` return unchanged: converting back does not reproduce them
  in about 21% of the cases, and sites must keep theirs (§5 of the snap note).
- A vector built from components (a constructed crossing point) has r = 1, so V is the three doubles. It carries
  NaN for the lon/lat, which is computed with toLatLon, with −180 and −0 replaced by 180 and 0.
- `getX()` and `getY()` are the products rounded to doubles, for the filters and for numerical work. Each is
  within a relative u of the exact component. They are V itself for vectors of components, on the equator, at
  the poles, and wherever the products happen to be exact (`isExact()`).
- The largest magnitude of the components is in [1/4, 2]: at least 1/√3 − 4u for toVector, and constructions
  divide their result by its largest component. This bounds every product in the filters (§3.1).
- The vector need not have unit length: no predicate assumes it, since |V| − 1 reaches 2.83 u for toVector
  (`geographic-snap-bound.md` §4.2).

**Why the products are not rounded.** Until G12 the vector was (fl(cφ·cλ), fl(cφ·sλ), sφ). Positions with the same
longitude then did not lie in one plane: the two products were rounded differently for each latitude. Of the points
(10, 10), (10, 20) and (10, 30) the middle one was not on the edge between the others, and `intersects` of a
meridian and a point on it was false. Only the meridians 0, 90, 180 and the plane x = y were exact.

With exact products:
- **A meridian is an exact great ellipse.** Positions with the same longitude double have the same c and s. The
  minor x y′ − y x′ of two of them is r r′ (c s − s c) = 0, so three of them have determinant 0, and so has any
  position on the opposite meridian whose longitude is 180° away exactly.
- **The equator is an exact great ellipse**, as before: z = sin 0 = 0.
- **A parallel is not a great ellipse**, and nothing is claimed for it.
- Two different longitude doubles can have the same c and s, and are then the same meridian: near 45° the sine
  and the cosine both change by less than one ulp between adjacent doubles. This is consistent with the bound
  e_V: the positions are closer than the conversion error.
- A stored geometry is classified by the new vectors. Where the earlier, rounded vectors gave another answer,
  the answer changes; the difference between the two vectors is below 2·10⁻¹⁶ rad (1.3 nm).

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
same position; `samePosition` tests a × b = 0 and the sign of the direction exactly. Since G12 a position of
toVector and the vector of its rounded components are in general *not* the same position.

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

**Many points along one edge** (`EdgeOrder`, since 23 December 2026). The relate engine sorts all nodes in the
interior of a segment along it. `EdgeOrder` computes what depends on one point once: the normal m of a crossing
edge and the sign s. It also gives each point a key: an interval that contains the pseudo-angle
k = 1 − C/(|C| + S) of the coordinates C = X·a and S = X·t of the point in the plane of the edge, with t = n × a
(for a crossing, X = s ((n·d) c − (n·c) d) = s (n × m)).
- For X after a, at an angle θ < π, C = |X||a| cos θ and S = |X||t| sin θ > 0. The pseudo-angle increases with the
  direction of (C, S), and so with θ: positive factors do not change the order of directions in the upper half
  plane. Nothing needs normalising.
- C and S are enclosed in interval arithmetic. k decreases with C, and increases with S for C > 0 and decreases with
  it for C < 0, so its bounds over the box of C and S are at two corners. Evaluated in floating point, each is
  within 4.0002u of the exact value (|C| + S and the quotient q, |q| ≤ 1, have relative errors of at most u, and
  1 − q one more); they are widened by 2⁻⁴⁸. Without S > 0, or near underflow, the key is [0, 2].
- Points whose keys do not overlap are in the order of their keys, and points at the same place have overlapping
  keys. So the engine sorts by the lower ends of the keys, and sorts each run of overlapping keys with the exact
  comparisons above, which `EdgeOrder.compare` makes with the same filters. In the relate benchmark at 100,000
  vertices no two neighbouring keys overlap (11,167 keys, at most 7.3·10⁻¹⁵ wide).
- `EllipsoidPredicatesTest` checks `EdgeOrder` against `compareAlong` (with several crossings at one place) and the
  key bounds against the exact pseudo-angle on boxes of every size.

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
The determinant is evaluated on the rounded components â, b̂, ĉ (`getX()`, `getY()`, `getZ()`), as

  m_i = fl(fl(p_i) − fl(q_i)),  det = fl(fl(fl(a_x m₁) + fl(a_y m₂)) + fl(a_z m₃)),

with p₁ = b_y c_z, q₁ = b_z c_y and cyclically. Let S_i = |p_i| + |q_i| and P = Σ |a_i| S_i (the permanent).
When no product underflows:
- |m_i − M_i| ≤ u|M_i| + u(1 + u)S_i ≤ (2u + u²) S_i, where M_i is the exact minor.
- The products a_i m_i and the two additions add at most γ₃ Σ|a_i m_i| with γ₃ = 3u/(1 − 3u). And
  |a_i m_i| ≤ (1 + 2u + u²)|a_i| S_i.
- Together: |det − [âb̂ĉ]| ≤ (2u + u² + γ₃(1 + 2u + u²)) P ≤ (5u + 18u²) P, with P the permanent of the rounded
  components.
- The computed permanent P̂ is a sum of positive rounded terms with at most five roundings each, so
  P ≤ (1 − u)⁻⁵ P̂ ≤ (1 + 5u + 16u²) P̂. So |det − [âb̂ĉ]| ≤ (5u + 46u²) P̂.
- **The rounding of the components (G12).** Each rounded component is within a relative u of the exact one. Each
  of the six terms of the determinant is a product of three components, so it changes by at most
  (1 + u)³ − 1 = 3u + 3u² + u³ of its exact magnitude, and that magnitude is at most (1 − u)⁻³ times that of the
  rounded term. So |[âb̂ĉ] − [abc]| ≤ (3u + 3u² + u³)(1 − u)⁻³ P ≤ (3u + 13u²) P ≤ (3u + 29u²) P̂.
- In all: |det − [abc]| ≤ (8u + 75u²) P̂.

The bound used is fl(E·P̂) with **E = (8 + 96u) u**, which covers this including its own rounding. Before G12 it
was (5 + 64u) u. The same constant is used for vectors of components, for which the last step adds nothing.

**Underflow.** A product that underflows has an absolute error of at most 2⁻¹⁰⁷⁵. With components of magnitude at
most 2 (§1), the nine products contribute less than 2⁻¹⁰⁷⁰. A component that is rounded to a subnormal is off by
at most 2⁻¹⁰⁷⁵ instead of a relative u; its cofactor is at most 8, so the six components contribute less than
2⁻¹⁰⁶⁹. The margin 2⁻¹⁰⁵⁸ is added to the bound, so the filter never decides a determinant that is zero or tiny;
those go to the exact stage.

**Exact zeros and the exact stage.** When the filter does not decide:
- two vectors with the same factors give 0 (a shared vertex);
- the sign of c·(a × b) with the normal of a and b (§3.4), whose error is relative to |a × b| where that of the
  filter is relative to the permanent, about |a||b||c|: for an edge of 10 m a million times smaller. It decides
  1,600 of the 9,600 orientations per buffer of a 1,000-vertex noisy line that the filter leaves; the others are
  consecutive edges of the snapped output, collinear to within the snap radius (heights of 10⁻¹⁵ to 10⁻¹⁸ rad),
  which no double precision filter decides (since 23 December 2026);
- three vectors with z = 0 give 0 (the equator);
- otherwise the determinant is expanded along the third column:

    [abc] = z_a M(b, c) − z_b M(a, c) + z_c M(a, b),  M(u, v) = r_u r_v (c_u s_v − s_u c_v).

  The factor c_u s_v − s_u c_v is computed first, exactly. It is 0 for two positions on one meridian, and the term
  is then skipped; for three positions on a meridian nothing is left. Otherwise the term is a product of five
  doubles, formed as a product of two sums.
- For three vectors with exact components the six products of three doubles are summed, as before.

### 3.2 The other filters

The other predicates use machine interval arithmetic (`Interval`), which needs no derivation: each operation
encloses the exact result. They are called less often. G6 benchmarks will show whether a static bound is worth
deriving for any of them. Two of the snap rounding were (§3.5). Since 23 December 2026 `Interval.mul` takes the two
corners that the signs of the bounds select, where it took the extremes of all four, each rounded both ways.

Two additions from the G4 benchmarks, where edges that share a vertex are compared all the time:
- **Equal factors.** When the filter does not decide, and two of the vectors have identical factors (a
  shared vertex), the result is exact without the exact stage. Equal rounded components are not enough since G12. A determinant with two equal rows is 0, as is a cross
  product of equal vectors, and an endpoint lies on its closed edge. Before this, every pair of consecutive edges went
  to `Summation`, because a filter cannot certify an exact zero.
- **The 2×2 minors** of the same-position test: with p = aᵢbⱼ and q = aⱼbᵢ rounded,
  |fl(p − q) − (p − q)| ≤ (2u + u²)(|p| + |q|) + 3·2⁻¹⁰⁷⁵. With the rounding of the components (G12), each
  product is within another 2u + u² of the exact one, so a minor whose computed value exceeds
  6u(|p̂| + |q̂|) + 2⁻¹⁰⁵⁸ is not zero. For distinct positions, one minor nearly always passes this test, so the
  interval stage is skipped.

Together these made relate about three times faster.

One more from the G5 benchmarks: **cross products of nearby vectors.** The normal n = a × d of a short edge is much
smaller than its terms. Subtracting two product intervals leaves an absolute width of about one ulp of 1, which for
a 0.01° edge is a relative error of 10⁻¹². No height of order 10⁻¹⁵ could then be decided by the filter.
- `crossI` now writes each product as p q = x + e, with the exact error e = fma(p, q, −x).
- It encloses (x − y) + (e_x − e_y) with two narrowest differences, which is accurate to about one ulp of the
  result.
- Products below 2⁻⁹⁶⁸, whose fma error may be inexact, keep the plain interval product.
- **With factors (G12):** the exact component is the rounded one plus the error e = fma(r, c, −x), a double. The
  minors with z are those of the rounded components, as above, plus the interval products of the errors with z.
  The third minor is the interval of c s′ − s c′, computed the same way, times r r′; it is exactly [0, 0] for two
  positions on one meridian. So the normals of short edges keep their relative accuracy. A vector with a product
  below 2⁻⁹⁶⁸ (a longitude below 10⁻²⁹⁰ degrees, say) has no representable error and uses plain interval products.
- The other interval filters take enclosures of the components, one ulp wide, where they took the doubles.

Together with a better hash set in the snap rounder, this halved the time of the snap rounding on 100 000-vertex
rings with many crossings. Relate was unaffected.

### 3.3 Degrees

| Predicate | Degree | Exact stage |
|---|---|---|
| orientation | 3 | 6 products of 3 doubles; with factors 3 products of 5 |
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

The degrees count components. A component of toVector is itself a product of two doubles, so in doubles the degrees
are up to twice as high (5 for orientation, as z is a single double). The exact stages take the components as sums
of two doubles; `Summation` multiplies sums exactly, so nothing else changes.

**Cost (G12).** Measured with `GeographicOrientationBenchmark` (1,024 calls) and `GeographicBenchmark`
(n = 1,000) against the commit before, 3 forks each:

| Benchmark | Before | After | |
|---|---|---|---|
| orientation, random positions | 2.37 µs | 2.38 µs | the filter decides |
| orientation, on a meridian | 137 µs | 35.9 µs | exact zero from the factors |
| orientation, on the equator | 8.91 µs | 4.06 µs | exact zero from z |
| orientation, within rounding of an edge | 149 µs | 458 µs | the exact stage, of degree 5 |
| relate, noisy polygons | 281–289 µs | 281–365 µs | the two runs of the same computation differ this much |
| relate, tiles on a meridian | 1,406 µs | 658 µs | |
| intersection, noisy polygons | 1,862 µs | 1,990 µs | |
| intersection, tiles | 7,360 µs | 7,009 µs | |
| union, noisy polygons | 1,890 µs | 1,979 µs | |
| buffer, noisy polygon | 6,741 µs | 9,056 µs | exact crossings of offset arcs |
| buffer, tile | 1,652 µs | 2,706 µs | |

- The filter is unchanged for positions in general position, so operations on such data cost the same.
- The exact stage is about three times as slow. It is reached for positions within rounding of a great ellipse
  that is not a meridian or the equator, which is rare in data.
- The buffer constructs many crossing points, each exactly rounded from components of twice the degree. It is a
  third slower, and two thirds on a tile.
- Three measures keep the rest level:
  - The order of positions along an edge (`crossDotSign`) has a static filter on the rounded components, like
    orientation: each of its four dot products is within 6u times the sum of the magnitudes of its terms of the
    exact one. Before it, relate on the tiles took 3,700 µs.
  - The crossing point is computed as [abd] c − [abc] d: two determinants and six products, instead of a cross
    product of cross products.
  - The exact dot and cross products multiply the factors directly, as products of three and four doubles.
- The predicates with square roots (the envelope test and the foot comparison of the snap rounder) multiply sums
  of products of factors, which have many partial sums since G12. Until 23 December 2026 `Summation` multiplied two
  sums as all products of pairs of partial sums, which made their exact stages about 7× as slow as before G12, and
  the buffer of noisy lines 1.5–1.7× as slow. Since then it multiplies their exact values as integers, unless both
  are single doubles: the two exact stages take 6.5 µs and 4.5 µs instead of 420 µs and 116 µs
  (`geographic-buffer.md` §6).

### 3.4 The height filter (fixed grids)

On a fixed grid of longitudes and latitudes almost every vertex is replaced by its owner, a site up to ρ away. So
the snap rounding compares the heights of many sites above the planes of arcs (`compareHeight`,
`compareEdgeDistance`), checks every chord against the deviation bound (`chordExceeds`), and checks the distance
of every vertex to its node (`compareDistance`). With interval filters these took 70 % of an overlay on a grid of
10⁻⁷. `HeightFilter` decides them in floating point with a proven error bound. It returns undecided when its
bounds do not separate, and the interval and exact stages follow unchanged. Write u = 2⁻⁵³ and η = 2⁻¹⁰⁰⁰.

**The normal.** Each component of n = a × d is a minor P₁P₂ − Q₁Q₂ of exact components, each the rounded one
plus an exact error: P = p̂ + ε with ε = `getXError()` or `getYError()`, |ε| ≤ u|p̂|(1 + 2u), and ε = 0 for z.
As in `crossI` (§3.2), the minor is computed as
- p = fl(p̂₁p̂₂), e_p = fma(p̂₁, p̂₂, −p), and the same for q, so p + e_p = p̂₁p̂₂ exactly;
- t = fl(p − q), w = fl((e_p − e_q) + (p̂₁ε₂ + ε₁p̂₂) − (q̂₁ε₄ + ε₃q̂₂)), n̂ = fl(t + w).

With μ = |p̂₁p̂₂| + |q̂₁q̂₂|, the terms of w sum to at most (3u + 2.02u²)μ in magnitude, and its computation, with
at most four roundings per term, adds at most 4.001u times that. The two roundings of t and of t + w add
2.0003u|n̂| + 1.0001u|w|, and the neglected products ε₁ε₂ − ε₃ε₄ at most 1.0001u²μ. So

  |n̂ − N| ≤ e = 2.001u|n̂| + 24u²(|p| + |q|) + η

per component, since μ ≤ (|p| + |q|)(1 + 1.01u). The error is relative to n̂ itself, which keeps the normals of
short edges accurate: for an edge of 10⁻¹² rad the bounds on the sine of a height are still about 10⁻¹⁵ apart. It
keeps the normals of nearly antipodal edges accurate as well, whose plane the rounded components tilt by up to u
divided by the angle to the antipode.

The normal is `EllipsoidConstructions.normal`, shared with the measures (`geographic-area-distance.md` §2.3, §3.2).
For a vector whose products lie below 2⁻⁹⁶⁸ (`hasErrors()` false) the computed error terms are off by at most
2⁻¹⁰⁷⁵, which η covers; the filter still leaves those vectors to the exact stage. Where the bounds exceed 2⁻⁴⁰ of
the largest component, `accurateNormal` replaces the normal by the exact one, correctly rounded
(`exactNormal`).

**The dot product with a position x.** With S = Σ|x̂ᵢ||n̂ᵢ| and T = Σ|x̂ᵢ|eᵢ, the computed ĝ = fl(x̂·n̂) satisfies

  |ĝ − X·N| ≤ |(X − x̂)·N| + |x̂·(N − n̂)| + γ₃S ≤ 4.001uS + 1.001T + η.

**The bounds.** |N| lies within Σeᵢ of |n̂|, and |X| within a relative 1.001u of |x̂|. The sine of the height is
|X·N| / (|X||N|), so

  (|ĝ| − E) / (|X|max |N|max) ≤ sin h ≤ (|ĝ| + E) / (|X|min |N|min).

Every other quantity is a sum, product, quotient or square root of non-negative numbers, each step with at most
ten roundings of a relative u. Multiplying by 1 ± 2⁻⁴⁵ after each step covers them 25 times over, and makes every
bound one-sided. The filter compares the bounds with nextDown(√sin²r) and nextUp(√sin²r), which enclose sin r.

**Underflow.** η covers the absolute errors of products below the normal range, of fma errors that are not exact
below 2⁻⁹⁶⁸, and of components rounded to subnormals. A vector whose products lie below 2⁻⁹⁶⁸ has no exact
errors (`hasErrors()` is false), and a normal whose components all lie below 2⁻⁴⁵⁰ could lose its sum of squares
to underflow: for these there is no filter. Positions have a component of at least 1/4.

**The width.** The bounds are about 10⁻¹⁵ apart in absolute terms, plus 3·10⁻¹³ of the sine for the relative
slack. A comparison is undecided only when sin r is that close to sin h.

**Chords.** For unit vectors b, c at an angle θ < π, a point of the chord between them is
x(t) = (sin((1 − t)θ) b + sin(tθ) c) / sin θ, so for a unit normal ν

  |ν·x(t)| ≤ max(|ν·b|, |ν·c|) (sin((1 − t)θ) + sin(tθ)) / sin θ ≤ max(|ν·b|, |ν·c|) / cos(θ/2),

since sin((1 − t)θ) + sin(tθ) = 2 sin(θ/2) cos((1 − 2t)θ/2) and sin θ = 2 sin(θ/2) cos(θ/2). So `chordExceeds`
returns false when the upper bounds at both ends lie below sin r times a lower bound on cos(θ/2). That bound comes
from cos θ computed on the rounded components, which is within 14u of the exact cosine (5u in the dot product,
7u in the lengths, u in the division); 10⁻¹⁴ is subtracted. It
returns true when the lower bound at an end exceeds sin r. Chord ends are sites within ρ of the arc and the
threshold is κρ = 1.1ρ, so this decides every chord shorter than about 49°.

**Distances.** `compareDistance(x, y, sin²r)` uses the same normal for the edge x–y: sin θ = |X × Y| / (|X||Y|)
lies between (|n̂| ∓ Σeᵢ) / (|x̂||ŷ|), up to the slack. Before that, the sign of X·Y is decided by
|fl(x̂·ŷ) − X·Y| ≤ 5.1u Σ|x̂ᵢŷᵢ| + η: beyond a quarter turn the angle exceeds every r.

**Effect.** Union and intersection of two wavy rings whose vertices are not nodes:

| Vertices per ring | Double grid | 10⁻⁷, before | 10⁻⁷, after | 10⁻³, before | 10⁻³, after |
|---|---|---|---|---|---|
| 10 000 | 12 ms | 55 ms | 15 ms | 58 ms | 20 ms |
| 100 000 | 168 ms | 636 ms | 204 ms | 1 504 ms | 280 ms |

On 10⁻³ part of the gain came from the owners of vertices, which were compared with `compareDistances` on the
exact vector, without a filter; the vertex itself now goes to the filtered predicate.

### 3.5 The filters of the envelope and the feet

The snap rounding evaluates `envelopeOrientation` for every triple of its stack scan, and `compareFootDistances`
twice for every site of the envelope, on every edge with sites near it (`geographic-snap-rounding.md` §6). On the
offset curves of a noisy line, whose vertices are dense, these were a fifth of a buffer: 1.0 µs and 0.6 µs a call,
almost all in the interval filters, which allocate an interval for every operation. `SnapFilter` decides them in
floating point with a proven bound; where it does not, the interval and exact stages follow unchanged. With it the
calls take 150 ns and 115 ns on average, those left to the other stages included. Write u and η as in §3.4.

**The ingredients**, from §3.4, for vectors with exact errors (`hasErrors()`):
- the normal n = a × d is `normal(a, d)`, each component within eᵢ of the exact one; the cross product w = y × z of
  two positions the same way, within fᵢ;
- a position and a normal: |fl(x̂·n̂) − X·N| ≤ 4.001uΣ|x̂ᵢn̂ᵢ| + 1.001Σ|x̂ᵢ|eᵢ + η;
- two positions: |fl(x̂·ŷ) − X·Y| ≤ 5.1uΣ|x̂ᵢŷᵢ| + η (the distances of §3.4);
- two normals: W·N − ŵ·n̂ = ŵ·(N − n̂) + (W − ŵ)·N, and the computed sum adds γ₃Σ|ŵᵢn̂ᵢ| with γ₃ < 3.001u, so
  |fl(ŵ·n̂) − W·N| ≤ Σ|ŵᵢ|eᵢ + Σfᵢ(|n̂ᵢ| + eᵢ) + 3.001uΣ|ŵᵢn̂ᵢ| + η; for |N|² the same with w = n;
- a length: |X| lies within 1.001u of |x̂|, the computed sum of squares within γ₃ of |x̂|², its square root within
  1.501u, and the rounding of the root adds u. So |X| = ℓ(1 + δ) with |δ| ≤ 4u for ℓ = fl(√fl(x̂·x̂)).

**Propagation.** For values A and B within E_A and E_B of computed â and b̂,

  |AB − fl(âb̂)| ≤ |â|E_B + |b̂|E_A + E_AE_B + u|fl(âb̂)| + η,  |(A ± B) − fl(â ± b̂)| ≤ E_A + E_B + u|fl(â ± b̂)|,

and for a length, |AL − fl(âℓ)| ≤ (1 + 4u)ℓE_A + 4uℓ|â| + u|fl(âℓ)|.

**The envelope**: V = |X|[Y Z N] + |Y|[Z X N] + |Z|[X Y N], with [Y Z N] = (Y × Z)·N, the dot product of two
normals. Each term is a length times such a product; the sum of the three adds 2.001uΣ|t̂ₖ| for its two roundings.

**The feet**: Q = (F·S)|T| − (F·T)|S|, with F·S = |S|²|N|² − (S·N)² and F·T = (S·T)|N|² − (S·N)(T·N). Every value is
one of the ingredients, and every step one of the propagations.

**The rounding of the bound.** The bound is a sum of products of non-negative computed numbers, with at most 40
roundings in a row, each low by at most a relative u. The factor 1 + 2⁻⁴⁵ = 1 + 256u covers them six times over.
The constants are those of the derivation, not the step factor 1 ± 2⁻⁴⁵ of §3.4: both values cancel, and a bound
256u times their terms would leave more to the interval stage than its own width.

**Underflow.** η covers the absolute errors of products below the normal range at each step, as in §3.4. Like the
height filter, the filters leave vectors without exact errors, and edges whose normal has all components below
2⁻⁴⁵⁰, to the other stages.

**The width.** The bounds are a few u times the sums of the magnitudes of the terms, about the width of the interval
filters. In a buffer of a 1,000-vertex noisy line the filters decide 98.4 % of the envelope orientations and 98.0 %
of the foot comparisons; the interval stage after them decides 0.06 % and 0.3 % more. The others need the exact
stage, as before: in the foot comparison the value is at most about θ²/2 times its terms for positions θ apart,
and the bound about 35u times them, so positions less than about 10⁻⁷ rad (60 cm) apart are left to it.

**Tests.** `envelopeFilterAgreesWithTheReference` and `footFilterAgreesWithTheReference` compare the decisions with
references in 300 digits: positions near an edge, up to a third of the edge apart, off a tie by a relative 10⁻¹⁷ to
10⁻³, so that the filters decide some and not others. Mutations caught: either bound a tenth of its value; the
error of the normals left out; the wrong cyclic order; the sign of the feet reversed; t·n in the place of s·n. Not
caught, as the computed values lie well inside the bounds: the errors of the lengths, of s·t or of |s|² left out.

## 4. The crossing construction

`EllipsoidConstructions.crossing(a, b, c, d)` requires a crossing (§2.2). It computes X = s (a × b) × (c × d),
with the sign s = σ(cda), exactly as three `Summation`s (`crossingVector`). Each component is a polynomial of
degree 4. It then divides the components by the absolute value of the largest one, and rounds each quotient
correctly (`round`, on `Summation.roundQuotient`).
- The largest component is ±1, so the result satisfies the range of §1.
- The result is a function of the crossing point: any two edges through it, in any order, give the same doubles.
  The snap rounding of arcs relies on this (`geographic-snap-rounding.md` §14.1).
- Every component has a relative error of at most u, or an absolute error of at most 2⁻¹⁰⁷⁵ if it is subnormal.
- So the direction is within **e_X = 1.1103·10⁻¹⁶ rad**, about 0.71 nm on WGS 84. The derivation is in §8 of the
  snap note.

Snapping the result moves it by at most `SNAP_RADIUS` = 7.4·10⁻¹⁶ more. A site made from a crossing is therefore
within r = e_X + 7.4·10⁻¹⁶ = 8.51·10⁻¹⁶ rad of the exact crossing, at most 5.45 nm on WGS 84.

**Exact vectors as positions.** The snap rounding of arcs (`geographic-snap-rounding.md` §14) works with points
that are not rounded: a crossing point as `crossingVector`, and the point a quarter turn from an exact point p of
the great ellipse of a–b as `quarterVector`, (a × b) × p. Two predicates take such a vector:
- `compareDistances(x, a, b)` compares the angles from x to the positions a and b: the sign of
  (x·b)²|a|² − (x·a)²|b|² when both products are positive. It is evaluated exactly, without a filter; its caller
  filters in doubles.
- `dotSign(u, v)` is the sign of u·v.

**The anchor point** of the snap rounding, `EllipsoidConstructions.bisector(a, d, b, c)`, is the point β of the
edge a–d equidistant from b and c: ±v/|v| with

  v = n × (b|c| − c|b|) = |c| p − |b| q,  n = a × d, p = n × b, q = n × c,

and the sign that puts it on the edge. For nearby b and c, b|c| − c|b| cancels to the size of their distance, and
for some pairs to far less, so **no fixed precision suffices**:
- Take the equator from (−45, 0) to (45, 0), b = (0, 10⁻⁶⁰) and c = (10⁻¹²², 0), with vectors (1, 0, z) and
  (1, y, 0). The equidistant longitude β satisfies tan β = (√(1 + y²)/√(1 + z²) − 1)/y ≈ −z²/2y, so
  β ≈ −0.7175 rad. At 80 digits both lengths round to 1, and a construction at that precision returns longitude 0.
- Such pairs have b − c almost perpendicular to the edge: the circle of points equidistant from them meets the
  edge at a shallow angle, far from both. In a random family of them, with offsets from 0.1° down to 10⁻¹⁵¹°,
  80 digits were wrong in 789 of 2,565 cases, by up to 0.6 rad.

**The construction is certified** (R11 of the plan). Everything except the square roots |b| and |c| is exact, in
`BigDecimal`:
- **Degenerate cases, exactly.** v = 0 iff |c| p_i = |b| q_i for each i, and v lies on the edge iff
  v·(n × a) ≥ 0 and v·(d × n) ≥ 0 (−v iff both are ≤ 0). Each is the sign of x√C − y√B with B = |b|²,
  C = |c|² and exact x, y: decided by the signs of x and y, or else by x²C − y²B. So the sign of the result is
  exact, and the construction throws only if b and c are equidistant from all points of the great ellipse, or β is
  not on the edge.
- **The precision is raised until the error is certified.** With square roots ℓ_b, ℓ_c to k digits, each within
  one ulp, so with relative error below e = 2·10^(1−k), the computed ṽ = ℓ_c p − ℓ_b q differs from v by at most
  e|c||p| + e|b||q| ≤ 2e|n||b||c|. The construction accepts ṽ when 4e²|n|²BC ≤ 10⁻⁴² |ṽ|², an exact comparison;
  then ∠(ṽ, v) ≤ asin(10⁻²¹). Otherwise it doubles k, from 80. As v ≠ 0 the test passes for k large enough, so the
  loop ends. Sites about ρ apart need about 40 digits; the pair above needs 160, and pairs near 10⁻³⁰⁰ rad about
  640.
- **Rounding.** Each component of ṽ/|ṽ| is correctly rounded to a double. A quotient to 40 digits, within
  1.1·10⁻³⁹ of the exact one, decides unless it lies that close to a midpoint between doubles; then the sign of
  ṽ_i − m|ṽ| decides for each midpoint m, exactly, as above. This moves the unit vector by at most u + √3·2⁻¹⁰⁷⁵.
  In all,

  ∠(result, β) ≤ u + 10⁻²¹ + √3·2⁻¹⁰⁷⁵ < `BISECTOR_ERROR` = 1.12·10⁻¹⁶,

  and the result, a unit vector, has its largest component in [1/√3, 1], the range of the window theorem
  (`geographic-snap-bound.md` §3).

So Lemma 6 of the snap rounding, and with it termination, holds for every input (`geographic-snap-rounding.md`
§7).

**A function of the great ellipse.** Another edge a′–d′ of the same great ellipse, in either direction, has the
normal n′ = λn with λ ≠ 0. Then p′ = λp, q′ = λq, ṽ′ = λṽ, and both sides of the certification test scale by λ²,
so every decision and the precision are the same, and ṽ′/|ṽ′| = ±ṽ/|ṽ| exactly, with the sign that the side
decision removes. Correct rounding then gives the same doubles. This is the step that the claim of
`geographic-snap-rounding.md` §14.3, that geometry outside the result has no influence on it, needed.

Cost: about 27 µs per anchor, against 23 µs at a fixed 80 digits; anchors are rare. `EllipsoidConstructionsTest`
checks the pair above, near mirror images (b|c| − c|b| of 10⁻⁶⁰⁰), the shallow family and pairs at all scales
against a reference that normalises b and c first, at 3,000 digits, and that sub-edges of the equator and of
meridians, and reversed edges, give the same doubles.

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
  - **Exact configurations:** on the equator, on the meridians 0, 90 and 180 and the plane x = y, poles, the
    antimeridian, antipodal positions, edges of 10⁻³⁰⁰°.
  - **Meridians (G12):** 20 000 random longitudes, with three positions on the meridian, one on the opposite
    meridian, and one 10⁻⁹ degrees to the east; overlapping, touching, crossing and disjoint edges on and across
    the meridian.
  - **The exact stage against BigDecimal:** 20 000 random triples, half of them with the third position rounded
    from a combination of the first two, so that more than 1 000 cases are beyond the filter. The reference
    multiplies the factors.
  - **Degenerate triples against BigDecimal (G12):** 100 000 triples on meridians and the equator or one double
    off them, of adjacent doubles, with products that underflow (longitudes and latitudes from 5·10⁻³²⁴ to
    10⁻¹⁷), and of a position with the vector of its rounded components. More than 10 000 are exactly 0.
  - **The crossing rule against an independent formulation:** the edges cross iff ±X is a positive combination of
    the endpoints of both edges. Tested on 20 000 configurations, including shared endpoints, near-coplanar
    positions and overlapping edges on the equator.
  - **Directions** against tangent angles computed from exact tangents, and the order along an edge against
    BigDecimal.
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
- **`HeightFilterTest`:** the bounds of `HeightFilter` against exact rational arithmetic (the products of the
  factors in BigDecimal, without rounding), for edges from 10⁻¹² rad to nearly a half turn and positions from on
  the plane to a radian above it: the bounds always enclose sin h, and are always within the width above. The
  decisions of `compareHeight` and `compareDistance` agree with the exact signs for thresholds within 10⁻² to
  10⁻¹⁴ of the height or angle, and are undecided only within the width. Positions on the plane of meridians and
  of the equator have a lower bound of 0. Chords of up to 88° at the heights of grids of 10⁻⁶ to 10⁻¹² rad agree
  with the 300-digit reference of `SnapPredicatesTest`. A run with 400 000 cases per test passed.
- **`EllipsoidConstructionsTest`:**
  - 5 000 random crossings, from edges of 10⁻¹² to 30 degrees, are bit-identical to the BigDecimal reference
    scaled and correctly rounded by an independent routine.
  - The largest error is above half of e_X, so the bound is nearly tight.
  - Every snapped crossing is within e_X + `SNAP_RADIUS` of the exact one.
- **`SnapBoundTest`:** the former scratch program, now in the suite with 1 500 samples per set, or more with
  `-Dsnapbound.samples`. It recomputes the constants, checks T1–T3 against BigDecimal, and runs
  `LonLatGrid.snap` itself at grid cell centres.
- **`NVectorTest`** and **`SummationTest`** cover the conversions, the carried lon/lat, the range check, the factors
  (the exact components, their errors and enclosures against BigDecimal), and the new `Summation` operations
  against BigDecimal.
- **`GeographicValidationTest`:** a point on a meridian lies on it, in both argument orders; tiles that share a
  meridian edge with different vertices on it touch, and their intersection is that edge.
