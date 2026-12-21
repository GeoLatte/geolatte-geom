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
import org.geolatte.geom.cga.exact.Summation;
import org.geolatte.geom.cga.geographic.NVector;

import java.math.BigDecimal;
import java.math.MathContext;

/**
 * Constructions on positions of the ellipsoid with exactly rounded results.
 *
 * <p>Edges are great elliptic arcs, as in {@link EllipsoidPredicates}.</p>
 */
public final class EllipsoidConstructions {

    /**
     * The largest angle in radians between the vector returned by {@link #crossing} and the exact crossing point:
     * u (1 + 2<sup>&minus;50</sup>) with u = 2<sup>&minus;53</sup>, about 0.71 nm on the WGS 84 ellipsoid
     * ({@code docs/geographic-snap-bound.md}, &sect;8).
     */
    public static final double CROSSING_ERROR = 1.1103e-16;

    /**
     * The largest angle between a result of {@link #bisector} and the exact point: 1.12&middot;10<sup>&minus;16</sup>
     * (a unit vector computed to 80 digits, rounded componentwise to doubles).
     */
    public static final double BISECTOR_ERROR = 1.12e-16;

    private static final MathContext MC = new MathContext(80);

    private EllipsoidConstructions() {
    }

    /**
     * Returns the crossing point of the edges a-b and c-d, exactly rounded.
     *
     * <p>The exact crossing point is X = s (a &times; b) &times; (c &times; d), with s = orientation(c, d, a)
     * (see {@link EllipsoidPredicates#edgeIntersection}). Its components, polynomials of degree 4 in the components
     * of the input, are computed exactly as [abd] c &minus; [abc] d, multiplied by the power of two that brings the largest one into [1, 2),
     * and rounded to the nearest doubles. Every component therefore has a relative error of at most u, and the
     * direction is within {@link #CROSSING_ERROR} of X.</p>
     *
     * @return the crossing point; it carries no longitude and latitude
     * @throws IllegalArgumentException if an edge is degenerate, or the edges do not cross
     */
    public static NVector crossing(NVector a, NVector b, NVector c, NVector d) {
        if (EllipsoidPredicates.edgeIntersection(a, b, c, d) != SegmentIntersection.CROSSING) {
            throw new IllegalArgumentException("The edges do not cross");
        }
        int s = EllipsoidPredicates.orientation(c, d, a);
        // (a x b) x (c x d) = [a b d] c - [a b c] d: two determinants, and six products with a component
        Summation[] u = EllipsoidPredicates.times(c, EllipsoidPredicates.det(a, b, d));
        Summation[] v = EllipsoidPredicates.times(d, EllipsoidPredicates.det(a, b, c));
        Summation[] x = new Summation[3];
        for (int i = 0; i < 3; i++) x[i] = EllipsoidPredicates.diff(u[i], v[i]);
        int[] signs = new int[3];
        int exponent = Integer.MIN_VALUE;
        for (int i = 0; i < 3; i++) {
            signs[i] = x[i].signum();
            if (signs[i] != 0) exponent = Math.max(exponent, x[i].getExponent());
        }
        // the planes of crossing edges are different, so x is not zero
        double[] r = new double[3];
        for (int i = 0; i < 3; i++) {
            r[i] = signs[i] == 0 ? 0 : s * x[i].round(-exponent);
        }
        return new NVector(r[0], r[1], r[2]);
    }

    /**
     * Returns the crossing point of the edges a-b and c-d as an exact vector: s (a &times; b) &times; (c &times; d)
     * with s = orientation(c, d, a), computed as in {@link #crossing}. Its length depends on the edges; its direction
     * is the crossing point.
     *
     * @throws IllegalArgumentException if an edge is degenerate, or the edges do not cross
     */
    public static Summation[] crossingVector(NVector a, NVector b, NVector c, NVector d) {
        if (EllipsoidPredicates.edgeIntersection(a, b, c, d) != SegmentIntersection.CROSSING) {
            throw new IllegalArgumentException("The edges do not cross");
        }
        int s = EllipsoidPredicates.orientation(c, d, a);
        Summation[] u = EllipsoidPredicates.times(c, EllipsoidPredicates.det(a, b, d));
        Summation[] v = EllipsoidPredicates.times(d, EllipsoidPredicates.det(a, b, c));
        Summation[] x = new Summation[3];
        for (int i = 0; i < 3; i++) x[i] = s > 0 ? EllipsoidPredicates.diff(u[i], v[i]) : EllipsoidPredicates.diff(v[i], u[i]);
        return x;
    }

    /**
     * Returns the point of the great ellipse through a and b at a quarter turn from the point p of that ellipse, in
     * the direction from a to b, as an exact vector: (a &times; b) &times; p.
     *
     * @param p an exact vector in the plane of a and b, not zero
     * @throws IllegalArgumentException if a and b coincide or are antipodal
     */
    public static Summation[] quarterVector(NVector a, NVector b, Summation[] p) {
        EllipsoidPredicates.checkEdge(a, b);
        return EllipsoidPredicates.cross(EllipsoidPredicates.cross(a, b), p);
    }

