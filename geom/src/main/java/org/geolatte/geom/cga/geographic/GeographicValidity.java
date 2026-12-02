/*
 * This file is part of the GeoLatte project.
 *
 *     GeoLatte is free software: you can redistribute it and/or modify
 *     it under the terms of the GNU Lesser General Public License as published by
 *     the Free Software Foundation, either version 3 of the License, or
 *     (at your option) any later version.
 *
 *     GeoLatte is distributed in the hope that it will be useful,
 *     but WITHOUT ANY WARRANTY; without even the implied warranty of
 *     MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *     GNU Lesser General Public License for more details.
 *
 *     You should have received a copy of the GNU Lesser General Public License
 *     along with GeoLatte.  If not, see <http://www.gnu.org/licenses/>.
 *
 * Copyright (C) 2010 - 2026 and Ownership of code is shared by:
 * Geovise bvba - Generaal Eisenhowerlei 9 - 2140 Antwerpen (http://www.geovise.com)
 */

package org.geolatte.geom.cga.geographic;

import org.geolatte.geom.*;
import org.geolatte.geom.SegmentIntersection;
import org.geolatte.geom.curve.HilbertCurve;

import java.util.*;

import static org.geolatte.geom.cga.geographic.exact.EllipsoidPredicates.*;

/**
 * Exact test of the validity of a geographic geometry, on the ellipsoid of its CRS with great elliptic edges, and
 * with the orientation rule of {@code GeographicGeometryOperations}: the interior of a polygon lies to the left of
 * each of its rings.
 *
 * <ul>
 *     <li>All coordinates must be finite, with latitudes in [&minus;90, 90].</li>
 *     <li>No two consecutive positions may be antipodal: the edge between them is not defined.</li>
 *     <li>A line string must have at least two distinct positions.</li>
 *     <li>A linear ring must be closed, have at least three distinct positions, and be simple.</li>
 *     <li>A polygon: its rings are valid linear rings; two rings meet at most in single points, where they do not
 *     cross; the region to the right of each hole lies in the region to the left of the exterior ring, and the
 *     regions to the right of the holes do not overlap; and the interior is connected.</li>
 *     <li>A multipolygon: its polygons are valid, their interiors do not intersect, and their boundaries meet at most
 *     in single points, where they do not cross.</li>
 *     <li>A multipoint, multi line string or geometry collection is valid if its elements are valid. An empty
 *     geometry is valid.</li>
 * </ul>
 *
 * <p>A polygon may cover more than a hemisphere: a single clockwise ring is the complement of the region it
 * encloses counterclockwise. Positions are the same if their surface normals have the same direction.</p>
 *
 * <p>The result is exact for the given coordinates. The nesting of the rings is checked with walks (see
 * {@link Walks}): for each polygon P with k rings, the depth 1<sub>P</sub> = &Sigma; 1<sub>L(ring)</sub> &minus;
 * (k &minus; 1) must be 0 or 1 everywhere, and so must the sum over the polygons. Once the rings are known not to
 * cross, these depths are constant along each side of each ring, and every face is next to a ring, so they are
 * evaluated in all sectors around one position of each ring.</p>
 *
 * <p>The reported location of a problem is a position of the geometry, except for a proper crossing of two edges,
 * whose location is the (rounded) crossing point.</p>
 */
public final class GeographicValidity {

    /**
     * The reasons why a geometry is not valid
     */
    public enum Problem {
        /** The geometry is valid */
        NONE,
        /** A coordinate is NaN or infinite, or a latitude is not in [-90, 90] */
        INVALID_COORDINATE,
        /** Two consecutive positions are antipodal: the edge between them is not defined */
        ANTIPODAL_EDGE,
        /** A line string has fewer than two distinct positions, or a ring fewer than three */
        TOO_FEW_POINTS,
        /** A ring is not closed */
        RING_NOT_CLOSED,
        /** A ring passes through the same position twice */
        RING_SELF_INTERSECTION,
        /** Two rings cross, or overlap */
        SELF_INTERSECTION,
        /** The region of a hole is not inside the region of the exterior ring of its polygon */
        HOLE_OUTSIDE_SHELL,
        /** The regions of two holes of a polygon overlap */
        NESTED_HOLES,
        /** The interiors of polygons of a multipolygon intersect */
        NESTED_SHELLS,
        /** The interior of a polygon is not connected */
        DISCONNECTED_INTERIOR
    }

