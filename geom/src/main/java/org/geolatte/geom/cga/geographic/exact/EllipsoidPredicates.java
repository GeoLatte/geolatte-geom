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

import org.geolatte.geom.SegmentIntersection;
import org.geolatte.geom.cga.exact.Interval;
import org.geolatte.geom.cga.exact.Summation;
import org.geolatte.geom.cga.geographic.NVector;

/**
 * Exact predicates on positions of the ellipsoid, given as {@link NVector}s, and on the edges between them.
 *
 * <p>An edge is the shorter great elliptic arc between two positions: the section of the ellipsoid by the plane
 * through its centre and the two positions. Seen on the sphere of surface normals, it is the shorter great circle
 * arc between the normals. The orientation of three normals has the sign of the orientation of the three positions
 * on the ellipsoid ({@code docs/geographic-snap-bound.md}, &sect;1.1), so every predicate here is exact for the
 * ellipsoid, not only for a sphere. The endpoints of an edge must be different positions that are not antipodal;
 * the methods throw an {@code IllegalArgumentException} otherwise.</p>
 *
 * <p>All results are exact for the doubles of the vectors, which need not have unit length. Each predicate first
 * evaluates its polynomial with a floating point filter (a derived error bound for the orientation, machine interval
 * arithmetic otherwise), and only if that is inconclusive computes the sign exactly with {@link Summation}. The
 * derivations are in {@code docs/geographic-kernel.md}.</p>
 *
 * <p>"Left", "counterclockwise" and the sign of an orientation refer to the ellipsoid seen from outside.</p>
 */
public final class EllipsoidPredicates {

    private static final double U = 0x1p-53;

    // |fl(det) - det| <= (5u + 46u^2) perm when no product underflows; the extra terms cover the rounding of perm
    // and of the product with this constant (docs/geographic-kernel.md, section 3.1)
    private static final double ORIENTATION_ERRBOUND = (5.0 + 64.0 * U) * U;

    // the absolute errors of products that underflow: at most 9 products of components of magnitude <= 2, each
    // in error by at most 2^-1074 after the multiplication by a factor of magnitude <= 2
    private static final double UNDERFLOW_MARGIN = 0x1p-1060;

    private EllipsoidPredicates() {
    }

    // ---------------------------------------------------------------------------------------------------------
    // Orientation and equality of positions
    // ---------------------------------------------------------------------------------------------------------

    /**
     * Returns the orientation of the positions a, b and c: the sign of det(a, b, c) = a &middot; (b &times; c).
     *
     * @return 1 if c lies to the left of the great ellipse from a to b (a, b, c are counterclockwise), -1 if it lies
     * to the right, and 0 if the three positions lie on one great ellipse (in particular if two of them coincide or
     * are antipodal)
     */
    public static int orientation(NVector a, NVector b, NVector c) {
        double ax = a.getX(), ay = a.getY(), az = a.getZ();
        double bx = b.getX(), by = b.getY(), bz = b.getZ();
        double cx = c.getX(), cy = c.getY(), cz = c.getZ();
        double p1 = by * cz, q1 = bz * cy;
        double p2 = bz * cx, q2 = bx * cz;
        double p3 = bx * cy, q3 = by * cx;
        double det = ax * (p1 - q1) + ay * (p2 - q2) + az * (p3 - q3);
        double perm = Math.abs(ax) * (Math.abs(p1) + Math.abs(q1))
                + Math.abs(ay) * (Math.abs(p2) + Math.abs(q2))
                + Math.abs(az) * (Math.abs(p3) + Math.abs(q3));
        double err = ORIENTATION_ERRBOUND * perm + UNDERFLOW_MARGIN;
        if (det > err) return 1;
        if (det < -err) return -1;
        // two equal rows (a shared vertex): exactly zero, without the exact evaluation
        if (identical(c, a) || identical(c, b) || identical(a, b)) return 0;
        return det(a, b, c).signum();
    }

    /**
     * @return true if a and b are the same position: their vectors have the same direction
     */
    public static boolean samePosition(NVector a, NVector b) {
        return crossIsZero(a, b) && directionSign(a, b) > 0;
    }

    /**
     * @return true if a and b are antipodal: their vectors have opposite directions
     */
    public static boolean antipodal(NVector a, NVector b) {
        return crossIsZero(a, b) && directionSign(a, b) < 0;
    }

