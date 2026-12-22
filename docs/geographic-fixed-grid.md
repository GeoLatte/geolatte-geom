# Geographic fixed grids

*Design note for research item R4 of [`geographic-operations.md`](geographic-operations.md), 21 December 2026.
Revised 22 December 2026 for G12–G16: the overlay now selects its result on the exact arrangement and rounds only the
selection (G16), with the snap rounding of arcs between junctions (G15). The decisions of §12 were taken on
21 December 2026. Status: the grid geometry (`FixedLonLatGrid`), the snap rounding of arcs on a grid
(`GeographicSnapRounder.snapArcs` with a `SnapGrid`), the overlay, `reducePrecision` and the buffer on a grid are
implemented and documented for users, 22 December 2026. The conditioning lemma of §5 (c) is open (§13, §14).*

The planar overlay can snap round its result to a fixed grid with a decimal cell size, such as `Grid.fixed("0.001")`
([`exact-cga.md`](exact-cga.md), *Fixed grids*). This note does the same for geographic geometries: a grid of
longitudes and latitudes that are multiples of a decimal cell size g in degrees, such as 10⁻⁷°. It builds on the
snap rounding ([`geographic-snap-rounding.md`](geographic-snap-rounding.md), cited as *snap §n*; G5 is §1–§13,
G15 is §14) and on the overlay ([`geographic-overlay.md`](geographic-overlay.md), cited as *overlay §n*).

**The main result.** Since G15, an arc of the selection can end at a *junction*: a point that is not a site, which
gets a *candidate* site within ρ and is represented by its *owner*, the site nearest to it. On a fixed grid, **every
end of an arc is treated like a junction**: a vertex is not a site unless it is a grid node, its candidate is the
node it rounds to, and it moves to its owner. The proofs of snap §14.2 then apply unchanged, with the snap radius ρ
set to the covering radius of the grid, about 0.71 g at the equator. What the fixed grid adds is:
- the rounding to nodes and its bound (§3);
- owners for vertices and isolated points, which on the double grid are their own sites (§4);
- the quarter-turn cut of snap §14.4 for arcs with a vertex end that is not a node (§4);
- the constants of the grid in place of those of the double grid (§10).

No new kind of predicate is needed. On a fixed grid, termination no longer depends on the open accuracy of the
anchor construction (§5).

## 1. Purpose

Lon/lat data is stored and exchanged with a fixed number of decimals: 6 or 7 in GeoJSON files, many databases and
tile pipelines. The overlay on the double grid computes crossings to about 15 significant digits. Rounding them
afterwards, one coordinate at a time, can make edges cross, collapse rings and flip orientations, so the result is
no longer valid. Data that is meant to coincide, such as a border digitised twice, also differs by about one unit
in the last decimal, and on the double grid every such difference becomes a sliver.

Snap rounding to the grid itself gives a valid result whose coordinates are short decimals, and merges such
differences. It also gives the geographic operations the `Grid` overloads that the planar ones already have.

## 2. The grid

- **Cell size.** g is a decimal number of degrees with 10⁻¹⁰ ≤ g ≤ 1, such that 90/g is an integer (decision D3,
  §12). Then 180 and 360 are also multiples of g, so the poles and ±180° are grid values. Examples: 10⁻⁷, 5·10⁻⁶,
  0.25, 1.
- **Nodes.** A node is ℓ = (λ, φ) with λ = k g and φ = j g, for integers k and j with −180 < k g ≤ 180 and
  |j g| ≤ 90. It is represented by the doubles nearest to k g and j g, as on the planar fixed grid. These are
  within 2⁻⁴⁶° of the decimal values, because doubles below 256 are 2⁻⁴⁵ apart.
- **Vector.** The position of a node is V(ℓ) = `NVector.of`(ℓ), the vector with exact products of the computed
  sines and cosines ([`geographic-kernel.md`](geographic-kernel.md) §1, G12). Its direction is within
  e_V = 4.9166·10⁻¹⁶ rad of the exact normal U(ℓ). Nodes with the same longitude lie in one plane, so the
  meridians of the grid are exact great ellipses; its parallels are not.
- **Poles.** All nodes with φ = ±90 have the same vector (0, 0, ±1) and are one site (overlay §3). Their longitude
  is 0 (decision D5).
- **Antimeridian.** Longitude −180 is not a node; it rounds to 180, which has the same vector.
- **Rounding a lon/lat.** round(λ, φ) = (k g, j g) with k = ⌊λ/g + ½⌋ and j = ⌊φ/g + ½⌋, computed exactly from
  the doubles (as `Grid.round`), with k g = −180 replaced by 180, and λ = 0 at the poles. Since 90/g is an integer,
  |j g| ≤ 90.

Distances are angles between normals, as in the snap note. On these normals, the lon/lat grid is a regular grid on
the unit sphere in geodetic coordinates, so the analysis below is exact spherical trigonometry. A normal angle θ is
at most θ·a²/b on the WGS 84 ellipsoid (snap §1).

## 3. Rounding a position, and the covering radius

