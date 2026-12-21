# Geographic operations: design and plan

*Plan for operations on geometries in a geographic CRS (`G2D` and subtypes). Written 18 November 2026; the status
columns track the implementation. All phases are done (3 December 2026); the research items R4 and R5 (§7) remain
open. For users, the [manual](manual.md#operations-on-geographic-geometries) describes the operations.*

Related documents:
- [`geographic-snap-bound.md`](geographic-snap-bound.md): the edge model (section 1.1) and the snap bound.
- [`exact-cga.md`](exact-cga.md): the exact planar foundation that this plan mirrors.

## 1. Scope

The goal is a `GeographicGeometryOperations` interface for `Geometry<P extends G2D>`, the counterpart of
`ProjectedGeometryOperations`:
- **measures:** length, perimeter, area and distance, in metres and square metres on the CRS ellipsoid;
- **predicates:** the spatial relations, `relate`, `isSimple`, `isValid` and `boundary`;
- **constructions:** intersection, union, difference, symmetric difference, `unaryUnion` and buffer;
- **utilities:** geodesic densification, and a helper for polygons that follow the PostGIS orientation convention.

Out of scope: heights and measures are carried as in the projected operations (2D results, Z and M NaN), and
geocentric CRSs are not covered.

## 2. Decisions

| # | Decision | Date | Rationale |
|---|---|---|---|
| D1 | **Edge model: great elliptic arcs on the CRS ellipsoid.** An edge is the section of the ellipsoid by the plane through its centre and both endpoints. | 18 Nov 2026 | It is the only ellipsoidal edge model with exact predicates and constructions (D2). It is SQL Server's documented model, and in effect that of PostGIS geography and BigQuery. Proof: `geographic-snap-bound.md` §1.1. |
| D2 | **Exact predicates.** All topological decisions are exact for the edge model. They are computed on the surface normals U(λ, φ) = (cos φ cos λ, cos φ sin λ, sin φ) with expansion arithmetic. | 17–18 Nov 2026 | Provable validity of the output on the stored lon/lat doubles, the same guarantee as the planar operations. Section 3 gives the impact on precision. |
| D3 | **Polygon interior: S2's orientation rule.** The interior lies to the left of counter-clockwise rings, and regions larger than a hemisphere are allowed. | 17 Nov 2026 | Overlay results can be larger than a hemisphere. PostGIS's rule (the smaller region, ignoring orientation) cannot represent them. A helper converts PostGIS-convention input. |
| D4 | **Snap rounding modelled on the design of S2Builder** (sites, snap radius, Voronoi-based edge snapping) onto the lon/lat double grid, with sites that carry their lon/lat. Implemented independently, with exact predicates throughout. | 17 Nov 2026 | It preserves topology, and its guarantees hold on the stored doubles. The snap bound δ is derived in `geographic-snap-bound.md`. |
| D5 | **Labelling in our own `OverlayGraph`**, extended for the sphere of normals with a reference point R that carries the depth of each input. S2BooleanOperation is not used. | 17 Nov 2026 | S2BooleanOperation decides some cases heuristically: full versus empty, and its floating point `EdgeChainOnLeft`. The winding-number labelling of our planar overlay and buffer carries over. |
| D6 | **Measures on the ellipsoid with GeographicLib-Java 2.1, vendored** into an internal package, plus an enum (`SPHEROID`, `SPHERE`) to select the earth model for measures. | Nov 2026 | Karney's algorithms are accurate to about 15 nm. Vendoring allows static tables, `StrictMath`, scratch objects without allocation, and the explicit conversion constants that the snap bound requires. The MIT notice is kept. |
| D7 | **An independent implementation, inspired by S2's design.** No S2 code is copied, translated or adapted, and S2 is not a dependency. S2 serves as a reference for ideas and published guarantees only; the algorithms, constants and proofs are our own. | 18 Nov 2026 (replaces "S2 code is adapted", 17 Nov) | A clean implementation that is built around exact predicates from the start, with our own correctness arguments where S2's are incomplete. It carries no Apache-2.0 obligations, and keeps the code base consistent with the planar exact-cga packages. S2 as a dependency was ruled out anyway: Maven Central only has S2 2.0.0, and the current version needs Java 21. |
| D8 | **Pluggable implementations.** The interface fixes the semantics. Precision and edge model are properties of an implementation, so a tolerance-based implementation can be added later (section 5). | 18 Nov 2026 | Requested by the maintainer; this mirrors `JTSGeometryOperations` next to the default projected implementation. |

Alternatives that were rejected:
- **Geodesic edges with tolerance predicates:** geodesics have no closed form, so no exact predicates exist for
  them (D2).
- **Gnomonic projection, and PostGIS's "best SRID" projection:** the result depends on the projection centre, and
  projecting back loses the guarantees on the stored lon/lat.
- **Spherical earth for topology:** not needed, because D1 is exact on the ellipsoid.

## 3. Exact predicates: the impact on precision

### 3.1 What is exact

- **Side of an edge, edge crossing, order of edges around a vertex, containment, and coincidence of points.**
  These are exact signs of polynomials in the normals of the input doubles. By §1.1 of the snap-bound note they
  are also exact on the ellipsoid.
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
| Crossing point construction, e_X | 1.1103·10⁻¹⁶ (exactly rounded); 8.9·10⁻¹⁶ with S2's construction | ≤ 0.71 nm; 5.7 nm | derived and tested (G3; snap note §8) |
| Displacement of a crossing point to its site, r_X ≥ e_X + δ | 8.51·10⁻¹⁶ | ≤ 5.45 nm (10.4 nm with S2's construction) | follows (G3) |
| Snap radius ρ: edges are rerouted through the sites within ρ | 1.0·10⁻¹⁵ | ≤ 6.4 nm | G5 (`geographic-snap-rounding.md`) |
| Output edge deviation, κρ | 1.1·10⁻¹⁵ | ≤ 7.0 nm | derived and enforced (G5) |
| Geodesic distance and length (GeographicLib) | — | ≈ 15 nm per geodesic | published by Karney |
| Area of a polygon with great elliptic edges | — | ≤ 1.2·10⁻⁸ m × perimeter + 10⁻¹⁵ × area (measured: 1.1·10⁻⁹ m × perimeter) | derived and tested (G7, `geographic-area-distance.md`) |
| Distance between geometries (`SPHEROID`) | — | ≤ max(1 µm, 10⁻⁹ × distance) + 15 nm above the minimum | certified search (G7) |
| Buffer: chord approximation of arcs (as in JTS, 8 segments per quadrant) and the inner margin | — | inside the true buffer (round styles); covers (1 − 10⁻³) d cos(3π/8q) − 2h, ≤ 1.2 % of the distance with q = 8 | proven containment, derived coverage (G8, `geographic-buffer.md`) |

For comparison:
- a coordinate rounded to 7 decimal digits of a degree is uncertain by about 1 cm, 10⁶ times more than the
  bounds above;
- the separation between a great elliptic arc and the geodesic with the same endpoints is the model difference
  of D1: 6.6 mm at 10 km, 0.66 m at 100 km and 66 m at 1 000 km.

**In practice, exactness costs no measurable precision.** All error terms are at the nanometre level. The
differences users will notice come from the model (D1) and from arc approximation in buffers, not from arithmetic.

### 3.3 What exactness costs

- **Performance.** 3×3 determinants of normals in double arithmetic, with filters first and expansions as a
  fallback.
  - The filters must use the actual length of the normals: |V| − 1 can reach 3.83 u.
  - Snapping occasionally needs the window search, a fallback of at most 13 × 17 candidates.
  - Expected cost is a small factor above floating point, as for the planar kernel. Measured in G6: the overlay
    costs 1.3–3× the exact planar overlay on the same coordinates (`geographic-overlay.md`, §9).
- **Implementation effort.** The snap rounding is written from scratch. S2Builder's design is the model, but its
  correctness argument has gaps, notably constructions of extra sites in floating point and the unbounded
  `IsEdgeBNearEdgeA`. G5 closes them with its own argument: fixed hot regions, an exact empty-sliver test, and
  anchors that provably terminate (`geographic-snap-rounding.md`).
- **Data whose edges were meant as geodesics** must be densified first (`densifyGeodesic`). The separation grows
  as the square of the edge length, so a separation tolerance gives a provable maximum edge length.

### 3.4 Guarantees offered to users

- Results of the constructions are valid, under the rules of `isValid` with the orientation rule D3, checked
  exactly on the stored doubles.
- Predicates are consistent with each other and with the constructions. For example, the intersection is empty
  if and only if `intersects` is false, apart from parts that collapse in the snap rounding, which by definition
  are smaller than r.
- Every construction states its bound: input vertices never move, crossing points move at most r_X, and edges
  deviate at most κρ = 1.1·10⁻¹⁵ (7 nm) from the exact result.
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
- **The `SPHEROID` / `SPHERE` enum only affects measures.** Topology is independent of the earth model (D1).
- **Units.** The kernel works in degrees. Topological operations (G4 and later) require a CRS in degrees,
  because converting another angular unit is not exact and would change the input vertices. The measures (G2)
  convert other units.

## 5. Pluggable implementations and a future tolerance-based implementation

The interface describes **what** each operation means. The implementation declares **how precisely** it computes
it, so that an implementation based on tolerances can be added without changing the API or the meaning of the
results.

### 5.1 Contract split

| Level | Applies to | Content |
|---|---|---|
| Semantics | every implementation | the CRS ellipsoid; the orientation rule D3; units (m, m²); handling of empty geometries and different CRSs; result types; exceptions |
| Declared properties | every implementation | `EdgeModel edgeModel()`: `GREAT_ELLIPTIC` or `GEODESIC`. `Precision precision()`: `EXACT` (with its constants r and e_X) or `TOLERANCE` (with ε in metres or radians) |
| Guarantees | per implementation | the exact implementation offers section 3.4. A tolerance implementation documents its own, typically: predicates are correct when features are more than ε apart, and validity holds after its own cleaning step |

- `edgeModel()` matters for a tolerance implementation that uses geodesic edges. Its results then differ from the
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
| G4 | Relate engine | `GeographicRelate` (DE-9IM, patterns, named predicates) on `GeographicRelateComputer`: contacts from a 3D box tree (`BoxTree`), nodes merged by exact order along edges, stars sorted around vertices and implicit crossings (new kernel predicate `compareDirectionsAtCrossing`), labelling by walks between components and from per-operand reference positions; `GeographicValidity` (rules of D3, with nesting checked by walks over one site per ring), `GeographicSimplicity`, `GeographicBoundary` (Mod-2 on exact positions); `reverse` (the complement, documented); `PostGisOrientation` (shared, Gauss–Bonnet in doubles). API: abstract topological methods on `GeographicGeometryOperations`, implemented in `DefaultGeographicGeometryOperations`; different CRSs and non-degree units throw. Kernel: shortcuts for identical coordinates and a static filter for the 2×2 minors, about 3× faster. Design: `geographic-relate.md`. Tests: `GeographicRelateTest` (including convex-polygon and complement-permutation properties), `GeographicValidityTest`, `GeographicSimplicityAndBoundaryTest`, `GeographicGeometryOperationsTest`, `EllipsoidPredicatesTest`. Follow-up: monotone chains for large polygons | done |
| G5 | Snap rounding | `GeographicSnapRounder` (internal, for G6): fixed hot regions (Voronoi cell ∩ cap of radius ρ = 10⁻¹⁵) over input vertices, which never move, and snapped crossings; edges rerouted through the sites whose hot regions they meet, found with a hull scan; an exact empty-sliver test and a deviation bound κρ, both enforced with anchors on the edge that provably terminate; exact output check. Kernel: `SnapPredicates`, `RootSigns` (signs with square roots), `EllipsoidConstructions.bisector`, tighter `crossI` filter. Design and proofs (topology theorem, termination): `geographic-snap-rounding.md`. Tests: `SnapPredicatesTest` (against 300-digit references on near ties), `GeographicSnapRounderTest` (exact property checks; bulge and deviation anchors; poles, antimeridian, pencils, near-parallel edges) | done |
| G6 | Overlay | `GeographicOverlay` (intersection, union, difference, symmetric difference, `unaryUnion`, also on `GeographicGeometryOperations`) on `GeographicOverlayGraph`: G5 snap rounding of lines, rings and isolated points (sites); nodes are sites, so edges on the same great ellipse (equator, meridians) are merged; depths anchored at a reference position R (more than 10⁻¹³ rad from the input, depth from the input rings, valid for the snapped rings by a homotopy argument), propagated by walks across the snapped edges; `GeographicOverlayResult`: boundary cycles grouped into polygons with R as the point at infinity (exact `leftOf`, cap filter), exterior ring = the cycle with the largest region on its right; a whole-ellipsoid result throws. Snap rounder: distance pre-filter, point sites, site indices. Design and proofs: `geographic-overlay.md`. Tests: `GeographicOverlayTest` (exact validity and area identities: squares on the equator and meridians, complements and results larger than a hemisphere, poles and antimeridian, lines and points, nearly coincident copies, random stars), `GeographicGeometryOperationsTest`; scratch stress of 240,000 overlays; benchmarks against the planar overlay (1.3–3×) | done |
| G7 | Area and distance between geometries | `GeographicArea`: Stokes on the sphere of normals, Area = R_q²(Ω − Σ n_z ∫ G(s) dθ) with a cancellation-free series for the authalic correction and Gauss–Legendre quadrature with a proven bound; Ω from apex triangles on difference vectors in double-double, with an exact branch decision near 0 and 4π (reference position, `leftOf`). `GeographicDistance`: 0 on exact intersection; best-first search over pairs of `BoxTree` nodes; closed form on the sphere; on the ellipsoid a certified branch-and-bound over cells of pairs of arcs, with a chord bound (Schur, slope of the geodesic excess) for near cells and a semi-concavity bound for far cells. API: `area` and geometry `distance` on `GeographicGeometryOperations`. Design and proofs: `geographic-area-distance.md`. Tests: `GeographicAreaTest` (exact lunes, octants, hemispheres; 60-digit references; complements; additivity under overlay; sphere), `GeographicDistanceTest` (brute-force references, nearly parallel and nearly antipodal arcs, symmetry, sphere closed forms); scratch stress of 3,000 areas and 6,400 distances | done |
| G8 | Buffer | `GeographicBuffer` (also on `GeographicGeometryOperations`, both earth models, all `BufferParameters` styles, \|d\| ≤ 5,000 km): offset points by GeographicLib `Direct` (true geodesic circles) at r = d − ε, joined by great elliptic arcs; `GeographicOffsetCurve` ports `OffsetCurve` with exact turn kinds, shortcuts and long-spike chunks united by the overlay; the pieces lie inside the buffer by a second-variation lemma (index-form comparison with K ≤ 1/b², geodesic curvature of great ellipses), with arcs subdivided until the bulge is ≤ 10⁻³ d; the union by winding number in the overlay graph, with the exact depth at the reference position from the input polygons and the winding numbers of the pieces; exact Douglas–Peucker simplification on normals. Design and proofs: `geographic-buffer.md`. Tests: `GeographicBufferTest` (point buffers against the geodesic circle, every style, poles and antimeridian, long edges and large distances, dense noisy lines, erosion, holes closing, larger than a hemisphere, sphere; containment and coverage checked with the certified distance of G7); scratch stress of 10,500 buffers; about 3× the planar buffer | done |
| G9 | Documentation | `manual.md`: the section *Operations on geographic geometries* (the model: edges, the orientation rule, positions, the CRS, earth models; the measures with their accuracy; topological operations and buffer; an example checked by running it). `migration.md`: the operations are new, and differ from PostGIS `geography` in the orientation rule, the area (great elliptic instead of geodesic edges, measured), and overlay and buffer on the ellipsoid instead of in a projection; the edge model is the same. README: features and the link to this plan | done |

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
  [`geographic-fixed-grid.md`](geographic-fixed-grid.md) (21 December 2026): the G5 snap rounding with grid nodes as
  sites, and the covering radius as snap radius; the window is a single node. Its decisions are taken; the
  implementation (phases F1–F5 there) is open.
- **R5: convex hull on the ellipsoid.** It is only defined for input within a hemisphere; the behaviour otherwise
  has to be decided.
- **R6: `SPHERE` measures.** Resolved in G2: the mean radius (2a + b)/3 with geodetic latitudes, as PostGIS uses
  for `use_spheroid = false` (`geographic-measures.md` §2).

## 8. References

- C. F. F. Karney, *Algorithms for geodesics*, J. Geodesy 87 (2013); GeographicLib 2.1.
- S2 Geometry Library: the design and documentation of `S2Builder`, `s2predicates`, `S2WindingOperation` and
  `S2BufferOperation`. Used as a reference for ideas only; no S2 code is included (D7).
- Microsoft, *Spatial Data Types Overview* (SQL Server `geography`: great elliptic arcs).
- `geographic-snap-bound.md`, `geographic-measures.md`, `geographic-kernel.md`, `exact-cga.md`.