    // ---------------------------------------------------------------------------------------------------------
    // Edges
    // ---------------------------------------------------------------------------------------------------------

    /**
     * Classifies the intersection of the edges a-b and c-d.
     *
     * <p>With the orientations [abc] = orientation(a, b, c) and so on, the planes of the edges meet in the line
     * through &plusmn;(a &times; b) &times; (c &times; d). When no orientation is zero, the edges cross if and only
     * if [cda] = &minus;[cdb] = &minus;[abc] = [abd]; the crossing point is then [cda] (a &times; b) &times;
     * (c &times; d). Without the last equality, the arcs would meet on the antipodal side.</p>
     *
     * @return {@link SegmentIntersection#CROSSING} if the edges cross at a point inside both, {@code TOUCHING} if
     * they have exactly one point in common, which is an endpoint of at least one of them, {@code OVERLAPPING} if
     * they lie on the same great ellipse and share an arc of positive length, and {@code DISJOINT} otherwise
     * @throws IllegalArgumentException if the endpoints of an edge coincide or are antipodal
     */
    public static SegmentIntersection edgeIntersection(NVector a, NVector b, NVector c, NVector d) {
        checkEdge(a, b);
        checkEdge(c, d);
        int abc = orientation(a, b, c), abd = orientation(a, b, d);
        if (abc != 0 && abc == abd) return SegmentIntersection.DISJOINT;
        int cda = orientation(c, d, a), cdb = orientation(c, d, b);
        if (cda != 0 && cda == cdb) return SegmentIntersection.DISJOINT;
        if (abc == 0 && abd == 0) return collinearIntersection(a, b, c, d);
        if (abc != 0 && abd != 0 && cda != 0 && cdb != 0) {
            // here abc = -abd and cda = -cdb
            return cda == abd ? SegmentIntersection.CROSSING : SegmentIntersection.DISJOINT;
        }
        // An endpoint lies on the great ellipse of the other edge, and the planes are different. They meet in the
        // line through that endpoint, and the other edge contains the endpoint but not its antipode, so the edges
        // touch if and only if the endpoint lies on the other edge.
        if (abc == 0 && onEdge(a, b, c)) return SegmentIntersection.TOUCHING;
        if (abd == 0 && onEdge(a, b, d)) return SegmentIntersection.TOUCHING;
        if (cda == 0 && onEdge(c, d, a)) return SegmentIntersection.TOUCHING;
        if (cdb == 0 && onEdge(c, d, b)) return SegmentIntersection.TOUCHING;
        return SegmentIntersection.DISJOINT;
    }

    /**
     * Decides whether p lies on the edge a-b, endpoints included.
     *
     * @throws IllegalArgumentException if a and b coincide or are antipodal
     */
    public static boolean onEdge(NVector a, NVector b, NVector p) {
        checkEdge(a, b);
        return orientation(a, b, p) == 0 && onEdgeCoplanar(a, b, p);
    }

    // p lies in the plane of a and b: p = alpha a + beta b, and p lies on the closed edge if alpha, beta >= 0, with
    // sign(alpha) = sign((p x b).(a x b)) and sign(beta) = sign((a x p).(a x b)); they are not both zero
    private static boolean onEdgeCoplanar(NVector a, NVector b, NVector p) {
        if (identical(p, a) || identical(p, b)) return true;
        return crossDotSign(p, b, a, b) >= 0 && crossDotSign(a, p, a, b) >= 0;
    }

    // a, b, c and d lie on one great ellipse, and each edge is shorter than half of it, so the edges have a
    // connected intersection: empty, one point, or an arc
    private static SegmentIntersection collinearIntersection(NVector a, NVector b, NVector c, NVector d) {
        NVector[] shared = new NVector[4];
        int n = 0;
        if (onEdgeCoplanar(a, b, c)) shared[n++] = c;
        if (onEdgeCoplanar(a, b, d)) shared[n++] = d;
        if (onEdgeCoplanar(c, d, a)) shared[n++] = a;
        if (onEdgeCoplanar(c, d, b)) shared[n++] = b;
        if (n == 0) return SegmentIntersection.DISJOINT;
        // a single common point is an endpoint of both edges
        for (int i = 1; i < n; i++) {
            if (!samePosition(shared[0], shared[i])) return SegmentIntersection.OVERLAPPING;
        }
        return SegmentIntersection.TOUCHING;
    }

