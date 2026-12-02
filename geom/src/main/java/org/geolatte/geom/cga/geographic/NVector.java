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

import org.geolatte.geom.geodesic.GeoMath;
import org.geolatte.geom.geodesic.Pair;

/**
 * A position on the ellipsoid, represented by a vector of doubles in the direction of its surface normal (an
 * n-vector).
 *
 * <p>For geodetic longitude &lambda; and latitude &phi;, the direction is U = (cos &phi; cos &lambda;,
 * cos &phi; sin &lambda;, sin &phi;). The position on the ellipsoid is a positive multiple of D&middot;U with
 * D = diag(1, 1, 1 &minus; e&sup2;), so determinants of normals have the same signs as determinants of the positions:
 * predicates on normals are exact on the ellipsoid ({@code docs/geographic-snap-bound.md}, &sect;1.1). The vector
 * need not have unit length; only its direction matters.</p>
 *
 * <ul>
 *   <li><b>toVector:</b> {@link #of(double, double)} computes (fl(c&phi;&middot;c&lambda;),
 *   fl(c&phi;&middot;s&lambda;), s&phi;) with GeographicLib's {@code sincosd}, which reduces the argument exactly. It
 *   is within e_V = 4.92&middot;10<sup>&minus;16</sup> rad of U ({@code docs/geographic-snap-bound.md}, &sect;4.2).
 *   The poles are exactly (0, 0, &plusmn;1), and longitudes &plusmn;180 give the same vector.</li>
 *   <li><b>toLatLon:</b> {@link #toLongitude(double, double)} and {@link #toLatitude(double, double, double)} are
 *   atan2d(y, x) and atan2d(z, fl(&radic;fl(x&sup2; + y&sup2;))), GeographicLib's {@code atan2d}.</li>
 * </ul>
 *
 * <p>A vector made with {@link #of(double, double)} carries its longitude and latitude, and {@link #getLon()} and
 * {@link #getLat()} return them unchanged: converting the vector back does not reproduce them in about a fifth of
 * the cases, so input vertices and snapped sites keep theirs. A vector made from components carries none (NaN), and
 * its longitude and latitude are computed with toLatLon.</p>
 *
 * <p>The largest magnitude of the components lies in [1/4, 2]. This holds for every vector of {@link #of(double,
 * double)} (it is at least 1/&radic;3 &minus; 4u) and for constructed vectors, which are scaled by a power of two,
 * and it keeps the error bounds of the predicates' floating point filters simple.</p>
 *
 * <p>Instances are immutable.</p>
 */
public final class NVector {

    private final double x;
    private final double y;
    private final double z;
    private final double lon;
    private final double lat;

    /**
     * Creates a vector from its components. It carries no longitude and latitude.
     *
     * @throws IllegalArgumentException if a component is NaN or infinite, or the largest magnitude of the components
     *                                  is not in [1/4, 2]
     */
    public NVector(double x, double y, double z) {
        this(x, y, z, Double.NaN, Double.NaN);
        double max = Math.max(Math.abs(x), Math.max(Math.abs(y), Math.abs(z)));
        if (!(max >= 0.25 && max <= 2)) {
            throw new IllegalArgumentException("Components must be finite, with the largest magnitude in [1/4, 2]: ("
                    + x + ", " + y + ", " + z + ")");
        }
    }

    private NVector(double x, double y, double z, double lon, double lat) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.lon = lon;
        this.lat = lat;
    }

    /**
     * Returns the vector of a longitude and latitude in degrees (toVector). The vector carries them.
     *
     * @param lon the longitude in degrees
     * @param lat the latitude in degrees, in [&minus;90, 90]
     * @throws IllegalArgumentException if the longitude is not finite, or the latitude is not in [&minus;90, 90]
     */
    public static NVector of(double lon, double lat) {
        if (!Double.isFinite(lon) || !(Math.abs(lat) <= 90)) {
            throw new IllegalArgumentException("Invalid longitude or latitude: (" + lon + ", " + lat + ")");
        }
        Pair sc = new Pair();
        GeoMath.sincosd(sc, lon);
        double sinLon = sc.first, cosLon = sc.second;
        GeoMath.sincosd(sc, lat);
        double sinLat = sc.first, cosLat = sc.second;
        return new NVector(cosLat * cosLon, cosLat * sinLon, sinLat, lon, lat);
    }

    /**
     * Returns the longitude in degrees of the direction (x, y, z): atan2d(y, x), in [&minus;180, 180].
     */
    public static double toLongitude(double x, double y) {
        return GeoMath.atan2d(y, x);
    }

    /**
     * Returns the latitude in degrees of the direction (x, y, z): atan2d(z, fl(&radic;fl(x&sup2; + y&sup2;))), in
     * [&minus;90, 90].
     */
    public static double toLatitude(double x, double y, double z) {
        return GeoMath.atan2d(z, Math.sqrt(x * x + y * y));
    }

    public double getX() {
        return x;
    }

    public double getY() {
        return y;
    }

    public double getZ() {
        return z;
    }

    /**
     * @return true if this vector carries a longitude and latitude (it was made with {@link #of(double, double)})
     */
    public boolean hasLonLat() {
        return !Double.isNaN(lat);
    }

    /**
     * Returns the longitude in degrees: the one this vector carries, or else the one of its direction, with
     * &minus;180 and &minus;0 replaced by 180 and 0.
     */
    public double getLon() {
        if (hasLonLat()) return lon;
        double l = toLongitude(x, y);
        return l == -180 ? 180 : 0.0 + l;
    }

    /**
     * Returns the latitude in degrees: the one this vector carries, or else the one of its direction.
     */
    public double getLat() {
        return hasLonLat() ? lat : toLatitude(x, y, z);
    }

    /**
     * Two vectors are equal if their components, and the longitude and latitude they carry, are the same doubles.
     * Use the predicates to decide whether two vectors have the same direction.
     */
    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof NVector)) return false;
        NVector v = (NVector) o;
        return Double.compare(x, v.x) == 0 && Double.compare(y, v.y) == 0 && Double.compare(z, v.z) == 0
                && Double.compare(lon, v.lon) == 0 && Double.compare(lat, v.lat) == 0;
    }

    @Override
    public int hashCode() {
        int h = Double.hashCode(x);
        h = 31 * h + Double.hashCode(y);
        h = 31 * h + Double.hashCode(z);
        h = 31 * h + Double.hashCode(lon);
        return 31 * h + Double.hashCode(lat);
    }

    @Override
    public String toString() {
        return hasLonLat()
                ? "NVector[" + x + ", " + y + ", " + z + "; lon=" + lon + ", lat=" + lat + "]"
                : "NVector[" + x + ", " + y + ", " + z + "]";
    }
}