Nodes are made from positions in two ways:
- an **input vertex or point** carries its lon/lat doubles, which are rounded exactly;
- a **constructed position** (a junction, a quarter point, or an anchor) is first a double vector p: `round`(X)
  for the exact vector X of a junction or quarter point (snap §14.1), or the rounded bisector point β̃ for an
  anchor. Its largest component has a magnitude in [1/4, 2]. Its lon/lat is computed with `toLatLon`(p) and then
  rounded.

The node is a function of the position alone: of the lon/lat doubles of a vertex, and of the ray of X for a
junction, because `round` is (snap §14.1). This is what snap §14.3 needs for the claim that only the selection
counts.

**Theorem 1.** Let q be the node that is computed for a position p in either way. Then ∠(p, V(q)) ≤ r_G, with

  r_G = 2 asin(½ √(A² + B²)) + 2 e_V,  A = B = (g/2 + 8.5·2⁻⁴⁵) · π/180.

*Proof.* Let ℓ* = (λ*, φ*) be the exact lon/lat of the direction of p, and q = (λ_q, φ_q) the node as doubles.
- **Per coordinate.** For a constructed p, `toLatLon` is within 6 doubles of λ* and 8 doubles of φ*
  ([`geographic-snap-bound.md`](geographic-snap-bound.md) §3 and §4.3, which require the range of p stated above;
  for subnormal angles the absolute error is far smaller), so within 8·2⁻⁴⁵°. Rounding moves by at most g/2, and
  the node's doubles are within 2⁻⁴⁶° of k g and j g. Hence |λ_q − λ*| ≤ g/2 + 8.5·2⁻⁴⁵°, with the difference
  taken modulo 360, and the same for φ. For an input vertex, the carried lon/lat replaces `toLatLon`, with no
  conversion error; the direction of p = V(ℓ) is within e_V of U(ℓ).
- **Distance.** By the haversine formula, hav ∠ = hav Δφ + cos φ* cos φ_q hav Δλ ≤ hav B + hav A, and
  hav x ≤ x²/4. So ∠(U(ℓ*), U(q)) ≤ 2 asin(½ √(A² + B²)). At a pole, cos φ_q = 0 and the longitude drops out.
- **Vectors.** ∠(p, V(q)) ≤ ∠(p, U(ℓ*)) + ∠(U(ℓ*), U(q)) + ∠(U(q), V(q)). The last term is at most e_V, and the
  first is 0 for a constructed p and at most e_V for an input vertex. ∎

The bound is reached near the equator, at a cell corner. Every node rounding is checked exactly, against a radius
r_C ≥ r_G (below), as `LonLatGrid.snap` checks its radius. The theorem shows that the check cannot fail; a failure
would throw.

**The window bound of R4.** On the double grid the conversion error of `toLatLon` is as large as the cell, so
`LonLatGrid.snap` needs a window of 13 × 17 candidates, which is not proven sufficient for every input (R11). On a
decimal grid with g ≥ 10⁻¹⁰° the conversion error is at least 400 times smaller than the cell, and Theorem 1
absorbs it into r_G. **The window is a single node**: no search is needed, and the rounded node is not required to
be the nearest one. So the open step of the window theorem does not affect fixed grids.

**Radii.** With e_X = `CROSSING_ERROR` = 1.1103·10⁻¹⁶ and e_β the error of the bisector point:
- r_X = r_G + e_X: from a junction or quarter point to its candidate;
- ρ_F = r_G + e_β: from the bisector point to its anchor;
- **ρ = (1 + 10⁻³) r_G**, the snap radius. So ρ ≥ r_X, and ρ_F < ρ as long as e_β < 10⁻³ r_G, which is at least
  1.2·10⁻¹⁵ (§5 (c)).

| g (degrees) | r_G (rad) | ρ on WGS 84, at most | κρ | half diagonal of an equatorial cell |
|---|---|---|---|---|
| 10⁻¹⁰ | 1.2411·10⁻¹² | 0.0080 mm | 0.0087 mm | 0.0079 mm |
| 10⁻⁹ | 1.2348·10⁻¹¹ | 0.079 mm | 0.087 mm | 0.079 mm |
| 10⁻⁸ | 1.2342·10⁻¹⁰ | 0.79 mm | 0.87 mm | 0.79 mm |
| 10⁻⁷ | 1.2341·10⁻⁹ | 7.9 mm | 8.7 mm | 7.9 mm |
| 10⁻⁶ | 1.2341·10⁻⁸ | 79 mm | 87 mm | 79 mm |
| 10⁻⁵ | 1.2341·10⁻⁷ | 0.79 m | 0.87 m | 0.79 m |
| 10⁻³ | 1.2341·10⁻⁵ | 79 m | 87 m | 79 m |
| 1 | 1.2341·10⁻² | 79 km | 87 km | 79 km |

κρ is the deviation bound of the snap note, with κ = 1.1. For g ≥ 10⁻⁹ the corrections in r_G are below 10⁻³ of the
cell, so ρ is, to that accuracy, the half diagonal √2·g/2 of an equatorial cell.

