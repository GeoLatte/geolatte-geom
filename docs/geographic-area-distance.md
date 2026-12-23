# Geographic area and distance

*Design note for phase G7 of [`geographic-operations.md`](geographic-operations.md), 3 December 2026. Status:
implemented. Corrected 21 December 2026: several proof steps are restated. Updated 22 December 2026: edges close to
a half-turn (R7) and the `SPHERE` point–arc angle (R8) are resolved (§2.3, §2.5, §3.2, §3.4). Updated 22 December
2026 (second update): far cells are bounded from the gradient of the distance, and nodes and leaves get tighter
bounds, for long, nearly parallel lines (§3.1, §3.3, §3.5). Updated 23 December 2026: near cells get a bound from the
planes of the great ellipses, and a point of the valley as an upper bound, for lines very close together (§3.3,
§3.5). Updated 23 December 2026 (second update): the plane bound follows the curvature of the surface, so that it
holds lines up to 20 km apart, and near cells end at 20 km (§3.1, §3.3, §3.5). Updated 23 December 2026 (third
update): node pairs more than 10 km apart get a bound from a link, a geodesic between a vertex of each, for lines
far apart (§3.1, §3.3, §3.5). Updated 23 December 2026 (fourth update): a first distance from a nearest-neighbour
search before the search, pairs of primitives bounded as they are pushed, and links from 20 km, for primitives
against a node only far apart (§3.1, §3.3, §3.5).*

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
S. The denominator below is then at least 1 + a · b. The choice keeps the apex away from the antipodes of a and b.
The two choices satisfy T_N ≡ T_S + 2Δλ (mod 4π), away from the poles, so mixing them is consistent modulo 4π.

**The triangle** is the formula of Van Oosterom and Strackee, T = 2 atan2(det, den), with det = ±(a × b)_z and
den = 1 + a · b + |a_z + b_z| for unit vectors (the minus sign of det for the apex S). It is evaluated for the
exact vectors A = (r·c, r·s, z) of the positions (`geographic-kernel.md` §1), from their rounded components and the
exact errors of the products. The normal N = A × B is computed as in the height filter
(`EllipsoidConstructions.normal`, `geographic-kernel.md` §3.4): each component is within 2.001u of itself, plus
24u²(|p| + |q|).
- **Edges of at most a quarter turn** (a · b ≥ 0): det = N_z, from one such minor, and den = 1 + a · b ± (a_z + b_z)
  from the rounded components. The denominator of the exact vectors, |A||B| + A · B ± (|B|A_z + |A|B_z), is about 1
  at least, and the rounded one is within 30u of it (|A||B| within 7.7u of 1, |B|A_z and |A|B_z within 3.83u of
  A_z and B_z, 2u for the rounded components and 7u for the evaluation).
- **Longer edges.** Here 1 + a · b and a_z + b_z tend to 0 as θₑ tends to π, and computing them from the vectors
  cancels: on the equator the denominator is exactly 1 + cos Δλ. Worse, the rounding of the components tilts the
  plane of a nearly antipodal edge by up to u divided by the angle to the antipode. With n = N/(|A||B|) the normal of
  the unit vectors, from the full normal of the exact vectors, the terms are computed as

    1 + a · b = |n|²/(1 − a · b),  a + b = −((a − b) × n)/(1 − a · b),

  since (a − b) × (a × b) = −(1 − a · b)(a + b) for unit vectors. Both keep the relative accuracy of n:
  1 − a · b ≥ 1 has a relative error of at most 16u, and a − b of order 1 an absolute one of 13u per component.
  The bounds are about 40u relative for 1 + a · b, and (2.001(e_x + e_y) + 18u(|n_x| + |n_y|))/(1 − a · b) plus a
  relative 30u for a_z + b_z.

