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

import org.geolatte.geom.Geometry;
import org.geolatte.geom.cga.IntersectionMatrix;

/**
 * Exact computation of the spatial relationship (the DE-9IM {@link IntersectionMatrix}) between two geographic
 * geometries, and of the named spatial predicates, on the ellipsoid of the CRS.
 *
 * <ul>
 *     <li><b>Edges</b> are the shorter great elliptic arcs between their vertices. Two positions are the same if
 *     their surface normals have the same direction: the poles at any longitude, and the longitudes &minus;180 and
 *     180.</li>
 *     <li><b>Polygons:</b> the interior lies to the left of each ring, so the exterior ring is counterclockwise and
 *     the holes are clockwise, seen from outside the ellipsoid; a polygon may be larger than a hemisphere. The
 *     individual polygons must be valid.</li>
 *     <li><b>Union semantics:</b> a geometry is the union of its elements (points, lines and polygons), also in a
 *     {@code GeometryCollection} with members that overlap or touch, as in the planar {@code Relate}. Line
 *     boundaries follow the Mod-2 rule.</li>
 * </ul>
 *
 * <p>The result is exact for the given coordinates: every decision is made with the exact predicates of
 * {@link org.geolatte.geom.cga.geographic.exact.EllipsoidPredicates}, and no crossing point is ever rounded (see
 * {@link GeographicRelateComputer} for the algorithm). Only longitude and latitude are used; the CRS must be
 * geographic with the degree as unit.</p>
 */
public final class GeographicRelate {

    private GeographicRelate() {
    }

    /**
     * @return the DE-9IM matrix of the geometries
     * @throws IllegalArgumentException if a CRS is not geographic or not in degrees, a coordinate is invalid (a
     *                                  latitude outside [-90, 90], or NaN or infinite), or two consecutive
     *                                  positions are antipodal
     */
    public static IntersectionMatrix relate(Geometry<?> a, Geometry<?> b) {
        return new GeographicRelateComputer(GeographicElements.of(a), GeographicElements.of(b)).compute();
    }

    /**
     * @param pattern a DE-9IM pattern, see {@link IntersectionMatrix#matches(String)}
     * @return true if the DE-9IM matrix of the geometries matches the pattern
     */
    public static boolean relate(Geometry<?> a, Geometry<?> b, String pattern) {
        return relate(a, b).matches(pattern);
    }

    /**
     * @return true if the geometries are the same point set; two empty geometries are equal
     */
    public static boolean equalsTopologically(Geometry<?> a, Geometry<?> b) {
        return relate(a, b).isEquals();
    }

    public static boolean disjoint(Geometry<?> a, Geometry<?> b) {
        return relate(a, b).isDisjoint();
    }

    public static boolean intersects(Geometry<?> a, Geometry<?> b) {
        return relate(a, b).isIntersects();
    }

    public static boolean touches(Geometry<?> a, Geometry<?> b) {
        return relate(a, b).isTouches();
    }

    public static boolean crosses(Geometry<?> a, Geometry<?> b) {
        return relate(a, b).isCrosses();
    }

    public static boolean within(Geometry<?> a, Geometry<?> b) {
        return relate(a, b).isWithin();
    }

    public static boolean contains(Geometry<?> a, Geometry<?> b) {
        return relate(a, b).isContains();
    }

    public static boolean overlaps(Geometry<?> a, Geometry<?> b) {
        return relate(a, b).isOverlaps();
    }

    public static boolean covers(Geometry<?> a, Geometry<?> b) {
        return relate(a, b).isCovers();
    }

    public static boolean coveredBy(Geometry<?> a, Geometry<?> b) {
        return relate(a, b).isCoveredBy();
    }
}
