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
import org.geolatte.geom.cga.Boundary;
import org.geolatte.geom.crs.CoordinateReferenceSystem;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.geolatte.geom.cga.geographic.exact.EllipsoidPredicates.samePosition;

/**
 * The boundary of a geographic geometry, as the planar {@link Boundary}, with positions compared on the ellipsoid:
 *
 * <ul>
 *     <li>The boundary of a point or multipoint is an empty {@code GeometryCollection}.</li>
 *     <li>The boundary of a line string or multi line string is the {@code MultiPoint} of the positions that are an
 *     endpoint of an odd number of its line strings (the Mod-2 rule). Positions are the same if their surface normals
 *     have the same direction: the poles at any longitude, the longitudes &minus;180 and 180. The first of the
 *     positions at the same place is returned.</li>
 *     <li>The boundary of a polygon is its rings: a {@code LineString} for a polygon without holes, otherwise a
 *     {@code MultiLineString}; of a multipolygon, the {@code MultiLineString} of the rings of all its polygons.</li>
 * </ul>
 *
 * <p>No coordinates are computed: the result consists of positions of the geometry.</p>
 */
public final class GeographicBoundary {

    private GeographicBoundary() {
    }

    /**
     * @return the boundary of the geometry
     * @throws IllegalArgumentException if the CRS is not geographic or not in degrees, a coordinate of an endpoint
     *                                  of a line is invalid, or the geometry is a {@code GeometryCollection} that is
     *                                  not a multipoint, multi line string or multipolygon
     */
    @SuppressWarnings("unchecked")
    public static <P extends Position> Geometry<P> of(Geometry<P> geometry) {
        Frame frame = Frame.forTopology(geometry);
        if (geometry instanceof LineString) {
            return endpoints(Collections.singletonList((LineString<P>) geometry), frame,
                    geometry.getCoordinateReferenceSystem());
        }
        if (geometry instanceof MultiLineString) {
            MultiLineString<P> lines = (MultiLineString<P>) geometry;
            List<LineString<P>> list = new ArrayList<>();
            for (int i = 0; i < lines.getNumGeometries(); i++) list.add(lines.getGeometryN(i));
            return endpoints(list, frame, geometry.getCoordinateReferenceSystem());
        }
        return Boundary.of(geometry);
    }

    // the Mod-2 boundary of the lines
    private static <P extends Position> MultiPoint<P> endpoints(List<LineString<P>> lines, Frame frame,
                                                                CoordinateReferenceSystem<P> crs) {
        List<P> positions = new ArrayList<>();
        for (LineString<P> line : lines) {
            if (line.isEmpty()) continue;
            positions.add(line.getStartPosition());
            positions.add(line.getEndPosition());
        }
        List<NVector> vs = new ArrayList<>();
        for (P p : positions) {
            vs.add(NVector.of(frame.longitude(p.getCoordinate(0)), frame.latitude(p.getCoordinate(1))));
        }
        int n = vs.size();
        int[] parent = new int[n];
        for (int i = 0; i < n; i++) parent[i] = i;
        double[] boxes = new double[6 * n];
        for (int i = 0; i < n; i++) BoxTree.pointBox(vs.get(i), boxes, 6 * i);
        new BoxTree(boxes).selfJoin((i, j) -> {
            if (samePosition(vs.get(i), vs.get(j))) {
                int a = find(parent, i), b = find(parent, j);
                if (a != b) parent[Math.max(a, b)] = Math.min(a, b);
            }
            return false;
        });
        int[] count = new int[n];
        for (int i = 0; i < n; i++) count[find(parent, i)]++;
        List<Point<P>> points = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            if (find(parent, i) == i && count[i] % 2 == 1) points.add(new Point<>(positions.get(i), crs));
        }
        return points.isEmpty() ? Geometries.mkEmptyMultiPoint(crs) : Geometries.mkMultiPoint(points);
    }

    private static int find(int[] parent, int i) {
        while (parent[i] != i) {
            parent[i] = parent[parent[i]];
            i = parent[i];
        }
        return i;
    }
}