    /**
     * Compares the directions in which the edges o-a and o-b leave o.
     *
     * <p>Directions are ordered by their angle, measured counterclockwise in [0, 2&pi;) from the direction towards
     * the north pole; at a pole (a vector (0, 0, z)), from the direction towards longitude 0. Sorting the edges
     * around a position with this comparison gives their counterclockwise order.</p>
     *
     * @return a negative number, zero or a positive number if the direction of o-a has a smaller, the same or a
     * larger angle than the direction of o-b
     * @throws IllegalArgumentException if a or b coincides with o or is antipodal to it
     */
    public static int compareDirections(NVector o, NVector a, NVector b) {
        checkEdge(o, a);
        checkEdge(o, b);
        int ha = half(o, a), hb = half(o, b);
        if (ha != hb) return ha - hb;
        return -orientation(o, a, b);
    }

    /**
     * Compares the directions in which the edges p1-q1 and p2-q2 leave the crossing point X of the edges a-b and c-d,
     * towards q1 and q2, without constructing X.
     *
     * <p>Directions are ordered by their angle, measured counterclockwise in [0, 2&pi;) from the direction of the edge
     * a-b towards b. Both edges must pass through X, and X must not be q1 or q2; the result is unspecified
     * otherwise.</p>
     *
     * <p>With X = s (n &times; m), n = a &times; b, m = c &times; d and s = [cda], the direction leaving X along p-q
     * is t = (p &times; q) &times; X. For two such directions with normals u and v, det(X, t<sub>u</sub>,
     * t<sub>v</sub>) = |X|&sup2; det(u, v, X) and t<sub>u</sub> &middot; t<sub>v</sub> = |X|&sup2; (u &middot; v), and
     * det(u, v, n &times; m) = (u &middot; n)(v &middot; m) &minus; (u &middot; m)(v &middot; n).</p>
     *
     * @return a negative number, zero or a positive number if the direction of p1-q1 has a smaller, the same or a
     * larger angle than the direction of p2-q2
     * @throws IllegalArgumentException if an edge is degenerate, or a-b and c-d do not cross
     */
    public static int compareDirectionsAtCrossing(NVector a, NVector b, NVector c, NVector d,
                                                  NVector p1, NVector q1, NVector p2, NVector q2) {
        int s = crossingSign(a, b, c, d);
        checkEdge(p1, q1);
        checkEdge(p2, q2);
        int h1 = halfAtCrossing(s, a, b, c, d, p1, q1), h2 = halfAtCrossing(s, a, b, c, d, p2, q2);
        if (h1 != h2) return h1 - h2;
        return -s * detCrossSign(p1, q1, p2, q2, a, b, c, d);
    }

    // 0 if the direction of p-q at the crossing point has an angle in [0, pi) from the direction of a-b, 1 otherwise
    private static int halfAtCrossing(int s, NVector a, NVector b, NVector c, NVector d, NVector p, NVector q) {
        int side = s * detCrossSign(a, b, p, q, a, b, c, d);
        return side > 0 || (side == 0 && crossDotSign(a, b, p, q) > 0) ? 0 : 1;
    }

    // the sign of det(xa x xb, ya x yb, (a x b) x (c x d)) = (x.n)(y.m) - (x.m)(y.n)
    private static int detCrossSign(NVector xa, NVector xb, NVector ya, NVector yb,
                                    NVector a, NVector b, NVector c, NVector d) {
        Interval[] x = crossI(xa, xb), y = crossI(ya, yb), n = crossI(a, b), m = crossI(c, d);
        int sign = dotI(x, n).mul(dotI(y, m)).sub(dotI(x, m).mul(dotI(y, n))).signum();
        if (sign != Interval.UNDECIDED) return sign;
        Summation[] xe = cross(xa, xb), ye = cross(ya, yb), ne = cross(a, b), me = cross(c, d);
        return diff(mul(dot(xe, ne), dot(ye, me)), mul(dot(xe, me), dot(ye, ne))).signum();
    }

