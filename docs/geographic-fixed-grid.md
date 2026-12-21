# Geographic fixed grids

*Design note for research item R4 of [`geographic-operations.md`](geographic-operations.md), 21 December 2026.
Status: design, not implemented. The decisions of §12 were taken on 21 December 2026.*

The planar overlay can snap round its result to a fixed grid with a decimal cell size, such as `Grid.fixed("0.001")`
([`exact-cga.md`](exact-cga.md), *Fixed grids*). This note does the same for geographic geometries: a grid of
longitudes and latitudes that are multiples of a decimal cell size g in degrees, such as 10⁻⁷°. It builds on the
snap rounding of G5 ([`geographic-snap-rounding.md`](geographic-snap-rounding.md), cited as *G5 §n*) and on the
overlay of G6 ([`geographic-overlay.md`](geographic-overlay.md), cited as *G6 §n*).

The main result: **the G5 snap rounding works unchanged on a fixed grid if the sites are grid points and every
input vertex moves to the site nearest to it.** The snap radius becomes the covering radius of the grid, about
0.71 g at the equator. Five proof steps of G5 need small changes (§5). No new kind of predicate is needed.

**Dependencies on open items** (plan §7, noted 21 December 2026):
- The accuracy e_β of the anchor construction is not certified (R11), so ρ_F in §4 and the separation in §5 (e)
  are conditional on it, as termination is in G5 §7.
- Since G16 the overlay selects its result in the exact arrangement and snap rounds only what it selects
  (`geographic-overlay.md` §2). This note was written for the earlier design, in which both operands were rounded
  first. On a fixed grid the same order applies: select, then round the selection to the grid. Parts of the
  result within ρ of each other still merge, which is intended on a grid.
- §5 treats chains whose ends are not sites. G15 implements that for junctions on the double grid
  (`geographic-snap-rounding.md` §14): candidates, owners, sites attached by their height above the plane of the
  edge, and the chord tests for a chain of two sites. F2 has to add owners for input vertices, which the double
  grid does not need because a vertex is its own site. The two differ on edges close to a half-turn: here they
  are rejected (§4), and G15 cuts an arc of a quarter turn or more a quarter turn from its start (§14.4 there).
  F2 can take that rule, and then needs no restriction on the length.

## 1. Purpose

Lon/lat data is stored and exchanged with a fixed number of decimals: 6 or 7 in GeoJSON files, many databases and
tile pipelines. The overlay on the double grid computes crossings to about 15 significant digits. Rounding them
afterwards, one coordinate at a time, can make edges cross, collapse rings and flip orientations, so the result is
no longer valid. Data that is meant to coincide, such as a border digitised twice, also differs by about one unit
in the last decimal, and on the double grid every such difference becomes a sliver.

Snap rounding to the grid itself gives a valid result whose coordinates are short decimals, and merges such
differences. It also gives the geographic operations the `Grid` overloads that the planar ones already have.

## 2. The grid

- **Cell size.** g is a positive decimal number of degrees, such that 90/g is an integer (decision D3, §12). Then
  180 and 360 are also multiples of g, so the poles and ±180° are grid values. Examples: 10⁻⁷, 5·10⁻⁶, 0.25, 1.
- **Nodes.** A node is ℓ = (λ, φ) with λ = k g and φ = j g, for integers k and j with −180 < k g ≤ 180 and
  |j g| ≤ 90. It is represented by the doubles nearest to k g and j g, as on the planar fixed grid. These are
  within 2⁻⁴⁶° of the decimal values, because doubles below 256 are 2⁻⁴⁵ apart.
- **Vector.** The position of a node is V(ℓ) = `toVector`(ℓ), the vector with exact products of the computed
  sines and cosines (G12; nodes on one meridian of the grid lie in one plane), as for every lon/lat double
  ([`geographic-snap-bound.md`](geographic-snap-bound.md) §2). Its direction is within e_V = 4.9165·10⁻¹⁶ rad of
  the exact normal U(ℓ) (4.9166·10⁻¹⁶ rounded up; the difference is far below the margins used here).
