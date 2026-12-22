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

import org.geolatte.geom.cga.geographic.NVector;

/**
 * A floating point filter for the height of positions above the plane of an edge a-d: proven bounds on the sine of
 * the angle between a position x and the plane, |x&middot;n| / (|x| |n|) with n = a &times; d, for the exact vectors
 * ({@code docs/geographic-kernel.md}, &sect;3.4).
 *
 * <ul>
 *   <li>The normal is computed as the interval filter {@code crossI} does: each product of rounded components as
 *   p + e with the exact error e = fma(p<sub>1</sub>, p<sub>2</sub>, &minus;p), plus the products with the exact
 *   errors of the rounded components. Each computed component n&#770;<sub>i</sub> is then within
 *   e<sub>i</sub> = 2.001 u |n&#770;<sub>i</sub>| + 24 u&sup2; (|p| + |q|) + &eta; of the exact one, so the normals
 *   of short edges keep their relative accuracy.</li>
 *   <li>The dot product x&#770;&middot;n&#770; of the rounded components is within
 *   E = 4.001 u &Sigma;|x&#770;<sub>i</sub> n&#770;<sub>i</sub>| + 1.001 &Sigma;|x&#770;<sub>i</sub>|
 *   e<sub>i</sub> + &eta; of x&middot;n, and |n| within &Sigma;e<sub>i</sub> of |n&#770;|.</li>
 *   <li>Every other step is a sum, product, quotient or square root of non-negative numbers, with at most a few
 *   roundings of a relative u = 2<sup>&minus;53</sup> each. The factor 1 &plusmn; 2<sup>&minus;45</sup> after
 *   each step covers them, and makes the bounds one-sided.</li>
 *   <li>&eta; = 2<sup>&minus;1000</sup> covers the absolute errors of underflow.</li>
 * </ul>
 *
 * <p>A vector whose components have no exact errors ({@link NVector#hasErrors()} is false, for products below
 * 2<sup>&minus;968</sup>) gives no filter for its edges, nor does a normal whose components all lie below
 * 2<sup>&minus;450</sup>. The positions have components of at least 1/4 (see {@link NVector}).</p>
 */
final class HeightFilter {

    private static final double U = 0x1p-53;
    // covers the rounding of each step of the bounds: at most ten roundings of a relative u, 25 times over
    private static final double SLACK = 0x1p-45;
    // the absolute errors of underflow
    private static final double ETA = 0x1p-1000;
    // a normal with a larger component has a sum of squares above 2^-900, which the squares that underflow do not
    // change measurably
    private static final double MIN_NORMAL = 0x1p-450;

    // the computed normal, the sum of the bounds on the errors of its components, and bounds on its length
    private final double nx, ny, nz, ex, ey, ez, nLo, nHi;

    private HeightFilter(double nx, double ny, double nz, double ex, double ey, double ez) {
        this.nx = nx;
        this.ny = ny;
        this.nz = nz;
        this.ex = ex;
        this.ey = ey;
        this.ez = ez;
        double length = Math.sqrt(nx * nx + ny * ny + nz * nz), error = up(ex + ey + ez);
        this.nHi = up(up(length) + error);
        this.nLo = down(down(length) - error);
    }

    /**
     * @return the filter for the edge a-d, or null if there is none
     */
    static HeightFilter of(NVector a, NVector d) {
        if (!a.hasErrors() || !d.hasErrors()) return null;
        double ax = a.getX(), ay = a.getY(), az = a.getZ(), axe = a.getXError(), aye = a.getYError();
        double dx = d.getX(), dy = d.getY(), dz = d.getZ(), dxe = d.getXError(), dye = d.getYError();
        double[] e = new double[3];
        double nx = minor(ay, aye, dz, 0, az, 0, dy, dye, e, 0);
        double ny = minor(az, 0, dx, dxe, ax, axe, dz, 0, e, 1);
        double nz = minor(ax, axe, dy, dye, ay, aye, dx, dxe, e, 2);
        if (Math.max(Math.abs(nx), Math.max(Math.abs(ny), Math.abs(nz))) < MIN_NORMAL) return null;
        return new HeightFilter(nx, ny, nz, e[0], e[1], e[2]);
    }

    // p1 p2 - q1 q2 for the factors p1 + e1, p2 + e2, q1 + e3 and q2 + e4, whose errors e are exact; a bound on the
    // error of the result goes to err[k]
    private static double minor(double p1, double e1, double p2, double e2, double q1, double e3, double q2, double e4,
                                double[] err, int k) {
        double p = p1 * p2, q = q1 * q2;
        double ep = Math.fma(p1, p2, -p), eq = Math.fma(q1, q2, -q);
        double t = p - q;
        double w = (ep - eq) + (p1 * e2 + e1 * p2) - (q1 * e4 + e3 * q2);
        double n = t + w;
        err[k] = up(2.001 * U * Math.abs(n) + 24 * U * U * (Math.abs(p) + Math.abs(q)) + ETA);
        return n;
    }

