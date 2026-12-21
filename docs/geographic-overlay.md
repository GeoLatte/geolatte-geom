# Geographic overlay

*Design note for phase G6 of [`geographic-operations.md`](geographic-operations.md), 2 December 2026. Status:
implemented.*

This note covers the overlay operations on geographic geometries: intersection, union, difference, symmetric
difference and `unaryUnion`. They follow the planar `Overlay` ([`exact-cga.md`](exact-cga.md), §`Overlay`), on the
sphere of surface normals:
- the snap rounding of G5 ([`geographic-snap-rounding.md`](geographic-snap-rounding.md)) replaces the planar
  `SnapRounder`;
- the depth labelling of the relate engine ([`geographic-relate.md`](geographic-relate.md), §2–§5) replaces the
  planar ray casting.

Two things have no planar counterpart, because the sphere has no unbounded face:
- a **reference position R** carries the depth of each operand (decision D5);
- the result cycles are **grouped into polygons with R as the point at infinity**.

| Class | Package `org.geolatte.geom.cga.geographic` | Content |
|---|---|---|
| `GeographicOverlay` | public | the operations, the result geometry, Z and M |
| `GeographicOverlayGraph` | internal | snapped graph, reference positions, labelling, selection |
| `GeographicOverlayResult` | internal | boundary cycles, grouping into polygons, lines, points |
| `GeographicSnapRounder` | internal | G5, extended with isolated points as sites |

`DefaultGeographicGeometryOperations` exposes them as `intersection`, `union`, `difference`, `symmetricDifference`
and `unaryUnion`. Different CRSs throw an `IllegalArgumentException`, as for relate.

## 1. Semantics and guarantees

**Semantics,** as in the plane:
- A geometry is the union of its elements: the members of a collection may overlap, and each polygon must be valid
  under the orientation rule D3.
- The result is the point set for which the operation holds. It may mix dimensions.
- Lower dimensional parts that lie on higher dimensional parts of the result are absorbed.
- An empty result has the dimension of the result: the lower dimension for an intersection, that of the first
  operand for a difference, otherwise the higher one.

**Guarantees.** All decisions are exact for the positions that the input doubles represent
(`geographic-kernel.md` §1).
- The result is valid under the rules of `isValid` (D3).
- Every vertex is one of:
  - an input vertex or point, which does not move;
  - a crossing site, within ρ = 10⁻¹⁵ rad of the exact crossing;
  - an anchor, within ρ of the input edge.
- Every snapped chain lies within κρ = 1.1·10⁻¹⁵ rad (7.04 nm) of **its own input edge**, and the other way round.
- The operation selects cells of the **snapped** arrangement, and the result is a closed point set.
- Isolated points are located in the snapped operands. That is exactly as in the input, unless an edge snaps onto
  them (§2).

**Disjoint operands (G13).** If the operands have no point in common, then
- the intersection is empty, of the dimension of §1;
- the difference is the first operand, noded and normalised as any result;
- the symmetric difference is the union.

`relate` decides this exactly on the input, before any rounding (`GeographicRelateComputer`, on the elements that
the overlay has extracted). The difference and the symmetric difference then take the general path with an empty
second operand, or as a union, so the selection cannot see the other operand. The check costs one relate per
operation other than union. Measured with `GeographicBenchmark` (n = 1,000): the intersection of the noisy
polygons takes 2,308 µs instead of 1,990 µs (16%), and that of the tiles 7,461 µs instead of 7,009 µs (6%).

It is skipped, and the general path taken, when an operand is empty or when the relate engine finds its depths
inconsistent (an invalid polygon).

**What is not guaranteed.** For operands that intersect, the result is not within a bound of the exact Boolean
result.
- Parts of the two operands that are within ρ of each other can snap onto common sites, and the operation is then
  applied to the merged parts. The lines (−1 0, 1 0) and (−0.5 10⁻¹⁴, 0.5 10⁻¹⁴) are disjoint: the second lies
  strictly north of the equator. Snap rounding routes the first through the endpoints of the second, so the
  snapped lines share 111 km. Until G13 that was their intersection, and it was missing from their differences.
- The same stretch is still returned when something else makes the operands intersect: the collections of each
  line with the point (5 5) have that point in common, and their intersection is the point and the 111 km.
- The union of disjoint operands takes the general path as well: parts within ρ of each other are merged in it,
  within the bound of each part to its own input edge.
- Parts thinner than κρ may collapse, and are then dropped.
- A difference is closed: the difference of the line (0 0, 30 0) and the point (15 0) is the whole line. This
  holds without any rounding.

The remedy is to select the result in the exact arrangement of the operands and to snap round only what is
selected (phases G14–G16 of the plan).

