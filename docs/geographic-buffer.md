# Geographic buffer

*Design note for phase G8 of [`geographic-operations.md`](geographic-operations.md), 3 December 2026. Status:
implemented. Corrected 21 December 2026: the containment proof has open steps, which are marked (§2, item R9 of
the plan); the defects of §1 are fixed in G11.*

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
- A buffer that is the whole ellipsoid throws, as in G6.
- The CRS must be in degrees, as for the other topological operations.

**The styles** are those of `BufferParameters`: segments per quadrant q, round, flat or square caps, round, mitre or
bevel joins, the mitre limit, and the simplify factor. Their ellipsoidal definitions are in §3.

**Guarantees**

| | Statement | Status |
|---|---|---|
| Containment | with round joins and caps, every point of the result lies within distance d of the geometry; for d < 0, every point of the result lies in a polygon at distance at least d_in from its boundary | derived (§2), with open proof steps; up to GeographicLib's 15 nm, which the margin covers |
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

### 2.1 The margin

The pieces are built at the distance r = d − ε, with ε = max(10⁻³ d, k d²/8) + 10⁻⁷ m + 10⁻¹⁵ d.
- **k** is the largest geodesic curvature of a great ellipse: k ≤ e²/(2√(1 − e²))/(a(1 − e²)) ≈ 5.3·10⁻¹⁰ m⁻¹
  (`geographic-measures.md` §3.1). It is 0 on the sphere.
- **10⁻⁷ m** covers GeographicLib (15 nm), the rounding of constructed positions to longitude and latitude, and the
  snap rounding (κρ ≤ 7 nm).

**The allowance for chords** is 10⁻³ d. The constants also use:
- K = 1/b², the largest Gaussian curvature of the ellipsoid (at the equator);
- ρ = a²/b, an upper bound of the length of a great elliptic arc per radian of the angle between its normals.

### 2.2 Lemma (corresponding points)

Let:
- C be a great elliptic arc (a *chord*) of length |C|, and E a great elliptic arc of length |E|. E may be a single
  point, with |E| = 0.
- γ(t) and e(t), t ∈ [0, 1], be their points parametrized proportionally to arc length;
- h(t) be the geodesic distance from γ(t) to e(t).

If h ≤ d on [0, 1], with d ≤ 5,000 km, then

  h(t) ≤ max(h(0), h(1)) + Λ/8,  with  Λ = 2 |C| |E| √K tan(√K d/2) + k (|C|² + |E|²).

**Proof.**
1. **Smoothness.** For h below the distance to the cut locus (about πb²/a ≈ 19,900 km on WGS 84), the minimizing
   geodesic from γ(t) to e(t) is unique and depends smoothly on t. So h is smooth, and h″ is the second variation
   of length:

   h″ = ∫₀^h (|J′|² − K |J|²) ds + ⟨γ″, T⟩ − ⟨e″, T⟩.

   Here J is the perpendicular part of the Jacobi field with end values p (the perpendicular component of γ′) and
   q (that of e′), and T is the unit tangent of the geodesic at its ends.
2. **The integral** is at least its value with K replaced by its maximum. By the comparison of index forms, that is
   at least the minimum over fields with the same end values on the sphere of curvature K, namely the Jacobi field
   there:

   (√K / sin(√K h)) · ((p² + q²) cos(√K h) − 2pq) ≥ −2|p||q| √K tan(√K h/2) ≥ −2 |C| |E| √K tan(√K d/2).

   The middle inequality is (p² + q²)c − 2pq ≥ −2|pq|(1 − c) for c = cos(√K h) ≥ 0.
3. **The end terms.** The curves are parametrized proportionally to arc length, so their accelerations are their
   normal curvature, which is perpendicular to the surface and to T, plus their geodesic curvature (≤ k) times the
   squared speed. So |⟨γ″, T⟩| ≤ k|C|², and the same holds for e.
4. **Conclusion.** Hence h″ ≥ −Λ, so h(t) ≤ (1 − t) h(0) + t h(1) + Λ t(1 − t)/2. □

Notes on the proof:
- The boundary terms have these signs for the geodesic from e(t) to γ(t).
- The last inequality of step 2 needs c = cos(√K h) ≥ 0, that is, h ≤ π/(2√K), about 9,985 km.
- h can have a corner where it is 0. The estimate of step 4 is applied on the intervals where h > 0, with the
  value 0 at their ends.

**Open: the assumption h ≤ d.** An earlier version of this note derived it by continuity: "h starts at most r, and
where the bound applies it stays at most r + Λ/8 < d". That is circular. The bound of the lemma on [0, t₀] needs
the value at t₀, and at a first exit that value is d. A lower bound on h″ where h ≤ d does not stop h from
leaving through d and returning.
- A sufficient replacement: by the triangle inequality, h(t) ≤ D = max(h(0), h(1)) + (|C| + |E|)/2. Require D
  below the limits of step 1 and step 2, apply the lemma with D in place of d, and subdivide until Λ(D)/8 is
  within the allowance.
- This changes the acceptance test of `GeographicOffsets.offset`, and is not implemented (R9 of the plan). The
  tests of §6 have found no violation.

### 2.3 Application to the pieces

**Offset chords.** The quadrilateral of an arc E has offset points P₀ = Direct(E(0), azimuth + 90°, r) and
P₁ = Direct(E(1), …).
- The arc is subdivided at the points of E with fractions tᵢ of the normal angle, with offset points in between,
  until each chord satisfies Λ/8 ≤ 10⁻³ d (`GeographicOffsets.offset`).
- |E| ≤ ρ · angle and |C| ≤ ρ · angle are computed from the constructed points.
- By the lemma with e(t) on the sub-arc, every point of a chord is within r + 10⁻³ d ≤ d of E.

