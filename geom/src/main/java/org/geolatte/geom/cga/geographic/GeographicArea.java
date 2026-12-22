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

import org.geolatte.geom.AbstractGeometryCollection;
import org.geolatte.geom.GeographicGeometryOperations.EarthModel;
import org.geolatte.geom.Geometry;
import org.geolatte.geom.Polygon;
import org.geolatte.geom.PositionSequence;
import org.geolatte.geom.cga.geographic.exact.EllipsoidConstructions;
import org.geolatte.geom.geodesic.GeoMath;
import org.geolatte.geom.geodesic.Pair;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The area of polygons on the ellipsoid whose edges are great elliptic arcs (the edge model of the geographic
 * operations), or on the sphere of {@link EarthModel#SPHERE}.
 *
 * <p>The area is computed with an exact formula on the sphere of surface normals, on which every edge is a great
 * circle arc (see {@code docs/geographic-area-distance.md}):</p>
 *
 * <pre>  Area = R<sub>q</sub>&sup2; (&Omega; &minus; &Sigma;<sub>edges</sub> n<sub>z</sub> &int; G(s(&theta;)) d&theta;)</pre>
 *
 * <p>with &Omega; the spherical area of the polygon of normals, R<sub>q</sub> the authalic radius, n the unit normal
 * of the plane of an edge, and G a fixed odd function of the sine of the latitude, s, that measures the difference
 * between the authalic and the geodetic latitude. The integral is evaluated by Gauss&ndash;Legendre quadrature with a
 * proven error bound. On the sphere, the area is R&sup2;&Omega;.</p>
 *
 * <p>The interior of a polygon lies to the left of each of its rings, so a polygon may be larger than a hemisphere.
 * The area of a polygon of k rings is the sum of the areas left of its rings, minus k &minus; 1 times the area of the
 * ellipsoid. Polygons of a multipolygon or collection are summed; points and lines have no area.</p>
 *
 * <p><b>Accuracy.</b> The error analysis bounds the difference from the exact area of the polygon with the given
 * vertices and great elliptic edges by about 1.2&middot;10<sup>&minus;8</sup> m times its perimeter in metres, plus a
 * relative 10<sup>&minus;15</sup> of the area; most of the first term is the rounding of the normals of the vertices
 * to doubles. Measured against the formula evaluated with 60 digits, the error is below
 * 1.1&middot;10<sup>&minus;9</sup> m times the perimeter plus a relative 2.3&middot;10<sup>&minus;16</sup> (see
 * {@code docs/geographic-area-distance.md}).</p>
 */
public final class GeographicArea {

    private static final double U = 0x1p-53;
    private static final double TWO_PI = 2 * Math.PI;
    private static final double FOUR_PI = 4 * Math.PI;
    /** 4&pi; &minus; FOUR_PI, the rounding error of FOUR_PI. */
    private static final double FOUR_PI_LO = 4 * 1.2246467991473532e-16;
    /** The distance in radians of the reference point from the boundary when the result is near 0 or 4&pi;. */
    private static final double CLEARANCE = 1e-10;

    private static final int MAX_NODES = 40;
    private static final double[][] NODES = new double[MAX_NODES + 1][];
    private static final double[][] WEIGHTS = new double[MAX_NODES + 1][];
    private static final Map<Double, Coefficients> COEFFICIENTS = new ConcurrentHashMap<>();

    static {
        for (int n = 1; n <= MAX_NODES; n++) gaussLegendre(n);
    }

    private GeographicArea() {
    }

    /**
     * Returns the area of the polygons of a geometry.
     *
     * @param geometry a geometry with a geographic coordinate reference system
     * @param model the model of the earth
     * @return the area in square metres; 0 for an empty geometry, or one without polygons
     * @throws IllegalArgumentException if a coordinate is invalid (a latitude outside [&minus;90&deg;, 90&deg;], or a
     *                                  NaN or infinite coordinate)
     */
    public static double of(Geometry<?> geometry, EarthModel model) {
        Frame frame = Frame.of(geometry);
        Coefficients coefficients = model == EarthModel.SPHEROID && frame.f != 0 ? Coefficients.of(frame.f) : null;
        double r2 = model == EarthModel.SPHEROID
                ? frame.a * frame.a * (coefficients == null ? 1 : coefficients.qp / 2)
                : frame.sphereRadius * frame.sphereRadius;
        DoubleDouble total = new DoubleDouble();
        add(geometry, frame, coefficients, r2, total, new double[Math.max(2, geometry.getCoordinateDimension())]);
        return total.value();
    }

    private static void add(Geometry<?> geometry, Frame frame, Coefficients coefficients, double r2,
                            DoubleDouble total, double[] c) {
        if (geometry.isEmpty()) return;
        if (geometry instanceof Polygon) {
            total.add(r2 * polygon((Polygon<?>) geometry, frame, coefficients, c));
        } else if (geometry instanceof AbstractGeometryCollection) {
            AbstractGeometryCollection<?, ?> collection = (AbstractGeometryCollection<?, ?>) geometry;
            for (int i = 0; i < collection.getNumGeometries(); i++) {
                add(collection.getGeometryN(i), frame, coefficients, r2, total, c);
            }
        }
    }

    /**
     * The area of a polygon divided by R&sup2;: &Omega; minus the correction, with &Omega; in [0, 4&pi;].
     */
    private static double polygon(Polygon<?> polygon, Frame frame, Coefficients coefficients, double[] c) {
        int k = 1 + polygon.getNumInteriorRing();
        Ring[] rings = new Ring[k];
        for (int i = 0; i < k; i++) {
            PositionSequence<?> positions = i == 0
                    ? polygon.getExteriorRing().getPositions()
                    : polygon.getInteriorRingN(i - 1).getPositions();
            rings[i] = new Ring(positions, frame, c);
        }
        DoubleDouble omega = new DoubleDouble();
        DoubleDouble correction = new DoubleDouble();
        double error = 0;
        for (Ring ring : rings) {
            error += ring.omega(omega);
            if (coefficients != null) ring.correction(coefficients, correction);
        }
        // reduce to [0, 4 pi)
        omega.reduce();
        double v = omega.value();
        if (v < error || v > FOUR_PI - error) {
            omega.hi = resolve(rings, v);
            omega.lo = 0;
        }
        omega.add(-correction.value());
        return omega.value();
    }

    /**
     * Decides whether a polygon whose computed &Omega; (reduced to [0, 4&pi;)) is within its error bound of 0 or
     * 4&pi; is nearly empty or nearly full. With any apex O, &Omega; = &Sigma; T<sub>O</sub> + 4&pi;
     * &middot; depth(&minus;O) exactly, where T<sub>O</sub> are the signed triangles from O over the edges. The depth
     * is exact; the sum only has to be accurate to less than 2&pi;, which it is with &minus;O away from the edges.
     */
    private static double resolve(Ring[] rings, double v) {
        NVector[][] vectors = new NVector[rings.length][];
        for (int i = 0; i < rings.length; i++) vectors[i] = rings[i].vectors();
        NVector r = Walks.reference(p -> near(vectors, p));
        double ox = -r.getX(), oy = -r.getY(), oz = -r.getZ();
        double sum = 0;
        int depth = 1 - rings.length;
        double[] n = new double[3], e = new double[3];
        for (NVector[] vs : vectors) {
            for (int j = 0; j + 1 < vs.length; j++) {
                NVector a = vs[j], b = vs[j + 1];
                double ax = a.getX(), ay = a.getY(), az = a.getZ(), bx = b.getX(), by = b.getY(), bz = b.getZ();
                double dot = ax * bx + ay * by + az * bz, det, den;
                if (dot >= 0) {
                    double cx = ay * bz - az * by, cy = az * bx - ax * bz, cz = ax * by - ay * bx;
                    det = ox * cx + oy * cy + oz * cz;
                    den = 1 + ox * ax + oy * ay + oz * az + ox * bx + oy * by + oz * bz + dot;
                } else {
                    // more than a quarter turn: for the unit vectors, from the normal n of the exact vectors, as in
                    // Ring.terms, 1 + a . b = |n|^2 / (1 - a . b) and a + b = -((a - b) x n) / (1 - a . b), which keep
                    // their relative accuracy close to a half turn
                    EllipsoidConstructions.accurateNormal(a, b, n, e);
                    double la = Math.sqrt(ax * ax + ay * ay + az * az), lb = Math.sqrt(bx * bx + by * by + bz * bz);
                    double l = la * lb, omc = 1 - dot / l;
                    double nx = n[0] / l, ny = n[1] / l, nz = n[2] / l;
                    double wx = ax / la - bx / lb, wy = ay / la - by / lb, wz = az / la - bz / lb;
                    double sx = wz * ny - wy * nz, sy = wx * nz - wz * nx, sz = wy * nx - wx * ny;
                    det = ox * nx + oy * ny + oz * nz;
                    den = ((nx * nx + ny * ny + nz * nz) + ox * sx + oy * sy + oz * sz) / omc;
                }
                sum += 2 * Math.atan2(det, den);
            }
            depth += GeographicRelateComputer.leftOf(vs, r);
        }
        boolean full = sum + FOUR_PI * depth > TWO_PI;
        if (full) return Math.min(v < TWO_PI ? v + FOUR_PI : v, FOUR_PI);
        return Math.max(v > TWO_PI ? v - FOUR_PI : v, 0);
    }

    // whether p lies within CLEARANCE of an edge (approximately)
    private static boolean near(NVector[][] rings, NVector p) {
        double px = p.getX(), py = p.getY(), pz = p.getZ();
        for (NVector[] vs : rings) {
            for (int j = 0; j + 1 < vs.length; j++) {
                NVector a = vs[j], b = vs[j + 1];
                double ax = a.getX(), ay = a.getY(), az = a.getZ(), bx = b.getX(), by = b.getY(), bz = b.getZ();
                double dax = px - ax, day = py - ay, daz = pz - az;
                if (dax * dax + day * day + daz * daz < 4 * CLEARANCE * CLEARANCE) return true;
                double nx = ay * bz - az * by, ny = az * bx - ax * bz, nz = ax * by - ay * bx;
                double nn = Math.sqrt(nx * nx + ny * ny + nz * nz);
                double pn = px * nx + py * ny + pz * nz;
                if (Math.abs(pn) >= 2 * CLEARANCE * nn) continue;
                // the projection of p lies on the arc if a x p and p x b point along n
                double ap = nx * (ay * pz - az * py) + ny * (az * px - ax * pz) + nz * (ax * py - ay * px);
                double pb = nx * (py * bz - pz * by) + ny * (pz * bx - px * bz) + nz * (px * by - py * bx);
                if (ap >= 0 && pb >= 0) return true;
            }
        }
        return false;
    }

    /**
     * A ring: the normals of its vertices, closed (the last equals the first).
     */
    private static final class Ring {

        // the longitudes and latitudes, the rounded components of the vectors, and the exact errors of x and y
        final double[] lon, lat, x, y, z, ex, ey;
        final int n;   // number of edges
        // the normal of an edge and the bounds on its errors
        private final double[] normal = new double[3], normalError = new double[3];

        Ring(PositionSequence<?> positions, Frame frame, double[] c) {
            int size = positions.size();
            boolean closed = size > 0;
            if (closed) {
                positions.getCoordinates(0, c);
                double lon0 = c[0], lat0 = c[1];
                positions.getCoordinates(size - 1, c);
                closed = c[0] == lon0 && c[1] == lat0;
            }
            int m = size == 0 ? 0 : closed ? size : size + 1;
            n = Math.max(0, m - 1);
            lon = new double[m];
            lat = new double[m];
            x = new double[m];
            y = new double[m];
            z = new double[m];
            ex = new double[m];
            ey = new double[m];
            Pair sc = new Pair();
            for (int i = 0; i < m; i++) {
                positions.getCoordinates(i < size ? i : 0, c);
                lon[i] = frame.longitude(c[0]);
                lat[i] = frame.latitude(c[1]);
                // as NVector.of
                GeoMath.sincosd(sc, lon[i]);
                double sinLon = sc.first, cosLon = sc.second;
                GeoMath.sincosd(sc, lat[i]);
                double cosLat = sc.second;
                x[i] = cosLat * cosLon;
                y[i] = cosLat * sinLon;
                z[i] = sc.first;
                ex[i] = Math.fma(cosLat, cosLon, -x[i]);
                ey[i] = Math.fma(cosLat, sinLon, -y[i]);
            }
        }

        /**
         * Computes the normal of edge i from the exact vectors into {@link #normal}, with bounds on its errors in
         * {@link #normalError} ({@link EllipsoidConstructions#normal}): accurate also for nearly antipodal vertices,
         * where the cross product of the rounded components tilts the plane by up to u divided by the angle to the
         * antipode. Where its bound is not small compared with the normal, the exact normal, rounded.
         */
        private void normal(int i) {
            int j = i + 1;
            EllipsoidConstructions.normal(x[i], ex[i], y[i], ey[i], z[i], x[j], ex[j], y[j], ey[j], z[j], normal,
                    normalError);
            double max = Math.max(Math.abs(normal[0]), Math.max(Math.abs(normal[1]), Math.abs(normal[2])));
            if (!(normalError[0] + normalError[1] + normalError[2] <= 0x1p-40 * max)) {
                EllipsoidConstructions.exactNormal(NVector.of(lon[i], lat[i]), NVector.of(lon[j], lat[j]), normal,
                        normalError);
            }
        }

        /**
         * Computes the terms of the triangle from the north pole over edge i into t: det, opc and zs, followed by
         * bounds on their errors. The triangle from the north pole is 2 atan2(det, opc + zs), and that from the south
         * pole 2 atan2(&minus;det, opc &minus; zs). For unit vectors a and b, det = (a &times; b)<sub>z</sub>,
         * opc = 1 + a &middot; b and zs = a<sub>z</sub> + b<sub>z</sub>.
         *
         * <p>For an edge of at most a quarter turn, they are the terms of the exact vectors A and B, whose lengths are
         * within 3.83u of 1: det = (A &times; B)<sub>z</sub> from the exact minor, and opc + zs approximates |A||B| +
         * A &middot; B + |B|A<sub>z</sub> + |A|B<sub>z</sub>, which is about 1 at least, to within 30u.</p>
         *
         * <p>For a longer edge, opc and zs are small where the edge is close to a half turn, and computing them from
         * the vectors would cancel. With n = a &times; b for the unit vectors, from the normal of the exact vectors,
         * they are then computed as opc = |n|&sup2; / (1 &minus; a &middot; b) and zs = &minus;((a &minus; b) &times;
         * n)<sub>z</sub> / (1 &minus; a &middot; b), since (a &minus; b) &times; (a &times; b) = &minus;(1 &minus; a
         * &middot; b)(a + b) for unit vectors. Both are accurate relative to |n| when n is.</p>
         */
        private void terms(int i, double[] t) {
            int j = i + 1;
            double ax = x[i], ay = y[i], az = z[i], bx = x[j], by = y[j], bz = z[j];
            double dot = ax * bx + ay * by + az * bz;
            if (dot >= 0) {
                // |A||B| within 7.7u of 1, |B|A_z and |A|B_z within 3.83u of a_z and b_z, the dot product of the
                // rounded components within 2u of A . B, and 7u for the evaluation (omega adds that of the last sum)
                t[0] = EllipsoidConstructions.minor(ax, ex[i], by, ey[j], ay, ey[i], bx, ex[j], normalError, 0);
                t[1] = 1 + dot;
                t[2] = az + bz;
                t[3] = normalError[0];
                t[4] = 30 * U;
                t[5] = 0;
                return;
            }
            normal(i);
            double la = Math.sqrt(ax * ax + ay * ay + az * az), lb = Math.sqrt(bx * bx + by * by + bz * bz);
            double l = la * lb;
            double nx = normal[0], ny = normal[1], nz = normal[2];
            double enx = normalError[0], eny = normalError[1], enz = normalError[2];
            // |A| and |B| are within 3.5u of la and lb, and |A||B| within 8u of l; the cosine is within 15u
            double cos = dot / l;
            double det = nz / l;
            t[0] = det;
            t[3] = 1.001 * enz / l + 10 * U * Math.abs(det);
            double omc = 1 - cos;
            // the squared length of the normal, and the bound on its error
            double s2 = nx * nx + ny * ny + nz * nz;
            double ds2 = 2 * (Math.abs(nx) * enx + Math.abs(ny) * eny + Math.abs(nz) * enz)
                    + enx * enx + eny * eny + enz * enz + 3.01 * U * s2;
            double l2 = l * l;
            double opc = s2 / (l2 * omc);
            // a - b of the unit vectors, each component within 13u, and at most 2
            double wx = ax / la - bx / lb, wy = ay / la - by / lb;
            double k = wx * ny - wy * nx;
            double dk = 2.001 * (enx + eny) + 18 * U * (Math.abs(nx) + Math.abs(ny));
            double zs = -k / (l * omc);
            t[1] = opc;
            t[2] = zs;
            t[4] = 1.001 * ds2 / (l2 * omc) + 40 * U * opc;
            t[5] = 1.001 * dk / (l * omc) + 30 * U * Math.abs(zs);
        }

        NVector[] vectors() {
            NVector[] vs = new NVector[x.length];
            for (int i = 0; i < vs.length; i++) vs[i] = NVector.of(lon[i], lat[i]);
            return vs;
        }

        /**
         * Adds &Omega; of the ring modulo 4&pi;, and returns a bound on the error of the terms added.
         *
         * <p>Each edge ab adds the signed area of the triangle from the pole on its side: T<sub>N</sub>(a, b) if
         * a<sub>z</sub> + b<sub>z</sub> &gt; 0, else T<sub>S</sub>(a, b). As T<sub>N</sub> &equiv; T<sub>S</sub> +
         * 2&Delta;&lambda; (mod 4&pi;), a run of edges with apex S adds twice the longitude difference of its last
         * and first vertex, which needs no winding count modulo 4&pi;.</p>
         */
        double omega(DoubleDouble omega) {
            if (n == 0) return 0;
            double error = 0;
            double[] terms = new double[6];
            terms(n - 1, terms);
            boolean previous = terms[2] > 0;
            // the vertices where a run of edges with apex S starts (odd entries) and ends (even entries), in order
            int[] transitions = new int[4];
            int count = 0;
            for (int i = 0; i < n; i++) {
                terms(i, terms);
                double zs = terms[2];
                boolean north = zs > 0;
                if (north != previous) {
                    if (count == transitions.length) transitions = java.util.Arrays.copyOf(transitions, 2 * count);
                    transitions[count++] = north ? -1 - i : i;   // an end is encoded as -1 - i
                    previous = north;
                }
                // the apex on the side of the edge, so that the denominator is opc + |zs|
                double det = north ? terms[0] : -terms[0];
                double den = terms[1] + Math.abs(zs);
                double t = 2 * Math.atan2(det, den);
                omega.add(t);
                double ddet = terms[3], dden = terms[4] + terms[5] + U * den;
                double norm = det * det + den * den, d = ddet + dden;
                // the angle of (den, det) moves by at most f (1 + 2 d / r) <= f + 2 (d / r)^2, with r = |(det, den)|,
                // f the first order term and d the larger move, for d / r <= 1e-3; atan2 is within 2 ulps
                error += d <= 1e-3 * Math.sqrt(norm)
                        ? 2.02 * (Math.abs(den) * ddet + Math.abs(det) * dden) / norm + 4 * d * d / norm
                        + 4 * U * Math.abs(t)
                        : FOUR_PI;
            }
            // pair each start with the next end (cyclically), and add twice their longitude difference
            int first = count > 0 && transitions[0] < 0 ? 1 : 0;
            for (int j = 0; j < count; j += 2) {
                int start = transitions[(first + j) % count], end = -1 - transitions[(first + j + 1) % count];
                error += lonDifference(start, end, omega);
            }
            return error;
        }

        /**
         * Adds twice the longitude difference from vertex i to vertex j, as 2 atan2(s &times; e, s &middot; e) on the
         * projections s and e of the exact vectors onto the equatorial plane; returns its error bound.
         *
         * <p>The cross product is the z component of the normal of the exact vectors ({@link #normal}), accurate
         * relative to itself: also when one projection is much shorter than the other, at a vertex near a pole,
         * where s &times; (e &minus; s) would lose the ratio of their lengths.</p>
         */
        private double lonDifference(int i, int j, DoubleDouble omega) {
            double det = EllipsoidConstructions.minor(x[i], ex[i], y[j], ey[j], y[i], ey[i], x[j], ex[j], normalError,
                    0);
            double den = x[i] * x[j] + y[i] * y[j];
            double t = 2 * Math.atan2(det, den);
            omega.add(t);
            // the dot product of the rounded components, each within u of the exact one
            double ddet = normalError[0], dden = 4.01 * U * (Math.abs(x[i] * x[j]) + Math.abs(y[i] * y[j]));
            double norm = det * det + den * den, d = ddet + dden;
            return d <= 1e-3 * Math.sqrt(norm)
                    ? 2.02 * (Math.abs(den) * ddet + Math.abs(det) * dden) / norm + 4 * d * d / norm
                    + 4 * U * Math.abs(t)
                    : FOUR_PI;
        }

        /**
         * Adds the correction terms n<sub>z</sub> &int;<sub>0</sub><sup>&theta;</sup> G(s) d&theta; of the edges.
         */
        void correction(Coefficients co, DoubleDouble sum) {
            for (int i = 0; i < n; i++) {
                double ax = x[i], ay = y[i], az = z[i], bx = x[i + 1], by = y[i + 1], bz = z[i + 1];
                double dot = ax * bx + ay * by + az * bz, cx, cy, cz;
                if (dot >= 0) {
                    // the normal a x (b - a) of the rounded vectors: it tilts the plane by about u / theta, which
                    // changes the term, about theta G, by about u G
                    double dx = bx - ax, dy = by - ay, dz = bz - az;
                    cx = ay * dz - az * dy;
                    cy = az * dx - ax * dz;
                    cz = ax * dy - ay * dx;
                } else {
                    // the plane from the exact vectors, as in omega: close to a half turn, the rounded vectors tilt
                    // it by up to u divided by the angle to the antipode
                    normal(i);
                    cx = normal[0];
                    cy = normal[1];
                    cz = normal[2];
                }
                double cn = Math.sqrt(cx * cx + cy * cy + cz * cz);
                if (cn == 0) continue;
                double theta = Math.atan2(cn, dot);
                double an = Math.sqrt(ax * ax + ay * ay + az * az);
                double nx = cx / cn, ny = cy / cn, nz = cz / cn;
                // s(t) = pz cos t + qz sin t, with p = a/|a| and q = n x p
                double pz = az / an;
                double qz = (nx * ay - ny * ax) / an;
                int k = co.nodes(theta);
                double[] nodes = NODES[k], weights = WEIGHTS[k];
                double integral = 0;
                double half = theta / 2;
                for (int j = 0; j < k; j++) {
                    double t = half * (1 + nodes[j]);
                    integral += weights[j] * co.g(pz * Math.cos(t) + qz * Math.sin(t));
                }
                sum.add(nz * half * integral);
            }
        }
    }

    /**
     * The coefficients of G for an ellipsoid of flattening f, and the number of quadrature nodes per edge length.
     *
     * <p>With q(s) = (1 &minus; e&sup2;)(s/(1 &minus; e&sup2;s&sup2;) + atanh(es)/e) = &Sigma; c<sub>k</sub>
     * s<sup>2k+1</sup> q<sub>p</sub>, the sine of the authalic latitude is q(s)/q<sub>p</sub>, and G(s) = (q(s)/q<sub>p</sub>
     * &minus; s)/(1 &minus; s&sup2;) = &Sigma; g<sub>k</sub> s<sup>2k+1</sup> with g<sub>k</sub> = &minus;&Sigma;<sub>j
     * &gt; k</sub> c<sub>j</sub>. These tail sums of terms of one sign are accurate, unlike the quotient near the
     * poles.</p>
     */
    static final class Coefficients {

        /** The truncated coefficients may be off by this much in total, on |s| &le; 1. */
        static final double TAIL = 1e-22;

        final double qp;
        final double[] g;
        /** maxTheta[k]: the longest edge (in radians of the sphere of normals) for which k nodes suffice. */
        final double[] maxTheta = new double[MAX_NODES + 1];

        private Coefficients(double f) {
            double e2 = f * (2 - f);
            int kmax = 400;
            double[] terms = new double[kmax];
            double power = 1, sum = 0;
            int count = 0;
            for (int k = 0; k < kmax; k++) {
                terms[k] = (1 - e2) * (2 * k + 2) / (2 * k + 1) * power;
                count = k + 1;
                if (Math.abs(terms[k]) < 1e-40) break;
                power *= e2;
            }
            for (int k = count - 1; k >= 0; k--) sum += terms[k];
            qp = sum;
            // g_k = -sum_{j > k} c_j, with c_j = terms[j] / qp
            double[] all = new double[count];
            double tail = 0;
            for (int k = count - 1; k >= 0; k--) {
                all[k] = -tail / qp;
                tail += terms[k];
            }
            int keep = count;
            double rest = 0;
            while (keep > 1 && rest + Math.abs(all[keep - 1]) <= TAIL) rest += Math.abs(all[--keep]);
            g = new double[keep];
            System.arraycopy(all, 0, g, 0, keep);
            tabulate(e2);
        }

        static Coefficients of(double f) {
            return COEFFICIENTS.computeIfAbsent(f, Coefficients::new);
        }

        /** G(s), the truncated series. */
        double g(double s) {
            double s2 = s * s;
            double r = g[g.length - 1];
            for (int k = g.length - 2; k >= 0; k--) r = r * s2 + g[k];
            return r * s;
        }

        int nodes(double theta) {
            int k = 2;
            while (k < MAX_NODES && theta > maxTheta[k]) k++;
            return k;
        }

        /**
         * The error of (n + 1)-point Gauss&ndash;Legendre quadrature, n &ge; 1, for an integrand on [&minus;1, 1] that
         * is analytic with |f| &le; M in the Bernstein ellipse E<sub>&rho;</sub> is at most (64/15) M
         * &rho;<sup>&minus;2n</sup>/(&rho;&sup2; &minus; 1) (Trefethen, ATAP, theorem 19.3); at least two nodes are
         * used. The integrand G(s(&theta;)) of an edge of length &theta;, mapped to [&minus;1,
         * 1], is a polynomial in sin and cos; in E<sub>&rho;</sub> the imaginary part of &theta; is at most y =
         * (&theta;/4)(&rho; &minus; 1/&rho;), so |s| &le; cosh y. With cosh y = r fixed, k nodes suffice for an edge if
         * (&theta;/2) times the bound is at most 2<sup>&minus;60</sup> &theta;.
         */
        private void tabulate(double e2) {
            double e = Math.sqrt(Math.abs(e2));
            double r = e > 0 ? Math.max(1.5, 0.5 / e) : 2;
            double m = 0;
            for (int k = 0; k < g.length; k++) m += Math.abs(g[k]) * Math.pow(r, 2 * k + 1);
            double y = Math.log(r + Math.sqrt(r * r - 1));   // acosh r
            for (int k = 2; k <= MAX_NODES; k++) {
                double lo = 0, hi = Math.PI;
                if (ok(Math.PI, k, m, y)) {
                    maxTheta[k] = Math.PI;
                    continue;
                }
                for (int it = 0; it < 100; it++) {
                    double mid = (lo + hi) / 2;
                    if (ok(mid, k, m, y)) lo = mid;
                    else hi = mid;
                }
                maxTheta[k] = lo;
            }
        }

        private static boolean ok(double theta, int k, double m, double y) {
            if (theta == 0) return true;
            double w = 4 * y / theta;
            double rho = (w + Math.sqrt(w * w + 4)) / 2;
            // log of (64/15) m rho^-2(k-1) / (rho^2 - 1) / 2, compared with log 2^-60
            double log = Math.log(64.0 / 15 * m / 2) - 2 * (k - 1) * Math.log(rho) - Math.log(rho * rho - 1);
            return log <= -60 * Math.log(2);
        }
    }

    // the nodes and weights of n-point Gauss-Legendre quadrature on [-1, 1], by Newton's method
    private static void gaussLegendre(int n) {
        double[] x = new double[n], w = new double[n];
        for (int i = 0; i < (n + 1) / 2; i++) {
            double t = Math.cos(Math.PI * (i + 0.75) / (n + 0.5));
            double dp = 0;
            for (int it = 0; it < 100; it++) {
                double p0 = 1, p1 = t;
                for (int j = 2; j <= n; j++) {
                    double p2 = ((2 * j - 1) * t * p1 - (j - 1) * p0) / j;
                    p0 = p1;
                    p1 = p2;
                }
                if (n == 1) p0 = 1;
                dp = n * (t * p1 - p0) / (t * t - 1);
                double step = p1 / dp;
                t -= step;
                if (Math.abs(step) < 1e-17) break;
            }
            double p0 = 1, p1 = t;
            for (int j = 2; j <= n; j++) {
                double p2 = ((2 * j - 1) * t * p1 - (j - 1) * p0) / j;
                p0 = p1;
                p1 = p2;
            }
            dp = n * (t * p1 - p0) / (t * t - 1);
            x[i] = -t;
            x[n - 1 - i] = t;
            w[i] = w[n - 1 - i] = 2 / ((1 - t * t) * dp * dp);
        }
        if (n % 2 == 1) x[n / 2] = 0;
        NODES[n] = x;
        WEIGHTS[n] = w;
    }

    /**
     * A sum in double-double arithmetic (two-sum, with the errors accumulated).
     */
    static final class DoubleDouble {
        double hi, lo;

        void add(double y) {
            double s = hi + y;
            double bp = s - hi;
            lo += (hi - (s - bp)) + (y - bp);
            hi = s;
        }

        double value() {
            return hi + lo;
        }

        /** Reduces the sum to [0, 4&pi;). */
        void reduce() {
            double k = Math.floor(value() / FOUR_PI);
            if (k != 0) {
                double p = k * FOUR_PI;
                double e = Math.fma(k, FOUR_PI, -p);
                add(-p);
                add(-e);
                add(-k * FOUR_PI_LO);
            }
            double v = value();
            if (v < 0) {
                add(FOUR_PI);
                add(FOUR_PI_LO);
            } else if (v >= FOUR_PI) {
                add(-FOUR_PI);
                add(-FOUR_PI_LO);
            }
        }
    }
}
