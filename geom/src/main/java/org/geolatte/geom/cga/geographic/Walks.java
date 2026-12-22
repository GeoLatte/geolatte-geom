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

package org.geolatte.geom.cga.geographic;

import org.geolatte.geom.SegmentIntersection;

import java.util.SplittableRandom;
import java.util.function.Predicate;

import static org.geolatte.geom.cga.geographic.exact.EllipsoidPredicates.*;

/**
 * Point location on the ellipsoid by walks: the exact count of the rings that a path crosses.
 *
 * <p>A ring bounds the region to its left, L(ring). The polygons of a geometry are valid, so for a polygon P with k
 * rings, 1<sub>P</sub> = &Sigma;<sub>rings</sub> 1<sub>L(ring)</sub> &minus; (k &minus; 1): this is 1 inside P,
 * and 0 in a hole and outside the exterior ring. The number of polygons that contain a point (its depth) is thus a
 * sum over the rings, plus a constant, and it changes by &plusmn;1 where a path crosses a ring.</p>
 *
 * <p>A <b>walk</b> from a position u to a position v (not the same, not antipodal) follows the edge u-v, shifted
 * by an infinitesimal &epsilon; to its right, and shortened by an infinitesimal &delta; &gt;&gt; &epsilon; at both
 * ends. Shifted like this, the walk passes no vertex: a vertex on the great ellipse of u-v lies to the left of the
 * walk. So a ring edge a-b is crossed if a and b lie on different sides, with orientation 0 counting as left, and
 * if the point X where the edge meets the great ellipse lies strictly between u and v; X is the endpoint with
 * orientation 0, or the proper crossing point. X at u or at v is not counted: the edges through u and v are
 * crossed by the shifted walk at a distance of order &epsilon; from them, beyond the shortened ends. See
 * {@link #crossing}.</p>
 *
 * <p>The walk starts at a point near u in the direction of v rotated infinitesimally clockwise (to the right), and
 * ends at a point near v in the direction of u rotated infinitesimally counterclockwise: so it starts in the
 * sector at u that contains the direction d<sup>&minus;</sup> of v, and ends in the sector at v that contains the
 * direction d<sup>+</sup> of u (see {@link #sector}). Where no ring passes through u or v, these are the depths at
 * u and v themselves.</p>
 */
final class Walks {

    private Walks() {
    }

    /**
     * The change of the indicator of the region to the left of a ring, where the walk from u to v crosses its edge
     * a-b (see the class documentation)
     *
     * @return 1 if the walk enters the region to the left of the edge, -1 if it leaves it, 0 if it does not cross
     * the edge
     */
    static int crossing(NVector u, NVector v, NVector a, NVector b) {
        int oa = orientation(u, v, a), ob = orientation(u, v, b);
        boolean la = oa >= 0, lb = ob >= 0;
        if (la == lb) return 0;
        // the edge goes from one side of the walk to the other; the ring's interior lies to the left of the edge,
        // so an edge from the left of the walk to its right has the interior ahead
        int sign = la ? 1 : -1;
        if (oa == 0 || ob == 0) {
            NVector x = oa == 0 ? a : b;
            return onEdge(u, v, x) && !samePosition(x, u) && !samePosition(x, v) ? sign : 0;
        }
        return edgeIntersection(u, v, a, b) == SegmentIntersection.CROSSING ? sign : 0;
    }

    /**
     * Is the direction of the target, rotated infinitesimally clockwise (d<sup>&minus;</sup>), inside the region to
     * the left of the ring near its vertex i? This region is the open wedge from the direction of vertex i + 1
     * counterclockwise to the direction of vertex i - 1.
     *
     * @param vs     a closed ring, {@code vs[n] == vs[0]}
     * @param target a position that is not vertex i, nor antipodal to it
     */
    static boolean inside(NVector[] vs, int i, NVector target) {
        int n = vs.length - 1;
        NVector v = vs[i], out = vs[i + 1], in = vs[i == 0 ? n - 1 : i - 1];
        // d- lies just before the target: inside if the target is after `out`, and at most at `in`
        return compareDirections(v, out, target) != 0 && cyclicLessOrEqual(v, out, target, in);
    }

    /**
     * Is the angle from the direction of base to the direction of x (counterclockwise, in [0, 2&pi;)) at most that
     * from base to y? All are directions at o, of positions that are not o, nor antipodal to it.
     */
    static boolean cyclicLessOrEqual(NVector o, NVector base, NVector x, NVector y) {
        boolean xAfter = compareDirections(o, base, x) <= 0, yAfter = compareDirections(o, base, y) <= 0;
        if (xAfter != yAfter) return xAfter;
        return compareDirections(o, x, y) <= 0;
    }

    /**
     * The box of the edge u-v, for querying the edges that a walk may cross
     */
    static double[] box(NVector u, NVector v) {
        double[] box = new double[6];
        BoxTree.edgeBox(u, v, box, 0);
        return box;
    }

    /**
     * A reference position that is not rejected: positions taken uniformly on the sphere, from a fixed seed, so the
     * result is reproducible. A rejected set of positions on finitely many edges has measure zero, so this ends.
     */
    static NVector reference(Predicate<NVector> rejected) {
        return reference(rejected, Integer.MAX_VALUE);
    }

    /**
     * A reference position that is not rejected, as {@link #reference(Predicate)}, among at most the given number of
     * positions: for a rejected set that need not have measure zero.
     *
     * @return the position, or null if all were rejected
     */
    static NVector reference(Predicate<NVector> rejected, int attempts) {
        SplittableRandom random = new SplittableRandom(0x6e7665637409L);
        for (int i = 0; i < attempts; i++) {
            double lon = 360 * random.nextDouble() - 180;
            double lat = Math.toDegrees(Math.asin(2 * random.nextDouble() - 1));
            NVector p = NVector.of(lon, lat);
            if (!rejected.test(p)) return p;
        }
        return null;
    }

    /**
     * The sector at a position o with sorted outgoing directions (to their targets): the index i of the direction
     * after which (counterclockwise) the direction of the target, rotated infinitesimally counterclockwise
     * ({@code plus}) or clockwise, lies.
     *
     * @param targets the targets of the directions, sorted by {@link org.geolatte.geom.cga.geographic.exact
     *                .EllipsoidPredicates#compareDirections}; not empty
     */
    static int sector(NVector o, NVector[] targets, NVector target, boolean plus) {
        int k = targets.length;
        int last = -1;
        for (int i = 0; i < k; i++) {
            int c = compareDirections(o, targets[i], target);
            if (c < 0 || (plus && c == 0)) last = i;
            else break;
        }
        return last < 0 ? k - 1 : last;
    }
}
