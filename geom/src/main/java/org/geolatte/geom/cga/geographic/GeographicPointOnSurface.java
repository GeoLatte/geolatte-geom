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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.geolatte.geom.cga.geographic.exact.EllipsoidPredicates.onEdge;
import static org.geolatte.geom.cga.geographic.exact.EllipsoidPredicates.samePosition;

/**
 * A point that is guaranteed to lie on a geographic geometry ({@code ST_PointOnSurface}), as the planar
 * {@link org.geolatte.geom.cga.PointOnSurface}:
 * <ul>
 *     <li>for a geometry with polygons: a point in the <b>interior</b> of one of its polygons, near its middle;</li>
 *     <li>otherwise, for a geometry with lines: the vertex nearest to the mean direction of the vertices that is not
 *     an endpoint of a line, or, if there is none, the nearest endpoint;</li>
 *     <li>otherwise: the point nearest to the mean direction of the points.</li>
 * </ul>
 *
 * <p>The point in a polygon is found on a great ellipse, the scan ellipse, through the polygon
 * ({@code docs/geographic-point-on-surface.md}). The crossings of the scan ellipse with the rings are computed in
 * floating point, on the sphere of normals, and the candidate is the middle of the widest interval between
 * crossings that lies inside the polygon. Whether the candidate, rounded to a longitude and latitude, lies in the
 * interior is then <b>decided exactly</b>: it lies on no edge, and exact walks from the vertices of the rings
 * count it inside. So the result is in the interior of a valid polygon, whatever the rounding errors of
 * the candidate. Scan ellipses through the middle of the polygon's vertices are tried first, at four azimuths, and
 * then those through the middle of the longest edges, perpendicular to them. The latter always cross the boundary,
 * also for a polygon whose vertices have no meaningful middle, such as a hemisphere. For a multipolygon or a
 * collection, the polygon with the widest interval is chosen; the point is then in the interior of their union too.</p>
 *
 * <p>A polygon for which no interior point is found counts as its rings: one with zero area, or an extremely thin
 * one. A vertex is a point of the geometry, so the result always lies on it, at worst on its boundary.</p>
 *
 * <p>The result of an empty geometry is an empty point. The result has the coordinate reference system of the
 * geometry, which must be in degrees; coordinates other than the longitude and latitude (Z, M) are NaN.</p>
 */
public final class GeographicPointOnSurface {

    /** The azimuths of the scan ellipses through the middle of the vertices. */
    private static final int AZIMUTHS = 4;
    /** The number of longest edges with a perpendicular scan ellipse. */
    private static final int EDGES = 12;
    /** The number of intervals on a scan ellipse that are tested, widest first. */
    private static final int MAX_INTERVALS = 8;

    private GeographicPointOnSurface() {
    }

    /**
     * @return a point on the geometry, in its interior if it has polygons; an empty point if it is empty
     * @throws IllegalArgumentException if the CRS is not geographic or not in degrees, a coordinate is invalid, or two
     *                                  consecutive positions are antipodal
     */
    public static <P extends Position> Point<P> of(Geometry<P> geometry) {
        CoordinateReferenceSystem<P> crs = geometry.getCoordinateReferenceSystem();
        double[] lonLat = lonLat(GeographicElements.of(geometry));
        if (lonLat == null) return new Point<>(crs);
        double[] coordinates = new double[crs.getCoordinateDimension()];
        Arrays.fill(coordinates, Double.NaN);
        coordinates[0] = lonLat[0] == -180 ? 180 : lonLat[0] + 0.0;
        coordinates[1] = lonLat[1] + 0.0;
        return new Point<>(Positions.mkPosition(crs, coordinates), crs);
    }

    // the longitude and latitude of a point on the elements, or null if there are none
    private static double[] lonLat(GeographicElements elements) {
        Map<Integer, List<NVector[]>> polygons = new LinkedHashMap<>();
        List<NVector[]> lines = new ArrayList<>();
        for (GeographicElements.Chain c : elements.chains) {
            if (c.kind == GeographicElements.RING) {
                polygons.computeIfAbsent(c.polygon, k -> new ArrayList<>()).add(c.vs);
            } else {
                lines.add(c.vs);
            }
        }
        double[] best = null;
        List<NVector[]> rings = new ArrayList<>();
        for (List<NVector[]> polygon : polygons.values()) {
            double[] candidate = inPolygon(polygon);
            if (candidate == null) {
                rings.addAll(polygon);   // no interior: the rings count as lines
            } else if (best == null || candidate[2] > best[2]) {
                best = candidate;
            }
        }
        if (best != null) return new double[]{best[0], best[1]};
        lines.addAll(rings);
        if (!lines.isEmpty()) return onLines(lines);
        if (!elements.points.isEmpty()) return nearest(elements.points, mean(elements.points));
        return null;
    }

