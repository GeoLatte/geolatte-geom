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

import org.geolatte.geom.cga.geographic.exact.EllipsoidPredicates;
import org.geolatte.geom.cga.geographic.exact.SnapPredicates;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;

import static org.geolatte.geom.cga.geographic.exact.EllipsoidPredicates.antipodal;
import static org.geolatte.geom.cga.geographic.exact.EllipsoidPredicates.samePosition;

/**
 * Exact Douglas&ndash;Peucker simplification of lines and rings on the ellipsoid, for the buffer: the part of the
 * path that a great elliptic arc (chord) replaces lies within the angle &psi; between normals of that chord, and the
 * chord within &psi; of that part, decided exactly. With &psi; = h / &rho;, where &rho; bounds the length of a great
 * elliptic arc per radian of the angle between the normals of its ends, the two are within distance h of each other.
 *
 * <p>Testing the dropped vertices is not enough, as it is in the plane: the band of half-width &psi; around a great
 * ellipse is not convex, so an edge between two vertices in the band can leave it (two vertices 9 m from the
 * equator and 179.6&deg; apart are joined by an arc that is 2.5 km from it in the middle). A chord a-b is therefore
 * kept only if (see {@code docs/geographic-buffer.md}, &sect;5):</p>
 * <ul>
 *     <li>it is shorter than &pi; &minus; 4&psi;;</li>
 *     <li>every dropped vertex lies within &psi; of the chord;</li>
 *     <li>no edge of the replaced part has a point farther than &psi; from the great ellipse of the chord.</li>
 * </ul>
 */
final class GeographicSimplifier {

    /**
     * The vertices of a ring or line that simplification keeps, and per chord (from a kept vertex to the next one,
     * for a ring the last one back to the first) whether it cut off a vertex strictly to its left, and to its right.
     */
    static final class Simplified {
        final int[] kept;
        final boolean[] left, right;

        Simplified(int[] kept, boolean[] left, boolean[] right) {
            this.kept = kept;
            this.left = left;
            this.right = right;
        }
    }

    private final double sin2;
    private final double angle;

    /**
     * @param angle the tolerance, as an angle between normals in radians, below &pi;/2
     */
    GeographicSimplifier(double angle) {
        this.angle = angle;
        double s = Math.sin(angle);
        this.sin2 = s * s;
    }

    /**
     * @param vs       the positions, without repeated consecutive positions; for a ring closed, the first repeated
     *                 at the end
     * @param closed   whether it is a ring
     * @param keepEnds whether to keep the first and last arc of a line
     * @return the simplification, or null if it drops no vertex, or the ring or line collapses
     */
    Simplified simplify(NVector[] vs, boolean closed, boolean keepEnds) {
        int last = vs.length - 1;
        if (last < 2) return null;
        boolean[] keep = new boolean[vs.length];
        keep[0] = keep[last] = true;
        if (keepEnds && last >= 2) {
            keep[1] = keep[last - 1] = true;
            run(vs, 1, last - 1, keep);
        } else {
            run(vs, 0, last, keep);
        }
        int end = closed ? last - 1 : last;
        int[] kept = new int[end + 1];
        int count = 0;
        for (int i = 0; i <= end; i++) {
            if (!keep[i]) continue;
            if (count > 0 && samePosition(vs[i], vs[kept[count - 1]])) continue;
            kept[count++] = i;
        }
        if (closed) {
            while (count > 1 && samePosition(vs[kept[count - 1]], vs[0])) count--;
            if (count < 3) return null;
        } else {
            if (kept[count - 1] != last) kept[count - 1] = last;
            if (count < 2) return null;
        }
        if (count == end + 1) return null;
        kept = Arrays.copyOf(kept, count);
        int chords = closed ? count : count - 1;
        boolean[] left = new boolean[chords], right = new boolean[chords];
        for (int t = 0; t < chords; t++) {
            int u = kept[t], w = t + 1 < count ? kept[t + 1] : last;
            for (int v = u + 1; v < w; v++) {
                int o = EllipsoidPredicates.orientation(vs[u], vs[w], vs[v]);
                if (o > 0) left[t] = true;
                if (o < 0) right[t] = true;
            }
        }
        // consecutive kept positions must not be antipodal
        for (int t = 0; t < chords; t++) {
            int u = kept[t], w = t + 1 < count ? kept[t + 1] : last;
            if (antipodal(vs[u], vs[w])) return null;
        }
        return new Simplified(kept, left, right);
    }

