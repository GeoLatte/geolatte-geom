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
package org.geolatte.geom.cga.geographic.exact;

import org.geolatte.geom.cga.geographic.NVector;

/**
 * The grid of positions whose longitude and latitude in degrees are doubles, and snapping to it.
 *
 * <p>{@link #snap(NVector)} is the SnapPoint of {@code docs/geographic-snap-bound.md}, &sect;5: it returns a grid
 * position within {@link #SNAP_RADIUS} of any vector. The distance to the result is checked exactly, so the
 * guarantee does not depend on the accuracy of the elementary functions; the derivation only shows that the check
 * cannot fail.</p>
 */
public final class LonLatGrid {

    /**
     * The largest angle in radians between a vector and the grid position {@link #snap(NVector)} returns for it:
     * 7.4&middot;10<sup>&minus;16</sup>, at most 4.74 nm on the WGS 84 ellipsoid. It exceeds the bound
     * &delta; = c + e_V = 7.3968&middot;10<sup>&minus;16</sup> of {@code docs/geographic-snap-bound.md}, &sect;3.
     */
    public static final double SNAP_RADIUS = 7.4e-16;

    // the squared sine of the radius that snap checks: at least sin^2(delta), and the angle whose squared sine it is
    // does not exceed SNAP_RADIUS (both verified in SnapBoundTest)
    static final double SNAP_SIN2 = 7.397e-16 * 7.397e-16;

    // the half widths of the search window, in doubles (docs/geographic-snap-bound.md, section 4.3)
    static final int K_LON = 6;
    static final int K_LAT = 8;

    private LonLatGrid() {
    }

    /**
     * Returns a grid position within {@link #SNAP_RADIUS} of p.
     *
     * <p>A vector that carries a longitude and latitude is returned unchanged, so snapping is idempotent and keeps
     * input vertices. Otherwise the result is the grid position of toLatLon(p) if that lies within the radius,
     * which is the case in all measured cases, and else the closest position in a window of 13 &times; 17 grid
     * positions around it, compared exactly. The longitude of the result is in (&minus;180, 180].</p>
     *
     * @return a vector that carries the longitude and latitude of the grid position
     * @throws IllegalStateException if no grid position lies within the radius, which the derivation excludes
     */
    public static NVector snap(NVector p) {
        if (p.hasLonLat()) return p;
        double x = p.getX(), y = p.getY(), z = p.getZ();
        double lon = NVector.toLongitude(x, y), lat = NVector.toLatitude(x, y, z);
        NVector q = site(lon, lat);
        if (EllipsoidPredicates.compareDistance(p, q, SNAP_SIN2) <= 0) return q;
        q = windowSearch(p, lon, lat);
        if (EllipsoidPredicates.compareDistance(p, q, SNAP_SIN2) <= 0) return q;
        throw new IllegalStateException("No grid position within the snap radius of " + p);
    }

    // the grid position closest to p among those within K_LON and K_LAT doubles of (lon, lat); the first one
    // found in case of ties
    static NVector windowSearch(NVector p, double lon, double lat) {
        NVector best = site(lon, lat);
        double lo = lon;
        for (int i = 0; i < K_LON; i++) lo = Math.nextDown(lo);
        for (int i = -K_LON; i <= K_LON; i++, lo = Math.nextUp(lo)) {
            if (Math.abs(lo) > 180) continue;
            double la = lat;
            for (int j = 0; j < K_LAT; j++) la = Math.nextDown(la);
            for (int j = -K_LAT; j <= K_LAT; j++, la = Math.nextUp(la)) {
                if (Math.abs(la) > 90) continue;
                NVector candidate = site(lo, la);
                if (EllipsoidPredicates.compareDistances(p, candidate, best) < 0) best = candidate;
            }
        }
        return best;
    }

    // -180 and 180 are the same meridian, and -0 and 0 the same value
    private static NVector site(double lon, double lat) {
        return NVector.of(lon == -180 ? 180 : 0.0 + lon, 0.0 + lat);
    }
}