    // ---------------------------------------------------------------------------------------------------------
    // a point in the interior of a polygon
    // ---------------------------------------------------------------------------------------------------------

    /**
     * @return {lon, lat, angular width of the interval} of an interior point of the polygon with the given rings
     * (closed, exterior first), or null if none is found
     */
    static double[] inPolygon(List<NVector[]> rings) {
        double[][][] units = new double[rings.size()][][];
        for (int r = 0; r < rings.size(); r++) {
            NVector[] vs = rings.get(r);
            units[r] = new double[vs.length][];
            for (int i = 0; i < vs.length; i++) units[r][i] = BoxTree.unit(vs[i]);
        }
        // through the middle of the vertices of the exterior ring, at several azimuths
        double[] sum = new double[3];
        for (int i = 0; i + 1 < units[0].length; i++) add(sum, units[0][i]);
        double[] c = normalized(sum);
        if (c != null) {
            double[] east = normalized(new double[]{-c[1], c[0], 0});
            if (east == null) east = new double[]{0, 1, 0};
            double[] north = cross(c, east);
            for (int k = 0; k < AZIMUTHS; k++) {
                double azimuth = Math.PI * k / AZIMUTHS;
                double[] v = new double[3];
                for (int d = 0; d < 3; d++) v[d] = Math.cos(azimuth) * north[d] + Math.sin(azimuth) * east[d];
                double[] result = onScanEllipse(rings, units, c, v);
                if (result != null) return result;
            }
        }
        // through the middle of the longest edges, perpendicular to them
        for (double[] edge : longestEdges(units)) {
            double[] a = units[(int) edge[1]][(int) edge[2]], b = units[(int) edge[1]][(int) edge[2] + 1];
            double[] m = normalized(new double[]{a[0] + b[0], a[1] + b[1], a[2] + b[2]});
            double[] v = normalized(cross(a, b));
            if (m == null || v == null) continue;
            double[] result = onScanEllipse(rings, units, m, v);
            if (result != null) return result;
        }
        return null;
    }

    // {chord length, ring, index} of the longest edges, longest first
    private static List<double[]> longestEdges(double[][][] units) {
        List<double[]> edges = new ArrayList<>();
        for (int r = 0; r < units.length; r++) {
            for (int i = 0; i + 1 < units[r].length; i++) {
                double[] a = units[r][i], b = units[r][i + 1];
                double dx = a[0] - b[0], dy = a[1] - b[1], dz = a[2] - b[2];
                edges.add(new double[]{dx * dx + dy * dy + dz * dz, r, i});
            }
        }
        edges.sort((p, q) -> Double.compare(q[0], p[0]));
        return edges.subList(0, Math.min(EDGES, edges.size()));
    }

    /**
     * A point in the interior on the scan ellipse whose normals are cos &theta; u + sin &theta; v, or null. The
     * crossings with the rings are approximate. Crossing an edge a-b in the direction of increasing &theta; enters
     * the region to its left if (a &times; b) &middot; (g &times; X) &gt; 0, with g = u &times; v and X the
     * crossing. The depth is 0 or 1 along the ellipse, for a valid polygon, which fixes its constant.
     */
    private static double[] onScanEllipse(List<NVector[]> rings, double[][][] units, double[] u, double[] v) {
        double[] g = cross(u, v);
        double[] thetas = new double[16];
        int[] signs = new int[16];
        int count = 0;
        for (double[][] ring : units) {
            for (int i = 0; i + 1 < ring.length; i++) {
                double[] a = ring[i], b = ring[i + 1];
                double sa = dot(g, a), sb = dot(g, b);
                if ((sa < 0) == (sb < 0)) continue;
                double[] x = new double[3];
                for (int d = 0; d < 3; d++) x[d] = Math.abs(sb) * a[d] + Math.abs(sa) * b[d];
                if (count == thetas.length) {
                    thetas = Arrays.copyOf(thetas, 2 * count);
                    signs = Arrays.copyOf(signs, 2 * count);
                }
                thetas[count] = Math.atan2(dot(v, x), dot(u, x));
                signs[count] = dot(cross(a, b), cross(g, x)) > 0 ? 1 : -1;
                count++;
            }
        }
        if (count == 0) {
            // the scan ellipse lies inside or outside: try two of its points
            for (double[] p : new double[][]{u, {-u[0], -u[1], -u[2]}}) {
                double[] lonLat = lonLat(p);
                if (isInterior(rings, lonLat)) return new double[]{lonLat[0], lonLat[1], 2 * Math.PI};
            }
            return null;
        }
        Integer[] order = new Integer[count];
        for (int k = 0; k < count; k++) order[k] = k;
        final double[] t = thetas;
        Arrays.sort(order, (p, q) -> Double.compare(t[p], t[q]));
        // the depth after each crossing, up to a constant: 0 or 1 for a valid polygon
        int[] depth = new int[count];
        int running = 0, min = 0;
        for (int k = 0; k < count; k++) {
            running += signs[order[k]];
            depth[k] = running;
            min = Math.min(min, running);
        }
        // the intervals inside, from crossing k to crossing k + 1 (the last one wraps around), widest first
        List<double[]> intervals = new ArrayList<>();
        for (int k = 0; k < count; k++) {
            if (depth[k] - min != 1) continue;
            double from = thetas[order[k]];
            double to = k + 1 < count ? thetas[order[k + 1]] : thetas[order[0]] + 2 * Math.PI;
            intervals.add(new double[]{from, to - from});
        }
        intervals.sort((p, q) -> Double.compare(q[1], p[1]));
        for (int k = 0; k < Math.min(intervals.size(), MAX_INTERVALS); k++) {
            double mid = intervals.get(k)[0] + intervals.get(k)[1] / 2;
            double[] p = new double[3];
            for (int d = 0; d < 3; d++) p[d] = Math.cos(mid) * u[d] + Math.sin(mid) * v[d];
            double[] lonLat = lonLat(p);
            if (isInterior(rings, lonLat)) return new double[]{lonLat[0], lonLat[1], intervals.get(k)[1]};
        }
        return null;
    }

