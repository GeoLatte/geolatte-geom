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
import org.geolatte.geom.crs.CoordinateReferenceSystem;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.geolatte.geom.cga.geographic.exact.EllipsoidPredicates.*;

/**
 * The exact convex hull of a geographic geometry, in the edge model of great elliptic arcs
 * ({@code docs/geographic-convex-hull.md}).
 *
 * <p>A region is convex if it contains, with any two of its points, the shorter great elliptic arc between them. A
 * great elliptic arc lies in a plane through the centre of the ellipsoid, and so do the normals along it: on the
 * sphere of normals it is a great circle arc. The convex hull of a geometry is therefore that of the normals of its
 * positions, which is only a proper region if they lie in an open hemisphere: otherwise the smallest convex set that
 * contains them is the whole ellipsoid, and an {@code IllegalArgumentException} is thrown. Polygons count with
 * their region: a polygon larger than a hemisphere has the whole ellipsoid as its hull, even if its vertices lie in
 * a hemisphere.</p>
 *
 * <p>The only geometric test is the exact orientation of three positions
 * ({@link org.geolatte.geom.cga.geographic.exact.EllipsoidPredicates#orientation}). The vertices of the hull are
 * input positions, so no coordinates are computed, and the result is the exact convex hull of the positions as
 * given:</p>
 * <ul>
 *     <li>every position lies inside or on the boundary of the hull;</li>
 *     <li>the hull is strictly convex: positions on a hull edge, but not at a corner, are not vertices;</li>
 *     <li>the vertices are input positions, the same instances, so Z and M are preserved. Of positions that are the
 *     same position, the first one encountered is used;</li>
 *     <li>the result does not depend on the order of the positions, apart from that choice.</li>
 * </ul>
 *
 * <p>Large inputs are sorted in the gnomonic projection around a pole that is certified, with exact orientations,
 * to lie within 90&deg; of every position, and their hull is computed with Andrew's monotone chain, as in the plane.
 * Smaller inputs, and inputs for which no pole is certified, use an exact incremental algorithm.</p>
 */
public final class GeographicConvexHull {

    /** Inputs up to this size use the incremental algorithm; larger ones start from a sample of this size. */
    static final int SAMPLE = 64;
    /** The rounds that add positions to the sample, before the incremental algorithm is used on all positions. */
    private static final int ROUNDS = 8;
    /** The positions added to the sample per round, at most. */
    private static final int ADDED = 64;
    /** Three positions that do not lie on one great ellipse. */
    private static final NVector[] AXES = {NVector.of(0, 90), NVector.of(0, 0), NVector.of(90, 0)};

    private GeographicConvexHull() {
    }

    /**
     * Returns the convex hull of a geometry, with the conventions of the planar
     * {@link org.geolatte.geom.cga.ConvexHull}:
     * <ul>
     *     <li>an empty {@code GeometryCollection} for an empty geometry;</li>
     *     <li>a {@code Point} if all positions are the same position;</li>
     *     <li>a {@code LineString} between the two extreme positions, if all positions lie on one great ellipse;</li>
     *     <li>a {@code Polygon} otherwise, counterclockwise, so that the hull lies to its left.</li>
     * </ul>
     * <p>The vertices start at the one with the smallest longitude, and of those the smallest latitude.</p>
     *
     * @param geometry the geometry
     * @param <P>      the type of the positions
     * @return the convex hull, in the coordinate reference system of the geometry
     * @throws IllegalArgumentException if the CRS is not geographic or not in degrees, a coordinate is invalid, or the
     *                                  hull is the whole ellipsoid: the positions do not lie within an open
     *                                  hemisphere, or a polygon covers more than one
     */
    public static <P extends Position> Geometry<P> of(Geometry<P> geometry) {
        CoordinateReferenceSystem<P> crs = geometry.getCoordinateReferenceSystem();
        Frame frame = Frame.forTopology(geometry);
        // iterated: random access into the sequence of a collection is not constant time
        List<P> positions = new ArrayList<>();
        for (P p : geometry.getPositions()) positions.add(p);
        int n = positions.size();
        if (n == 0) return Geometries.mkEmptyGeometryCollection(crs);
        NVector[] vs = new NVector[n];
        for (int i = 0; i < n; i++) {
            P p = positions.get(i);
            vs[i] = NVector.of(frame.longitude(p.getCoordinate(0)), frame.latitude(p.getCoordinate(1)));
        }
        int[] hull = vertices(vs);
        if (hull.length >= 3 && geometry.getDimension() == 2) checkPolygons(geometry, vs, hull);
        switch (hull.length) {
            case 1:
                return Geometries.mkPoint(positions.get(hull[0]), crs);
            case 2:
                return Geometries.mkLineString(sequence(positions, hull, false, crs), crs);
            default:
                return new Polygon<>(Geometries.mkLinearRing(sequence(positions, hull, true, crs), crs));
        }
    }

