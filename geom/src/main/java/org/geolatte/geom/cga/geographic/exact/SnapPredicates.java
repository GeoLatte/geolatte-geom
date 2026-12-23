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
import org.geolatte.geom.cga.geographic.NVector;

import java.util.function.Supplier;

import static org.geolatte.geom.cga.geographic.exact.EllipsoidPredicates.*;

/**
 * Exact predicates for snap rounding: decisions about the sites near an edge a-d, as used by the snap rounding of
 * {@code docs/geographic-snap-rounding.md}.
 *
 * <p>Distances are angles between normals, as in {@link EllipsoidPredicates}. With n = a &times; d, the
 * <i>azimuth</i> of a position is the angle along the great ellipse of the edge, from a towards d, of its projection
 * onto the plane of the edge; its <i>height</i> h is its signed angle with that plane, and its <i>foot</i> F the
 * point of the great ellipse at its azimuth. Several predicates compare angles involving unit vectors; their signs
 * contain square roots of the squared lengths of the vectors, and are decided exactly by comparing squares.</p>
 *
 * <p>Every predicate first evaluates its expression in interval arithmetic, and only if that is inconclusive
 * computes the sign exactly. The derivations are in {@code docs/geographic-snap-rounding.md}, &sect;4, &sect;6 and
 * &sect;9. The envelope orientation and the comparison of foot distances, which the snap rounding evaluates for every
 * site near an edge, have a floating point filter with a proven error bound before that ({@link SnapFilter});
 * the heights have {@link HeightFilter}.</p>
 */
public final class SnapPredicates {

    private SnapPredicates() {
    }

    /**
     * Decides which of three positions near the edge a-d, in increasing azimuth, are nearest to the points of the
     * great ellipse of the edge: the sign of |x|[y z n] + |y|[z x n] + |z|[x y n], with n = a &times; d. This is
     * the orientation of the projections of the unit vectors of x, y and z onto the plane of the edge.
     *
     * @return 1 if y is strictly nearer than x and z to the point of the great ellipse that is equidistant from x
     * and z (between them), 0 if it is as near, and -1 if it is farther
     * @throws IllegalArgumentException if a and d coincide or are antipodal
     */
    public static int envelopeOrientation(NVector a, NVector d, NVector x, NVector y, NVector z) {
        checkEdge(a, d);
        int f = SnapFilter.envelopeOrientation(a, d, x, y, z);
        if (f != Interval.UNDECIDED) return f;
        Interval[] n = crossI(a, d);
        Interval xx = dotI(x, x), yy = dotI(y, y), zz = dotI(z, z);
        Interval v = dotI(crossI(y, z), n).mul(RootSigns.sqrt(xx))
                .add(dotI(crossI(z, x), n).mul(RootSigns.sqrt(yy)))
                .add(dotI(crossI(x, y), n).mul(RootSigns.sqrt(zz)));
        int s = v.signum();
        if (s != Interval.UNDECIDED) return s;
        Summation[] ne = cross(a, d);
        return RootSigns.sign(dot(cross(y, z), ne), dot(x, x), dot(cross(z, x), ne), dot(y, y),
                dot(cross(x, y), ne), dot(z, z));
    }

    /**
     * Compares the absolute heights of x and y above the plane of the edge a-d.
     *
     * @return -1, 0 or 1 if x lies closer to the plane than y, as close, or farther
     * @throws IllegalArgumentException if a and d coincide or are antipodal
     */
    public static int compareHeights(NVector a, NVector d, NVector x, NVector y) {
        checkEdge(a, d);
        // sin^2 h = (p.n)^2 / (|p|^2 |n|^2)
        Interval[] n = crossI(a, d);
        int s = dotI(x, n).sqr().mul(dotI(y, y)).sub(dotI(y, n).sqr().mul(dotI(x, x))).signum();
        if (s != Interval.UNDECIDED) return s;
        Summation[] ne = cross(a, d);
        Summation xn = dot(x, ne), yn = dot(y, ne);
        return diff(mul(mul(xn, xn), dot(y, y)), mul(mul(yn, yn), dot(x, x))).signum();
    }

