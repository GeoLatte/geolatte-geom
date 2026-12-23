# Geographic buffer

*Design note for phase G8 of [`geographic-operations.md`](geographic-operations.md), 3 December 2026. Status:
implemented. Completed 22 December 2026: the containment proof of §2 is closed (item R9 of the plan). The defects
of §1 are fixed in G11. Timings measured again on 23 December 2026 (§6): noisy input was slower since G12, and is
faster than at G8 since `Summation` multiplies two sums as integers, on the same day. Later that day the snap
rounding got static filters and cheaper contact searches, and the simplification skips distances it does not need:
noisy input takes 2.0–2.2× the planar buffer (§6, at steady state).*

This note covers the buffer of geographic geometries. It follows the planar `Buffer`
([`exact-cga.md`](exact-cga.md), §`Buffer`) on the ellipsoid:
- the offset points come from GeographicLib's `Direct`, so round joins and caps lie on true geodesic circles;
- the pieces are joined by great elliptic arcs (decision D1);
- the union is formed by winding number in the overlay graph of G6 ([`geographic-overlay.md`](geographic-overlay.md)).

Two things have no planar counterpart:
- **a margin**: the pieces are built slightly inside, so that the result provably stays within the true buffer;
- **the winding number at the reference position**: the sphere has no point at infinity, so it is computed exactly
  from the pieces.

| Class | Package `org.geolatte.geom.cga.geographic` | Content |
|---|---|---|
| `GeographicBuffer` | public | the operation, simplification, chunk unions, the depth at the reference |
| `GeographicOffsetCurve` | internal | the raw offset curve and its pieces (port of `OffsetCurve`) |
| `GeographicOffsets` | internal | `Direct`, azimuths of great elliptic arcs, subdivision, the margins |
| `GeographicSimplifier` | internal | exact Douglas–Peucker on normals |

**Changes elsewhere**
- `GeographicElements` can carry closed curves with a depth function, and chains for the reference to avoid.
- `GeographicOverlay.positive` returns the faces of positive depth.
- `GeographicGeometryOperations.buffer` has three overloads, and `DefaultGeographicGeometryOperations` implements
  them.

## 1. Semantics and guarantees

**Semantics**, as in the plane:
- d > 0: the points within distance d of the geometry.
- d < 0: the points of its polygons farther than |d| from their boundary. Lines and points then give nothing.
  Overlapping polygons of a collection are united first.
- d = 0: the union of its polygons.

**The distance**
- `SPHEROID`: the geodesic distance on the ellipsoid of the CRS.
- `SPHERE`: the distance on the sphere of radius R₁ = (2a + b)/3, with the geodetic latitude as the spherical
  latitude. `Direct` is computed with GeographicLib for f = 0.

**The result** is a valid `Polygon` or `MultiPolygon`, possibly empty, without Z or M.
- |d| is at most 5,000 km, and at least 1 µm unless it is 0. Other distances throw. Below the absolute margin
  of §2.1 the reduced distance would be negative.
- On an ellipsoid smaller than the earth, |d| is also at most 0.8 b²/a (0.8 R₁ for the sphere model), the limit
  of the proof (§2.1). Prolate ellipsoids throw.
- A buffer that is the whole ellipsoid throws, as in G6.
- The CRS must be in degrees, as for the other topological operations.

**The styles** are those of `BufferParameters`: segments per quadrant q, round, flat or square caps, round, mitre or
bevel joins, the mitre limit, and the simplify factor. Their ellipsoidal definitions are in §3.

**Guarantees**

| | Statement | Status |
|---|---|---|
| Containment | with round joins and caps, every point of the result lies within distance d of the geometry; for d < 0, every point of the result lies in a polygon at distance at least d_in from its boundary | derived (§2), assuming GeographicLib's accuracy of 15 nm, which the margin covers |
| Coverage | with round joins and caps, the result contains every point within d_in = (1 − 10⁻³) d cos(3π/8q) − 2h − 10⁻⁷ m of the geometry, with h the simplification tolerance (the last term is the absolute margin of §2.1, which matters below a millimetre); for d < 0, every point of the polygons farther than \|d\| from their boundary | derived as in the plane, and tested with the certified distance of G7 |
| Topology | the result is valid, every decision is exact, and the output is snap rounded (G5, G6) | by construction |

Mitres and square caps reach beyond d by their definition, as in the plane. A flat cap of a point gives nothing.

**Fixed grids.** On a fixed grid of longitudes and latitudes the result is the buffer above, rounded with
`reducePrecision` ([`geographic-fixed-grid.md`](geographic-fixed-grid.md) §7). It is valid, its vertices are nodes,
and its boundary lies within κρ ≈ 0.78 g degrees of arc of the boundary above, so containment and coverage hold with
that margin; parts thinner than about a cell collapse. As in the plane, the result is no longer certain to lie
within d of the geometry.

**Known defects at G9, fixed in G11** (`GeographicValidationTest`):
- The reference depth skipped pieces by a box filter that does not contain their interior (§4): `POINT(90 0)` with
  d = 5,000 km and q = 16 gave an empty result.
- The simplification tested the dropped vertices and not the arcs between them (§5): a line with a 179.6° arc
  lost a bulge of 2.5 km, so the result contained a point 2.5 km away and missed part of the line. Turning the
  simplification off avoided it.
- For d = 10 nm the reduced distance r of §2.1 was negative, and `Direct` then moves the other way; at d = 1 µm
  the absolute margin broke the coverage statement, which did not have its 10⁻⁷ m term.

## 2. The pieces lie inside the buffer

This section proves the containment statement of §1 for round joins and caps. The same argument gives the
"over eroded" half of the statements for d < 0: a point of a polygon farther than |d| from its boundary lies in no
piece. The proof has four steps:
1. two lemmas on corresponding points of two great elliptic arcs (§2.2);
2. bounds on every edge of every piece (§2.3);
3. a homotopy that sweeps the region of each piece from its edges, and the winding number relative to a position
   outside that region (§2.4);
4. the depth of the result (§2.5).