Where the bound of the floating point normal exceeds 2⁻⁴⁰ of its largest component (positions within about
2·10⁻¹⁸ rad of each other or of each other's antipode), the exact normal is computed and rounded
(`EllipsoidConstructions.exactNormal`). The error of T follows from those of det and den to first order, plus
4(d/r)², with d the sum of the two bounds and r = |(det, den)|; where d exceeds 10⁻³r, the term is given the bound
4π, which sends the result to the exact decision of §2.4.

**Runs of S-apex edges** add 2(λ_end − λ_start). This is evaluated as 2 atan2(s × e, s · e) on the projections onto
the equatorial plane, with s × e = (A × B)_z from one minor of the exact vectors, as det above. It is accurate
relative to itself, so to the distance between the two vertices, and also where one projection is much shorter than
the other. The earlier form s × (e − s) lost the ratio of their lengths: 27u·R² on a triangle with vertices at
±88.75°. An earlier version still added the absolute longitudes of each transition. It lost 4·10⁻⁸ m per metre of
perimeter on polygons straddling the equator.

**Summation.** The sums are in double-double and reduced modulo 4π. Each term carries a rigorous error bound, and
the sum of these bounds is E.

### 2.4 The branch near 0 and 4π

A tiny polygon and the complement of a tiny polygon have reduced values near 0 and near 4π. Doubles cannot tell
these apart.

If the reduced value lies within E of 0 or 4π, the branch is decided exactly:
1. Take a reference position R more than 10⁻¹⁰ rad from every edge (`Walks.reference`), and the apex O = −R.
2. Then Ω = Σ T_O + 4π · depth(R), with depth(R) = Σ_rings leftOf(ring, R) − (k − 1) from the exact
   `GeographicRelateComputer.leftOf`.
3. The sum Σ T_O only has to be accurate to better than 2π. It is computed in doubles, with the terms of edges of
   more than a quarter turn computed as in §2.3, from the normal of the exact vectors. Close to a half-turn every
   apex gives a small denominator, and the triangle from the rounded components would depend on the rounding by up
   to u divided by the angle to the antipode.

### 2.5 Accuracy

The result is relative to the exact ellipsoidal area of the polygon with the given vertices (as doubles) and great
elliptic edges.

**The a priori bound** from the analysis is about 1.2·10⁻⁸ m × perimeter + 10⁻¹⁵ × area. Most of the first term is
the rounding of the normals of the vertices to doubles, which moves each edge by about a nanometre.

**It holds for edges close to a half-turn** (§2.3). The triangle (0 0, 179.999999 0, 0 90) is the fraction Δλ/2π of
the northern hemisphere, so its area is R_q² Δλ = 127 516 404 722 597.65 m². The computed area is 0.0018 m² more.
Before the terms of §2.3 for long edges it was 708 424 m² less, a relative 5.6·10⁻⁹, against a bound of 0.61 m².
The equatorial edge is 0.11 m short of a half-turn.

**Such edges are sensitive to their endpoints.** Moving an endpoint of an edge at the angle ε from a half-turn by δ
off its plane turns the plane by up to δ/ε about the other endpoint. The area is computed for the positions that the
kernel represents, the vectors (r·c, r·s, z) of the rounded sines and cosines; these differ from the exact longitude
and latitude by up to e_V = 4.9·10⁻¹⁶ rad (`geographic-snap-bound.md` §4.2). Relative to the exact longitudes and
latitudes, the area of a polygon with such an edge is therefore only defined to about 2e_V/ε times R². That is a
property of the input, not of the computation; every operation of the kernel works with the same vectors.

**Measured**, against the formula evaluated with 60 significant digits (`BigDecimal`):

| Set | Result |
|---|---|
| 3,000 random polygons and their reverses, 1 µm to 10⁶ m | error ≤ 1.07·10⁻⁹ m × perimeter + 2.3·10⁻¹⁶ × area |
| lune, octant, hemisphere, pole–equator triangle | exact to the last bits |
| a 1 cm triangle | 1.8·10⁻¹² m² |
| 0.1° square at Brussels | 1.9·10⁻⁶ m² on 7.8·10⁷ m² |
| `SPHERE`: 6,000 random polygons and their reverses, 1 µm to 10⁶ m | error ≤ 7.7·10⁻¹⁰ m × perimeter + 2.3·10⁻¹⁶ × area (before §2.3's terms: 8.5·10⁻¹⁰ m) |
| `SPHERE`: 52,000 triangles and quadrilaterals with one or two edges 10⁻¹³ to 10⁻¹ rad from a half-turn | error ≤ 0.46 × (2·10⁻⁹ m × perimeter + 10⁻¹⁵ × area) |
| triangles of the equator and a meridian, 10⁻¹³° to 0.2° short of a half-turn, both models | error ≤ 0.19 × the same |
| `SPHEROID`: a vertex added in the middle of an edge 10⁻¹³ to 10⁻¹ rad from a half-turn | change ≤ 0.17 × the same |
| thin triangles along such an edge, 0 to 10⁻¹³ rad wide, and their complements | the branch near 0 and 4π correct |

The sets with nearly antipodal edges are `NearlyAntipodalMeasuresTest`, at 1,000 cases per angle; the edges are
measured against the exact vectors of the positions (see above).

**Performance.** A polygon of 100,000 vertices takes 7.8 ms (3.1 ms on the sphere); before the terms of §2.3 it
took 7.3 ms (2.7 ms) on the same machine. GeographicLib's `PolygonArea` takes 27 ms for the geodesic polygon with
the same vertices.

**R1 resolved.** Of the options listed in R1, this is the exact formulation on the auxiliary sphere. The other two
are not needed: the correction per edge relative to the geodesic polygon, and densification.

## 3. Distance

### 3.1 The search

**Primitives.** The boundary primitives of each geometry (edges and points, from `GeographicElements`) go into a
`BoxTree` of 3D boxes of normals.

**The search.** One best-first priority queue holds two kinds of entries, ordered by a lower bound of the distance:
- pairs of tree nodes, one of them above the leaves;
- cells of parameter rectangles of pairs of primitives (spheroid).

A pair of primitives is bounded as it is pushed: on the sphere its distance is computed at once, on the spheroid it
is queued as a cell with the bounds of §3.3, or dropped.

**The first distance.** Before the search, best is set from vertices of each geometry to the nearest piece of the
other: the first vertex of the middle item below each child of the root, against the tree of the other geometry. The
nearest piece by the angle between normals comes from a branch-and-bound over that tree, with the distance between
the vertex and the boxes of normals as the bound, which is sharp for a point. The distance is the closed form on the
sphere, and on the spheroid the geodesic distance from the vertex to the point of the piece found by Gauss–Newton
steps.
- Any distance between points of the two geometries bounds the minimum from above, so the points affect only the
  time.
- Without it, best is infinite until the search reaches a first pair of primitives, and a best-first search does so
  only after it has expanded the upper levels, whose bounds are lower: every pair pushed until then is queued. A
  line along a meridian against its copy 1 km away queued 750,000 node pairs, of which 93,000 were expanded.
- A greedy descent to the nearest boxes does not do: the boxes of nearly parallel lines overlap at the upper levels,
  so their distance is 0, and the descent ended 3 km from the minimum.

**The node lower bound** is the largest of three bounds (on the sphere only the first, with scale = R₁).
- **From the normals:** scale · 2 asin(boxDist/2), with boxDist the distance between the boxes of normals. Along a
  geodesic the normal turns at most 1/M(φ) per metre, with M(φ) = (b²/a)/(1 − e² sin²φ)^{3/2} the meridional
  radius of curvature, the smaller of the two. M grows with |φ|. If both boxes lie in one open hemisphere, scale =
  M at the smallest |z| of the two boxes; otherwise scale = M(0) = b²/a.
  - A shortest geodesic between two points of one open hemisphere stays in it. Otherwise, reflecting its part in
    the other hemisphere in the equatorial plane gives a path as long, with a corner where it meets the equator,
    which could be shortened.
  - Along it, |φ| has no interior minimum. By Clairaut's relation, r sin α is constant, with r the radius of the
    parallel and α the azimuth. Where the geodesic runs east or west, r is at its smallest along it, so |φ| is at
    its largest.
- **From the chords:** each node also has a box of the geocentric positions of its pieces (each piece lies within its
  sagitta of the segment between its ends). The distance c between two such boxes bounds the chord, and the lemma
  below gives F ≥ L(c).
- **From a link**, for node pairs more than 20 km apart: a geodesic between a vertex of each node, its tangents, and
  the positions of the pieces (§3.3, node pairs far apart).

**Lemma (chord and curvature).** Let a shortest geodesic of length F ≤ F_max join two points at least c apart in
space. With κ_min = b/a² the smallest normal curvature and k = κ_min cos(κF_max/2) (κF_max < π):

  F ≥ L(c) = (2/k) asin(min(1, kc/2)).

- *Proof.*
  1. A geodesic accelerates along the inner normal −N, with the normal curvature κ_n ≥ κ_min, and N turns at most
     κ per metre.
  2. Take the normal e at the middle of the geodesic. Then ⟨N, e⟩ ≥ cos(κF/2) along it, so the component of the
     tangent along e decreases at least k per metre. Write it as sin ψ: ψ decreases at least k per metre, and
     within [−π/2, π/2].
  3. The component of Q − P along e is ∫ sin ψ, and the rest has a length of at most ∫ cos ψ. So the chord is at
     most |∫ e^{iψ}|, the chord of a planar curve with curvature at least k and a total turn of at most π.
  4. Measure that chord along its own direction φ: ∫ cos(ψ − φ) ≤ ∫ cos(k|σ − σ₀|) ≤ (2/k) sin(kF/2), with σ₀ where
     ψ = φ. So sin(kF/2) ≥ kc/2. If kF > π, then F > π/k ≥ L(c) anyway.
- Against the chord alone, it gains most of the excess of the geodesic. At 100 km it is within about 1 cm of the
  distance, and at 1,000 km within about 15 m, where the chord is about 1 km short.
- It applies to nodes, leaves, near cells and far cells. It is skipped where it cannot gain 1/1000 of τ (the gain is
  at most κ²c³/24), below about 100 m.
- Nodes use a form without transcendental functions, since there are many of them: with far the largest distance
  between the two geocentric boxes and κ far ≤ 1,

  F ≥ c + k′²c³/24, with k′ = κ_min (1 − (1.0472 κ far)²/8).

  Here U(far) ≤ 1.0472 far (asin x / x ≤ asin ½ / ½ for x ≤ ½), cos y ≥ 1 − y²/2, asin x ≥ x + x³/6, and L(c)
  grows with k.
- Node pairs whose bound from the normals is below 1 km skip the bound from the chords. Farther apart, the bound from
  the normals lies up to 0.7 % low, and the chords prune many leaves of nearly parallel lines: a line along a
  meridian against its copy 20 km away reaches 180,000 leaves instead of 390,000.
- `lowerBoundsOfTheSearchHold` checks the node bounds (both forms of L) against GeographicLib on 100,000 random
  pairs of points.

**Termination.** The search stops when the smallest lower bound in the queue is at least best − τ. The result is a
computed distance between a point of each geometry, and the exact minimum is at least best − τ.

### 3.2 `SPHERE`: closed form

On the sphere of normals the edges are great circle arcs. If two arcs do not cross, their closest pair includes an
endpoint. The distance between two primitives is therefore the minimum of point–point and point–arc angles:
- point–point: atan2(|p × (q − p)|, p · q);
- point–arc, where the foot of the perpendicular lies on the arc: atan2(|(p − a) · n|, |n × p|) for unit vectors,
  with a the start of the arc and n the unit normal of its plane. Otherwise the smaller angle to an endpoint.

Why an endpoint: at an interior minimum of two arcs that do not cross, both tangents are perpendicular to the
plane of the two radii. Moving both points along that common direction by an angle t changes p · q to
(p · q) cos²t + sin²t > p · q, so the angle decreases.

The result is that minimum times R₁, with an error of a few u in absolute terms: a few nanometres.
- **The normal n** comes from the exact vectors of the endpoints (`EllipsoidConstructions.accurateNormal`, §2.3), so
  it keeps its direction for arcs close to a half-turn (§3.4).
- **Both the sine and the cosine** of the point–arc angle are computed, the cosine as the length of the projection
  of p onto the plane. An earlier version recovered the cosine from a sine that rounds to 1 near π/2: from
  (0, 89.9999999) to the equator the result was 11.1 mm too large. It is now within 1.9 nm.
- **Points a few ulps apart** have a point–point angle that is accurate in absolute terms only, like every angle
  here: the components of the normals are rounded to doubles, which moves each position by up to 0.7 nm, and the
  vectors of the rounded sines and cosines differ from the exact positions by up to e_V = 4.9·10⁻¹⁶ rad, 3 nm
  (`geographic-snap-bound.md` §4.2). Relative accuracy below a
  nanometre would need both to be computed in higher precision. It is not needed for the tolerance τ ≥ 1 µm (§3.4).

Measured against the formula with 60 digits for the exact vectors (`NearlyAntipodalMeasuresTest`, 1,000 cases per
angle): ≤ 2.9 nm for points at 0 to 1.5 rad from arcs 10⁻¹³ to 10⁻¹ rad from a half-turn, and ≤ 1.9 nm for points
10⁻¹³ to 10⁻¹ rad from the pole of an arc.

### 3.3 `SPHEROID`: a certified branch-and-bound

**The objective.** For a pair of edges, parametrize each by the angle θ along its arc of normals:
- F(θ_a, θ_b) is the geodesic distance between the two points (GeographicLib `Inverse`; in far cells with the
  azimuths too);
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
- κ_min = b/a² is the smallest normal curvature (at the poles), and K = 1/b² the largest Gaussian curvature (on the
  equator); k = √K = 1/b.

#### Far cells: second order, from the gradient

**One evaluation** at a point x₀ of the cell gives F and the azimuths at both ends. From them:
- the gradient: dF = −⟨T_P, dP⟩ + ⟨T_Q, dQ⟩, with T_P, T_Q the unit tangents of the geodesic at its ends and dP =
  X_a′ dθ_a, dQ = X_b′ dθ_b;
- α = ⟨X_a′, ν_P⟩ and β = ⟨X_b′, ν_Q⟩, the components of the velocities of the ends normal to the geodesic, with ν =
  N × T, which is parallel along the geodesic.

**Lemma (second order).** Let lo ≤ F ≤ hi on the cell, with lo > 0 and hi ≤ πb/2. Along a segment of the cell
with direction δ:

  F″ ≥ (αδ_a − βδ_b)²/(2 hi) − μ|δ|², with μ = ρ²k tan(k hi/2) + C₁ + (E_a² + E_b²) π/(2 lo),

where α, β are taken at x₀ and change by at most E_a, E_b over the cell (below).
- *F is smooth there.* By Klingenberg, the injectivity radius is at least the smaller of π/k = πb and half the
  shortest closed geodesic, a meridian, which is longer. So a geodesic shorter than πb/2 is the unique shortest one,
  and has no conjugate points.
- *The second variation.* F″ is the index form of the Jacobi field j whose ends are the normal components j₀ = αδ_a
  and j₁ = βδ_b, plus the tangential components of the covariant accelerations of the ends, at most C₁|δ|²
  together.
- *Comparison.* With K ≤ k², the index form is at least ∫(j′² − k²j²). Among fields with the same ends, the Jacobi
  field of the sphere of curvature k² minimizes that: (k/sin ks)((j₀ − j₁)² − (1 − cos ks)(j₀² + j₁²)).
- *Collecting terms.* For ks ≤ π/2: 1/s ≤ k/sin ks ≤ π/(2s), and (1 − cos ks)/sin ks = tan(ks/2), with |j| ≤
  ρ|δ|. Along the segment, α and β differ from their values at x₀. With (x + y)² ≥ x²/2 − y², that difference
  costs (E_a² + E_b²)|δ|² times π/(2 lo).

**The changes of α and β.** α changes by the tangential acceleration of the parametrization, at most C₁ per radian,
and by the turn of the geodesic at P. That turn is j′(0) = (j₁ − j₀z(s))/m(s), where:
- z is the Jacobi field with z(0) = 1 and z′(0) = 0, so |z| ≤ 1;
- m(s) ≥ sin(ks)/k ≥ 2s/π is the reduced length.

So E_a = C₁r_a + ρ²π/(2 lo) (r_a + r_b), and similarly E_b, with r_a and r_b the largest changes of the angles from
x₀ within the cell.

**The bound.** Integrating twice from x₀, with Δ = x − x₀:

  F(x) ≥ F(x₀) + ∇F · Δ − ε|Δ|₁ + ½((αΔ_a − βΔ_b)²/(2 hi) − μ|Δ|²).

- In each quadrant of the cell around x₀ this is a quadratic with the eigenvalue −μ < 0. So its minimum lies on an
  edge of the quadrant: a one-dimensional problem.
- It is taken from the centre (four quadrants) and from each corner (one quadrant).
- The term (αΔ_a − βΔ_b)² is the valley of nearly parallel lines. F grows fast when the two points move apart
  sideways, with a curvature of about ρ²/s. It is flat when they move along together. The semi-concave bound below
  must allow for the large curvature across the valley in every direction. This one bounds only the negative part,
  and in the valley.
- lo and hi come from the chord bound, F(centre) ± ρ(h_a + h_b), and U(c) (§3.3, near cells).

**The error of the gradient is an assumption about GeographicLib.**
- GeographicLib states an accuracy of better than 15 nm for WGS 84 (Karney 2013, §9), for distances and for azimuths
  expressed as distances: the azimuth error times the reduced length.
- The search allows 10⁻⁷ m (`AZIMUTH`). The gradient and α, β then have an error of at most ε = ρ · 10⁻⁷ · π/(2s)
  per radian, plus rounding.
- Ellipsoids with a flattening like that of WGS 84 have a similar accuracy.

**The order of the bounds**
1. The chord bound, without a geodesic evaluation.
2. The centre, with one evaluation.
3. The corners, only if the centre does not settle the cell. A subcell shares two of its corners with its parent,
   and the other two with its sibling.

With the corners known, the Lipschitz and semi-concave bounds below apply as well.

#### Far cells: semi-concavity, from the corners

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

**The weakness.** For nearly parallel arcs, λ ≈ 2ρ²/s_lo is large, while the valley of F along the arcs is shallow.
Alone, this bound keeps the cells small along the whole valley.
- Close together: two 300 km arcs 20 m apart took 5 s, and a 10,000-vertex line against a copy offset by 10 m did
  not finish in two minutes. The near-cell bound fixes this.
- Far apart: two 10,000-vertex lines 1,000 km apart took 3.5 s (a wavy line) to 58 s (along a parallel). The bound
  from the gradient fixes this (§3.5).

#### Node pairs far apart: the bound from a link

**The weakness of the cheap node bounds far apart.** The chord bound L(c) takes the smallest normal curvature
anywhere, and a cosine for the turn of the normal. At 1,000 km it lies about 15 m below the distance, while τ is
1 mm there. A line and its copy 1,000 km away then pair each edge with about 140 edges of the other line: 2 million
leaves and 1.5 million cells, each settled by a geodesic at its centre, 5 s. A tighter chord bound cannot close
that: the curvature that matters is that in the direction of the geodesic.

**A link** of a node pair is the shortest geodesic from a vertex P₀ of one node to a vertex Q₀ of the other (the first
vertex of the middle item of each), with its length F₀ and the unit tangents T_P at P₀ and T_Q at Q₀, both in the
direction from P₀ to Q₀. F₀ is offered as the best distance.

**Lemma (link).** Let P and Q lie at geodesic distances of at most r_a from P₀ and r_b from Q₀, with lo = F₀ − r_a −
r_b > 0 and hi = F₀ + r_a + r_b ≤ πb/2. Then

  F(P, Q) ≥ F₀ − ⟨T_P, P − P₀⟩ + ⟨T_Q, Q − Q₀⟩ − ½k tan(k hi/2)(r_a² + r_b²) − κ²(r_a³ + r_b³)/6.

- *Proof.*
  1. Join P₀ to P and Q₀ to Q by shortest geodesics P(t) and Q(t), t ∈ [0, 1], of constant speeds d_a ≤ r_a and
     d_b ≤ r_b. By the triangle inequality, f(t) = F(P(t), Q(t)) lies in [lo, hi], where F is smooth (as in the
     second-order lemma).
  2. f′(0) = −⟨T_P, P′(0)⟩ + ⟨T_Q, Q′(0)⟩: the first variation.
  3. f″ is the index form of the Jacobi field whose ends are the normal components of P′ and Q′, of at most d_a and
     d_b. The ends move along geodesics, so there are no terms from their accelerations. By the comparison of the
     second-order lemma, f″ ≥ −k tan(ks/2)(j₀² + j₁²) ≥ −k tan(k hi/2)(d_a² + d_b²). Integrating twice, f(1) ≥ f(0)
     + f′(0) − ½k tan(k hi/2)(d_a² + d_b²).
  4. In space, P − P₀ = P′(0) + ∫₀¹ (1 − t) P″(t) dt. P″ is d_a² times the normal curvature, at most κ, along the
     normal N of the surface. N turns at most κ per metre and is orthogonal to T_P at P₀, so |⟨T_P, N(P(t))⟩| ≤
     κt d_a, and ⟨T_P, P − P₀⟩ lies within κ²d_a³/6 of ⟨T_P, P′(0)⟩. The same holds at Q.
- *Over a node pair.* Each piece lies within its sagitta of the segment between its ends. So the linear terms are at
  least their smallest values at the ends of the pieces, less the sagitta, and the chords from P₀ and Q₀ at most the
  largest at the ends, plus the sagitta; r = U(chord) (Schur, as for the near cells). That takes one pass over the
  ends of the items of both nodes, which are consecutive at level 0 of the tree.
- *Errors.* The tangents come from the azimuths, with an error of at most 10⁻⁷ m over the reduced length (`AZIMUTH`,
  as for the far cells), which is at least 2F₀/π. That costs 10⁻⁷ π/(2F₀) times the chords. The positions cost 4ε.
- *What it loses.* The curvature of the lines towards each other is in the linear terms: a node of 1.3 km along the
  45° parallel bends 3 cm towards its copy to the north. The second-order term loses about ½k²F₀(r_a² + r_b²) where
  both ends move sideways together, 0.1 mm for pieces of 100 m at 1,000 km. The cubic term is at most a fraction
  r/(3F₀) of it.
- The second-order lemma also has the positive term (αΔ_a − βΔ_b)²/(2 hi) of the valley. With the linear terms taken
  separately for the two nodes, it saved 8 % of the geodesics and no time, so the bound leaves it out.

**Use.**
- A pair whose other bounds lie below best − τ may get a link of its own as it is pushed: a pair of two nodes above
  the leaves beyond `LINKS` = 10 km, a pair with a primitive beyond `LEAF_LINKS` = 20 km, the end of the near range.
  Within the near range the chord and plane bounds of the primitives settle their pairs without a geodesic.
- The children of a pair first try the link of their parent, which costs no geodesic, and get their own only if
  that does not settle them.
- Links for pairs of nodes from 10 km cost 20 to 25 % at 20 km for a line and its exact copy, where most of them
  settle nothing. From 20 km, a line with 12 m edges against a copy of its vertices 15 km away, shifted along the
  line by a few kilometres, took 16 ms instead of 5 ms: there the links settle the parts that do not face each
  other before the search reaches their primitives.
- A pair with a primitive depends on how well the chord bound of two primitives separates the pieces (`far`):
  - the chord bound lies below the distance by up to about (κ² − κ_min²)c³/24 (20 m at 1,000 km, 2 cm at 100 km);
  - along two nearly parallel lines, pieces of length l that are m pieces apart lie about (ml)²/(2c) further than
    the facing ones;
  - so it tells pieces a node apart (m = 16) unless (κ² − κ_min²)c⁴ > 12 (16 l)², with l the longest piece of the
    pair: for 80 m edges, below about 440 km.
- Where it does, a primitive against a node gets no link of its own: the chord bounds of its pairs of primitives
  settle those that do not face each other, and the link would be wasted on the pairs that face each other, or
  touch end to end, which contain points at the minimum distance. A pair of primitives then tries the chord and
  plane bounds first, and a link only if they do not settle it.
- Where it does not, a primitive against a node gets a link, and a pair of primitives tries a link right after the
  chord bound.
- With links for every pair beyond 10 km, a line and its copy 20 km away spent half the time on them, and most
  settled nothing: 54,000 of 56,000 links of a primitive against a node, 38,000 of 98,000 of pairs of primitives,
  and almost all of larger nodes. From 30 to 300 km, the links of a primitive against a node, and links of pairs
  of primitives taken before the plane bound, each cost up to 20 %.
- A line and its copy 1,000 km away along the 45° parallel needs links at every level: without the links of pairs
  of primitives it took 1.4 times as long, without those of a primitive against a node 1.1 to 1.2 times. Links
  turned its 2.4 million expanded node pairs into about 97,000, and 1.6 million geodesics into about 390,000 (third
  update).

#### Near cells (chord below 20 km): the chord bound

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
For c = 20 km this is 8 mm.
- **The length condition** F ≤ π/κ is needed (most of a circle has a short chord). It holds here: on the sphere
  obtained by stretching the ellipsoid (`geographic-measures.md` §3.2), the chord is at most c/b, so
  F ≤ 2a asin(c/2b). For c ≤ 2/κ that is at most 2a asin(b/a) = 18 993 km < π/κ = 19 903 km on WGS 84.
- Near cells are selected by their smallest corner chord (≤ 20 km). The largest chord of such a cell can exceed
  20 km; the bounds below use c_max, not 20 km.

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

**The leaves** are queued as they are pushed, with the chord bound (F ≥ L(c), §3.1), the plane bound below, and
beyond 20 km the bound from a link (node pairs far apart, use), and evaluated when they come first.

#### Near cells: the plane bound and the valley

**The weakness of the chord bound.** It loses the sagittas of both pieces, κL²/8 each, and the slope bound of g grows
like κ²c² per metre. When the distance is nearly the same along long stretches, for instance between a line and its
copy moved by a few micrometres or kilometres, every cell along them lies within τ of the minimum. So every cell must
split until its sagitta and the spread of g are below τ, until it is a few metres long. Twelve vertices with 930 km
edges, against a copy 28 µm away, took 12 s; a 10,000-vertex line against its copy 1 km to 30 km away took about 1 s.

**Lemma (plane bound).** Let X lie on a piece of a great ellipse, and let u be the unit normal of its plane. Let Y be
a point of the ellipsoid at the height h_Y = ⟨Y, u⟩ ≥ h > 0, and F the length of a shortest geodesic from X to Y.
Along the geodesic let g = ⟨N, u⟩, with N the unit normal of the ellipsoid, and w = u − gN the tangential part of
u. Suppose that along the geodesic
- the normal curvature κ_n(ŵ) in the direction ŵ = w/|w| lies in [k_lo, k_hi];
- |II(ŵ⊥, ŵ)| ≤ s₁₂, with II the second fundamental form and ŵ⊥ the tangent perpendicular to ŵ;
- and at X, s_lo ≤ g ≤ s_hi.

Let e ≥ (k_hi − k_lo)(F − h)/2 + s₁₂√(2F(F − h)), and m(η) the distance from 0 of the interval [s_lo + k_lo η − e,
s_hi + k_hi η + e]. Then

  F ≥ Ψ(h) = ∫₀^h dη / √(1 − m(η)²).

*Proof.*
- The height grows by h′ = ⟨T, w⟩ ≤ |w| = √(1 − g²) per metre, with T the unit tangent of the geodesic.
- g changes by g′ = ⟨N′, u⟩ = II(T, w). Write T = c ŵ + s ŵ⊥. Then g′ = κ_n(ŵ) h′ + s|w| II(ŵ⊥, ŵ).
- κ_n h′ ≥ k_lo h′ − (k_hi − k_lo) max(0, −h′). The falls of the height add up to at most (F − h_Y)/2, as its rises
  less its falls make h_Y and the two together at most F.
- s² ≤ 1 − h′² ≤ 2(1 − h′), so ∫|s| ≤ √(2F(F − h_Y)) by Cauchy–Schwarz.
- So wherever the height is η, g lies in [s_lo + k_lo η − e, s_hi + k_hi η + e], |g| ≥ m(η), and h′ ≤
  √(1 − m(η)²). Take the first time t₁ that the height reaches h, and the last time t₀ before it that the height is
  0. In between the height stays in [0, h], and (Ψ ∘ η)′ ≤ 1. So F ≥ t₁ − t₀ ≥ Ψ(h).

On [0, h], m falls linearly to 0 while s_hi + k_hi η + e < 0, then stays 0, then rises linearly where s_lo + k_lo η − e
> 0. With ∫ dt/√(1 − (x + kt)²) = asin(x + kt)/k, Ψ has a closed form. The differences of asin are computed as
asin(Δx (x₀ + x₁) / (x₁√(1 − x₀²) + x₀√(1 − x₁²))), without cancellation.

On a sphere of radius R this is F ≥ R asin(h/R) for a great circle, which is exact. The previous form of this bound
(first update) let N turn by up to κF in either direction, and ignored that the separation bends with the surface.
Against a copy moved toward the side where g grows, it lost about 1.5κ|g|h² + κ²h³/6: 0.8 mm at 1 km on the 45°
parallel, where |g| is 0.0034. So it was used only within about 1.4 km.

**The inputs**
- *The smallest height on a piece is at one of its ends,* if the height has the same sign at both. On the plane
  ellipse of the piece, ⟨Y, u⟩ is linear, so R cos(ψ − ψ₀) with Y = U cos ψ + V sin ψ for conjugate semi-diameters
  U and V. A piece of an edge spans less than π in ψ, as it holds no two opposite points. So it contains no zero of
  the height, and |cos| is concave between zeros.
- *g at X.* N is the normal n(θ) of the parametrization, so ⟨N, u⟩ = f(θ) is a sinusoid with |f″| = |f| ≤ 1. On a
  piece of span Δθ it lies within Δθ²/8 of the range of its values at the ends.
- *The curvatures.* With d = a²/b² − 1, II(s, t) = sᵀA⁻¹t/|A⁻¹P| = (s · t + d s_z t_z)/D, with D = a²|A⁻¹P| =
  √(a² + d(1 + d)P_z²) on the ellipsoid. So κ_n(ŵ) = (1 + d ŵ_z²)/D and |II(ŵ⊥, ŵ)| = d|ŵ_z ŵ⊥_z|/D ≤
  d min(½, |ŵ_z|)/D, with ŵ_z = (u_z − gN_z)/√(1 − g²) and N_z = (1 + d)P_z/D, which increases with P_z. Intervals
  for P_z and g bound all of these.
- *The region of the geodesics.* A point P of the geodesic has |P − X| + |P − Y| ≤ F, so it lies in the spheroid with
  the foci X and Y and the major axis F. That lies within its semi-minor axis ½√(F² − |X − Y|²) of the segment XY,
  so P_z lies within as much of [min(X_z, Y_z), max(X_z, Y_z)]. And g rises by at most κ times the rises of the
  height, at most κF, and falls by at most κ times its falls, at most κ(F − h)/2; each besides at most
  d/(2a) √(2F(F − h)) from II(ŵ⊥, ŵ). Here κ = a/b² is the largest normal curvature of the ellipsoid.
- *The plane.* u = A⁻¹m/|A⁻¹m|, with A = diag(a², a², b²) and m = p × q the normal of the plane of normals in which
  the positions are computed: X = An/√(n · An) with n · m = 0 gives ⟨X, A⁻¹m⟩ = 0. The stored normal of the arc is
  not used: its relative error is only known to be below 2⁻⁴⁰ (§2.3), and a tilt that large against p and q would
  move points up to 6 µm from its plane.
- *The margin.* 3·10⁻⁸ m off h covers the rounding of the positions and of u, and 10⁻¹² off the range of g that of
  the cosines; Ψ is rounded down by a relative 10⁻¹⁴.

**Two refinements, both rigorous**
- *A fixed point.* The error e depends on F itself. F ≥ R(F) = Ψ(h; e(F)), and R decreases. So F is at least the
  fixed point F* ≥ h of R. That lies below R(h) ≤ h/√(1 − M²), with M = max(|s_lo|, |s_hi|) + k_hi h, and so above
  R(min(F_max, h/√(1 − M²))). Then e is about s₁₂ |g| h, whatever the size of the cell, instead of s₁₂ L for pieces L
  long.
- *Only up to the target.* A search needs a bound only up to its target t = best − τ: a pair farther apart than t
  needs none. So the region of the geodesics is that of the geodesics no longer than F_m = min(F_max, t), and the
  bound is min(F_m, Ψ). For long pieces, F_max is about the diagonal of the cell, while F_m is the depth of the
  valley.
- The bound is first taken with the curvatures of the whole ellipsoid, b/a² ≤ κ_n ≤ a/b² and |II| ≤ d/(2a), and
  with those of the region only if that does not reach the target. The first loses about (κ_n − b/a²)(|g|h²/2 +
  κh³/3): 1.4 µm at 1 km on the 45° parallel, where κ_n exceeds b/a² by 0.5 %.

A cell takes the larger of the two bounds: from the plane of each piece that is part of an edge, for the points of the
other piece.

**How tight it is.** The bound loses three things:
- The change of ⟨N, u⟩ along the piece: about (|g|h + κh²/2) Δσ, with Δσ ≤ 0.0034 Δθ, as the amplitude of the
  sinusoid is the sine of the angle between u and m, at most 0.0034. For pieces at an angle to the parallels and meridians the
  search must split them further: at 10 km, to a few hundred metres. Along a meridian ⟨N, u⟩ is 0, and along a
  parallel it changes by about |g|Δθ²/8, as the sinusoid peaks in the middle.
- The change of κ_n(ŵ) along the geodesic: the bound takes its smallest value in the region, and intervals treat ŵ_z
  and D as independent. A line along the 45° parallel against its copy moved north crosses the change of the
  meridional curvature, 3·10⁻⁵ relative over 20 km. There the bound lies 9 µm below the distance, within the
  tolerance of 20 µm; at 30 km it lies 31 µm below, more than the tolerance of 30 µm. So near cells end at 20 km;
  beyond, far cells take over (§3.3, far cells).
- Rounding: about 3·10⁻⁸ m.

`planeBoundsAreTightBetweenCopies`: an edge of 10 m to 300 m against its copy moved 1 m to 20 km perpendicular to it
reaches the target within τ/2 in all 400 cases; without the target the worst loss is 0.16 τ.

**The valley.** With the plane bound, every cell along such a line lies within τ of the minimum. But the search must
also find a pair of points within τ of the minimum, and the corners of the cells do not give one. If the copy is
moved along the line by δ, the corners pair points δ apart along it, and their distance is too large by about
δ²/2h: 6 µm for δ = 17 µm and h = 25 µm.
- So when the valley of a cell could improve on the best value by more than τ/2, the search projects each corner of
  one piece on the edge of the other, with Gauss–Newton steps on the chord. The foot of a corner may lie beyond the
  other piece, so all four corners are projected.
- τ/2 rather than τ: a best value just within τ of the minimum leaves the bounds no room, as they must reach best − τ.
  The first distance (§3.1) can land there: a 398-vertex line with 7 km edges against a copy 52 µm away with noise
  started 1.0 µm above the minimum, with τ = 1 µm, and took 30,000 splits of one cell instead of none.
- It offers U(chord) there (§3.3, near cells), or the geodesic distance where U(c) may exceed it by more than τ/8:
  U(c) − c is about κ²c³/24, while the distance exceeds the chord by at least about κ_min²c³/24. At 15 km, U(c)
  overshoots by up to 70 µm. An offered U(c) is replaced by the geodesic distance at that pair at the end of the
  search. It can only be smaller.
- That decision uses an estimate of the distance in the valley: the bound with the largest |⟨N, u⟩| at the ends of
  the piece and the middle curvature. It guides the search; the bounds do not depend on it.

**What is left.** Lines close together are now settled at the leaves, with one near cell and at most two geodesic
evaluations. The time then goes to the leaves themselves, whose number the boxes of the nodes set: axis-aligned
boxes in space let through edge pairs a few dozen edges apart once the lines are kilometres apart. A 10,000-vertex
line against its copy 20 km away reaches 150,000 to 180,000 leaves. Since the first distance and the bounds at the
push, a line and its copy 1 to 10 km away take 29 to 50 ms, 1.1 to 1.2 times the sphere, which has the same tree,
and 20 km away 70 to 90 ms, 1.5 times, as there the links of the pairs of nodes cost 20 ms.

### 3.4 Tolerance and accuracy

τ = max(1 µm, 10⁻⁹ × best). The result is a geodesic distance between a point of each geometry, and exceeds the
exact minimum by at most τ plus the 15 nm of GeographicLib. The geocentric positions carry a margin of 10⁻⁸ m for
rounding.

**This holds for arcs close to a half-turn.** The search parametrizes each arc in a basis (a, q) of its plane. The
normal of the plane is computed from the exact vectors of the endpoints (`EllipsoidConstructions.accurateNormal`,
§2.3), not as a × (b − a) from their rounded components: for nearly antipodal a and b that cross product is tiny
compared with its terms, and normalizing it amplified the error, so that the search ran on a different arc.
- Example, with δ = 2⁻³⁰°: the line (−45 + δ, 40) → (135 − δ, −40) passes through Q = (45, 0), because the sum of
  its endpoint normals is a positive multiple of (1, 1, 0). The point P = (45, 10⁻¹⁰) is 11.06 µm from Q. The result
  is now 8.73 µm on `SPHEROID` and 8.52 µm on `SPHERE`; it was 20.03 m and 10.73 m.
- Such an arc is sensitive to its endpoints, as an edge of a polygon (§2.5): the distance is that to the arc of the
  vectors that the kernel represents.
- `NearlyAntipodalMeasuresTest`: points rounded from the arc, at 10⁻¹³ to 10⁻¹ rad from a half-turn, are within
  τ + 30 nm on `SPHEROID`.

### 3.5 Measurements

**Correctness against brute force** (dense sampling, then coordinate descent):

| Set | Result |
|---|---|
| 40 pairs of random arcs | all within the tolerance (6·10⁻⁶ m at 51 km, under τ = 5·10⁻⁵ m) |
| 6,400 random configurations of lines and points, 10 µm to 10⁶ m apart, one third nearly parallel | no result above brute force + τ |
| `longNearlyParallelArcsFarApart`: 16 pairs of arcs 100 km to 1,600 km long, 50 km to 3,000 km apart | within τ |
| `parallelCopies`: a 300-vertex line along a parallel and along a meridian, against its copy moved 20 km to 3,000 km; the reference is the brute force on the edge pairs around the middle | within τ |
| `longEdgesMicrometresApart`: 6 lines with edges of 100 km to 1,000 km, against their copies moved 10 µm to 1 mm; the reference is the smallest chord, from a point of one edge projected on the other with Newton steps | within τ, and at most 10⁻⁸ m below |
| the 6 slowest of 3,000 random configurations (micrometre copies), against the same projections | 0.002 to 0.45 µm above (the previous version: 0.007 to 0.67 µm) |

When our result lies below the brute force, the brute force stopped in a local minimum.

**The bounds from the gradient** were checked in three more ways:
- **Against the previous version** (semi-concave far bound only), on 24,000 random configurations of lines and
  points, 10 µm to 5,000 km apart, half of them a line and its copy moved by a fixed offset. The two results always
  differ by less than τ (at most 0.97 τ). Both lie within τ above the exact minimum, so this is the most that can
  be asked.
- **Against the edge pairs:** `wholeLinesAgainstTheirEdgePairs` compares 12 pairs of meandering 10-vertex lines,
  30 km to 3,000 km apart, with the smallest of the distances between their single edges. Those searches have no
  tree above the edges, so this isolates the node bounds.
- **Mutations** that make a bound invalid, each caught by the tests: the sign of the gradient; a positive part 8
  times too large; μ without the tan term; the sign of the cross term; the corner quadrants half as large; κ instead
  of κ_min in L(c); M at the largest |z|; M(φ) with the wrong exponent. The last two only by
  `lowerBoundsOfTheSearchHold`: in a search, the minimum is usually reached through another node first. Dropping the
  factor cos(κF/2) from k is not caught. Where the normal turns fastest (on the equator) the curvature is not
  smallest (at the poles), so the factor is not tight.

**The plane bound** was checked in three ways:
- **Against the previous version** (with the bounds from the gradient, but without the plane bound), on 24,000
  random configurations as above. The results differ by less than τ (at most 0.962 τ). The 24,000 searches took
  2.2 s, against 327 s: most of the old time went to the copies moved by micrometres to centimetres.
- **Against the distance in random cells:** `planeBoundsHold` takes 1,500 cells of nearly parallel, crossing and
  diverging edges, 1 µm to 40 km apart (700 m before the second update). The bound never exceeds the geodesic
  distance at the closest pair found in the cell, and lies within 1 µm of it in 1,233 cells.
- **Mutations** caught by the tests: the turn κF_max left out; the largest height instead of the smallest; σ′²
  instead of σ′²/2; N along Ax instead of A⁻¹x; the plane normal m instead of A⁻¹m; no check of the sign of the
  height. Two mutations change no result, and are not caught: σ at the larger end, and no check of the sign of
  ⟨N, u⟩. Along a piece, ⟨N, u⟩ changes by at most e′² ≈ 0.0067 per radian of the arc of normals, while the turn
  κF_max that is subtracted is at least about 1/π per radian.

**The bound with the curvature of the surface** (second update) was checked in four more ways:
- **Against the previous version** (the plane bound of the first update), on the 24,000 random configurations: the
  results differ by less than τ (at most 0.958 τ). Both versions take about 2 s for them; whichever runs first on a
  configuration takes about 20 % longer.
- **Across the change of curvature:** `planeBoundsHoldAcrossTheCurvature` takes 200 edges of 20 m to 300 m along
  parallels at 10° to 80°, against copies moved 5 km to 20 km toward the pole or the equator. The bound never
  exceeds the distance at the closest pairs found.
- **Tightness:** `planeBoundsAreTightBetweenCopies` (§3.3).
- **The curvatures:** `curvatureBoundsHold` computes κ_n(ŵ) and II(ŵ⊥, ŵ) from A⁻¹ at 40,000 random points and
  directions, on WGS84 and on an ellipsoid with flattening 0.2, against the bounds for boxes of g and P_z around them,
  from a single point to a tenth of the range.
- **Mutations** caught by the tests: the larger curvature for the rise of m, or the smaller for its fall; the
  curvature bounds of the whole ellipsoid swapped; D with d instead of d(1 + d); the wrong sign of gN_z in ŵ_z; N_z
  at one end of the range of z only; no bound of II(ŵ⊥, ŵ); ŵ_z² not divided by 1 − g².
- Seven mutations change no result, and are not caught: the error e left out; e taken at F = h instead of at the fixed
  point; no Δθ²/8 for the sinusoid; no fall of g in its range; no padding of the range of z; the range of z of one
  piece only; and the bound above the target. The first six remove slack that only the worst paths of the lemma
  need. Real geodesics between nearly parallel pieces run straight across, with F − h about hg²/2. So e is about
  10⁻⁸, and changes the bound by about 10⁻⁹ m. The range of z of one piece misses up to 3·10⁻⁵ of the curvature at
  20 km, which moves the bound by about 3 µm, less than it already loses there (9 µm). Above the target, the bound
  holds only for the geodesics no longer than the target, and real geodesics are no shorter than the bound.

**The bound from a link** (third update) was checked in four ways:
- **Point by point:** `linkBoundsHold` moves P and Q from the ends of 40,000 links of 10 km to 9,000 km by up to half
  their length: in random directions, sideways together, towards each other, and along the link. The bound never
  exceeds the geodesic distance. Sideways together, by up to 1/10,000 of the length, it lies within 0.08 mm per
  1,000 km of the distance.
- **Against the previous version,** on 3,000 random configurations (lines of 2 to 600 vertices, 10 µm to 5,000 km
  apart), 800 with lines of up to 2,000 vertices 5 km to 5,000 km apart, and 600 long, nearly straight lines and
  their copies 5 km to 3,000 km away. The results differ by at most 0.83 τ.
- **The nodes:** `itemRangesOfNodes` checks the items below each node of trees of 1 to 5,000 items, and
  `linksSeeBothEndsOfThePieces` lines that end, more than 10 km away, in a short edge towards the other geometry.
- **Mutations** caught by the tests: no second-order term, or half of it; the sign of the linear term of one node;
  the tangent at Q₀ reversed; only the first end of each piece; the range of a node one item short. Four change no
  result, and are not caught: the cubic term and the error term left out, which are small next to the second-order
  term; no sagittas in the linear terms; and no condition lo > 0, which the proof needs for the smoothness of F, but
  which no configuration of the tests violates where the bound could prune.

**The first distance and the bounds at the push** (fourth update) were checked in three ways:
- **The first distance:** `firstDistanceLiesNearTheMinimum` takes a line along a parallel and along a meridian and
  its vertices moved 15 km, each as a line or as points, in both orders, and a point outside a polygon, on both
  models: the first distance is at least the minimum and at most 1 % above it.
- **Against the previous version,** on the random configurations of the third update (3,000, 800 and 600): the
  results differ by at most 0.91 τ, and the total times by less than 3 %. Timed again with repeats, no case takes
  more than twice as long plus 3 ms. Three slow cases that this found are fixed:
  - where the nearest piece of the first distance was a point, the Gauss–Newton step along it divided by its zero
    velocity, the distance was NaN, and best stayed infinite: a line against the points of a copy 15 km away
    queued 221,000 cells, 73 ms instead of 6 ms;
  - a first distance just within τ of the minimum left the bounds no room: 30,000 splits of one cell, 26 ms instead
    of 3 ms (§3.3, the valley);
  - links of pairs of nodes only from 20 km: 16 ms instead of 5 ms for the line with 12 m edges and the points of a
    copy 15 km away, shifted along it (§3.3, node pairs far apart, use).
- **Mutations** caught by the tests: a first distance 0.1 % below a real one (spheroid and sphere); a leaf that takes
  the start of a piece as its end, or reads the ends of a piece by its index instead of its position in the tree;
  the earlier mutations of the link (the sign of a linear term, the tangent at Q₀ reversed, only the first end of
  each piece) under the new rules; the first distance without the case of a point as the nearest piece. Not
  caught, as it changes only the time: no first distance at all.

**Timings** (best of several runs; 10,000-vertex lines unless stated; the wavy line meanders around the 45°
parallel with 1 km edges; the line along the parallel spans 10° of longitude at 45°, the meridian 10° of latitude
from 30°; "before" is the version of the third update of 23 December, with links but without the first distance):

| Case | Spheroid before | Spheroid | Sphere before | Sphere |
|---|---|---|---|---|
| point 51 km north of the middle of the wavy line | 2.6 ms | 2.6 ms | 2.2 ms | 2.2 ms |
| wavy line to its copy 10 m north | 27 ms | 18 ms | 18 ms | 15 ms |
| wavy line to its copy 1 km north | 48 ms | 24 ms | 41 ms | 20 ms |
| wavy line to its copy 100 km north | 26 ms | 20 ms | 24 ms | 13 ms |
| wavy line to its copy 300 km north | 21 ms | 17 ms | 18 ms | 11 ms |
| wavy line to its copy 1000 km north | 16 ms | 15 ms | 17 ms | 10 ms |
| line along the 45° parallel to its copy 10 µm north | 46 ms | 32 ms | 33 ms | 31 ms |
| line along the 45° parallel to its copy 10 m north | 32 ms | 23 ms | 27 ms | 19 ms |
| line along the 45° parallel to its copy 300 m north | 64 ms | 26 ms | 50 ms | 22 ms |
| line along the 45° parallel to its copy 1 km north | 73 ms | 29 ms | 57 ms | 25 ms |
| line along the 45° parallel to its copy 5 km north | 106 ms | 38 ms | 85 ms | 32 ms |
| line along the 45° parallel to its copy 10 km north | 133 ms | 43 ms | 106 ms | 38 ms |
| line along the 45° parallel to its copy 20 km north | 144 ms | 70 ms | 141 ms | 46 ms |
| line along the 45° parallel to its copy 30 km north | 217 ms | 145 ms | 177 ms | 52 ms |
| line along the 45° parallel to its copy 50 km north | 224 ms | 153 ms | 222 ms | 62 ms |
| line along the 45° parallel to its copy 100 km north | 250 ms | 175 ms | 337 ms | 82 ms |
| line along the 45° parallel to its copy 300 km north | 283 ms | 255 ms | 623 ms | 136 ms |
| line along the 45° parallel to its copy 1000 km north | 304 ms | 315 ms | 1.3 s | 258 ms |
| line along a meridian to its copy 10 m east | 41 ms | 34 ms | 38 ms | 32 ms |
| line along a meridian to its copy 1 km east | 95 ms | 40 ms | 68 ms | 36 ms |
| line along a meridian to its copy 5 km east | 139 ms | 50 ms | 116 ms | 46 ms |
| line along a meridian to its copy 20 km east | 184 ms | 89 ms | 184 ms | 61 ms |
| line along a meridian to its copy 30 km east | 193 ms | 99 ms | 201 ms | 66 ms |
| line along a meridian to its copy 100 km east | 229 ms | 122 ms | 232 ms | 77 ms |
| line along a meridian to its copy 300 km east | 389 ms | 311 ms | 309 ms | 103 ms |
| line along a meridian to its copy 1000 km east | 357 ms | 361 ms | 375 ms | 123 ms |
| 1,000-vertex line (100 m edges) to a copy offset by 10 m | 2.4 ms | 1.8 ms | 1.7 ms | 1.3 ms |
| squares 11 m apart along a shared parallel edge | 0.1 ms | 0.1 ms | < 0.05 ms | < 0.05 ms |
| 12 vertices with 930 km edges, to a copy 28 µm away | < 0.05 ms | < 0.05 ms | < 0.05 ms | < 0.05 ms |

Before the first update, the copies 10 µm and 10 m away took 563 ms and 640 ms, the 1,000-vertex line 47 ms, the
squares 4.2 ms, and the 12 long edges 13.2 s.

Much of the time for small cases goes to the exact intersection test. A line and its exact copy along a parallel or
a meridian is the hardest case: every pair of facing edges is within τ of the minimum, so each must be evaluated.
- Up to 20 km, the plane bound settles whole edge pairs at once: a line and its copy need one near cell and at most
  two geodesic evaluations. With the first distance, the pairs of primitives are bounded as they are pushed and
  only those that may lie closer are queued: 1.2 to 3 times faster than before, and 1.0 to 1.5 times the sphere. The
  time goes to the 30,000 to 180,000 leaves that the boxes of the nodes let through (§3.3, what is left).
- From 30 km, beyond the near range, the far cells take over, and the spheroid takes 1.2 to 3 times the sphere: the
  facing edge pairs need a far cell each, with five geodesics, where the sphere has a closed form. A line along the
  parallel and its copy 30 km away need 20,000 far cells; along the meridian, the plane bound still settles them at
  the leaves.
- The sphere gains most, 3 to 5 times from 20 km: it has no cells, and its pairs of primitives were queued before
  their closed form was taken.
- Lines with longer edges along a parallel remain slow: a 1,000-vertex line with 790 m edges and its copy 100 km
  north take 175 ms in every version, against 3.4 ms on the sphere. Every facing edge pair has its minimum inside,
  within τ of the others, and the far cell loses the whole second-order term over the cell, about (k²F/4)(Δa² +
  Δb²) with k = 1/b. As τ grows with F, that confines the cells to about 285 m at any distance: 133,000 far cells.
  A bound over the cell that keeps the convex part of the second order, (Δa − Δb)²/(2F) for parallel pieces, would
  be needed.
