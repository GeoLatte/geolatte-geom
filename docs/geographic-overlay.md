# Geographic overlay

*Design note for phase G6 of [`geographic-operations.md`](geographic-operations.md), 2 December 2026. Status:
implemented. Revised 21 December 2026 (G14–G16): the result is selected on the exact arrangement of the operands,
and only what is selected is snap rounded. Until then both operands were snap rounded first, and the operation was
applied to the rounded operands. Since 22 December 2026 the result can also be rounded to a fixed grid of
longitudes and latitudes ([`geographic-fixed-grid.md`](geographic-fixed-grid.md), §7); this note describes the
double grid. Also since 22 December 2026 (G17): `complement`, the same selection with a unary rule (§1). The
comparison with the planar overlay was measured again on 23 December 2026 (§9), with the products of exact sums
that `Summation` forms as integers since that day.*

This note covers the overlay operations on geographic geometries: intersection, union, difference, symmetric
difference, `unaryUnion` and `complement`. They follow the planar `Overlay` ([`exact-cga.md`](exact-cga.md), §`Overlay`), on the
sphere of surface normals:
- the exact arrangement of the relate engine ([`geographic-relate.md`](geographic-relate.md), §2–§5) decides the
  operation, where the planar overlay casts rays in the rounded arrangement;
- the snap rounding of G5 ([`geographic-snap-rounding.md`](geographic-snap-rounding.md)), in its form for arcs
  (§14 there), replaces the planar `SnapRounder`.

Two things have no planar counterpart, because the sphere has no unbounded face:
- a **reference position R** carries the depth of each operand (decision D5);
- the result cycles are **grouped into polygons with R as the point at infinity**.

| Class | Package `org.geolatte.geom.cga.geographic` | Content |
|---|---|---|
| `GeographicOverlay` | public | the operations, the result geometry |
| `GeographicRelateComputer` | internal | the exact arrangement of the operands (`arrange`) |
| `GeographicSelection` | internal | the operation on the cells of the arrangement; runs |
| `GeographicSnapRounder` | internal | G5 for arcs between junctions, with isolated points as sites |
| `GeographicOverlayGraph` | internal | the snapped graph of the result, reference positions, labelling, Z and M |
| `GeographicOverlayResult` | internal | boundary cycles, grouping into polygons, lines, points |

`DefaultGeographicGeometryOperations` exposes them as `intersection`, `union`, `difference`, `symmetricDifference`,
`unaryUnion` and `complement`. Different CRSs throw an `IllegalArgumentException`, as for relate.

## 1. Semantics and guarantees

**Semantics,** as in the plane:
- A geometry is the union of its elements: the members of a collection may overlap, and each polygon must be valid
  under the orientation rule D3.
- The result is the point set for which the operation holds. It may mix dimensions.
- Lower dimensional parts that lie on higher dimensional parts of the result are absorbed.
- An empty result has the dimension of the result: the lower dimension for an intersection, that of the first
  operand for a difference, otherwise the higher one.

**The complement** of a geometry A is the closure of the points of the ellipsoid that are not in A. Lines and
points have no interior, so it is the ellipsoid minus the interior of the polygons of A:
- It is the selection of §2 with the rule "not in A" and an empty second operand. A face is in the result if its
  depth in A is 0. An edge or node of A is never in the result on its own: it is in A, so the rule fails on it, and
  it is only kept as the boundary of a face. Lines and points of A therefore leave no trace, and a boundary edge
  of A becomes a boundary edge of the result with the result on its right.
- The result is polygonal: a `Polygon` or a `MultiPolygon`, and an empty `Polygon` if the polygons of A cover the
  ellipsoid.
- If A has no polygons, or only polygons that collapse in the rounding, the result is the whole ellipsoid, and
  `complement` throws an `IllegalArgumentException`.
