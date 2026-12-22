# Geographic convex hull

*Design note for item R5 of [`geographic-operations.md`](geographic-operations.md), 22 December 2026. Status:
implemented in `GeographicConvexHull`.*

This note covers the convex hull of geographic geometries. Like the planar `ConvexHull`
([`exact-cga.md`](exact-cga.md)), it is exact: its only geometric test is the exact orientation of three positions,
and its vertices are input positions.

## 1. Definition

**Convex in the edge model.** An edge is the shorter great elliptic arc between two positions: the section of the
ellipsoid by the plane through its centre and the two positions. A region is *convex* if it contains, with any two
of its points, the edge between them. Three views of this:
- **The central projection.** The arc between two points is the projection from the centre of the ellipsoid of the
  straight chord between them. So a gnomonic projection, from the centre onto a plane, maps every edge to a
  straight segment. A region within a hemisphere is convex if and only if its gnomonic image is convex.
- **The normals.** The normals along a great elliptic arc lie on a great circle of the sphere of normals: with N
  proportional to (x/a², y/a², z/b²), the plane m · P = 0 becomes (a²m_x, a²m_y, b²m_z) · N = 0. So the hull is
  the spherical convex hull of the normals of the positions. That is what the kernel computes, since its
  orientation test is the sign of det(a, b, c) on the normals.
- **Agreement with the other operations.** Every input edge is an arc between two points of the hull, so the hull
  covers the geometry, and `covers(hull, geometry)` is exactly true.

**Not geodesically convex.** A geodesically convex region contains the shortest geodesic between any two of its
points. On the ellipsoid, geodesics are not great ellipses, except along the meridians and the equator. They can be
up to this far apart (`geographic-measures.md` §3.2, largest for east–west edges near 45°):

| Edge length | 100 km | 1,000 km | 3,000 km | 10,000 km |
|---|---|---|---|---|
| Separation, at most | 0.66 m | 66 m | 611 m | 8.9 km |

A geodesic hull has three drawbacks:
- its edges are geodesics, which a polygon of this library cannot represent without densifying, and densifying
  makes the result an approximation;
- input edges can stick out of it by the separation above, so it would not cover the input;
- shortest geodesics are not unique for nearly antipodal points: two points on the equator of WGS 84 more than
  about 179.4° apart have two, one over each pole.

The two notions agree for f = 0.

**The hemisphere condition.** The hull is a proper region only if the positions lie within an *open* hemisphere:
on one side of a plane through the centre, strictly. Otherwise the smallest convex set that contains them is the
whole ellipsoid. A `Polygon` cannot represent the whole ellipsoid, so the hull then throws an
`IllegalArgumentException`, as the overlay does for a result that is the whole ellipsoid.
- **The decision.** Taken on 22 December 2026, against two alternatives:
  - returning a representation of the whole ellipsoid, as S2's `ConvexHull` does with its full loop. That needs a
    new concept in the geometry model, and in WKT and WKB, which have no such polygon.
  - returning something that is not the hull: an empty geometry, a box, or a hull in a projection. That breaks the
    guarantee that the hull covers the input.

  Apache Sedona also throws when the spherical hull is the whole sphere.
- **Borderline cases.** Positions in a closed hemisphere but in no open one throw too. Examples are three positions
  on the equator 120° apart, whose hull would be the whole equator, and two antipodal positions, between which the
  arc is not defined. Positions on a great ellipse within a half-turn give a `LineString`.
- **Polygons count with their region.** The reverse of a small square has the square's four vertices, which lie in
  a hemisphere, but it covers almost all of the ellipsoid, so its hull is the whole ellipsoid (§5).

## 2. The test for an open hemisphere

The positions lie in an open hemisphere if and only if the origin is not in the convex hull of their normals, that
is, if the cone K that they span is pointed.

**Lemma.** Let K be a closed pointed cone, and p ≠ 0. Then K + R₊p is pointed if and only if −p ∉ K.

*Proof.* If −p ∈ K, then p and −p both lie in K + R₊p. Conversely, suppose that x ≠ 0 and −x both lie in
K + R₊p: x = k₁ + t₁p and −x = k₂ + t₂p, with t₁, t₂ ≥ 0. Then 0 = k₁ + k₂ + (t₁ + t₂)p. If t₁ + t₂ = 0, then
x = k₁ and −x = k₂ both lie in K, which is pointed. So t₁ + t₂ > 0, and −p = (k₁ + k₂)/(t₁ + t₂) ∈ K. □