    /**
     * Compares the absolute height of x above the plane of the edge a-d (its distance to the great ellipse of the
     * edge) with the angle r in [0, &pi;/2] whose squared sine is {@code sin2}.
     *
     * @return -1, 0 or 1 if the distance is less than, equal to, or greater than r
     * @throws IllegalArgumentException if a and d coincide or are antipodal, or {@code sin2} is not in [0, 1]
     */
    public static int compareHeight(NVector a, NVector d, NVector x, double sin2) {
        checkEdge(a, d);
        checkSin2(sin2);
        HeightFilter filter = HeightFilter.of(a, d);
        if (filter != null) {
            int f = filter.compare(x, HeightFilter.sqrtLo(sin2), HeightFilter.sqrtHi(sin2));
            if (f != 0) return f;
        }
        Interval[] n = crossI(a, d);
        int s = dotI(x, n).sqr().sub(Interval.of(sin2).mul(dotI(x, x)).mul(dotI(n, n))).signum();
        if (s != Interval.UNDECIDED) return s;
        Summation[] ne = cross(a, d);
        Summation xn = dot(x, ne);
        return diff(mul(xn, xn), new Summation().addProduct(sin2, mul(dot(x, x), dot(ne, ne)))).signum();
    }

    /**
     * Compares the distances from the foot F of s on the edge a-d to s and to t.
     *
     * @return -1, 0 or 1 if s is nearer to F than t, as near, or farther
     * @throws IllegalArgumentException if a and d coincide or are antipodal
     */
    public static int compareFootDistances(NVector a, NVector d, NVector s, NVector t) {
        checkEdge(a, d);
        int f = SnapFilter.compareFootDistances(a, d, s, t);
        if (f != Interval.UNDECIDED) return f;
        // F = s (n.n) - n (s.n); cos(F, s) - cos(F, t) has the sign of (F.s) |t| - (F.t) |s|, with
        // F.s = |s|^2 |n|^2 - (s.n)^2 and F.t = (s.t) |n|^2 - (s.n)(t.n)
        Interval[] n = crossI(a, d);
        Interval nn = dotI(n, n), sn = dotI(s, n), ss = dotI(s, s), tt = dotI(t, t);
        Interval fs = ss.mul(nn).sub(sn.sqr()), ft = dotI(s, t).mul(nn).sub(sn.mul(dotI(t, n)));
        int sign = fs.mul(RootSigns.sqrt(tt)).sub(ft.mul(RootSigns.sqrt(ss))).signum();
        if (sign != Interval.UNDECIDED) return -sign;
        Summation[] ne = cross(a, d);
        Summation nne = dot(ne, ne), sne = dot(s, ne), sse = dot(s, s);
        Summation fse = diff(mul(sse, nne), mul(sne, sne));
        Summation fte = diff(mul(dot(s, t), nne), mul(sne, dot(t, ne)));
        return -RootSigns.sign(fse, dot(t, t), new Summation().add(-1, fte), sse);
    }

