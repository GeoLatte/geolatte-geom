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
import org.geolatte.geom.cga.geographic.exact.EllipsoidPredicates;

import java.util.ArrayList;
import java.util.List;

/**
 * A geographic geometry flattened into its elements, as n-vectors: points, lines and the rings of polygons. The
 * geometry is the union of its elements (see {@link GeographicRelate}).
 *
 * <ul>
 *     <li>Consecutive positions that are the same position (see {@link EllipsoidPredicates#samePosition}) are merged;
 *     the first is kept.</li>
 *     <li>A line with fewer than 2 distinct positions is a point.</li>
 *     <li>A ring is closed by its first position. A ring with fewer than 3 distinct positions does not bound an area:
 *     it is a closed line, or a point. If the exterior ring of a polygon does not bound an area, the polygon has no
 *     area: all its rings are lines or points.</li>
 *     <li>The interior of a polygon lies to the left of each of its rings (the orientation rule of
 *     {@code GeographicGeometryOperations}).</li>
 * </ul>
 */
final class GeographicElements {

    static final int LINE = 1, RING = 2;

    /**
     * A line or a ring: its positions, without repeated consecutive positions. A ring is closed:
     * {@code vs[n] == vs[0]}.
     */
    static final class Chain {
        final int kind;
        final NVector[] vs;
        final int polygon;   // the polygon of a ring; -1 for a line

        Chain(int kind, NVector[] vs, int polygon) {
            this.kind = kind;
            this.vs = vs;
            this.polygon = polygon;
        }

        int segments() {
            return vs.length - 1;
        }
    }

    final List<NVector> points = new ArrayList<>();
    final List<Chain> chains = new ArrayList<>();
    final List<Integer> ringsPerPolygon = new ArrayList<>();
    int ringCount = 0;
    int dimension = -1;   // the highest dimension of an element; -1 if there are none

    /**
     * @throws IllegalArgumentException if the CRS is not geographic or not in degrees, a coordinate is invalid (a
     *                                  latitude outside [-90, 90], or NaN or infinite), or two consecutive
     *                                  positions are antipodal
     */
    static GeographicElements of(Geometry<?> geometry) {
        Frame frame = Frame.forTopology(geometry);
        GeographicElements elements = new GeographicElements();
        elements.collect(geometry, frame, new double[Math.max(2, geometry.getCoordinateDimension())]);
        return elements;
    }

    boolean isEmpty() {
        return dimension < 0;
    }

    int polygonCount() {
        return ringsPerPolygon.size();
    }

    private void collect(Geometry<?> geometry, Frame frame, double[] c) {
        if (geometry.isEmpty()) return;
        if (geometry instanceof Point) {
            addPoint(vectors(geometry.getPositions(), frame, c)[0]);
        } else if (geometry instanceof LineString) {
            addLine(distinct(vectors(geometry.getPositions(), frame, c), false));
        } else if (geometry instanceof Polygon) {
            addPolygon((Polygon<?>) geometry, frame, c);
        } else if (geometry instanceof AbstractGeometryCollection) {
            AbstractGeometryCollection<?, ?> collection = (AbstractGeometryCollection<?, ?>) geometry;
            for (int i = 0; i < collection.getNumGeometries(); i++) {
                collect(collection.getGeometryN(i), frame, c);
            }
        } else {
            throw new IllegalArgumentException("Unsupported geometry type: " + geometry.getGeometryType());
        }
    }

    private void addPoint(NVector p) {
        points.add(p);
        dimension = Math.max(dimension, 0);
    }

    private void addLine(NVector[] vs) {
        if (vs.length == 1) {
            addPoint(vs[0]);
            return;
        }
        chains.add(new Chain(LINE, vs, -1));
        dimension = Math.max(dimension, 1);
    }

    private void addPolygon(Polygon<?> polygon, Frame frame, double[] c) {
        List<NVector[]> rings = new ArrayList<>();
        for (int r = 0; r <= polygon.getNumInteriorRing(); r++) {
            LinearRing<?> ring = r == 0 ? polygon.getExteriorRing() : polygon.getInteriorRingN(r - 1);
            if (ring.isEmpty()) continue;
            rings.add(distinct(vectors(ring.getPositions(), frame, c), true));
        }
        if (rings.isEmpty()) return;
        boolean area = rings.get(0).length >= 4;
        int id = ringsPerPolygon.size();
        int count = 0;
        for (NVector[] vs : rings) {
            if (area && vs.length >= 4) {
                chains.add(new Chain(RING, vs, id));
                count++;
                ringCount++;
            } else {
                addLine(vs);
            }
        }
        if (area) {
            ringsPerPolygon.add(count);
            dimension = 2;
        }
    }

    static NVector[] vectors(PositionSequence<?> positions, Frame frame, double[] c) {
        int n = positions.size();
        NVector[] vs = new NVector[n];
        for (int i = 0; i < n; i++) {
            positions.getCoordinates(i, c);
            vs[i] = NVector.of(frame.longitude(c[0]), frame.latitude(c[1]));
        }
        return vs;
    }

    /**
     * The positions without repeated consecutive positions. For a ring, the result is closed with the first position
     * (the last position is dropped if it is the same as the first), so it has 1 position or at least 3.
     *
     * @throws IllegalArgumentException if two consecutive positions are antipodal
     */
    static NVector[] distinct(NVector[] vs, boolean ring) {
        List<NVector> result = new ArrayList<>(vs.length + 1);
        for (NVector v : vs) {
            if (!result.isEmpty()) {
                NVector last = result.get(result.size() - 1);
                if (EllipsoidPredicates.samePosition(last, v)) continue;
                checkNotAntipodal(last, v);
            }
            result.add(v);
        }
        if (ring) {
            int n = result.size();
            if (n > 1 && EllipsoidPredicates.samePosition(result.get(0), result.get(n - 1))) result.remove(n - 1);
            if (result.size() > 1) {
                checkNotAntipodal(result.get(result.size() - 1), result.get(0));
                result.add(result.get(0));
            }
        }
        return result.toArray(new NVector[0]);
    }

    private static void checkNotAntipodal(NVector a, NVector b) {
        if (EllipsoidPredicates.antipodal(a, b)) {
            throw new IllegalArgumentException("Consecutive positions are antipodal, the edge between them is not "
                    + "defined: (" + a.getLon() + ", " + a.getLat() + "), (" + b.getLon() + ", " + b.getLat() + ")");
        }
    }
}