**Conventions.**
- Every result ring has the result on its left (D3).
- The exterior ring of each polygon is its ring with the smallest region to its left (§6). For a polygon that
  lies within a hemisphere, this is its outer boundary. A small area alone does not make a ring an outer boundary:
  a narrow belt around the equator has a small area and two rings, each with a large disk on its right.
- A result that is the whole ellipsoid has no boundary, and a `Polygon` cannot represent it. The operations throw an
  `IllegalArgumentException` (§6).

## 2. Snap rounding

The lines and rings of both operands are snap rounded together (G5), and so are their isolated points.

**Points as sites.** A point is a site like an input vertex: it never moves, and it has a hot region. Edges whose
hot region it meets snap onto it. The G5 theorem is about the set of sites, not about where they come from:
- a site that an edge does not snap onto keeps its side of that edge;
- a site that lies on an edge becomes one of its vertices.

So a point that is not within ρ of an edge keeps its exact location relative to the other operand. A point that an
edge snaps onto lies on the snapped edge. Either way, its location in the snapped graph is consistent with the
result. The planar double-grid overlay differs here: it locates points in the input, so a point may end up within
an ulp of a result line without lying on it.

The rounder returns the site index of each vertex and of each point. These are the node identities of the graph.

## 3. The graph

- **Nodes** are sites, so positions with the same normal direction (the poles, ±180°) are one node.
- **Edges** are consecutive sites of the snapped chains. Edges with the same pair of sites are merged. This is
  well defined: an edge is the minor arc, and G5 never produces antipodal neighbours.
- Each edge carries, per operand:
  - the sum of the ring deltas along it, +1 per ring traversed in its own direction (D3: the interior of every
    ring lies to its left);
  - a line flag;
  - the direction of the first line along it.
- Edges whose deltas sum to 0 and that carry no line are collapsed parts, and are dropped.
- By G5, edges meet only at shared nodes or along identical edges. Edges on the same great ellipse (the equator,
  meridians) need no special treatment: their overlapping parts were already merged into shared edges.
- **Stars** are sorted counterclockwise with `compareDirections`. Every node is a site, so there are no implicit
  crossings (unlike relate, which needs `compareDirectionsAtCrossing`).

## 4. Depths and the reference position

The depth of an operand at a point off its rings is Σ_rings ℓ_r − Σ_P (k_P − 1), as in relate (§2 there). The
labels must be those of the *snapped* geometry, because the result is assembled from snapped edges.

**Reference position R.**
- R is a pseudo-random position (`Walks.reference`, fixed seed) farther than ε = 10⁻¹³ rad from every input edge
  and every input point. The rejection is decided exactly, with `compareEdgeDistance` and `compareDistance`, on the
  candidates of a box query.
- Its depths d_g(R) are computed on the *input* rings, with `leftOf` as in relate.

**Lemma 1 (the snapped rings have the depth of the input at R).** Let B be the set of points within κρ of the input
ring edges. For any two points x, y outside B, and any path from x to y, the signed number of crossings with an
input ring r equals that with its snapped ring r′.

*Proof.* By G5, the chain of an input edge e = a→d runs from a to d, and its sites are sorted by azimuth along e
(Lemma 1 of the snap note). So the chain is a graph over e: every azimuth t in [0, L] meets exactly one point c(t)
of the chain. Every point of the chain lies within κρ of e (G5, guarantee 4).

The arcs from the point of e at azimuth t to c(t) define a homotopy from e to its chain with fixed endpoints. Each
arc is shorter than κρ, so it stays within κρ of e. Concatenated over the ring, this is a homotopy from r to r′
inside B.

The signed intersection number of a path with a closed curve is invariant under homotopies of the curve that avoid
the path's endpoints. ∎

R lies outside B: it is ε ≫ κρ away from the input. The nodes of the graph do not: every node on an input ring
lies in B. So the lemma anchors the depth at R only, and the sectors at the nodes are labelled by walking through
the snapped arrangement from R (§5). Walks therefore anchor the depth
function of the snapped arrangement at R with the input value d_g(R). This is also the depth of the snapped
geometry far from the input. A snapped ring may be non-simple (a collapsed spike runs back and forth), but only
signed crossing counts are used, which need no simplicity.

**A second reference R₂** is chosen the same way, distinct from R and not antipodal to it. Its depth comes from the
walk R → R₂ across the snapped edges. It is used for nodes antipodal to R, where the walk from R is undefined.

## 5. Labelling and selection

**Labelling** is that of the relate engine (§5 there), on the snapped graph:
- The nodes are visited in Hilbert order of their (lon, lat).
- A new component is reached by a walk (`Walks.crossing`, `Walks.sector`) from the start node of the previous
  component, or from R (R₂) when that node is antipodal. The walk crosses the snapped ring edges, found with a box
  tree over them. Each crossing counts with the edge's delta.