    /**
     * Returns the indices of the vertices of the convex hull of the positions: counterclockwise, starting at the
     * smallest longitude and latitude; one index if all are the same position, and the two extreme positions if all
     * lie on one great ellipse.
     *
     * @throws IllegalArgumentException if the positions do not lie within an open hemisphere
     */
    static int[] vertices(NVector[] vs) {
        return canonical(vs, vs.length <= SAMPLE ? incremental(vs) : sampled(vs));
    }

    /**
     * As {@link #vertices}, always with the incremental algorithm.
     */
    static int[] incrementalVertices(NVector[] vs) {
        return canonical(vs, incremental(vs));
    }

    // the incremental algorithm on all positions, in their order, so that the first of equal positions is kept
    private static int[] incremental(NVector[] vs) {
        Hull hull = new Hull(vs);
        for (int i = 0; i < vs.length; i++) hull.insert(i);
        return hull.vertices();
    }

    /**
     * The hull of a large input: the exact hull of a sample gives a pole. If every position lies strictly within
     * 90&deg; of it, as decided exactly, the monotone chain in the gnomonic projection around it gives the hull.
     * Otherwise the positions that do not are added to the sample, and the pole is computed again.
     */
    private static int[] sampled(NVector[] vs) {
        int n = vs.length;
        Hull sample = new Hull(vs);
        for (int k = 0; k < SAMPLE; k++) sample.insert((int) ((long) k * n / SAMPLE));
        for (int round = 0; round < ROUNDS; round++) {
            NVector[] frame = frame(sample.pole());
            if (frame == null) break;
            int[] outside = outside(vs, frame);
            if (outside.length == 0) return monotone(vs, candidates(vs, frame), frame);
            for (int i : outside) sample.insert(i);
        }
        return incremental(vs);
    }

    // the positions that do not lie strictly to the left of the great ellipse through m and m2, at most ADDED
    private static int[] outside(NVector[] vs, NVector[] frame) {
        int[] result = new int[ADDED];
        int count = 0;
        for (int i = 0; i < vs.length && count < ADDED; i++) {
            if (orientation(frame[0], frame[1], vs[i]) <= 0) result[count++] = i;
        }
        return Arrays.copyOf(result, count);
    }

    /**
     * Two positions m and m<sub>2</sub> with m &times; m<sub>2</sub> close to the direction of the pole; null if the
     * pole is 0. Whether a position lies within 90&deg; of the exact pole m &times; m<sub>2</sub> is the exact
     * orientation of (m, m<sub>2</sub>, position).
     */
    private static NVector[] frame(double[] pole) {
        double[] n = normalized(pole);
        if (n == null) return null;
        int k = 0;
        for (int j = 1; j < 3; j++) if (Math.abs(n[j]) < Math.abs(n[k])) k = j;
        double[] axis = new double[3];
        axis[k] = 1;
        double[] m = normalized(cross(n, axis));
        double[] m2 = m == null ? null : normalized(cross(n, m));
        if (m2 == null) return null;
        return new NVector[]{new NVector(m[0], m[1], m[2]), new NVector(m2[0], m2[1], m2[2])};
    }