    private static final GeographicValidity VALID = new GeographicValidity(Problem.NONE, Double.NaN, Double.NaN);

    private final Problem problem;
    private final double lon, lat;

    private GeographicValidity(Problem problem, double lon, double lat) {
        this.problem = problem;
        this.lon = lon;
        this.lat = lat;
    }

    private static GeographicValidity at(Problem problem, NVector p) {
        return new GeographicValidity(problem, p.getLon(), p.getLat());
    }

    /**
     * @return true if the geometry is valid
     * @throws IllegalArgumentException if the CRS is not geographic or not in degrees
     */
    public static boolean isValid(Geometry<?> geometry) {
        return of(geometry).isValid();
    }

    /**
     * @return the validity of the geometry, with the first problem found
     * @throws IllegalArgumentException if the CRS is not geographic or not in degrees
     */
    public static GeographicValidity of(Geometry<?> geometry) {
        Frame.forTopology(geometry);
        return check(geometry, new double[Math.max(2, geometry.getCoordinateDimension())]);
    }

    /**
     * @return true if the geometry is valid
     */
    public boolean isValid() {
        return problem == Problem.NONE;
    }

    /**
     * @return the problem, {@link Problem#NONE} if the geometry is valid
     */
    public Problem getProblem() {
        return problem;
    }

    /**
     * @return the longitude in degrees of the location of the problem; NaN if the geometry is valid, or for an invalid
     * coordinate
     */
    public double getLon() {
        return lon;
    }

    /**
     * @return the latitude in degrees of the location of the problem; NaN if the geometry is valid, or for an invalid
     * coordinate
     */
    public double getLat() {
        return lat;
    }

    @Override
    public String toString() {
        return isValid() ? "Valid" : problem + " at (" + lon + ", " + lat + ")";
    }

    private static GeographicValidity check(Geometry<?> geometry, double[] c) {
        if (geometry.isEmpty()) return VALID;
        if (geometry instanceof Point) {
            return vectors(geometry.getPositions(), c) == null ? invalidCoordinate() : VALID;
        }
        if (geometry instanceof LinearRing) {
            List<NVector[]> rings = new ArrayList<>(1);
            GeographicValidity v = addRing(geometry.getPositions(), c, rings);
            if (v != VALID) return v;
            NVector[] vs = rings.get(0);
            GeographicValidity[] error = {VALID};
            new EdgeContacts(rings).find((a, i, b, j, kind) -> {
                if (!GeographicSimplicity.selfContact(vs, true, i, j, kind)) return false;
                error[0] = at(Problem.RING_SELF_INTERSECTION, EdgeContacts.contactPoint(vs, i, vs, j, kind));
                return true;
            });
            return error[0];
        }
        if (geometry instanceof LineString) {
            NVector[] vs = vectors(geometry.getPositions(), c);
            if (vs == null) return invalidCoordinate();
            Object distinct = distinct(vs, false);
            if (distinct instanceof GeographicValidity) return (GeographicValidity) distinct;
            return ((NVector[]) distinct).length >= 2 ? VALID : at(Problem.TOO_FEW_POINTS, vs[0]);
        }
        if (geometry instanceof Polygon) {
            return polygonal(Collections.singletonList((Polygon<?>) geometry), c);
        }
        if (geometry instanceof MultiPolygon) {
            MultiPolygon<?> multi = (MultiPolygon<?>) geometry;
            List<Polygon<?>> polygons = new ArrayList<>();
            for (int i = 0; i < multi.getNumGeometries(); i++) polygons.add(multi.getGeometryN(i));
            return polygonal(polygons, c);
        }
        if (geometry instanceof AbstractGeometryCollection) {
            AbstractGeometryCollection<?, ?> collection = (AbstractGeometryCollection<?, ?>) geometry;
            for (int i = 0; i < collection.getNumGeometries(); i++) {
                GeographicValidity v = check(collection.getGeometryN(i), c);
                if (!v.isValid()) return v;
            }
            return VALID;
        }
        throw new IllegalArgumentException("Unsupported geometry type: " + geometry.getGeometryType());
    }

    // ---------------------------------------------------------------------------------------------------------
    // coordinates
    // ---------------------------------------------------------------------------------------------------------