- The complement of a polygon with a single ring is its `reverse` (relate note §7), with the same vertices. That
  of a polygon with k − 1 holes is a multipolygon of k parts: the outside of the exterior ring, and each hole. That
  of n disjoint polygons without holes is one polygon with n − 1 holes.
- The reference position is chosen as for the other operations; its depth in the result is 1 if it lies outside A
  (§4).

**Guarantees.** All decisions are exact for the positions that the input doubles represent
(`geographic-kernel.md` §1). Write E for the exact result: the closure of the set of points for which the
operation holds.
- **The operation is decided on the input.** Which faces, edges and nodes of the arrangement of the operands
  belong to E is decided before anything is rounded (§2). Operands that are disjoint have an empty intersection,
  however close they are, and a difference does not lose what the other operand merely passes close to.
- **Only E is rounded.** The boundary arcs, lines and points of E are snap rounded together. Geometry of the
  operands that is not part of E has no influence on the result: it adds no vertex to it, does not bend it, and
  cannot join parts of it (snap note §14.3).
- **Vertices.** Every vertex of the result is one of:
  - a vertex or point of an operand that lies on E, which does not move;
  - the site of a point where parts of E meet in the interior of an edge, within ρ = 10⁻¹⁵ rad of that point;
  - an anchor, within ρ of the arc it is added for;
  - the site of a quarter point of an arc of a quarter turn or more that ends at a crossing (snap note §14.4).
- **Distance.** Every arc of E is replaced by a chain that lies within κρ = 1.1·10⁻¹⁵ rad (7.04 nm) of that arc,
  ends included, and the other way round. So every point of the boundary, the lines and the points of the result
  is within κρ of E, and every point of the boundary, lines and points of E within κρ of the result.
- **Connected.** Parts of E that meet in a point meet in the site of that point.
- The result is valid under the rules of `isValid` (D3), and is a closed point set.

**What rounding still does.** These follow from snap rounding, and concern E itself.
- Parts of E that are within ρ of each other without touching can snap onto common sites. The lines (−1 0, 1 0)
  and (−0.5 10⁻¹⁴, 0.5 10⁻¹⁴) are disjoint. Their union is both lines, and in it the first is routed through the
  endpoints of the second, 1.1 nm away. Their intersection is empty and each difference is one line, unchanged.
- Parts of E thinner than κρ may collapse, and are then dropped. A face of E can lose such a part, and a line of
  E shorter than that can vanish.
- Inside the band of κρ around the boundary of E, a point can be on the other side of the rounded boundary. Outside
  the band the result and E agree (Lemma 1).
- A difference is closed: the difference of the line (0 0, 30 0) and the point (15 0) is the whole line. This is
  the semantics, and holds without any rounding.

**What rests on assumptions.** The snap rounding terminates (snap note §7; the anchor construction is certified
since 22 December 2026, R11). The window search of `LonLatGrid.snap` is proven to find a position within its radius
for every vector it receives, under assumptions A1–A3 on the accuracy of `StrictMath`
(`geographic-snap-bound.md` §2, §3). It verifies each position it returns exactly, so if they failed it would throw,
not give a wrong result, and the output of the snap rounding is checked exactly on every call.

**Conventions.**
- Every result ring has the result on its left (D3).
- The exterior ring of each polygon is its ring with the smallest region to its left (§6). For a polygon that
  lies within a hemisphere, this is its outer boundary. A small area alone does not make a ring an outer boundary:
  a narrow belt around the equator has a small area and two rings, each with a large disk on its right.
- A result that is the whole ellipsoid has no boundary, and a `Polygon` cannot represent it. The operations throw an
  `IllegalArgumentException` (§6).

## 2. Selection, then snap rounding

**The arrangement.** `GeographicRelateComputer.arrange` builds the exact arrangement of the two operands (relate
note §5): nodes, which are vertices or crossing points, open edges between them, and for every edge the depth of
each operand on its left and on its right. A crossing point is not constructed. Nothing is rounded.

