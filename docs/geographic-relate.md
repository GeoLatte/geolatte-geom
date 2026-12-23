# Geographic relate and validity

*Design note for phase G4 of [`geographic-operations.md`](geographic-operations.md), 2 December 2026. Timings
measured again on 23 December 2026 (§9). Also on 23 December 2026: the rings of one polygon are no longer tested
against each other (§5, step 1), and the nodes along a segment are sorted by keys (step 2), which brings relate of
large polygons from 22× to 3× the planar engine.*

This note covers the exact topological operations on geographic geometries: point location, the DE-9IM relate
engine and the named predicates, validity, simplicity and boundary, and the PostGIS orientation helper. All
decisions use the predicates of the ellipsoid kernel ([`geographic-kernel.md`](geographic-kernel.md)). No new
coordinates are constructed, except a rounded crossing point to report where a problem is.

| Class | Package `org.geolatte.geom.cga.geographic` | Content |
|---|---|---|
| `GeographicRelate` | public | `relate`, matrix patterns, the named predicates |
| `GeographicValidity` | public | `isValid`, the problem and its location |
| `GeographicSimplicity` | public | `isSimple` |
| `GeographicBoundary` | public | the boundary, with the Mod-2 rule on exact positions |
| `PostGisOrientation` | public, shared | orients rings as PostGIS `geography` reads them |
| `GeographicRelateComputer` | internal | the relate graph, labelling and matrix |
| `GeographicElements`, `EdgeContacts`, `Walks`, `BoxTree`, `Frame.forTopology` | internal | elements as normals, contacts between edges, walks, the 3D index, the degree check |

`DefaultGeographicGeometryOperations` exposes these operations. The interface also has default methods for `reverse`
and `fromPostGisOrientation`.

## 1. Conventions

- **Edges** are great elliptic arcs. In the space of normals they are great circle arcs, and every predicate is
  exact (D1, D2).
- **Positions are the same** if their normals have the same direction: the poles at any longitude, and the longitudes
  −180 and 180. Consecutive positions that are antipodal do not define an edge. They throw an
  `IllegalArgumentException`, or make `isValid` report `ANTIPODAL_EDGE`.
- **Orientation rule (D3).** The interior of a polygon lies to the left of each of its rings: the exterior ring is
  counterclockwise and the holes are clockwise, seen from outside the ellipsoid. A polygon may be larger than a
  hemisphere, and reversing a single ring gives the complement.
- **Units.** Topology requires a CRS in degrees (`Frame.forTopology`). Converting another unit would move the
  vertices.
- **Union semantics,** as in the planar engine: a geometry is the union of its elements, and line boundaries follow
  the Mod-2 rule.

## 2. Depth

Let L(r) be the open region to the left of ring r, with indicator ℓ_r. For a valid polygon P with exterior ring S and
holes h₁ … h_{k−1}, the regions to the right of the holes are disjoint and lie in L(S). Hence

  1_P = ℓ_S − Σ_h (1 − ℓ_h) = Σ_{rings} ℓ_r − (k − 1)

away from the rings. A polygon's depth is therefore a sum of per-ring indicators and a constant. It changes by ±1
where a walk crosses a ring, whatever the orientation or size of the polygon. The depth of a geometry is the sum
over its polygons, so it counts overlapping elements of a collection more than once. Under union semantics, a point
lies in the interior if its depth is > 0.

Every ring edge has delta +1: the region on its left is the deeper one. This holds for exterior rings and holes
alike, which is what makes the orientation rule convenient.

## 3. Walks

A walk from u to v (not the same position, not antipodal) follows the arc u→v, shifted infinitesimally to its right
and shortened infinitesimally at both ends. The shifted path passes through no vertex, so it crosses ring edges
transversally. For a ring edge a→b, `Walks.crossing` decides exactly whether the path crosses it:
- **Sides:** with an orientation of 0 counted as left, the endpoints must lie on different sides of the arc u→v.
- **The meeting point X** must lie strictly inside the arc (X ≠ u, v). If an endpoint has orientation 0, X is that
  endpoint, and `onEdge` and `samePosition` decide. Otherwise X is a proper crossing, and `edgeIntersection` decides
  (`CROSSING`).