**Rigorous constants.** The radii are defined by their thresholds, squared sines that are doubles (snap §9). For
g ≤ 1°, 2 asin(y/2) ≤ y(1 + 10⁻⁴) with y = √(A² + B²), so r̄_G = √(A² + B²)(1 + 10⁻⁴) + 2 e_V is an upper bound on
r_G. It is computed in `BigDecimal` with upper bounds on π and √2. Then, each rounded in the safe direction:
- the rounding check uses s_C = r̄_G² rounded up. Its radius r_C = asin √s_C is at least r_G, and replaces r_G in
  r_X and ρ_F above;
- sin²ρ is ((1 + 10⁻³) r̄_G)² rounded up, so ρ ≥ (1 + 10⁻³) r̄_G. Since asin has a derivative of at least 1,
  ρ − r_C ≥ √(sin²ρ) − √s_C ≥ (10⁻³ − 2⁻⁵²) r̄_G, which is at least 1.2·10⁻¹⁵, more than e_X and e_β;
- sin²(κρ) is bounded by κ² sin²ρ, rounded up, since κ sin t ≥ sin κt for κ ≥ 1;
- the separation of snap §6 is checked at ((1 − 10⁻⁶)(√(sin²ρ) − √s_C − e_β))², rounded down, whose angle is at
  most ρ − r_C − e_β = ρ − ρ_F.

No transcendental function is evaluated; the square roots are taken in `BigDecimal` with directed rounding.

## 4. Snap rounding on the grid

The snap rounding of arcs (snap §14) stays as it is: sites, hot regions H(s) = V(s) ∩ cap(s, ρ), owners, chains,
chords, the empty-sliver test ES, anchors and the quarter-turn cut. On a fixed grid it differs in these points.

1. **Ends.** Every end of an arc has a candidate, the node it rounds to (§3):
   - a **vertex** is rounded from its lon/lat. A vertex that is itself a node is its own candidate, at distance 0,
     and so its own owner: a site, as on the double grid;
   - a **junction** is rounded from the lon/lat of `round`(X), its vector on the double grid.
2. **Isolated points** of the selection get a candidate in the same way, and move to their owner.
3. **Owners.** Every end and point is represented by its owner: the site nearest to it, with ties broken by ≺, as
   for junctions in snap §14.1. Its own candidate is a site within r_G, so D(a) ≤ r_G ≤ ρ and a ∈ H(o(a)). The
   owner is usually the candidate, but can be another site that is nearer, such as the candidate of a junction in
   the neighbouring cell (decision D2). The owner is a function of the position, so a vertex that ends several
   arcs, or that is also a point, has one owner.
4. **Sites** are the candidates of all ends and points, the candidates of quarter points, and anchors. Equal vectors
   are one site. Input vertices that are not nodes are not sites.
5. **The quarter-turn cut** of snap §14.4 applies to every arc of a quarter turn or more that has an end which is
   not a node: a junction, or a vertex that is not a node. Such an arc is cut at M = n × P, a quarter turn from its
   start P. An arc whose two ends are nodes is not cut: both ends are sites, and the snap rounding applies to it for
   every length below π, as on the double grid. **Edges of any length below π are therefore accepted**; the
   restriction L < π − 2ρ of the first version of this note is not needed.
6. **Anchors** are nodes: the node of the bisector point β̃ (§3).
7. **Constants.** The radii of §3 replace those of the double grid in every test (§10). The tests themselves take
   the radius as a parameter.

The chain of an arc runs from the owner of its start to the owner of its end. The vertices of the rounded result
are the owners of the ends and points, plus the chain sites in between. All are nodes.

**Whole edges.** The buffer still builds its graph from chains of whole edges (snap §13, overlay §3). Those are not
extended to the grid; the buffer reaches the grid through `reducePrecision` (§7).

## 5. The proofs

**What carries over.** The proofs of snap §14.2 use only these properties of an end X that is not a site: it has a
candidate within ρ, so D(X) ≤ ρ and X ∈ H(o(X)); its owner is the nearest site, with the tie order; and all arcs
at X use the same owner. A vertex end on a fixed grid has all three (§4, points 1 and 3). So:
- Lemma 1 (order), Lemma 2 (candidates, sector, envelope), the chain of two sites, Lemma 4 (ES), the theorem and
  guarantee 3, and the bound of snap §8 hold as in snap §14.2 (a)–(f), with "junction" read as "end that is not a
  site".
- The sector condition |g| + 2ρ < π of Lemma 2 holds after the quarter-turn cut (§4, point 5). For an arc whose
  ends are both nodes, they are sites, and G5 applies as it stands.
- The collapse of an arc whose ends have one owner (snap §14.1) applies to vertex ends as well.

**(a) Moved points.** On the double grid a point of the selection is a site and does not move. On a fixed grid it
moves to its owner. Lemma 7: let p be a point of the selection, and Γ the boundary arcs of E. Either o(p) lies on a
rounded arc, or o(p) lies on the same side of the rounded boundary Γ′ as p of Γ.

*Proof.* The arc [p, o(p)] lies in the closure of H(o(p)), since Voronoi cells and caps are convex and contain
o(p). If an arc of Γ crosses it, that arc meets the hot region, o(p) is a site of its chain, and lies on Γ′.
Otherwise p and o(p) are on the same side of Γ, and o(p), a site that Γ′ does not pass through, keeps its side
(snap §14.2 (e)). Ties on the boundary of H(o(p)) are resolved by ≺, as in the snap note. ∎