### 2.1 The margin and the limits

The pieces are built at the distance r = d − ε, with

  ε = max(10⁻³ d, k (a/b)⁶ d²/8) + 10⁻⁷ m + 10⁻¹⁵ d.

- **k** is the largest geodesic curvature of a great ellipse: k ≤ e²/(2√(1 − e²))/(a(1 − e²)) ≈ 5.3·10⁻¹⁰ m⁻¹
  (`geographic-measures.md` §3.1). It is 0 on the sphere.
- **k (a/b)⁶ d²/8** covers the spokes (§2.3). On WGS 84 it is at most 0.34·10⁻³ d for d ≤ 5,000 km, so there
  ε = 10⁻³ d + 10⁻⁷ m + 10⁻¹⁵ d. The term only matters on much more flattened ellipsoids.
- **10⁻⁷ m** covers three things:
  - δ = 30 nm, the error of a constructed offset point: GeographicLib's 15 nm, and the vectors of both positions,
    which lie within 4.92·10⁻¹⁶ rad of their longitudes and latitudes (`GeographicOffsets.DIRECT`);
  - the slivers of §2.4, below 13 nm;
  - the snap rounding, κρ ≤ 7 nm.
- **10⁻¹⁵ d** covers the rounding of the bounds. The code also enlarges each bound by a factor 1 + 10⁻¹².

**The allowance for chords** is 10⁻³ d. The constants also use:
- K = 1/b², the largest Gaussian curvature of the ellipsoid (at the equator);
- κ = a/b², the largest normal curvature (along the meridian at the equator);
- ρ = a²/b, an upper bound of the length of a great elliptic arc per radian of the angle between its normals.

On the sphere of radius R₁ these are K = 1/R₁², κ = 1/R₁ and ρ = R₁.

**The limits.** The distance is at most min(5,000 km, 0.8 b²/a), or min(5,000 km, 0.8 R₁) for the sphere model.
Prolate ellipsoids are rejected. On WGS 84, 0.8 b²/a is 5,068 km, so the limit stays 5,000 km. The limit gives two
facts that the proof uses on any oblate ellipsoid:
- every distance in the proof is below π/(2√K) = πb/2, the range of the lemma (9,985 km on WGS 84);
- κ d ≤ 0.8 rad. Along a geodesic, the normal turns at a rate of at most κ, the largest principal curvature. So a
  point within distance d of a position has its normal within 0.8 rad of that position's normal.

### 2.2 Lemma (corresponding points)

Let:
- C be a great elliptic arc (a *chord*) of length |C|, and E a great elliptic arc of length |E|. E may be a single
  point, with |E| = 0.
- γ(t) and e(t), t ∈ [0, 1], be their points parametrized proportionally to arc length;
- h(t) be the geodesic distance from γ(t) to e(t).

If h ≤ D on [0, 1] for some D ≤ π/(2√K), then

  h(t) ≤ (1 − t) h(0) + t h(1) + Λ(D) t(1 − t)/2 ≤ max(h(0), h(1)) + Λ(D)/8,

  with  Λ(D) = 2 |C| |E| √K tan(√K D/2) + k (|C|² + |E|²).

**Proof.**
1. **Smoothness.** The Gaussian curvature of the ellipsoid lies in (0, K]. So, by Klingenberg's theorem, its
   injectivity radius is at least π/√K = πb, twice the range of the lemma. Where 0 < h < πb, the minimizing geodesic
   from e(t) to γ(t) is unique and depends smoothly on t. So h is smooth there, and h″ is the second variation of
   length:

   h″ = ∫₀^h (|J′|² − K |J|²) ds + ⟨γ″, T⟩ − ⟨e″, T⟩.

   Here J is the perpendicular part of the Jacobi field with end values p (the perpendicular component of γ′) and
   q (that of e′), and T is the unit tangent of the geodesic at its ends.
2. **The integral** is at least its value with K replaced by its maximum. By the comparison of index forms, that is
   at least the minimum over fields with the same end values on the sphere of curvature K, namely the Jacobi field
   there:

   (√K / sin(√K h)) · ((p² + q²) cos(√K h) − 2pq) ≥ −2|p||q| √K tan(√K h/2) ≥ −2 |C| |E| √K tan(√K D/2).

   The middle inequality is (p² + q²)c − 2pq ≥ −2|pq|(1 − c), which holds for c = cos(√K h) ≥ 0, that is, for
   h ≤ π/(2√K).
3. **The end terms.** The curves are parametrized proportionally to arc length, so their accelerations are their
   normal curvature, which is perpendicular to the surface and to T, plus their geodesic curvature (≤ k) times the
   squared speed. So |⟨γ″, T⟩| ≤ k|C|², and the same holds for e.
4. **Conclusion.** Hence h″ ≥ −Λ(D) where h > 0. The function h(t) − (1 − t) h(0) − t h(1) − Λ(D) t(1 − t)/2 is
   0 at both ends and convex where h > 0. Where h = 0 it is at most 0. So it is at most 0 on every interval where
   h > 0, and everywhere. □

The boundary terms have these signs for the geodesic from e(t) to γ(t).

**The bound D.** The lemma needs a bound D that does not come from its own conclusion. An earlier version of this
note argued by continuity ("h starts at most r, and where the bound applies it stays below d"). That was circular:
a lower bound on h″ where h ≤ d does not stop h from leaving through d and coming back. The triangle inequality gives
a bound directly:
- through γ(0) and e(0), h(t) ≤ h(0) + t(|C| + |E|); through γ(1) and e(1), h(t) ≤ h(1) + (1 − t)(|C| + |E|);
- the smaller of the two is at most D₀ = (h(0) + h(1) + |C| + |E|)/2.

If D₀ ≤ π/(2√K), the lemma with D₀ gives a second bound, D₁ = max(h(0), h(1)) + Λ(D₀)/8. The lemma applied again
with min(D₀, D₁) gives

  h(t) ≤ max(h(0), h(1)) + Λ(min(D₀, D₁))/8.

