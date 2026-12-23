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
 * Qmino bvba - Romeinsestraat 18 - 3001 Heverlee  (http://www.qmino.com)
 * Geovise bvba - Generaal Eisenhowerlei 9 - 2140 Antwerpen (http://www.geovise.com)
 */

package org.geolatte.geom.cga.geographic;

import org.geolatte.geom.GeographicGeometryOperations.EarthModel;
import org.geolatte.geom.Geometry;
import org.geolatte.geom.Point;
import org.geolatte.geom.cga.geographic.exact.EllipsoidConstructions;
import org.geolatte.geom.geodesic.GeodesicData;
import org.geolatte.geom.geodesic.GeodesicMask;

import java.util.ArrayList;
import java.util.List;
import java.util.PriorityQueue;

/**
 * The minimum distance between two geometries in a geographic coordinate reference system: the smallest distance
 * between a point of one and a point of the other, with edges taken as great elliptic arcs.
 *
 * <p>The distance is 0 if the geometries intersect, decided exactly ({@link GeographicRelate#intersects}), and NaN
 * if one of them is empty. Otherwise it is attained between the boundaries, lines and points of the two.</p>
 *
 * <ul>
 *     <li>{@link EarthModel#SPHERE}: R&sup1; times the smallest angle between the surface normals of the two point
 *     sets. Edges are great circle arcs of the normals, and of two arcs that do not cross, the closest points
 *     include an endpoint, so the distance is a closed form; it is accurate to a few units in the last place, plus
 *     about a nanometre.</li>
 *     <li>{@link EarthModel#SPHEROID}: the shortest geodesic distance on the ellipsoid. The closest points need not
 *     include an endpoint: nearly parallel arcs can be closest between interior points. The distance is found by a
 *     branch-and-bound search over pairs of pieces of arcs. Its lower bounds come from the chord between the pieces
 *     with a bound on how much the geodesic exceeds the chord, and from the height of one piece above the plane of
 *     the great ellipse of the other, with the curvature of the ellipsoid along the way (for pieces closer than
 *     20 km); and from the distance and its gradient at the centre or the corners of a pair of pieces, with a bound
 *     on its second derivative from the curvature of the ellipsoid. Pairs of tree nodes far apart are also bounded
 *     from a geodesic between a vertex of each (see {@code docs/geographic-area-distance.md}). The result is
 *     a geodesic distance between a point of each geometry, and exceeds the exact minimum by at most
 *     {@value #TOLERANCE} m or a relative {@value #RELATIVE_TOLERANCE}, whichever is larger, plus the accuracy of
 *     the geodesic computation (15 nm, which GeographicLib states for distances and azimuths).</li>
 * </ul>
 */
public final class GeographicDistance {

    /** The tolerance in metres of the search for {@link EarthModel#SPHEROID}. */
    public static final double TOLERANCE = 1e-6;
    /** The relative tolerance of the search for {@link EarthModel#SPHEROID}, which applies beyond 1 km. */
    public static final double RELATIVE_TOLERANCE = 1e-9;

    private GeographicDistance() {
    }

    /**
     * Returns the minimum distance between two geometries.
     *
     * @param a a geometry with a geographic coordinate reference system in degrees
     * @param b a geometry with the same coordinate reference system
     * @param model the model of the earth
     * @return the distance in metres, 0 if the geometries intersect, or NaN if one is empty
     * @throws IllegalArgumentException if the coordinate reference systems differ, are not geographic or not in
     *                                  degrees (unless both geometries are points), or a coordinate is invalid
     */
    public static double of(Geometry<?> a, Geometry<?> b, EarthModel model) {
        if (!a.getCoordinateReferenceSystem().equals(b.getCoordinateReferenceSystem())) {
            throw new IllegalArgumentException("Geometries have different CRS's");
        }
        if (a.isEmpty() || b.isEmpty()) return Double.NaN;
        if (a instanceof Point && b instanceof Point) {
            return GeodesicMeasures.distance((Point<?>) a, (Point<?>) b, model);
        }
        Frame frame = Frame.forTopology(a);
        Primitives pa = new Primitives(GeographicElements.of(a));
        Primitives pb = new Primitives(GeographicElements.of(b));
        if (GeographicRelate.intersects(a, b)) return 0;
        return new Search(frame, model, pa, pb).run();
    }

    /**
     * The first distance of the search, from vertices of each geometry to the nearest piece of the other (see
     * {@code Search.dive}), for geometries that do not intersect: a distance between a point of each, so at least the
     * minimum.
     */
    static double firstDistance(Geometry<?> a, Geometry<?> b, EarthModel model) {
        Search search = new Search(Frame.forTopology(a), model, new Primitives(GeographicElements.of(a)),
                new Primitives(GeographicElements.of(b)));
        search.dive();
        return search.best;
    }

    /**
     * Metres per radian of the angle between the normals of points in two boxes of normals (6 values from p[i] and
     * q[j]), on an ellipsoid with M(0) = b&sup2;/a and the squared eccentricity e2: M at the smallest |z| of the boxes
     * if they lie in one open hemisphere, else M(0). See {@link Search#scale}.
     */
    static double scale(double[] p, int i, double[] q, int j, double meridian, double e2) {
        double z;
        if (p[i + 2] > 0 && q[j + 2] > 0) z = Math.min(p[i + 2], q[j + 2]);
        else if (p[i + 5] < 0 && q[j + 5] < 0) z = Math.min(-p[i + 5], -q[j + 5]);
        else return meridian;
        double w = 1 - e2 * Math.min(1, z * z);
        return Math.max(meridian, meridian / (w * Math.sqrt(w)) * (1 - 1e-12));
    }

    /**
     * A lower bound of the geodesic distance F between points with a chord of at least c, if F &le; fmax, on an
     * ellipsoid with normal curvatures between kappaMin and kappa. See {@link Search#fromChord}.
     */
    static double fromChord(double c, double fmax, double kappa, double kappaMin) {
        if (!(c > 0) || !(kappa * fmax < Math.PI)) return c;
        double k = kappaMin * Math.cos(kappa * fmax / 2) * (1 - 1e-12);
        double x = k * c / 2;
        return Math.max(c, x >= 1 ? Math.PI / k : 2 / k * Math.asin(x) * (1 - 1e-14));
    }

    /**
     * {@link #fromChord} without transcendental functions, for points at least c and at most far apart in space, with
     * &kappa; far &le; 1. Then F &le; U(far) = (2/&kappa;) asin(&kappa; far/2) &le; 1.0472 far, k &ge;
     * &kappa;<sub>min</sub>(1 &minus; (&kappa;F)&sup2;/8) from cos y &ge; 1 &minus; y&sup2;/2, and asin x &ge; x +
     * x&sup3;/6 gives F &ge; c + k&sup2;c&sup3;/24.
     */
    static double chordBound(double c, double far, double kappa, double kappaMin) {
        if (!(c > 0) || !(kappa * far <= 1)) return c;
        double y = kappa * 1.0472 * far, k = kappaMin * (1 - y * y / 8);
        return c + k * k * c * c * c / 24 * (1 - 1e-12);
    }

    /** U(c) = (2/&kappa;) asin(&kappa;c/2): the longest curve of curvature at most &kappa; with chord c. */
    static double upper(double c, double kappa) {
        double x = kappa * c / 2;
        return x >= 1 ? Double.POSITIVE_INFINITY : 2 / kappa * Math.asin(x);
    }

    /**
     * The bound of a link (see {@code Search.linkBound}), for points P and Q with &minus;&lang;T<sub>P</sub>, P
     * &minus; P<sub>0</sub>&rang; &ge; linearA, &lang;T<sub>Q</sub>, Q &minus; Q<sub>0</sub>&rang; &ge; linearB,
     * |P &minus; P<sub>0</sub>| &le; chordA and |Q &minus; Q<sub>0</sub>| &le; chordB, with &radic;K = k = 1/b and
     * reach = &pi;b/2 (less a margin); &minus;&infin; where the lemma does not apply. The error of the positions is
     * at most &epsilon; per point.
     */
    static double linkBound(double f0, double linearA, double linearB, double chordA, double chordB, double kappa,
                            double sqrtK, double reach, double epsilon) {
        double ra = upper(chordA, kappa) * (1 + 1e-12), rb = upper(chordB, kappa) * (1 + 1e-12);
        double lo = f0 - ra - rb, hi = f0 + ra + rb;
        if (!(lo > 0) || !(hi <= reach)) return Double.NEGATIVE_INFINITY;
        double bend = sqrtK * Math.tan(sqrtK * hi / 2) * (1 + 1e-12) * 0.5 * (ra * ra + rb * rb);
        double turn = kappa * kappa * (ra * ra * ra + rb * rb * rb) / 6 * (1 + 1e-12);
        double error = (Search.AZIMUTH * Math.PI / 2 / f0 + 1e-13) * (chordA + chordB) + 4 * epsilon;
        return (f0 + linearA + linearB - bend - turn - error) * (1 - 1e-12);
    }

    /**
     * The unit vector in space at the position {lon, lat} (degrees, geodetic) in the direction of the azimuth in
     * degrees.
     */
    static double[] tangent(double[] lonLat, double azimuth) {
        double lon = Math.toRadians(lonLat[0]), lat = Math.toRadians(lonLat[1]), az = Math.toRadians(azimuth);
        double sinLon = Math.sin(lon), cosLon = Math.cos(lon), sinLat = Math.sin(lat), cosLat = Math.cos(lat);
        double e = Math.sin(az), n = Math.cos(az);
        return new double[]{-e * sinLon - n * sinLat * cosLon, e * cosLon - n * sinLat * sinLon, n * cosLat};
    }

    /**
     * The unit normals u = A<sup>&minus;1</sup>m / |A<sup>&minus;1</sup>m| of the planes of the great ellipses of the
     * primitives (zero for a point), with A = diag(a&sup2;, a&sup2;, b&sup2;) and m = p &times; q the normal of the
     * plane of the normals along the primitive, in which the positions are computed: X = A n / &radic;(n &middot; A n)
     * with n &middot; m = 0 gives X &middot; A<sup>&minus;1</sup>m = 0.
     */
    static double[] planes(Primitives p, double a2, double b2) {
        int n = p.theta.length;
        double[] out = new double[3 * n];
        for (int i = 0; i < n; i++) {
            if (p.theta[i] == 0) continue;
            double px = p.p[3 * i], py = p.p[3 * i + 1], pz = p.p[3 * i + 2];
            double qx = p.q[3 * i], qy = p.q[3 * i + 1], qz = p.q[3 * i + 2];
            double x = (py * qz - pz * qy) / a2, y = (pz * qx - px * qz) / a2, z = (px * qy - py * qx) / b2;
            double l = Math.sqrt(x * x + y * y + z * z);
            out[3 * i] = x / l;
            out[3 * i + 1] = y / l;
            out[3 * i + 2] = z / l;
        }
        return out;
    }

    /**
     * The smallest height |Y &middot; u| above the plane u[k..k+2] of a point Y of the piece y0y1 of a great ellipse
     * (or a point), less the margin, or 0 if it may change sign. Y &middot; u is linear on the plane ellipse of the
     * piece, so R cos(&psi; &minus; &psi;<sub>0</sub>) in a parametrization Y = U cos &psi; + V sin &psi; by conjugate
     * semi-diameters. The piece spans less than &pi; in &psi;, since it contains no two opposite points. So if the
     * height has the same sign at both ends, it has no zero in between, and its absolute value is concave there: the
     * smallest is at an end.
     */
    static double height(double[] u, int k, double[] y0, double[] y1, double margin) {
        double h0 = u[k] * y0[0] + u[k + 1] * y0[1] + u[k + 2] * y0[2];
        double h1 = u[k] * y1[0] + u[k + 1] * y1[1] + u[k + 2] * y1[2];
        return h0 * h1 > 0 ? Math.max(0, Math.min(Math.abs(h0), Math.abs(h1)) - margin) : 0;
    }

    /** N &middot; u, with N the unit normal of the ellipsoid at its point x, along A<sup>&minus;1</sup>x. */
    static double cosine(double[] u, int k, double[] x, double a2, double b2) {
        double nx = x[0] / a2, ny = x[1] / a2, nz = x[2] / b2;
        return (u[k] * nx + u[k + 1] * ny + u[k + 2] * nz) / Math.sqrt(nx * nx + ny * ny + nz * nz);
    }

    /**
     * The plane bound: a lower bound of the length F of a shortest geodesic from a point X of a piece of a great
     * ellipse, with the unit normal u of its plane, to a point Y at the height h<sub>Y</sub> = Y &middot; u &ge; h
     * &gt; 0 above it. Let g = N &middot; u along the geodesic, with N the unit normal of the ellipsoid, and w = u
     * &minus; gN the tangential part of u.
     * <ul>
     *     <li>The height grows by h&prime; = T &middot; w &le; |w| = &radic;(1 &minus; g&sup2;) per metre, with T
     *     the unit tangent.</li>
     *     <li>g changes by g&prime; = N&prime; &middot; u = II(T, w), the second fundamental form. Write T = c
     *     &#373; + s &#373;<sub>&perp;</sub> in the orthonormal tangent frame of &#373; = w/|w|. Then g&prime; =
     *     &kappa;<sub>n</sub>(&#373;) h&prime; + s |w| II(&#373;<sub>&perp;</sub>, &#373;).</li>
     *     <li>With klo &le; &kappa;<sub>n</sub>(&#373;) &le; khi and |II(&#373;<sub>&perp;</sub>, &#373;)| &le;
     *     s12 along the geodesic: &kappa;<sub>n</sub>h&prime; &ge; klo h&prime; &minus; (khi &minus; klo)
     *     max(0, &minus;h&prime;), and the falls of the height add up to at most (F &minus; h<sub>Y</sub>)/2.
     *     Further s&sup2; &le; 1 &minus; h&prime;&sup2; &le; 2(1 &minus; h&prime;), so &int;|s| &le; &radic;(2F(F
     *     &minus; h<sub>Y</sub>)) by Cauchy&ndash;Schwarz. Hence, with e at least (khi &minus; klo)(F &minus;
     *     h<sub>Y</sub>)/2 + s12 &radic;(2F(F &minus; h<sub>Y</sub>)), g lies in [slo + klo &eta; &minus; e, shi +
     *     khi &eta; + e] where the height is &eta;, if slo &le; g &le; shi at X.</li>
     * </ul>
     * So |g| &ge; m(&eta;), the distance from 0 of that interval, and h&prime; &le; &radic;(1 &minus;
     * m(&eta;)&sup2;). With &Psi;(&eta;) = &int;<sub>0</sub><sup>&eta;</sup> dt / &radic;(1 &minus; m(t)&sup2;),
     * take the first time t<sub>1</sub> that the height reaches h, and the last time t<sub>0</sub> before it that
     * the height is 0. In between the height &eta; stays in [0, h], and (&Psi; &#8728; &eta;)&prime; &le; 1, so F
     * &ge; t<sub>1</sub> &minus; t<sub>0</sub> &ge; &Psi;(h).
     * On [0, h], m falls linearly to 0 while shi + khi &eta; + e &lt; 0, then stays 0, then rises linearly where
     * slo + klo &eta; &minus; e &gt; 0, with &int; dt / &radic;(1 &minus; (x + kt)&sup2;) = asin(x + kt)/k.
     * <p>
     * On a sphere of radius R, this is F &ge; R asin(h/R) for a great circle, which is exact. Without the
     * curvature, the bound would lie about &kappa;&sup2;h&sup3;/6 + &kappa;|g|h&sup2;/2 below the distance: 31 mm at
     * 10 km on the 45&deg; parallel, where |g| is 0.0034.
     */
    static double plane(double h, double slo, double shi, double klo, double khi, double e) {
        double glo = slo - e - 1e-12, ghi = shi + e + 1e-12;
        double f = 0, eta = 0;
        if (ghi < 0) {
            // m = -(ghi + khi t), falling to 0
            eta = Math.min(h, -ghi / khi);
            f = asinDifference(Math.max(0, -ghi - khi * eta), -ghi, khi * eta) / khi;
        }
        // m = 0 until glo + klo t > 0, then glo + klo t
        double start = glo < 0 ? Math.max(eta, -glo / klo) : eta;
        if (start >= h) return Math.max(h, (f + h - eta) * (1 - 1e-14));
        f += start - eta;
        double x0 = Math.max(0, glo + klo * start), dx = klo * (h - start);
        f += asinDifference(x0, x0 + dx, dx) / klo;
        return Math.max(h, f * (1 - 1e-14));
    }

    // asin(x1) - asin(x0) for 0 <= x0 <= x1 <= 1, with dx = x1 - x0 computed without cancellation
    private static double asinDifference(double x0, double x1, double dx) {
        double den = x1 * Math.sqrt(1 - x0 * x0) + x0 * Math.sqrt(1 - x1 * x1);
        return den > 0 ? Math.asin(Math.min(1, dx * (x0 + x1) / den)) : 0;
    }

    /**
     * Bounds {klo, khi, s12} of the normal curvature &kappa;<sub>n</sub>(&#373;) and of |II(&#373;<sub>&perp;</sub>,
     * &#373;)| at points P of the ellipsoid with P<sub>z</sub> in [zlo, zhi] and N &middot; u in [glo, ghi], where N
     * is the unit normal and &#373; the direction of the tangential part w = u &minus; (N &middot; u)N of the unit
     * vector u. With d = a&sup2;/b&sup2; &minus; 1, the second fundamental form is II(s, t) =
     * s<sup>T</sup>A<sup>&minus;1</sup>t / |A<sup>&minus;1</sup>P| = (s &middot; t + d s<sub>z</sub>t<sub>z</sub>) / D,
     * with D = a&sup2;|A<sup>&minus;1</sup>P| = &radic;(a&sup2; + d(1 + d)P<sub>z</sub>&sup2;) on the ellipsoid. So
     * &kappa;<sub>n</sub>(&#373;) = (1 + d&#373;<sub>z</sub>&sup2;) / D and |II(&#373;<sub>&perp;</sub>, &#373;)| =
     * d |&#373;<sub>z</sub>&#373;<sub>&perp;z</sub>| / D &le; d min(&frac12;, |&#373;<sub>z</sub>|) / D, with
     * &#373;<sub>z</sub> = (u<sub>z</sub> &minus; (N &middot; u)N<sub>z</sub>) / &radic;(1 &minus; (N &middot;
     * u)&sup2;) and N<sub>z</sub> = (1 + d)P<sub>z</sub> / D, which increases with P<sub>z</sub>; all bounded with
     * intervals.
     */
    static double[] curvatures(double uz, double glo, double ghi, double zlo, double zhi, double a, double d) {
        double[] out = new double[3];
        curvatures(uz, glo, ghi, zlo, zhi, a, d, out);
        return out;
    }

    static void curvatures(double uz, double glo, double ghi, double zlo, double zhi, double a, double d, double[] out) {
        double b = a / Math.sqrt(1 + d);
        zlo = Math.max(-b, zlo);
        zhi = Math.min(b, zhi);
        double nlo = normalZ(zlo, a, d), nhi = normalZ(zhi, a, d);
        double p1 = glo * nlo, p2 = glo * nhi, p3 = ghi * nlo, p4 = ghi * nhi;
        double tlo = uz - Math.max(Math.max(p1, p2), Math.max(p3, p4)), thi = uz - Math.min(Math.min(p1, p2), Math.min(p3, p4));
        double n2lo = tlo > 0 || thi < 0 ? Math.min(tlo * tlo, thi * thi) : 0, n2hi = Math.max(tlo * tlo, thi * thi);
        double gg = Math.max(glo * glo, ghi * ghi);
        double t2lo = Math.min(1, n2lo), t2hi = gg < 1 ? Math.min(1, n2hi / (1 - gg)) : 1;
        double alo = zlo > 0 ? zlo : zhi < 0 ? -zhi : 0, ahi = Math.max(-zlo, zhi);
        double dlo = Math.sqrt(a * a + d * (1 + d) * alo * alo), dhi = Math.sqrt(a * a + d * (1 + d) * ahi * ahi);
        out[0] = (1 + d * t2lo) / dhi * (1 - 1e-12);
        out[1] = (1 + d * t2hi) / dlo * (1 + 1e-12);
        out[2] = d * Math.min(0.5, Math.sqrt(t2hi)) / dlo * (1 + 1e-12);
    }

    // the z coordinate of the unit normal at a point of the ellipsoid with the coordinate z
    private static double normalZ(double z, double a, double d) {
        return (1 + d) * z / Math.sqrt(a * a + d * (1 + d) * z * z);
    }

    /**
     * The plane bound for the points of the piece y0y1 and of the piece x0x1 of a great ellipse, on the plane
     * u[k..k+2], which spans dtheta along the arc of normals, if the distance is at least the chord clo and at most
     * fmax; or 0. The coordinates z of the two pieces lie within sag of [zlo, zhi]. If est is not null, est[0] is set
     * to an estimate of the distance where the height of y0y1 is smallest: a guide only.
     * <ul>
     *     <li>A point P of a geodesic of length F from X to Y has |P &minus; X| + |P &minus; Y| &le; F, so it lies
     *     in the spheroid with the foci X and Y and the major axis F: P<sub>z</sub> is within &frac12;&radic;(F&sup2;
     *     &minus; |X &minus; Y|&sup2;) of [min(X<sub>z</sub>, Y<sub>z</sub>), max(X<sub>z</sub>, Y<sub>z</sub>)].</li>
     *     <li>Along the geodesic, g = N &middot; u changes by g&prime; = &kappa;<sub>n</sub>(&#373;) h&prime; + s|w|
     *     II(&#373;<sub>&perp;</sub>, &#373;) (see {@link #plane(double, double, double, double, double, double)}):
     *     it rises by at most &kappa; times the rise of the height h, at most F, and falls by at most &kappa; times
     *     its fall, at most (F &minus; h)/2, besides at most d/(2a) &radic;(2F(F &minus; h)). At X it lies within
     *     dtheta&sup2;/8 of the range of its values at the ends: N is the normal n(&theta;) of the parametrization,
     *     so N &middot; u is a sinusoid in &theta;, with |f&Prime;| = |f| &le; 1.</li>
     * </ul>
     */
    static double plane(double[] u, int k, double[] x0, double[] x1, double dtheta, double[] y0, double[] y1,
                        double zlo, double zhi, double sag, double clo, double fmax, double a, double b,
                        double margin, double[] est) {
        return plane(u, k, x0, x1, dtheta, y0, y1, zlo, zhi, sag, clo, fmax, a, b, margin, Double.POSITIVE_INFINITY,
                est, new double[3]);
    }

    /** The plane bound up to the target (see below). */
    static double plane(double[] u, int k, double[] x0, double[] x1, double dtheta, double[] y0, double[] y1,
                        double zlo, double zhi, double sag, double clo, double fmax, double a, double b,
                        double margin, double target) {
        return plane(u, k, x0, x1, dtheta, y0, y1, zlo, zhi, sag, clo, fmax, a, b, margin, target, null, new double[3]);
    }

    /**
     * The same, with scratch space for the curvatures, for a search that needs the bound only up to the target. A
     * pair farther apart than fm = min(fmax, target) needs no bound, so the bound is min(fm, B), with B the bound for
     * the geodesics no longer than fm: their region is only as wide as the valley, also for long pieces. The
     * bound with the curvatures of the whole ellipsoid comes first, b/a&sup2; &le; &kappa;<sub>n</sub> &le; a/b&sup2;
     * and |II(&#373;<sub>&perp;</sub>, &#373;)| &le; d/(2a); those of the region of the geodesics only if that stays
     * below the target.
     */
    static double plane(double[] u, int k, double[] x0, double[] x1, double dtheta, double[] y0, double[] y1,
                        double zlo, double zhi, double sag, double clo, double fmax, double a, double b,
                        double margin, double target, double[] est, double[] k3) {
        double h0 = u[k] * y0[0] + u[k + 1] * y0[1] + u[k + 2] * y0[2];
        double h1 = u[k] * y1[0] + u[k + 1] * y1[1] + u[k + 2] * y1[2];
        if (!(h0 * h1 > 0)) return 0;
        double sign = h0 > 0 ? 1 : -1, h = Math.min(Math.abs(h0), Math.abs(h1)) - margin;
        if (!(h > 0)) return 0;
        double fm = Math.min(fmax, target);
        if (h >= fm) return fm;
        double a2 = a * a, b2 = b * b, d = a2 / b2 - 1, kappa = a / b2;
        double s0 = sign * cosine(u, k, x0, a2, b2), s1 = sign * cosine(u, k, x1, a2, b2);
        // N . u = n(theta) . u is a sinusoid with |f''| = |f| <= 1: within dtheta^2/8 of the chord of its ends
        double slo = Math.min(s0, s1) - dtheta * dtheta / 8, shi = Math.max(s0, s1) + dtheta * dtheta / 8;
        double top = Math.max(Math.abs(slo), Math.abs(shi)) + 1e-12;
        double lb = Math.min(fm, bound(h, slo, shi, b / a2, kappa, d / (2 * a), fm, top));
        if (lb < target) {
            double rest = Math.max(0, fm - h), twist = d / (2 * a) * Math.sqrt(2 * fm * rest);
            double glo = slo - kappa * rest / 2 - twist, ghi = shi + kappa * fm + twist;
            double pad = sag + 0.5 * Math.sqrt(Math.max(0, fm * fm - Math.max(0, clo) * Math.max(0, clo)));
            curvatures(sign * u[k + 2], glo, ghi, zlo - pad, zhi + pad, a, d, k3);
            lb = Math.max(lb, Math.min(fm, bound(h, slo, shi, k3[0], k3[1], k3[2], fm, top)));
            if (est != null) {
                double far = Math.abs(s0) > Math.abs(s1) ? s0 : s1, mid = 0.5 * (k3[0] + k3[1]);
                est[0] = plane(h, far, far, mid, mid, 0);
            }
        } else if (est != null) {
            est[0] = lb;
        }
        return lb;
    }

    /**
     * The plane bound with the fixed point of its error: F &ge; R(F) = {@link #plane(double, double, double, double,
     * double, double)} with e(F) = (khi &minus; klo)(F &minus; h)/2 + s12 &radic;(2F(F &minus; h)), and R decreases.
     * So F is at least the fixed point F* &ge; h of R, which lies below R(h) &le; h / &radic;(1 &minus; M&sup2;),
     * with M = top + khi h at least m on [0, h] for e = 0; and so above R(min(fmax, h / &radic;(1 &minus; M&sup2;))).
     */
    private static double bound(double h, double slo, double shi, double klo, double khi, double s12, double fmax,
                                double top) {
        double m = top + khi * h;
        double upper = m < 1 ? Math.min(fmax, h / Math.sqrt(1 - m * m) * (1 + 1e-12)) : fmax;
        double r = Math.max(0, upper - h);
        return plane(h, slo, shi, klo, khi, (khi - klo) * r / 2 + s12 * Math.sqrt(2 * upper * r));
    }

    /**
     * The edges and isolated points of a geometry, each as an arc of normals from a to b (a point: a == b).
     */
    static final class Primitives {
        final List<NVector> from = new ArrayList<>(), to = new ArrayList<>();
        // the unit vector p of a, the unit vector q perpendicular to it towards b, the unit normal n of the arc's
        // plane, and the angle of the arc; a point, or an arc without a normal, has angle 0
        double[] p, q, n, theta;
        final BoxTree tree;

        Primitives(GeographicElements elements) {
            for (GeographicElements.Chain chain : elements.chains) {
                NVector[] vs = chain.vs;
                if (vs.length == 1) add(vs[0], vs[0]);
                for (int i = 0; i + 1 < vs.length; i++) add(vs[i], vs[i + 1]);
            }
            for (NVector point : elements.points) add(point, point);
            int n = from.size();
            p = new double[3 * n];
            q = new double[3 * n];
            this.n = new double[3 * n];
            theta = new double[n];
            double[] boxes = new double[6 * n];
            double[] normal = new double[3], error = new double[3];
            for (int i = 0; i < n; i++) {
                NVector a = from.get(i), b = to.get(i);
                double[] ua = BoxTree.unit(a);
                System.arraycopy(ua, 0, p, 3 * i, 3);
                if (a != b) {
                    // the plane from the exact vectors: for nearly antipodal a and b, the cross product of the
                    // rounded components would tilt it by up to u divided by the angle to the antipode
                    EllipsoidConstructions.accurateNormal(a, b, normal, error);
                    double nx = normal[0], ny = normal[1], nz = normal[2];
                    double nn = Math.sqrt(nx * nx + ny * ny + nz * nz);
                    if (nn > 0) {
                        theta[i] = Math.atan2(nn, a.getX() * b.getX() + a.getY() * b.getY() + a.getZ() * b.getZ());
                        nx /= nn;
                        ny /= nn;
                        nz /= nn;
                        this.n[3 * i] = nx;
                        this.n[3 * i + 1] = ny;
                        this.n[3 * i + 2] = nz;
                        q[3 * i] = ny * ua[2] - nz * ua[1];
                        q[3 * i + 1] = nz * ua[0] - nx * ua[2];
                        q[3 * i + 2] = nx * ua[1] - ny * ua[0];
                    }
                    BoxTree.edgeBox(a, b, boxes, 6 * i);
                } else {
                    BoxTree.pointBox(a, boxes, 6 * i);
                }
            }
            tree = new BoxTree(boxes);
        }

        private void add(NVector a, NVector b) {
            from.add(a);
            to.add(b);
        }

        /** The geocentric position on the ellipsoid (a&sup2;, b&sup2;) of the point at angle t along primitive i. */
        double[] ecef(int i, double t, double a2, double b2) {
            double x, y, z;
            if (t == 0 || t == theta[i]) {
                NVector w = t == 0 ? from.get(i) : to.get(i);
                x = w.getX();
                y = w.getY();
                z = w.getZ();
            } else {
                double c = Math.cos(t), s = Math.sin(t);
                x = c * p[3 * i] + s * q[3 * i];
                y = c * p[3 * i + 1] + s * q[3 * i + 1];
                z = c * p[3 * i + 2] + s * q[3 * i + 2];
            }
            double d = Math.sqrt(a2 * (x * x + y * y) + b2 * z * z);
            return new double[]{a2 * x / d, a2 * y / d, b2 * z / d};
        }

        /**
         * The velocity dX/dt of the geocentric position X = A n / &radic;(n &middot; A n), with A = diag(a&sup2;,
         * a&sup2;, b&sup2;) and n = cos t p + sin t q, at angle t along primitive i. It is 0 for a point.
         */
        double[] velocity(int i, double t, double a2, double b2) {
            double c = Math.cos(t), s = Math.sin(t);
            double x = c * p[3 * i] + s * q[3 * i], y = c * p[3 * i + 1] + s * q[3 * i + 1];
            double z = c * p[3 * i + 2] + s * q[3 * i + 2];
            double dx = -s * p[3 * i] + c * q[3 * i], dy = -s * p[3 * i + 1] + c * q[3 * i + 1];
            double dz = -s * p[3 * i + 2] + c * q[3 * i + 2];
            double nan = a2 * (x * x + y * y) + b2 * z * z, k = (a2 * (x * dx + y * dy) + b2 * z * dz) / nan;
            double r = Math.sqrt(nan);
            return new double[]{a2 * (dx - k * x) / r, a2 * (dy - k * y) / r, b2 * (dz - k * z) / r};
        }

        /** The longitude and latitude in degrees of the point at angle t along primitive i. */
        void position(int i, double t, double[] out) {
            NVector v = t == 0 ? from.get(i) : t == theta[i] ? to.get(i) : null;
            if (v != null) {
                out[0] = v.getLon();
                out[1] = v.getLat();
                return;
            }
            double c = Math.cos(t), s = Math.sin(t);
            double x = c * p[3 * i] + s * q[3 * i], y = c * p[3 * i + 1] + s * q[3 * i + 1];
            double z = c * p[3 * i + 2] + s * q[3 * i + 2];
            out[0] = NVector.toLongitude(x, y);
            out[1] = NVector.toLatitude(x, y, z);
        }
    }

    /**
     * A best-first search over pairs of nodes of the two trees, and below the pairs of primitives, over cells of
     * their parameter rectangle (spheroid), ordered by a lower bound of the distance.
     *
     * <p>A cell is the product of a piece of an arc of each geometry, parametrized by the angle &theta; along the arc
     * of normals. Its lower bound comes from one of two bounds, chosen by the length c of the chord (in space)
     * between its corners:</p>
     * <ul>
     *     <li>near (c &le; {@value #NEAR} m): the chord distance between the pieces is at least the distance between
     *     the segments joining their ends, minus their sagittas; the geodesic distance F exceeds the chord c by g =
     *     F &minus; c, which lies in [0, U(c) &minus; c] with U(c) = (2/&kappa;) asin(&kappa;c/2) (Schur), and
     *     varies slowly: |&nabla;g| &le; (F/c &minus; 1) + &kappa;&sup2;F&sup3;/(6c) per metre of motion of
     *     either end; and the height of one piece above the plane of the great ellipse of the other, which does not
     *     lose the sagittas ({@link GeographicDistance#plane(double, double, double, double, double, double)}). That
     *     bound is needed only up to the target, best &minus; &tau;: a pair farther apart needs none, so it is taken
     *     for the geodesics no longer than the target, whose region and curvatures are smaller;</li>
     *     <li>far: the geodesic distance and its gradient at the centre, and at the corners (see {@link #far}).</li>
     * </ul>
     * <p>For nearly parallel pieces, the corners of a cell may all lie off the valley of the distance, for instance
     * when a line is copied a little along itself; each corner of one piece projected on the other then gives a point
     * of the valley ({@link #project}). There the chord bound U(c) is offered, or, where it may exceed the distance by
     * more than &tau;/8, the geodesic distance itself.</p>
     *
     * <p>Pairs of nodes above the leaves more than {@value #LINKS} m apart, and pairs with a primitive more than
     * {@value #LEAF_LINKS} m apart, also get a bound from a link: a geodesic between a vertex of each node, and its
     * tangents ({@link #linkBound}). Their children try their parent's link before their own.</p>
     *
     * <p>Before the search, a first distance comes from vertices of each geometry to the nearest piece of the other
     * ({@link #dive}), so that from the start only pairs that may lie closer are queued: without it, the search would
     * queue every pair until it reaches a first pair of primitives, which a best-first search does only after the
     * upper levels. Pairs of primitives are bounded as they are pushed, and queued as cells.</p>
     */
    private static final class Search {

        /**
         * The chord length below which a cell uses the chord and plane bounds. Beyond about 20 km the normal curvature
         * changes too much along the geodesics for the plane bound, and the bounds of far cells do better.
         */
        static final double NEAR = 20000;
        /** The distance beyond which node pairs also get the chord bound of their boxes. */
        static final double NODES = 1000;
        /**
         * The distance beyond which pairs of nodes above the leaves also get the bound from a link. Its use costs a
         * geodesic, which pays off where it settles a part of the lines that do not face each other.
         */
        static final double LINKS = 10000;
        /**
         * The distance beyond which a primitive against a node, and a pair of primitives, also get the bound from a
         * link: within the near range the chord and plane bounds of the primitives settle their pairs without one.
         */
        static final double LEAF_LINKS = NEAR;
        /** A margin for the rounding of geocentric coordinates (about 6.4&middot;10<sup>6</sup> m). */
        static final double EPSILON = 1e-8;
        /**
         * The error of the azimuths of GeographicLib's {@code Inverse}, as the displacement in metres of the other end
         * (the azimuth times the reduced length): GeographicLib states 15 nm.
         */
        static final double AZIMUTH = 1e-7;

        final Frame frame;
        final boolean sphere;
        final Primitives a, b;
        /** metres per radian of the angle between normals, as a lower bound */
        final double scale;
        /** an upper bound of |dX/d&theta;|: the largest radius of curvature a&sup2;/b */
        final double rho;
        /** the largest normal curvature a/b&sup2;, which bounds the curvature of geodesics and great ellipses */
        final double kappa;
        /** an upper bound of the tangential part of d&sup2;X/d&theta;&sup2; */
        final double c1;
        /** the smallest normal curvature b/a&sup2;, which bounds the curvature of geodesics from below */
        final double kappaMin;
        /** &radic;K = 1/b, with K the largest Gaussian curvature, and &pi;/(2&radic;K) */
        final double sqrtK, reach;
        /** the squared eccentricity */
        final double e2;
        final double a2, b2;
        /** the semi-minor axis b */
        final double polar;
        final PriorityQueue<Entry> queue = new PriorityQueue<>();
        double best = Double.POSITIVE_INFINITY;
        boolean exact = true;           // whether best is a computed geodesic distance, or an upper bound
        int bi, bj;                     // the point of the best value
        double bta, btb;
        final double[] u = new double[2], v = new double[2];
        /** per level of the trees, boxes of the geocentric positions of the nodes (spheroid only) */
        final double[][] spaceA, spaceB;
        /** per primitive, the unit normal of the plane of its great ellipse; zero for a point (spheroid only) */
        final double[] planeA, planeB;
        /**
         * per item of the tree (in the order of level 0), the geocentric positions of the ends of the piece, and its
         * margin: the sagitta plus &epsilon; (spheroid only)
         */
        final double[] endsA, endsB, marginA, marginB;
        /** per level of the trees, the longest chord of a piece below each node (spheroid only) */
        final double[][] longestA, longestB;
        /** scratch for the link bounds: the smallest linear term and the largest chord of one node */
        private double linear, reachOf;
        /** scratch for the first distance: the smallest angle found, and its item */
        private double closestAngle;
        private int closestItem;
        /** set by the plane bounds: an estimate of the distance where the plane bound is taken */
        final double[] estimate = new double[1];
        /** scratch for the plane bounds */
        final double[] curvature = new double[3];

        Search(Frame frame, EarthModel model, Primitives a, Primitives b) {
            this.frame = frame;
            this.sphere = model == EarthModel.SPHERE;
            this.a = a;
            this.b = b;
            double ea = frame.a, eb = frame.a * (1 - frame.f);
            this.a2 = ea * ea;
            this.b2 = eb * eb;
            this.polar = eb;
            this.scale = sphere ? frame.sphereRadius : eb * eb / ea;
            this.rho = ea * ea / eb;
            this.kappa = ea / (eb * eb);
            double e2 = frame.f * (2 - frame.f);
            double d = (ea * ea - eb * eb) / (eb * eb);
            this.c1 = sphere ? 0 : Math.abs(ea * e2 / (2 * Math.sqrt(1 - e2)) * (1 + 2 * d + 3 * d * d / 4)
                    + ea * ea * (ea * ea - eb * eb) / (eb * eb * eb));
            this.kappaMin = eb / (ea * ea);
            this.sqrtK = 1 / eb;
            this.reach = Math.PI / 2 * eb * (1 - 1e-12);
            this.e2 = e2;
            this.endsA = sphere ? null : ends(a);
            this.endsB = sphere ? null : ends(b);
            this.marginA = sphere ? null : margins(a);
            this.marginB = sphere ? null : margins(b);
            this.spaceA = sphere ? null : spaceBoxes(a, endsA, marginA);
            this.spaceB = sphere ? null : spaceBoxes(b, endsB, marginB);
            this.longestA = sphere ? null : longest(a, endsA);
            this.longestB = sphere ? null : longest(b, endsB);
            this.planeA = sphere ? null : planes(a, a2, b2);
            this.planeB = sphere ? null : planes(b, a2, b2);
        }

        /**
         * Boxes of the geocentric positions of the nodes of the tree of the primitives, per level. A piece lies within
         * its sagitta of the segment between its ends.
         */
        private double[][] spaceBoxes(Primitives p, double[] ends, double[] margins) {
            BoxTree tree = p.tree;
            double[][] levels = new double[tree.height() + 1][];
            int n = tree.boxes(0).length / 6;
            double[] items = new double[6 * n];
            for (int k = 0; k < n; k++) {
                double pad = margins[k] + 1e-15 * Math.max(a2, b2) / frame.a;
                for (int d = 0; d < 3; d++) {
                    double x = ends[6 * k + d], y = ends[6 * k + 3 + d];
                    items[6 * k + d] = Math.min(x, y) - pad;
                    items[6 * k + 3 + d] = Math.max(x, y) + pad;
                }
            }
            levels[0] = items;
            for (int level = 1; level <= tree.height(); level++) {
                int count = tree.boxes(level).length / 6;
                double[] boxes = new double[6 * count];
                for (int k = 0; k < count; k++) {
                    for (int d = 0; d < 3; d++) {
                        boxes[6 * k + d] = Double.POSITIVE_INFINITY;
                        boxes[6 * k + 3 + d] = Double.NEGATIVE_INFINITY;
                    }
                    for (int c = tree.childFrom(level, k); c < tree.childTo(level, k); c++) {
                        for (int d = 0; d < 3; d++) {
                            boxes[6 * k + d] = Math.min(boxes[6 * k + d], levels[level - 1][6 * c + d]);
                            boxes[6 * k + 3 + d] = Math.max(boxes[6 * k + 3 + d], levels[level - 1][6 * c + 3 + d]);
                        }
                    }
                }
                levels[level] = boxes;
            }
            return levels;
        }

        // per item of the tree, the geocentric positions of the ends of its piece
        private double[] ends(Primitives p) {
            int n = p.theta.length;
            double[] ends = new double[6 * n];
            for (int k = 0; k < n; k++) {
                int i = p.tree.id(k);
                double t = p.theta[i];
                double[] x = p.ecef(i, 0, a2, b2), y = t == 0 ? x : p.ecef(i, t, a2, b2);
                System.arraycopy(x, 0, ends, 6 * k, 3);
                System.arraycopy(y, 0, ends, 6 * k + 3, 3);
            }
            return ends;
        }

        // per level of the tree, the longest chord of a piece below each node
        private static double[][] longest(Primitives p, double[] ends) {
            int h = p.tree.height();
            double[][] longest = new double[h + 1][];
            longest[0] = new double[p.theta.length];
            for (int k = 0; k < longest[0].length; k++) {
                double x = ends[6 * k + 3] - ends[6 * k], y = ends[6 * k + 4] - ends[6 * k + 1];
                double z = ends[6 * k + 5] - ends[6 * k + 2];
                longest[0][k] = Math.sqrt(x * x + y * y + z * z);
            }
            for (int l = 1; l <= h; l++) {
                longest[l] = new double[l == h ? 1 : p.tree.boxes(l).length / 6];
                for (int i = 0; i < longest[l].length; i++) {
                    for (int c = p.tree.childFrom(l, i); c < p.tree.childTo(l, i); c++) {
                        longest[l][i] = Math.max(longest[l][i], longest[l - 1][c]);
                    }
                }
            }
            return longest;
        }

        // per item of the tree, the sagitta of its piece plus the rounding margin
        private double[] margins(Primitives p) {
            int n = p.theta.length;
            double[] margins = new double[n];
            for (int k = 0; k < n; k++) margins[k] = sagitta(p.theta[p.tree.id(k)]) + EPSILON;
            return margins;
        }

        // the largest distance between points of two boxes
        private static double farthest(double[] p, int i, double[] q, int j) {
            double sum = 0;
            for (int d = 0; d < 3; d++) {
                double w = Math.max(p[i + 3 + d] - q[j + d], q[j + 3 + d] - p[i + d]);
                sum += w * w;
            }
            return Math.sqrt(sum);
        }

        double tolerance() {
            return sphere ? 0 : best == Double.POSITIVE_INFINITY ? TOLERANCE : Math.max(TOLERANCE, RELATIVE_TOLERANCE * best);
        }

        double run() {
            dive();
            push(a.tree.height(), 0, b.tree.height(), 0, null);
            while (!queue.isEmpty()) {
                Entry e = queue.poll();
                if (e.lb >= best - tolerance()) break;
                if (e instanceof Cell) {
                    Cell c = (Cell) e;
                    if (c.evaluated) split(c);
                    else offer(c);
                } else {
                    expand((NodePair) e);
                }
            }
            if (!exact) best = f(bi, bta, bj, btb);
            return best;
        }

        /** Queues a pair of nodes, unless its bound settles it; the link of the parent pair, if any, is inherited. */
        private void push(int la, int i, int lb, int j, Link inherited) {
            double chord = BoxTree.distance(a.tree.boxes(la), 6 * i, b.tree.boxes(lb), 6 * j);
            double bound = scale(a.tree.boxes(la), 6 * i, b.tree.boxes(lb), 6 * j) * 2 * Math.asin(Math.min(1, chord / 2));
            // the chord bound exceeds the bound from the normals by up to 0.7 % (b²/a against a on the equator); for
            // nearly parallel lines kilometres apart, that prunes many leaves, while closer it rarely pays off
            if (!sphere && bound > NODES && bound < best - tolerance()) {
                double[] p = spaceA[la], q = spaceB[lb];
                bound = Math.max(bound, chordBound(BoxTree.distance(p, 6 * i, q, 6 * j), farthest(p, 6 * i, q, 6 * j)));
            }
            if (inherited != null && bound < best - tolerance()) {
                bound = Math.max(bound, linkBound(inherited, la, i, lb, j));
            }
            if (bound >= best - tolerance()) return;
            if (la == 0 && lb == 0) {
                leaf(i, j);
                return;
            }
            // a link of its own; for a primitive against a node only where the chord bounds of the primitives cannot
            // tell pieces a node apart, as otherwise they settle the pairs of the node that do not face each other
            Link link = inherited;
            if (!sphere && (la + lb > 1 ? bound > LINKS
                    : bound > LEAF_LINKS && far(bound, Math.max(longestA[la][i], longestB[lb][j])))) {
                link = link(la, i, lb, j);
                bound = Math.max(bound, linkBound(link, la, i, lb, j));
                if (bound >= best - tolerance()) return;
            }
            queue.add(new NodePair(la, i, lb, j, bound, link));
        }

        /**
         * Whether the chord bound of two primitives at the chord c cannot tell pieces of length l from those a node
         * ({@value BoxTree#NODE_CAPACITY} pieces) further. The chord bound lies below the distance by up to about
         * (&kappa;&sup2; &minus; &kappa;<sub>min</sub>&sup2;)c&sup3;/24 (20 m at 1,000 km), while pieces m pieces
         * apart along two nearly parallel lines lie about (ml)&sup2;/(2c) further than the facing ones. Beyond, pairs
         * of primitives try a link before the plane bound, and a primitive against a node gets a link of its own.
         */
        private boolean far(double c, double l) {
            double c2 = c * c, m = BoxTree.NODE_CAPACITY * l;
            return (kappa * kappa - kappaMin * kappaMin) * c2 * c2 > 12 * m * m;
        }

        /**
         * Metres per radian of the angle between the normals, for points in two boxes of normals. Along a geodesic the
         * normal turns at most 1/M(&phi;) per metre, with M(&phi;) = b&sup2;/a / (1 &minus; e&sup2; sin&sup2;&phi;)<sup>3/2</sup>
         * the meridional radius of curvature, which increases with |&phi;|. A shortest geodesic between two points of
         * one open hemisphere stays in it: reflecting its part in the other hemisphere gives a path as long, with a
         * corner. Along it |&phi;| has no interior minimum: by Clairaut's relation, where the geodesic runs east or
         * west its parallel has the smallest radius, so |&phi;| is largest. So M at the smallest |z| of the two boxes
         * bounds the scale, and otherwise M(0) = b&sup2;/a.
         */
        private double scale(double[] p, int i, double[] q, int j) {
            return sphere ? scale : GeographicDistance.scale(p, i, q, j, scale, e2);
        }

        /**
         * A lower bound of the geodesic distance F between two points whose chord is at least c, if F is at most
         * fmax. A geodesic bends towards the inside of the convex surface with a curvature of at least
         * &kappa;<sub>min</sub> = b/a&sup2;, and the normal turns at most &kappa; per metre. So against the normal e
         * at its middle, the component of its tangent decreases at least k = &kappa;<sub>min</sub> cos(&kappa;F/2)
         * per metre. Write that component as sin &psi;: the chord is at most that of the planar curve with tangent
         * angle &psi;, whose curvature is at least k, and so at most (2/k) sin(kF/2). Hence F &ge; (2/k) asin(kc/2).
         */
        private double fromChord(double c, double fmax) {
            return sphere ? c : GeographicDistance.fromChord(c, fmax, kappa, kappaMin);
        }

        /** Whether the bound from the chord c can gain more than 1/1000 of the tolerance: at most &kappa;&sup2;c&sup3;/24. */
        private boolean curved(double c) {
            return !sphere && kappa * kappa * c * c * c > 0.024 * tolerance();
        }

        private double chordBound(double c, double far) {
            return GeographicDistance.chordBound(c, far, kappa, kappaMin);
        }

        // the largest chord between the corners of a cell, plus the margin
        private static double largest(double[] pa0, double[] pa1, double[] pb0, double[] pb1, double margin) {
            return Math.max(Math.max(chord(pa0, pb0), chord(pa0, pb1)), Math.max(chord(pa1, pb0), chord(pa1, pb1)))
                    + margin;
        }

        // pairs of primitives are not queued: the pair has a node above level 0
        private void expand(NodePair e) {
            if (e.la >= e.lv) {
                for (int c = a.tree.childFrom(e.la, e.i); c < a.tree.childTo(e.la, e.i); c++) {
                    push(e.la - 1, c, e.lv, e.j, e.link);
                }
            } else {
                for (int c = b.tree.childFrom(e.lv, e.j); c < b.tree.childTo(e.lv, e.j); c++) {
                    push(e.la, e.i, e.lv - 1, c, e.link);
                }
            }
        }

        /**
         * The link of two nodes: the geodesic between the first vertex of the middle item of each, with its length
         * F<sub>0</sub>, which is offered as the best distance, and the unit tangents T<sub>P</sub> and T<sub>Q</sub>
         * at its ends, both in the direction from a to b.
         */
        private Link link(int la, int i, int lb, int j) {
            int ia = a.tree.id((a.tree.itemFrom(la, i) + a.tree.itemTo(la, i)) / 2);
            int ib = b.tree.id((b.tree.itemFrom(lb, j) + b.tree.itemTo(lb, j)) / 2);
            a.position(ia, 0, u);
            b.position(ib, 0, v);
            GeodesicData g = frame.geodesic.Inverse(u[1], u[0], v[1], v[0], GeodesicMask.DISTANCE | GeodesicMask.AZIMUTH);
            update(g.s12, true, ia, 0, ib, 0);
            return new Link(g.s12, a.ecef(ia, 0, a2, b2), b.ecef(ib, 0, a2, b2), tangent(u, g.azi1), tangent(v, g.azi2));
        }

        /**
         * The bound of a pair of nodes from a link P<sub>0</sub>Q<sub>0</sub>, of length F<sub>0</sub>.
         * <p>
         * <b>Lemma.</b> Let P and Q lie at geodesic distances of at most r<sub>a</sub> from P<sub>0</sub> and
         * r<sub>b</sub> from Q<sub>0</sub>, with lo = F<sub>0</sub> &minus; r<sub>a</sub> &minus; r<sub>b</sub> &gt; 0
         * and hi = F<sub>0</sub> + r<sub>a</sub> + r<sub>b</sub> &le; &pi;b/2. Then
         * <p>
         * F(P, Q) &ge; F<sub>0</sub> &minus; &lang;T<sub>P</sub>, P &minus; P<sub>0</sub>&rang; +
         * &lang;T<sub>Q</sub>, Q &minus; Q<sub>0</sub>&rang; &minus; &frac12;k tan(k hi/2)(r<sub>a</sub>&sup2; +
         * r<sub>b</sub>&sup2;) &minus; &kappa;&sup2;(r<sub>a</sub>&sup3; + r<sub>b</sub>&sup3;)/6.
         * <ul>
         *     <li>Join P<sub>0</sub> to P and Q<sub>0</sub> to Q by shortest geodesics P(t), Q(t), t in [0, 1], of
         *     constant speeds d<sub>a</sub> &le; r<sub>a</sub> and d<sub>b</sub> &le; r<sub>b</sub>. By the triangle
         *     inequality, f(t) = F(P(t), Q(t)) lies in [lo, hi], where F is smooth (see {@link #expansion}).</li>
         *     <li>f&prime;(0) = &minus;&lang;T<sub>P</sub>, P&prime;(0)&rang; + &lang;T<sub>Q</sub>, Q&prime;(0)&rang;.
         *     f&Prime; is the index form of the Jacobi field whose ends are the normal components of P&prime; and
         *     Q&prime;, of at most d<sub>a</sub> and d<sub>b</sub>: the ends move along geodesics, without
         *     acceleration. By the comparison of {@link #expansion}, f&Prime; &ge; &minus;k tan(k hi/2)
         *     (d<sub>a</sub>&sup2; + d<sub>b</sub>&sup2;).</li>
         *     <li>In space, P &minus; P<sub>0</sub> = P&prime;(0) + &int;(1 &minus; t) P&Prime;(t) dt, and P&Prime; is
         *     d<sub>a</sub>&sup2; times the normal curvature, at most &kappa;, along the normal N of the surface. N
         *     turns at most &kappa; per metre, and is orthogonal to T<sub>P</sub> at P<sub>0</sub>: |&lang;T<sub>P</sub>,
         *     N(P(t))&rang;| &le; &kappa;t d<sub>a</sub>. So &lang;T<sub>P</sub>, P &minus; P<sub>0</sub>&rang; is
         *     within &kappa;&sup2;d<sub>a</sub>&sup3;/6 of &lang;T<sub>P</sub>, P&prime;(0)&rang;, and so for Q.</li>
         * </ul>
         * Over a node, each piece lies within its margin m of the segment between its ends: the linear terms are at
         * least their values at the ends less m, and the chords from P<sub>0</sub> at most the largest at the ends
         * plus m. With r = U(chord) (Schur, see {@link #upper}), the bound holds for every pair of points of the
         * nodes. The tangents have an error of at most {@link #AZIMUTH} &pi;/(2F<sub>0</sub>) (the reduced length is at
         * least 2F<sub>0</sub>/&pi;), which costs that times the chords.
         */
        double linkBound(Link x, int la, int i, int lb, int j) {
            side(endsA, marginA, a.tree.itemFrom(la, i), a.tree.itemTo(la, i), x.p0, x.tp, -1);
            double linearA = linear, chordA = reachOf;
            side(endsB, marginB, b.tree.itemFrom(lb, j), b.tree.itemTo(lb, j), x.q0, x.tq, 1);
            double linearB = linear, chordB = reachOf;
            return GeographicDistance.linkBound(x.f0, linearA, linearB, chordA, chordB, kappa, sqrtK, reach, EPSILON);
        }

        /**
         * Over the items from to to &minus; 1 of a tree with the ends and margins given: sets linear to the smallest
         * value of sign &lang;t, x &minus; o&rang; and reachOf to the largest distance |x &minus; o|, for the points x
         * of their pieces.
         */
        private void side(double[] ends, double[] margins, int from, int to, double[] o, double[] t, double sign) {
            double tx = sign * t[0], ty = sign * t[1], tz = sign * t[2], ox = o[0], oy = o[1], oz = o[2];
            double min = Double.POSITIVE_INFINITY, max = 0;
            for (int k = from; k < to; k++) {
                double m = margins[k];
                for (int e = 6 * k; e < 6 * k + 6; e += 3) {
                    double dx = ends[e] - ox, dy = ends[e + 1] - oy, dz = ends[e + 2] - oz;
                    double l = tx * dx + ty * dy + tz * dz - m, r = Math.sqrt(dx * dx + dy * dy + dz * dz) + m;
                    if (l < min) min = l;
                    if (r > max) max = r;
                }
            }
            linear = min;
            reachOf = max;
        }

        /**
         * A pair of primitives, at positions ka and kb of the trees: on the sphere its distance; on the spheroid a cell
         * of the whole pieces, queued with the chord and plane bounds, and with the bound of a link beyond the near
         * range, which comes first where the chord bound cannot tell the pieces apart ({@link #far}).
         */
        private void leaf(int ka, int kb) {
            int i = a.tree.id(ka), j = b.tree.id(kb);
            if (sphere) {
                double d = frame.sphereRadius * angle(i, j);
                if (d < best) best = d;
                return;
            }
            double ta = a.theta[i], tb = b.theta[j];
            double[] pa0 = end(endsA, ka, 0), pa1 = ta == 0 ? pa0 : end(endsA, ka, 1);
            double[] pb0 = end(endsB, kb, 0), pb1 = tb == 0 ? pb0 : end(endsB, kb, 1);
            double margin = sagitta(ta) + sagitta(tb) + EPSILON;
            double clo = segmentLowerBound(pa0, pa1, pb0, pb1) - margin, max = largest(pa0, pa1, pb0, pb1, margin);
            double lb = Math.max(0, curved(clo) ? fromChord(clo, upper(max)) : clo);
            if (lb >= best - tolerance()) return;
            boolean far = lb > LEAF_LINKS && far(lb, Math.max(chord(pa0, pa1), chord(pb0, pb1)));
            if (far) {
                lb = Math.max(lb, linkBound(link(0, ka, 0, kb), 0, ka, 0, kb));
                if (lb >= best - tolerance()) return;
            }
            Cell c = new Cell(i, j, 0, ta, 0, tb, pa0, pa1, pb0, pb1, null, null, null, null, null, 0);
            c.lb = Math.max(lb, plane(c, clo, max, null));
            if (!far && c.lb > LEAF_LINKS && c.lb < best - tolerance()) {
                c.lb = Math.max(c.lb, linkBound(link(0, ka, 0, kb), 0, ka, 0, kb));
            }
            // queued with these bounds, evaluated when it comes first
            c.evaluated = false;
            if (c.lb < best - tolerance()) queue.add(c);
        }

        // the geocentric position of an end (0 or 1) of the piece at position k of a tree
        private static double[] end(double[] ends, int k, int which) {
            int o = 6 * k + 3 * which;
            return new double[]{ends[o], ends[o + 1], ends[o + 2]};
        }

        /**
         * A first distance, from vertices of each geometry to the nearest piece of the other: the first vertex of the
         * middle item below each child of the root. The nearest piece is found by the angle between normals, a
         * branch-and-bound over the tree of the other geometry; on the spheroid the distance is the geodesic distance
         * from the vertex to the nearest point of that piece. Any distance between points of the two geometries is
         * an upper bound of the minimum, so the choice of the points affects only the time.
         */
        private void dive() {
            double angle = Double.POSITIVE_INFINITY;
            int side = -1, at = -1;
            for (int s = 0; s < 2; s++) {
                Primitives p = s == 0 ? a : b;
                int h = p.tree.height(), from = h == 0 ? 0 : p.tree.childFrom(h, 0), to = h == 0 ? 1 : p.tree.childTo(h, 0);
                for (int c = from; c < to; c++) {
                    int k = h == 0 ? 0 : (p.tree.itemFrom(h - 1, c) + p.tree.itemTo(h - 1, c)) / 2;
                    double x = closestTo(s, k);
                    if (x < angle) {
                        angle = x;
                        side = s;
                        at = k;
                    }
                }
            }
            if (side < 0) return;
            closestTo(side, at);
            boolean fromA = side == 0;
            int bi = fromA ? a.tree.id(at) : closestItem, bj = fromA ? closestItem : b.tree.id(at);
            if (sphere) {
                double d = frame.sphereRadius * angle(bi, bj);
                if (d < best) best = d;
            } else if (fromA) {
                double t = b.theta[bj] > 0 ? nearest(b, bj, b.theta[bj] / 2, a.ecef(bi, 0, a2, b2)) : 0;
                update(f(bi, 0, bj, t), true, bi, 0, bj, t);
            } else {
                double t = a.theta[bi] > 0 ? nearest(a, bi, a.theta[bi] / 2, b.ecef(bj, 0, a2, b2)) : 0;
                update(f(bi, t, bj, 0), true, bi, t, bj, 0);
            }
        }

        // the angle from the first vertex of the item at position k of one side (0: a) to the closest item of the other
        private double closestTo(int side, int k) {
            Primitives p = side == 0 ? a : b, q = side == 0 ? b : a;
            NVector v = p.from.get(p.tree.id(k));
            double[] x = BoxTree.unit(v);
            closestAngle = Double.POSITIVE_INFINITY;
            closestItem = -1;
            closest(new double[]{x[0], x[1], x[2], x[0], x[1], x[2]}, v, q, q.tree.height(), 0);
            return closestAngle;
        }

        // the item of q closest to the position v (box: v as a box), by the angle between normals, below a node
        private void closest(double[] box, NVector v, Primitives q, int level, int node) {
            if (level == 0) {
                int id = q.tree.id(node);
                double x = pointArc(v, q, id);
                if (x < closestAngle) {
                    closestAngle = x;
                    closestItem = id;
                }
                return;
            }
            int from = q.tree.childFrom(level, node), m = q.tree.childTo(level, node) - from;
            double[] boxes = q.tree.boxes(level - 1), d = new double[m];
            for (int c = 0; c < m; c++) d[c] = BoxTree.distance(box, 0, boxes, 6 * (from + c));
            // the children by their distance, while they may hold a nearer item
            for (int r = 0; r < m; r++) {
                int c = -1;
                for (int x = 0; x < m; x++) if (d[x] >= 0 && (c < 0 || d[x] < d[c])) c = x;
                if (2 * Math.asin(Math.min(1, d[c] / 2)) >= closestAngle) return;
                d[c] = -1;
                closest(box, v, q, level - 1, from + c);
            }
        }

        private void split(Cell c) {
            double da = c.a1 - c.a0, db = c.b1 - c.b0;
            if (da >= db) {
                double m = 0.5 * (c.a0 + c.a1);
                if (m <= c.a0 || m >= c.a1) return;
                double[] pm = a.ecef(c.i, m, a2, b2);
                Corner m0 = c.c00 == null ? null : new Corner(), m1 = c.b1 == c.b0 || m0 == null ? m0 : new Corner();
                offer(new Cell(c.i, c.j, c.a0, m, c.b0, c.b1, c.pa0, pm, c.pb0, c.pb1,
                        c.c00, c.c01, m0, m1, c.ref, c.lb));
                offer(new Cell(c.i, c.j, m, c.a1, c.b0, c.b1, pm, c.pa1, c.pb0, c.pb1,
                        m0, m1, c.c10, c.c11, c.ref, c.lb));
            } else {
                double m = 0.5 * (c.b0 + c.b1);
                if (m <= c.b0 || m >= c.b1) return;
                double[] pm = b.ecef(c.j, m, a2, b2);
                Corner m0 = c.c00 == null ? null : new Corner(), m1 = c.a1 == c.a0 || m0 == null ? m0 : new Corner();
                offer(new Cell(c.i, c.j, c.a0, c.a1, c.b0, m, c.pa0, c.pa1, c.pb0, pm,
                        c.c00, m0, c.c10, m1, c.ref, c.lb));
                offer(new Cell(c.i, c.j, c.a0, c.a1, m, c.b1, c.pa0, c.pa1, pm, c.pb1,
                        m0, c.c01, m1, c.c11, c.ref, c.lb));
            }
        }

        private void offer(Cell c) {
            double[] chords = {chord(c.pa0, c.pb0), chord(c.pa0, c.pb1), chord(c.pa1, c.pb0), chord(c.pa1, c.pb1)};
            double min = Math.min(Math.min(chords[0], chords[1]), Math.min(chords[2], chords[3]));
            if (min <= NEAR) near(c, chords);
            else far(c);
            c.evaluated = true;
            if (c.lb < best - tolerance() && (c.a1 > c.a0 || c.b1 > c.b0)) queue.add(c);
        }

        /**
         * The chord bound. With s, t the parameters of the segments P = pa0 + s(pa1 &minus; pa0) and Q = pb0 +
         * t(pb1 &minus; pb0), the squared distance is convex in (s, t), so it is at least its value plus the linear
         * term of its gradient at any (s, t), minimized over the unit square. The pieces lie within their sagittas
         * &kappa;L&sup2;/8 of the segments (a planar curve of curvature at most &kappa; and length L).
         */
        private void near(Cell c, double[] chords) {
            double ra = sagitta(c.a1 - c.a0), rb = sagitta(c.b1 - c.b0);
            double lbc = Math.max(0, segmentLowerBound(c.pa0, c.pa1, c.pb0, c.pb1) - ra - rb - EPSILON);
            double max = Math.max(Math.max(chords[0], chords[1]), Math.max(chords[2], chords[3])) + ra + rb + EPSILON;
            double ghi = upper(max) - max, glo = 0;
            Reference ref = c.ref;
            double tol = tolerance();
            double valley = Double.POSITIVE_INFINITY;   // an estimate of the smallest distance, from the plane bound
            if (c.lb < best - tol) {
                double pl = plane(c, lbc, max, estimate);
                c.lb = Math.max(c.lb, pl);
                if (pl > 0) valley = estimate[0] + 6 * EPSILON;
            }
            if (ref != null) {
                double ext = rho * (Math.max(Math.abs(c.a0 - ref.ta), Math.abs(c.a1 - ref.ta))
                        + Math.max(Math.abs(c.b0 - ref.tb), Math.abs(c.b1 - ref.tb)));
                glo = Math.max(glo, ref.g - ref.slope * ext - EPSILON);
                ghi = Math.min(ghi, ref.g + ref.slope * ext + EPSILON);
            }
            if (Math.max(c.lb, lbc + glo) < best - tol && ghi - glo > tol / 4) {
                // a new reference at the centre
                double ta = 0.5 * (c.a0 + c.a1), tb = 0.5 * (c.b0 + c.b1);
                double fc = f(c.i, ta, c.j, tb);
                update(fc, true, c.i, ta, c.j, tb);
                double g = fc - chord(a.ecef(c.i, ta, a2, b2), b.ecef(c.j, tb, a2, b2));
                double fmax = upper(max);   // F <= U(c), and both terms of the slope increase with c
                ref = new Reference(ta, tb, g,
                        Math.max(0, fmax / max - 1) + kappa * kappa * fmax * fmax * fmax / (6 * max));
                double ext = rho * 0.5 * (c.a1 - c.a0 + c.b1 - c.b0);
                glo = Math.max(0, g - ref.slope * ext - EPSILON);
                ghi = Math.min(upper(max) - max, g + ref.slope * ext + EPSILON);
                c.ref = ref;
            }
            c.lb = Math.max(c.lb, lbc + glo);
            if (curved(lbc) && c.lb < best - tol) c.lb = Math.max(c.lb, fromChord(lbc, upper(max)));
            update(chords[0] + ghi, false, c.i, c.a0, c.j, c.b0);
            update(chords[1] + ghi, false, c.i, c.a0, c.j, c.b1);
            update(chords[2] + ghi, false, c.i, c.a1, c.j, c.b0);
            update(chords[3] + ghi, false, c.i, c.a1, c.j, c.b1);
            // nearly parallel pieces: the corners may all lie off the valley of the distance. Projected already where
            // the valley may lie τ/2 below best: a best just within τ of the minimum would leave the bounds no room
            if (valley + tol / 2 < best && c.lb < best - tol) project(c);
        }

        /**
         * Upper bounds from points of the valley: each corner of one piece and the nearest point to it of the edge of
         * the other, found with Gauss&ndash;Newton steps from the corner's parameter. The foot of a corner may lie
         * beyond the other piece, so all corners are projected.
         */
        private void project(Cell c) {
            if (a.theta[c.i] > 0) {
                double s = nearest(a, c.i, c.a0, c.pb0);
                valley(chord(a.ecef(c.i, s, a2, b2), c.pb0), c.i, s, c.j, c.b0);
                if (c.b1 > c.b0) {
                    s = nearest(a, c.i, c.a1, c.pb1);
                    valley(chord(a.ecef(c.i, s, a2, b2), c.pb1), c.i, s, c.j, c.b1);
                }
            }
            if (b.theta[c.j] > 0) {
                double t = nearest(b, c.j, c.b0, c.pa0);
                valley(chord(c.pa0, b.ecef(c.j, t, a2, b2)), c.i, c.a0, c.j, t);
                if (c.a1 > c.a0) {
                    t = nearest(b, c.j, c.b1, c.pa1);
                    valley(chord(c.pa1, b.ecef(c.j, t, a2, b2)), c.i, c.a1, c.j, t);
                }
            }
        }

        /**
         * Offers U(c) for a pair of points at the chord c, or their geodesic distance where U(c) may exceed it by
         * more than an eighth of the tolerance: U(c) &minus; c &asymp; &kappa;&sup2;c&sup3;/24, while the distance
         * exceeds the chord by at least about &kappa;<sub>min</sub>&sup2;c&sup3;/24.
         */
        private void valley(double c, int i, double ta, int j, double tb) {
            if (!(c < best)) return;
            double up = upper(c);
            if ((kappa * kappa - kappaMin * kappaMin) * c * c * c / 24 > tolerance() / 8) {
                update(f(i, ta, j, tb), true, i, ta, j, tb);
            } else {
                update(up, false, i, ta, j, tb);
            }
        }

        // the parameter of the point of edge i of p nearest to y, from t
        private double nearest(Primitives p, int i, double t, double[] y) {
            for (int step = 0; step < 3; step++) {
                double[] x = p.ecef(i, t, a2, b2), v = p.velocity(i, t, a2, b2);
                double vv = v[0] * v[0] + v[1] * v[1] + v[2] * v[2];
                double dt = ((y[0] - x[0]) * v[0] + (y[1] - x[1]) * v[1] + (y[2] - x[2]) * v[2]) / vv;
                double next = Math.max(0, Math.min(p.theta[i], t + dt));
                if (next == t) break;
                t = next;
                if (Math.abs(dt) * rho < 1e-9) break;
            }
            return t;
        }

        /**
         * The plane bound of a cell ({@link GeographicDistance#plane(double, double, double, double, double, double)}): the larger of
         * the bounds from the plane of each piece that is part of an edge, for the points of the other piece. The
         * margin 3&epsilon; of the heights covers the rounding of the positions and of the normals of the planes.
         */
        private double plane(Cell c, double clo, double max, double[] est) {
            double lb = 0, fmax = upper(max), tol = best - tolerance();
            double zlo = Math.min(Math.min(c.pa0[2], c.pa1[2]), Math.min(c.pb0[2], c.pb1[2]));
            double zhi = Math.max(Math.max(c.pa0[2], c.pa1[2]), Math.max(c.pb0[2], c.pb1[2]));
            double sag = sagitta(c.a1 - c.a0) + sagitta(c.b1 - c.b0) + EPSILON;
            if (est != null) est[0] = Double.POSITIVE_INFINITY;
            if (a.theta[c.i] > 0) {
                lb = GeographicDistance.plane(planeA, 3 * c.i, c.pa0, c.pa1, c.a1 - c.a0, c.pb0, c.pb1, zlo, zhi, sag, clo,
                        fmax, frame.a, polar, 3 * EPSILON, tol, est, curvature);
                if (lb >= tol) return lb;
            }
            if (b.theta[c.j] > 0) {
                double e = est == null ? 0 : est[0];
                double lbB = GeographicDistance.plane(planeB, 3 * c.j, c.pb0, c.pb1, c.b1 - c.b0, c.pa0, c.pa1, zlo, zhi,
                        sag, clo, fmax, frame.a, polar, 3 * EPSILON, tol, est, curvature);
                if (lbB > lb) lb = lbB;
                else if (est != null) est[0] = e;
            }
            return lb;
        }

        /**
         * The geodesic bounds of a far cell. With F the distance as a function of the angles along the two arcs, x
         * the point of the cell, and h<sub>a</sub>, h<sub>b</sub> its half-widths:
         * <ul>
         *     <li>chord: F &ge; {@link #fromChord} of the smallest chord between the pieces;</li>
         *     <li>Lipschitz: F &ge; F(x<sub>0</sub>) &minus; &rho;|x &minus; x<sub>0</sub>|<sub>1</sub>, from the
         *     centre and from the corners;</li>
         *     <li>second order: along a segment of the cell the second derivative of F is bounded below by a quadratic
         *     form, so F &ge; F(x<sub>0</sub>) + &nabla;F(x<sub>0</sub>) &middot; (x &minus; x<sub>0</sub>) + a
         *     quadratic, from the centre and from each corner ({@link #expansion});</li>
         *     <li>semi-concavity: F &minus; &frac12;&lambda;|x &minus; centre|&sup2; is concave, with &lambda; =
         *     2&rho;&sup2;/s<sub>lo</sub> + C, so F &ge; min<sub>corners</sub> F &minus; &frac12;&lambda;
         *     (h<sub>a</sub>&sup2; + h<sub>b</sub>&sup2;).</li>
         * </ul>
         * The chord comes first, then the centre; the corners, which the subcells share, only if those do not settle
         * the cell.
         */
        private void far(Cell c) {
            double ha = 0.5 * (c.a1 - c.a0), hb = 0.5 * (c.b1 - c.b0);
            double margin = sagitta(2 * ha) + sagitta(2 * hb) + EPSILON;
            double fmax = upper(largest(c.pa0, c.pa1, c.pb0, c.pb1, margin));
            double lbc = segmentLowerBound(c.pa0, c.pa1, c.pb0, c.pb1) - margin;
            if (curved(lbc)) lbc = fromChord(lbc, fmax);
            if (Math.max(c.lb, lbc) >= best - tolerance()) {
                c.lb = Math.max(c.lb, lbc);
                return;
            }
            Corner m = new Corner();
            evaluate(m, c.i, 0.5 * (c.a0 + c.a1), c.j, 0.5 * (c.b0 + c.b1));
            double spread = rho * (ha + hb);
            double lb = Math.max(Math.max(c.lb, lbc), m.f - spread);
            double lo = lb, hi = Math.min(fmax, m.f + spread);
            lb = Math.max(lb, expansion(m, -1, -1, ha, hb, lo, hi) - EPSILON);
            if (lb >= best - tolerance()) {
                c.lb = lb;
                return;
            }
            corners(c);
            evaluate(c.c00, c.i, c.a0, c.j, c.b0);
            evaluate(c.c01, c.i, c.a0, c.j, c.b1);
            evaluate(c.c10, c.i, c.a1, c.j, c.b0);
            evaluate(c.c11, c.i, c.a1, c.j, c.b1);
            double min = Math.min(Math.min(c.c00.f, c.c01.f), Math.min(c.c10.f, c.c11.f));
            double lip = min - spread;
            lb = Math.max(lb, lip);
            if (lip > 0) lb = Math.max(lb, min - 0.5 * (2 * rho * rho / lip + c1) * (ha * ha + hb * hb));
            double corners = Math.max(Math.max(expansion(c.c00, 1, 1, ha, hb, lo, hi), expansion(c.c01, 1, 0, ha, hb, lo, hi)),
                    Math.max(expansion(c.c10, 0, 1, ha, hb, lo, hi), expansion(c.c11, 0, 0, ha, hb, lo, hi)));
            lb = Math.max(lb, corners - EPSILON);
            c.lb = lb;
        }

        /**
         * The second-order lower bound of F over a cell, from the point k: the corner given by (0 = lower end, 1 =
         * upper end) for each angle, or the centre for &minus;1. It needs lo &gt; 0 and hi &le; &pi;/(2&radic;K) for
         * the bounds lo &le; F &le; hi on the cell. There F is smooth: a geodesic shorter than the injectivity radius,
         * at least &pi;/&radic;K (Klingenberg), is the unique shortest one and has no conjugate points.
         * <p>
         * Along a segment of the cell with direction &delta;, the second derivative of F is the index form of the
         * Jacobi field whose ends are the normal components j<sub>0</sub> = &alpha;&delta;<sub>a</sub>,
         * j<sub>1</sub> = &beta;&delta;<sub>b</sub> of the velocities of the ends, plus the tangential components
         * of their covariant accelerations, at most C|&delta;|&sup2;. With the Gaussian curvature at most K = k&sup2;,
         * the index form is at least that of the Jacobi field with the same ends on the sphere of curvature K:
         * (k / sin ks) ((j<sub>0</sub> &minus; j<sub>1</sub>)&sup2; &minus; (1 &minus; cos ks)(j<sub>0</sub>&sup2; +
         * j<sub>1</sub>&sup2;)). Over the cell &alpha; and &beta; stay within E<sub>a</sub>, E<sub>b</sub> of their
         * values at k, so with (x + y)&sup2; &ge; x&sup2;/2 &minus; y&sup2;:
         * <p>
         * F&Prime; &ge; (&alpha;<sub>k</sub>&delta;<sub>a</sub> &minus; &beta;<sub>k</sub>&delta;<sub>b</sub>)&sup2; /
         * (2 hi) &minus; &mu;|&delta;|&sup2;, with &mu; = &rho;&sup2;k tan(k hi/2) + C + (E<sub>a</sub>&sup2; +
         * E<sub>b</sub>&sup2;) &pi;/(2 lo),
         * <p>
         * using 1/s &le; k / sin ks &le; &pi;/(2s). Integrating twice from k bounds F below by a quadratic, which is
         * minimized over each quadrant of the cell around k.
         * <ul>
         *     <li>&alpha; = &lang;X<sub>a</sub>&prime;, &nu;<sub>P</sub>&rang; changes by the tangential acceleration
         *     of the parametrization and by the turn of the geodesic at P. That turn is j&prime;(0) = (j<sub>1</sub>
         *     &minus; j<sub>0</sub>z(s)) / m(s), with |z| &le; 1 and the reduced length m(s) &ge; sin(ks)/k &ge;
         *     2s/&pi;. So E<sub>a</sub> = C r<sub>a</sub> + &rho;&sup2;&pi;/(2 lo) (r<sub>a</sub> + r<sub>b</sub>), with
         *     r the largest change of the angles from k; and similarly E<sub>b</sub>.</li>
         *     <li>The azimuths have an error of at most {@link #AZIMUTH} over the reduced length, so the gradient and
         *     &alpha;, &beta; have an error of at most &rho; &middot; {@link #AZIMUTH} &pi;/(2s).</li>
         * </ul>
         */
        private double expansion(Corner k, int sa, int sb, double ha, double hb, double lo, double hi) {
            if (!(k.f > 0) || !(k.f <= reach) || !(lo > 0) || !(hi <= reach)) return Double.NEGATIVE_INFINITY;
            double error = rho * (AZIMUTH * Math.PI / 2 / k.f + 1e-13);
            double ra = sa < 0 ? ha : 2 * ha, rb = sb < 0 ? hb : 2 * hb;
            double turn = rho * rho * Math.PI / (2 * lo);
            double ea = c1 * ra + turn * (ra + rb) + error, eb = c1 * rb + turn * (ra + rb) + error;
            double mu = (rho * rho * sqrtK * Math.tan(sqrtK * hi / 2) + c1 + (ea * ea + eb * eb) * Math.PI / (2 * lo))
                    * (1 + 1e-12);
            double p = 0.5 / hi * (1 - 1e-12);
            double min = Double.POSITIVE_INFINITY;
            for (int qa = -1; qa <= 1; qa += 2) {
                if (sa >= 0 && qa != (sa == 1 ? 1 : -1)) continue;
                for (int qb = -1; qb <= 1; qb += 2) {
                    if (sb >= 0 && qb != (sb == 1 ? 1 : -1)) continue;
                    min = Math.min(min, quadrant(qa * k.ga - error, qb * k.gb - error, qa * k.na, qb * k.nb, p, mu,
                            ra, rb));
                }
            }
            return (k.f + min) * (1 - 1e-12);
        }

        /**
         * The smallest value over [0, ra] &times; [0, rb] of pa u + pb w + &frac12;p(A u &minus; B w)&sup2; &minus;
         * &frac12;&mu;(u&sup2; + w&sup2;). Its Hessian has the eigenvalue &minus;&mu; &lt; 0, so the smallest value
         * is on an edge of the rectangle.
         */
        private static double quadrant(double pa, double pb, double A, double B, double p, double mu, double ra,
                                       double rb) {
            double caa = p * A * A - mu, cbb = p * B * B - mu, cab = -p * A * B;
            double atU = pa * ra + 0.5 * caa * ra * ra, atW = pb * rb + 0.5 * cbb * rb * rb;
            double m = Math.min(along(0, pb, cbb, rb), along(atU, pb + cab * ra, cbb, rb));
            return Math.min(m, Math.min(along(0, pa, caa, ra), along(atW, pa + cab * rb, caa, ra)));
        }

        // the smallest value of c0 + c1 t + c2 t^2 / 2 over [0, r]
        private static double along(double c0, double c1, double c2, double r) {
            double m = Math.min(c0, c0 + c1 * r + 0.5 * c2 * r * r);
            if (c2 > 0) {
                double t = -c1 / c2;
                if (t > 0 && t < r) m = Math.min(m, c0 + c1 * t + 0.5 * c2 * t * t);
            }
            return m;
        }

        /**
         * Gives the cell its corners, unless it has them: only far cells use them, and share them with their
         * subcells. The corners of a piece that is a point coincide.
         */
        private static Cell corners(Cell c) {
            if (c.c00 == null) {
                c.c00 = new Corner();
                c.c01 = c.b1 == c.b0 ? c.c00 : new Corner();
                c.c10 = c.a1 == c.a0 ? c.c00 : new Corner();
                c.c11 = c.a1 == c.a0 ? c.c01 : c.b1 == c.b0 ? c.c10 : new Corner();
            }
            return c;
        }

        /** Evaluates F and its gradient at the point, unless known, and offers F as the best value. */
        private void evaluate(Corner k, int i, double ta, int j, double tb) {
            if (!Double.isNaN(k.f)) return;
            a.position(i, ta, u);
            b.position(j, tb, v);
            GeodesicData g = frame.geodesic.Inverse(u[1], u[0], v[1], v[0], GeodesicMask.DISTANCE | GeodesicMask.AZIMUTH);
            k.f = g.s12;
            // dF = -<T_P, dP> + <T_Q, dQ>, with T_P, T_Q the unit tangents of the geodesic at its ends
            double[] va = a.velocity(i, ta, a2, b2), vb = b.velocity(j, tb, a2, b2);
            k.ga = -dot(tangent(u, g.azi1), va);
            k.gb = dot(tangent(v, g.azi2), vb);
            // the normal nu = N x T of the geodesic, parallel along it, at the azimuth minus 90 degrees
            k.na = dot(tangent(u, g.azi1 - 90), va);
            k.nb = dot(tangent(v, g.azi2 - 90), vb);
            update(k.f, true, i, ta, j, tb);
        }

        private static double dot(double[] x, double[] y) {
            return x[0] * y[0] + x[1] * y[1] + x[2] * y[2];
        }

        private void update(double value, boolean isExact, int i, double ta, int j, double tb) {
            if (value < best) {
                best = value;
                exact = isExact;
                bi = i;
                bta = ta;
                bj = j;
                btb = tb;
            }
        }

        /** U(c) = (2/&kappa;) asin(&kappa;c/2): the longest curve of curvature at most &kappa; with chord c. */
        private double upper(double c) {
            return GeographicDistance.upper(c, kappa);
        }

        private double sagitta(double dt) {
            double l = rho * dt;
            return kappa * l * l / 8;
        }

        private double f(int i, double ta, int j, double tb) {
            a.position(i, ta, u);
            b.position(j, tb, v);
            return frame.geodesic.Inverse(u[1], u[0], v[1], v[0], GeodesicMask.DISTANCE).s12;
        }

        private static double chord(double[] p, double[] q) {
            double dx = q[0] - p[0], dy = q[1] - p[1], dz = q[2] - p[2];
            return Math.sqrt(dx * dx + dy * dy + dz * dz);
        }

        /** A lower bound of the distance between segments p0p1 and q0q1. */
        static double segmentLowerBound(double[] p0, double[] p1, double[] q0, double[] q1) {
            double d1x = p1[0] - p0[0], d1y = p1[1] - p0[1], d1z = p1[2] - p0[2];
            double d2x = q1[0] - q0[0], d2y = q1[1] - q0[1], d2z = q1[2] - q0[2];
            double rx = p0[0] - q0[0], ry = p0[1] - q0[1], rz = p0[2] - q0[2];
            double aa = d1x * d1x + d1y * d1y + d1z * d1z, ee = d2x * d2x + d2y * d2y + d2z * d2z;
            double bb = d1x * d2x + d1y * d2y + d1z * d2z;
            double cc = d1x * rx + d1y * ry + d1z * rz, ff = d2x * rx + d2y * ry + d2z * rz;
            // an approximate minimizer of |r + s d1 - t d2|^2 on the unit square
            double s = 0, t = 0;
            if (aa > 0 && ee > 0) {
                double den = aa * ee - bb * bb;
                s = den > 0 ? clamp((bb * ff - cc * ee) / den) : 0;
                t = (bb * s + ff) / ee;
                if (t < 0) {
                    t = 0;
                    s = clamp(-cc / aa);
                } else if (t > 1) {
                    t = 1;
                    s = clamp((bb - cc) / aa);
                }
            } else if (aa > 0) {
                s = clamp(-cc / aa);
            } else if (ee > 0) {
                t = clamp(ff / ee);
            }
            double wx = rx + s * d1x - t * d2x, wy = ry + s * d1y - t * d2y, wz = rz + s * d1z - t * d2z;
            double w2 = wx * wx + wy * wy + wz * wz;
            double gs = 2 * (wx * d1x + wy * d1y + wz * d1z), gt = -2 * (wx * d2x + wy * d2y + wz * d2z);
            double lb2 = w2 + Math.min(0, Math.min(-gs * s, gs * (1 - s))) + Math.min(0, Math.min(-gt * t, gt * (1 - t)));
            double w = Math.sqrt(w2);
            lb2 -= 16 * 0x1p-53 * (w2 + w * (Math.sqrt(aa) + Math.sqrt(ee)));
            return Math.sqrt(Math.max(0, lb2));
        }

        private static double clamp(double x) {
            return x < 0 ? 0 : x > 1 ? 1 : x;
        }

        // ---- the sphere: closed forms on unit vectors -------------------------------------------------------

        private double angle(int i, int j) {
            NVector pi = a.from.get(i), qi = a.to.get(i), pj = b.from.get(j), qj = b.to.get(j);
            // a point, or an arc without a normal, by its ends
            if (b.theta[j] == 0) {
                return qj == pj ? pointArc(pj, a, i) : Math.min(pointArc(pj, a, i), pointArc(qj, a, i));
            }
            if (a.theta[i] == 0) {
                return qi == pi ? pointArc(pi, b, j) : Math.min(pointArc(pi, b, j), pointArc(qi, b, j));
            }
            return Math.min(Math.min(pointArc(pi, b, j), pointArc(qi, b, j)),
                    Math.min(pointArc(pj, a, i), pointArc(qj, a, i)));
        }

        /**
         * The angle between the normals of two positions: atan2(|v &times; (w &minus; v)|, v &middot; w), whose
         * arguments both scale with |v| |w|. Its error is a few u in absolute terms, as that of the normals: their
         * components are rounded to doubles, which moves a position by up to 0.7 nm.
         */
        private static double angle(NVector v, NVector w) {
            double vx = v.getX(), vy = v.getY(), vz = v.getZ();
            double dx = w.getX() - vx, dy = w.getY() - vy, dz = w.getZ() - vz;
            double cx = vy * dz - vz * dy, cy = vz * dx - vx * dz, cz = vx * dy - vy * dx;
            return Math.atan2(Math.sqrt(cx * cx + cy * cy + cz * cz), vx * w.getX() + vy * w.getY() + vz * w.getZ());
        }

        /**
         * The angle from the position v to arc i of s, with the unit normal n of the arc's plane. Where the foot of
         * the perpendicular lies on the arc, the angle is atan2(|(v &minus; x) &middot; n|, |n &times; v|) for
         * unit vectors v and x, with x the start of the arc: both the sine and the cosine are computed directly, so
         * that the angle is accurate in absolute terms also near a quarter turn, where a cosine recovered from the
         * sine would not be.
         */
        private static double pointArc(NVector v, Primitives s, int i) {
            NVector xv = s.from.get(i), yv = s.to.get(i);
            if (s.theta[i] == 0) return yv == xv ? angle(v, xv) : Math.min(angle(v, xv), angle(v, yv));
            double[] p = BoxTree.unit(v), x = BoxTree.unit(xv), y = BoxTree.unit(yv);
            double nx = s.n[3 * i], ny = s.n[3 * i + 1], nz = s.n[3 * i + 2];
            // the foot of the perpendicular lies on the arc if x × p and p × y point along n
            double xp = nx * (x[1] * p[2] - x[2] * p[1]) + ny * (x[2] * p[0] - x[0] * p[2])
                    + nz * (x[0] * p[1] - x[1] * p[0]);
            double py = nx * (p[1] * y[2] - p[2] * y[1]) + ny * (p[2] * y[0] - p[0] * y[2])
                    + nz * (p[0] * y[1] - p[1] * y[0]);
            if (xp < 0 || py < 0) return Math.min(angle(v, xv), angle(v, yv));
            // the sine from the difference vector, accurate relative to the distance near the start of the arc
            double ux = p[0] - x[0], uy = p[1] - x[1], uz = p[2] - x[2];
            double sin = Math.abs(ux * nx + uy * ny + uz * nz);
            // the cosine as the length of the projection of p onto the plane
            double cx = ny * p[2] - nz * p[1], cy = nz * p[0] - nx * p[2], cz = nx * p[1] - ny * p[0];
            double cos = Math.sqrt(cx * cx + cy * cy + cz * cz);
            return Math.atan2(sin, cos);
        }
    }

    private abstract static class Entry implements Comparable<Entry> {
        double lb;

        @Override
        public int compareTo(Entry o) {
            return Double.compare(lb, o.lb);
        }
    }

    private static final class NodePair extends Entry {
        final int la, i, lv, j;   // the levels and indices of the nodes in the trees of a and b
        final Link link;          // the link of the bound: its own, or that of its parent pair; or null

        NodePair(int la, int i, int lv, int j, double bound, Link link) {
            this.la = la;
            this.i = i;
            this.lv = lv;
            this.j = j;
            this.lb = bound;
            this.link = link;
        }
    }

    /**
     * A geodesic from a point P<sub>0</sub> of geometry a to a point Q<sub>0</sub> of geometry b: its length, the
     * geocentric positions of its ends, and the unit tangents at them, in the direction from P<sub>0</sub> to
     * Q<sub>0</sub>.
     */
    private static final class Link {
        final double f0;
        final double[] p0, q0, tp, tq;

        Link(double f0, double[] p0, double[] q0, double[] tp, double[] tq) {
            this.f0 = f0;
            this.p0 = p0;
            this.q0 = q0;
            this.tp = tp;
            this.tq = tq;
        }
    }

    private static final class Cell extends Entry {
        final int i, j;
        final double a0, a1, b0, b1;
        final double[] pa0, pa1, pb0, pb1;   // the geocentric positions of the ends of the pieces
        Corner c00, c01, c10, c11;           // the corners of far cells, shared with the subcells; null until needed
        Reference ref;
        boolean evaluated = true;

        Cell(int i, int j, double a0, double a1, double b0, double b1, double[] pa0, double[] pa1, double[] pb0,
             double[] pb1, Corner c00, Corner c01, Corner c10, Corner c11, Reference ref, double lb) {
            this.i = i;
            this.j = j;
            this.a0 = a0;
            this.a1 = a1;
            this.b0 = b0;
            this.b1 = b1;
            this.pa0 = pa0;
            this.pa1 = pa1;
            this.pb0 = pb0;
            this.pb1 = pb1;
            this.c00 = c00;
            this.c01 = c01;
            this.c10 = c10;
            this.c11 = c11;
            this.ref = ref;
            this.lb = lb;
        }
    }

    /** A point of a cell with the distance F there and its derivatives in the two angles; NaN until evaluated. */
    private static final class Corner {
        // F, its derivatives in the two angles, and the normal components of the velocities of the ends
        double f = Double.NaN, ga, gb, na, nb;
    }

    /** A point of a cell where g = F &minus; c is known, and a bound on the rate of change of g around it. */
    private static final class Reference {
        final double ta, tb, g, slope;

        Reference(double ta, double tb, double g, double slope) {
            this.ta = ta;
            this.tb = tb;
            this.g = g;
            this.slope = slope;
        }
    }
}