    private static GeographicValidity invalidCoordinate() {
        return new GeographicValidity(Problem.INVALID_COORDINATE, Double.NaN, Double.NaN);
    }

    // the vectors of the positions; null if a coordinate is invalid
    private static NVector[] vectors(PositionSequence<?> positions, double[] c) {
        int n = positions.size();
        NVector[] vs = new NVector[n];
        for (int i = 0; i < n; i++) {
            positions.getCoordinates(i, c);
            if (!Double.isFinite(c[0]) || !(Math.abs(c[1]) <= 90)) return null;
            vs[i] = NVector.of(c[0], c[1]);
        }
        return vs;
    }

    // the positions without repeated consecutive ones (for a ring: closed with the first position), or the problem
    // of two antipodal consecutive positions
    private static Object distinct(NVector[] vs, boolean ring) {
        List<NVector> result = new ArrayList<>(vs.length + 1);
        for (NVector v : vs) {
            if (!result.isEmpty()) {
                NVector last = result.get(result.size() - 1);
                if (samePosition(last, v)) continue;
                if (antipodal(last, v)) return at(Problem.ANTIPODAL_EDGE, last);
            }
            result.add(v);
        }
        if (ring) {
            int n = result.size();
            if (n > 1 && samePosition(result.get(0), result.get(n - 1))) result.remove(n - 1);
            if (result.size() > 1) {
                NVector last = result.get(result.size() - 1);
                if (antipodal(last, result.get(0))) return at(Problem.ANTIPODAL_EDGE, last);
                result.add(result.get(0));
            }
        }
        return result.toArray(new NVector[0]);
    }

    // checks the positions of a ring, and adds them closed, without repeated consecutive positions
    private static GeographicValidity addRing(PositionSequence<?> positions, double[] c, List<NVector[]> rings) {
        NVector[] vs = vectors(positions, c);
        if (vs == null) return invalidCoordinate();
        if (!samePosition(vs[0], vs[vs.length - 1])) return at(Problem.RING_NOT_CLOSED, vs[0]);
        Object distinct = distinct(vs, true);
        if (distinct instanceof GeographicValidity) return (GeographicValidity) distinct;
        NVector[] ring = (NVector[]) distinct;
        if (ring.length < 4) return at(Problem.TOO_FEW_POINTS, vs[0]);
        rings.add(ring);
        return VALID;
    }

    // ---------------------------------------------------------------------------------------------------------
    // polygons
    // ---------------------------------------------------------------------------------------------------------

    /**
     * A direction from a position, along an edge of a ring; delta is +1 if the ring leaves the position along it,
     * -1 if it arrives along it. Crossing it counterclockwise around the position changes the indicator of the
     * region to the left of the ring by delta.
     */
    private static final class Ray {
        final int ring;
        final NVector to;
        final int delta;

        Ray(int ring, NVector to, int delta) {
            this.ring = ring;
            this.to = to;
            this.delta = delta;
        }
    }

    /**
     * A position where rings touch, or a vertex of a single ring, with the rays of the rings through it
     */
    private static final class Site {
        final NVector p;
        final Set<Long> vertices = new LinkedHashSet<>();     // (ring, vertex)
        final Set<Long> interiors = new LinkedHashSet<>();    // (ring, edge) that contain p in their interior
        Ray[] rays;
        NVector[] targets;

        Site(NVector p) {
            this.p = p;
        }

        void sortRays(List<NVector[]> rings) {
            List<Ray> list = new ArrayList<>();
            for (long key : vertices) {
                int r = (int) (key >>> 32), k = (int) key;
                NVector[] vs = rings.get(r);
                int n = vs.length - 1;
                list.add(new Ray(r, vs[k + 1], 1));
                list.add(new Ray(r, vs[k == 0 ? n - 1 : k - 1], -1));
            }
            for (long key : interiors) {
                int r = (int) (key >>> 32), j = (int) key;
                NVector[] vs = rings.get(r);
                list.add(new Ray(r, vs[j + 1], 1));
                list.add(new Ray(r, vs[j], -1));
            }
            list.sort((r1, r2) -> compareDirections(p, r1.to, r2.to));
            rays = list.toArray(new Ray[0]);
            targets = new NVector[rays.length];
            for (int i = 0; i < rays.length; i++) targets[i] = rays[i].to;
        }
    }