    /**
     * Andrew's monotone chain in the gnomonic projection around the pole C = m &times; m<sub>2</sub>, for positions that
     * all lie strictly to the left of the great ellipse through m and m<sub>2</sub>. With E = C &times; m, the
     * projection has the coordinates x = E&middot;p / C&middot;p and y = &minus;m&middot;p / C&middot;p (up to
     * positive factors), and:
     * <ul>
     *     <li>x(p) &gt; x(q) if and only if det(m, p, q) &gt; 0;</li>
     *     <li>where x(p) = x(q), y(p) &gt; y(q) if and only if det(m<sub>2</sub>, p, q) &gt; 0, since
     *     m<sub>2</sub> has a positive component along E;</li>
     *     <li>a left turn in the projection is a positive orientation, since the frame is right-handed.</li>
     * </ul>
     * Both comparisons are 0 only for the same position. The sort is stable, so the first of equal positions is kept.
     */
    private static int[] monotone(NVector[] vs, int[] candidates, NVector[] frame) {
        NVector m = frame[0], m2 = frame[1];
        Integer[] order = new Integer[candidates.length];
        for (int i = 0; i < order.length; i++) order[i] = candidates[i];
        Arrays.sort(order, (i, j) -> {
            int c = orientation(m, vs[i], vs[j]);
            return c != 0 ? c : orientation(m2, vs[i], vs[j]);
        });
        int n = 0;
        for (Integer i : order) {
            if (n == 0 || orientation(m, vs[order[n - 1]], vs[i]) != 0
                    || orientation(m2, vs[order[n - 1]], vs[i]) != 0) {
                order[n++] = i;
            }
        }
        if (n <= 2) {
            int[] result = new int[n];
            for (int j = 0; j < n; j++) result[j] = order[j];
            return result;
        }
        int[] hull = new int[2 * n];
        int size = 0;
        for (int j = 0; j < n; j++) {
            while (size >= 2 && orientation(vs[hull[size - 2]], vs[hull[size - 1]], vs[order[j]]) <= 0) size--;
            hull[size++] = order[j];
        }
        int lower = size;
        for (int j = n - 2; j >= 0; j--) {
            while (size > lower && orientation(vs[hull[size - 2]], vs[hull[size - 1]], vs[order[j]]) <= 0) size--;
            hull[size++] = order[j];
        }
        return Arrays.copyOf(hull, size - 1);
    }

    /**
     * The Akl&ndash;Toussaint heuristic in the gnomonic projection, as in the planar
     * {@link org.geolatte.geom.cga.ConvexHull}: the positions, in order, without those that lie strictly inside the
     * octagon of the positions with extreme values of x, y, x + y and x &minus; y. The coordinates are computed in
     * floating point, which only affects the choice of the octagon's vertices, which are input positions. A position
     * is removed only if it lies strictly to the left of every edge of the octagon, by the exact orientation: then the
     * octagon winds around it in the projection, and it lies strictly inside the hull of the octagon's vertices.
     */
    private static int[] candidates(NVector[] vs, NVector[] frame) {
        int n = vs.length;
        double[] m = {frame[0].getX(), frame[0].getY(), frame[0].getZ()};
        double[] c = cross(m, new double[]{frame[1].getX(), frame[1].getY(), frame[1].getZ()});
        double[] e = cross(c, m);
        // indices of: min y, max x - y, max x, max x + y, max y, min x - y, min x, min x + y (counterclockwise)
        int[] extreme = new int[8];
        double[] best = new double[8];
        for (int i = 0; i < n; i++) {
            double px = vs[i].getX(), py = vs[i].getY(), pz = vs[i].getZ();
            double w = c[0] * px + c[1] * py + c[2] * pz;
            double x = (e[0] * px + e[1] * py + e[2] * pz) / w, y = -(m[0] * px + m[1] * py + m[2] * pz) / w;
            double[] keys = {-y, x - y, x, x + y, y, y - x, -x, -x - y};
            for (int k = 0; k < 8; k++) {
                if (i == 0 || keys[k] > best[k]) {
                    best[k] = keys[k];
                    extreme[k] = i;
                }
            }
        }
        int[] octagon = new int[8];
        int size = 0;
        for (int k = 0; k < 8; k++) {
            if (size == 0 || !samePosition(vs[octagon[size - 1]], vs[extreme[k]])) octagon[size++] = extreme[k];
        }
        while (size > 1 && samePosition(vs[octagon[0]], vs[octagon[size - 1]])) size--;
        int[] result = new int[n];
        int count = 0;
        for (int i = 0; i < n; i++) {
            if (size < 3 || !strictlyInside(vs, octagon, size, vs[i])) result[count++] = i;
        }
        return Arrays.copyOf(result, count);
    }

