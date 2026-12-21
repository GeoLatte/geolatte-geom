# Geographic area and distance

*Design note for phase G7 of [`geographic-operations.md`](geographic-operations.md), 3 December 2026. Status:
implemented. Corrected 21 December 2026: the accuracy statements exclude edges close to a half-turn (§2.5, §3.4,
open item R7), and several proof steps are restated.*

This note covers two measures of geographic geometries whose edges are great elliptic arcs (decision D1):
- the **area** of polygons, which resolves research item R1;
- the **minimum distance** between two geometries.

Both are available for the two earth models: `SPHEROID` (the ellipsoid of the CRS, the default) and `SPHERE` (the
PostGIS sphere of radius R₁ = (2a + b)/3).

| Class | Package `org.geolatte.geom.cga.geographic` | Content |
|---|---|---|
| `GeographicArea` | public | the area formula, its series and quadrature, and the branch decision |
| `GeographicDistance` | public | the candidate search, the closed form on the sphere, and the certified search on the ellipsoid |
| `BoxTree` | internal | traversal accessors, used for the pairwise search |

`GeographicGeometryOperations` has `area(G)` and `area(G, EarthModel)`, and `distance(Geometry, Geometry)` and
`distance(Geometry, Geometry, EarthModel)`. The point–point overloads remain.

## 1. Semantics

**Area**
- The area of a polygon is the area of the region to the left of all its rings (D3). A polygon may therefore be
  larger than a hemisphere: a ring and its reverse have areas that sum to the area of the ellipsoid.
- Polygons of a multipolygon or a collection are summed. Points and lines have area 0, and so does an empty geometry.

**Distance**
- The distance is the smallest distance between a point of one geometry and a point of the other.
- It is 0 if the geometries intersect. This is decided exactly with `GeographicRelate.intersects`, so a point inside
  a polygon, or a polygon inside another, is at distance 0.
- It is NaN if either geometry is empty. Different CRSs throw.
- Otherwise the minimum is attained between the primitives of the boundaries: the edges of lines and rings, and the
  points.
- On `SPHEROID` the distance is the geodesic distance on the ellipsoid. On `SPHERE` it is R₁ times the angle between
  the surface normals.

## 2. Area

### 2.1 The formula

A great elliptic arc is the image of a great circle arc of the surface normals U = (cos φ cos λ, cos φ sin λ, sin φ)
(snap-bound note §1.1). We therefore compute on the unit sphere of normals, with s = sin φ = U_z.

**The area element.** With β the authalic latitude:
- sin β = q(s)/q_p, where q(s) = (1 − e²)(s/(1 − e²s²) + atanh(e s)/e);
- the ellipsoid's area element is R_q² dλ ∧ d(sin β), with R_q² = a² q_p / 2;
- the area element of the sphere of normals is dλ ∧ ds. Both are positive for the outward orientation.

**The difference term.** Let h(s) = sin β − s.
- h is odd, and has simple zeros at s = ±1 (for e > 0, h′(1) = 2/((1 − e²) q_p) − 1 ≠ 0). In the angular
  distance from the pole that is a zero of second order.
- So h dλ = G(s)(x dy − y dx), with G(s) = h(s)/(1 − s²) smooth. This is a smooth 1-form on the whole sphere.

**Theorem.** By Stokes' theorem, for a region D bounded by great circle arcs of normals:

  Area(D) = R_q² · ( Ω(D) − Σ_edges n_z ∫₀^θₑ G(s(θ)) dθ )

where:
- Ω(D) is the spherical area of D on the sphere of normals;
- n is the unit normal of the plane of the edge, and θₑ is the angle of the edge;
- s(θ) = (cos θ · a + sin θ · p)_z is a sinusoid along the edge.

The sign is minus because dλ ∧ dh = −d(h dλ): the area is R_q² ∫ dλ ∧ d(s + h), and Stokes' theorem turns the
second term into −∮ h dλ.

