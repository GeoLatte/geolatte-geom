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

import org.geolatte.geom.cga.exact.Interval;
import org.geolatte.geom.cga.exact.Summation;
import org.geolatte.geom.geodesic.GeoMath;
import org.geolatte.geom.geodesic.Pair;

/**
 * A position on the ellipsoid, represented by a vector in the direction of its surface normal (an n-vector).
 *
 * <p>For geodetic longitude &lambda; and latitude &phi;, the direction is U = (cos &phi; cos &lambda;,
 * cos &phi; sin &lambda;, sin &phi;). The position on the ellipsoid is a positive multiple of D&middot;U with
 * D = diag(1, 1, 1 &minus; e&sup2;), so determinants of normals have the same signs as determinants of the positions:
 * predicates on normals are exact on the ellipsoid ({@code docs/geographic-snap-bound.md}, &sect;1.1). The vector
 * need not have unit length; only its direction matters.</p>
 *
 * <p><b>The vector is V = (r&middot;c, r&middot;s, z), with exact products of four doubles</b> ({@link #getR()},
 * {@link #getC()}, {@link #getS()}, {@link #getZ()}). The predicates of the kernel decide on V.</p>
 *
 * <ul>
 *   <li><b>toVector:</b> {@link #of(double, double)} takes r = c&phi;, c = c&lambda;, s = s&lambda; and z = s&phi;,
 *   the cosines and sines that GeographicLib's {@code sincosd} computes; it reduces the argument exactly. V is
 *   within e_V = 4.92&middot;10<sup>&minus;16</sup> rad of U ({@code docs/geographic-snap-bound.md}, &sect;4.2).
 *   The products are not rounded, so all positions with the same longitude have the same c and s, and lie exactly
 *   in one plane through the axis: a meridian is an exact great ellipse, as the equator is (z = 0). The poles are
 *   exactly (0, 0, &plusmn;1), and longitudes &plusmn;180 give the same vector.</li>
 *   <li><b>Components:</b> {@link #NVector(double, double, double)} takes r = 1, so V is the given vector.</li>
 *   <li>{@link #getX()} and {@link #getY()} are the products rounded to doubles, for numerical work. They are V
 *   itself only if {@link #isExact()}.</li>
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

    // the smallest magnitude of a product whose rounding error is exactly representable
    private static final double MIN_PRODUCT = 0x1p-968;

    // how the rounded products x and y relate to the exact ones
    private static final byte EXACT = 0, DOUBLED = 1, GENERAL = 2;

    private final double x;
    private final double y;
    private final double z;
    private final double r;
    private final double c;
    private final double s;
    private final double lon;
    private final double lat;
    private final byte form;

    /**
     * Creates a vector from its components. It carries no longitude and latitude.
     *
     * @throws IllegalArgumentException if a component is NaN or infinite, or the largest magnitude of the components
     *                                  is not in [1/4, 2]
     */
    public NVector(double x, double y, double z) {
        this(1, x, y, z, Double.NaN, Double.NaN);
        double max = Math.max(Math.abs(x), Math.max(Math.abs(y), Math.abs(z)));
        if (!(max >= 0.25 && max <= 2)) {
            throw new IllegalArgumentException("Components must be finite, with the largest magnitude in [1/4, 2]: ("
                    + x + ", " + y + ", " + z + ")");
        }
    }

    private NVector(double r, double c, double s, double z, double lon, double lat) {
        this.r = r;
        this.c = c;
        this.s = s;
        this.x = r * c;
        this.y = r * s;
        this.z = z;
        this.lon = lon;
        this.lat = lat;
        this.form = (byte) Math.max(form(r, c, x), form(r, s, y));
    }

    // how the rounded product p of a and b relates to a b
    private static byte form(double a, double b, double p) {
        if (a == 1 || a == 0 || b == 0) return EXACT;
        if (Math.abs(p) < MIN_PRODUCT) return GENERAL;
        return Math.fma(a, b, -p) == 0 ? EXACT : DOUBLED;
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
        return new NVector(cosLat, cosLon, sinLon, sinLat, lon, lat);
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

    /**
     * @return the first component r&middot;c, rounded to a double
     */
    public double getX() {
        return x;
    }

    /**
     * @return the second component r&middot;s, rounded to a double
     */
    public double getY() {
        return y;
    }

    /**
     * @return the third component, which is exact
     */
    public double getZ() {
        return z;
    }

    /**
     * @return the common factor of the first two components: the cosine of the latitude, or 1 for a vector made
     * from components. It is not negative.
     */
    public double getR() {
        return r;
    }

    /**
     * @return the factor of the first component: the cosine of the longitude, or the first component itself
     */
    public double getC() {
        return c;
    }

    /**
     * @return the factor of the second component: the sine of the longitude, or the second component itself
     */
    public double getS() {
        return s;
    }

    /**
     * @return true if {@link #getX()} and {@link #getY()} are the exact components
     */
    public boolean isExact() {
        return form == EXACT;
    }

    /**
     * @return true if the exact components are {@link #getX()} + {@link #getXError()} and {@link #getY()} +
     * {@link #getYError()}; this fails only for products below 2<sup>&minus;968</sup>
     */
    public boolean hasErrors() {
        return form != GENERAL;
    }

    /**
     * @return r&middot;c &minus; {@link #getX()}, if {@link #hasErrors()}
     */
    public double getXError() {
        return form == EXACT ? 0 : Math.fma(r, c, -x);
    }

    /**
     * @return r&middot;s &minus; {@link #getY()}, if {@link #hasErrors()}
     */
    public double getYError() {
        return form == EXACT ? 0 : Math.fma(r, s, -y);
    }

    /**
     * @return the three components, exactly
     */
    public Summation[] exact() {
        return new Summation[]{new Summation().addProduct(r, c), new Summation().addProduct(r, s),
                new Summation().add(z)};
    }

    /**
     * @return intervals of at most one ulp that contain the three components
     */
    public Interval[] enclosure() {
        if (form == EXACT) return new Interval[]{Interval.of(x), Interval.of(y), Interval.of(z)};
        return new Interval[]{Interval.product(r, c), Interval.product(r, s), Interval.of(z)};
    }

    /**
     * @return true if the vector is (0, 0, z): a pole
     */
    public boolean isPole() {
        return r == 0 || (c == 0 && s == 0);
    }

    /**
     * @return true if the two vectors have the same factors, and so are the same vector V
     */
    public boolean sameFactors(NVector o) {
        return this == o || (r == o.r && c == o.c && s == o.s && z == o.z);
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