    /**
     * Compares the distance from x (and y) to the point B of the great ellipse of the edge a-d that is equidistant
     * from x and y, with the angle r in [0, &pi;/2) whose squared sine is {@code sin2}. B is the point
     * n &times; (x&#770; &minus; y&#770;), with n = a &times; d: going in the direction of the edge, the point where x
     * stops being nearer than y. For positions near the edge with x before y it is the equidistant point between
     * them.
     *
     * @return -1, 0 or 1 if the distance is less than, equal to, or greater than r
     * @throws IllegalArgumentException if a and d coincide or are antipodal, x and y have the same unit vector, or
     *                                  {@code sin2} is not in [0, 1)
     */
    public static int compareBisectorDistance(NVector a, NVector d, NVector x, NVector y, double sin2) {
        checkEdge(a, d);
        if (!(sin2 >= 0 && sin2 < 1)) throw new IllegalArgumentException("The squared sine must be in [0, 1): " + sin2);
        // z = n x (x |y| - y |x|) has z.x = |x| g with g = [n x y], so cos(B, x) = g / |z|, where
        // |z|^2 = X + sqrt(SU) Y with S = |x|^2, U = |y|^2, X = 2|n|^2 SU - U (n.x)^2 - S (n.y)^2 and
        // Y = 2 (n.x)(n.y) - 2 |n|^2 (x.y). The distance is at most r iff g > 0 and g^2 >= (1 - sin2) |z|^2.
        Interval[] n = crossI(a, d);
        Interval g = dotI(n, crossI(x, y));
        int sg = g.signum();
        if (sg == Interval.UNDECIDED) sg = dot(cross(a, d), cross(x, y)).signum();
        if (sg <= 0) return 1;
        Interval c = Interval.of(1).sub(Interval.of(sin2));
        Interval nn = dotI(n, n), nx = dotI(x, n), ny = dotI(y, n), ss = dotI(x, x), uu = dotI(y, y);
        Interval bigX = Interval.of(2).mul(nn).mul(ss).mul(uu).sub(uu.mul(nx.sqr())).sub(ss.mul(ny.sqr()));
        Interval bigY = Interval.of(2).mul(nx).mul(ny).sub(Interval.of(2).mul(nn).mul(dotI(x, y)));
        Interval v = c.mul(bigX).sub(g.sqr()).add(c.mul(bigY).mul(RootSigns.sqrt(ss.mul(uu))));
        int s = v.signum();
        if (s != Interval.UNDECIDED) return s;
        Summation[] ne = cross(a, d);
        Summation ce = new Summation().add(1).add(-sin2);
        Summation ge = dot(ne, cross(x, y));
        Summation nne = dot(ne, ne), nxe = dot(x, ne), nye = dot(y, ne), sse = dot(x, x), uue = dot(y, y);
        Summation bigXe = new Summation().addProduct(2.0, mul(mul(nne, sse), uue))
                .add(-1, mul(uue, mul(nxe, nxe))).add(-1, mul(sse, mul(nye, nye)));
        Summation bigYe = new Summation().addProduct(2.0, mul(nxe, nye)).addProduct(-2.0, mul(nne, dot(x, y)));
        return RootSigns.sign(diff(mul(ce, bigXe), mul(ge, ge)), mul(ce, bigYe), mul(sse, uue));
    }

    /**
     * Decides whether q lies on the chord b-c, or strictly between the edge a-d and the chord, at the azimuth of q:
     * whether q violates the empty sliver condition for the chord ({@code docs/geographic-snap-rounding.md},
     * Lemma 4). The azimuth of q must lie strictly between those of b and c, and q must not lie on the great
     * ellipse of the edge; otherwise the result is false.
     *
     * @throws IllegalArgumentException if a and d, or b and c, coincide or are antipodal
     */
    public static boolean belowChord(NVector a, NVector d, NVector b, NVector c, NVector q) {
        checkEdge(b, c);
        if (compareAlong(a, d, b, q) >= 0 || compareAlong(a, d, q, c) >= 0) return false;
        int sq = orientation(a, d, q);
        if (sq == 0) return false;
        // with m = b x c, the point Z of the chord's great ellipse at the azimuth of q is +-(m x (n x q)), and
        // Z.F = -(m.n) |q x n|^2; Z.n and m.F both equal mF = (n.n)(m.q) - (q.n)(m.n), so the side of Z is
        // -sign(m.n) sign(mF), and q lies between F and Z (or on Z) iff sign(m.q) sign(mF) >= 0
        Interval[] n = crossI(a, d), m = crossI(b, c);
        Interval mnI = dotI(m, n), mqI = dotI(q, m);
        Summation[][] exact = new Summation[2][];
        Supplier<Summation[]> ne = () -> exact[0] != null ? exact[0] : (exact[0] = cross(a, d));
        Supplier<Summation[]> me = () -> exact[1] != null ? exact[1] : (exact[1] = cross(b, c));
        int mn = sign(mnI, () -> dot(me.get(), ne.get()));
        int mf = sign(dotI(n, n).mul(mqI).sub(dotI(q, n).mul(mnI)),
                () -> diff(mul(dot(ne.get(), ne.get()), dot(q, me.get())),
                        mul(dot(q, ne.get()), dot(me.get(), ne.get()))));
        if (mf == 0 || -mn * mf != sq) return false;
        int mq = sign(mqI, () -> dot(q, me.get()));
        return mq * mf >= 0;
    }