An edge from the walk's left to its right has the region L(r) ahead, so the walk enters it (+1). An edge from right
to left contributes −1. Edges that are collinear with the walk are never crossed: the shifted path runs beside them.

**Where a walk starts and ends.** Shortening the path makes it start just after u. If u is a vertex where rings meet,
the walk starts in the sector at u that contains d⁻: the direction toward v, rotated infinitesimally clockwise.
Symmetrically, it ends in the sector at v that contains d⁺, the direction toward u rotated counterclockwise.
`Walks.sector` finds these sectors with `compareDirections` among the sorted ends at the node.

**Indicator of one ring.** `leftOf(ring, p)` is computed for a p off the ring. Take the first vertex w of the ring that
is not antipodal to p (at most one of three distinct vertices is). The walk starts in L(r) if d⁻ toward p lies in the
interior wedge at w: counterclockwise from the direction of the next vertex to that of the previous one
(`Walks.inside`, with `cyclicLessOrEqual`). It ends with the sum of the crossings along w→p added.

## 4. Reference positions

Each operand has a reference position p₁: a pseudo-random position (a fixed seed, so results are reproducible) that
lies on none of its rings. Its depth is Σ_P (Σ ℓ_r(p₁) − (k_P − 1)). A second reference p₂, different from p₁ and
not antipodal to it, gets its depth from the walk p₁→p₂. A component whose start vertex is antipodal to p₁ is reached
from p₂ instead.

The reference is only used when a connected component of the relate graph is not reachable from an earlier one
(§5). In most geometries it is used once per operand.

## 5. The relate engine

`GeographicRelateComputer` builds one graph for both operands:

1. **Contacts.** A 3D box tree (`BoxTree`, on normals, with Hilbert order on the cube faces) is joined with itself
   for each operand (A×A, B×B) and with the other (A×B). Each pair is classified with `edgeIntersection`. Consecutive
   segments of a chain only count when they overlap.
   - **The join** of two nodes tests only the children of each that meet the box of the other, against each
     other; it reports the same pairs in the same order as testing all pairs of children (since 23 December 2026).
   - **Edge boxes** are padded by the sagitta bound chord²/4. An arc can bulge beyond its endpoints, toward a pole
     or across the antimeridian, and the padding covers that.
   - **The rings of one polygon are not tested against each other,** as in the planar engine. Their segments form
     a group in the tree, and the self-join skips pairs within a group, a whole pair of nodes at a time when all
     items below them are in the group. For a single polygon the self-join does nothing. This relies on the
     polygons being valid, which relate and the overlay require: each ring is simple, and two rings meet at most in
     single points where they do not cross. Two arcs of different great ellipses that share a point inside both
     cross there, so such a point is a vertex of one of the rings. For invalid polygons the matrix is undefined, as
     in the planar engine: crossings of two rings of one polygon, or of a ring with itself, are not found.
   - **Closing step.** Every node must be a node of every chain through it: the stars and the walks of the
     labelling rely on it. The contacts still give this for every node, except a node at a vertex of a ring R where
     another ring of the polygon of R passes. For a node at a vertex of a chain C that is not such a ring, every
     ring through it met C. For a crossing of segments of chains C and D, which are not both rings of one polygon
     (they were tested), say C is not a ring of P: then every ring of P through the crossing met C, and its node
     merges with this one along C (step 2). So `closeRings` looks up, for each node at a vertex of a ring of a
     polygon with more than one ring, the other rings of that polygon at that position, as a contact would have.
     It only makes nodes at positions it looks up, so one pass suffices.
2. **Nodes.** These are vertices, crossing points and isolated points. They are merged with union-find:
   - positions that are the same position;
   - incidences on one segment that compare equal with `compareAlong`. Crossings are ordered without being
     constructed (kernel §2.4), so three edges that cross at one point merge into one node. The incidences of a
     segment are sorted by keys that enclose a function of their place along it (`EdgeOrder`, kernel §2.4); only
     runs of overlapping keys, among them all incidences at one place, are compared exactly.
