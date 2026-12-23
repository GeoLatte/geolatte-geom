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
import org.geolatte.geom.cga.geographic.NVector;

/**
 * Floating point filters for {@link SnapPredicates#envelopeOrientation} and
 * {@link SnapPredicates#compareFootDistances}, with proven bounds on the error of the computed value
 * ({@code docs/geographic-kernel.md}, &sect;3.5). They return {@link Interval#UNDECIDED} when the bound does not
 * separate the value from zero, and the interval and exact stages of the predicates follow unchanged.
 *
 * <ul>
 *   <li>A normal, of the edge or of two positions, is {@link EllipsoidConstructions#normal}: each computed component
 *   within e<sub>i</sub> of the exact one (&sect;3.4).</li>
 *   <li>The dot product of a position with a normal is within 4.001 u &Sigma;|x&#770;<sub>i</sub>
 *   n&#770;<sub>i</sub>| + 1.001 &Sigma;|x&#770;<sub>i</sub>| e<sub>i</sub> + &eta; of the exact one (&sect;3.4);
 *   that of two positions within 5.1 u &Sigma;|x&#770;<sub>i</sub> y&#770;<sub>i</sub>| + &eta;; that of two normals
 *   within &Sigma;|w&#770;<sub>i</sub>| e<sub>i</sub> + &Sigma;f<sub>i</sub> (|n&#770;<sub>i</sub>| +
 *   e<sub>i</sub>) + 3.001 u &Sigma;|w&#770;<sub>i</sub> n&#770;<sub>i</sub>| + &eta;.</li>
 *   <li>The length of a position is within a relative 4u of its computed length.</li>
 *   <li>A sum or product of two values within errors adds the products of the values and errors, and u times the
 *   computed result for its rounding.</li>
 *   <li>The bound is computed in floating point with at most 40 roundings in a row; the factor 1 + 2<sup>&minus;45</sup>
 *   covers them six times over.</li>
 * </ul>
 *
 * <p>Like {@link HeightFilter}, the filters leave vectors without exact errors ({@link NVector#hasErrors()} false),
 * and edges whose normal has all components below 2<sup>&minus;450</sup>, to the other stages.</p>
 */
final class SnapFilter {

    private static final double U = 0x1p-53;
    // covers the rounding of the bounds themselves
    private static final double SLACK = 0x1p-45;
    // the absolute errors of underflow
    private static final double ETA = 0x1p-1000;
    private static final double MIN_NORMAL = 0x1p-450;
    // the length of a position lies within this relative error of its computed length
    private static final double LENGTH = 4 * U;

    private SnapFilter() {
    }

    /**
     * The sign of |x|[y z n] + |y|[z x n] + |z|[x y n], with n = a &times; d, as {@link
     * SnapPredicates#envelopeOrientation}, if the filter decides it
     *
     * @return -1, 1 or {@link Interval#UNDECIDED}
     */
    static int envelopeOrientation(NVector a, NVector d, NVector x, NVector y, NVector z) {
        if (!a.hasErrors() || !d.hasErrors() || !x.hasErrors() || !y.hasErrors() || !z.hasErrors()) {
            return Interval.UNDECIDED;
        }
        double[] n = new double[3], e = new double[3];
        EllipsoidConstructions.normal(a, d, n, e);
        if (Math.max(Math.abs(n[0]), Math.max(Math.abs(n[1]), Math.abs(n[2]))) < MIN_NORMAL) {
            return Interval.UNDECIDED;
        }
        double[] w = new double[3], f = new double[3];
        double value = 0, terms = 0, bound = 0;
        for (int k = 0; k < 3; k++) {
            // the term |p| [q r n] of the cyclic order (x, y, z)
            NVector p = k == 0 ? x : k == 1 ? y : z, q = k == 0 ? y : k == 1 ? z : x, r = k == 0 ? z : k == 1 ? x : y;
            EllipsoidConstructions.normal(q, r, w, f);
            double g = w[0] * n[0] + w[1] * n[1] + w[2] * n[2];
            double sum = Math.abs(w[0] * n[0]) + Math.abs(w[1] * n[1]) + Math.abs(w[2] * n[2]);
            double eg = Math.abs(w[0]) * e[0] + Math.abs(w[1]) * e[1] + Math.abs(w[2]) * e[2]
                    + f[0] * (Math.abs(n[0]) + e[0]) + f[1] * (Math.abs(n[1]) + e[1]) + f[2] * (Math.abs(n[2]) + e[2])
                    + 3.001 * U * sum + ETA;
            double l = length(p), t = l * g;
            value += t;
            terms += Math.abs(t);
            bound += (1 + LENGTH) * l * eg + LENGTH * l * Math.abs(g) + U * Math.abs(t);
        }
        // the two roundings of the sum of the terms
        bound = (bound + 2.001 * U * terms + ETA) * (1 + SLACK);
        if (value > bound) return 1;
        if (value < -bound) return -1;
        return Interval.UNDECIDED;
    }