    private static long key(int ring, int index) {
        return ((long) ring << 32) | index;
    }

    private static GeographicValidity polygonal(List<? extends Polygon<?>> polygons, double[] c) {
        List<NVector[]> rings = new ArrayList<>();
        List<Integer> polygonOf = new ArrayList<>();
        List<Integer> shellOf = new ArrayList<>();
        for (Polygon<?> polygon : polygons) {
            if (polygon.isEmpty()) continue;
            int id = shellOf.size();
            shellOf.add(rings.size());
            for (int r = 0; r <= polygon.getNumInteriorRing(); r++) {
                LinearRing<?> ring = r == 0 ? polygon.getExteriorRing() : polygon.getInteriorRingN(r - 1);
                GeographicValidity v = addRing(ring.getPositions(), c, rings);
                if (v != VALID) return v;
                polygonOf.add(id);
            }
        }
        if (rings.isEmpty()) return VALID;
        Touches touches = new Touches(rings);
        // the edges of the rings that meet: only different rings may meet, and only in isolated points
        GeographicValidity[] error = {VALID};
        EdgeContacts contacts = new EdgeContacts(rings);
        contacts.find((a, i, b, j, kind) -> {
            NVector[] ca = rings.get(a), cb = rings.get(b);
            if (a == b) {
                if (!GeographicSimplicity.selfContact(ca, true, i, j, kind)) return false;
                error[0] = at(Problem.RING_SELF_INTERSECTION, EdgeContacts.contactPoint(ca, i, cb, j, kind));
                return true;
            }
            if (kind != SegmentIntersection.TOUCHING) {
                error[0] = at(Problem.SELF_INTERSECTION, EdgeContacts.contactPoint(ca, i, cb, j, kind));
                return true;
            }
            touches.add(a, i, b, j);
            touches.add(b, j, a, i);
            return false;
        });
        if (!error[0].isValid()) return error[0];
        List<Site> sites = touches.sites();
        for (Site site : sites) {
            GeographicValidity v = checkCrossing(site);
            if (!v.isValid()) return v;
        }
        GeographicValidity v = checkNesting(rings, polygonOf, shellOf, touches, contacts);
        if (!v.isValid()) return v;
        return checkConnected(rings.size(), polygonOf, sites);
    }

    /**
     * The positions where rings touch: vertices of rings (identified by union-find on the vertices at the same
     * position), with the edges that contain them in their interior
     */
    private static final class Touches {
        final List<NVector[]> rings;
        final int[] offsets;
        final int[] parent;
        final boolean[] touching;
        final List<long[]> incidences = new ArrayList<>();   // {vertex id, ring, edge}

        Touches(List<NVector[]> rings) {
            this.rings = rings;
            this.offsets = new int[rings.size() + 1];
            for (int r = 0; r < rings.size(); r++) offsets[r + 1] = offsets[r] + rings.get(r).length - 1;
            this.parent = new int[offsets[rings.size()]];
            for (int i = 0; i < parent.length; i++) parent[i] = i;
            this.touching = new boolean[parent.length];
        }

        int id(int ring, int vertex) {
            int n = rings.get(ring).length - 1;
            return offsets[ring] + (vertex == n ? 0 : vertex);
        }

        int find(int i) {
            while (parent[i] != i) {
                parent[i] = parent[parent[i]];
                i = parent[i];
            }
            return i;
        }

        void union(int i, int j) {
            int a = find(i), b = find(j);
            if (a != b) parent[Math.max(a, b)] = Math.min(a, b);
        }

        // the endpoints of edge i of ring a that lie on edge j of ring b
        void add(int a, int i, int b, int j) {
            NVector[] ca = rings.get(a), cb = rings.get(b);
            for (int end = 0; end < 2; end++) {
                NVector x = ca[i + end];
                if (!onEdge(cb[j], cb[j + 1], x)) continue;
                int vx = id(a, i + end);
                touching[vx] = true;
                if (samePosition(x, cb[j])) {
                    touching[id(b, j)] = true;
                    union(vx, id(b, j));
                } else if (samePosition(x, cb[j + 1])) {
                    touching[id(b, j + 1)] = true;
                    union(vx, id(b, j + 1));
                } else {
                    incidences.add(new long[]{vx, b, j});
                }
            }
        }

        boolean touching(int ring, int vertex) {
            return touching[id(ring, vertex)];
        }