There are no special cases for the poles. Meridians (n_z = 0) and the equator (s ≡ 0) contribute nothing. Lunes
between meridians, octants and hemispheres bounded by the equator therefore have their exact areas, which the tests
check.

For `SPHERE` the correction is left out, and the area is R₁² Ω.

### 2.2 The series and the quadrature

**The series.** G(s) = Σ_k g_k s^{2k+1}, with:
- g_k = −Σ_{j>k} c_j;
- c_j = (1 − e²)(2j + 2)/(2j + 1) · e^{2j}/q_p.

The g_k are tail sums of positive terms, so they have no cancellation. Evaluating (q/q_p − s)/(1 − s²) directly
would cancel badly near the poles. The series is truncated where the tail is below 10⁻²².

**The quadrature.** The edge integral of the odd polynomial in the sinusoid s(θ) is an entire function of θ. We
integrate it with Gauss–Legendre quadrature.
- The number of nodes comes from the bound for analytic integrands in a Bernstein ellipse (Trefethen, *Approximation
  Theory and Approximation Practice*, Thm 19.3). That theorem is stated for the (n + 1)-point rule, so the exponent
  is 2(k − 1) for k nodes. At least 2 nodes are used.
- The integrand is bounded on the ellipse through r = max(1.5, 0.5/e), a bound on |s|: the imaginary part of θ
  in the ellipse of parameter ρ is at most θₑ(ρ − 1/ρ)/4, and a sinusoid of unit amplitude is at most cosh of
  that. So ρ solves θₑ(ρ − 1/ρ)/4 = acosh r, and M = Σ|g_k| r^{2k+1}. The bound is multiplied by θₑ/2 for the
  interval. The target error is 2⁻⁶⁰ · θₑ.
- The theorem bounds the truncation of the quadrature. The rounding of the nodes, weights and evaluations is part
  of the measured accuracy (§2.5), not of a proven bound.
- The resulting table is about 2 to 4 nodes for short edges and up to about 20 for edges near π.

### 2.3 Ω accurately, without pole cases

**Each edge** ab contributes the signed area of the triangle from the pole on its side: N if a_z + b_z > 0, else
S. The denominator below is then at least 2 − |d|²/2 = 1 + a · b. The choice keeps the apex away from the
antipodes of a and b. The two choices satisfy T_N ≡ T_S + 2Δλ (mod 4π), away from the poles, so mixing them is
consistent modulo 4π.

**The triangle** is the formula of Van Oosterom and Strackee for unit vectors, computed from the difference vector
d = b − a:
- det = ±(a_x d_y − a_y d_x), with the minus sign for the apex S;
- den = 2 + |a_z + b_z| − |d|²/2 (from 1 + a · b ± (a_z + b_z), with a · b = 1 − |d|²/2);
- T = 2 atan2(det, den).

Its error is about u · θₑ, not u, **for edges that are not close to a half-turn.** The lower bound 1 + a · b
tends to 0 as θₑ tends to π, and on the equator the denominator is exactly 1 + cos Δλ. The subtraction
2 − |d|²/2 then loses the small result. For unit vectors, |a + b|²/2 is the same quantity without the
subtraction; it is not used yet (R7 of the plan).

**Runs of S-apex edges** add 2(λ_end − λ_start). This is evaluated as 2 atan2(s × (e − s), s · e) on the projections
onto the equatorial plane, so it is accurate relative to the distance between the two vertices. An earlier version
added the absolute longitudes of each transition. It lost 4·10⁻⁸ m per metre of perimeter on polygons straddling the
equator.

**Summation.** The sums are in double-double and reduced modulo 4π. Each term carries a rigorous error bound, and
the sum of these bounds is E.

### 2.4 The branch near 0 and 4π

A tiny polygon and the complement of a tiny polygon have reduced values near 0 and near 4π. Doubles cannot tell
these apart.

If the reduced value lies within E of 0 or 4π, the branch is decided exactly:
1. Take a reference position R more than 10⁻¹⁰ rad from every edge (`Walks.reference`), and the apex O = −R.
2. Then Ω = Σ T_O + 4π · depth(R), with depth(R) = Σ_rings leftOf(ring, R) − (k − 1) from the exact
   `GeographicRelateComputer.leftOf`.