D₁ exceeds max(h(0), h(1)) by about the bulge itself, so this costs almost nothing compared with the circular
version, which used d. On the cases of §6 the subdivision is the same.

**Lemma (linear correspondence).** The term k(|C|² + |E|²) above does not shrink with the distance between the
arcs. A second lemma avoids the curvature of the great ellipses altogether. It uses that a great elliptic arc is a
linear object: the section of the ellipsoid by a cone.

Let:
- M = diag(a⁻², a⁻², b⁻²), ‖v‖_M = √(vᵀMv), and N(v) = v/‖v‖_M, the central projection onto the ellipsoid. The
  shorter great elliptic arc between two positions u and w is {N(αu + βw) : α, β ≥ 0, α + β = 1}.
- E′ be the arc from a₀ to b₀, and C the chord from P to Q, with |P − a₀| ≤ h and |Q − b₀| ≤ h. The geodesic
  distances bound these Euclidean ones.
- 2ω, 2φ₀ and 2φ₁ be the angles between the images on the unit sphere, by (x/a, y/a, z/b), of a₀ and b₀, of a₀ and
  P, and of b₀ and Q. Let φ = max(φ₀, φ₁) and θ = ω + φ₀ + φ₁ < π/2.

Then for α + β = 1, α, β ≥ 0, the points y = N(αa₀ + βb₀) of E′ and x = N(αP + βQ) of C are at most

  h · (a² + b²)/(2ab) / (cos φ · cos θ)

apart.

*Proof.*
1. **A path.** Let v = αa₀ + βb₀ and Δ = α(P − a₀) + β(Q − b₀). The path z(s) = N(v + sΔ), s ∈ [0, 1], runs on the
   ellipsoid from y to x. With u = v + sΔ, its speed is |Π_u Δ|/‖u‖_M, where Π_u = I − u(Mu)ᵀ/(uᵀMu) is the
   projection onto the tangent plane (Mu)^⊥ along u.
2. **The projection.** ‖Π_u‖ = 1/cos∠(u, Mu). The smallest cosine of the angle between u and Mu, over all u, is
   2ab/(a² + b²) (Kantorovich), so ‖Π_u‖ ≤ (a² + b²)/(2ab). Also |Δ| ≤ α|P − a₀| + β|Q − b₀| ≤ h.
3. **The denominator.** u = αp + βq, with p on the segment from a₀ to P and q on the segment from b₀ to Q.
   - The images of a₀ and P are unit vectors at the angle 2φ₀. The segment between them has norm at least cos φ₀,
     so ‖p‖_M ≥ cos φ₀. Likewise ‖q‖_M ≥ cos φ₁.
   - The image of p lies in the cone of the images of a₀ and P, and that of q in the cone of those of b₀ and Q. So
     their angle γ is at most 2θ < π.
   - With A = α‖p‖_M and B = β‖q‖_M: ‖u‖²_M = A² + B² + 2AB cos γ ≥ A² + B² + 2AB cos 2θ = (A + B)² cos²θ +
     (A − B)² sin²θ. So ‖u‖_M ≥ (A + B) cos θ ≥ cos φ cos θ.
4. The length of z, and so dist(x, y), is at most h (a² + b²)/(2ab) / (cos φ cos θ). □

**Remarks.**
- No curvature of the great ellipses enters. (a² + b²)/(2ab) = 1 + 5.64·10⁻⁶ on WGS 84, and 1 for the sphere model,
  whose arcs are great circles.
- The bound exceeds h by about h (5.64·10⁻⁶ + φ²/2 + θ²/2). That is proportional to h. For small distances φ is
  tiny and θ ≈ ω, so the bound is within the allowance 10⁻³ d up to ω ≈ 0.0446: arcs of about 570 km, whatever d
  is.
- It needs no bound D, and no tangent directions at the ends: the corresponding points are defined by their
  coefficients. That correspondence is continuous and monotone along both arcs, and matches their ends, like the
  one of the first lemma, so the sweep of §2.4 can use either.
- For large distances φ is not small, and the first lemma is the sharper one. A chord is accepted if either bound
  fits.

### 2.3 The edges of the pieces

Every point of an edge of a piece lies within r + δ + max(10⁻³ d, k(a/b)⁶d²/8) of a point of the path. The bounds
below give this edge by edge. |C| and |E| are bounded by ρ times the normal angle between the constructed points
(`GeographicOffsets.length`), and h(0), h(1) ≤ r + δ.

- **Offset chords.** The quadrilateral of an arc E has offset points P₀ = Direct(E(0), azimuth + 90°, r) and
  P₁ = Direct(E(1), …).
  - The arc is subdivided at the points mᵢ of E with fractions tᵢ of the normal angle (`GeographicOffsets.at`,
    rounded to longitude and latitude), with offset points P_tᵢ from them.
  - A chord from P_tᵢ to P_tᵢ₊₁ is accepted (`GeographicOffsets.chordFits`) if, with E′ the great elliptic arc from
    mᵢ to mᵢ₊₁, one of the lemmas of §2.2 bounds the distance between corresponding points by r + δ + 10⁻³ d:
    - the lemma on linear correspondence, with h = r + δ (`linearChordFits`);
    - or the first lemma: D₀ ≤ π/(2√K) and Λ(min(D₀, D₁))/8 ≤ 10⁻³ d.
  - Every point of the chord is then within r + δ + 10⁻³ d of its corresponding point on E′.
  - The bound tends to 0 with the sub-arc, so the subdivision ends. At depth 40 it throws, which no test reaches.
- **Chords of round joins and caps** connect two points at distance r + δ from the vertex v. Take E = v, so
  Λ = k|C|² and D₀ = r + δ + |C|/2. `GeographicOffsets.arc` divides the arc further until both conditions hold.
  Beyond 4,096 segments it throws; at that number the chords are far below the bound.
