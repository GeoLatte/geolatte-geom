# Geographic point on surface

*Design note, 22 December 2026. Status: implemented in `GeographicPointOnSurface`.*

`pointOnSurface` returns a point that lies on a geographic geometry (`ST_PointOnSurface`). It follows the planar
`PointOnSurface` ([`exact-cga.md`](exact-cga.md#pointonsurface)): the point is chosen in floating point, and
whether it lies in the interior is decided exactly, so rounding errors can at worst cost a retry.

## 1. The result

- **Polygons.** For a geometry with polygons, a point in the *interior* of one of them, near its middle. For a
  multipolygon or a collection, the polygon with the widest interval (§2) is chosen. The point then lies in the
  interior of the union too.
- **Lines.** Otherwise, for a geometry with lines, the vertex nearest to the mean direction of the vertices that is
  not an endpoint of an open line. If there is none, it is the nearest endpoint.
- **Points.** Otherwise, the point nearest to the mean direction of the points. If the mean is not defined, as for
  two antipodal points, it is the first point.
- **No interior found.** A polygon of zero area has no interior. Its rings then count as lines, and the result is
  one of their vertices. The same holds when no candidate passes the exact test, which happens for extremely thin
  polygons, often because no position with double coordinates lies in their interior. The result is then on the
  boundary, but never outside.
- **Conventions.**
  - An empty geometry gives an empty point.
  - The result has the CRS of the geometry, which must be in degrees, with NaN for Z and M.
  - The longitude −180 is returned as 180.

The planar version takes the vertex nearest to the centroid. A centroid is not defined on the ellipsoid in this
library, so the mean direction takes its place. For a small geometry the two are close, and either is only a
tie-breaker.

## 2. The candidates

The plane has the horizontal scan line. On the ellipsoid there is no preferred direction, and a polygon can contain
a pole, cross the antimeridian, or be larger than a hemisphere. The scan curves are great ellipses, the sections of
the ellipsoid by planes through its centre. On the sphere of normals, the scan ellipse through a unit vector u, in
the direction of a unit vector v ⊥ u, is the great circle X(θ) = cos θ u + sin θ v.

**The crossings.** An edge a–b crosses the scan ellipse if a and b lie on either side of its plane, with normal
g = u × v. The crossing is X = |g·b| a + |g·a| b, and θ = atan2(v·X, u·X).
- Along the ellipse, the tangent is dX/dθ = g × X. The edge is crossed into the region to its left if
  (a × b) · (g × X) > 0, and out of it if that is negative.
- So the running sum of these signs is the depth of the polygon along the ellipse, up to a constant. For a valid
  polygon the depth is 0 or 1, and so the constant is fixed by the smallest running sum.
- The intervals of depth 1 lie inside. The candidate is the middle of one of them, widest first (up to 8 of them),
  rounded to a longitude and latitude.
- If no edge crosses the ellipse, u and −u are tried.

All of this is in floating point. It only chooses candidates; the decision is §3.

**The scan ellipses, in order.**
1. Through the normalised mean of the vertices of the exterior ring, at the azimuths 0°, 45°, 90° and 135°. For an
   ordinary polygon this is the middle, and the first ellipse gives the point.
2. Through the middle of each of the 12 longest edges, perpendicular to it. Such an ellipse always crosses the
   boundary, so it also works where the mean of the vertices does not exist or lies outside. Examples are a
   hemisphere, whose vertices around the equator have no mean, and the reverse of a small square, whose mean lies in
   the square.

For the reverse of a small square, the first family already works: the ellipse through the square has an interval
of nearly 360° outside the square, and its middle is the antipode of the square.

## 3. The exact test

A candidate x, with double coordinates, lies in the interior of a valid polygon with k rings if and only if:
- **It is on no edge.** This is decided with `onEdge`, which is exact, endpoints included.
- **The walks count it inside.** Since x lies on no ring, each ring has a defined left side. By the walk of
  `GeographicRelateComputer.leftOf` (exact orientations from a vertex of the ring), 1_L(ring)(x) is 1 if x is left
  of the ring, and 0 otherwise. For a valid polygon, x is in the polygon if and only if Σ 1_L(ring)(x) − (k − 1) = 1.
  - The holes lie inside the exterior ring, and do not overlap.
  - So outside the exterior ring, x is left of the k − 1 holes only.
  - In a hole, it is left of the exterior ring and of the other k − 2 holes.
  - In the polygon, it is left of all k rings.

This is the depth that the overlay uses (`GeographicOverlayGraph.depthAt`), for a single polygon. Its cost is O(n)
for n vertices.

## 4. Verification

**`GeographicPointOnSurfaceTest`** (16 tests). Each result is checked with the exact `contains`.
- A square, a frame whose middle is a hole, and a U shape.
- Polygons around the north and south poles, and across the antimeridian.
- The reverse of a square, larger than a hemisphere, and the region south of a ring around the pole.
- The northern and the western hemispheres, where only the second family of ellipses finds a point.
- **Slivers:**
  - one 1 mm wide and 10 km long;
  - one along the equator;
  - one 1 ulp wide along the meridian 100. No double longitude lies strictly between 100 and 100 + ulp, so no
    position lies in its interior, and the result must be a vertex;
  - 200 random slivers, 1 to 64 ulps wide.
- A zero-area ring, multipolygons and collections, lines and points.
- 300 random star-shaped polygons and their reverses, from 1 m to 6,000 km across.
- Buffers, annuli, unions of two discs, and their complements.
- Z and M, a CRS in grads (which throws), and the API.

**Mutations.** Each of these fails a test:
- accepting every candidate without the exact test;
- choosing the intervals outside;
- leaving out the ellipses through the longest edges;
- leaving out the on-edge test (the meridian sliver).

**Slivers.** Of 20,000 random slivers 1 to 64 ulps wide, as in the test, 91 % got a point in the interior and 9 % a
vertex. None got a point outside or elsewhere on the boundary. The planar `PointOnSurface` behaves the same way.

**Performance** (best of 7 runs):

| Polygon | Geographic | Planar `PointOnSurface` |
|---|---|---|
| Star with 1,000 vertices | 0.40 ms | 0.15 ms |
| Star with 100,000 vertices | 4.2 ms | 0.68 ms |
| Its reverse, larger than a hemisphere | 3.8 ms | — |
| Buffer of a point, 8,001 vertices | 0.53 ms | — |
| Sliver | 30 µs | — |

Most of the difference with the planar version is the conversion of the positions to normals.
