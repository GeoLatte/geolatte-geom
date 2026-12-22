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
 *     semi-concavity of the geodesic distance on a surface of positive curvature (see
 *     {@code docs/geographic-area-distance.md}). The result is a geodesic distance between a point of each
 *     geometry, and exceeds the exact minimum by at most {@value #TOLERANCE} m or a relative
 *     {@value #RELATIVE_TOLERANCE}, whichever is larger, plus the accuracy of the geodesic computation (15 nm).</li>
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
     *     either end;</li>
     *     <li>far: the geodesic distance at the corners, with the semi-concavity of F (see {@link #far}).</li>
     * </ul>
     */
    private static final class Search {

        /** The chord length below which a cell uses the chord bound. */
        static final double NEAR = 40000;
        /** A margin for the rounding of geocentric coordinates (about 6.4&middot;10<sup>6</sup> m). */
        static final double EPSILON = 1e-8;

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
        final double a2, b2;
        final PriorityQueue<Entry> queue = new PriorityQueue<>();
        double best = Double.POSITIVE_INFINITY;
        boolean exact = true;           // whether best is a computed geodesic distance, or an upper bound
        int bi, bj;                     // the point of the best value
        double bta, btb;
        final double[] u = new double[2], v = new double[2];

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
            double bound = scale * 2 * Math.asin(Math.min(1, chord / 2));
            if (bound < best - tolerance()) queue.add(new NodePair(la, i, lb, j, bound));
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
            Cell c = new Cell(i, j, 0, ta, 0, tb, pa0, pa1, pb0, pb1, Double.NaN, Double.NaN, Double.NaN, Double.NaN,
                    null, 0);
            // queued with the chord bound (F >= c), evaluated when it comes first
            c.lb = Math.max(0, segmentLowerBound(pa0, pa1, pb0, pb1) - sagitta(ta) - sagitta(tb) - EPSILON);
            c.evaluated = false;
            if (c.lb < best - tolerance()) queue.add(c);
        }

        private void split(Cell c) {
            double da = c.a1 - c.a0, db = c.b1 - c.b0;
            if (da >= db) {
                double m = 0.5 * (c.a0 + c.a1);
                if (m <= c.a0 || m >= c.a1) return;
                double[] pm = a.ecef(c.i, m, a2, b2);
                offer(new Cell(c.i, c.j, c.a0, m, c.b0, c.b1, c.pa0, pm, c.pb0, c.pb1,
                        c.f00, c.f01, Double.NaN, Double.NaN, c.ref, c.lb));
                offer(new Cell(c.i, c.j, m, c.a1, c.b0, c.b1, pm, c.pa1, c.pb0, c.pb1,
                        Double.NaN, Double.NaN, c.f10, c.f11, c.ref, c.lb));
            } else {
                double m = 0.5 * (c.b0 + c.b1);
                if (m <= c.b0 || m >= c.b1) return;
                double[] pm = b.ecef(c.j, m, a2, b2);
                offer(new Cell(c.i, c.j, c.a0, c.a1, c.b0, m, c.pa0, c.pa1, c.pb0, pm,
                        c.f00, Double.NaN, c.f10, Double.NaN, c.ref, c.lb));
                offer(new Cell(c.i, c.j, c.a0, c.a1, m, c.b1, c.pa0, c.pa1, pm, c.pb1,
                        Double.NaN, c.f01, Double.NaN, c.f11, c.ref, c.lb));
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
            update(chords[0] + ghi, false, c.i, c.a0, c.j, c.b0);
            update(chords[1] + ghi, false, c.i, c.a0, c.j, c.b1);
            update(chords[2] + ghi, false, c.i, c.a1, c.j, c.b0);
            update(chords[3] + ghi, false, c.i, c.a1, c.j, c.b1);
        }

        /**
         * The geodesic bound. With F the distance as a function of the angles along the two arcs, and h<sub>a</sub>,
         * h<sub>b</sub> the half-widths of the cell:
         * <ul>
         *     <li>Lipschitz: F &ge; min<sub>corners</sub> F &minus; &rho;(h<sub>a</sub> + h<sub>b</sub>);</li>
         *     <li>semi-concavity: F &minus; &frac12;&lambda;|x &minus; centre|&sup2; is concave on the cell, with
         *     &lambda; = 2&rho;&sup2;/s<sub>lo</sub> + C, so F &ge; min<sub>corners</sub> F &minus;
         *     &frac12;&lambda;(h<sub>a</sub>&sup2; + h<sub>b</sub>&sup2;).</li>
         * </ul>
         */
        private void far(Cell c) {
            if (Double.isNaN(c.f00)) c.f00 = f(c.i, c.a0, c.j, c.b0);
            if (Double.isNaN(c.f01)) c.f01 = c.b1 == c.b0 ? c.f00 : f(c.i, c.a0, c.j, c.b1);
            if (Double.isNaN(c.f10)) c.f10 = c.a1 == c.a0 ? c.f00 : f(c.i, c.a1, c.j, c.b0);
            if (Double.isNaN(c.f11)) c.f11 = c.a1 == c.a0 ? c.f01 : c.b1 == c.b0 ? c.f10 : f(c.i, c.a1, c.j, c.b1);
            update(c.f00, true, c.i, c.a0, c.j, c.b0);
            update(c.f01, true, c.i, c.a0, c.j, c.b1);
            update(c.f10, true, c.i, c.a1, c.j, c.b0);
            update(c.f11, true, c.i, c.a1, c.j, c.b1);
            double min = Math.min(Math.min(c.f00, c.f01), Math.min(c.f10, c.f11));
            double ha = 0.5 * (c.a1 - c.a0), hb = 0.5 * (c.b1 - c.b0);
            double lip = min - rho * (ha + hb);
            double lb = lip;
            if (lip > 0) lb = Math.max(lb, min - 0.5 * (2 * rho * rho / lip + c1) * (ha * ha + hb * hb));
            double lbc = segmentLowerBound(c.pa0, c.pa1, c.pb0, c.pb1) - sagitta(2 * ha) - sagitta(2 * hb) - EPSILON;
            c.lb = Math.max(Math.max(lb, lbc), c.lb);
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
        double f00, f01, f10, f11;           // the geodesic distances at the corners; NaN until computed
        Reference ref;
        boolean evaluated = true;

        Cell(int i, int j, double a0, double a1, double b0, double b1, double[] pa0, double[] pa1, double[] pb0,
             double[] pb1, double f00, double f01, double f10, double f11, Reference ref, double lb) {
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
            this.f00 = f00;
            this.f01 = f01;
            this.f10 = f10;
            this.f11 = f11;
            this.ref = ref;
            this.lb = lb;
        }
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