        private Map<Integer, Site> byRoot;

        // the sites, one per position where rings touch
        List<Site> sites() {
            byRoot = new LinkedHashMap<>();
            for (int r = 0; r < rings.size(); r++) {
                NVector[] vs = rings.get(r);
                for (int k = 0; k + 1 < vs.length; k++) {
                    int id = id(r, k);
                    if (!touching[id]) continue;
                    int root = find(id);
                    byRoot.computeIfAbsent(root, x -> new Site(vertex(x))).vertices.add(key(r, k));
                }
            }
            for (long[] incidence : incidences) {
                int root = find((int) incidence[0]);
                byRoot.get(root).interiors.add(key((int) incidence[1], (int) incidence[2]));
            }
            for (Site site : byRoot.values()) site.sortRays(rings);
            return new ArrayList<>(byRoot.values());
        }

        Site siteOf(int ring, int vertex) {
            return byRoot.get(find(id(ring, vertex)));
        }

        private NVector vertex(int id) {
            int r = Arrays.binarySearch(offsets, id);
            if (r < 0) r = -r - 2;
            return rings.get(r)[id - offsets[r]];
        }
    }

    /**
     * Rings that touch in a position must not cross there: around the position, the two rays of each ring must not
     * be separated by a single ray of another ring (the rays form nested pairs)
     */
    private static GeographicValidity checkCrossing(Site site) {
        Map<Integer, Integer> count = new HashMap<>();
        for (Ray r : site.rays) count.merge(r.ring, 1, Integer::sum);
        for (int k : count.values()) {
            if (k != 2) return at(Problem.RING_SELF_INTERSECTION, site.p);
        }
        Deque<Integer> open = new ArrayDeque<>();
        Set<Integer> seen = new HashSet<>();
        for (Ray r : site.rays) {
            if (seen.add(r.ring)) {
                open.push(r.ring);
            } else if (!open.isEmpty() && open.peek() == r.ring) {
                open.pop();
            } else {
                return at(Problem.SELF_INTERSECTION, site.p);
            }
        }
        return VALID;
    }

    /**
     * The depths per polygon at the current point of a walk, and their sum
     */
    private static final class Depths {
        final int[] left;        // per ring: 1 if the point lies in the region to its left
        final int[] depth;       // per polygon
        final int[] polygonOf, shellOf;
        int total, negatives;

        Depths(int[] left, int[] polygonOf, int[] shellOf) {
            this.left = left;
            this.polygonOf = polygonOf;
            this.shellOf = shellOf;
            this.depth = new int[shellOf.length];
            for (int r = 0; r < left.length; r++) depth[polygonOf[r]] += left[r];
            for (int p = 0; p < shellOf.length; p++) {
                int rings = (p + 1 < shellOf.length ? shellOf[p + 1] : left.length) - shellOf[p];
                depth[p] -= rings - 1;
                total += depth[p];
                if (depth[p] < 0) negatives++;
            }
        }

        void apply(int ring, int delta) {
            left[ring] += delta;
            int p = polygonOf[ring];
            int before = depth[p];
            depth[p] += delta;
            total += delta;
            if (before < 0 && depth[p] >= 0) negatives--;
            if (before >= 0 && depth[p] < 0) negatives++;
        }

        Problem problem() {
            if (negatives > 0) {
                for (int p = 0; p < depth.length; p++) {
                    if (depth[p] < 0) return left[shellOf[p]] == 0 ? Problem.HOLE_OUTSIDE_SHELL : Problem.NESTED_HOLES;
                }
            }
            return total > 1 ? Problem.NESTED_SHELLS : Problem.NONE;
        }
    }