3. **Edges.** Each chain is cut at its nodes. Shared pieces of overlapping segments are keyed by their pair of nodes
   and carry the line and ring deltas of both operands.
4. **Stars.** The ends at a node are sorted counterclockwise, depending on the node:
   - **a vertex:** `compareDirections`;
   - **a crossing point,** which has no vertex: `compareDirectionsAtCrossing` (kernel §2.6). When exactly two edges
     cross, the order is known from the crossing sign alone.
5. **Labelling.** The vertex nodes are visited in Hilbert order of their (lon, lat). Each new component is labelled
   by a walk from the start vertex of the previous component, which keeps the walks short. If that vertex is
   antipodal to the new one, the walk starts from a reference. From there, depths propagate around the stars and
   along the edges, as in the planar engine: around a node, each end changes the depth of the sector after it by its
   delta.
6. **Matrix.**
   - **Nodes** go into the boundary/interior entries, as in the planar engine.
   - **Edges** go into the entries of dimension 1, with the faces on both sides.
   - **Faces** give the entries of dimension 2. If there are no edges at all, E/E is 2: the sphere minus finitely
     many points.

**The arrangement is a structure of its own** (G14). Steps 1 to 5 are `GeographicRelateComputer.arrange`. It
returns the canonical nodes, each with its sorted star, and the edges, each with the depths of both operands on its
two sides. The matrix (step 6) reads this structure, and so does the selection of an overlay
(`GeographicSelection`, `geographic-overlay.md` §2). For the overlay each edge also keeps its **source**: the chain
that it follows, the segments in which it starts and ends, and whether each end is the vertex of that segment or a
node in its interior. An edge can span several segments, through vertices that are not nodes, and the source says
which. The matrix does not need sources and does not build them.

The planar engine has a property that does not hold here: there is no unbounded face. Instead, the exterior of every
operand is located by depth like any other face. This makes complements, hemispheres and polygons around a pole
ordinary cases.

## 6. Validity

`GeographicValidity` checks the rules listed in its Javadoc. The interesting part is the nesting of rings.

1. **Coordinates and rings:**
   - finite coordinates, with latitudes in [−90, 90];
   - closed rings;
   - at least three distinct positions per ring (two per line string);
   - no antipodal consecutive positions.
2. **Contacts.** These come from the box tree over all rings:
   - a contact of a ring with itself that is not a shared vertex of consecutive edges: `RING_SELF_INTERSECTION`;
   - a crossing or overlap of two rings: `SELF_INTERSECTION`.
   - **Touch sites** are the remaining contacts between rings. Their vertices are grouped with union-find, and
     vertices of one ring that lie inside an edge of another are added to the group.
3. **No crossing at a touch site.** The rays of the rings around the site are sorted. Each ring must contribute two
   of them, and the rays must form nested pairs: a stack check, as for parentheses. Otherwise two rings cross at the
   site: `SELF_INTERSECTION`.
4. **Nesting.** Per polygon, the depth f_P = Σ ℓ_r − (k − 1) must be ≥ 0 everywhere, and the sum T over the polygons
   must be ≤ 1. Since f_P = ℓ_S − Σ_h 1_{R(h)}, with R(h) the region to the right of hole h:
   - f_P ≥ 0 everywhere means the hole regions are disjoint and lie inside the exterior ring;
   - T ≤ 1 means the polygons' interiors are disjoint.
   The check walks from the reference to one site per ring, in Hilbert order. The site is the ring's vertex 0, or
   the touch site that contains it. At each site it turns through all sectors: an outgoing ray changes ℓ of its ring
   by +1, an incoming ray by −1. f and T are evaluated after each ray. A failure is reported as:
   - `HOLE_OUTSIDE_SHELL` if f_P < 0 where ℓ_S = 0;
   - `NESTED_HOLES` if f_P < 0 elsewhere;
   - `NESTED_SHELLS` if T > 1.