- **Poles.** All nodes with φ = ±90 have the same vector (0, 0, ±1) and are one site, as now (G6 §3). Their
  output longitude is 0 (decision D5).
- **Antimeridian.** Longitude −180 is not a node; it rounds to 180, which has the same vector.
- **Rounding a lon/lat.** round(λ, φ) = (k g, j g) with k = ⌊λ/g + ½⌋ and j = ⌊φ/g + ½⌋, computed exactly from
  the doubles (as `Grid.round`), with k g = −180 replaced by 180. Since 90/g is an integer, |j g| ≤ 90.

Distances are angles between normals, as in G5. On these normals, the lon/lat grid is a regular grid on the unit
sphere in geodetic coordinates, so the analysis below is exact spherical trigonometry. A normal angle θ is at most
θ·a²/b on the WGS 84 ellipsoid (G5 §1).

## 3. Rounding a position, and the covering radius

Sites are made from positions in two ways:
- an **input vertex or point** carries its lon/lat doubles, which are rounded exactly;
- a **constructed position** (a crossing, or an anchor) is a double vector p. Its lon/lat is computed with
  `toLatLon`(p) and then rounded.

**Theorem 1.** Let q be the node that is computed for a position p in either way. Then ∠(p, V(q)) ≤ r_G, with

  r_G = 2 asin(½ √(A² + B²)) + 2 e_V,  A = B = (g/2 + 8.5·2⁻⁴⁵) · π/180.

*Proof.* Let ℓ* = (λ*, φ*) be the exact lon/lat of the direction of p, and q = (λ_q, φ_q) the node as doubles.
- **Per coordinate.** For a constructed p, `toLatLon` is within 6 doubles of λ* and 8 doubles of φ*
  ([`geographic-snap-bound.md`](geographic-snap-bound.md) §4.3; for subnormal angles the absolute error is far
  smaller), so within 8·2⁻⁴⁵°. Constructed vectors are scaled to the range that §4.3 requires. Rounding moves by at most g/2,
  and the node's doubles are within 2⁻⁴⁶° of k g and j g. Hence |λ_q − λ*| ≤ g/2 + 8.5·2⁻⁴⁵°, with the
  difference taken modulo 360, and the same for φ. For an input vertex, the carried lon/lat replaces `toLatLon`,
  with no conversion error; the direction of p = V(ℓ) is within e_V of U(ℓ).
- **Distance.** By the haversine formula, hav ∠ = hav Δφ + cos φ* cos φ_q hav Δλ ≤ hav B + hav A, and
  hav x ≤ x²/4. So ∠(U(ℓ*), U(q)) ≤ 2 asin(½ √(A² + B²)). At a pole, cos φ_q = 0 and the longitude drops out.
- **Vectors.** ∠(p, V(q)) ≤ ∠(p, U(ℓ*)) + ∠(U(ℓ*), U(q)) + ∠(U(q), V(q)). The last term is at most e_V, and the
  first is 0 for a constructed p and at most e_V for an input vertex. ∎

The bound is reached near the equator, at a cell corner. Every node rounding is checked exactly against r_G, as
`LonLatGrid.snap` checks its radius now (`geographic-snap-bound.md` §5). The theorem shows that the check cannot
fail; a failure would throw.

**The window bound of R4.** On the double grid the conversion error of `toLatLon` is as large as the cell, so
`LonLatGrid.snap` needs a proven window of 13 × 17 candidates. On a decimal grid with g ≥ 10⁻¹⁰° it is at least
400 times smaller than the cell, and Theorem 1 absorbs it into r_G. **The window is a single node**: no search is
needed, and the rounded node is not required to be the nearest one.

| g (degrees) | r_G (rad) | ρ on WGS 84, at most | κρ | half diagonal of an equatorial cell |
|---|---|---|---|---|
| 10⁻⁹ | 1.2348·10⁻¹¹ | 0.079 mm | 0.087 mm | 0.079 mm |
| 10⁻⁸ | 1.2342·10⁻¹⁰ | 0.79 mm | 0.87 mm | 0.79 mm |
| 10⁻⁷ | 1.2341·10⁻⁹ | 7.9 mm | 8.7 mm | 7.9 mm |
| 10⁻⁶ | 1.2341·10⁻⁸ | 79 mm | 87 mm | 79 mm |
| 10⁻⁵ | 1.2341·10⁻⁷ | 0.79 m | 0.87 m | 0.79 m |
| 10⁻³ | 1.2341·10⁻⁵ | 79 m | 87 m | 79 m |

