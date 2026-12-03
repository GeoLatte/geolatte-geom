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
import org.geolatte.geom.crs.CoordinateReferenceSystem;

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
     * {@code vs[n] == vs[0]}. With measures, the Z and M of each position (NaN where there are none); null without.
     */
    static final class Chain {
        final int kind;
        final NVector[] vs;
        final int polygon;   // the polygon of a ring; -1 for a line
        final double[] zs, ms;

        Chain(int kind, NVector[] vs, int polygon) {
            this(kind, vs, polygon, null, null);
        }

        Chain(int kind, NVector[] vs, int polygon, double[] zs, double[] ms) {
            this.kind = kind;
            this.vs = vs;
            this.polygon = polygon;
            this.zs = zs;
            this.ms = ms;
        }

        int segments() {
            return vs.length - 1;
        }
    }

    final List<NVector> points = new ArrayList<>();
    final List<double[]> pointMeasures = new ArrayList<>();   // {z, m} per point, with measures
    final List<Chain> chains = new ArrayList<>();
    final List<Integer> ringsPerPolygon = new ArrayList<>();
    int ringCount = 0;
    int dimension = -1;   // the highest dimension of an element; -1 if there are none
    /**
     * For closed curves with winding numbers (the buffer): the depth at a position that lies on none of the curves
     * nor near the {@link #avoid} chains, instead of the number of polygons that contain it; null otherwise.
     */
    java.util.function.ToIntFunction<NVector> depth;
    /** Further chains that a reference position must not lie near (see {@link #depth}); null if none. */
    List<NVector[]> avoid;
    private boolean measures;
    private int zIndex = -1, mIndex = -1;

    /**
     * @throws IllegalArgumentException if the CRS is not geographic or not in degrees, a coordinate is invalid (a
     *                                  latitude outside [-90, 90], or NaN or infinite), or two consecutive
     *                                  positions are antipodal
     */
    static GeographicElements of(Geometry<?> geometry) {
        return of(geometry, false);
    }

    /**
     * As {@link #of(Geometry)}, keeping the Z and M coordinates of the positions (NaN where the CRS has none)
     */
    static GeographicElements withMeasures(Geometry<?> geometry) {
        return of(geometry, true);
    }

    private static GeographicElements of(Geometry<?> geometry, boolean measures) {
        Frame frame = Frame.forTopology(geometry);
        GeographicElements elements = new GeographicElements();
        if (measures) {
            elements.measures = true;
            CoordinateReferenceSystem<?> crs = geometry.getCoordinateReferenceSystem();
            if (crs.hasZ()) elements.zIndex = 2;
            if (crs.hasM()) elements.mIndex = crs.getCoordinateDimension() - 1;
        }
        elements.collect(geometry, frame, new double[Math.max(2, geometry.getCoordinateDimension())]);
        return elements;
    }

    /**
     * Elements made of closed curves, as rings whose winding numbers add up, with the depth given by a function.
     *
     * @param curves the closed curves (first position repeated at the end), without repeated consecutive positions
     * @param depth  the depth at a position on none of the curves, nor near the chains to avoid
     * @param avoid  chains whose edges a reference position must not lie near
     */
    static GeographicElements curves(List<NVector[]> curves, java.util.function.ToIntFunction<NVector> depth,
                                     List<NVector[]> avoid) {
        GeographicElements elements = new GeographicElements();
        int polygon = 0;
        for (NVector[] c : curves) {
            elements.chains.add(new Chain(RING, c, polygon++));
            elements.ringCount++;
        }
        elements.depth = depth;
        elements.avoid = avoid;
        if (!curves.isEmpty()) elements.dimension = 2;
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
            PositionSequence<?> positions = geometry.getPositions();
            addPoint(vectors(positions, frame, c)[0], positions, 0, c);
        } else if (geometry instanceof LineString) {
            PositionSequence<?> positions = geometry.getPositions();
            NVector[] vs = vectors(positions, frame, c);
            addLine(vs, distinctIndices(vs, false), positions, c);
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

    private void addPoint(NVector p, PositionSequence<?> positions, int i, double[] c) {
        points.add(p);
        if (measures) {
            positions.getCoordinates(i, c);
            pointMeasures.add(new double[]{measure(c, zIndex), measure(c, mIndex)});
        }
        dimension = Math.max(dimension, 0);
    }

    private static double measure(double[] c, int index) {
        return index < 0 ? Double.NaN : c[index];
    }

    // the line through the positions vs[indices[0]], vs[indices[1]], ...
    private void addLine(NVector[] vs, int[] indices, PositionSequence<?> positions, double[] c) {
        if (indices.length == 1) {
            addPoint(vs[indices[0]], positions, indices[0], c);
            return;
        }
        chains.add(chain(LINE, vs, indices, -1, positions, c));
        dimension = Math.max(dimension, 1);
    }

    private Chain chain(int kind, NVector[] vs, int[] indices, int polygon, PositionSequence<?> positions,
                        double[] c) {
        int n = indices.length;
        NVector[] result = new NVector[n];
        for (int j = 0; j < n; j++) result[j] = vs[indices[j]];
        if (!measures) return new Chain(kind, result, polygon);
        double[] zs = new double[n], ms = new double[n];
        for (int j = 0; j < n; j++) {
            positions.getCoordinates(indices[j], c);
            zs[j] = measure(c, zIndex);
            ms[j] = measure(c, mIndex);
        }
        return new Chain(kind, result, polygon, zs, ms);
    }

    private void addPolygon(Polygon<?> polygon, Frame frame, double[] c) {
        List<NVector[]> rings = new ArrayList<>();
        List<int[]> indices = new ArrayList<>();
        List<PositionSequence<?>> sequences = new ArrayList<>();
        for (int r = 0; r <= polygon.getNumInteriorRing(); r++) {
            LinearRing<?> ring = r == 0 ? polygon.getExteriorRing() : polygon.getInteriorRingN(r - 1);
            if (ring.isEmpty()) continue;
            PositionSequence<?> positions = ring.getPositions();
            NVector[] vs = vectors(positions, frame, c);
            rings.add(vs);
            indices.add(distinctIndices(vs, true));
            sequences.add(positions);
        }
        if (rings.isEmpty()) return;
        boolean area = indices.get(0).length >= 4;
        int id = ringsPerPolygon.size();
        int count = 0;
        for (int r = 0; r < rings.size(); r++) {
            int[] ix = indices.get(r);
            if (area && ix.length >= 4) {
                chains.add(chain(RING, rings.get(r), ix, id, sequences.get(r), c));
                count++;
                ringCount++;
            } else {
                addLine(rings.get(r), ix, sequences.get(r), c);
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
        int[] indices = distinctIndices(vs, ring);
        NVector[] result = new NVector[indices.length];
        for (int j = 0; j < indices.length; j++) result[j] = vs[indices[j]];
        return result;
    }

    /**
     * The indices of the positions that {@link #distinct} keeps, in order
     */
    static int[] distinctIndices(NVector[] vs, boolean ring) {
        int[] result = new int[vs.length + 1];
        int n = 0;
        for (int i = 0; i < vs.length; i++) {
            if (n > 0) {
                NVector last = vs[result[n - 1]];
                if (EllipsoidPredicates.samePosition(last, vs[i])) continue;
                checkNotAntipodal(last, vs[i]);
            }
            result[n++] = i;
        }
        if (ring) {
            if (n > 1 && EllipsoidPredicates.samePosition(vs[result[0]], vs[result[n - 1]])) n--;
            if (n > 1) {
                checkNotAntipodal(vs[result[n - 1]], vs[result[0]]);
                result[n++] = result[0];
            }
        }
        return java.util.Arrays.copyOf(result, n);
    }

    private static void checkNotAntipodal(NVector a, NVector b) {
        if (EllipsoidPredicates.antipodal(a, b)) {
            throw new IllegalArgumentException("Consecutive positions are antipodal, the edge between them is not "
                    + "defined: (" + a.getLon() + ", " + a.getLat() + "), (" + b.getLon() + ", " + b.getLat() + ")");
        }
    }
}