    private static boolean strictlyInside(NVector[] vs, int[] polygon, int size, NVector p) {
        for (int j = 0; j < size; j++) {
            if (orientation(vs[polygon[j]], vs[polygon[(j + 1) % size]], p) <= 0) return false;
        }
        return true;
    }

    /**
     * The exact incremental algorithm. The hull is a position, a great elliptic arc shorter than a half-turn, or a
     * strictly convex polygon, counterclockwise, in an open hemisphere. Adding a position p keeps the hull in an open
     * hemisphere unless the antipode of p lies in it; that is tested without constructing the antipode, since
     * det(a, b, &minus;p) = &minus;det(a, b, p).
     */
    private static final class Hull {
        private final NVector[] vs;
        private int[] h = new int[8];
        private int k = 0;

        Hull(NVector[] vs) {
            this.vs = vs;
        }

        int[] vertices() {
            return Arrays.copyOf(h, k);
        }

        void insert(int i) {
            NVector p = vs[i];
            if (k == 0) {
                h[k++] = i;
            } else if (k == 1) {
                NVector q = vs[h[0]];
                if (samePosition(p, q)) return;
                if (antipodal(p, q)) throw wholeEllipsoid();
                h[k++] = i;
            } else if (k == 2) {
                insertOnArc(i);
            } else {
                insertInPolygon(i);
            }
        }

        private void insertOnArc(int i) {
            NVector lo = vs[h[0]], hi = vs[h[1]], p = vs[i];
            int s = orientation(lo, hi, p);
            if (s != 0) {
                if (s < 0) {
                    int t = h[0];
                    h[0] = h[1];
                    h[1] = t;
                }
                h[k++] = i;
                return;
            }
            // p lies on the great ellipse: p = x lo + y hi, with the signs of x and y from Cramer's rule against an
            // axis w off the great ellipse
            NVector w = null;
            int sigma = 0;
            for (NVector axis : AXES) {
                sigma = orientation(lo, hi, axis);
                if (sigma != 0) {
                    w = axis;
                    break;
                }
            }
            if (w == null) throw new IllegalStateException("No axis off the great ellipse");
            int x = orientation(p, hi, w) * sigma, y = orientation(lo, p, w) * sigma;
            if (x >= 0 && y >= 0) return;                   // on the arc
            if (x <= 0 && y <= 0) throw wholeEllipsoid();   // its antipode lies on the arc
            if (x < 0) h[1] = i;                            // beyond hi
            else h[0] = i;                                  // beyond lo
        }

        private void insertInPolygon(int i) {
            NVector p = vs[i];
            int[] o = new int[k];
            boolean right = false, left = false;
            for (int j = 0; j < k; j++) {
                o[j] = orientation(vs[h[j]], vs[h[(j + 1) % k]], p);
                right |= o[j] < 0;
                left |= o[j] > 0;
            }
            if (!right) return;                   // inside or on the boundary
            if (!left) throw wholeEllipsoid();     // its antipode lies in the hull
            // the edges j (from vertex j to j + 1) that p lies to the right of are consecutive: start .. end
            int start = 0;
            while (!(o[start] < 0 && o[(start + k - 1) % k] >= 0)) start++;
            int end = start;
            while (o[(end + 1) % k] < 0) end = (end + 1) % k;
            // keep the vertices from end + 1 to start; drop an end vertex where p extends its other edge
            int first = (end + 1) % k, last = start;
            if (o[first] == 0) first = (first + 1) % k;
            if (o[(last + k - 1) % k] == 0) last = (last + k - 1) % k;
            int count = Math.floorMod(last - first, k) + 1;
            int[] next = new int[Math.max(8, count + 1 + (count + 1) / 2)];
            for (int j = 0; j < count; j++) next[j] = h[(first + j) % k];
            next[count] = i;
            h = next;
            k = count + 1;
        }