    /**
     * Decides whether a point of the chord b-c lies farther than the angle r in [0, &pi;/2] whose squared sine is
     * {@code sin2} from the great ellipse of the edge a-d.
     *
     * @throws IllegalArgumentException if a and d, or b and c, coincide or are antipodal, or {@code sin2} is not in
     *                                  [0, 1]
     */
    public static boolean chordExceeds(NVector a, NVector d, NVector b, NVector c, double sin2) {
        checkEdge(b, c);
        checkEdge(a, d);
        checkSin2(sin2);
        HeightFilter filter = HeightFilter.of(a, d);
        if (filter != null) {
            double lo = HeightFilter.sqrtLo(sin2), hi = HeightFilter.sqrtHi(sin2);
            if (filter.compare(b, lo, hi) > 0 || filter.compare(c, lo, hi) > 0) return true;
            // the sine of the height along the chord is at most that at its ends divided by cos(theta / 2), for the
            // angle theta of the chord (docs/geographic-kernel.md, section 3.4)
            double ends = Math.max(filter.upper(b), filter.upper(c));
            if (ends < lo * HeightFilter.halfAngleCosLo(b, c) * (1 - 0x1p-40)) return false;
        }
        if (compareHeight(a, d, b, sin2) > 0 || compareHeight(a, d, c, sin2) > 0) return true;
        // along the chord, p.n is sinusoidal; it has an extremum inside the chord iff its derivatives at b and c,
        // the signs of [m b n] and [m c n] with m = b x c, are opposite; its absolute value there is
        // |m x n| / (|m| |n|)
        Interval[] n = crossI(a, d), m = crossI(b, c);
        Summation[][] exact = new Summation[2][];
        Supplier<Summation[]> ne = () -> exact[0] != null ? exact[0] : (exact[0] = cross(a, d));
        Supplier<Summation[]> me = () -> exact[1] != null ? exact[1] : (exact[1] = cross(b, c));
        int sb = sign(dotI(crossI(m, vector(b)), n), () -> dot(cross(me.get(), vectorE(b)), ne.get()));
        int sc = sign(dotI(crossI(m, vector(c)), n), () -> dot(cross(me.get(), vectorE(c)), ne.get()));
        if (sb * sc >= 0) return false;
        Interval[] mxn = crossI(m, n);
        int s = dotI(mxn, mxn).sub(Interval.of(sin2).mul(dotI(m, m)).mul(dotI(n, n))).signum();
        if (s == Interval.UNDECIDED) {
            Summation[] mxne = cross(me.get(), ne.get());
            s = diff(dot(mxne, mxne), new Summation().addProduct(sin2, mul(dot(me.get(), me.get()),
                    dot(ne.get(), ne.get())))).signum();
        }
        return s > 0;
    }

    // ---------------------------------------------------------------------------------------------------------

    private static void checkSin2(double sin2) {
        if (!(sin2 >= 0 && sin2 <= 1)) throw new IllegalArgumentException("The squared sine must be in [0, 1]: " + sin2);
    }

    private static int sign(Interval filter, Supplier<Summation> exact) {
        int s = filter.signum();
        return s != Interval.UNDECIDED ? s : exact.get().signum();
    }

    private static Interval[] vector(NVector v) {
        return v.enclosure();
    }

    private static Summation[] vectorE(NVector v) {
        return v.exact();
    }
}