    /**
     * Compares the distances from the foot F of s on the edge a-d to s and to t, as {@link
     * SnapPredicates#compareFootDistances}, if the filter decides it: by the sign of (F.s) |t| - (F.t) |s|, with
     * F.s = |s|<sup>2</sup> |n|<sup>2</sup> - (s.n)<sup>2</sup> and F.t = (s.t) |n|<sup>2</sup> - (s.n)(t.n)
     *
     * @return -1 if s is nearer to F than t, 1 if it is farther, or {@link Interval#UNDECIDED}
     */
    static int compareFootDistances(NVector a, NVector d, NVector s, NVector t) {
        if (!a.hasErrors() || !d.hasErrors() || !s.hasErrors() || !t.hasErrors()) return Interval.UNDECIDED;
        double[] n = new double[3], e = new double[3];
        EllipsoidConstructions.normal(a, d, n, e);
        if (Math.max(Math.abs(n[0]), Math.max(Math.abs(n[1]), Math.abs(n[2]))) < MIN_NORMAL) {
            return Interval.UNDECIDED;
        }
        double sx = s.getX(), sy = s.getY(), sz = s.getZ(), tx = t.getX(), ty = t.getY(), tz = t.getZ();
        // |n|^2
        double nn = n[0] * n[0] + n[1] * n[1] + n[2] * n[2];
        double enn = 2 * (Math.abs(n[0]) * e[0] + Math.abs(n[1]) * e[1] + Math.abs(n[2]) * e[2])
                + e[0] * e[0] + e[1] * e[1] + e[2] * e[2] + 3.001 * U * nn + ETA;
        // s.n and t.n
        double gs = sx * n[0] + sy * n[1] + sz * n[2], es = positionDotError(sx, sy, sz, n, e);
        double gt = tx * n[0] + ty * n[1] + tz * n[2], et = positionDotError(tx, ty, tz, n, e);
        // |s|^2, s.t and |t|^2
        double ss = sx * sx + sy * sy + sz * sz, ess = 5.1 * U * ss + ETA;
        double tt = tx * tx + ty * ty + tz * tz;
        double st = sx * tx + sy * ty + sz * tz;
        double est = 5.1 * U * (Math.abs(sx * tx) + Math.abs(sy * ty) + Math.abs(sz * tz)) + ETA;
        // F.s = |s|^2 |n|^2 - (s.n)^2
        double p1 = ss * nn, p2 = gs * gs, fs = p1 - p2;
        double efs = ss * enn + nn * ess + ess * enn + 2 * Math.abs(gs) * es + es * es
                + U * (Math.abs(p1) + Math.abs(p2) + Math.abs(fs)) + ETA;
        // F.t = (s.t) |n|^2 - (s.n)(t.n)
        double q1 = st * nn, q2 = gs * gt, ft = q1 - q2;
        double eft = Math.abs(st) * enn + nn * est + est * enn + Math.abs(gs) * et + Math.abs(gt) * es + es * et
                + U * (Math.abs(q1) + Math.abs(q2) + Math.abs(ft)) + ETA;
        // (F.s) |t| - (F.t) |s|
        double ls = Math.sqrt(ss), lt = Math.sqrt(tt);
        double r1 = fs * lt, r2 = ft * ls, value = r1 - r2;
        double bound = ((1 + LENGTH) * lt * efs + LENGTH * lt * Math.abs(fs)
                + (1 + LENGTH) * ls * eft + LENGTH * ls * Math.abs(ft)
                + U * (Math.abs(r1) + Math.abs(r2) + Math.abs(value)) + ETA) * (1 + SLACK);
        if (value > bound) return -1;
        if (value < -bound) return 1;
        return Interval.UNDECIDED;
    }

    // the length of the rounded components of a position
    private static double length(NVector p) {
        double x = p.getX(), y = p.getY(), z = p.getZ();
        return Math.sqrt(x * x + y * y + z * z);
    }

    // the bound on the error of the computed dot product of a position with a normal (docs/geographic-kernel.md,
    // section 3.4)
    private static double positionDotError(double x, double y, double z, double[] n, double[] e) {
        double ax = Math.abs(x), ay = Math.abs(y), az = Math.abs(z);
        return 4.001 * U * (ax * Math.abs(n[0]) + ay * Math.abs(n[1]) + az * Math.abs(n[2]))
                + 1.001 * (ax * e[0] + ay * e[1] + az * e[2]) + ETA;
    }
}