The snap radius is ρ = r_G + 10⁻¹⁵ (§4), and κρ is the deviation bound of G5 with κ = 1.1. For g ≥ 10⁻⁹ the
corrections in r_G are below 10⁻³ of the cell, so ρ is, to that accuracy, the half diagonal √2·g/2 of an
equatorial cell.

**Rigorous constants.** sin²ρ and sin²(κρ) are needed as doubles rounded up. They follow from
sin ρ ≤ √(A² + B²) + 2 e_V + 10⁻¹⁵ (with asin and the haversine replaced by their upper bounds), computed in
`BigDecimal` with an upper bound on π and rounded up. No transcendental function is evaluated.

## 4. Snap rounding on the grid

The G5 framework stays as it is (sites, hot regions H(s) = V(s) ∩ cap(s, ρ), chains, chords, the empty-sliver test
ES, anchors). Four things change.

1. **Sites** are nodes:
   - the rounded input vertices and isolated points;
   - the rounded crossings, round(`crossing`(…));
   - anchors, round(β̃), where β̃ is the constructed bisector point of G5 §6.

   Equal vectors are one site, as now.
2. **Owners.** Every input vertex and isolated point a moves to its **owner** o(a): the site nearest to it, with
   ties broken by ≺. Its own rounded node is a site within r_G of it, so d(a, o(a)) = D(a) ≤ r_G ≤ ρ and
   a ∈ H(o(a)). The owner is usually the rounded node itself, but can be another site that is nearer, such as a
   rounded crossing in the neighbouring cell (decision D2).
3. **Radii.**
   - r_X = r_G + e_X: from an exact crossing to its site (e_X = 1.1103·10⁻¹⁶);
   - ρ_F = r_G + e_β: from the bisector point to its anchor (e_β ≤ 1.12·10⁻¹⁶);
   - ρ = r_G + 10⁻¹⁵, so ρ ≥ r_X and ρ − ρ_F ≥ 8.8·10⁻¹⁶ > 0, as G5 requires.
4. **Edge length.** Input edges must satisfy L < π − 2ρ, instead of L < π. Longer edges (179.9999998° for
   g = 10⁻⁷) throw an `IllegalArgumentException`.

The chain of an edge e = a→d starts at o(a) and ends at o(d), because a ∈ J_o(a) and d ∈ J_o(d). The snapped edge is
the chain, so the vertices of the snapped geometry are the owners of the input vertices, plus the chain sites in
between.

**Everything else is as in G5,** including the exact tests of G5 §9 with sin²ρ and sin²(κρ) of the grid. All
these tests take ρ as a parameter; only the constants change.

## 5. Changes to the G5 proofs

G5 uses in five places that a and d are sites and that their chain starts and ends at them. The other lemmas
(Lemma 1, Lemma 3, Lemma 5) do not use where sites come from, and only need ρ < π/4.

**(a) Lemma 2, the candidates.** G5 restricts the candidates to azimuths in (0, L), because a and d are sites and
beat every site beyond them. Now o(a) and o(d) can lie slightly beyond the ends.
- **New candidates:** all sites within ρ of e. By (∗) of G5 §2, their azimuths lie in [−ρ, L + ρ], a sector of
  angle less than π because L < π − 2ρ.
- **Positive envelope.** Every point u(t) of e has a candidate within an angle less than π/2: o(a) is within
  t + ρ ≤ L/2 + ρ < π/2 for t ≤ L/2, and o(d) for the other half. So max q_s·u(t) > 0, and the envelope argument
  of Lemma 2 holds as it stands.
- `compareAlong` compares along the great circle (the sign of (p × q)·n), so it orders azimuths slightly outside
  [0, L] correctly.