**(b) Anchors and owners.** An anchor can be nearer to a vertex, a point or a junction than its current owner.
Then the owner changes, and the chains of all arcs at that end are computed again, as for junctions in snap §14.2
(g). The theorem applies to the final set of sites, with the owners for that set.

**(c) Termination.** On the double grid, termination depends on the separation of anchors (snap §7), and so on a
certified accuracy e_β of the bisector point, which is open (R11). On a fixed grid it does not:
- Each anchor is a node. Before it is added, it is checked exactly not to be a site already; if it is, the
  procedure throws.
- So each round adds a node that is not yet a site, or throws. There are finitely many nodes, so the procedure
  ends.

What still depends on e_β is only whether the check can fire. By Lemma 6 of the snap note it cannot if
e_β < 10⁻³ r_G, a margin at least ten times the 1.12·10⁻¹⁶ that holds when 80 digits resolve b̂ − ĉ
([`geographic-kernel.md`](geographic-kernel.md) §4). The known failure of 80 digits needs a site such as
(0, 10⁻⁶⁰), with components far below any node of a grid with g ≥ 10⁻¹⁰°. A lower bound on the separation of
nodes, and on their nonzero components, should therefore bound the conditioning of the bisector for chain sites on a
fixed grid. Proving that is part of F2; it would close the anchor part of R11 for fixed grids.

**(d) Only the selection counts.** The claim of snap §14.3 carries over: the node of an end is a function of its
position (§3), the owner a function of the sites, and the quarter point a function of the start and the great
ellipse. Anchors keep the caveat of snap §14.3: the bisector point is computed from the edge, and an anchor can
depend on it if β is within about 10⁻⁷⁸ of a rounding boundary. On a fixed grid that boundary is a cell boundary
instead of the boundary between two doubles; the caveat is the same.

**Identity.** A selection whose vertices are all nodes, without junctions, and with no vertex within ρ of an arc that
does not end at it, is returned unchanged: every end is its own owner, and every chain is (a, d).

## 6. Guarantees

Write E for the exact result of an operation, as in overlay §1. On a fixed grid with cell size g:
1. **The operation is decided on the input,** before anything is rounded, and **only E is rounded**, as on the
   double grid (overlay §1).
2. **Vertices.** Every vertex of the result is a node of the grid. A vertex or point of E moves to its owner, at
   most ρ away. A junction moves at most ρ, and an anchor lies within ρ_F of its arc.
3. **Distance.** Every arc of E is replaced by a chain within κρ of it, ends included, and the other way round.
4. **Connected.** Parts of E that meet in a point meet in the owner of that point.
5. **Topology.** Sites keep their side of every rounded cycle that does not pass through them, and points of E keep
   their location or land on the rounded boundary (§5 (a)).
6. **Validity.** The result is valid under the rules of `isValid`, and is a closed point set.
7. **Collapse.** Parts of E within ρ of each other can snap onto common sites, and parts thinner than about κρ can
   collapse. An arc whose ends have one owner disappears; a polygon or line whose vertices all have one owner
   becomes a point, or vanishes if a higher dimensional part of the result absorbs it. Collapsed parts are dropped,
   as on the double grid (overlay §3) and on the planar fixed grid.
8. **Termination** (§5 (c)).

Not guaranteed, as on the planar fixed grid: idempotence. An edge of the result can pass within ρ of another of its
vertices, so rounding the result again can snap that edge onto it.

## 7. Overlay, precision reduction and buffer

**Overlay.** The order of G16 applies: select on the exact arrangement, then round the selection, now to the grid.
Only the snap rounding changes (§4); the arrangement, the selection and the runs do not.
- **Reference position.** R must be farther than ε from the input, with ε = 10⁻¹³ now. Lemma 1 of overlay §4
  needs ε > κρ. Take ε = max(10⁻¹³, 2κρ), and pad the box query accordingly (`SIN2_REFERENCE`, `REFERENCE_BOX`).
  R is still found by rejection sampling; for a coarse grid and input that covers the globe densely there may be
  no such R, and the overlay then throws. The upper bound of D3 keeps this rare.
- **Lemma 1 of overlay §4** (the rounded boundary has the depth of E at R) holds as written. Its proof already
  uses the connectors [X, o(X)] at junctions. On a fixed grid there are connectors at vertex ends too, and they
  cancel in the same way, because the two arcs at a vertex use the same owner.
- **Points** of E move to their owner (§5 (a)).
- **Z and M.** A node takes the Z and M of a vertex of a selected chain, or of a selected point, that it owns.
  Where it owns several, the first run counts, as in overlay §7. A node that owns only junctions, quarter points
  or anchors takes values interpolated along its run, as now.
- **Assembly** (overlay §5 and §6) does not depend on the grid.

**Precision reduction.** `reducePrecision(geometry, grid)` is the unary union on the grid, as in the plane: the
selection is the whole geometry, and its boundary, lines and points are rounded.