- **Spokes**, from a vertex v to an offset point P at geodesic distance h₁ ≤ r + δ, are great elliptic arcs, and a
  great elliptic arc is longer than the geodesic between its ends.
  - Its length: the angle θ between the normals at v and P is at most κh₁ (§2.1), and the arc is at most ρθ long.
    So |C| ≤ ρκ h₁ = (a/b)³ h₁, which is 1.0101 h₁ on WGS 84.
  - With E = v, D₀ = (h₁ + |C|)/2 ≤ 1.006 h₁, and every point of the spoke is within h₁ + k(a/b)⁶h₁²/8 of v.
    ε covers that.
- **Steps along the normal.** Where a round join meets a shallower offset (§5), two points on one geodesic from v,
  at distances r − h and r, are joined. That edge is at most (a/b)³ h ≤ 0.11 d long, and lies within
  r + δ + k(0.11 d)²/8 of v.
- **Straight joins** connect the end offset of one arc to the start offset of the next, at a vertex on their common
  great ellipse. The two offsets differ only by the rounding of the two azimuths. The chord must pass the test of
  round chords; otherwise the curve goes through the vertex, as at an inside turn. On arcs as short as one ulp the
  test has never failed.
- **The shortcut** at an inside turn passes through the crossing point X of the two offset chords, so its edges are
  parts of those chords.

### 2.4 The region of a piece

This replaces an earlier argument that the distance to the arc of a piece has no interior maximum. That argument
was incomplete: two minimizing segments to different feet can meet at an angle, and three feet were not excluded.

**The sweep.** Let a piece be a closed chain P, written as an outer path γ(τ) followed by a base path e(τ) backwards,
τ ∈ [0, 1], with γ = e at both ends, and h(τ) = dist(e(τ), γ(τ)) < πb. The map

  Φ(τ, s) = the point at fraction s of the minimizing geodesic from e(τ) to γ(τ)

is continuous on the square, because the inverse exponential map is continuous within the injectivity radius. Its
boundary is P: γ at s = 1, e at s = 0, and a constant at τ = 0 and τ = 1. Call its image Z_P, the *region* of P.
Every point of Z_P lies within max h(τ) of a point of the base.

- **The quadrilateral of an arc E from a to b.**
  - The base stays at a while γ runs along the spoke to P₀. It then runs along E′, the great elliptic arcs between
    the mᵢ, while γ runs along the chords, with the correspondence of the lemma that accepted each chord. Then it
    stays at b while γ runs along the spoke from P₁.
  - The mᵢ are rounded, so the base is E′, not the closing edge E of the piece. The two differ by a loop between E
    and E′ that lies within 2·10⁻¹⁵ rad (13 nm) of E. That loop is contracted within that distance.
  - So the points of Z_P are within r + δ + max(10⁻³ d, k(a/b)⁶d²/8) of E′, by §2.3.
- **A join or cap at v.** The base stays at v. γ runs along the spoke to the end offset of one arc, through the
  join, and back along the spoke from the start offset of the next. Z_P lies within the same distance of v.
- **The circle around a point c.** The base stays at c, and γ runs around the ring. The sides τ = 0 and τ = 1 are
  the same geodesic, traversed both ways.
- **The shortcut at v.** Its chain is v, the end offset e_a of arc a, X, the start offset s_i of arc i. Let R_a and
  R_i be the quadrilaterals of the two arcs.
  - The shortcut is only taken if two more conditions hold:
    - the six vertices of R_a and R_i lie within a normal angle of acos(0.1) of v, from the unit vectors, which
      leaves ample room for their rounding (`GeographicOffsetCurve.near`);
    - both quadrilaterals turn left at all four vertices, by four exact orientations each
      (`GeographicOffsetCurve.convex`).
  - So both lie in the open hemisphere around v, and the gnomonic projection around v maps them to planar
    quadrilaterals with the same orientations. A planar quadrilateral that turns left four times is convex, so R_a
    and R_i are convex. They lie in the cap of radius acos(0.1) < π/2 − 0.1 around v, which is convex too.
  - Cut the chain along v–X into the triangles (v, e_a, X) and (v, X, s_i). R_a contains v, e_a and X, which lies on
    its chord, so it contains the first triangle. Likewise R_i contains the second. X is rounded, which adds another
    sliver.
  - The outside position y_a of the quadrilateral of arc a (below) is the antipode of the midpoint of an arc shorter
    than π/2 that ends at v. So it is at least π − π/4 − (π/2 − 0.1) = 0.88 rad from R_a. Hence R_a winds once around
    its interior relative to y_a, and by the lemma below that winding number is 0 outside Z_a. So R_a ⊂ Z_a, and
    likewise R_i ⊂ Z_i.
  - The outside position of the shortcut piece is −v, at least π/2 + 0.1 from R_a and R_i. So the winding numbers of
    the triangles relative to −v are 0 outside R_a and R_i. That of the shortcut piece, their sum, is 0 outside
    Z_a ∪ Z_i.
  - In the tests and the stress runs, the two conditions never refused a shortcut. A single chord fits only on an
    arc of at most about 0.11 b, and the spokes have a normal angle of at most 0.8 rad.

**Lemma (outside).** If x and y are not in Z_P, the winding number of P around x relative to y is 0.

*Proof.* Project S² ∖ {x} stereographically onto the plane. Φ is a singular disk there whose boundary is P, and
which does not contain y. So P is null-homotopic in the plane minus y, and its winding number around y is 0. That
winding number is the one around x relative to y, up to sign. The slivers are contracted within their own small
neighbourhoods in the same way. □

**The outside position.** `GeographicBuffer.PieceCounter` counts each piece relative to a position y_P outside its
region (`GeographicOffsetCurve.Piece.outside`). Its count at x is the sum of the counts of its parts at x, minus
that sum at y_P, which is the winding number of P around x relative to y_P (§4). By the lemma, it is 0 for every x
outside Z_P. y_P is:
- for a join, a cap or a circle: the antipode of the vertex v. Every point of Z_P has its normal within 0.8 rad of
  that of v (§2.1).