    /**
     * Compares the height of x above the plane of the edge with the angle r in [0, &pi;/2] whose sine is between
     * the bounds.
     *
     * @return -1 or 1 if the height is certainly less or greater than r, 0 if the filter does not decide
     */
    int compare(NVector x, double sinLo, double sinHi) {
        double xx = x.getX(), xy = x.getY(), xz = x.getZ();
        double g = Math.abs(xx * nx + xy * ny + xz * nz);
        double error = error(xx, xy, xz);
        double length = Math.sqrt(xx * xx + xy * xy + xz * xz);
        if (g > error && down(down(g - error) / up(up(length) * nHi)) > sinHi) return 1;
        if (nLo > 0 && up(up(g + error) / down(down(length) * nLo)) < sinLo) return -1;
        return 0;
    }

    /**
     * @return a lower bound on the sine of the height of x above the plane of the edge, possibly 0
     */
    double lower(NVector x) {
        double xx = x.getX(), xy = x.getY(), xz = x.getZ();
        double g = Math.abs(xx * nx + xy * ny + xz * nz), error = error(xx, xy, xz);
        if (!(g > error)) return 0;
        double length = Math.sqrt(xx * xx + xy * xy + xz * xz);
        return down(down(g - error) / up(up(length) * nHi));
    }

    /**
     * @return an upper bound on the sine of the height of x above the plane of the edge; infinite if there is none
     */
    double upper(NVector x) {
        if (!(nLo > 0)) return Double.POSITIVE_INFINITY;
        double xx = x.getX(), xy = x.getY(), xz = x.getZ();
        double g = Math.abs(xx * nx + xy * ny + xz * nz);
        double length = Math.sqrt(xx * xx + xy * xy + xz * xz);
        return up(up(g + error(xx, xy, xz)) / down(down(length) * nLo));
    }

    // a bound on the error of the computed x.n
    private double error(double xx, double xy, double xz) {
        double ax = Math.abs(xx), ay = Math.abs(xy), az = Math.abs(xz);
        double s = ax * Math.abs(nx) + ay * Math.abs(ny) + az * Math.abs(nz);
        double t = ax * ex + ay * ey + az * ez;
        return up(4.001 * U * s + 1.001 * t + ETA);
    }

    /**
     * Compares the angle between x and y with the angle r in [0, &pi;/2] whose sine is between the bounds: by the
     * sign of x&middot;y, then by sin &theta; = |x &times; y| / (|x| |y|), with the normal of this filter for the edge
     * x-y.
     *
     * <p>The dot product of the rounded components is within 2.01 u &Sigma;|x&#770;<sub>i</sub>
     * y&#770;<sub>i</sub>| of that of the exact ones, and its computation adds at most &gamma;<sub>3</sub> times the
     * same sum: 5.1 u covers both.</p>
     *
     * @return -1 or 1 if the angle is certainly less or greater than r, 0 if the filter does not decide
     */
    static int compareDistance(NVector x, NVector y, double sinLo, double sinHi) {
        double xx = x.getX(), xy = x.getY(), xz = x.getZ(), yx = y.getX(), yy = y.getY(), yz = y.getZ();
        double dot = xx * yx + xy * yy + xz * yz;
        double sum = Math.abs(xx * yx) + Math.abs(xy * yy) + Math.abs(xz * yz);
        double error = up(5.1 * U * sum + ETA);
        // beyond a quarter turn: farther than any r in [0, pi/2), and than pi/2 itself
        if (dot < -error) return 1;
        if (!(dot > error)) return 0;
        HeightFilter n = of(x, y);
        if (n == null) return 0;
        double lx = Math.sqrt(xx * xx + xy * xy + xz * xz), ly = Math.sqrt(yx * yx + yy * yy + yz * yz);
        if (down(n.nLo / up(up(lx) * up(ly))) > sinHi) return 1;
        if (up(n.nHi / down(down(lx) * down(ly))) < sinLo) return -1;
        return 0;
    }

    /**
     * @return bounds on the square root of sin2: the largest double below it and the smallest above it
     */
    static double sqrtLo(double sin2) {
        return Math.nextDown(Math.sqrt(sin2));
    }

    static double sqrtHi(double sin2) {
        return Math.nextUp(Math.sqrt(sin2));
    }

    /**
     * @return a lower bound on cos(&theta;/2) for the angle &theta; between b and c, or 0
     */
    static double halfAngleCosLo(NVector b, NVector c) {
        double bx = b.getX(), by = b.getY(), bz = b.getZ(), cx = c.getX(), cy = c.getY(), cz = c.getZ();
        double bb = Math.sqrt(bx * bx + by * by + bz * bz), cc = Math.sqrt(cx * cx + cy * cy + cz * cz);
        // the computed cosine is within 14u of the exact one: the dot product within 5u |b||c| (the components are
        // within a relative u of the exact ones, plus three roundings), the lengths within 7u, the division u; 1e-14
        // covers that
        double cos = (bx * cx + by * cy + bz * cz) / (bb * cc) - 1e-14;
        double half = down((1 + cos) / 2);
        return half > 0 ? down(Math.sqrt(half)) : 0;
    }

    private static double up(double v) {
        return v * (1 + SLACK);
    }

    private static double down(double v) {
        return v * (1 - SLACK);
    }
}