**Selection** (`GeographicSelection`). The location relative to each operand is constant on every face, edge and
node. The operation is evaluated on each of them:
- a face is in the result if the operation holds for "the depth of the operand is positive";
- an edge between a face in the result and a face outside it is a **boundary** edge, kept with the side of the
  result;
- an edge with no face of the result next to it is a **line** edge if the operation holds for "the edge is in the
  operand": on one of its lines, or on or in one of its polygons;
- a node at which no edge or face of the result lies is a **point** if the operation holds for "the node is in
  the operand".

E is the closure of the selected faces, edges and points. Without boundary edges, all faces are in E or none is,
which one edge decides; all of them is the whole ellipsoid (§6).

The operation is a rule on two booleans, the location in each operand (`GeographicSelection.Rule`): a && b,
a || b, a && ¬b, a ≠ b, and ¬a for the complement. The graph of the result evaluates the same rule at R.

**Runs.** An edge of the arrangement follows a chain of an operand from node to node, through the vertices of
the chain in between. Selected edges are joined into runs. A node in the interior of a segment is not an end of
a run if exactly two selected edges meet there, both parts of that segment with the same role, and no other chain
along them has a vertex there. Such a node exists only because of geometry that is not selected: an edge of the
other operand that crosses a line of E, or a point that lies on it. Skipping it is what keeps that geometry out of
the result: the difference of a line and a line that crosses it is the first line, with no vertex at the crossing.
- A bent chain stays bent: a run is the sequence of its segments, not the arc between its ends.
- Where a run ends in the interior of a segment, its end is that node: a vertex of another chain, or a crossing
  point.

**Arcs.** Each segment of a run is an arc for the snap rounding (snap note §14.1): the edge that supports it, and
its two ends. An end at a crossing point is a **junction**, the exact vector of the crossing. All runs that end
at one node share one junction object.

**Snap rounding.** The arcs and the points are rounded together (`GeographicSnapRounder.snapArcs`). Each arc
becomes the chain of the sites whose hot regions it meets, from the owner of its start to the owner of its end.
The proofs are in the snap note, §14.2. Points are sites, as before:
- a site that a chain does not pass through keeps its side of every rounded cycle;
- a point of E that an arc of E snaps onto lies on the rounded arc, and is absorbed by it.

A point of E at a crossing point (two lines that cross, intersected) is the owner of that junction.

The rounder returns the sites of each arc. These are the node identities of the graph.

## 3. The graph

The graph is that of the **result**, as if the result were a single geometry: the boundary runs are its rings,
the line runs its lines and the selected nodes its points. (For the buffer, `GeographicOverlay.positive` still
builds the graph of the offset curves directly, from whole edges.)
- **Nodes** are sites, so positions with the same normal direction (the poles, ±180°) are one node.
- **Edges** are consecutive sites of the snapped chains. Edges with the same pair of sites are merged. This is
  well defined: an edge is the minor arc, and G5 never produces antipodal neighbours.
- Each edge carries:
  - the sum of the deltas of the boundary chains along it, +1 per chain in the direction that has the result on
    its left;
  - a line flag;
  - the direction of the first input line along it.
- Edges whose deltas sum to 0 and that carry no line are collapsed parts, and are dropped. Two boundary arcs of E
  that are rounded onto the same edge in opposite directions cancel: the strip between them, of E or of its
  complement, was thinner than κρ.
- By G5, edges meet only at shared nodes or along identical edges. Edges on the same great ellipse (the equator,
  meridians) need no special treatment: their overlapping parts were already merged into shared edges.
- **Stars** are sorted counterclockwise with `compareDirections`. Every node is a site, so there are no implicit
  crossings (unlike relate, which needs `compareDirectionsAtCrossing`).

## 4. Depths and the reference position

The depth of an operand at a point off its rings is Σ_rings ℓ_r − Σ_P (k_P − 1), as in relate (§2 there). The
graph has one depth, that of the result: 1 on E, 0 outside it. The labels must be those of the *snapped*
boundary, because the result is assembled from snapped edges.

