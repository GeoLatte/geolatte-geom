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

import java.util.ArrayList;
import java.util.List;

import static org.geolatte.geom.cga.geographic.exact.EllipsoidPredicates.samePosition;

/**
 * Exact test of the simplicity of a geographic geometry, on the ellipsoid of its CRS with great elliptic edges (as
 * the planar {@code Simplicity}):
 *
 * <ul>
 *     <li>A point is simple. A multipoint is simple if no two of its points are the same position.</li>
 *     <li>A line string is simple if it does not pass through the same position twice, except that its first and last
 *     positions may be the same (a closed line string).</li>
 *     <li>A multi line string is simple if its line strings are simple, and they only meet in endpoints of both that
 *     are not closed.</li>
 *     <li>A polygon or multipolygon is simple if each of its rings is simple.</li>
 *     <li>A geometry collection is simple if each of its elements is simple. An empty geometry is simple.</li>
 * </ul>
 *
 * <p>Positions are the same if their surface normals have the same direction (the poles at any longitude, the
 * longitudes &minus;180 and 180). Repeated consecutive positions are ignored.</p>
 */
public final class GeographicSimplicity {

    private GeographicSimplicity() {
    }

    /**
     * @return true if the geometry is simple
     * @throws IllegalArgumentException if the CRS is not geographic or not in degrees, a coordinate is invalid, or
     *                                  two consecutive positions are antipodal
     */
    public static boolean isSimple(Geometry<?> geometry) {
        Frame frame = Frame.forTopology(geometry);
        return isSimple(geometry, frame, new double[Math.max(2, geometry.getCoordinateDimension())]);
    }

    private static boolean isSimple(Geometry<?> geometry, Frame frame, double[] c) {
        if (geometry.isEmpty() || geometry instanceof Point) return true;
        if (geometry instanceof MultiPoint) {
            MultiPoint<?> points = (MultiPoint<?>) geometry;
            List<NVector> vs = new ArrayList<>();
            for (int i = 0; i < points.getNumGeometries(); i++) {
                Point<?> p = points.getGeometryN(i);
                if (!p.isEmpty()) vs.add(GeographicElements.vectors(p.getPositions(), frame, c)[0]);
            }
            return distinctPositions(vs);
        }
        if (geometry instanceof LineString) {
            return linesSimple(chains(geometry, frame, c, new ArrayList<>()));
        }
        if (geometry instanceof MultiLineString) {
            List<NVector[]> lines = new ArrayList<>();
            MultiLineString<?> multi = (MultiLineString<?>) geometry;
            for (int i = 0; i < multi.getNumGeometries(); i++) chains(multi.getGeometryN(i), frame, c, lines);
            return linesSimple(lines);
        }
        if (geometry instanceof Polygon) {
            return ringsSimple(rings((Polygon<?>) geometry, frame, c, new ArrayList<>()));
        }
        if (geometry instanceof MultiPolygon) {
            List<NVector[]> rings = new ArrayList<>();
            MultiPolygon<?> multi = (MultiPolygon<?>) geometry;
            for (int i = 0; i < multi.getNumGeometries(); i++) rings(multi.getGeometryN(i), frame, c, rings);
            return ringsSimple(rings);
        }
        if (geometry instanceof AbstractGeometryCollection) {
            AbstractGeometryCollection<?, ?> collection = (AbstractGeometryCollection<?, ?>) geometry;
            for (int i = 0; i < collection.getNumGeometries(); i++) {
                if (!isSimple(collection.getGeometryN(i), frame, c)) return false;
            }
            return true;
        }
        throw new IllegalArgumentException("Unsupported geometry type: " + geometry.getGeometryType());
    }

    // are all positions different?
    static boolean distinctPositions(List<NVector> vs) {
        double[] boxes = new double[6 * vs.size()];
        for (int i = 0; i < vs.size(); i++) BoxTree.pointBox(vs.get(i), boxes, 6 * i);
        boolean[] same = {false};
        new BoxTree(boxes).selfJoin((i, j) -> same[0] = samePosition(vs.get(i), vs.get(j)));
        return !same[0];
    }

    // adds the positions of a line, if it has at least two distinct positions
    private static List<NVector[]> chains(Geometry<?> line, Frame frame, double[] c, List<NVector[]> out) {
        if (line.isEmpty()) return out;
        NVector[] vs = GeographicElements.distinct(GeographicElements.vectors(line.getPositions(), frame, c), false);
        if (vs.length >= 2) out.add(vs);
        return out;
    }

    private static List<NVector[]> rings(Polygon<?> polygon, Frame frame, double[] c, List<NVector[]> out) {
        if (polygon.isEmpty()) return out;
        chains(polygon.getExteriorRing(), frame, c, out);
        for (int i = 0; i < polygon.getNumInteriorRing(); i++) chains(polygon.getInteriorRingN(i), frame, c, out);
        return out;
    }

    private static boolean isClosed(NVector[] vs) {
        return samePosition(vs[0], vs[vs.length - 1]);
    }

    // are the lines simple, and do they only meet in endpoints of both that are not closed?
    static boolean linesSimple(List<NVector[]> lines) {
        int count = lines.size();
        boolean[] closed = new boolean[count];
        for (int k = 0; k < count; k++) closed[k] = isClosed(lines.get(k));
        boolean violated = new EdgeContacts(lines).find((a, i, b, j, kind) -> {
            if (a == b) return selfContact(lines.get(a), closed[a], i, j, kind);
            if (kind != SegmentIntersection.TOUCHING || closed[a] || closed[b]) return true;
            return !touchAtEndpoints(lines.get(a), i, lines.get(b), j);
        });
        return !violated;
    }

    // are the rings simple? Contacts between different rings are not considered
    private static boolean ringsSimple(List<NVector[]> rings) {
        boolean violated = new EdgeContacts(rings).find((a, i, b, j, kind) ->
                a == b && selfContact(rings.get(a), isClosed(rings.get(a)), i, j, kind));
        return !violated;
    }

    // is the contact of edges i and j of the same line or ring a violation of its simplicity?
    static boolean selfContact(NVector[] vs, boolean closed, int i, int j, SegmentIntersection kind) {
        if (EdgeContacts.consecutive(i, j, vs.length - 1, closed)) return kind == SegmentIntersection.OVERLAPPING;
        return true;
    }

    // for touching edges i of line a and j of line b: is the common position an endpoint of both lines?
    private static boolean touchAtEndpoints(NVector[] a, int i, NVector[] b, int j) {
        for (int ea : endpointsAt(i, a.length - 1)) {
            for (int eb : endpointsAt(j, b.length - 1)) {
                if (samePosition(a[ea], b[eb])) return true;
            }
        }
        return false;
    }

    // the endpoints of a line (vertex 0 or n) that are vertices of edge i
    private static int[] endpointsAt(int i, int n) {
        if (n == 1) return new int[]{0, 1};
        if (i == 0) return new int[]{0};
        if (i == n - 1) return new int[]{n};
        return new int[0];
    }
}