**(b) Lemma 4, the test ES.** For a chord bc with t_b < 0, the vertical [b, F_b] meets the great circle of e before
a, so the curve D_bc runs along the great circle beyond e. The proof holds as written. The test excludes sites on
the great circle by "s_q ≠ 0", because a site on e inside the gap is impossible. A site q on the extension, with
t_b < t_q < 0, is impossible too: b is the first chain site, so b = o(a), and d(a, q) = |t_q| < |t_b| ≤ d(a, b) by
(∗), so q would be nearer to a than its owner. The same holds at d.

**(c) The theorem, overlaps.** G5 §5 says that an overlap ends at vertices, which are sites on both edges. Now it
ends at an input vertex x on both edges, and o(x) is a chain site of both, because x ∈ H(o(x)). The chains of the
two edges therefore coincide on the overlap, and the gaps after J_o(x) lie beyond x, outside the overlap. The rest
of the proof is unchanged.

**(d) Guarantee 3, topology.** The closed curve e · [d, o(d)] · reverse(e′) · [o(a), a] decomposes into the
slivers C_bc and one closed curve per chain site b inside the convex closure of H(b). For b = o(a) that curve is
[o(a), a] · e[a, sup J_b] · [sup J_b, o(a)]. So every site q that is not in the chain of e has winding number 0
with respect to it, as in G5. Over a ring, the connectors [a_i, o(a_i)] cancel, because the two edges at a_i use
the same owner. Hence:
- **Sites** keep their side of every input ring whose snapped ring does not pass through them, as in G5.
- **Lemma 7 (moved positions).** For an input vertex or point a, and a ring r of another geometry: either o(a) lies
  on the snapped ring r′, or o(a) has the same location with respect to r′ as a has with respect to r.

  *Proof.* The arc [a, o(a)] lies in the closure of H(o(a)), since Voronoi cells and caps are convex and contain
  o(a). If r crosses that arc, an edge of r meets the hot region, so o(a) is in its chain and lies on r′.
  Otherwise a and o(a) are on the same side of r, and o(a) has the same winding with respect to r and r′. ∎

  Ties on the boundary of H(o(a)) are resolved by the tie order ≺, as in G5.

**(e) Termination.** Anchors are nodes. By Lemma 6 of G5, a new anchor is more than ρ − ρ_F > 0 away from every
site, so it is a node that is not yet a site. There are finitely many nodes within κρ of the input edges. So the
procedure ends, without the packing argument of G5 §7. That argument also still holds.

**Guarantee 6, identity,** becomes: input whose vertices are nodes, with no crossings, and with no vertex within ρ of
an edge that does not contain it, is returned unchanged. Input vertices that are nodes are their own owners, since
their distance to themselves is 0.

## 6. Guarantees

Snap rounding to a fixed grid with cell size g gives:
1. **Vertices.** Every output vertex is a node of the grid. An input vertex or point moves to its owner, at most ρ
   away. A crossing moves at most ρ, and an anchor lies within ρ_F of its input edge.
2. **No crossings.** Output edges meet only at shared vertices, or along shared edges.
3. **Topology.** Sites keep their side of every edge that is not snapped onto them; moved vertices and points keep
   their location or land on the snapped boundary (§5 (d)).
4. **Edge deviation.** Every point of a snapped edge lies within κρ of its input edge, and the other way round.
5. **Collapse.** Parts thinner than about ρ may collapse. An edge whose two ends have the same owner disappears;
   a polygon or line whose vertices all have the same owner becomes a point. The overlay drops collapsed parts, as
   on the planar fixed grid.
6. **Termination** (§5 (e)).

Not guaranteed, as on the planar fixed grid: idempotence. An edge of the result can pass within ρ of another of its
vertices, so rounding the result again can snap that edge onto it.

## 7. Overlay, precision reduction and buffer

**Overlay (G6).**
- **Reference position.** R must be farther than ε from the input, with ε = 10⁻¹³ now. The homotopy argument of
  G6 Lemma 1 needs ε > κρ. Take ε = max(10⁻¹³, 2κρ), and pad the box query accordingly (`REFERENCE_BOX`).
  - R is still found by rejection sampling. For a coarse grid and input that covers the globe densely there may
    be no such R; the overlay then throws (decision D3 bounds g).