**Buffer.** The buffer unites its pieces in a graph of whole edges (overlay §3), which §4 does not extend. On a fixed
grid it is reducePrecision(buffer on the double grid, grid). The result is valid and on the grid, and lies within
κρ + 1.1·10⁻¹⁵ rad of the union of the pieces. It is no longer proven to lie inside the buffer distance, which is
also what the planar fixed grid promises ([`exact-cga.md`](exact-cga.md), *Buffer*).

**Relate, validity and measures** work on the input doubles and are not affected.

## 8. Comparison with the planar fixed grid

The planar fixed grid (JTS, and `Grid.fixed` in `Overlay`) is Hobby's snap rounding: an edge snaps to the node of
every *hot pixel*, a grid cell that contains a vertex or crossing, that it passes through. The design here differs
in two ways.
- **Caps instead of cells.** A hot region is a cap of radius ρ around a site, cut by the Voronoi diagram of the
  sites. At the equator the cap is the circumscribed circle of the cell, so slightly more snaps than in JTS. Away
  from the equator, the cells get narrower in longitude (cos φ), but the caps do not. The snap tolerance is
  therefore the same everywhere on the ground, about 0.71 g·111 km (decision D1).
- **Owners instead of own cells.** A vertex moves to the nearest site, not necessarily to the node of its own
  cell (decision D2). It moves at most ρ either way.

**Why not lon/lat cells.** A lon/lat cell is not convex on the sphere: its side along the parallel nearer to the
pole bends away from the great circle, so a great arc between two points of that side leaves the cell. Hobby's
argument and the proofs of the snap note both need convex regions. Cells with great-arc sides through the same
corners do tile the sphere and are convex, but their corners (k g ± g/2) are not doubles, so every cell test would
compare with transcendental vectors. That would need new predicates and a new topology proof, and still not
reproduce JTS on lon/lat data. The caps reuse the proven machinery of the snap note.

## 9. API

- **Reuse `Grid`.** `Grid.fixed(g)` is read in the units of the CRS, which the geographic operations already
  require to be degrees. `Grid.DOUBLE` keeps the behaviour of today.
- **New overloads on `GeographicGeometryOperations`,** as on `ProjectedGeometryOperations`:
  - `intersection`, `union`, `difference`, `symmetricDifference` and `unaryUnion` with a `Grid`;
  - `reducePrecision(geometry, grid)`;
  - `buffer(geometry, distance, parameters, model, grid)`.
- **Checks.** A grid whose cell size violates D3 throws an `IllegalArgumentException`.
- **`Precision` is a different thing.** `GeographicGeometryOperations.Precision` is about tolerant *decisions*
  (plan §5); a grid only rounds the *output*. All decisions stay exact on a fixed grid.

## 10. Implementation

**The grid (F1).** `FixedLonLatGrid` (package `cga.geographic.exact`) implements §2 and §3: `node` rounds a
longitude and latitude, `snap` rounds a vertex or a constructed vector to its node and checks the distance against
s_C, and `isNode` tells whether a vertex is its own node. It provides the thresholds `sin2Covering`, `sin2Rho`,
`sin2Deviation` and `sin2Separation` of §3, and upper bounds on the angles (`coveringRadius`, `rho`, `deviation`)
for floating point filters.

**The snap rounder (F2).** `GeographicSnapRounder.snapArcs` takes a `SnapGrid`: `SnapGrid.DOUBLE`, with the
constants of the double grid, so that the results there do not change, or `SnapGrid.fixed(FixedLonLatGrid)`. On a
fixed grid, an end of an arc that is a vertex but not a node, and a point that is not a node, become a `Junction`
that carries the vertex. Its candidate is the node of the vertex's longitude and latitude. All ends and points at
one position share one junction, found by the factors of the vector, so they have one owner. The rest of the
procedure is that of the junctions of G15. The whole edges of `snap` (the buffer) stay on the double grid.

| Double grid | Where | On a fixed grid |
|---|---|---|
| `LonLatGrid.snap`(`round`(X)) for a junction candidate (`register`) | `GeographicSnapRounder` | `FixedLonLatGrid.snap`(`round`(X)): the node of its toLatLon, checked against s_C |
| a vertex end or point is its own site | same | a node is its own site; another vertex or point is a junction, with its node as candidate |
| quarter cut only for arcs with a junction end (`quarter`) | same | the same rule; a vertex end that is not a node is a junction |
| `SIN2_RHO` = 10⁻³⁰ | same | `sin2Rho` (§3) |
| `SIN2_DEVIATION` = 1.21·10⁻³⁰ | same | `sin2Deviation` |
| `SIN2_SEPARATION` = 2.1·10⁻³² | same | `sin2Separation`; termination by the check that an anchor is not yet a site |
| `JUNCTION_REACH` = 4·10⁻¹⁵ (chord) | same | ρ̄ (1 + 10⁻⁹) + 10⁻¹⁵, with ρ̄ = `rho()` ≥ ρ |
| the hash cells of the junctions (`CELL` = 2²⁰, `CELL_PAD` = 10⁻¹⁴) | same | a power of two no smaller than the reach, at most 2²⁰ per unit, padded by the reach; the cells that find equal sites stay |
| the box of a site in the query for nearby edges, padded by 10⁻¹⁴ | same | also padded by ρ̄ + κρ̄ + 10⁻¹⁵, since the owners at the ends of an arc can lie ρ beyond them |
| the distance filter, 10⁻¹⁵·√(…) + 2.4·10⁻¹⁵ | same | the same with κρ̄ + 1.3·10⁻¹⁵ in place of 2.4·10⁻¹⁵ = κρ + 1.3·10⁻¹⁵, with κρ̄ = `deviation()` |
| `SIN2_REFERENCE` = 10⁻²⁶, `REFERENCE_BOX` = 1.1·10⁻¹³ | `GeographicOverlayGraph` | ε = max(10⁻¹³, 2κρ) (F3) |

