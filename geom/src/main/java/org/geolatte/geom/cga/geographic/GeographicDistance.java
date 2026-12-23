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
 *     with a bound on how much the geodesic exceeds the chord (for pieces closer than 40 km), and from the
 *     distance and its gradient at the centre or the corners of a pair of pieces, with a bound on its second
 *     derivative from the curvature of the ellipsoid (see {@code docs/geographic-area-distance.md}). The result is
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
     * The plane bound: a lower bound of the length F of a shortest geodesic from a point X of a piece x0x1 of a great
     * ellipse, with the unit normal u of its plane, to a point Y at the height h = |Y &middot; u| or more above it,
     * given s0 and s1 = N &middot; u at x0 and x1 and turn &ge; &kappa;F.
     * <ul>
     *     <li>Along the geodesic, the height grows at most &radic;(1 &minus; (N &middot; u)&sup2;) per metre, since
     *     its tangent is a unit vector orthogonal to the unit normal N.</li>
     *     <li>N &middot; u is a sinusoid in the angle along the arc of normals of the piece, which spans less than
     *     &pi;: if it has the same sign at both ends, &sigma; = min(|s0|, |s1|) bounds |N &middot; u| on the piece
     *     from below (as for {@link #height}).</li>
     *     <li>N turns at most &kappa; per metre along the geodesic, so |N &middot; u| &ge; &sigma;' = &sigma; &minus;
     *     turn on it.</li>
     * </ul>
     * So h &le; F &radic;(1 &minus; &sigma;'&sup2;), and F &ge; h / &radic;(1 &minus; &sigma;'&sup2;) &ge; h (1 +
     * &sigma;'&sup2;/2). At the smallest distance between nearly parallel pieces, F is close to h / &radic;(1 &minus;
     * (N &middot; u)&sup2;) there, so the bound is tight when N &middot; u varies little.
     */
    static double plane(double h, double s0, double s1, double turn) {
        double s = s0 * s1 > 0 ? Math.min(Math.abs(s0), Math.abs(s1)) - 1e-12 - turn : 0;
        return s > 0 ? h * (1 + s * s / 2) * (1 - 1e-15) : h;
    }

    /** The plane bound for points of the pieces x0x1 (on the plane u[k..k+2]) and y0y1, with F &le; fmax. */
    static double plane(double[] u, int k, double[] x0, double[] x1, double[] y0, double[] y1, double fmax,
                        double kappa, double a2, double b2, double margin) {
        double h = height(u, k, y0, y1, margin);
        return h > 0 ? plane(h, cosine(u, k, x0, a2, b2), cosine(u, k, x1, a2, b2), kappa * fmax) : 0;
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
     *     lose the sagittas ({@link GeographicDistance#plane(double, double, double, double)});</li>
     *     <li>far: the geodesic distance and its gradient at the centre, and at the corners (see {@link #far}).</li>
     * </ul>
     * <p>For nearly parallel pieces, the corners of a cell may all lie off the valley of the distance, for instance
     * when a line is copied a little along itself; a corner of one piece projected on the other then gives a point
     * of the valley ({@link #project}).</p>
     */
    private static final class Search {

        /** The chord length below which a cell uses the chord bound. */
        static final double NEAR = 40000;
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
        /** set by the plane bounds: an estimate of how far the bound may lie below the distance */
        double slack;

        Search(Frame frame, EarthModel model, Primitives a, Primitives b) {
            this.frame = frame;
            this.sphere = model == EarthModel.SPHERE;
            this.a = a;
            this.b = b;
            double ea = frame.a, eb = frame.a * (1 - frame.f);
            this.a2 = ea * ea;
            this.b2 = eb * eb;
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
            this.spaceA = sphere ? null : spaceBoxes(a);
            this.spaceB = sphere ? null : spaceBoxes(b);
            this.planeA = sphere ? null : planes(a, a2, b2);
            this.planeB = sphere ? null : planes(b, a2, b2);
        }

        /**
         * Boxes of the geocentric positions of the nodes of the tree of the primitives, per level. A piece lies within
         * its sagitta of the segment between its ends.
         */
        private double[][] spaceBoxes(Primitives p) {
            BoxTree tree = p.tree;
            double[][] levels = new double[tree.height() + 1][];
            int n = tree.boxes(0).length / 6;
            double[] items = new double[6 * n];
            for (int k = 0; k < n; k++) {
                int i = tree.id(k);
                double t = p.theta[i];
                double[] x = p.ecef(i, 0, a2, b2), y = t == 0 ? x : p.ecef(i, t, a2, b2);
                double pad = sagitta(t) + EPSILON + 1e-15 * Math.max(a2, b2) / frame.a;
                for (int d = 0; d < 3; d++) {
                    items[6 * k + d] = Math.min(x[d], y[d]) - pad;
                    items[6 * k + 3 + d] = Math.max(x[d], y[d]) + pad;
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
            push(a.tree.height(), 0, b.tree.height(), 0);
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

        private void push(int la, int i, int lb, int j) {
            double chord = BoxTree.distance(a.tree.boxes(la), 6 * i, b.tree.boxes(lb), 6 * j);
            double bound = scale(a.tree.boxes(la), 6 * i, b.tree.boxes(lb), 6 * j) * 2 * Math.asin(Math.min(1, chord / 2));
            // the chord bound exceeds the bound from the normals by up to 0.7 % (b²/a against a on the equator), but
            // only pays off for nodes farther apart than the near range
            if (!sphere && bound > NEAR && bound < best - tolerance()) {
                double[] p = spaceA[la], q = spaceB[lb];
                bound = Math.max(bound, chordBound(BoxTree.distance(p, 6 * i, q, 6 * j), farthest(p, 6 * i, q, 6 * j)));
            }
            if (bound < best - tolerance()) queue.add(new NodePair(la, i, lb, j, bound));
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

        private void expand(NodePair e) {
            if (e.la == 0 && e.lv == 0) {
                leaf(a.tree.id(e.i), b.tree.id(e.j));
            } else if (e.la >= e.lv) {
                for (int c = a.tree.childFrom(e.la, e.i); c < a.tree.childTo(e.la, e.i); c++) push(e.la - 1, c, e.lv, e.j);
            } else {
                for (int c = b.tree.childFrom(e.lv, e.j); c < b.tree.childTo(e.lv, e.j); c++) push(e.la, e.i, e.lv - 1, c);
            }
        }

        private void leaf(int i, int j) {
            if (sphere) {
                double d = frame.sphereRadius * angle(i, j);
                if (d < best) best = d;
                return;
            }
            double ta = a.theta[i], tb = b.theta[j];
            double[] pa0 = a.ecef(i, 0, a2, b2), pa1 = ta == 0 ? pa0 : a.ecef(i, ta, a2, b2);
            double[] pb0 = b.ecef(j, 0, a2, b2), pb1 = tb == 0 ? pb0 : b.ecef(j, tb, a2, b2);
            Cell c = new Cell(i, j, 0, ta, 0, tb, pa0, pa1, pb0, pb1, null, null, null, null, null, 0);
            // queued with the chord bound, evaluated when it comes first
            double margin = sagitta(ta) + sagitta(tb) + EPSILON;
            double lo = segmentLowerBound(pa0, pa1, pb0, pb1) - margin;
            if (curved(lo)) lo = fromChord(lo, upper(largest(pa0, pa1, pb0, pb1, margin)));
            c.lb = Math.max(Math.max(0, lo), plane(c, largest(pa0, pa1, pb0, pb1, margin)));
            c.evaluated = false;
            // the first leaf gives a distance, so that the next ones need not all be queued
            if (best == Double.POSITIVE_INFINITY) evaluate(corners(c).c00, i, 0, j, 0);
            if (c.lb < best - tolerance()) queue.add(c);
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
            double min = Math.min(Math.min(chords[0], chords[1]), Math.min(chords[2], chords[3]));
            // the plane bound comes within the tolerance only below about (8 tol / κ²)^(1/3): 690 m for 1 µm
            if (c.lb < best - tol && kappa * kappa * min * min * min <= 64 * tol) {
                double pl = plane(c, max);
                c.lb = Math.max(c.lb, pl);
                if (pl > 0) valley = pl + slack;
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
            // nearly parallel pieces: the corners may all lie off the valley of the distance
            if (valley + tol < best && c.lb < best - tol) project(c);
        }

        /**
         * An upper bound from a point of the valley: a corner of one piece and the nearest point to it of the edge of
         * the other, found with Gauss&ndash;Newton steps from the corner's parameter.
         */
        private void project(Cell c) {
            if (a.theta[c.i] > 0) {
                double s = nearest(a, c.i, c.a0, c.pb0);
                update(upper(chord(a.ecef(c.i, s, a2, b2), c.pb0)), false, c.i, s, c.j, c.b0);
            } else {
                double t = nearest(b, c.j, c.b0, c.pa0);
                update(upper(chord(c.pa0, b.ecef(c.j, t, a2, b2))), false, c.i, c.a0, c.j, t);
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
         * The plane bound of a cell ({@link GeographicDistance#plane(double, double, double, double)}): the larger of
         * the bounds from the plane of each piece that is part of an edge, for the points of the other piece. The
         * margin 3&epsilon; of the heights covers the rounding of the positions and of the normals of the planes.
         */
        private double plane(Cell c, double max) {
            double lb = 0, slackA = Double.POSITIVE_INFINITY;
            if (a.theta[c.i] > 0) {
                lb = plane(planeA, 3 * c.i, c.pa0, c.pa1, c.pb0, c.pb1, max);
                slackA = slack;
            }
            if (b.theta[c.j] > 0) {
                double lbB = plane(planeB, 3 * c.j, c.pb0, c.pb1, c.pa0, c.pa1, max);
                if (lbB > lb) lb = lbB;
                else slack = slackA;
            } else {
                slack = slackA;
            }
            return lb;
        }

        /** {@link GeographicDistance#plane(double, double, double, double)} for the plane u[k..k+2]. */
        private double plane(double[] u, int k, double[] x0, double[] x1, double[] y0, double[] y1, double max) {
            slack = Double.POSITIVE_INFINITY;
            double h = height(u, k, y0, y1, 3 * EPSILON);
            if (!(h > 0)) return 0;
            // the separation bends with the surface, so the bound lies about κ²h³/8 below the distance
            if (kappa * kappa * h * h * h > 8 * tolerance()) return h;
            double turn = kappa * upper(max), s0 = cosine(u, k, x0, a2, b2), s1 = cosine(u, k, x1, a2, b2);
            double lb = GeographicDistance.plane(h, s0, s1, turn);
            // the distance where |h| is smallest is at most about h (1 + top²/2): a guide for the search only
            double top = Math.max(Math.abs(s0), Math.abs(s1)) + turn;
            slack = h * (1 + top * top) + 6 * EPSILON - lb;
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

        // the unit vector in space at the position {lon, lat} in the direction of the azimuth in degrees
        private static double[] tangent(double[] lonLat, double azimuth) {
            double lon = Math.toRadians(lonLat[0]), lat = Math.toRadians(lonLat[1]), az = Math.toRadians(azimuth);
            double sinLon = Math.sin(lon), cosLon = Math.cos(lon), sinLat = Math.sin(lat), cosLat = Math.cos(lat);
            double e = Math.sin(az), n = Math.cos(az);
            return new double[]{-e * sinLon - n * sinLat * cosLon, e * cosLon - n * sinLat * sinLon, n * cosLat};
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
            double x = kappa * c / 2;
            return x >= 1 ? Double.POSITIVE_INFINITY : 2 / kappa * Math.asin(x);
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

        NodePair(int la, int i, int lv, int j, double bound) {
            this.la = la;
            this.i = i;
            this.lv = lv;
            this.j = j;
            this.lb = bound;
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
