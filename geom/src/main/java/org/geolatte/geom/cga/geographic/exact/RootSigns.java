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

import org.geolatte.geom.cga.exact.Interval;
import org.geolatte.geom.cga.exact.Summation;

import static org.geolatte.geom.cga.geographic.exact.EllipsoidPredicates.diff;
import static org.geolatte.geom.cga.geographic.exact.EllipsoidPredicates.mul;

/**
 * Exact signs of expressions with square roots: A + B&radic;C, &alpha;&radic;X + &beta;&radic;Y and
 * &alpha;&radic;X + &beta;&radic;Y + &gamma;&radic;Z, with A, B, C, &alpha;, &beta;, &gamma;, X, Y and Z exact sums
 * and C, X, Y, Z &ge; 0. Such expressions arise from the unit vectors of n-vectors, whose lengths are square roots
 * of exact sums ({@code docs/geographic-snap-rounding.md}, &sect;9).
 *
 * <p>The exact signs follow from the signs of the terms, and else from the sign of a difference of squares: the
 * sign of A + B&radic;C with A and B of opposite signs is sign(A) sign(A&sup2; &minus; B&sup2;C). A sum of three
 * roots is first reduced to that form by squaring once more.</p>
 */
final class RootSigns {

    private RootSigns() {
    }

    /**
     * An interval that contains the square root of every non-negative value of x
     */
    static Interval sqrt(Interval x) {
        double lo = x.lo() <= 0 ? 0 : Math.nextDown(Math.sqrt(x.lo()));
        double hi = x.hi() <= 0 ? 0 : Math.nextUp(Math.sqrt(x.hi()));
        return Interval.of(lo, hi);
    }

    /**
     * @return the sign of a + b &radic;c, for c &ge; 0
     */
    static int sign(Summation a, Summation b, Summation c) {
        int sa = a.signum(), sb = c.signum() == 0 ? 0 : b.signum();
        if (sb == 0) return sa;
        if (sa == 0) return sb;
        if (sa == sb) return sa;
        return sa * diff(mul(a, a), mul(mul(b, b), c)).signum();
    }

    /**
     * @return the sign of &alpha; &radic;x + &beta; &radic;y, for x, y &ge; 0
     */
    static int sign(Summation alpha, Summation x, Summation beta, Summation y) {
        int sa = x.signum() == 0 ? 0 : alpha.signum(), sb = y.signum() == 0 ? 0 : beta.signum();
        if (sb == 0) return sa;
        if (sa == 0) return sb;
        if (sa == sb) return sa;
        return sa * diff(mul(mul(alpha, alpha), x), mul(mul(beta, beta), y)).signum();
    }

    /**
     * @return the sign of &alpha; &radic;x + &beta; &radic;y + &gamma; &radic;z, for x, y, z &ge; 0
     */
    static int sign(Summation alpha, Summation x, Summation beta, Summation y, Summation gamma, Summation z) {
        int sp = sign(alpha, x, beta, y), sg = z.signum() == 0 ? 0 : gamma.signum();
        if (sg == 0) return sp;
        if (sp == 0) return sg;
        if (sp == sg) return sp;
        // compare P = alpha sqrt(x) + beta sqrt(y) with |gamma| sqrt(z):
        // P^2 - gamma^2 z = alpha^2 x + beta^2 y - gamma^2 z + 2 alpha beta sqrt(xy)
        Summation a = new Summation().addProduct(mul(alpha, alpha), x).addProduct(mul(beta, beta), y)
                .add(-1, mul(mul(gamma, gamma), z));
        Summation b = new Summation().addProduct(2.0, mul(alpha, beta));
        int s = sign(a, b, mul(x, y));
        return s == 0 ? 0 : s > 0 ? sp : sg;
    }
}