The padding of the box was not in the first version of this note. On the double grid the fixed padding of the box
tree, 10⁻¹⁴, covers ρ + κρ; on a fixed grid it does not.

The filters that are geometric, not tied to ρ, stay: the quarter-turn filter (â·d̂ > 0.02) and the window of 60°
around the middle of an arc (snap §14.4). For g ≤ 1°, κρ < 0.8°, so every site within κρ of an arc of at most a
quarter turn lies within 46° of its middle, well inside the window.

**Owners of vertices.** `compareDistances(x, a, b)` decides owners for an exact vector x. For a vertex, x is its
`NVector`, whose components are exact products. In the common case the candidate is the only site within reach,
and it is the owner without exact arithmetic, as for junctions now.

**The overlay (F3).** `GeographicOverlay` has overloads with a `Grid` for `intersection`, `union`, `difference`,
`symDifference`, `unaryUnion` and `overlay`, and `reducePrecision(geometry, grid)`, which is `unaryUnion` on the
grid. `GeographicGeometryOperations` declares the same overloads (with `symmetricDifference`), as abstract methods
like its other overlay operations, and `DefaultGeographicGeometryOperations` implements them with
`GeographicOverlay`. `SnapGrid.of(Grid)` reads the cell size in degrees; `FixedLonLatGrid.of` throws the
`IllegalArgumentException` of D3.
- **Reference position.** `GeographicOverlayGraph` takes the `SnapGrid`. On a fixed grid with 2κρ̄ > 10⁻¹³, R
  must lie farther than ε = 2κρ̄ from the input, with κρ̄ = `deviation()`; the threshold is ε² ≥ sin²ε, and the
  box is padded by 1.1 ε. Otherwise the constants of the double grid stay. The search for R now stops after
  100 000 random positions, on every grid, and throws an `IllegalArgumentException`. On the double grid, where
  only positions within 10⁻¹³ of the input are rejected, it does not stop in practice.
- **Z and M** need no change: the measures of a vertex of a selected chain, or of a selected point, go to the
  first site of the chain that starts at it, which on a fixed grid is its owner; the first run counts. Other
  nodes get values interpolated along their run.

**The buffer (F4).** `GeographicBuffer.buffer(geometry, distance, parameters, model, grid)` is the buffer on the
double grid on `Grid.DOUBLE`, and otherwise `reducePrecision` of it (§7). It checks the cell size before it builds
the buffer. `GeographicGeometryOperations` declares the overload as an abstract method, implemented in
`DefaultGeographicGeometryOperations`. The grid adds little: rounding a result of a few thousand vertices is cheap
compared with building the buffer. For a wavy ring with a buffer of 1 km (one machine, 22 December 2026):

| Vertices | Double grid | 10⁻⁷ | 10⁻⁵ | 10⁻³ |
|---|---|---|---|---|
| 1 000 | 13 ms | 16 ms | 15 ms | 12 ms |
| 10 000 | 40 ms | 46 ms | 44 ms | 46 ms |
| 10 000, −1 km | 45 ms | 50 ms | 47 ms | 51 ms |
| 100 000 | 149 ms | 150 ms | 147 ms | 150 ms |

On 10⁻³ the results have 10 to 24 % fewer vertices: vertices less than about a cell apart share an owner.

**Cost.** Chains get longer, because more sites lie within ρ of an arc. This is inherent to fixed grids and has the
same cause in the plane. Anchors did not arise in random arrangements on the grid, only in input built for them
(§11).

Timings of a union and an intersection of two wavy rings (one machine, after warm-up, 22 December 2026), whose
vertices are not nodes:

| Vertices per ring | Double grid | 10⁻⁷ | 10⁻⁵ | 10⁻³ |
|---|---|---|---|---|
| 1 000 | 2.9 ms | 3.3 ms | 2.3 ms | 2.4 ms |
| 10 000 | 12 ms | 15 ms | 16 ms | 20 ms |
| 100 000 | 168 ms | 204 ms | 223 ms | 280 ms |

On 10⁻³ the vertices of the rings of 100 000 vertices are about 3·10⁻⁴ degrees apart, a third of a cell, and the
results have 44 % fewer vertices.

The first implementation took 55 ms and 636 ms on 10⁻⁷, and 1 504 ms for 100 000 vertices on 10⁻³: 70 % of the
time went to the interval filters of `compareHeight`, which attaches the owners of the ends to an arc, and of
`chordExceeds`, which checks each chord. On the double grid an edge ends in its own vertices, which are known
contacts, so neither runs. A floating point filter with a proven error bound now decides these predicates, and
`compareDistance`, before the interval filters (`HeightFilter`, [`geographic-kernel.md`](geographic-kernel.md)
§3.4). On 10⁻³ the owners of vertices were also compared on their exact vectors, without a filter; they are now
compared with the vertex itself.