**Reference position R.**
- R is a pseudo-random position (`Walks.reference`, fixed seed) farther than ε = 10⁻¹³ rad from every input edge
  and every input point of both operands. The rejection is decided exactly, with `compareEdgeDistance` and
  `compareDistance`, on the candidates of a box query.
- The depths of the operands at R are computed on the *input* rings, with `leftOf` as in relate. The depth of the
  result at R is 1 if the operation holds for them, and 0 otherwise.

**Lemma 1 (the snapped boundary has the depth of E at R).** Let Γ be the boundary arcs of E, with E on their
left, and Γ′ their chains. Let B be the set of points within κρ of Γ. For any two points x, y outside B, and any
path from x to y, the signed number of crossings with Γ equals that with Γ′.

*Proof.* Take an arc g from X₀ to X₁, with chain g′ from b₀ = o(X₀) to b₁ = o(X₁). The closed curve
g · [X₁, b₁] · reverse(g′) · [b₀, X₀] lies within κρ of g: g′ by the bound of the snap note (§14.2 (f)), and the
connectors because an owner is within ρ of its junction. The set of points within κρ of an arc shorter than π is
a disk, so the curve is contractible in it, and has winding number 0 around every point outside it. A path
between two points outside B therefore has signed crossing number 0 with it.

Γ is a union of closed cycles of arcs, because it is the boundary of E. Sum over the arcs of a cycle: the
connectors cancel, since the two arcs at a junction have the same owner, and at a vertex there is no connector.
What remains is the crossing number with the cycle minus that with its chain. ∎

R lies outside B: it is ε ≫ κρ away from the input. So the depth function of Γ′, anchored at R with the value of
E there, agrees with the indicator of E everywhere outside B. Inside B it is what the crossings with Γ′ make it,
and a face is in the result if it is positive. The nodes of the graph lie in B, so the sectors at the nodes are
labelled by walking through the snapped arrangement from R (§5). A snapped cycle may be non-simple (a collapsed
spike runs back and forth), but only signed crossing counts are used, which need no simplicity.

**A second reference R₂** is chosen the same way, distinct from R and not antipodal to it. Its depth comes from the
walk R → R₂ across the snapped edges. It is used for nodes antipodal to R, where the walk from R is undefined.

## 5. Labelling and selection

**Labelling** is that of the relate engine (§5 there), on the snapped graph of the result:
- The nodes are visited in Hilbert order of their (lon, lat).
- A new component is reached by a walk (`Walks.crossing`, `Walks.sector`) from the start node of the previous
  component, or from R (R₂) when that node is antipodal. The walk crosses the snapped ring edges, found with a box
  tree over them. Each crossing counts with the edge's delta.
- Depths then propagate around the stars and along the edges.
- A node without edges (an isolated point) gets its depth directly.
- Inconsistent depths in the exact arrangement mean invalid input, and throw an `IllegalStateException`, as in
  the planar overlay.

**Selection in the snapped graph** only has to read the labels, since the operation was applied in §2:
- an edge side is in the result if its depth is positive;
- an edge is a result line if it carries a line and neither side is in the result;
- a node is a result point if it is a point and no result edge leaves it. A node without edges must also lie
  outside the result faces, which its depth decides.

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

**Whole ellipsoid.** If E has no boundary edge, it has no area or is the whole sphere. Which one is decided in
the arrangement, on the faces next to any edge (§2). If the boundary of E collapses entirely in the rounding, it
is decided at R. The whole sphere throws an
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
- A node at a vertex of a selected chain, or at a selected point, takes its Z and M. Where several have one, the
  first run counts: runs follow the chains of the first operand, then those of the second. Only what is selected
  is a source: a vertex of geometry that is not part of E gives nothing.
- A new node takes the values interpolated along the segment of the run it was created on, by the fraction of
  the angle from the segment's start. An edge shared by both operands is a run of the first.
