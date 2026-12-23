# Geographic operations: design and plan

*Plan for operations on geometries in a geographic CRS (`G2D` and subtypes). Written 18 November 2026; the status
columns track the implementation. All phases are done (3 December 2026), and research items R4, fixed grids, R7 and
R8, the measures for edges close to a half-turn and on the sphere, are done (22 December 2026), as are G17,
`complement`, R11, the proofs of the snap rounding, R9, the proof of the buffer, R5, the convex hull (G18), and
`pointOnSurface` (G19). On 22 and 23 December 2026 the distance between geometries got tighter bounds for nearly
parallel lines (G7). The timings of relate, the overlay and the buffer were measured again on 23 December 2026, and
the follow-ups that are still open are listed at the end of §7. The slowdown of the buffer on noisy input since G12
is gone: `Summation` multiplies two sums as integers (`geographic-buffer.md` §6). The distance between long lines
far apart no longer takes up to 11 times the sphere: node pairs get a bound from a geodesic between them
(`geographic-area-distance.md` §3.3), and a first distance before the search makes lines 300 m to 20 km apart 2 to 3
times faster (§3.1 there). The buffer of noisy input takes 2.0–2.2× the planar buffer since the snap rounding has
static filters for its hot test (`geographic-buffer.md` §6). Relate of large polygons went from 22× to 3× the planar
engine: it no longer tests the rings of one polygon against each other (`geographic-relate.md` §9). For users, the
[manual](manual.md#operations-on-geographic-geometries) describes the operations.*

*Revised 21 December 2026, after a validation of the design notes against the implementation. It found
counterexamples to several guarantees that this plan stated. The statements below are corrected, the fixes are
phases G10–G16 (§6), and what was still open was listed in §7 as R7–R11, all done since.*

Related documents:
- [`geographic-snap-bound.md`](geographic-snap-bound.md): the edge model (section 1.1) and the snap bound.
- [`exact-cga.md`](exact-cga.md): the exact planar foundation that this plan mirrors.

## 1. Scope

The goal is a `GeographicGeometryOperations` interface for `Geometry<P extends G2D>`, the counterpart of
`ProjectedGeometryOperations`:
- **measures:** length, perimeter, area and distance, in metres and square metres on the CRS ellipsoid;
- **predicates:** the spatial relations, `relate`, `isSimple`, `isValid` and `boundary`;
- **constructions:** intersection, union, difference, symmetric difference, `unaryUnion`, `complement` and buffer,
  also on fixed grids of longitudes and latitudes (R4), `reducePrecision`, the convex hull (R5), and
  `pointOnSurface`;
- **utilities:** geodesic densification, and a helper for polygons that follow the PostGIS orientation convention.

Heights and measures play no role in the operations. The overlay carries Z and M to its result
(`geographic-overlay.md` §7), and the convex hull keeps the input positions as its vertices; the other
constructions return 2D results. Geocentric CRSs are out of scope.

## 2. Decisions

| # | Decision | Date | Rationale |
|---|---|---|---|
| D1 | **Edge model: great elliptic arcs on the CRS ellipsoid.** An edge is the section of the ellipsoid by the plane through its centre and both endpoints. | 18 Nov 2026 | Its predicates and constructions are signs and ratios of polynomials in the position vectors, so they can be decided exactly (D2). It is SQL Server's documented model. PostGIS geography and BigQuery document great circle edges on a sphere and apply them to geodetic coordinates, which gives the same edges; their measures and operations differ. Proof: `geographic-snap-bound.md` §1.1. |
| D2 | **Exact predicates.** All topological decisions are exact for the *represented positions*: the vectors V(λ, φ) = (cφ·cλ, cφ·sλ, sφ), with exact products of the sines and cosines that are computed from the lon/lat doubles (`geographic-kernel.md` §1), evaluated with expansion arithmetic. V is within e_V = 4.92·10⁻¹⁶ rad of the surface normal U(λ, φ) = (cos φ cos λ, cos φ sin λ, sin φ). A sign that is zero for U can therefore differ for V (§3.1). | 17–18 Nov 2026; restated 21 Dec 2026 | Provable validity of the output on the stored lon/lat doubles, the same guarantee as the planar operations. Section 3 gives the impact on precision. |
| D3 | **Polygon interior: S2's orientation rule.** The interior lies to the left of counter-clockwise rings, and regions larger than a hemisphere are allowed. | 17 Nov 2026 | Overlay results can be larger than a hemisphere. PostGIS's rule (the smaller region, ignoring orientation) cannot represent them. A helper converts PostGIS-convention input. |
| D4 | **Snap rounding modelled on the design of S2Builder** (sites, snap radius, Voronoi-based edge snapping) onto the lon/lat double grid, with sites that carry their lon/lat. Implemented independently, with exact predicates throughout. | 17 Nov 2026 | It preserves topology, and its guarantees hold on the stored doubles. The snap bound δ is derived in `geographic-snap-bound.md`. |
| D5 | **Labelling in our own `OverlayGraph`**, extended for the sphere of normals with a reference point R that carries the depth of each input. S2BooleanOperation is not used. | 17 Nov 2026 | S2BooleanOperation decides some cases heuristically: full versus empty, and its floating point `EdgeChainOnLeft`. The winding-number labelling of our planar overlay and buffer carries over. |
| D6 | **Measures on the ellipsoid with GeographicLib-Java 2.1, vendored** into an internal package, plus an enum (`SPHEROID`, `SPHERE`) to select the earth model for measures. | Nov 2026 | Karney's algorithms are accurate to about 15 nm. Vendoring allows static tables, `StrictMath`, scratch objects without allocation, and the explicit conversion constants that the snap bound requires. The MIT notice is kept. |
| D7 | **An independent implementation, inspired by S2's design.** No S2 code is copied, translated or adapted, and S2 is not a dependency. S2 serves as a reference for ideas and published guarantees only; the algorithms, constants and proofs are our own. | 18 Nov 2026 (replaces "S2 code is adapted", 17 Nov) | A clean implementation that is built around exact predicates from the start, with our own correctness arguments where S2's are incomplete. It carries no Apache-2.0 obligations, and keeps the code base consistent with the planar exact-cga packages. S2 as a dependency was ruled out anyway: Maven Central only has S2 2.0.0, and the current version needs Java 21. |
| D8 | **Pluggable implementations.** The interface fixes the semantics. Precision and edge model are properties of an implementation, so a tolerance-based implementation can be added later (section 5). | 18 Nov 2026 | Requested by the maintainer; this mirrors `JTSGeometryOperations` next to the default projected implementation. |

Alternatives that were rejected:
- **Geodesic edges with tolerance predicates:** the side of a geodesic is not the sign of a polynomial in the
  coordinates. Deciding it needs certified evaluations of elliptic integrals or series, and crossings need
  iteration. Great elliptic arcs reduce every decision to a polynomial sign (D2).
- **Gnomonic projection, and PostGIS's "best SRID" projection:** the result depends on the projection centre, and
  projecting back loses the guarantees on the stored lon/lat.
- **Spherical earth for topology:** not needed, because D1 is exact on the ellipsoid.

## 3. Exact predicates: the impact on precision

### 3.1 What is exact

- **Side of an edge, edge crossing, order of edges around a vertex, containment, and coincidence of points.**
  These are exact signs of polynomials in the vectors V of the input doubles. By §1.1 of the snap-bound note they
  are the same signs for the positions N·D·V on the ellipsoid.
  - They are the signs for the exact normals U on meridians and on the equator: positions with the same
    longitude double lie in one plane through the axis, and positions with latitude 0 in the plane z = 0 (G12).
  - Elsewhere they are not always the signs for U. Where a determinant of exact normals is zero or
    within the conversion error of zero, the sign for V decides. Nearly antipodal positions are the
    ill-conditioned case: there a conversion error of e_V can turn the plane of an edge by much more.
- **Ordering of implicit crossing points.** As in the planar relate engine, this is decided without constructing
  the points.
- **Input vertices** are kept bit for bit, always. An edge that passes within the snap radius ρ of a vertex is
  rerouted through the vertex instead (G5).

### 3.2 Error budget of the exact implementation

Angles are between surface normals. Ground distances use the largest radius of curvature, a²/b = 6 399.6 km on
WGS84, so they are upper bounds.

| Source | Bound (rad) | Ground (WGS84) | Status |
|---|---|---|---|
| Topological decisions | 0 | 0 | by construction |
| Snapping to the lon/lat double grid, δ | 7.40·10⁻¹⁶ (checked radius `SNAP_RADIUS` = 7.4·10⁻¹⁶) | ≤ 4.74 nm | derived and tested |
| Crossing point construction, e_X | 1.1103·10⁻¹⁶ (exactly rounded); 8.9·10⁻¹⁶ with S2's construction | ≤ 0.711 nm; 5.7 nm | derived and tested (G3; snap note §8) |
| Displacement of a crossing point to its site, r_X ≥ e_X + δ | 8.51·10⁻¹⁶ | ≤ 5.45 nm (10.4 nm with S2's construction) | follows (G3) |
| Snap radius ρ: edges are rerouted through the sites within ρ | 1.0·10⁻¹⁵ | ≤ 6.4 nm | G5 (`geographic-snap-rounding.md`) |
| Output edge deviation, κρ: a snapped edge from its own input edge | 1.1·10⁻¹⁵ | ≤ 7.04 nm | derived and enforced (G5) |
| Geodesic distance and length (GeographicLib) | — | ≈ 15 nm per geodesic | published by Karney |
| Area of a polygon with great elliptic edges | — | ≤ 1.2·10⁻⁸ m × perimeter + 10⁻¹⁵ × area (measured: 1.1·10⁻⁹ m × perimeter), also for edges close to a half-turn (R7) | derived and tested (G7, `geographic-area-distance.md`) |
| Distance between geometries (`SPHEROID`) | — | ≤ max(1 µm, 10⁻⁹ × distance) + 15 nm above the minimum, also for edges close to a half-turn (R7) | certified search (G7) |
| Distance between geometries (`SPHERE`) | — | a few nm (measured: ≤ 2.9 nm, R8) | closed form (G7) |
| Buffer: chord approximation of arcs (as in JTS, 8 segments per quadrant) and the inner margin | — | inside the true buffer (round styles); covers (1 − 10⁻³) d cos(3π/8q) − 2h − 10⁻⁷ m: 98.8 % of d with q = 8 without simplification, 96.8 % with the default h = 0.01 d | derived, assuming GeographicLib's 15 nm (G8, `geographic-buffer.md` §2; R9) |

For comparison:
- a coordinate rounded to 7 decimal digits of a degree is uncertain by about 1 cm, 10⁶ times more than the
  bounds above;
- the separation between a great elliptic arc and the geodesic with the same endpoints is the model difference
  of D1: 6.6 mm at 10 km, 0.66 m at 100 km and 66 m at 1 000 km.

**In practice, exactness costs no measurable precision.** The error terms of the topology are at the nanometre
level. The differences users will notice come from the model (D1) and from arc approximation in buffers, not from
arithmetic. The exceptions are the open items of §7.

### 3.3 What exactness costs

- **Performance.** 3×3 determinants of normals in double arithmetic, with filters first and expansions as a
  fallback.
  - The filters must use the actual length of the normals: |V| − 1 can reach 3.83 u.
  - Snapping occasionally needs the window search, a fallback of at most 13 × 17 candidates.
  - Expected cost is a small factor above floating point, as for the planar kernel. Measured on 23 December
    2026, on the same coordinates: the overlay costs 1.0–1.6× the exact planar overlay (1.3–3× in G6,
    `geographic-overlay.md` §9), and the buffer about 3× the planar buffer for smooth input and 2–3.2× for noisy
    input (`geographic-buffer.md` §6). Relate of large polygons costs up to 3× the planar engine, and is faster
    for 1,000 vertices and with points (`geographic-relate.md` §9).
- **Implementation effort.** The snap rounding is written from scratch. S2Builder's design is the model, but its
  correctness argument has gaps, notably constructions of extra sites in floating point and the unbounded
  `IsEdgeBNearEdgeA`. G5 closes them with its own argument: fixed hot regions, an exact empty-sliver test, and
  anchors that provably terminate (`geographic-snap-rounding.md`).
- **Data whose edges were meant as geodesics** must be densified first (`densifyGeodesic`). The separation grows
  as the square of the edge length, so a separation tolerance gives a provable maximum edge length.

### 3.4 Guarantees offered to users

- Results of the constructions are valid, under the rules of `isValid` with the orientation rule D3, checked
  exactly on the stored doubles.
- Predicates are consistent with each other: they are read from one DE-9IM matrix of the represented positions.
- Every construction states its bound: input vertices never move, crossing points move at most ρ, and every
  snapped arc deviates at most κρ = 1.1·10⁻¹⁵ (7.04 nm) from **the arc it replaces**.
- **The overlay decides on the input and rounds only its result** (G14–G16). The operation is evaluated on the
  exact arrangement of the operands, and the boundary, lines and points that it selects are snap rounded. The
  boundary, lines and points of the result are therefore within κρ of those of the exact result, and the other
  way round (`geographic-overlay.md` §1).
  - Example: the lines (−1 0, 1 0) and (−0.5 10⁻¹⁴, 0.5 10⁻¹⁴) are disjoint, and `intersects` is false. Their
    intersection is empty, also when each is in a collection with a point that they have in common. Until G13
    it was 111 km of line, because both operands were snap rounded first and the first line was routed through
    the endpoints of the second.
  - Geometry that is not part of the result does not affect it: a line minus a line that crosses it is the
    first line, without a vertex at the crossing.
  - What remains is snap rounding of the result itself. Parts of it within ρ of each other can merge, as the two
    lines above do in their union, and parts thinner than κρ can collapse.
- The results are closed point sets. The difference of a line and a point on it is the whole line.
- An overlay whose result is the whole ellipsoid (for example the union of a polygon and its complement) throws an
  `IllegalArgumentException`: a `Polygon` cannot represent it, as it has no boundary.

## 4. Architecture

| Layer | Content | Package |
|---|---|---|
| L0 | Vendored GeographicLib: `Geodesic`, `GeodesicLine`, `PolygonArea`, `GeoMath` (explicit K and M constants) | `org.geolatte.geom.geodesic` (internal; done in G1) |
| L1 | Ellipsoid kernel: `toVector`, `toLatLon` and `SnapPoint`; exact predicates on normals; the exactly rounded crossing construction | `org.geolatte.geom.cga.geographic.exact` (`EllipsoidPredicates`, `EllipsoidConstructions`, `LonLatGrid`); `NVector` in `org.geolatte.geom.cga.geographic` (shared code, §5.2); done in G3 |
| L2 | Algorithms: point location with the reference point, relate, validity, simplicity, boundary, snap rounding (independent, modelled on S2Builder's design), overlay graph on normals, overlay, buffer, distance | `org.geolatte.geom.cga.geographic` |
| L3 | API: `GeographicGeometryOperations`, `DefaultGeographicGeometryOperations` (exact), and `GeometryOperations.geographicGeometryOperations()` | `org.geolatte.geom` |

Notes for the kernel and algorithms:
- **Indexes cannot use lon/lat envelopes of the vertices.** A great elliptic arc can bulge towards a pole beyond
  the latitudes of its endpoints, and edges cross the antimeridian. Indexes use padded bounds in 3D, or bounds
  that are computed per edge.
- **Antimeridian and poles.** The output normalises longitude to (−180, 180]. For a pole, the longitude is the one
  the site carries.
- **The `SPHEROID` / `SPHERE` enum affects the measures and the distance of the buffer.** Topology is independent
  of the earth model (D1).
- **Units.** The kernel works in degrees. Topological operations (G4 and later), the distance between geometries
  other than two points, and the buffer require a CRS in degrees, because converting another angular unit is not
  exact and would change the input vertices. Length, perimeter, area and the distance between points convert
  other units.

## 5. Pluggable implementations and a future tolerance-based implementation

The interface describes **what** each operation means. The implementation declares **how precisely** it computes
it, so that an implementation based on tolerances can be added without changing the API or the meaning of the
results.

### 5.1 Contract split

| Level | Applies to | Content |
|---|---|---|
| Semantics | every implementation | the CRS ellipsoid; the orientation rule D3; units (m, m²); handling of empty geometries and different CRSs; result types; exceptions |
| Declared properties | every implementation | `EdgeModel getEdgeModel()`: `GREAT_ELLIPTIC` or `GEODESIC`. `Precision getPrecision()`: `EXACT` (with its constants r and e_X) or `TOLERANCE` (with ε in metres or radians) |
| Guarantees | per implementation | the exact implementation offers section 3.4. A tolerance implementation documents its own, typically: predicates are correct when features are more than ε apart, and validity holds after its own cleaning step |

- `getEdgeModel()` matters for a tolerance implementation that uses geodesic edges. Its results then differ from the
  exact implementation by up to the separation in D1, and the declared property makes that visible.
- A method such as `densifyGeodesic` is in the interface and has a default in shared code, so both kinds of
  implementation produce the same densification.

### 5.2 Shared code

The following must not depend on the exact kernel, so that a tolerance implementation can reuse it:
- L0 (GeographicLib) and the measures built on it;
- `toVector` and `toLatLon`;
- geodesic densification;
- conversion of the PostGIS orientation convention, and normalisation of the orientation rule;
- the result assembly that turns labelled rings into `Polygon` and `MultiPolygon` objects, as far as it is
  independent of exact predicates.

The exact kernel (L1) and the exact algorithms (L2) stay internal. A tolerance implementation brings its own
predicates.

### 5.3 Tests

- **Conformance suite.** An abstract test class holds the semantic test cases. It is instantiated for each
  implementation, with that implementation's declared tolerance: zero for the exact one. Cases that depend on
  exactness are tagged, for example a vertex at 10⁻¹² rad from an edge, or nearly collinear edges, and are skipped
  for tolerance implementations whose ε is larger. This follows `TestDefaultProjectedGeometryOperations`, which
  covers the default implementation and `JTSGeometryOperations`.
- **Exact-only property tests.** These check validity of the output, the displacement bounds, and consistency
  between predicates and overlay.
- **Cross-validation.** Both implementations run on random data. Every difference must be explained by ε or by the
  separation between the edge models.

## 6. Roadmap

Status values: done, in progress, open.

| Phase | Content | Deliverables and tests | Status |
|---|---|---|---|
| G0 | Research: edge model, snap bound, evaluation of GeographicLib, S2 analysis | `geographic-snap-bound.md` (63fc589, 1e21721); this plan | done |
| G1 | Vendor GeographicLib 2.1 | `org.geolatte.geom.geodesic` (internal; `Gnomonic` left out); `StrictMath` for the transcendental functions; explicit `DEGREES_TO_RADIANS`/`RADIANS_TO_DEGREES`; `GeoMath.hypot` (sqrt with a `StrictMath.hypot` fallback); static coefficient tables; temporaries reused per thread, results new per call. Tests: upstream's `GeodesicTest` and `SignTest`; `GeodTestRegressionTest` on a 5,000-line sample of `GeodTest.dat` (CC0; full set via `-Dgeodtest.file`), with a reproducibility hash checked on JDK 17, 25 and 27; `VendoringTest`. Licence: package documentation and resource `geographiclib_license` | done |
| G2 | API skeleton and the first measures | `GeographicGeometryOperations` with `getEdgeModel()`, `getPrecision()` and the nested `EarthModel`, `EdgeModel` and `Precision`; `DefaultGeographicGeometryOperations` (great elliptic, exact); `GeometryOperations.geographicGeometryOperations()`; `length`, `perimeter` and point `distance` per earth model (`GeodesicMeasures`); `densifyGeodesic` with a proven deviation bound (`GeodesicDensifier`). Ellipsoid from the datum (WGS 84 without one), angular units converted. Derivations: `geographic-measures.md`. Tests: `GeographicGeometryOperationsTest`, `GeodesicDensifierTest` | done |
| G3 | Ellipsoid kernel | `NVector` (toVector, toLatLon, carried lon/lat, components in [1/4, 2]); `EllipsoidPredicates`: orientation (static filter, derived bound), same position, edge intersection (`SegmentIntersection`), position on an edge, order of directions around a position, order of positions and implicit crossings along an edge, comparison of distances, of a distance with a radius, and of an edge distance with a radius; `EllipsoidConstructions.crossing`, exactly rounded, e_X = 1.1103·10⁻¹⁶ (snap note §8); `LonLatGrid.snap` (SnapPoint, `SNAP_RADIUS` = 7.4·10⁻¹⁶). Exact stage: `Summation`, extended with 4-factor products, products of sums and `getExponent`. Derivations: `geographic-kernel.md`. Tests: `EllipsoidPredicatesTest`, `EllipsoidConstructionsTest`, `NVectorTest`, `SnapBoundTest` (moved into the suite, with the production code), `SummationTest` | done |
| G4 | Relate engine | `GeographicRelate` (DE-9IM, patterns, named predicates) on `GeographicRelateComputer`: contacts from a 3D box tree (`BoxTree`), nodes merged by exact order along edges, stars sorted around vertices and implicit crossings (new kernel predicate `compareDirectionsAtCrossing`), labelling by walks between components and from per-operand reference positions; `GeographicValidity` (rules of D3, with nesting checked by walks over one site per ring), `GeographicSimplicity`, `GeographicBoundary` (Mod-2 on exact positions); `reverse` (the complement, documented); `PostGisOrientation` (shared, Gauss–Bonnet in doubles). API: abstract topological methods on `GeographicGeometryOperations`, implemented in `DefaultGeographicGeometryOperations`; different CRSs and non-degree units throw. Kernel: shortcuts for identical coordinates and a static filter for the 2×2 minors, about 3× faster. Design: `geographic-relate.md`. Tests: `GeographicRelateTest` (including convex-polygon and complement-permutation properties), `GeographicValidityTest`, `GeographicSimplicityAndBoundaryTest`, `GeographicGeometryOperationsTest`, `EllipsoidPredicatesTest`. Later (23 December 2026): the rings of one polygon are not tested against each other, with a closing step for the nodes where they touch, and the incidences along a segment are sorted by rigorous keys (`EdgeOrder`); relate of two 100,000-vertex polygons went from 173 ms (22× the planar engine) to 23 ms (3×), `geographic-relate.md` §5, §9. Tests: `BoxTreeTest`, `GeographicRelateTest.ringsOfAPolygonThatTouch`, `EllipsoidPredicatesTest` | done |
| G5 | Snap rounding | `GeographicSnapRounder` (internal, for G6): fixed hot regions (Voronoi cell ∩ cap of radius ρ = 10⁻¹⁵) over input vertices, which never move, and snapped crossings; edges rerouted through the sites whose hot regions they meet, found with a hull scan; an exact empty-sliver test and a deviation bound κρ, both enforced with anchors on the edge that provably terminate; exact output check. Kernel: `SnapPredicates`, `RootSigns` (signs with square roots), `EllipsoidConstructions.bisector`, tighter `crossI` filter. Design and proofs (topology theorem, termination): `geographic-snap-rounding.md`. Tests: `SnapPredicatesTest` (against 300-digit references on near ties), `GeographicSnapRounderTest` (exact property checks; bulge and deviation anchors; poles, antimeridian, pencils, near-parallel edges) | done |
| G6 | Overlay | `GeographicOverlay` (intersection, union, difference, symmetric difference, `unaryUnion`, also on `GeographicGeometryOperations`) on `GeographicOverlayGraph`: G5 snap rounding of lines, rings and isolated points (sites); nodes are sites, so edges on the same great ellipse (equator, meridians) are merged; depths anchored at a reference position R (more than 10⁻¹³ rad from the input, depth from the input rings, valid for the snapped rings by a homotopy argument), propagated by walks across the snapped edges; `GeographicOverlayResult`: boundary cycles grouped into polygons with R as the point at infinity (exact `leftOf`, cap filter), exterior ring = the cycle with the largest region on its right; a whole-ellipsoid result throws. Snap rounder: distance pre-filter, point sites, site indices. Design and proofs: `geographic-overlay.md`. Tests: `GeographicOverlayTest` (exact validity and area identities: squares on the equator and meridians, complements and results larger than a hemisphere, poles and antimeridian, lines and points, nearly coincident copies, random stars), `GeographicGeometryOperationsTest`; scratch stress of 240,000 overlays; benchmarks against the planar overlay (1.3–3×; 1.1–1.9× on 23 December 2026) | done |
| G7 | Area and distance between geometries | `GeographicArea`: Stokes on the sphere of normals, Area = R_q²(Ω − Σ n_z ∫ G(s) dθ) with a cancellation-free series for the authalic correction and Gauss–Legendre quadrature with a proven bound; Ω from apex triangles on difference vectors in double-double, with an exact branch decision near 0 and 4π (reference position, `leftOf`). `GeographicDistance`: 0 on exact intersection; best-first search over pairs of `BoxTree` nodes; closed form on the sphere; on the ellipsoid a certified branch-and-bound over cells of pairs of arcs, with a chord bound (Schur, slope of the geodesic excess) for near cells and a semi-concavity bound for far cells. Since 22 and 23 December 2026, for nearly parallel lines: far cells are also bounded from the gradient of the distance, and near cells (below 20 km) by the height above the plane of the other edge, with the curvature of the surface along the way; a 10,000-vertex line and its copy 10 µm to 30 km away take 30–250 ms instead of up to 2.6 s (`geographic-area-distance.md` §3.3, §3.5). Later on 23 December 2026, for lines far apart: node pairs more than 10 km apart are also bounded from a link, a geodesic between a vertex of each, with its tangents and the positions of the pieces; such a line and its copy 1,000 km away take 0.3–0.36 s instead of 3.8–5.1 s, about the time on the sphere (`geographic-area-distance.md` §3.3, §3.5). A first distance from a nearest-neighbour search before the search, and pairs of primitives bounded as they are pushed, make such a line and its copy 300 m to 20 km away 2 to 3 times faster, 29–90 ms, and the sphere 3 to 5 times faster from 20 km (`geographic-area-distance.md` §3.1, §3.3, §3.5). API: `area` and geometry `distance` on `GeographicGeometryOperations`. Design and proofs: `geographic-area-distance.md`. Tests: `GeographicAreaTest` (exact lunes, octants, hemispheres; 60-digit references; complements; additivity under overlay; sphere), `GeographicDistanceTest` (brute-force references, nearly parallel and nearly antipodal arcs, symmetry, sphere closed forms); scratch stress of 3,000 areas and 6,400 distances | done |
| G8 | Buffer | `GeographicBuffer` (also on `GeographicGeometryOperations`, both earth models, all `BufferParameters` styles, \|d\| ≤ 5,000 km): offset points by GeographicLib `Direct` (true geodesic circles) at r = d − ε, joined by great elliptic arcs; `GeographicOffsetCurve` ports `OffsetCurve` with exact turn kinds, shortcuts and long-spike chunks united by the overlay; the pieces lie inside the buffer by a second-variation lemma (index-form comparison with K ≤ 1/b², geodesic curvature of great ellipses), with arcs subdivided until the bulge is ≤ 10⁻³ d; the union by winding number in the overlay graph, with the exact depth at the reference position from the input polygons and the winding numbers of the pieces; exact Douglas–Peucker simplification on normals. Design and proofs: `geographic-buffer.md`. Tests: `GeographicBufferTest` (point buffers against the geodesic circle, every style, poles and antimeridian, long edges and large distances, dense noisy lines, erosion, holes closing, larger than a hemisphere, sphere; containment and coverage checked with the certified distance of G7); scratch stress of 10,500 buffers; about 3× the planar buffer (4.5–8× for noisy input from G12 until 23 December 2026, then 2–3.2×, `geographic-buffer.md` §6). Later on 23 December 2026: static filters with proven bounds for the envelope orientation and the foot distances of the snap rounding, contact searches that skip pairs with a common vertex, a pruned box join and a leaner simplification; noisy input takes 2.0–2.2× the planar buffer at steady state, and 0.68 ms instead of 1.22 ms for a smooth 1,000-vertex line, with the same results to the bit (`geographic-buffer.md` §6, `geographic-kernel.md` §3.5) | done |
| G9 | Documentation | `manual.md`: the section *Operations on geographic geometries* (the model: edges, the orientation rule, positions, the CRS, earth models; the measures with their accuracy; topological operations and buffer; an example checked by running it). `migration.md`: the operations are new, and differ from PostGIS `geography` in the orientation rule, the area (great elliptic instead of geodesic edges, measured), and overlay and buffer on the ellipsoid instead of in a projection; the edge model is the same. README: features and the link to this plan | done |
| G10 | Validation of the notes | Counterexamples as tests (`GeographicValidationTest`; cases that are not fixed yet are ignored with their open item). The design notes corrected: what is exact (D2, §3.1), the guarantees (§3.4), the proofs with gaps marked as open | done |
| G11 | Buffer corrections | The depth at the reference counts every piece, from a far point that is certified to lie outside it (a large point buffer was empty); distances below 1 µm are rejected; the simplification tests the dropped arcs, not only their vertices (a 2.5 km bulge was dropped). `geographic-buffer.md` §1, §4, §5. Tests: `GeographicValidationTest` | done |
| G12 | Positions as exact products | `NVector` keeps the four factors of `sincosd`; the position is the ray of (cφ·cλ, cφ·sλ, sφ) with exact products, so that every meridian is an exact plane. Predicates, constructions and the grid check use these components. `geographic-kernel.md` §1, §3. Tests: `EllipsoidPredicatesTest`, `NVectorTest`, `GeographicValidationTest` | done |
| G13 | Overlay of disjoint operands | Intersection, difference and symmetric difference of operands that `relate` finds disjoint do not pass through the joint snap rounding. `geographic-overlay.md` §1. Tests: `GeographicOverlayTest`, `GeographicValidationTest` | done |
| G14 | The exact arrangement | `GeographicRelateComputer.arrange` gives the nodes, sorted stars, edges and depths to the matrix and to the overlay. `GeographicSelection` evaluates the operation on the faces, edges and nodes, and joins the selected edges into runs that end only where the selection itself meets (R10). `geographic-relate.md` §5. Tests: `GeographicSelectionTest`. Not used by the overlay before G16 | done |
| G15 | Snap rounding of the selected parts | `GeographicSnapRounder.snapArcs`: arcs that end at junctions, exact crossing points that are not sites. A junction has a candidate site, a function of its ray, and is represented by its owner, the nearest site; the chain of an arc runs between the owners of its ends. An arc of a quarter turn or more that ends at a junction is cut a quarter turn from its start. The proofs of G5 extended (`geographic-snap-rounding.md` §14), with the open steps listed there. The same machinery as F2 of `geographic-fixed-grid.md`. Tests: `GeographicSnapRounderTest` (R10) | done |
| G16 | The overlay on the selection | All four operations and `unaryUnion` select on the exact arrangement, round the selected arcs and points (G15), and assemble the result from a graph of the result alone: the boundary runs as rings with the result on their left, the reference depth as the operation at R. The check for disjoint operands of G13 is gone, since the selection subsumes it. Z and M come from selected geometry only. The buffer keeps the graph of whole edges. `geographic-overlay.md`. Tests: `GeographicOverlayTest`, `GeographicValidationTest`. Measured (n = 1,000): intersection 1.3 ms against 2.2 ms (noisy polygons) and 1.1 ms against 7.6 ms (tiles); union 1.4 against 2.0 ms and 1.8 against 7.1 ms (R10) | done |
| G17 | `complement` | A polygonal complement that can change the number of polygons (`reverse` is the complement for a single ring only): the selection of G16 with the unary rule "not in A" (`GeographicSelection.Rule`), so lines and points of A leave no trace, and a boundary edge of A bounds the result on its right. The whole ellipsoid throws; a cover of it gives an empty polygon. On `GeographicGeometryOperations`, also with a `Grid`. `geographic-overlay.md` §1. Tests: `GeographicComplementTest` | done |
| G18 | Convex hull | `GeographicConvexHull` (also `convexHull` on `GeographicGeometryOperations`): the exact hull for great elliptic edges, the spherical convex hull of the normals, with input positions as vertices. An exact incremental algorithm throws when the antipode of a new position lies in the hull, so input that is not within an open hemisphere throws, and so does a polygon that covers more than a hemisphere (one exact point location outside the hull). Large inputs: Andrew's monotone chain in the gnomonic projection around a pole that is certified within 90° of every position by exact orientations, after an exact Akl–Toussaint filter. Design: `geographic-convex-hull.md`. Tests: `GeographicConvexHullTest`. 100,000 positions in 11 ms, against 4.7 ms for the planar hull (R5) | done |
| G19 | `pointOnSurface` | `GeographicPointOnSurface`: a point in the interior of a polygon, as the planar `PointOnSurface`. Candidates are the middles of the widest intervals inside the polygon along great ellipses, through the mean of the vertices and then perpendicular to the longest edges, computed in floating point; the interior is then decided exactly (no edge contains the point, and the walks count it inside). It works for polygons around a pole, across the antimeridian and larger than a hemisphere. For lines and points, the vertex nearest to the mean direction. Design: `geographic-point-on-surface.md`. Tests: `GeographicPointOnSurfaceTest`. 100,000 vertices in 4.2 ms, against 0.7 ms in the plane | done |

Order: G1 → G2 makes the measures usable early. G3 → G4 → G5 → G6 is the critical path for topology. G7 and G8
depend on G3 and G6 respectively.

## 7. Open research items

- **R1: area of polygons bounded by great elliptic arcs.** Resolved in G7 with the first option, an exact
  formulation on the sphere of normals (`geographic-area-distance.md` §2). The options were:
  - an exact formulation on the auxiliary sphere;
  - the geodesic polygon area corrected per edge by the area between the geodesic and the great elliptic arc;
  - densification to a tolerance.

  Accuracy must be stated. The correction is about ⅔ · length · separation per edge: 44 km² for a 1 000 km edge.
- **R2: e_X**, the error bound of the exactly rounded crossing construction. Resolved in G3: 1.1103·10⁻¹⁶ rad
  (§3.2).
- **R3: gaps in S2Builder's correctness argument** that our own snap rounding must close:
  - the `AddExtraSites` early return at r = 0 (fixed upstream in November 2021 with `check_all_site_crossings_`);
  - `IsEdgeBNearEdgeA`;
  - constants that are only verified in unit tests.

  Resolved in G5 (`geographic-snap-rounding.md` §11):
  - hot regions are fixed, not per edge;
  - every decision is exact;
  - anchors are placed only at points that are not hot, which proves termination;
  - the deviation bound is enforced, not assumed.
- **R4: fixed grids in degrees** (for example 10⁻⁷°), analogous to `Grid.fixed` for the planar operations. This
  needs the covering radius of that grid and its own window bound. Designed in
  [`geographic-fixed-grid.md`](geographic-fixed-grid.md) (21 December 2026, revised 22 December for G12–G16): the
  snap rounding of arcs of G15, with every end of an arc rounded to a grid node and represented by its owner, and
  the covering radius as snap radius; the window is a single node, and termination does not depend on R11. Its
  decisions are taken. **Done** (22 December 2026): the grid geometry (`FixedLonLatGrid`), the snap rounding of
  arcs on a grid, the overlay, `reducePrecision` and the buffer on a grid, with a floating point filter for the
  heights and distances that a grid adds (overlays 1.2–1.7× the double grid), and the user documentation in the
  [manual](manual.md#fixed-grids) and the [migration guide](migration.md#operations-on-geographic-geometries-are-new).
  The conditioning lemma that its §5 (c) asked for is not needed since R11.
- **R5: convex hull on the ellipsoid.** It is only defined for input within a hemisphere; the behaviour otherwise
  had to be decided. **Done** (22 December 2026, G18, `geographic-convex-hull.md`):
  - Convex means convex for great elliptic edges: the hull contains, with two points, the arc between them, which
    is the spherical convex hull of the normals. A geodesic hull could not be represented, would not cover the
    input edges, and is not well defined for nearly antipodal points.
  - Input that is not within an open hemisphere throws an `IllegalArgumentException`, as an overlay whose result
    is the whole ellipsoid does. Polygons count with their region, so a polygon larger than a hemisphere throws
    too.
- **R6: `SPHERE` measures.** Resolved in G2: the mean radius (2a + b)/3 with geodetic latitudes, as PostGIS uses
  for `use_spheroid = false` (`geographic-measures.md` §2).
- **R7: measures with edges close to a half-turn.** The area and the distance lost accuracy when the endpoints of
  an edge are nearly antipodal (`geographic-area-distance.md` §2.5, §3.4): a distance of 20 m where it is below
  12 µm, and an area error of 7·10⁵ m² on 1.3·10¹⁴ m². **Done** (22 December 2026): the plane of an edge comes
  from the normal of the exact vectors with a proven error bound (`EllipsoidConstructions.normal`, shared with the
  height filter), and for edges of more than a quarter turn the area computes 1 + a · b and a + b from that normal,
  without cancellation (§2.3 there). The longitude differences between apexes and the exact decision near 0 and 4π
  use the same normals. The examples now give 8.7 µm and an error of 0.0018 m²; the area costs 6 % more on the
  spheroid and 15 % more on the sphere. Such an edge remains sensitive to its endpoints, as any computation on the
  vectors of the positions (§2.5 there).
- **R8: `SPHERE` distances.** The point–arc angle recovered a cosine from a sine near 1 (11 mm error at the pole).
  **Done** (22 December 2026): the sine and the cosine are computed directly, from the normal of R7 (1.9 nm at the
  pole). The point–point angle of two adjacent doubles is accurate in absolute terms only, a few nm. That is the
  accuracy of the vectors of the positions themselves, so no other formula can do better without computing them in
  higher precision (`geographic-area-distance.md` §3.2).
- **R9: the buffer lemma.** The proof that the pieces lie inside the buffer had open steps: the assumption
  h ≤ d, the absence of interior maxima, and the length of the spokes. **Done** (22 December 2026,
  `geographic-buffer.md` §2):
  - The lemma takes its bound on the distance from the triangle inequality, and then from itself once. That
    replaces the circular assumption, and changes no subdivision in the tests.
  - The spokes are at most (a/b)³ times the distance long. Their bulge is covered by the margin.
  - The interior step is a homotopy that sweeps the region of each piece from its edges. Each piece is now counted
    relative to a position outside that region, and the reference position avoids the chords between parts too.
  - The proof needed four changes to the construction:
    - a chord that cut off vertices is offset by r − h on both sides, not only the far side;
    - a shortcut needs both quadrilaterals convex and near the vertex;
    - a straight join whose chord does not fit goes through the vertex;
    - the distance is at most 0.8 b²/a, which only matters for bodies smaller than the earth, and prolate
      ellipsoids are rejected.

    Only the first of these changes a result in the tests: up to h smaller where vertices were dropped on the
    side of the buffer.
- **R10: the result of an overlay relative to the exact Boolean result** (§3.4): done in G14–G16, `complement`
  in G17, and the last step of the claim that geometry outside the result has no influence, the anchor
  construction as a function of the great ellipse, with R11 (`geographic-snap-rounding.md` §14.3).
- **R11: the proofs of the snap rounding.** **Done** (22 December 2026):
  - The anchor construction is certified for every input: exact apart from two square roots, whose precision is
    raised until an exact test bounds the error of the direction by 10⁻²¹ rad, so e_β ≤ 1.12·10⁻¹⁶. A fixed 80
    digits were wrong by up to 0.7 rad for some pairs. Termination of the snap rounding is unconditional
    (`geographic-kernel.md` §4, `geographic-snap-rounding.md` §7).
  - The window theorem of the snap bound covers every vector `LonLatGrid.snap` receives, since the `NVector`
    constructor enforces its range; the subnormal latitude is spelled out (`geographic-snap-bound.md` §3, §4.3).
    It rests on the assumptions A1–A3 about `StrictMath`, as before.
  - Tests: `EllipsoidConstructionsTest` (sites far below the grid, near mirror images, shallow crossings, all
    scales).

**Open follow-ups** (23 December 2026), listed here so that this plan stays the index of what is open. Only the far
cells would need a new proof:
- **Monotone chains on the ellipsoid** (`geographic-relate.md` §10). Since relate no longer tests the rings of one
  polygon against each other (23 ms for two 100,000-vertex polygons, 3× the planar engine), they would only speed
  up `isValid` (1.4× the planar engine at 100,000 vertices) and the join of the two operands. Not planned.
- **Static filters.** The envelope orientation and the foot distances of the snap rounding have them since 23
  December 2026 (`geographic-kernel.md` §3.5); `crossDotSign` had one already, and the degree-8 predicates do not
  show in profiles.
- **Crossings and the output check of the snap rounding** (proposed in `geographic-crossing-proposal.md`, not
  implemented). The exact crossing construction takes 8 % of a noisy buffer and 16 % of a smooth one, and the exact
  orientations of the check 5 % of a noisy one. A shortcut of the check by the sign of (x × u)·(x × w), and a
  double-double crossing whose correct rounding is certified, made a prototype 15–21 % faster with the same results.
  Not implemented for now, to keep the kernel simpler.
- **Far cells of nearly parallel lines** (`geographic-area-distance.md` §3.5). From 30 km, a line and its exact copy
  take 1.2 to 3 times the sphere, and with long edges along a parallel much more: a 1,000-vertex line with 790 m
  edges and its copy 100 km north take 175 ms, against 3.4 ms on the sphere. The far cell loses the whole
  second-order term over the cell; a bound that keeps its convex part would need a new lemma.
- **Two assumptions that the proofs rest on.** The far cells and the links of the distance assume that
  GeographicLib's azimuths are accurate to 10⁻⁷ m, expressed as a distance; GeographicLib states 15 nm
  (`geographic-area-distance.md` §3.3). The window theorem of the snap bound assumes A1–A3 about `StrictMath`
  (`geographic-snap-bound.md`); `snap` verifies every position that it returns exactly, so a failure of A1–A3 makes
  it throw rather than return a wrong position.

## 8. References

- C. F. F. Karney, *Algorithms for geodesics*, J. Geodesy 87 (2013); GeographicLib 2.1.
- S2 Geometry Library: the design and documentation of `S2Builder`, `s2predicates`, `S2WindingOperation` and
  `S2BufferOperation`. Used as a reference for ideas only; no S2 code is included (D7).
- Microsoft, *Spatial Data Types Overview* (SQL Server `geography`: great elliptic arcs).
- `geographic-snap-bound.md`, `geographic-measures.md`, `geographic-kernel.md`, `exact-cga.md`.