    // 0 if the direction of o-a has an angle in [0, pi) from the reference direction r, 1 if in [pi, 2 pi): with
    // t(v) the tangent at o towards v, the angle is in (0, pi) if [o r a] > 0, and it is 0 if [o r a] = 0 and
    // t(r).t(a) > 0, where sign(t(r).t(a)) = sign(|o|^2 (r.a) - (o.r)(o.a))
    private static int half(NVector o, NVector a) {
        double ox = o.getX(), oy = o.getY(), oz = o.getZ(), ax = a.getX(), ay = a.getY(), az = a.getZ();
        int side, along;
        if (ox == 0 && oy == 0) {
            // r = (1, 0, 0): [o r a] = oz ay, and the tangent product is oz^2 ax
            side = (int) Math.signum(oz) * (int) Math.signum(ay);
            along = (int) Math.signum(ax);
        } else {
            // r = (0, 0, 1): [o r a] = oy ax - ox ay, and the tangent product is (ox^2 + oy^2) az - oz (ox ax + oy ay)
            side = Interval.product(oy, ax).sub(Interval.product(ox, ay)).signum();
            if (side == Interval.UNDECIDED) side = new Summation().addProduct(oy, ax).addProduct(-ox, ay).signum();
            along = 0;
            if (side == 0) {
                Interval i = Interval.product(ox, ox).add(Interval.product(oy, oy)).mul(Interval.of(az))
                        .sub(Interval.of(oz).mul(Interval.product(ox, ax).add(Interval.product(oy, ay))));
                along = i.signum();
                if (along == Interval.UNDECIDED) {
                    along = new Summation().addProduct(ox, ox, az).addProduct(oy, oy, az)
                            .addProduct(-oz, ox, ax).addProduct(-oz, oy, ay).signum();
                }
            }
        }
        return side > 0 || (side == 0 && along > 0) ? 0 : 1;
    }

    /**
     * Compares the positions p and q along the edge a-b: the angle from a to p with the angle from a to q, measured
     * along the great ellipse of the edge in the direction of b.
     *
     * <p>p and q are projected onto the great ellipse of the edge (along the normal of its plane). The result is
     * exact for projections that lie on the edge, or more generally less than half a turn apart.</p>
     *
     * @return -1, 0 or 1 if p comes before, at the same place as, or after q
     * @throws IllegalArgumentException if a and b coincide or are antipodal
     */
    public static int compareAlong(NVector a, NVector b, NVector p, NVector q) {
        checkEdge(a, b);
        // q follows p if (p x q).(a x b) > 0
        return -crossDotSign(p, q, a, b);
    }

    /**
     * Compares the position p with the crossing point of the edges a-b and c-d along the edge a-b, without
     * constructing the crossing point (see {@link #compareAlong(NVector, NVector, NVector, NVector)}).
     *
     * @return -1, 0 or 1 if p comes before, at the same place as, or after the crossing point
     * @throws IllegalArgumentException if the edges are degenerate, or do not cross
     */
    public static int compareAlong(NVector a, NVector b, NVector p, NVector c, NVector d) {
        int s = crossingSign(a, b, c, d);
        // x = s n x m with n = a x b and m = c x d; (p x x).n = s ((p.m)|n|^2 - (m.n)(p.n))
        Interval[] n = crossI(a, b), m = crossI(c, d);
        Interval v = dotI(p, m).mul(dotI(n, n)).sub(dotI(m, n).mul(dotI(p, n)));
        int sign = v.signum();
        if (sign == Interval.UNDECIDED) {
            Summation[] ne = cross(a, b), me = cross(c, d);
            sign = diff(mul(dot(p, me), dot(ne, ne)), mul(dot(me, ne), dot(p, ne))).signum();
        }
        return -s * sign;
    }

    /**
     * Compares the crossing points of the edge a-b with the edges c-d and e-f along the edge a-b, without
     * constructing them (see {@link #compareAlong(NVector, NVector, NVector, NVector)}).
     *
     * @return -1, 0 or 1 if the crossing with c-d comes before, at the same place as, or after the crossing with e-f
     * @throws IllegalArgumentException if the edges are degenerate, or a-b does not cross c-d and e-f
     */
    public static int compareAlong(NVector a, NVector b, NVector c, NVector d, NVector e, NVector f) {
        int s1 = crossingSign(a, b, c, d), s2 = crossingSign(a, b, e, f);
        // x1 = s1 n x m1, x2 = s2 n x m2, and (x1 x x2).n = s1 s2 det(n, m1, m2) |n|^2
        Interval[] n = crossI(a, b), m1 = crossI(c, d), m2 = crossI(e, f);
        int sign = dotI(n, crossI(m1, m2)).signum();
        if (sign == Interval.UNDECIDED) {
            sign = dot(cross(a, b), cross(cross(c, d), cross(e, f))).signum();
        }
        return -s1 * s2 * sign;
    }