- Depths then propagate around the stars and along the edges.
- A node without edges (an isolated point) gets its depth directly.
- Inconsistent depths mean invalid input, and throw an `IllegalStateException`, as in the planar overlay.

**Selection** is as in the plane:
- an edge side is in the result if the operation holds for the depths there (> 0 means inside);
- an edge is a result line if the operation holds for the edge itself, and neither side is in the result.

## 6. Assembly

**Cycles.** The boundary of the result faces is traced with the result to the left. At each node the trace takes
the next boundary end clockwise from the incoming edge, so each trace walks the boundary of one face. Traces are
split at repeated nodes into simple cycles; these steps are ported from the planar `OverlayResult`.

Every cycle c has the result to its left, in L(c). The cycles are pairwise non-crossing, and they share at most
nodes.

**Grouping with R as the point at infinity.** Project S² ∖ {R} stereographically to the plane. Then:
- a cycle with R on its right (R ∈ R(c)) becomes a counterclockwise curve around its bounded side L(c): a
  **shell**;
- a cycle with R on its left becomes a clockwise curve whose bounded side is R(c): a **hole**.

This is exactly the planar situation. The face of the result that contains R, if any, is the unbounded face of the
plane.

Lemma 2 below shows that each polygon not containing R has exactly one shell, and that every hole of it lies in L
of that shell. Its shell is therefore the innermost shell that contains the hole: any shell s of another polygon G
with h ⊂ L(s) inside L(s_F) would put G, and with it a neighbourhood of h, into some R(h′) disjoint from F. That is
the planar argument.

Holes that lie in no shell bound the polygon that contains R. If R is not in the result, there can be no such hole,
and finding one throws an `IllegalStateException` (a guard).

The classification uses the exact `leftOf(c, R)` of relate. R is ε away from every edge, hence off every cycle.

**Lemma 2.** Let F be a connected component of the interior of the result (a polygon), with boundary cycles
c₁ … c_m. Then:
- the regions R(c_i) are pairwise disjoint, and F = ∩ L(c_i);
- if R ∉ F̄, R lies in exactly one R(c_i); if R ∈ F, it lies in none.

*Proof.* The cycles are simple, after the splitting at pinch nodes. They do not cross, and F lies to the left of
each of them, so each open right side R(c_i) is disjoint from F. (A complementary component of F need not be a
disk: two right sides that touch at a node have closures with a connected union. So the argument is on the
cycles.)
- **Disjoint.** Two right sides cannot be nested: an arc of the inner cycle would then lie inside the right side of
  the outer one, and could not border F. Since the cycles do not cross, right sides that are not nested are
  disjoint.
- **Exhaustive.** Take a point x off the cycles that lies in no R(c_i), so to the left of every cycle, and a path
  from x to a point of F that avoids the nodes and crosses the cycles transversally. If it meets a cycle, it
  first does so from the left of that cycle, where F is. So the part of the path before that meeting is in F,
  and x ∈ F. If it meets no cycle, x ∈ F as well.
- So F = ∩ L(c_i), and R, which is off all cycles, lies in F or in exactly one R(c_i). ∎

**Containment** h ⊂ L(s) is decided as in the plane, with one node of h that is not on s (containment is only
defined off shared nodes). h and s do not cross, and share at most nodes. The test is `leftOf(s, node)`, exact.

**Candidate filter.** The candidate shells for a hole are pruned with caps, in floating point:
- Each shell gets a cap: the normalized mean of its unit vectors as center, and the largest chord to a vertex as
  radius, padded relatively and absolutely by 10⁻¹².
- If the radius is below 89° and R lies outside the cap, then L(s) lies inside the cap. Proof: the complement of
  the cap is connected, contains R and does not meet s, so it lies in R(s). The cap is convex, so it contains the
  minor arcs between its vertices, hence all of s.
- Such shells are indexed by the boxes of their caps. Every other shell is a candidate for every hole.

The filter only discards shells that cannot contain the hole. The exact test decides.

**Exterior ring.** Under D3, any cycle of a polygon is a valid exterior ring. The exterior ring is the cycle with
the smallest region to its left, L(c), and so the largest region R(c) on its right:
- For a polygon smaller than a hemisphere, the outer boundary has the whole rest of the sphere on its right.
- A lake has only the lake.

The areas are computed in floating point, as triangle fans of Van Oosterom–Strackee triangles,
tan(E/2) = det(a, b, c) / (1 + a·b + b·c + c·a). These are accurate for the nanometre-short edges that snapping
leaves near nearly coincident vertices. Turning angles (Gauss–Bonnet) are not: the direction of such an edge is
undefined in doubles. The choice is a convention only, and every outcome is valid.