3. The sum Σ T_O only has to be accurate to better than 2π. It is computed in doubles; that this accuracy is
   reached is not certified for edges close to a half-turn, where the distance from R to the edge does not control
   the conditioning of the triangle.

### 2.5 Accuracy

The result is relative to the exact ellipsoidal area of the polygon with the given vertices (as doubles) and great
elliptic edges.

**The a priori bound** from the analysis is about 1.2·10⁻⁸ m × perimeter + 10⁻¹⁵ × area. Most of the first term is
the rounding of the normals of the vertices to doubles, which moves each edge by about a nanometre.

**The bound does not hold for edges close to a half-turn** (§2.3). The triangle (0 0, 179.999999 0, 0 90) is the
fraction Δλ/2π of the northern hemisphere, so its area is R_q² Δλ = 127 516 404 722 597.65 m². The computed area
is 708 424 m² less, a relative 5.6·10⁻⁹, against a bound of 0.61 m². The equatorial edge is 0.11 m short of a
half-turn. This is open (R7); `GeographicValidationTest` has the case.

**Measured**, against the formula evaluated with 60 significant digits (`BigDecimal`):

| Set | Result |
|---|---|
| 3,000 random polygons and their reverses, 1 µm to 10⁶ m | error ≤ 1.07·10⁻⁹ m × perimeter + 2.3·10⁻¹⁶ × area |
| lune, octant, hemisphere, pole–equator triangle | exact to the last bits |
| a 1 cm triangle | 1.8·10⁻¹² m² |
| 0.1° square at Brussels | 1.9·10⁻⁶ m² on 7.8·10⁷ m² |

**Performance.** A polygon of 100,000 vertices takes 7.4 ms (2.6 ms on the sphere). GeographicLib's `PolygonArea`
takes 27 ms for the geodesic polygon with the same vertices.

**R1 resolved.** Of the options listed in R1, this is the exact formulation on the auxiliary sphere. The other two
are not needed: the correction per edge relative to the geodesic polygon, and densification.

## 3. Distance

### 3.1 The search

**Primitives.** The boundary primitives of each geometry (edges and points, from `GeographicElements`) go into a
`BoxTree` of 3D boxes of normals.

**The search.** One best-first priority queue holds two kinds of entries, ordered by a lower bound of the distance:
- pairs of tree nodes;
- below the leaves, cells of parameter rectangles.

**The node lower bound** is scale · 2 asin(boxDist/2). Along any curve on the ellipsoid, the angle between the
normals is at most κ = a/b² per metre. So scale = b²/a on the ellipsoid, and R₁ on the sphere.

**Termination.** The search stops when the smallest lower bound in the queue is at least best − τ. The result is a
computed distance between a point of each geometry, and the exact minimum is at least best − τ.

### 3.2 `SPHERE`: closed form

On the sphere of normals the edges are great circle arcs. If two arcs do not cross, their closest pair includes an
endpoint. The distance between two primitives is therefore the minimum of point–point and point–arc angles:
- point–point: atan2(|p × (q − p)|, p · q);
- point–arc: a determinant of difference vectors.

Why an endpoint: at an interior minimum of two arcs that do not cross, both tangents are perpendicular to the
plane of the two radii. Moving both points along that common direction by an angle t changes p · q to
(p · q) cos²t + sin²t > p · q, so the angle decreases.

The result is that minimum times R₁. Its accuracy is limited in two cases (R8 of the plan):
- **point–arc**, when the angle is near π/2: the cosine is recovered from a sine that rounds to 1. From
  (0, 89.9999999) to the equator the result is 11.1 mm too large;
- **arcs close to a half-turn**, as in §3.4.

### 3.3 `SPHEROID`: a certified branch-and-bound