5. **Connected interior:** the union-find over rings and touch sites of the planar `Validity`. A cycle of rings that
   touch encloses a part of the interior: `DISCONNECTED_INTERIOR`.

**Why one site per ring suffices.** After steps 2 and 3, the rings are simple closed curves that neither cross nor
overlap, and that touch only at sites where they do not cross. Every face of their arrangement has an arc of some
ring r on its boundary, so it contains points of one of the two strips along r, just to its left or just to its right.
The vector (ℓ_s)_s is the same everywhere along such a strip, away from the touch sites:
- no ring crosses r;
- a ring s that touches r at a site stays on one side of r there. It enters the strip and leaves it again, so ℓ_s
  is the same on both sides of the site.

At r's site, the sectors next to r's two rays lie in these two strips. So turning through all sectors at one site
per ring evaluates the depth vector of every face. The walk between sites keeps the vector exact, by §3.

## 7. Simplicity, boundary and reverse

- **`GeographicSimplicity`** mirrors the planar `Simplicity`, with contacts from `EdgeContacts`:
  - lines are simple if they pass through no position twice, apart from the endpoints of a closed line;
  - the lines of a multi line string may only meet at endpoints that are not closed;
  - the points of a multipoint must be distinct positions, which a box tree self-join with `samePosition` checks.
- **`GeographicBoundary`** applies the Mod-2 rule to line endpoints, grouped by `samePosition`. It returns the first
  position of each group, so (0, 90) and (90, 90) cancel. The other types delegate to the planar `Boundary`, which
  needs no geometry.
- **`reverse`** is the planar `Reverse`. Under the orientation rule, the reverse of a polygon **with a single
  ring** is the closure of its complement. That is documented, not hidden.
  - It is not the complement of a polygon with holes. With k rings the depth is f = Σℓᵢ − (k − 1) (§2). Reversing
    every ring replaces ℓᵢ by 1 − ℓᵢ, which gives 2 − k − f, and that is 1 − f only for k = 1.
  - The complement of a square with a hole has two parts, the outside of the square and the hole, so it is a
    multipolygon. The reverse of that polygon is not valid.
  - `complement` computes it, as a polygon or multipolygon (overlay note §1).

## 8. PostGIS orientation

PostGIS `geography` ignores ring orientation: a ring bounds the smaller of its two regions. `PostGisOrientation`
converts such data by orienting each exterior ring with its smaller region on the left, and each hole with it on the
right. By Gauss–Bonnet on the sphere of normals, the region to the left of a ring has area 2π − Στ, where τ are the
signed turning angles at the vertices:

  τ = atan2(det(n_in, n_out, v̂), n_in · n_out),  n_in = u × v,  n_out = v × w.

So the left region is the smaller one if and only if Στ > 0. This is computed in doubles. The helper uses no exact
predicates, so any implementation can share it. For a ring that splits the ellipsoid into nearly equal halves, the
convention itself is ambiguous, and the Javadoc says so. Comparing areas on the sphere of normals rather than on the
ellipsoid moves the threshold slightly away from exactly half the ellipsoid's area. That only matters for those
ambiguous rings.

## 9. Verification

- **`GeographicRelateTest`:**
  - **Hand-checked matrices:** points and squares; a reversed ring (`FF2F1F2FF` against the original); a cap whose
    edges bulge to latitude 82.893 between vertices at 80; the antimeridian; a hemisphere; holes; poles at different
    longitudes; lines and polygons; touching and overlapping polygons; empty geometries.
  - **Three edges crossing at the pole,** which is a vertex of none of them: they merge into one node with six ends,
    which are sorted by longitude.
  - **Many components:** 30 random regular polygons, some of them complements, against 300 points. Every point is
    located both in the collection and separately, which exercises the chained walks.
  - **Convex polygons:** points against random convex polygons, from 0.001° to 60°. The expected location is the
    intersection of the hemispheres left of the edges, decided with `orientation`. The points are the vertices and
    positions 10⁻¹² to 10 degrees from them. The complement is checked too.
  - **Complements permute the matrix:** reversing A swaps the rows I and E, and reversing B swaps the columns. A
    polygon and its complement cover the sphere, and relate to each other as `FF2F1F2FF`. This was checked over 400
    random configurations: shared vertices, lines through vertices, multipoints.
  - Every relate is also checked against relate(b, a) transposed, and the labelling reports no inconsistencies.