        /**
         * A pole of the hull: the position, the sum of the ends of the arc, or the sum of the unit normals of the
         * edges of the polygon, which lies within 90&deg; of every position of the hull.
         */
        double[] pole() {
            if (k == 1) return BoxTree.unit(vs[h[0]]);
            if (k == 2) {
                double[] a = BoxTree.unit(vs[h[0]]), b = BoxTree.unit(vs[h[1]]);
                return new double[]{a[0] + b[0], a[1] + b[1], a[2] + b[2]};
            }
            return edgePole(vs, vertices());
        }
    }

    // the sum of the unit normals of the edges of a convex polygon
    private static double[] edgePole(NVector[] vs, int[] hull) {
        double[] sum = new double[3];
        for (int j = 0; j < hull.length; j++) {
            double[] e = normalized(cross(BoxTree.unit(vs[hull[j]]), BoxTree.unit(vs[hull[(j + 1) % hull.length]])));
            if (e == null) continue;
            for (int d = 0; d < 3; d++) sum[d] += e[d];
        }
        return sum;
    }

    /**
     * Throws if a polygon of the geometry contains a position outside the hull of its vertices: then it covers more
     * than a hemisphere. The rings lie in the hull, so such a position lies on none of them, and the polygons
     * contain the whole outside of the hull or none of it.
     */
    private static void checkPolygons(Geometry<?> geometry, NVector[] vs, int[] hull) {
        GeographicElements elements = GeographicElements.of(geometry);
        if (elements.ringsPerPolygon.isEmpty()) return;
        if (GeographicOverlayGraph.depthAt(elements, outsideHull(vs, hull)) > 0) {
            throw new IllegalArgumentException("The convex hull is the whole ellipsoid: a polygon of the geometry "
                    + "covers more than a hemisphere");
        }
    }

    // a position strictly to the right of an edge of the hull: the antipode of its pole, or of one of its vertices
    private static NVector outsideHull(NVector[] vs, int[] hull) {
        double[] n = normalized(edgePole(vs, hull));
        if (n != null) {
            NVector y = new NVector(-n[0], -n[1], -n[2]);
            if (rightOfAnEdge(vs, hull, y)) return y;
        }
        for (int i : hull) {
            NVector y = new NVector(-vs[i].getX(), -vs[i].getY(), -vs[i].getZ());
            if (rightOfAnEdge(vs, hull, y)) return y;
        }
        throw new IllegalStateException("No position outside the convex hull found");
    }

    private static boolean rightOfAnEdge(NVector[] vs, int[] hull, NVector y) {
        for (int j = 0; j < hull.length; j++) {
            if (orientation(vs[hull[j]], vs[hull[(j + 1) % hull.length]], y) < 0) return true;
        }
        return false;
    }

    // the vertices starting at the smallest longitude and latitude; for two, in that order
    private static int[] canonical(NVector[] vs, int[] hull) {
        if (hull.length < 2) return hull;
        int s = 0;
        for (int j = 1; j < hull.length; j++) if (smaller(vs[hull[j]], vs[hull[s]])) s = j;
        if (hull.length == 2) return s == 0 ? hull : new int[]{hull[1], hull[0]};
        int[] result = new int[hull.length];
        for (int j = 0; j < hull.length; j++) result[j] = hull[(s + j) % hull.length];
        return result;
    }

    private static boolean smaller(NVector a, NVector b) {
        return a.getLon() < b.getLon() || (a.getLon() == b.getLon() && a.getLat() < b.getLat());
    }

    private static IllegalArgumentException wholeEllipsoid() {
        return new IllegalArgumentException("The convex hull is the whole ellipsoid: the positions of the geometry "
                + "do not lie within an open hemisphere");
    }

    private static <P extends Position> PositionSequence<P> sequence(List<P> positions, int[] hull, boolean close,
                                                                     CoordinateReferenceSystem<P> crs) {
        PositionSequenceBuilder<P> builder =
                PositionSequenceBuilders.fixedSized(hull.length + (close ? 1 : 0), crs.getPositionClass());
        for (int i : hull) builder.add(positions.get(i));
        if (close) builder.add(positions.get(hull[0]));
        return builder.toPositionSequence();
    }

    private static double[] cross(double[] a, double[] b) {
        return new double[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    private static double[] normalized(double[] v) {
        double r = Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
        if (!(r > 0) || !Double.isFinite(r)) return null;
        return new double[]{v[0] / r, v[1] / r, v[2] / r};
    }
}