    // marks the vertices to keep between i and j (both kept)
    private void run(NVector[] vs, int i, int j, boolean[] keep) {
        Deque<int[]> stack = new ArrayDeque<>();
        stack.push(new int[]{i, j});
        while (!stack.isEmpty()) {
            int[] range = stack.pop();
            int a = range[0], b = range[1];
            if (b - a < 2) continue;
            int far = farthest(vs, a, b);
            int split = -1;
            if (samePosition(vs[a], vs[b]) || antipodal(vs[a], vs[b])) {
                split = far;
            } else if (!allWithin(vs, a, b, far)) {
                split = far;
            }
            if (split < 0) continue;
            keep[split] = true;
            stack.push(new int[]{a, split});
            stack.push(new int[]{split, b});
        }
    }

    // far: the vertex strictly between a and b farthest from the arc, by the approximate distance
    private boolean allWithin(NVector[] vs, int a, int b, int far) {
        // a cheap rejection first
        if (approximateDistance(vs[far], vs[a], vs[b]) > 2 * angle + 1e-15) return false;
        // the azimuths of the replaced part along the chord stay within a half turn
        if (!(GeographicOffsets.angle(vs[a], vs[b]) < Math.PI - 4 * angle - 1e-9)) return false;
        for (int v = a + 1; v < b; v++) {
            if (EllipsoidPredicates.compareEdgeDistance(vs[v], vs[a], vs[b], sin2) > 0) return false;
        }
        // the edges between them: the band around the great ellipse of the chord is not convex
        for (int v = a; v < b; v++) {
            if (SnapPredicates.chordExceeds(vs[a], vs[b], vs[v], vs[v + 1], sin2)) return false;
        }
        return true;
    }

    // the vertex strictly between a and b farthest from the arc a-b, approximately; the middle one on ties
    private static int farthest(NVector[] vs, int a, int b) {
        int best = (a + b) >>> 1;
        double max = -1;
        double[] u = BoxTree.unit(vs[a]), w = BoxTree.unit(vs[b]);
        for (int v = a + 1; v < b; v++) {
            double dist = approximateDistance(vs[v], vs[a], vs[b], u, w);
            if (dist > max) {
                max = dist;
                best = v;
            }
        }
        return best;
    }

    // the angle from x to the arc a-b, approximately (from x to a if the arc degenerates)
    private static double approximateDistance(NVector x, NVector a, NVector b) {
        return approximateDistance(x, a, b, BoxTree.unit(a), BoxTree.unit(b));
    }

    // the same, with the unit vectors u and w of a and b
    private static double approximateDistance(NVector x, NVector a, NVector b, double[] u, double[] w) {
        double[] p = BoxTree.unit(x);
        double nx = u[1] * w[2] - u[2] * w[1], ny = u[2] * w[0] - u[0] * w[2], nz = u[0] * w[1] - u[1] * w[0];
        double nn = Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (nn > 1e-300) {
            // inside the lune of the arc if a x p and p x b point along n
            double ap = nx * (u[1] * p[2] - u[2] * p[1]) + ny * (u[2] * p[0] - u[0] * p[2])
                    + nz * (u[0] * p[1] - u[1] * p[0]);
            double pb = nx * (p[1] * w[2] - p[2] * w[1]) + ny * (p[2] * w[0] - p[0] * w[2])
                    + nz * (p[0] * w[1] - p[1] * w[0]);
            if (ap >= 0 && pb >= 0) return Math.asin(Math.min(1, Math.abs(p[0] * nx + p[1] * ny + p[2] * nz) / nn));
        }
        return Math.min(GeographicOffsets.angle(x, a), GeographicOffsets.angle(x, b));
    }
}