    // the sign s for which s (a x b) x (c x d) is the crossing point of the edges
    private static int crossingSign(NVector a, NVector b, NVector c, NVector d) {
        if (edgeIntersection(a, b, c, d) != SegmentIntersection.CROSSING) {
            throw new IllegalArgumentException("The edges do not cross");
        }
        return orientation(c, d, a);
    }

    // ---------------------------------------------------------------------------------------------------------
    // Distances
    // ---------------------------------------------------------------------------------------------------------

    /**
     * Compares the angle between x and a with the angle between x and b (the angles between the normals).
     *
     * @return -1, 0 or 1 if a is closer to x than b, as close, or farther
     */
    public static int compareDistances(NVector x, NVector a, NVector b) {
        Interval da = dotI(x, a), db = dotI(x, b);
        int sa = da.signum(), sb = db.signum();
        if (sa != Interval.UNDECIDED && sb != Interval.UNDECIDED) {
            if (sa != sb) return sa > sb ? -1 : 1;
            int s = db.sqr().mul(dotI(a, a)).sub(da.sqr().mul(dotI(b, b))).signum();
            if (s != Interval.UNDECIDED) return sa >= 0 ? s : -s;
        }
        // cos(x, a) = (x.a) / (|x||a|); compare (x.a)/|a| with (x.b)/|b|
        Summation dae = dot(x, a), dbe = dot(x, b);
        sa = dae.signum();
        sb = dbe.signum();
        if (sa != sb) return sa > sb ? -1 : 1;
        int s = diff(mul(mul(dbe, dbe), dot(a, a)), mul(mul(dae, dae), dot(b, b))).signum();
        return sa >= 0 ? s : -s;
    }

    /**
     * Compares the angle between x and y with the angle r in [0, &pi;/2] whose squared sine is {@code sin2}.
     *
     * @param sin2 the squared sine of r, in [0, 1]
     * @return -1, 0 or 1 if the angle is less than, equal to, or greater than r
     * @throws IllegalArgumentException if {@code sin2} is not in [0, 1]
     */
    public static int compareDistance(NVector x, NVector y, double sin2) {
        checkSin2(sin2);
        int sd = sign(dotI(x, y), () -> dot(x, y));
        if (sd < 0) return 1;
        if (sd == 0) return sin2 == 1 ? 0 : 1;
        // the angle is below pi/2: compare sin^2 = |x x y|^2 / (|x|^2 |y|^2) with sin2
        Interval[] c = crossI(x, y);
        Interval v = dotI(c, c).sub(Interval.of(sin2).mul(dotI(x, x).mul(dotI(y, y))));
        int s = v.signum();
        if (s != Interval.UNDECIDED) return s;
        Summation[] ce = cross(x, y);
        return diff(dot(ce, ce), new Summation().addProduct(sin2, mul(dot(x, x), dot(y, y)))).signum();
    }

    /**
     * Compares the angular distance from x to the edge a-b (the smallest angle between x and a position on the
     * edge) with the angle r in [0, &pi;/2] whose squared sine is {@code sin2}.
     *
     * @param sin2 the squared sine of r, in [0, 1]
     * @return -1, 0 or 1 if the distance is less than, equal to, or greater than r
     * @throws IllegalArgumentException if a and b coincide or are antipodal, or {@code sin2} is not in [0, 1]
     */
    public static int compareEdgeDistance(NVector x, NVector a, NVector b, double sin2) {
        checkEdge(a, b);
        checkSin2(sin2);
        // the projection of x onto the plane of the edge is alpha a + beta b, with the signs of alpha and beta as in
        // onEdgeCoplanar; if it lies on the edge, the distance is the angle between x and the plane
        if (crossDotSign(x, b, a, b) >= 0 && crossDotSign(a, x, a, b) >= 0) {
            // sin^2 of the angle with the plane is (x.n)^2 / (|x|^2 |n|^2), n = a x b
            Interval[] n = crossI(a, b);
            Interval xn = dotI(x, n);
            int s = xn.sqr().sub(Interval.of(sin2).mul(dotI(x, x).mul(dotI(n, n)))).signum();
            if (s != Interval.UNDECIDED) return s;
            Summation[] ne = cross(a, b);
            Summation xne = dot(x, ne);
            return diff(mul(xne, xne), new Summation().addProduct(sin2, mul(dot(x, x), dot(ne, ne)))).signum();
        }
        // otherwise the closest position of the edge is an endpoint
        return Math.min(compareDistance(x, a, sin2), compareDistance(x, b, sin2));
    }