- for a quadrilateral: the antipode of a point w within 0.26 rad of the midpoint m of E. w is the normalised sum of
  the ends of E, or for an arc longer than 2.6 rad, where that sum is ill-conditioned, the point a quarter turn from
  a. Every point of E is within π/2 of m, so every point of Z_P is within π/2 + 0.8 rad of m. So y_P is at least
  π − π/2 − 0.8 − 0.26 = 0.51 rad from Z_P.
- for a shortcut: the antipode of v (above).

If y_P lies on an edge of one of its parts, it is moved by 10⁻⁶ rad, which keeps it outside the region.

In the tests and the stress runs of §6, y_P never lay in the cap of a part, so that sum at y_P was always 0. The
correction makes the statement independent of how the parts fall.

### 2.5 The depth of the result

The depth of the graph at x is

  D(x) = (number of input polygons that contain x) + sign(d) · Σ_P c_P(x) + Σ_groups [x in the union of the chunks],

with c_P the count of piece P. The reference position avoids every edge of every part (§4), so D is that at every
position off the curves.

- **d > 0.** If x is in the result and in no input polygon, some c_P(x) ≠ 0, or x is in a union of chunks, whose
  depths are sums over their own pieces. In both cases x lies in some Z_P or in a sliver.
- **The distance.** By §2.3–2.4, a point of Z_P is within r + δ + max(10⁻³ d, k(a/b)⁶d²/8) + 13 nm of the path. That
  is at most d − 7 nm, so the snap rounding keeps the result within d.
- **Simplification.** On a simplified path, an arc that replaced vertices off its great ellipse is offset by r − h,
  and lies within h of the part of the input it replaces (§5). So its region is still within r + δ + 10⁻³ d of the
  input.
- **d < 0.** A point of a polygon farther than |d| from its boundary lies in no Z_P, so D(x) is the number of
  polygons that contain it, at least 1.

**Rounding.** The constructed positions are rounded to longitude and latitude in degrees, and the snap rounding
moves the output edges by at most 7 nm. Both are within the 10⁻⁷ m of the margin.

**What the proof assumes.** The accuracy of GeographicLib's `Direct` (15 nm, measured by GeographicLib, not proven).
Everything else is derived above, or is exact.

**Remark (cost).** The k(|C|² + |E|²) term of the first lemma ignores that the geodesic curvatures of two nearly
parallel great ellipses almost cancel. On its own it forced sub-arcs of a few kilometres for distances of a few
metres: about 9 km for d = 10 m, 2.7 km for 1 m, and 270 m for 1 cm. The lemma on linear correspondence (§2.2) has no
such term. With it, chords of up to about 570 km fit at small distances, and a 10° square buffered by 1 mm has 41
positions instead of 65,569 (§6).

## 3. The offset curve

`GeographicOffsetCurve` ports `OffsetCurve`. Its decisions are exact on the normals:
- **The kind of turn** at a vertex comes from `EllipsoidPredicates.orientation`. A zero orientation is straight if
  the vertex lies on the arc between its neighbours (`onEdge`, or the neighbours are antipodal), and a reversal
  otherwise; at the ends of a line, a reversal is a cap.
- **The shortcut** at an inside turn passes through the crossing point of the offset chords (`EllipsoidConstructions
  .crossing`, rounded to longitude and latitude). It is taken only if:
  - both arcs have a single chord;
  - the chords cross;
  - each offset end lies in the other quadrilateral (four exact orientations);
  - the vertices of both quadrilaterals lie within a normal angle of acos(0.1) of the vertex, and both turn left at
    all four vertices (four exact orientations each), which the proof of §2.4 needs. No test has found a case where
    this refuses a shortcut.

  As in the plane, it is never taken at every vertex.
- **A straight vertex** is joined by the chord between the two offsets, if that chord passes the test of round
  chords; otherwise the curve goes through the vertex (§2.3).
- **Long spikes** are inside turns whose spoke is longer than 4 times an adjacent arc, or whose box meets more than 8
  arcs of the path. They are handled per chunk, as in the plane: the chunks of a group are united by the overlay,
  pairwise, level by level. This brings a 1,000-vertex noisy line from 1.7 s to 0.14 s.

**The azimuth of a great elliptic arc** at an end is that of the tangent n × N, where:
- N is the surface normal;
- n = (m_x/a², m_y/a², m_z/b²) is the normal of the plane of the section;
- m is the normal of the great circle of the normals, computed as u × (v − u) for accuracy.

The azimuth is measured in the local east/north frame. At a pole, the north is that of the meridian of the vertex's
longitude, as in GeographicLib.

**Styles on the ellipsoid**
- **Round:** offsets at r along azimuth + 90°. Arcs at azimuths decreasing (counterclockwise) in round(angle/quantum)
  equal steps, with Direct at distance r. A chord that cut off vertices is offset by r − h (§5). A join takes the
  larger offset distance of its two arcs, and steps out along the normal where the other one is less deep.
- **Mitre:** the position along the bisector azimuth at r/cos(β/2), where β is the turn, if that is at most
  min(limit · d, 9,000 km). Otherwise a cut perpendicular to the bisector at that distance, through the two
  positions Direct(c, azimuth at c ± 90°, w) with w = (r − L cos(β/2))/sin(β/2). If the bevel lies beyond the
  limit, a bevel.
- **Bevel:** the two offset ends.
- **Flat cap:** through the two offset ends.
- **Square cap:** from the vertex forward by r, then ±90° by r.
- **Points:** the circle of 4q positions at radius r. The square cap gives the square of the four positions north
  and south by r, then east and west by r.

## 4. The union by winding number on the sphere

**The planar argument.** A closed offset curve is the path plus the boundaries of its pieces, as chains:
- per arc, the quadrilateral (start, offset points, end);
- per vertex, the chain from the vertex through the positions of the curve there and back. At an inside turn that
  chain goes there and back, so it is 0 and is not recorded.

The curves enter the overlay graph as rings of one operand: a curve counts +1 per crossing for d > 0, and is
reversed for d < 0.

**On the sphere** a winding number is defined only up to a constant. So the graph needs the depth at its reference
position R:

  D(R) = (number of input polygons containing R) + sign(d) · Σ_pieces w_piece(R).