**The chords of round joins and caps** connect two points at distance r from the vertex v. Take E = v, so
Λ = k|C|². The arc is divided further if k|C|²/8 exceeds the allowance (`GeographicOffsets.arc`); this never happens
for d ≤ 5,000 km with q ≥ 1.

**The spokes**, from a vertex to its offset point, are great elliptic arcs of length at most about r. Take E = v
again: their points are within r + k d²/8 ≤ d.

**The interior (open steps).** The distance f to the arc E of a piece has no local maximum within the distances of
interest. This argument is incomplete (R9): two minimizing segments to different feet can meet at an angle, and
the statement about one perpendicular geodesic does not exclude three feet. It needs a convexity or uniqueness
result on a neighbourhood of the piece. The spokes also need an upper bound on their length: a great elliptic arc
is longer than the geodesic between its ends.
- A local maximum needs feet on E in directions that do not lie in an open half-plane at the point: two opposite
  directions, or three.
- A geodesic that leaves E perpendicularly, or at an endpoint away from E, does not come back to E within about
  πb²/a ≈ 19,900 km. With |d| ≤ 5,000 km and sub-arcs of at most about 600 km, such feet do not exist.
- So the maximum of f over a piece lies on its boundary, which is within d.

**Rounding.** The constructed positions are rounded to longitude and latitude in degrees, and the snap rounding
moves the output edges by at most 7 nm. Both are within the 10⁻⁷ m of the margin.

**Remark (cost).** The k(|C|² + |E|²) term ignores that the geodesic curvatures of two nearly parallel great ellipses
almost cancel. It forces sub-arcs of a few kilometres for distances of a few metres (for example about 9 km for
d = 10 m). A sharper bound on the difference of the curvatures would remove that subdivision. Correctness does not
depend on it.

## 3. The offset curve

`GeographicOffsetCurve` ports `OffsetCurve`. Its decisions are exact on the normals:
- **The kind of turn** at a vertex comes from `EllipsoidPredicates.orientation`. A zero orientation is straight if
  the vertex lies on the arc between its neighbours (`onEdge`, or the neighbours are antipodal), and a reversal
  otherwise; at the ends of a line, a reversal is a cap.
- **The shortcut** at an inside turn passes through the crossing point of the offset chords (`EllipsoidConstructions
  .crossing`, rounded to longitude and latitude). It is taken only if:
  - both arcs have a single chord;
  - the chords cross;
  - each offset end lies in the other quadrilateral (four exact orientations).

  As in the plane, it is never taken at every vertex.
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
  equal steps, with Direct at distance r. A chord that cut off vertices on the far side is offset by r − h, and the
  arc steps out along the normal, as in the plane.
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

- **w_piece(R)** is the winding number of the piece at R, which must be 0 outside the piece. Each piece is cut
  into parts that provably lie in an open hemisphere (`GeographicBuffer.PieceCounter`):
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
  - The inserted vertices are within 1.2·10⁻¹⁶ rad of their edge, and R is farther than that from every piece, so
    they do not change the count.

  At G9 the walk started at the antipode of the piece's first position, on the ground that every point of a piece
  is within 9,000 km of it. That fails for long arcs: the antipode of the start of a 170° arc is 1,100 km from its
  end, inside the quadrilateral for a larger distance.
- **Filtering.** At G9 a box tree of the pieces skipped those whose box does not contain R. The box was that of
  the boundary edges, which does not contain the interior of a large piece: for `POINT(90 0)`, d = 5,000 km and
  q = 16, R was inside the circle and outside its box, the piece was skipped, and every depth was one too low. The
  caps above replace that filter.
- **Where R lies.** R is chosen more than 10⁻¹³ rad from every curve and every piece edge. That makes the walks
  well-defined, and lets the G6 homotopy argument carry D(R) to the snapped curves.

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
- **Far-side chords.** A chord that cut off vertices on the side away from the buffer (by an exact orientation) is
  offset by r − h, as in the plane.
- **Validity.** The simplified polygons must be valid: per polygon for d > 0, all together for d < 0, checked with
  `GeographicValidity`. As a guard, each simplified ring must bound the same side as its ring: the areas of the two
  must differ by at most 4 · perimeter · h. Otherwise the input is used as it is.

## 6. Verification

**`GeographicBufferTest`** (21 tests)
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

**The oracle.** The containment and coverage of §1 are checked on samples, with the certified distance of G7
(`GeographicDistance`) and exact point location.

**Scratch stress.** 10,500 random cases, each checked on 30 samples, half of them within 2 % of d:
- random stars with holes, random-walk lines, closed lines and multipoints, plus dense noisy lines and rings of 50
  to 300 vertices;
- d from 10 m to 3,160 km, of both signs;
- q from 1 to 8, all joins and caps, random simplify factors, both earth models.

The only points outside the stated bounds were the mitre joins of erosions, which remove more than d by definition.

**Performance**, after warm up, against the planar `Buffer` on the same shapes in metres:

| Input | Geographic | Planar |
|---|---|---|
| point, d 1 km | 0.70 ms | 0.26 ms |
| 1k-vertex line, 10 m spacing, d 100 m | 4.8 ms | 1.5 ms |
| 1k-vertex noisy line, d 1 km | 37 ms | 13 ms |
| the same, no simplification | 126 ms | 38 ms |
| 10k-vertex noisy line, d 1 km | 383 ms | 107 ms |
| the same, no simplification | 1.39 s | 0.41 s |
| 2k-vertex noisy ring, d 1 km | 117 ms | 35 ms |
| 2k-vertex noisy ring, d −500 m | 128 ms | 38 ms |

That is about 3× the planar buffer, the same ratio as the overlay.