    // ---------------------------------------------------------------------------------------------------------
    // Helpers
    // ---------------------------------------------------------------------------------------------------------

    static void checkEdge(NVector a, NVector b) {
        if (crossIsZero(a, b)) {
            throw new IllegalArgumentException("The endpoints of an edge coincide or are antipodal: " + a + ", " + b);
        }
    }

    private static void checkSin2(double sin2) {
        if (!(sin2 >= 0 && sin2 <= 1)) {
            throw new IllegalArgumentException("The squared sine must be in [0, 1]: " + sin2);
        }
    }

    // is a x b exactly zero?
    private static boolean crossIsZero(NVector a, NVector b) {
        if (identical(a, b)) return true;
        return minorIsZero(a.getY(), a.getZ(), b.getY(), b.getZ())
                && minorIsZero(a.getZ(), a.getX(), b.getZ(), b.getX())
                && minorIsZero(a.getX(), a.getY(), b.getX(), b.getY());
    }

    // |fl(fl(p) - fl(q)) - (p - q)| <= (2u + u^2)(|p| + |q|) + 3 * 2^-1075 for products p and q of doubles; 3u on
    // the rounded products covers the rounding of the bound itself
    private static final double MINOR_ERRBOUND = 3.0 * U;

    // is ai bj - aj bi exactly zero?
    private static boolean minorIsZero(double ai, double aj, double bi, double bj) {
        double p = ai * bj, q = aj * bi;
        if (Math.abs(p - q) > MINOR_ERRBOUND * (Math.abs(p) + Math.abs(q)) + UNDERFLOW_MARGIN) return false;
        int s = Interval.product(ai, bj).sub(Interval.product(aj, bi)).signum();
        if (s == Interval.UNDECIDED) s = new Summation().addProduct(ai, bj).addProduct(-aj, bi).signum();
        return s == 0;
    }

    // for b = t a with t != 0: the sign of t
    private static int directionSign(NVector a, NVector b) {
        double ax = Math.abs(a.getX()), ay = Math.abs(a.getY()), az = Math.abs(a.getZ());
        if (ax >= ay && ax >= az) return (int) (Math.signum(a.getX()) * Math.signum(b.getX()));
        if (ay >= az) return (int) (Math.signum(a.getY()) * Math.signum(b.getY()));
        return (int) (Math.signum(a.getZ()) * Math.signum(b.getZ()));
    }

    // the sign of (p x q).(r x s) = (p.r)(q.s) - (p.s)(q.r)
    private static int crossDotSign(NVector p, NVector q, NVector r, NVector s) {
        int sign = dotI(p, r).mul(dotI(q, s)).sub(dotI(p, s).mul(dotI(q, r))).signum();
        if (sign != Interval.UNDECIDED) return sign;
        if (identical(p, q) || identical(r, s)) return 0;
        return diff(mul(dot(p, r), dot(q, s)), mul(dot(p, s), dot(q, r))).signum();
    }

    // the same coordinates: then a x b is exactly zero
    private static boolean identical(NVector a, NVector b) {
        return a == b || (a.getX() == b.getX() && a.getY() == b.getY() && a.getZ() == b.getZ());
    }

    private interface ExactValue {
        Summation get();
    }

    private static int sign(Interval filter, ExactValue exact) {
        int s = filter.signum();
        return s != Interval.UNDECIDED ? s : exact.get().signum();
    }