So the hull can be built one position at a time, and the input fails the condition exactly when the antipode of a
new position lies in the hull so far. That test needs no antipode: det(a, b, −p) = −det(a, b, p).

## 3. The incremental algorithm

The hull so far is one of three things:
- **A position v.** A new position p is skipped if it is v (`samePosition`). If it is antipodal to v, the hull
  throws. Otherwise the hull becomes the arc v–p.
- **An arc lo–hi**, shorter than a half-turn.
  - If p is off its great ellipse, the hull becomes the triangle (lo, hi, p), counterclockwise.
  - If p is on it, p = x·lo + y·hi. The signs of x and y come from Cramer's rule against an axis w off the great
    ellipse: x has the sign of det(p, hi, w) · det(lo, hi, w), and y that of det(lo, p, w) · det(lo, hi, w). One
    of the axes (0, 0, 1), (1, 0, 0) and (0, 1, 0) is off it.
  - If x, y ≥ 0, p is on the arc. If x, y ≤ 0, its antipode is, and the hull throws. Otherwise p replaces the end
    beyond which it lies.
- **A strictly convex polygon**, counterclockwise, in an open hemisphere. Let oⱼ = orientation(vⱼ, vⱼ₊₁, p).
  - If no oⱼ is negative, p is inside or on the boundary, and is skipped. A convex polygon in an open hemisphere is
    the intersection of the closed hemispheres to the left of its edges.
  - If none is positive, its antipode is inside, and the hull throws.
  - Otherwise the edges that p lies to the right of are consecutive, since the hull of the polygon and p lies in an
    open hemisphere (§2), where the gnomonic projection makes this the planar case. Their inner vertices are
    replaced by p.
  - An end vertex of that chain is dropped as well if the edge on its other side has oⱼ = 0. Then p extends that
    edge, and the vertex is no longer a corner. This happens at most once on each side.

The positions are added in their order, so of positions that are the same position, the first one is kept. The cost
is O(n·h) for h vertices.

## 4. Large inputs: the monotone chain in a certified frame

Above 64 positions, the hull of a sample of 64 positions (every n/64-th) is computed with the incremental algorithm.
That is exact, so a sample that fails the hemisphere test fails the whole input: random positions on the whole
ellipsoid throw after the sample.

**The pole.** For a polygon hull, the pole is n = Σ êⱼ, the sum of the unit normals of its edges, êⱼ in the
direction of vⱼ × vⱼ₊₁.
- Each êⱼ is a generator of the polar cone {n : n · v ≥ 0 for every vertex v}, and n is a positive combination of
  all of them.
- Then n · vᵢ = Σⱼ êⱼ · vᵢ: each term is at least 0, and those of the edges that do not end at vᵢ are positive. So in
  exact arithmetic the pole lies within 90° of every vertex.

For an arc the pole is the sum of its ends, and for a position, the position.

**The frame.** From the pole, in floating point, two unit vectors are formed: m, perpendicular to n, and
m₂ = n × m. Both are made into `NVector`s. Let C = m × m₂, computed exactly. The frame is *certified* if
det(m, m₂, p) = C · p > 0 for every position p, by the exact orientation test. If it is not, the positions that fail
(at most 64) are added to the sample, and the pole is formed again. After 8 rounds, the incremental algorithm is
run on all positions.

**The order.** Take E = C × m.
- (E, −m|C|², C) is a right-handed orthogonal frame, since C is exactly perpendicular to m and m₂. Every position
  has C · p > 0, so the gnomonic projection x = E · p / C · p, y = −m · p / C · p is defined for all of them.
- (E · p)(C · q) − (E · q)(C · p) = (E × C) · (p × q) = |C|² det(m, p, q). So x(p) > x(q) if and only if
  det(m, p, q) > 0.
- Likewise, y(p) > y(q) if and only if det(E, p, q) > 0. m₂ = αm + βE/|E|, with β proportional to
  m₂ · (C × m) = C · C > 0. So where det(m, p, q) = 0, det(m₂, p, q) has the sign of y(p) − y(q).
- Both are 0 only for the same position: p × q is then parallel to C, and perpendicular to p, while C · p > 0.
- The frame is right-handed, so a left turn in the projection is a positive orientation.