- **w_piece(R)** is the winding number of the piece at R, relative to a position y outside the region of the
  piece (§2.4), so that it is 0 outside that region. Each piece is cut into parts that provably lie in an open
  hemisphere (`GeographicBuffer.PieceCounter`):
  - An edge longer than a quarter turn gets a vertex at a quarter turn from its start, (a × b) × a, exactly
    rounded (`EllipsoidConstructions.quarter`). The sum of the endpoints would be ill-conditioned for an edge
    close to a half-turn.
  - A chain is accepted if every vertex makes an angle of less than π/2 − 10⁻⁹ with the centre c, the normalised
    sum of its vertices. An open hemisphere is convex for edges shorter than a half-turn, so the chain lies in
    the smallest cap around c that contains its vertices, and its winding number is 0 outside that cap.
  - Otherwise the chain is cut in two along the chord from its first vertex to a vertex near its middle. The two
    parts traverse the chord in opposite directions, so their winding numbers add up to that of the chain.
  - The winding number of a part at R is the number of signed crossings of the walk from −c to R (`Walks.crossing`,
    exact); it is not computed if R is outside the cap.
  - The count of the piece is the sum over its parts at R, minus that sum at y. The difference of the two sums is
    the winding number of the piece around R relative to y, however the parts fall. The second sum is 0 when y
    lies outside every cap, which it always has in the tests.
  - The inserted vertices are within 1.2·10⁻¹⁶ rad of their edge, and R is farther than that from every piece, so
    they do not change the count.

  At G9 the walk started at the antipode of the piece's first position, on the ground that every point of a piece
  is within 9,000 km of it. That fails for long arcs: the antipode of the start of a 170° arc is 1,100 km from its
  end, inside the quadrilateral for a larger distance.
- **Filtering.** At G9 a box tree of the pieces skipped those whose box does not contain R. The box was that of
  the boundary edges, which does not contain the interior of a large piece: for `POINT(90 0)`, d = 5,000 km and
  q = 16, R was inside the circle and outside its box, the piece was skipped, and every depth was one too low. The
  caps above replace that filter.
- **Where R lies.** R is chosen more than 10⁻¹³ rad from every curve and every edge of a part, the chords between
  parts included. That makes the walks well-defined, and lets the G6 homotopy argument carry D(R) to the snapped
  curves. Until R9 only the edges of the pieces were avoided. An R on a chord between two parts could then have
  been counted from different sides by the two parts.

**With chunks**, a group of spikes is replaced by the union of its chunks. Its contribution is the number of union
polygons that contain R, computed from the union's rings with `depthAt`. The unions themselves use the same rule:
- the sum of the chunk pieces for the first level;
- the sum of the two operands' polygon depths for the pairwise merges.

For d < 0 the path is the reversed ring, counted with −1: as a chain it is the ring again, so the polygon depth term
is unchanged.

## 5. Simplification

With round joins the input is first simplified with the tolerance h = simplify factor · |d|.
- **The test.** Let ψ = h/ρ, a normal angle. The exact Douglas–Peucker keeps a chord a–b, of normal angle L, if:
  1. L < π − 4ψ;
  2. every dropped vertex lies within ψ of the chord (`compareEdgeDistance`);
  3. no edge of the replaced part has a point farther than ψ from the great circle of the chord: its ends are
     within ψ, and so is an interior extremum of its height, if it has one (`SnapPredicates.chordExceeds`, the
     bulge test of G5 §6).

  Otherwise the farthest vertex is kept and the two halves are tried.
- **Why the edges are tested.** In the plane, vertices within h of a segment have the path between them within h,
  because the band around a segment is convex. The band around a great circle is not (G5 §3). Two vertices 9 m
  from the equator and 179.6° apart are joined by an arc that is 2.5 km from it in the middle. At G9 only the
  vertices were tested, and such a bulge was dropped.
- **The bound, in both directions.** Use the azimuth t and height along the chord (G5 §2).
  - A dropped vertex within ψ of the chord has its azimuth in [−ψ, L + ψ]. The azimuth along a great arc shorter
    than π changes monotonically, by less than π. By (1) the range [−ψ, L + ψ] is shorter than π, so every edge
    of the replaced part keeps its azimuth in that range: it does not go round the other side.
  - A point of the replaced part with azimuth in [0, L] is at its height from the chord, at most ψ by (3). Where
    an edge leaves that range, at azimuth 0 say, it passes within ψ of a; its end beyond is within ψ of a by
    (2); and the cap of radius ψ around a is convex. So every point of the replaced part is within ψ of the
    chord.
  - The replaced part is a continuous path from a to b, so it passes every azimuth in [0, L], at a height of at
    most ψ. So every point of the chord is within ψ of the replaced part.
  - A normal angle ψ is at most a distance ρψ = h on the surface.
- **Chords that cut off vertices.** A chord that cut off a vertex off its great ellipse, on either side (by an exact
  orientation), is offset by r − h. Its points lie within h of the part it replaces, so its region lies within
  r + δ + 10⁻³ d of the input (§2.5). Chords whose dropped vertices all lie on their great ellipse keep r.
  - The plane is less strict: it keeps d where all dropped vertices lie on the side of the buffer. The argument
    there is that the dropped part lies between the chord and its offset, so the normal through each point of the
    chord meets it. On the ellipsoid that needs a separation property: the geodesic from a point of the chord to
    its offset point must not come back across the great ellipse of the chord. That property is not proven, so
    the buffer side is treated as the far side.
  - The result is then up to h smaller where vertices were dropped on the buffer side: 0.2 to 0.4 % of the area on
    dense smooth input with the default h = 0.01 d. The coverage of §1 assumed 2h already, so it is unchanged.
  - The joins between two such chords are at r − h too (§3). Otherwise the curve would step out to r and back at
    every kept vertex, which doubled the number of vertices of a smooth buffer.