## 11. Verification

- **Theorem 1:** a test of the rounding bound, in the style of `SnapBoundTest` (`FixedLonLatGridTest`, F1):
  - random positions, and constructed worst cases: cell corners at the equator, near ±180°, and near the poles;
  - halves (λ/g + ½ an integer) and positions whose `toLatLon` lands on either side of a half;
  - junction vectors from `round`, and the same junction from different pairs of edges (one node);
  - every g of the table in §3.

  It also checks the exact rounding next to halves, the radii of §3 against values computed to 70 digits, and the
  table. With 20 000 samples per set (1.4 million positions over ten grids), the largest distance is 0.9945 r_G for
  g = 10⁻¹⁰, 0.99995 r_G for 10⁻⁸, and closer to r_G for coarser grids, always at an equatorial cell corner. So the
  bound is tight.
- **Snap rounding of arcs** (`GeographicSnapRounderGridTest`, F2). Its exact property checks follow snap §12 and
  §14.7:
  - every site of the output is a node;
  - the chain of an arc starts and ends at the owners of its ends, and every point is represented by its owner;
    the owner is the nearest of all sites (by `compareDistances` on the exact vector) and lies within ρ, and a
    vertex that is a node is its own owner;
  - chain sites lie within ρ of the edge, and chords within κρ of its great ellipse;
  - chords meet only in common sites;
  - every site within κρ of an edge keeps its side of every chord of that edge between whose ends it lies.
- **Grid configurations,** in the same test:
  - input already on the grid (identity), and a node within ρ of another arc, which that arc snaps onto;
  - vertices and points that move to their nodes, and a point at a vertex, with the same owner;
  - a vertex nearer to another node than to its own (D2): (0.45, 60.4997) on a 1° grid is nearer to (0, 61) than
    to (0, 60), because the parallels converge;
  - an arc of nearly a half turn between two vertices that are not nodes (cut), and between two nodes (not cut);
  - a chord that deviates more than κρ and gets an anchor, which is a node;
  - a polygon smaller than a cell, which collapses to a point;
  - poles and the antimeridian, with input longitudes of −180 and the longitude 0 at the poles;
  - the arcs at a crossing on a 10⁻⁷ grid, which end at the owner of the junction;
  - random polylines and rings, split at their crossings, and random points, on grids of 1°, 0.25°, 10⁻³, 10⁻⁷
    and 10⁻¹⁰, in regions of 2 to 40 cells; the same input on the double grid as a control.
- **Not tested:** an anchor whose node is already a site (the check of §5 (c)). Forcing it needs a perturbed
  bisector.
- **Overlay** (`GeographicOverlayGridTest`, F3). Each of the four operations on random star polygons (grids of
  0.25°, 10⁻², 10⁻⁴, 10⁻⁷ and 10⁻¹⁰) and on a polygon with lines and points (0.25°, 10⁻³, 10⁻⁷) is compared with
  the result on the double grid, which lies within 1.1·10⁻¹⁵ rad of the exact result. Every result:
  - is valid, and has only nodes as vertices;
  - has every vertex within κρ̄ + 10⁻¹⁴ of the boundary, lines or points of the result on the double grid;
  - has an area within 2(κρ̄ + 10⁻¹⁴) L of that result, L the length of its boundary and lines, plus a term for
    the ends of the bands;
  - can be reduced to the grid again, with a valid result on the grid.
- **Overlay configurations,** in the same test:
  - input on the grid, unchanged, and crossings of parallels and meridians within ρ of their nodes;
  - vertices and points that move to their nodes;
  - disjoint operands closer than ρ: the intersection is empty, the union one polygon;
  - a polygon and a line smaller than a cell, which collapse and are dropped, also next to a larger polygon;
  - a spike thinner than ρ, which drops out of its polygon, and a sliver between two polygons, which closes;
  - the antimeridian, a pole vertex at another longitude than 0, and an input longitude of −180;
  - the heights of vertices that move to their nodes, and of a crossing, interpolated along the first operand;
  - points every 2° on a 1° grid: no position lies farther than 2κρ from them, so the overlay throws;
  - cell sizes that D3 does not allow, and the double grid as the default.

  The API test (`GeographicGeometryOperationsTest`) checks the overloads of `GeographicGeometryOperations`. A run
  with 150 random cases per test (`-Doverlaygrid.runs=150`) did about 7 800 overlays on the grids, and reduced
  each result again, without a failure.
- **Copies with different decimals.** Two copies of a polygon of 40 vertices, rounded to 7 and to 6 decimals,
  united on a 10⁻⁶ grid: the union has no holes. It is not the copy with 6 decimals, however. Where a 7th decimal
  is 5, the copy rounds half even and the grid to the nearest node, so the two copies can have different nodes for
  one vertex, and the union keeps an ear of one cell there. In 12 of 200 such unions an ear was pinched off as a
  triangle that touches the rest in a node. The planar fixed grid does the same, in 3 of 200 unions of the same
  coordinates: its cells reach 0.5 g from their grid points along the axes, the caps 0.71 g in every direction.
  The test checks that every such part is smaller than a cell and touches the rest in a point.