So sorting by (det(m, p, q), then det(m₂, p, q)) is the lexicographic order of the projection, and Andrew's
monotone chain with the exact orientation gives the hull, as in the plane. The sort is stable, so the first of
equal positions is kept. Before the sort, the Akl–Toussaint heuristic removes the positions strictly inside the
octagon of the extreme positions in x, y, x + y and x − y. The coordinates are in floating point, and the test is
exact, with the argument of the planar `ConvexHull`.

**When no frame is certified.** That needs positions so close to the boundary of every hemisphere that contains
them that no pole within 90° of all of them can be rounded to doubles. In the tests, even 30,000 positions at random
longitudes 10⁻¹³° north of the equator were certified on the first round. The fallback is exact, and costs O(n·h).

## 5. Polygons

With polygons, the vertices lying in an open hemisphere is not enough. Let H be the hull of the vertices. The rings
lie in H, since their edges are arcs between points of H. The outside of H is connected, so every polygon contains
all of it or none of it. If one contains all of it, it contains a closed hemisphere, and its hull is the whole
ellipsoid.

The test takes a position y strictly to the right of an edge of H, which is outside H:
- the antipode of the pole of H, or failing that, the antipode of a vertex of H;
- certified by an exact orientation.

It then counts the polygons that contain y, exactly, by walks (`GeographicOverlayGraph.depthAt`). y lies on none of
the rings, since they lie in H. If the count is not 0, the hull throws.

## 6. Results

The conventions are those of the planar `ConvexHull`:
- **Type.**
  - an empty `GeometryCollection` for an empty geometry;
  - a `Point` if all positions are the same position;
  - a `LineString` between the two extreme positions, if all lie on one great ellipse;
  - a counterclockwise `Polygon` otherwise, with the hull to its left (the orientation rule).
- **Strictly convex.** Positions on an edge of the hull, but not at a corner, are not vertices.
- **Vertices.** The vertices are input positions, the same instances, so Z and M are preserved. Of positions that
  are the same position (the poles at any longitude, or the longitudes −180 and 180), the first one is used.
- **Order.** The vertices start at the smallest longitude, and of those the smallest latitude, so the result does
  not depend on the order of the positions, apart from the choice between equal ones.
- **CRS.** The CRS must be in degrees, as for the other topological operations.

## 7. Verification

**`GeographicConvexHullTest`** (14 tests)
- **Results by type:** the empty geometry, a point, positions on the equator, on a meridian and over a pole, a
  square with positions inside and on its edges, an L-shaped polygon, the antimeridian, and a pole inside the hull.
- **The edge model:** the hull of four positions on 60°N excludes (45, 62), because the arcs between the positions
  reach 67.8°N.
- **Edges extended:** a position that extends an edge, on both sides, in both algorithms.
- **Z and M**, and the API.
- **The whole ellipsoid:**
  - antipodal positions, three positions around the equator, a tetrahedron, and a line around the globe;
  - the reverse of a small square;
  - 10,000 random positions on the whole ellipsoid;
  - 10,000 within 80° of a position, plus its antipode.
- **The boundary of a hemisphere:**
  - 200 positions 10⁻¹³° north of the equator give a 200-gon around the pole;
  - on the equator, they throw;
  - half of the equator gives a `LineString`;
  - a ring on 1°N is its own hull, and its reverse throws.
- **Random inputs:** 120 runs of 3 to 3,000 positions, in caps of radius up to 89.9°, some on a circle and some
  repeated. Each run checks that:
  - every turn is a strict left turn;
  - every position is on the left of every edge, or on it;
  - the result is valid;
  - the fast path and the incremental algorithm agree;
  - a permutation of the input gives the same result.
- **Lines and polygons:** the hull covers random lines, and the hull of a hull is itself.
- **Mutations:** removing the antipode test, the polygon test, or the dropping of collinear vertices each fails a
  test.

**Performance** (best of 5 runs):

| Input | Geographic | Planar `ConvexHull` |
|---|---|---|
| 100,000 random positions in a cap of 30° | 11 ms | 4.7 ms |
| 100,000 positions on a circle, all vertices | 11 ms | — |
| 100,000 random positions on the whole ellipsoid (throws) | 5.1 ms | — |
| 10,000 positions 10⁻¹³° north of the equator | 2.0 ms | — |

The planar reference is 100,000 normally distributed positions in metres. Most of the difference is the
computation of the normals.
