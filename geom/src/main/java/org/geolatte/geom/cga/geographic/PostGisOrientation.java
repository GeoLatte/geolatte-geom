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
import org.geolatte.geom.cga.Reverse;

import java.util.ArrayList;
import java.util.List;

/**
 * Converts polygons that follow the orientation convention of PostGIS {@code geography} to the orientation rule of
 * {@code GeographicGeometryOperations}, where the interior lies to the left of each ring.
 *
 * <p>PostGIS ignores the orientation of rings: the interior of a ring is the smaller of the two regions it bounds.
 * This helper orients each exterior ring so that its smaller region lies to its left (counterclockwise, seen from
 * outside the ellipsoid), and each hole so that its smaller region lies to its right (clockwise). Rings that already
 * have that orientation are kept as they are.</p>
 *
 * <p>The sizes of the regions are compared on the sphere of surface normals, on which the edges are great circle
 * arcs: by the Gauss-Bonnet theorem, the region to the left of a ring has area 2&pi; &minus; &Sigma;&tau; on the unit
 * sphere, with &tau; the signed turning angles at the vertices, so it is the smaller region if the turning angles sum
 * to a positive number. This is computed in floating point. For a ring that divides the ellipsoid into two nearly
 * equal halves, the convention itself is ambiguous; the result for such rings is not specified. Use this helper only
 * for data that follows the PostGIS convention: it changes the meaning of polygons larger than a hemisphere.</p>
 *
 * <p>This helper does not depend on the exact predicates, so any implementation of
 * {@code GeographicGeometryOperations} can use it.</p>
 */
public final class PostGisOrientation {

    private PostGisOrientation() {
    }

    /**
     * Orients the rings of the polygons of the geometry as described above. Other geometries, and the other elements
     * of a collection, are returned unchanged.
     *
     * @return a geometry of the same type and coordinate reference system
     * @throws IllegalArgumentException if the CRS is not geographic, or a coordinate of a ring is invalid
     */
    @SuppressWarnings("unchecked")
    public static <P extends Position, G extends Geometry<P>> G apply(G geometry) {
        Frame frame = Frame.of(geometry);
        return (G) orient(geometry, frame);
    }

    @SuppressWarnings("unchecked")
    private static <P extends Position> Geometry<P> orient(Geometry<P> geometry, Frame frame) {
        if (geometry.isEmpty()) return geometry;
        if (geometry instanceof Polygon) {
            Polygon<P> polygon = (Polygon<P>) geometry;
            LinearRing<P>[] rings = polygon.components();
            boolean changed = false;
            for (int i = 0; i < rings.length; i++) {
                double turning = turning(rings[i], frame);
                // the exterior ring has its smaller region to the left (positive turning), holes to the right
                boolean reverse = i == 0 ? turning < 0 : turning > 0;
                if (reverse) {
                    rings[i] = Reverse.of(rings[i]);
                    changed = true;
                }
            }
            return changed ? new Polygon<>(rings) : polygon;
        }
        if (geometry instanceof AbstractGeometryCollection) {
            AbstractGeometryCollection<P, ?> collection = (AbstractGeometryCollection<P, ?>) geometry;
            Geometry<P>[] elements = collection.components();
            Geometry<P>[] oriented = elements.clone();
            boolean changed = false;
            for (int i = 0; i < elements.length; i++) {
                oriented[i] = orient(elements[i], frame);
                changed |= oriented[i] != elements[i];
            }
            return changed ? Geometries.mkGeometry(geometry.getClass(), oriented) : geometry;
        }
        return geometry;
    }

    /**
     * The sum of the signed turning angles (counterclockwise positive) of a ring on the unit sphere of surface
     * normals; 0 for a ring with fewer than 3 distinct positions
     */
    static double turning(LinearRing<?> ring, Frame frame) {
        PositionSequence<?> positions = ring.getPositions();
        double[] c = new double[Math.max(2, positions.getCoordinateDimension())];
        List<double[]> vs = new ArrayList<>();
        for (int i = 0; i < positions.size(); i++) {
            positions.getCoordinates(i, c);
            NVector v = NVector.of(frame.longitude(c[0]), frame.latitude(c[1]));
            double[] u = BoxTree.unit(v);
            if (vs.isEmpty() || !same(vs.get(vs.size() - 1), u)) vs.add(u);
        }
        if (vs.size() > 1 && same(vs.get(0), vs.get(vs.size() - 1))) vs.remove(vs.size() - 1);
        int n = vs.size();
        if (n < 3) return 0;
        double sum = 0;
        for (int i = 0; i < n; i++) {
            double[] u = vs.get((i + n - 1) % n), v = vs.get(i), w = vs.get((i + 1) % n);
            double[] in = cross(u, v), out = cross(v, w);
            sum += Math.atan2(dot(cross(in, out), v), dot(in, out));
        }
        return sum;
    }

    private static boolean same(double[] a, double[] b) {
        return a[0] == b[0] && a[1] == b[1] && a[2] == b[2];
    }

    private static double[] cross(double[] a, double[] b) {
        return new double[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    private static double dot(double[] a, double[] b) {
        return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
    }
}