    // exact a.(b x c)
    static Summation det(NVector a, NVector b, NVector c) {
        double ax = a.getX(), ay = a.getY(), az = a.getZ();
        double bx = b.getX(), by = b.getY(), bz = b.getZ();
        double cx = c.getX(), cy = c.getY(), cz = c.getZ();
        return new Summation()
                .addProduct(ax, by, cz).addProduct(-ax, bz, cy)
                .addProduct(ay, bz, cx).addProduct(-ay, bx, cz)
                .addProduct(az, bx, cy).addProduct(-az, by, cx);
    }

    // interval arithmetic on vectors

    static Interval dotI(NVector a, NVector b) {
        return Interval.product(a.getX(), b.getX()).add(Interval.product(a.getY(), b.getY()))
                .add(Interval.product(a.getZ(), b.getZ()));
    }

    static Interval dotI(NVector a, Interval[] v) {
        return Interval.of(a.getX()).mul(v[0]).add(Interval.of(a.getY()).mul(v[1])).add(Interval.of(a.getZ()).mul(v[2]));
    }

    static Interval dotI(Interval[] u, Interval[] v) {
        return u[0].mul(v[0]).add(u[1].mul(v[1])).add(u[2].mul(v[2]));
    }

    static Interval[] crossI(NVector a, NVector b) {
        double ax = a.getX(), ay = a.getY(), az = a.getZ(), bx = b.getX(), by = b.getY(), bz = b.getZ();
        return new Interval[]{minorI(ay, bz, az, by), minorI(az, bx, ax, bz), minorI(ax, by, ay, bx)};
    }

    // products below this magnitude may have inexact fma errors
    private static final double MINOR_UNDERFLOW_GUARD = 0x1p-968;

    // an interval of width about one ulp of the result that contains p q - r s: the products are p q = x + ex and
    // r s = y + ey with the exact errors ex and ey of fma, so p q - r s = (x - y) + (ex - ey). The cross products
    // of nearby vectors cancel; this keeps their relative error small
    static Interval minorI(double p, double q, double r, double s) {
        double x = p * q, y = r * s;
        if (Math.abs(x) < MINOR_UNDERFLOW_GUARD || Math.abs(y) < MINOR_UNDERFLOW_GUARD) {
            return Interval.product(p, q).sub(Interval.product(r, s));
        }
        double ex = Math.fma(p, q, -x), ey = Math.fma(r, s, -y);
        return Interval.difference(x, y).add(Interval.difference(ex, ey));
    }

    static Interval[] crossI(Interval[] u, Interval[] v) {
        return new Interval[]{
                u[1].mul(v[2]).sub(u[2].mul(v[1])),
                u[2].mul(v[0]).sub(u[0].mul(v[2])),
                u[0].mul(v[1]).sub(u[1].mul(v[0]))};
    }

    // exact arithmetic on vectors

    static Summation dot(NVector a, NVector b) {
        return new Summation().addProduct(a.getX(), b.getX()).addProduct(a.getY(), b.getY())
                .addProduct(a.getZ(), b.getZ());
    }

    static Summation dot(NVector a, Summation[] v) {
        return new Summation().addProduct(a.getX(), v[0]).addProduct(a.getY(), v[1]).addProduct(a.getZ(), v[2]);
    }

    static Summation dot(Summation[] u, Summation[] v) {
        return new Summation().addProduct(u[0], v[0]).addProduct(u[1], v[1]).addProduct(u[2], v[2]);
    }

    static Summation[] cross(NVector a, NVector b) {
        double ax = a.getX(), ay = a.getY(), az = a.getZ(), bx = b.getX(), by = b.getY(), bz = b.getZ();
        return new Summation[]{
                new Summation().addProduct(ay, bz).addProduct(-az, by),
                new Summation().addProduct(az, bx).addProduct(-ax, bz),
                new Summation().addProduct(ax, by).addProduct(-ay, bx)};
    }

    static Summation[] cross(Summation[] u, Summation[] v) {
        return new Summation[]{
                diff(mul(u[1], v[2]), mul(u[2], v[1])),
                diff(mul(u[2], v[0]), mul(u[0], v[2])),
                diff(mul(u[0], v[1]), mul(u[1], v[0]))};
    }

    static Summation mul(Summation x, Summation y) {
        return new Summation().addProduct(x, y);
    }

    static Summation diff(Summation x, Summation y) {
        return new Summation().add(1, x).add(-1, y);
    }
}