- **Validity.** The simplified polygons must be valid: per polygon for d > 0, all together for d < 0, checked with
  `GeographicValidity`. As a guard, each simplified ring must bound the same side as its ring: the areas of the two
  must differ by at most 4 · perimeter · h. Otherwise the input is used as it is.

## 6. Verification

**`GeographicBufferTest`** (26 tests)
- Point buffers from 1 m to 5,000 km lie inside the geodesic circle, against a 4,096-vertex GeographicLib polygon,
  within 1 % of its area.
- The pole and the antimeridian; flat and square caps of points.
- Every join and cap on a line; the mitre corner.
- Self-crossing and closed lines.
- Lines across the antimeridian and near a pole.
- Edges of thousands of kilometres with d up to 3,000 km.
- A dense noisy line with long spikes, for simplify factors 0, 0.01 and 0.1.
- A polygon with a hole: grown, eroded, and the hole closing.
- Erosion of a square until it vanishes, and of an L shape.
- d = 0 as the union of the polygons; a collection united before erosion; a polygon larger than a hemisphere.
- The sphere model; arguments, empty input and the API.
- The proof of §2:
  - every point of an offset chord lies within r + 10⁻³ d of its arc, and every point of a spoke within
    r + k(a/b)⁶d²/8 of its vertex. This covers 150 random arcs from 1 µm to 19,000 km with d from 1 µm to
    4,000 km, on both models. Making the fit test ten times too lax fails it.
  - Long chords at small distances: 60 arcs of 10 km to 10,000 km, with d from 1 mm to 1 km, on both models. Every
    point of a chord lies within r + 10⁻³ d of its arc and no closer than r, and there is at most one chord per
    250 km. Making the lemma on linear correspondence ten times too lax, or leaving out its factor cos θ, fails both
    chord tests.
  - Spokes are at most (a/b)³ times the distance long (2,000 random spokes).
  - The vertices of the result, and the midpoints of its edges, lie within d of the input, also with
    simplification, for d up to 5,000 km.
  - The distance limit on a sphere of the size of the moon, and a prolate ellipsoid.

**The oracle.** The containment and coverage of §1 are checked on samples, with the certified distance of G7
(`GeographicDistance`) and exact point location.

**Scratch stress.** 10,500 random cases, each checked on 30 samples, half of them within 2 % of d:
- random stars with holes, random-walk lines, closed lines and multipoints, plus dense noisy lines and rings of 50
  to 300 vertices;
- d from 10 m to 3,160 km, of both signs;
- q from 1 to 8, all joins and caps, random simplify factors, both earth models.

The only points outside the stated bounds were the mitre joins of erosions, which remove more than d by definition.

**Scratch stress for R9.** Two runs of 20,000 random cases with round joins, each checked on 30 samples (half
within 2 % of d). The second run also checked up to 40 vertices of each result against the certified distance.
- The inputs were stars with and without holes, random-walk and closed lines, lines with edges of up to 179°,
  dense noisy lines, multipoints, and lines with arcs of nanometres between normal arcs.
- d ran from 10 m to 3,160 km, of both signs for polygons, with q from 1 to 8, simplify factors from 0 to 0.1, and
  both models.
- Results: no violation and no exception. Of 2.2 million pieces, none had its outside position in the cap of a
  part. No shortcut was refused by the conditions of §2.4: 0 of 26,000 candidates in a third run of 10,000 cases. No
  straight join went through its vertex. Straight joins on
  arcs of one ulp, on a meridian and on the equator, did not either.

**Scratch stress for the lemma on linear correspondence.**
- **Runs:**
  - two runs of 3,000 random cases with d from 1 mm to 100 m, on geometries 0.5° to 15.5° across, so with chords of
    up to 570 km;
  - one run of 3,000 cases of the mix above.
- **Checks per case:**
  - 60 samples, a third of them around points of the input edges, where long chords bulge most;
  - up to 40 vertices of the result, and 20 points on its edges.
- **Results:** no violation and no exception in 8,932 cases, with 535,920 samples.

**Long edges at small distances**, best of 5 runs, with the first lemma alone and with both:

| Input | d | Positions, first lemma | Positions, both | Time, first lemma | Time, both |
|---|---|---|---|---|---|
| line of 950 km | 10 m | 289 | 37 | 0.52 ms | 0.31 ms |
| | 1 m | 1,057 | 37 | 5.3 ms | 0.27 ms |
| | 1 cm | 8,225 | 37 | 38 ms | 0.28 ms |
| | 1 mm | 32,801 | 37 | 162 ms | 0.24 ms |
| square of 10°, edges of 1,100 km | 10 m | 929 | 41 | 1.8 ms | 0.30 ms |
| | 1 m | 2,081 | 41 | 5.9 ms | 0.28 ms |
| | 1 cm | 16,417 | 41 | 47 ms | 0.27 ms |
| | 1 mm | 65,569 | 41 | 190 ms | 0.26 ms |

The planar `Buffer` of a square with edges of 1,100 km gives 37 positions in 0.16 to 0.34 ms.

**Performance**, against the planar `Buffer` on the same shapes in metres (best of 5 runs after warm-up, the lower
of two runs, 23 December 2026). The column "Before" is the code just before the integer products of sums, and the
column "G8" the commit of G8, both built and measured again on the same day; G8 agrees with the figures measured
then. The lines run along the 50° parallel with 10 m spacing and a 200 m wave; the
noise is 5 m for the lines and 20 m for the ring, whose radius is 5 km with a 30 % wave of 7 periods.

| Input | Geographic | Before | G8 | Planar |
|---|---|---|---|---|
| point, d 1 km | 0.62 ms | 0.59 ms | 0.60 ms | 0.22 ms |
| 1k-vertex line, 10 m spacing, d 100 m | 3.6 ms | 3.9 ms | 4.3 ms | 1.3 ms |
| 1k-vertex noisy line, d 1 km | 24 ms | 53 ms | 35 ms | 11 ms |
| the same, no simplification | 96 ms | 212 ms | 125 ms | 30 ms |
| 10k-vertex noisy line, d 1 km | 251 ms | 657 ms | 381 ms | 84 ms |
| the same, no simplification | 1.04 s | 2.36 s | 1.38 s | 0.33 s |
| 2k-vertex noisy ring, d 1 km | 95 ms | 138 ms | 117 ms | 31 ms |
| 2k-vertex noisy ring, d −500 m | 97 ms | 170 ms | 128 ms | 33 ms |

