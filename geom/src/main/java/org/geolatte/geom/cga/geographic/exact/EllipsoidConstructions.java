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

    private EllipsoidConstructions() {
    }

    /**
     * Returns the crossing point of the edges a-b and c-d, exactly rounded.
     *
     * <p>The exact crossing point is X = s (a &times; b) &times; (c &times; d), with s = orientation(c, d, a)
     * (see {@link EllipsoidPredicates#edgeIntersection}). Its components, polynomials of degree 4 in the components
     * of the input, are computed exactly, multiplied by the power of two that brings the largest one into [1, 2),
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
        Summation[] x = EllipsoidPredicates.cross(EllipsoidPredicates.cross(a, b), EllipsoidPredicates.cross(c, d));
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
}