- A point of E at a crossing of two edges is interpolated along the edge of the first operand.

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
- random star polygons, also against complements;
- **disjoint lines 1.1 nm apart,** alone and in collections with a common point: the intersection is empty, or
  that point; each difference is one line;
- **three components that a discarded part would join:** two lines 4.4 nm on either side of the equator, and a
  part of the equator whose start, between them, is taken away. The result has three lines, and is the same when
  the discarded start is elsewhere;
- **geometry that is not selected:** a line minus a line that crosses it, minus a point on it, or united with
  that point, is the line; a polygon minus a line through it is the polygon; a cut with different ends beyond it
  gives the same result;
- **an edge of nearly a half turn cut near its end** (snap note §14.4);
- the measures of a crossing point.

**`GeographicComplementTest`**, on every complement: validity, a polygonal type, and |complement(A)| =
4π − |A| within 10⁻⁹ sr. The cases:
- a single ring gives its reverse, with the same vertices;
- a polygon with a hole gives two polygons, and three disjoint squares one polygon with two holes;
- lines and points in a collection do not change the complement, and overlapping members are merged;
- empty input, points, lines, and a polygon that collapses in the rounding throw; a polygon that collapses next
  to one that does not is dropped;
- a polygon and its reverse, and two overlapping hemispheres, give an empty polygon;
- a polar cap and a box across the antimeridian;
- complement(complement(A)) = A, also for a hole that touches the exterior ring;
- B − A = B ∩ complement(A), and A ∩ complement(A) is the boundary of A, for 40 pairs of random stars;
- De Morgan: complement(A ∪ B) = complement(A) ∩ complement(B), and complement(A ∩ B) = complement(A) ∪
  complement(B), which throws when A and B are disjoint. 60 random pairs by default; at
  `-Dcomplement.runs=20000`, 19,814 valid pairs, of which 1,235 disjoint, all pass;
- a fixed grid: vertices on the grid do not move, and others move to their nearest nodes;
- heights are kept.

**`GeographicSelectionTest`** asserts the selected cells before any rounding: the common point of two mixed
collections, a shared boundary, a tangent point, a bent line, a crossing with geometry that is not selected,
coincident parts traversed in reverse, three lines through one point, overlapping collections, a line minus a
point on it, and a polygon with its complement.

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

**Since G16** (`GeographicBenchmark`, n = 1,000, 3 forks, against the commit before G14, which rounded both
operands whole and ran a relate first for operations other than union):

| Operation | Shape | Before | G16 |
|---|---|---|---|
| intersection | noisy polygons | 2,227 µs | 1,333 µs |
| intersection | tiles | 7,607 µs | 1,119 µs |
| union | noisy polygons | 1,986 µs | 1,444 µs |
| union | tiles | 7,139 µs | 1,791 µs |

The arrangement costs about one relate (360 µs and 660 µs for these shapes). It is paid back because only the
selected arcs are rounded, and because arcs meet only at their ends, so the rounder does not search for
crossings. The tiles gain most: almost all of their edges are shared or interior, and are not in the result.

**Disjoint operands** are the case that does not gain: two star polygons of 1,000 vertices that do not meet,
best of 400 runs. The intersection takes 488 µs against 429 µs, because the arrangement keeps the source of every
edge where the earlier check ran a plain relate. The union takes 2,229 µs against 1,960 µs: everything is selected,
and the arrangement comes on top of the rounding. The difference (1,410 against 1,483 µs) and the symmetric
difference (2,236 against 2,457 µs) are slightly faster. Relate itself is unchanged (359 µs and 659 µs on the
benchmark shapes, before and after).