**Whole ellipsoid.** If the result has no boundary cycle, it is either empty or the whole sphere. Which one is
decided at R: it is the whole sphere if the operation holds there. The whole sphere throws an
`IllegalArgumentException`. Examples: the union of a polygon and its complement, or their symmetric difference.

**Lines and points.**
- Result edges outside the result faces are merged into maximal lines, exactly as in the plane:
  - lines break at endpoints of input lines, and at nodes where other than two line edges meet, or where other
    result edges meet;
  - a line follows the direction of the first input line along it.
- A node for which the operation holds becomes a point if no result edge leaves it. A node without edges must also
  lie outside the result faces, which its depth decides.

## 7. Z and M

The result has the CRS of the first operand, and the longitudes and latitudes of the sites:
- An input vertex keeps its own coordinates: a pole or the antimeridian keeps the longitude it was given.
- A node at an input vertex or point takes its Z and M, from the first operand first.
- A new node takes the values interpolated along the input edge it was created on, by the fraction of the angle
  from the edge's start.

## 8. Verification

**`GeographicOverlayTest`**, on every result:
- exact validity;
- the area identities |A ∪ B| + |A ∩ B| = |A| + |B|, |A − B| = |A| − |A ∩ B| and |A △ B| = |A ∪ B| − |A ∩ B|, and
  commutativity, within 10⁻⁹ sr. The areas are computed as in §6, with slivers and their complements told apart
  exactly by `leftOf`.

The cases:
- overlapping and disjoint squares;
- squares sharing a meridian and the equator;
- a square and its complement: the whole sphere throws, and the intersection is the shared ring as a line;
- results larger than a hemisphere: `intersection(complement(S), T) = T − S`, and the union of a complement as the
  complement of a difference;
- a polygon that contains R and has no shell (the complement of six squares);
- the exterior ring convention;
- a polar cap against a box across the antimeridian, and a box around the south pole;
- lines and points: clipping, direction, absorption, noding;
- `unaryUnion` of overlapping collections;
- nearly coincident copies, shifted by 0 to 4·10⁻¹⁵ rad;
- random star polygons, also against complements.

**`GeographicGeometryOperationsTest`**:
- the API;
- different CRSs;
- heights interpolated at a new vertex.

**Scratch stress.** 20,000 random configurations of 12 overlays each (seeds 1, 2 and 3), all valid and satisfying
the identities:
- star polygons with and without holes, from 0.001° to 40°;
- copies shifted by up to 8·10⁻¹⁵ rad;
- copies shifted by about 10⁻¹⁴ rad in longitude;
- complements against polygons.

## 9. Performance

Per operation, best of several runs after warm-up, on one machine. The geographic overlay is compared with the
planar `Overlay` on the same coordinates, read as planar, and with geographic relate.

**Two wavy polygons** (radius 10°, a 3 % wave of 17 periods, noise of the order of the vertex spacing), offset by
(3°, 1°). They cross twice.

| Vertices per polygon | intersection | union | planar intersection | planar union | relate |
|---|---|---|---|---|---|
| 1,000 | 3.9 ms | 2.7 ms | 2.9 ms | 1.7 ms | 0.6–2 ms |
| 10,000 | 20 ms | 21 ms | 11 ms | 11 ms | 4.2 ms |
| 100,000 | 240–250 ms | 270–290 ms | 160 ms | 150–170 ms | 41 ms |

**Two concentric wavy polygons** (a 1 % wave of n/20 and n/20 + 1 periods). They cross every 10 vertices.

| Vertices per polygon | Crossings | intersection | union | planar intersection | planar union | relate |
|---|---|---|---|---|---|---|
| 1,000 | 102 | 5.9 ms | 4.2 ms | 2.5 ms | 1.7 ms | 0.9 ms |
| 10,000 | 1,002 | 42 ms | 42 ms | 15 ms | 15 ms | 8.6 ms |
| 100,000 | 10,000 | 600 ms | 620 ms | 350 ms | 370 ms | 125 ms |

**Many polygons:** a multipolygon of 10,000 squares and a polygon of 1,000 vertices: 90 ms, against 69 ms planar.

Analysis:
- The geographic overlay costs 1.3–2× the planar one with few crossings, and 2–3× with many.
- Most of the time goes to the snap rounding. At 100,000 vertices:

  | Phase | Two crossings | 10,000 crossings |
  |---|---|---|
  | snap rounding | 131 ms | 465 ms |
  | labelling (with the reference depths on the input rings) | 84 ms | 81 ms |
  | assembly | 21 ms | 30 ms |

- With 10,000 crossings, the profile is dominated by the snap rounder's hot-region tests and by its exact output
  check, a self-join of the box tree.
- With noise of 400 vertex spacings, two rings cross almost everywhere. Then the planar union of two 100,000-vertex
  polygons already takes seconds, and the geographic one a few times more. Such input is not representative.