**The objective.** For a pair of edges, parametrize each by the angle θ along its arc of normals:
- F(θ_a, θ_b) is the geodesic distance between the two points (GeographicLib `Inverse`, distance only);
- a point is a degenerate edge with θ = 0;
- a cell is a rectangle [θ_a0, θ_a1] × [θ_b0, θ_b1].

Each cell gets the larger of the lower bounds below, depending on the chord c between its corners.

**The constants**
- ρ = a²/b bounds the speed |dX/dθ|.
- κ = a/b² bounds the normal curvature, hence the space curvature of geodesics. It also bounds the curvature of
  a great ellipse, by a separate argument: its semi-axes are a and some B with b ≤ B ≤ a, so its curvature is at
  most a/B² ≤ a/b².
- C₁ = a e²/(2√(1 − e²)) · (1 + 2d + 3d²/4) + a²(a² − b²)/b³, with d = (a² − b²)/b², bounds the tangential
  acceleration of the parametrization. It is about 65 km for WGS 84.

#### Far cells: semi-concavity

**Lemma.** Let a and b be the components of the endpoint velocities perpendicular to a minimizing geodesic of
length s. Then the second variation of the distance satisfies F″ ≤ (b − a)²/s + C₁|δ|².
- The proof: the length of a variation of the geodesic bounds F from above. On a surface of nonnegative Gaussian
  curvature, the index form is at most the flat one.
- This holds for every minimizing geodesic, including across the cut locus, where F is a minimum of branches.
  There F″ need not exist; the bound is used as an upper bound on second differences (each branch is a smooth
  upper support of F).

**Consequence.** F − ½λ|x − x_c|² is concave on a cell, with λ = 2ρ²/s_lo + C₁, where s_lo is a lower bound of F
on the cell. A concave function attains its minimum over a rectangle at a corner, so:
- semi-concave bound: F ≥ min_corners F − ½λ(h_a² + h_b²);
- Lipschitz bound: F ≥ min_corners F − ρ(h_a + h_b), which also provides s_lo.

Here h_a and h_b are the half-widths of the cell.

**The weakness.** For nearly parallel arcs close together, s_lo is small, so λ ≈ 2ρ²/s_lo is large while the valley
of F along the arcs is shallow. The cells stay small along the whole valley. Two 300 km arcs 20 m apart took 5 s,
and a 10,000-vertex line against a copy offset by 10 m did not finish in two minutes. The near-cell bound fixes
this.

#### Near cells (chord below 40 km): the chord bound

**Write F = c + g**, where c is the chord in space between the two points and g ≥ 0 is the excess of the geodesic
over the chord.

**The chord part**
- The two pieces lie within their sagittas κL²/8 of the segments that join their ends: a curve of curvature ≤ κ
  and length L.
- The squared distance between points of the two segments is convex in their parameters. So the solution of the
  segment–segment problem, plus a first-order certificate on the unit square, gives a rigorous lower bound of the
  chord distance between the segments.
- Subtracting the sagittas and a rounding margin gives c_lo for the whole cell.

**The excess g is bounded above.** Schur's comparison theorem compares arcs of equal length: a curve of curvature
≤ κ and length F ≤ π/κ has a chord c ≥ (2/κ) sin(κF/2). So F ≤ U(c) = (2/κ) asin(κc/2), and 0 ≤ g ≤ U(c) − c.
For c = 40 km this is 66 mm.
- **The length condition** F ≤ π/κ is needed (most of a circle has a short chord). It holds here: on the sphere
  obtained by stretching the ellipsoid (`geographic-measures.md` §3.2), the chord is at most c/b, so
  F ≤ 2a asin(c/2b). For c ≤ 2/κ that is at most 2a asin(b/a) = 18 993 km < π/κ = 19 903 km on WGS 84.
- Near cells are selected by their smallest corner chord (≤ 40 km). The largest chord of such a cell can exceed
  40 km; the bounds below use c_max, not 40 km.