    /**
     * Rounds an exact vector to doubles, as a function of its direction only: the components are divided by the
     * absolute value of the largest one, and each quotient is rounded to the nearest double. Two exact vectors that
     * differ by a positive factor give the same result. Every component has a relative error of at most u, so the
     * direction is within {@link #CROSSING_ERROR} of that of the vector.
     *
     * @return the rounded vector, whose largest component is 1 or -1; it carries no longitude and latitude
     * @throws IllegalArgumentException if the vector is zero
     */
    public static NVector round(Summation[] x) {
        int largest = -1;
        Summation max = null;
        for (int i = 0; i < 3; i++) {
            if (x[i].signum() == 0) continue;
            Summation abs = x[i].signum() > 0 ? x[i] : EllipsoidPredicates.diff(new Summation(), x[i]);
            if (max == null || EllipsoidPredicates.diff(abs, max).signum() > 0) {
                max = abs;
                largest = i;
            }
        }
        if (largest < 0) throw new IllegalArgumentException("The vector is zero");
        double[] r = new double[3];
        for (int i = 0; i < 3; i++) {
            r[i] = i == largest ? x[i].signum() : x[i].signum() == 0 ? 0 : Summation.roundQuotient(x[i], max);
        }
        return new NVector(r[0], r[1], r[2]);
    }

    /**
     * Returns the point of the great ellipse through a and b at a quarter turn from a, on the side of b, exactly
     * rounded: (a &times; b) &times; a. It lies on the edge a-b if and only if the edge is at least a quarter turn
     * long.
     *
     * <p>The components, polynomials of degree 3, are computed exactly and rounded once, as in {@link #crossing}, so
     * the direction is within {@link #CROSSING_ERROR} of the exact point. Unlike the sum of the two unit vectors,
     * this is well-conditioned for an edge close to a half turn.</p>
     *
     * @return the point; it carries no longitude and latitude
     * @throws IllegalArgumentException if a and b coincide or are antipodal
     */
    public static NVector quarter(NVector a, NVector b) {
        EllipsoidPredicates.checkEdge(a, b);
        Summation[] x = EllipsoidPredicates.cross(EllipsoidPredicates.cross(a, b), a.exact());
        int exponent = Integer.MIN_VALUE;
        for (int i = 0; i < 3; i++) if (x[i].signum() != 0) exponent = Math.max(exponent, x[i].getExponent());
        double[] r = new double[3];
        for (int i = 0; i < 3; i++) r[i] = x[i].signum() == 0 ? 0 : x[i].round(-exponent);
        return new NVector(r[0], r[1], r[2]);
    }

    /**
     * Returns the point of the edge a-d that is equidistant from the positions b and c, as a unit vector within
     * {@link #BISECTOR_ERROR} of it.
     *
     * <p>The points of the great ellipse of the edge that are equidistant from b and c are &plusmn;n &times;
     * (b&#770; &minus; c&#770;), with n = a &times; d; the result is the one on the edge. For nearby b and c, the
     * difference of the unit vectors cancels to a size comparable to their distance, so it is computed in
     * {@code BigDecimal} with 80 digits and the result is rounded to doubles once.</p>
     *
     * @return the equidistant point; it carries no longitude and latitude
     * @throws IllegalArgumentException if a and d coincide or are antipodal, b and c have the same unit vector, or
     *                                  no point of the edge is equidistant from b and c
     */
    public static NVector bisector(NVector a, NVector d, NVector b, NVector c) {
        EllipsoidPredicates.checkEdge(a, d);
        BigDecimal[] av = big(a), dv = big(d), bv = big(b), cv = big(c);
        BigDecimal[] n = cross(av, dv);
        BigDecimal lb = dot(bv, bv).sqrt(MC), lc = dot(cv, cv).sqrt(MC);
        BigDecimal[] w = new BigDecimal[3];
        for (int i = 0; i < 3; i++) w[i] = bv[i].multiply(lc, MC).subtract(cv[i].multiply(lb, MC), MC);
        BigDecimal[] v = cross(n, w);
        BigDecimal len = dot(v, v).sqrt(MC);
        if (len.signum() == 0) throw new IllegalArgumentException("b and c are equidistant from all points of the edge");
        // v lies on the edge iff (a x v).n >= 0 and (v x d).n >= 0
        int s;
        if (dot(cross(av, v), n).signum() >= 0 && dot(cross(v, dv), n).signum() >= 0) {
            s = 1;
        } else if (dot(cross(av, v), n).signum() <= 0 && dot(cross(v, dv), n).signum() <= 0) {
            s = -1;
        } else {
            throw new IllegalArgumentException("No point of the edge is equidistant from b and c");
        }
        double[] r = new double[3];
        for (int i = 0; i < 3; i++) r[i] = s * v[i].divide(len, MC).doubleValue();
        return new NVector(r[0], r[1], r[2]);
    }

    private static BigDecimal[] big(NVector v) {
        // the exact components
        BigDecimal r = new BigDecimal(v.getR());
        return new BigDecimal[]{r.multiply(new BigDecimal(v.getC())), r.multiply(new BigDecimal(v.getS())),
                new BigDecimal(v.getZ())};
    }

    private static BigDecimal dot(BigDecimal[] u, BigDecimal[] v) {
        return u[0].multiply(v[0], MC).add(u[1].multiply(v[1], MC), MC).add(u[2].multiply(v[2], MC), MC);
    }

    private static BigDecimal[] cross(BigDecimal[] u, BigDecimal[] v) {
        return new BigDecimal[]{
                u[1].multiply(v[2], MC).subtract(u[2].multiply(v[1], MC), MC),
                u[2].multiply(v[0], MC).subtract(u[0].multiply(v[2], MC), MC),
                u[0].multiply(v[1], MC).subtract(u[1].multiply(v[0], MC), MC)};
    }
}