**Against the planar overlay** (measured on 23 December 2026, on the shapes of G6; best of 20 runs after warm-up,
5 at 100,000 vertices, the lower of two runs). `Summation` multiplies two sums as integers since that day
([`geographic-buffer.md`](geographic-buffer.md), §6), and the arrangement no longer tests the rings of one polygon
against each other and sorts along segments by keys ([`geographic-relate.md`](geographic-relate.md), §9); the
figures include both. The geographic overlay is compared with the planar `Overlay` on the same coordinates, read
as planar, and with geographic relate. The figures of G6, before the selection on the exact arrangement, are given
in brackets.

**Two wavy polygons** (radius 10°, a 3 % wave of 17 periods, noise of the order of the vertex spacing), offset by
(3°, 1°). They cross twice.

| Vertices per polygon | intersection | union | planar intersection | planar union | relate |
|---|---|---|---|---|---|
| 1,000 | 2.6 ms (3.9) | 1.9 ms (2.7) | 2.5 ms | 1.3 ms | 0.2 ms |
| 10,000 | 9.2 ms (20) | 11 ms (21) | 7.5 ms | 7.7 ms | 1.2 ms |
| 100,000 | 116 ms (240–250) | 147 ms (270–290) | 118 ms | 116 ms | 13 ms |

**Two concentric wavy polygons** (a 1 % wave of n/20 and n/20 + 1 periods). They cross every 10 vertices.

| Vertices per polygon | Crossings | intersection | union | planar intersection | planar union | relate |
|---|---|---|---|---|---|---|
| 1,000 | 102 | 3.3 ms (5.9) | 2.3 ms (4.2) | 2.5 ms | 1.4 ms | 0.3 ms |
| 10,000 | 1,002 | 18 ms (42) | 18 ms (42) | 12 ms | 12 ms | 3.6 ms |
| 100,000 | 10,000 | 326 ms (600) | 330 ms (620) | 305 ms | 305 ms | 67 ms |

**Many polygons:** a multipolygon of 10,000 squares and a polygon of 1,000 vertices: 65 ms (90), against 55 ms
planar.

The planar figures are from the first measurement of that day; the planar code did not change, and the later
runs gave the same figures within their noise.

**Later on 23 December 2026** the snap rounding got static filters for its hot test, its contact searches skip
pairs with a common vertex, and the box join is pruned ([`geographic-buffer.md`](geographic-buffer.md), §6). On the
same shapes, measured against the code just before: the wavy polygons at 10,000 vertices 8.6 and 10.0 ms (9.1 and
10.7), at 100,000 vertices 103 and 127 ms (109 and 136); the concentric ones at 10,000 vertices 16.5 ms for both
(18.0 and 17.7), at 100,000 vertices 310 and 304 ms (313 and 316); the 10,000 squares 56 ms (62). The results are
the same to the bit.

Analysis:
- The geographic overlay costs 1.0–1.5× the planar one with few crossings, and 1.1–1.6× with many. At G6 it was
  1.3–2× and 2–3×. Earlier on the same day, before the integer products of sums, it was 1.0–1.7× and 1.4–2.1×:
  the concentric polygons took 447 and 433 ms at 100,000 vertices, the wavy union 182 ms and the squares 77 ms.
  With the integer products and before the changes to the arrangement it was 1.1–1.7× and 1.2–1.9×: 376 and
  375 ms, 167 ms and 67 ms.
- The snap rounding of the selected arcs takes the largest share. In a profile of the union at 100,000 vertices,
  taken before the integer products of sums and the changes to the arrangement, which now costs about half as
  much:

  | Phase | Two crossings | 10,000 crossings |
  |---|---|---|
  | the arrangement and the selection | 17 % | 28 % |
  | the snap rounding of the selected arcs, with their crossing points | 31 % | 48 % |
  | the rest of the graph of the result: nodes and stars | 14 % | 8 % |
  | labelling | 20 % | 9 % |
  | assembly | 12 % | 4 % |
  | the conversion of the input | 3 % | 1 % |

- With noise of 400 vertex spacings, two rings cross almost everywhere. Then the planar union of two 100,000-vertex
  polygons already takes seconds, and the geographic one a few times more. Such input is not representative.