    /**
     * The rings no longer cross or overlap. A walk visits one position of each ring (its first vertex) and checks
     * the depths in all sectors around it.
     */
    private static GeographicValidity checkNesting(List<NVector[]> rings, List<Integer> polygonOf,
                                                   List<Integer> shellOf, Touches touches,
                                                   EdgeContacts contacts) {
        int count = rings.size();
        // the sites: where the first vertex of a ring touches other rings, or the first vertex alone
        List<Site> sites = new ArrayList<>();
        Set<Site> seen = new HashSet<>();
        for (int r = 0; r < count; r++) {
            if (touches.touching(r, 0)) {
                Site site = touches.siteOf(r, 0);
                if (seen.add(site)) sites.add(site);
            } else {
                Site site = new Site(rings.get(r)[0]);
                site.vertices.add(key(r, 0));
                site.sortRays(rings);
                sites.add(site);
            }
        }
        double[] lons = new double[sites.size()], lats = new double[sites.size()];
        for (int i = 0; i < sites.size(); i++) {
            lons[i] = sites.get(i).p.getLon();
            lats[i] = sites.get(i).p.getLat();
        }
        int[] order = HilbertCurve.order(lons, lats);
        NVector first = sites.get(order[0]).p;
        NVector reference = Walks.reference(p -> samePosition(p, first) || antipodal(p, first)
                || onRing(rings, contacts, p));
        int[] left = new int[count];
        for (int r = 0; r < count; r++) left[r] = GeographicRelateComputer.leftOf(rings.get(r), reference);
        Depths depths = new Depths(left, toArray(polygonOf), toArray(shellOf));
        NVector current = reference;
        for (int s = 0; s < order.length; s++) {
            Site site = sites.get(order[s]);
            walk(rings, contacts, current, site.p, depths);
            int k = site.rays.length;
            int sector = Walks.sector(site.p, site.targets, current, true);
            for (int step = 1; step <= k; step++) {
                Ray ray = site.rays[(sector + step) % k];
                depths.apply(ray.ring, ray.delta);
                Problem problem = depths.problem();
                if (problem != Problem.NONE) return at(problem, site.p);
            }
            if (s + 1 == order.length) break;
            NVector next = sites.get(order[s + 1]).p;
            NVector target = antipodal(site.p, next) ? reference : next;
            int departure = Walks.sector(site.p, site.targets, target, false);
            while (sector != departure) {
                sector = (sector + 1) % k;
                Ray ray = site.rays[sector];
                depths.apply(ray.ring, ray.delta);
            }
            if (target == reference) {
                walk(rings, contacts, site.p, reference, depths);
                current = reference;
            } else {
                current = site.p;
            }
        }
        return VALID;
    }

    private static int[] toArray(List<Integer> list) {
        int[] a = new int[list.size()];
        for (int i = 0; i < a.length; i++) a[i] = list.get(i);
        return a;
    }

    private static boolean onRing(List<NVector[]> rings, EdgeContacts contacts, NVector p) {
        double[] box = new double[6];
        BoxTree.pointBox(p, box, 0);
        boolean[] on = {false};
        contacts.query(box, (r, j) -> {
            NVector[] vs = rings.get(r);
            if (!on[0] && onEdge(vs[j], vs[j + 1], p)) on[0] = true;
        });
        return on[0];
    }

    private static void walk(List<NVector[]> rings, EdgeContacts contacts, NVector u, NVector v, Depths depths) {
        contacts.query(Walks.box(u, v), (r, j) -> {
            NVector[] vs = rings.get(r);
            int d = Walks.crossing(u, v, vs[j], vs[j + 1]);
            if (d != 0) depths.apply(r, d);
        });
    }

    /**
     * The interior of a polygon is connected if its rings and the positions where they touch form no cycle: a ring,
     * or a chain of rings, that touches another in two positions encloses a part of the interior
     */
    private static GeographicValidity checkConnected(int ringCount, List<Integer> polygonOf, List<Site> sites) {
        int size = ringCount;
        for (Site site : sites) size += site.rays.length;
        int[] parent = new int[size];
        for (int i = 0; i < size; i++) parent[i] = i;
        int next = ringCount;
        for (Site site : sites) {
            Map<Integer, Set<Integer>> byPolygon = new HashMap<>();
            for (Ray ray : site.rays) {
                byPolygon.computeIfAbsent(polygonOf.get(ray.ring), k -> new LinkedHashSet<>()).add(ray.ring);
            }
            for (Set<Integer> group : byPolygon.values()) {
                if (group.size() < 2) continue;
                int node = next++;
                for (int ring : group) {
                    int a = find(parent, node), b = find(parent, ring);
                    if (a == b) return at(Problem.DISCONNECTED_INTERIOR, site.p);
                    parent[a] = b;
                }
            }
        }
        return VALID;
    }

    private static int find(int[] parent, int i) {
        while (parent[i] != i) {
            parent[i] = parent[parent[i]];
            i = parent[i];
        }
        return i;
    }
}