**The excess g varies slowly.** Move one end P by a unit tangent vector w.
- dF = −⟨T_P, w⟩, where T_P is the initial unit tangent of the geodesic.
- dc = −⟨u, w⟩, where u = (Q − P)/c.
- So |dg| ≤ |u_tan − T_P|.

Integrating the geodesic, whose acceleration is normal to the surface with magnitude ≤ κ, from P:
- Q − P = F T_P + ∫₀^F (F − σ) γ″(σ) dσ;
- the tangential part at P of γ″(σ) is at most κ · κσ, because the normal turns at most κ per metre.

So the tangential remainder is at most κ²F³/6, and

  |∇g| ≤ (F/c − 1) + κ²F³/(6c) per metre of motion of either end.

Both terms increase with c, so they are bounded on the cell with c_max (the largest corner chord plus the sagittas)
and F ≤ U(c_max).

**The near-cell bound**
1. One geodesic evaluation at the centre of the cell gives g_ref = F − c there. This value is inherited by the
   subcells.
2. The slope bound and the cell's extent (ρ times the parameter distance) give an interval [g_lo, g_hi] for g over
   the cell.
3. The lower bound is c_lo + g_lo.
4. The corners give upper bounds c + g_hi without any geodesic evaluation. When such a bound becomes the best value,
   the geodesic distance is evaluated at that point when the search ends. It can only be smaller.

A reference is computed only when the interval for g is wider than τ/4 and the cell might matter. Most cells along a
valley therefore cost no geodesic evaluation at all.

**The leaves** are first queued with the chord bound alone (F ≥ c), and evaluated when they come first.

### 3.4 Tolerance and accuracy

τ = max(1 µm, 10⁻⁹ × best). The result is a geodesic distance between a point of each geometry, and exceeds the
exact minimum by at most τ plus the 15 nm of GeographicLib. The geocentric positions carry a margin of 10⁻⁸ m for
rounding.

**This does not hold for arcs close to a half-turn.** The search parametrizes each arc in a basis (a, q) of its
plane, with the normal computed as a × (b − a) in doubles. For nearly antipodal a and b that cross product is
tiny compared with its terms, and normalizing it amplifies the error: the search then runs on a different arc.
- Example, with δ = 2⁻³⁰°: the line (−45 + δ, 40) → (135 − δ, −40) passes through Q = (45, 0), because the sum of
  its endpoint normals is a positive multiple of (1, 1, 0). The point P = (45, 10⁻¹⁰) is 11 µm from Q. The result
  is 20.03 m on `SPHEROID` and 10.73 m on `SPHERE`.
- The plane of such an arc must come from an exact or error-bounded cross product of the original vectors. This
  is open (R7); `GeographicValidationTest` has the case.

### 3.5 Measurements

**Correctness against brute force** (dense sampling, then coordinate descent):

| Set | Result |
|---|---|
| 40 pairs of random arcs | all within the tolerance (6·10⁻⁶ m at 51 km, under τ = 5·10⁻⁵ m) |
| 6,400 random configurations of lines and points, 10 µm to 10⁶ m apart, one third nearly parallel | no result above brute force + τ |

When our result lies below the brute force, the brute force stopped in a local minimum.

**Timings** (`SPHEROID`, with `SPHERE` for comparison):

| Case | Spheroid | Sphere |
|---|---|---|
| point to a 10,000-vertex line, 51 km | 5.9 ms | 4.8 ms |
| 10,000-vertex line to a copy offset by 10 m | 55 ms | 39 ms |
| 10,000-vertex line to a copy offset by 1 km | 76 ms | 69 ms |
| 1,000-vertex line (100 m edges) to a copy offset by 10 m | 48 ms | 2.2 ms |
| two 10,000-vertex lines 100 km apart | 0.98 s | 90 ms |
| squares 11 m apart along a shared parallel edge | 2.8 ms | 0.16 ms |

Much of the time for small cases goes to the exact intersection test. The 100 km case is slow because it uses only
far cells, whose semi-concave bound needs fine cells for nearly parallel lines. A wider near range, or an
anisotropic far bound, would help. Neither is needed for correctness.