- **G6 Lemma 1** (the snapped rings have the depth of the input at R) needs a new proof, because the chain no
  longer runs from a to d. Replacement: the chain of e with the connectors [a, o(a)] and [o(d), d] is a path from
  a to d within κρ of e. The κρ-neighbourhood of a great arc shorter than π − 2ρ is a disk, so this path is
  homotopic to e inside it. Over a ring the connectors cancel, which gives a homotopy from r to r′ within κρ of the
  input. This proof also covers the double grid, so G6 can adopt it.
- **Points.** An isolated point moves to its owner and is located in the snapped operands, as now (G6 §2).
- **Z and M.** A node takes the Z and M of the first input vertex or point that it owns, from the first operand
  first, as on the planar fixed grid. New nodes are interpolated as now (G6 §7).
- **Area fans and grouping** (G6 §6) do not depend on the grid.

**Precision reduction.** `reducePrecision(geometry, grid)` is the unary union on the grid, as in the plane.

**Buffer (G8).** The buffer unites its pieces with the overlay graph. On a fixed grid, that union is snap rounded
to the grid. The pieces lie inside the exact buffer (G8's margin lemma), so the result lies within κρ of the buffer
on the double grid. It is valid and on the grid, but no longer proven to lie inside the buffer distance. This is
what the planar fixed grid promises too ([`exact-cga.md`](exact-cga.md), *Buffer*).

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
argument and the G5 proofs both need convex regions. Cells with great-arc sides through the same corners do tile
the sphere and are convex, but their corners (k g ± g/2) are not doubles, so every cell test would compare with
transcendental vectors. That would need new predicates and a new topology proof, and still not reproduce JTS on
lon/lat data. The caps reuse the proven G5 machinery.

## 9. API

- **Reuse `Grid`.** `Grid.fixed(g)` is read in the units of the CRS, which the geographic operations already
  require to be degrees. `Grid.DOUBLE` keeps the behaviour of today.
- **New overloads on `GeographicGeometryOperations`,** as on `ProjectedGeometryOperations`:
  - `intersection`, `union`, `difference`, `symmetricDifference` and `unaryUnion` with a `Grid`;
  - `reducePrecision(geometry, grid)`;
  - `buffer(geometry, distance, parameters, model, grid)`.
- **Checks.** A grid whose cell size violates D3 throws an `IllegalArgumentException`, as an edge longer than
  π − 2ρ does.
- **`Precision` is a different thing.** `GeographicGeometryOperations.Precision` is about tolerant *decisions*
  (plan §5); a grid only rounds the *output*. All decisions stay exact on a fixed grid.

## 10. Implementation

**A grid object for the snap rounder.** Today the snap rounder and the overlay hard-code the double grid. They get
a parameter object with the grid's rounding and its constants:

| Today | Where | On a fixed grid |
|---|---|---|
| `LonLatGrid.snap` | crossings, anchors | round(`toLatLon`(p)), checked against r_G |
| fixpoint for vectors that carry a lon/lat | input vertices | round(carried lon/lat), then owner |
| `SIN2_RHO` = 10⁻³⁰ | `GeographicSnapRounder` | sin²(r_G + 10⁻¹⁵), rounded up |
| `SIN2_DEVIATION` = 1.21·10⁻³⁰ | same | sin²(κρ), rounded up |
| `SIN2_SEPARATION` = 2.1·10⁻³² | same | sin²(ρ − ρ_F), rounded down |
| distance filter, 6·10⁻¹⁶·… + 2.1·10⁻¹⁵ | same, line 306 | τ + sin(κρ)·(1 + 10⁻¹²) |
| candidates with azimuth in (0, L) | same, lines 327–335 | all sites within ρ of e (§5 (a)) |
| endpoints known to be at distance 0 | same, line 273 | owners: known to be within ρ |
| ε = 10⁻¹³, `REFERENCE_BOX` | `GeographicOverlayGraph` | max(10⁻¹³, 2κρ) |

The double grid becomes one instance of this object, with the present values, so the double-grid results do not
change.

**Owners.** The owner of each input vertex and point is found after all sites are known: a box query around it with
radius ρ, then exact distance comparisons (`compareDistance`) with the tie order. An anchor can be nearer to a vertex than
that vertex's owner, so the owners within ρ of a new anchor are updated, together with the chains of the edges near
it (G5 §10).

**Cost.** Chains get longer, because more sites lie within ρ of an edge. This is inherent to fixed grids and has the
same cause in the plane. How often anchors arise with dense data on the grid is not known, and must be measured
(§11).

## 11. Verification

- **Theorem 1:** a test of the rounding bound, in the style of `SnapBoundTest`:
  - random positions, and constructed worst cases: cell corners at the equator, near ±180°, and near the poles;
  - halves (λ/g + ½ an integer) and positions whose `toLatLon` lands on either side of a half;
  - every g of the table in §3, and g = 1.
- **Snap rounding:** every test of `GeographicSnapRounderTest`, on several grids, with the exact property checks of
  G5 §12 plus: every vertex is a node, every input vertex moves to its owner within ρ, every chord lies within κρ.
- **Grid configurations:**
  - input already on the grid (identity, and the staircase case where a vertex lies within ρ of a neighbouring
    edge);
  - a vertex nearer to a rounded crossing in the next cell than to its own node (D2);
  - polygons smaller than a cell (collapse to a point, dropped);
  - thin spikes and slivers that collapse to lines;
  - two copies of a polygon, one rounded to 7 and one to 6 decimals: their union on a 10⁻⁶ grid has no slivers;
  - poles and the antimeridian, with input longitudes of −180 and 180;
  - an edge of length π − 2ρ (rejected).
- **Overlay:** the identities and validity checks of G6 §8 on the grid, plus: every vertex is a node, and
  `reducePrecision` of a result is valid.
- **Stress (scratch):** the G6 stress run on grids of 10⁻⁷ to 10⁻³, counting anchors and their cascades.

## 12. Decisions

Taken on 21 December 2026, as recommended in this note.

- **D1: hot regions are caps.** Caps of radius ρ ≈ 0.71 g (in normal angle), cut by the Voronoi diagram of the
  sites, with the same ground tolerance everywhere. Rejected: cells with great-arc sides (§8), which are closer to
  JTS but need new predicates and proofs.
- **D2: a vertex moves to its owner,** the nearest site, which may differ from its own rounded node. Rejected:
  always the own node. That breaks the chain argument of G5: the chain of an edge starts at the owner of its first
  vertex, which would then need an extra edge to the own node.
- **D3: allowed cell sizes.** A grid that violates one of these throws an `IllegalArgumentException`:
  - g divides 90, so that the poles and ±180° are nodes. This excludes for example 0.7 and 7.
  - g ≥ 10⁻¹⁰° (11 µm). The doubles near 180 are 2.8·10⁻¹⁴ apart, so much finer grids cannot be represented, and
    10⁻¹⁰ keeps the corrections in r_G below 1 % of the cell.
  - g ≤ 1° (111 km). Larger grids make the reference position of the overlay hard to find, and make almost every
    edge snap.
- **D4: API.** Reuse `Grid`, read in degrees (§9).
- **D5: the longitude at the poles is 0,** so that the output depends only on the position. Rejected: the rounded
  longitude of the first input vertex that the pole owns, which would keep the input's longitude as G6 does now
  for input vertices.
- **D6: scope.** Overlay and `reducePrecision` first (F1–F3); the buffer overload (§7) as a second step (F4),
  since it adds no new theory.

## 13. Phases

| Phase | Content |
|---|---|
| F1 | Grid geometry: the rounding of §2 and §3, the constants with directed rounding, the Theorem 1 test |
| F2 | The snap rounder with a grid parameter: owners, candidates beyond the ends, grid anchors, the constants of §10; the double grid unchanged |
| F3 | Overlay on the grid: reference distance, the new Lemma 1 proof, Z and M, the API overloads and `reducePrecision` |
| F4 | Buffer on the grid |
| F5 | Documentation: the manual, the migration guide, the status of R4 in the plan |

F1 and F2 can be checked without the overlay, with the property checks of §11.