    /**
     * Whether the position lies in the interior of the polygon, exactly: on no edge, and inside by the walks of
     * {@code GeographicRelateComputer.leftOf}, with 1<sub>P</sub> = &Sigma; 1<sub>L(ring)</sub> &minus; (k &minus; 1)
     * for a valid polygon of k rings.
     */
    private static boolean isInterior(List<NVector[]> rings, double[] lonLat) {
        if (!(Math.abs(lonLat[1]) <= 90) || !Double.isFinite(lonLat[0])) return false;
        NVector x = NVector.of(lonLat[0], lonLat[1]);
        for (NVector[] vs : rings) {
            for (int i = 0; i + 1 < vs.length; i++) {
                if (onEdge(vs[i], vs[i + 1], x)) return false;
            }
        }
        int depth = 1 - rings.size();
        for (NVector[] vs : rings) depth += GeographicRelateComputer.leftOf(vs, x);
        return depth == 1;
    }

    // ---------------------------------------------------------------------------------------------------------
    // lines and points
    // ---------------------------------------------------------------------------------------------------------

    // the vertex nearest to the mean direction that is not an endpoint of an open line; else the nearest endpoint
    private static double[] onLines(List<NVector[]> lines) {
        List<NVector> all = new ArrayList<>();
        for (NVector[] line : lines) all.addAll(Arrays.asList(line));
        double[] mean = mean(all);
        List<NVector> interior = new ArrayList<>(), ends = new ArrayList<>();
        for (NVector[] line : lines) {
            int n = line.length;
            boolean closed = n > 1 && samePosition(line[0], line[n - 1]);
            for (int i = 0; i < n; i++) {
                (closed || (i > 0 && i < n - 1) ? interior : ends).add(line[i]);
            }
        }
        return nearest(interior.isEmpty() ? ends : interior, mean);
    }

    // the position whose direction is nearest to the mean (the first, if the mean is not defined)
    private static double[] nearest(List<NVector> positions, double[] mean) {
        NVector best = positions.get(0);
        if (mean != null) {
            double closest = Double.NEGATIVE_INFINITY;
            for (NVector p : positions) {
                double d = dot(BoxTree.unit(p), mean);
                if (d > closest) {
                    closest = d;
                    best = p;
                }
            }
        }
        return new double[]{best.getLon(), best.getLat()};
    }

    private static double[] mean(List<NVector> positions) {
        double[] sum = new double[3];
        for (NVector p : positions) add(sum, BoxTree.unit(p));
        return normalized(sum);
    }

    // ---------------------------------------------------------------------------------------------------------
    // vectors
    // ---------------------------------------------------------------------------------------------------------

    // the longitude and latitude of the direction of a normal
    private static double[] lonLat(double[] p) {
        return new double[]{NVector.toLongitude(p[0], p[1]), NVector.toLatitude(p[0], p[1], p[2])};
    }

    private static void add(double[] sum, double[] v) {
        for (int d = 0; d < 3; d++) sum[d] += v[d];
    }

    private static double dot(double[] a, double[] b) {
        return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
    }

    private static double[] cross(double[] a, double[] b) {
        return new double[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    private static double[] normalized(double[] v) {
        double r = Math.sqrt(dot(v, v));
        if (!(r > 1e-12) || !Double.isFinite(r)) return null;
        return new double[]{v[0] / r, v[1] / r, v[2] / r};
    }
}