- **`GeographicValidityTest`:** every `Problem`, on the plane and around the poles, across the antimeridian,
  complements and hemispheres. Also a multipolygon whose rings only touch at vertices but cross there.
- **`GeographicSimplicityAndBoundaryTest`:** poles and the antimeridian as the same position, and the PostGIS helper
  (including a cap around the pole).
- **`GeographicGeometryOperationsTest`:** the API wiring, CRS checks (different CRS, grads, antipodal edges).
- **Kernel:** `compareDirectionsAtCrossing`, see the kernel note §6.

**Performance** (one core, against the planar engine on the same coordinates; best of 10 runs after warm-up, the
lower of two runs; measured on 23 December 2026, after positions as exact products (G12) and the exact arrangement
(G14). The polygons are circles of radius 10° with 1 % noise, offset by (5°, 3°). The figures of 2 December, after
the kernel shortcuts of kernel note §3.2, were means of 10 runs):

| Case | Geographic | Planar | Earlier on 23 December | Geographic, 2 December |
|---|---|---|---|---|
| relate, two overlapping polygons of 1 000 vertices | 0.77 ms | 0.95 ms | 1.4 ms | 1.9 ms |
| relate, 10 000 vertices | 1.9 ms | 1.0 ms | 6.1 ms | 7.6 ms |
| relate, 100 000 vertices | 23 ms | 7.7 ms | 173 ms | 174 ms |
| isValid, 10 000 vertices | 3.1 ms | 1.1 ms | | |
| isValid, 100 000 vertices | 65 ms | 45 ms | 66 ms | 70 ms |
| relate, 10 000 points against a 10 000-vertex polygon | 3.2 ms | 7.1 ms | 5.6 ms | 7.5 ms |
| relate, 2 000 small polygons against 10 000 points | 13 ms | 99 ms | 17 ms | 20 ms |

The third column is from before two changes made later that day: the rings of one polygon are no longer tested
against each other (§5, step 1), and the incidences along a segment are sorted by keys (step 2).
- **The self-join** of each polygon with itself took 70 % of relate at 100,000 vertices. The noise is 160 times the
  vertex spacing, so the box of an edge met those of 15 others on average: 1.53 million pairs, which met only at
  their shared vertices. The planar engine does not test the rings of one polygon against each other either.
  Skipping the test brought relate at 100,000 vertices from 173 ms to 34 ms.
- **The sort along segments** then took about half of what remained: each comparison computed the normals of the
  crossing edges again in interval arithmetic. `EdgeOrder` computes them once per incidence, with a key; no two
  keys overlapped, so no exact comparison was needed (23 ms).
- **What remains** at 100,000 vertices, from a profile: the conversion of the input 21 %, the box trees 22 %, the
  keys along segments 30 % (about 0.7 µs per crossing), the join of A with B 7 %, edges and stars 4 %, labelling
  13 %.
- **isValid** must test the rings of one polygon against each other, so it still pairs single segments: 1.4× the
  planar engine at 100,000 vertices, 2.8× at 10,000. The planar engine pairs monotone chains there.

## 10. Open items

- **Monotone chains on the sphere:** runs of edges that provably meet only at their shared vertices. The criterion,
  with its proof, is still to be derived; a run within one octant of the normals, monotone in two coordinates, is a
  candidate. Since relate no longer tests the rings of one polygon against each other, chains would only shorten
  the join of A with B (7 % of relate at 100,000 vertices) and the self-join of `isValid` (§9). Not planned.
- **Static filters** for `crossDotSign` and the degree-8 expressions, if G6 profiles show them. `crossDotSign` has
  one; the envelope orientation and the foot distances of the snap rounding have them since 23 December 2026
  (`geographic-kernel.md` §3.5), and `isValid` of a 100,000-vertex polygon went from 65 to 55 ms with the pruned
  join (§5).