- **Buffer** (`GeographicBufferGridTest`, F4). Buffers of points, lines with every style, polygons with a hole,
  erosion, distance 0, random star polygons and lines (grids of 10⁻⁷ to 0.05°) are compared with the buffer on
  the double grid as the overlay above: valid, polygonal, with only nodes as vertices, within κρ̄ + 10⁻¹⁴ of it,
  and with an area within the band. The oracle of `GeographicBufferTest` (the certified distance of G7) checks
  sample points, with the margin of κρ̄ on the ground, at most 6.4·10⁶ m times the angle (a²/b, the largest
  radius of curvature): with round joins and caps every point of the result lies within d plus the margin, and
  with caps and joins that are not flat or bevelled, every point within d_in minus the margin is in the result.
  For d < 0 the depth in the polygon, negative outside it, is at least d_in minus the margin in the result: an
  eroded result on a coarse grid can reach outside the polygon. Also: a hole that closes, a buffer of 100 m on a
  grid of 0.01° that collapses (also next to a polygon that remains), the pole and the antimeridian, empty input,
  disallowed cell sizes, the double grid as the default, and the API. A run with 1 000 random cases
  (`-Dbuffergrid.runs=1000`) passed.
- **Stress (scratch):** the random arrangements above give no anchors: an anchor needs sites near ρ from a chord
  of tens of degrees. A scratch run built for them took long arcs (60° to 88°) whose ends are not nodes, with
  short arcs from nodes chosen by the exact height predicate: at 0.9 to 1.0 ρ from the arc near its ends, and at
  1.0 to 1.12 ρ in between. On grids of 10⁻⁷, 10⁻⁵, 10⁻³ and 0.25°, 80 000 cases (22 December 2026) gave 11 742
  anchors, at most one per case, so no cascades. Every case passed the property checks above, and neither the
  separation check nor the check of §5 (c) fired. Snapping took about 18 µs per case.

## 12. Decisions

Taken on 21 December 2026, as recommended in this note. The revision of 22 December changes none of them.

- **D1: hot regions are caps.** Caps of radius ρ ≈ 0.71 g (in normal angle), cut by the Voronoi diagram of the
  sites, with the same ground tolerance everywhere. Rejected: cells with great-arc sides (§8), which are closer to
  JTS but need new predicates and proofs.
- **D2: a vertex moves to its owner,** the nearest site, which may differ from its own rounded node. Rejected:
  always the own node. That breaks the chain argument: the chain of an arc starts at the owner of its first end,
  which would then need an extra edge to the own node. Since G15, junctions on the double grid work this way too.
- **D3: allowed cell sizes.** A grid that violates one of these throws an `IllegalArgumentException`:
  - g divides 90, so that the poles and ±180° are nodes. This excludes for example 0.7 and 7.
  - g ≥ 10⁻¹⁰° (11 µm). The doubles near 180 are 2.8·10⁻¹⁴ apart, so much finer grids cannot be represented, and
    10⁻¹⁰ keeps the corrections in r_G below 1 % of the cell.
  - g ≤ 1° (111 km). Larger grids make the reference position of the overlay hard to find, and make almost every
    arc snap.
- **D4: API.** Reuse `Grid`, read in degrees (§9).
- **D5: the longitude at the poles is 0,** so that the output depends only on the position. Rejected: the rounded
  longitude of the first input vertex that the pole owns, which would keep the input's longitude.
- **D6: scope.** Overlay and `reducePrecision` first (F1–F3); the buffer overload (§7) as a second step (F4).

The revision changed two things that were not decisions: edges close to a half turn are cut instead of rejected
(§4, point 5), and the buffer reaches the grid through `reducePrecision` instead of through a union of its pieces on
the grid (§7).

## 13. Phases

| Phase | Content |
|---|---|
| F1 | Grid geometry: the rounding of §2 and §3, the radii with directed rounding, the Theorem 1 test. **Done** (22 December 2026) |
| F2 | `snapArcs` with a grid parameter: candidates and owners for vertex ends and points, the quarter cut for vertex ends that are not nodes, anchors as nodes with the check of §5 (c), the constants of §10; the double grid unchanged. **Done** (22 December 2026), except the conditioning lemma of §5 (c) |
| F3 | Overlay on the grid: the reference distance, Z and M, the API overloads and `reducePrecision`. **Done** (22 December 2026) |
| F4 | Buffer on the grid, through `reducePrecision`. **Done** (22 December 2026) |
| F5 | Documentation: the manual, the migration guide, the status of R4 in the plan. **Done** (22 December 2026) |

F1 and F2 can be checked without the overlay, with the property checks of §11.

## 14. Open steps

- **Anchor accuracy (R11).** On a fixed grid it no longer affects termination, only whether the check of §5 (c)
  can fire. The conditioning lemma that would exclude that is open.
- **Anchors as a function of the great ellipse** (snap §14.3): unchanged by the grid.
- **The exact check of the output** (snap §13) stays in place on the grid. It verifies that rounded arcs meet only
  at shared sites, on every result.