The point and the smooth line cost about 3× the planar buffer, as at G8. Noisy input costs 2–3.2×, against
3.2–4.5× at G8, and 4.5–8× just before:
- The slowdown came with positions as exact products of their factors (G12, commit 6217d38). Just before it, the
  1k-vertex noisy line took 32 ms; with it, 63 ms. Later changes brought it to 53 ms.
- In a profile of the 1k-vertex noisy line without simplification, 69 % of the time went to exact arithmetic, in
  the exact stage of two predicates of the snap rounder: `envelopeOrientation` in the hull scan and
  `compareFootDistances` in the test of hot regions. Their interval filters do not decide on about 2 % of the calls
  on the offset curves of noisy lines, which have many vertices close together; the signs are never zero. That
  share is the same as before G12, but each exact evaluation took about 7× as long: 420 µs against 56 µs, and
  116 µs against 17 µs.
- The time went to the squarings of `RootSigns`, which multiply sums of products of up to six factors. Since G12
  these sums have 5 to 27 partial sums on average, and `Summation` multiplied two sums as all products of pairs
  of partial sums, each added to the result. In the envelope test the products have 36 to 55 partial sums on
  average (68 at most), so the last squaring takes about 3,000 error-free products, each added to a sum of about 50
  partial sums.
- `Summation` now multiplies two sums as the integer product of their exact values, unless both are single
  doubles. The values are exact as before, so the predicates are unchanged; only the cost is. The two exact
  stages now take about 6.5 µs and 4.5 µs, less than before G12. The overlay with many crossings gains a tenth
  ([`geographic-overlay.md`](geographic-overlay.md), §9); relate does not change.

**Performance at steady state** (later on 23 December 2026). Each case is repeated for 8 s in its own JVM, and the
best run counts. The table above, with three runs of warm-up, timed the small cases before the JIT had compiled
them: the point took 0.6 ms there and 0.02 ms here, the smooth line 3.6 ms and 1.2 ms, and the planar buffer 0.22 ms
and 1.3 ms against 0.01 ms and 0.13 ms. "Before" is the code before the changes below, measured the same way.

| Input | Geographic | Before | Planar | Ratio |
|---|---|---|---|---|
| point, d 1 km | 0.02 ms | 0.02 ms | 0.01 ms | 2 |
| 1k-vertex line, 10 m spacing, d 100 m | 0.68 ms | 1.22 ms | 0.13 ms | 5.2 |
| 1k-vertex noisy line, d 1 km | 13.4 ms | 20.8 ms | 7.1 ms | 1.9 |
| the same, no simplification | 60 ms | 89 ms | 28 ms | 2.1 |
| 10k-vertex noisy line, d 1 km | 161 ms | 241 ms | 81 ms | 2.0 |
| the same, no simplification | 0.70 s | 1.02 s | 0.33 s | 2.1 |
| 2k-vertex noisy ring, d 1 km | 60 ms | 91 ms | 30 ms | 2.0 |
| 2k-vertex noisy ring, d −500 m | 63 ms | 91 ms | 31 ms | 2.0 |

In a profile of the unsimplified 1k-vertex noisy line, 77 % of the time went to the snap rounding: the search for
crossings and the check of the output, each a self-join of the box tree with `edgeIntersection` on every pair, 36 %;
the envelope orientations and foot distances of the hot test, 21 %, almost all in their interval filters; and the
box queries of the sites, 8 %. The changes, none of which changes a result:
- **Pairs with a common vertex** (most pairs are consecutive edges) are not classified in the search for crossings,
  as they cannot cross, and the check settles them with one orientation (`geographic-snap-rounding.md` §10).
- **The join of two nodes** of the box tree tests only the children of each that meet the box of the other
  (`geographic-relate.md` §5).
- **Static filters** for the envelope orientation and the foot distances, with proven bounds, decide 98 % of the
  calls; on average they take 150 ns and 115 ns instead of 1.1 µs and 0.6 µs (`geographic-kernel.md` §3.5).
  `Interval.mul` takes two corners where it took four.
- **The orientation** gets a second stage with the normal of the first two vectors, which decides short edges that
  the filter leaves (`geographic-kernel.md` §3.1).
- **The simplification** computed the distances from every vertex to both ends of the chord, where the distance
  to the arc only needs them outside its lune, and found the farthest vertex twice for each range. The smooth line
  spent half its time there.

The results of 3,000 random buffers of lines and rings, overlays of buffers, relates and validity checks are the same
to the bit as before. `isValid` of a 100,000-vertex polygon went from 65 to 55 ms, and the overlays of
`geographic-overlay.md` §9 gained up to a tenth.

**What is left.** In the unsimplified 1k-vertex noisy line, now 60 ms:
- the exact crossing construction, 8 %: 4,100 crossings at about 1.2 µs each, mostly the two exact determinants;
- the exact orientations of the check, 5 %: consecutive edges of the output, collinear to within the snap radius
  (heights of 10⁻¹⁵ to 10⁻¹⁸ rad), which no double precision filter decides;
- the box joins and queries, about 20 %, and the labelling of the overlay, 13 %.

The smooth line, at 5× the planar buffer, spends 16–20 % in the same crossing construction, at the inside joins of
the offset curve, 22 % in the simplification, and 13 % in the offset points (`Direct`). A proposal for the first two
items is in [`geographic-crossing-proposal.md`](geographic-crossing-proposal.md): the check settles consecutive edges
by the sign of (x × u)·(x × w), without new arithmetic, and the crossing gets a double-double stage whose correct
rounding is certified. A prototype made the noisy buffers 15–19 % faster and the smooth line 21 %, with the same
results. It is not implemented, to keep the kernel simpler.
