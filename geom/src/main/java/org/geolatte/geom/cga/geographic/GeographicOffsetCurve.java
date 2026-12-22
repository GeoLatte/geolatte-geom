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

import org.geolatte.geom.SegmentIntersection;
import org.geolatte.geom.cga.BufferParameters;
import org.geolatte.geom.cga.geographic.exact.EllipsoidConstructions;
import org.geolatte.geom.cga.geographic.exact.EllipsoidPredicates;

import java.util.ArrayList;
import java.util.List;

import static org.geolatte.geom.cga.geographic.exact.EllipsoidPredicates.antipodal;
import static org.geolatte.geom.cga.geographic.exact.EllipsoidPredicates.orientation;

/**
 * The raw offset curve of a closed path on the ellipsoid, to the right of the path, as in the planar
 * {@code OffsetCurve}: offset arcs joined at the vertices by round arcs, mitres or bevels at outside turns, caps at the
 * ends of lines, and through the vertex at inside turns. Turns, and whether the offset arcs at an inside turn cross,
 * are decided exactly on the normals.
 *
 * <p>The curve is the path plus the boundaries of its <em>pieces</em>, as chains: per arc of the path the
 * quadrilateral (start, its offset points, end), and per vertex the chain from the vertex through the points of the
 * curve at that vertex (the join) and back. The pieces are recorded, so that the winding number of the curves at a
 * reference position can be computed exactly ({@link GeographicBuffer}). Each piece comes with a position that
 * provably lies outside the region its chain sweeps: its winding number is counted relative to that position
 * ({@code docs/geographic-buffer.md}, &sect;2.4).</p>
 */
final class GeographicOffsetCurve {

    private static final byte STRAIGHT = 0, INSIDE = 1, SHORTCUT = 2, OUTSIDE = 3, REVERSAL = 4, CAP = 5, SPIKE = 6;
    // a spike that comes near more arcs than this is long
    private static final int NEAR = 8;

    private final GeographicOffsets offsets;
    private final BufferParameters parameters;
    /** the quantum of round arcs, in degrees */
    private final double quantum;
    /** the radius of joins and caps */
    private final double r;

    // the path
    private NVector[] p;
    private int k;
    private int capA, capB;
    // per arc j (from vertex j to vertex j + 1): the azimuths at its ends, and its offset points
    private double[] azS, azE;
    private NVector[][] off;
    private double[] depth;
    private Piece[] quads;
    private byte[] kind;
    private int shortcuts, spikes;
    private BoxTree arcTree;

    // the curve being built, and where its pieces go
    private List<NVector> out;
    private List<Piece> sink;
    private final List<Piece> pieces = new ArrayList<>();

    /**
     * A piece: a closed chain, and a position outside the region that the chain sweeps, at which its winding number
     * is taken to be 0: the antipode of its vertex, or of a point near the middle of its arc. The region lies within
     * a normal angle of 0.8 rad of that vertex or arc, and the position is farther away
     * ({@code docs/geographic-buffer.md}, &sect;2.4).
     */
    static final class Piece {
        final NVector[] chain;
        final NVector outside;

        Piece(NVector[] chain, NVector outside) {
            this.chain = chain;
            this.outside = outside;
        }

        /** The chains of the pieces. */
        static List<NVector[]> chains(List<Piece> pieces) {
            List<NVector[]> result = new ArrayList<>(pieces.size());
            for (Piece p : pieces) result.add(p.chain);
            return result;
        }
    }

    /**
     * The curve of a chunk of a path with long spikes, with its pieces.
     */
    static final class Chunk {
        final NVector[] curve;
        final List<Piece> pieces;

        Chunk(NVector[] curve, List<Piece> pieces) {
            this.curve = curve;
            this.pieces = pieces;
        }
    }

    GeographicOffsetCurve(GeographicOffsets offsets, BufferParameters parameters) {
        this.offsets = offsets;
        this.parameters = parameters;
        this.quantum = 90.0 / parameters.getQuadrantSegments();
        this.r = offsets.reduced;
    }

    /**
     * The pieces of the curves computed so far, as closed chains; without those of the chunks of {@link #local}.
     */
    List<Piece> pieces() {
        return pieces;
    }

    /**
     * Sets the closed path through the vertices (the path returns from the last vertex to the first one).
     *
     * @param vs    the vertices; consecutive vertices are distinct and not antipodal, also the last and the first
     * @param k     the number of vertices, at least 2
     * @param capA  the index of a vertex at which the path reverses as the end of a line, or -1
     * @param capB  the index of the other such vertex, or -1
     * @param depth per arc the offset distance, at most the reduced distance; or null for that distance everywhere
     */
    void path(NVector[] vs, int k, int capA, int capB, double[] depth) {
        this.p = vs;
        this.k = k;
        this.capA = capA;
        this.capB = capB;
        this.depth = depth;
        arcs();
        kinds();
    }

    /**
     * Sets the closed path of a line: forward through its vertices and back, with caps at both ends.
     *
     * @param depth per arc of that path the offset distance (first the m arcs forward, then the m arcs back), or null
     */
    void line(NVector[] vs, double[] depth) {
        int m = vs.length - 1;
        int n = 2 * m;
        NVector[] path = new NVector[n];
        for (int i = 0; i <= m; i++) path[i] = vs[i];
        for (int i = 1; i < m; i++) path[n - i] = vs[i];
        path(path, n, 0, m, depth);
    }

    /**
     * @return the offset curve of the path, closed (its first position repeated at the end); or null if it has fewer
     * than 3 distinct positions
     */
    NVector[] curve() {
        out = new ArrayList<>(2 * k + 8);
        sink = pieces;
        // if every vertex is an inside turn with a shortcut, the shortcut regions could all contain a point that only
        // their quadrilaterals cover: then one vertex is joined through itself
        boolean all = shortcuts == k;
        for (int i = 0; i < k; i++) {
            join(i, !all || i != 0);
            arc(i);
        }
        return finish(out);
    }

    /**
     * @return the number of long spikes: inside turns that the curve passes through the vertex, where that may cross
     * many other parts of the curve
     */
    int spikes() {
        return spikes;
    }

    /**
     * The offset curve with its long spikes handled per group, as in the planar {@code OffsetCurve.local}:
     * consecutive long spikes at most {@code gap} vertices apart form a group, which runs from the vertex before its
     * first spike to the vertex after its last one, and is cut into chunks with at most {@code maxSpikes} long spikes
     * each. The curve of a chunk runs from its first vertex along the offset curve to its last vertex, and back along
     * the path; it is the sum of the pieces of the chunk (the quadrilaterals of its arcs, the joins at its vertices,
     * the one at its first vertex included, the one at its last vertex not).
     *
     * <p>The returned curve is the offset curve with the chunks taken out: it follows the path through the groups.
     * Its pieces go to {@link #pieces()}; the chunks carry their own.</p>
     *
     * @param groups receives the chunks, per group
     * @return the curve, closed; or null if it has fewer than 3 distinct positions
     */
    NVector[] local(int maxSpikes, int gap, List<List<Chunk>> groups) {
        int m = spikes;
        int[] at = new int[m];
        for (int i = 0, j = 0; i < k; i++) if (kind[i] == SPIKE) at[j++] = i;
        int first = -1;
        for (int j = 0; j < m && first < 0; j++) {
            int length = m == 1 ? k : Math.floorMod(at[j] - at[j == 0 ? m - 1 : j - 1], k);
            if (length > gap) first = j;
        }
        if (first < 0) {
            // a single group around the whole path: the curve is the path itself
            List<Chunk> chunks = new ArrayList<>();
            int s = at[0], count = 0;
            for (int j = 1; j < m; j++) {
                if (++count > maxSpikes) {
                    add(chunks, chunk(s, at[j]));
                    s = at[j];
                    count = 0;
                }
            }
            add(chunks, chunk(s, at[0] + k));
            groups.add(chunks);
            out = new ArrayList<>(k + 2);
            for (int i = 0; i < k; i++) out.add(p[i]);
            return finish(out);
        }
        int[] u = new int[m];
        for (int j = 0; j < m; j++) {
            int i = at[(first + j) % m];
            u[j] = i < at[first] ? i + k : i;
        }
        List<int[]> ranges = new ArrayList<>();
        for (int j = 0; j < m; ) {
            int last = j;
            while (last + 1 < m && u[last + 1] - u[last] <= gap) last++;
            int a = u[j] - 1, b = u[last] + 1;
            List<Chunk> chunks = new ArrayList<>();
            int s = a, count = 0;
            for (int t = j; t <= last; t++) {
                if (++count > maxSpikes) {
                    add(chunks, chunk(s, u[t]));
                    s = u[t];
                    count = 0;
                }
            }
            add(chunks, chunk(s, b));
            groups.add(chunks);
            ranges.add(new int[]{a, b});
            j = last + 1;
        }
        out = new ArrayList<>(2 * k + 8);
        sink = pieces;
        for (int g = 0; g < ranges.size(); g++) {
            int a = ranges.get(g)[0], b = ranges.get(g)[1];
            int next = g + 1 < ranges.size() ? ranges.get(g + 1)[0] : ranges.get(0)[0] + k;
            for (int i = a; i <= b; i++) out.add(p[mod(i)]);
            if (next > b) {
                startPart(b);
                arc(mod(b));
                for (int i = b + 1; i < next; i++) {
                    join(mod(i), true);
                    arc(mod(i));
                }
                NVector[] o = off[mod(next - 1)];
                out.add(o[o.length - 1]);
            }
        }
        return finish(out);
    }

    private static void add(List<Chunk> chunks, Chunk chunk) {
        if (chunk != null) chunks.add(chunk);
    }

    private int mod(int i) {
        return i >= k ? i - k : i < 0 ? i + k : i;
    }

    // the chunk from vertex s to vertex e > s, with unwrapped indices
    private Chunk chunk(int s, int e) {
        out = new ArrayList<>(2 * (e - s) + 16);
        List<Piece> own = new ArrayList<>();
        sink = own;
        out.add(p[mod(s)]);
        startPart(s);
        arc(mod(s));
        for (int i = s + 1; i < e; i++) {
            join(mod(i), true);
            arc(mod(i));
        }
        NVector[] o = off[mod(e - 1)];
        out.add(o[o.length - 1]);
        for (int i = e; i > s; i--) out.add(p[mod(i)]);
        NVector[] curve = finish(out);
        return curve == null ? null : new Chunk(curve, own);
    }

    // at vertex i, where the curve leaves the path: on to the start of the offset of arc i, with the join at the
    // vertex, if any
    private void startPart(int unwrapped) {
        int i = mod(unwrapped);
        if (kind[i] == INSIDE || kind[i] == SHORTCUT || kind[i] == SPIKE) {
            out.add(off[i][0]);
        } else {
            int a = i == 0 ? k - 1 : i - 1;
            out.add(off[a][off[a].length - 1]);
            join(i, false);
        }
    }

    // the interior offset points of arc j, and its quadrilateral
    private void arc(int j) {
        NVector[] o = off[j];
        for (int t = 1; t + 1 < o.length; t++) out.add(o[t]);
        if (quads[j] != null) sink.add(quads[j]);
    }

    /**
     * The curve around a point: a polygon of 4q positions on the circle, a square, or null for flat end caps. It is
     * its own piece.
     */
    NVector[] point(NVector c) {
        List<NVector> ring = new ArrayList<>();
        switch (parameters.getEndCap()) {
            case FLAT:
                return null;
            case SQUARE: {
                double[] north = offsets.directWithAzimuth(c, 0, r), south = offsets.directWithAzimuth(c, 180, r);
                NVector n = NVector.of(north[0], north[1]), s = NVector.of(south[0], south[1]);
                ring.add(offsets.direct(n, north[2] - 90, r));
                ring.add(offsets.direct(s, south[2] + 90, r));
                ring.add(offsets.direct(s, south[2] - 90, r));
                ring.add(offsets.direct(n, north[2] + 90, r));
                break;
            }
            default: {
                NVector first = offsets.direct(c, 0, r);
                ring.add(first);
                ring.addAll(offsets.arc(c, first, first, 0, 360, quantum, r));
            }
        }
        NVector[] result = finish(ring);
        if (result != null) pieces.add(new Piece(result, antipode(c)));
        return result;
    }

    // closes the list of positions, without repeated positions; null if fewer than 3 remain
    private static NVector[] finish(List<NVector> positions) {
        List<NVector> result = new ArrayList<>(positions.size() + 1);
        for (NVector q : positions) {
            if (!result.isEmpty() && EllipsoidPredicates.samePosition(result.get(result.size() - 1), q)) continue;
            result.add(q);
        }
        while (result.size() > 1 && EllipsoidPredicates.samePosition(result.get(result.size() - 1), result.get(0))) {
            result.remove(result.size() - 1);
        }
        if (result.size() < 3) return null;
        result.add(result.get(0));
        return result.toArray(new NVector[0]);
    }

    // ---------------------------------------------------------------------------------------------------------
    // arcs and turns
    // ---------------------------------------------------------------------------------------------------------

    private void arcs() {
        azS = new double[k];
        azE = new double[k];
        off = new NVector[k][];
        quads = new Piece[k];
        for (int j = 0; j < k; j++) {
            NVector a = p[j], b = p[next(j)];
            azS[j] = offsets.azimuth(a, b, false);
            azE[j] = offsets.azimuth(a, b, true);
            off[j] = offsets.offset(a, b, depth == null ? r : depth[j]);
            // the quadrilateral: start, offset points, end
            List<NVector> quad = new ArrayList<>(off[j].length + 3);
            quad.add(a);
            for (NVector o : off[j]) quad.add(o);
            quad.add(b);
            NVector[] chain = finish(quad);
            quads[j] = chain == null ? null : new Piece(chain, beyond(a, b));
        }
    }

    private int next(int j) {
        return j + 1 == k ? 0 : j + 1;
    }

    private void kinds() {
        kind = new byte[k];
        shortcuts = 0;
        spikes = 0;
        arcTree = null;
        for (int i = 0; i < k; i++) {
            int a = i == 0 ? k - 1 : i - 1;
            int c = next(i);
            int o = orientation(p[a], p[i], p[c]);
            if (o < 0) {
                if (canShortcut(a, i)) {
                    kind[i] = SHORTCUT;
                    shortcuts++;
                } else if (isLong(a, i)) {
                    kind[i] = SPIKE;
                    spikes++;
                } else {
                    kind[i] = INSIDE;
                }
            } else if (o > 0) {
                kind[i] = OUTSIDE;
            } else if (!EllipsoidPredicates.samePosition(p[a], p[c])
                    && (antipodal(p[a], p[c]) || EllipsoidPredicates.onEdge(p[a], p[c], p[i]))) {
                kind[i] = STRAIGHT;
            } else if (i == capA || i == capB) {
                kind[i] = CAP;
            } else {
                kind[i] = REVERSAL;
            }
        }
    }

    // whether the spike at vertex i, after arc a, is long compared to its arcs (so it may cross the spikes of the
    // vertices around it), or comes near many arcs of the path (estimated with their boxes); for speed only
    private boolean isLong(int a, int i) {
        double before = offsets.length(p[a], p[i]), after = offsets.length(p[i], p[next(i)]);
        if (r > 4 * Math.max(before, after)) return true;
        if (arcTree == null) {
            double[] boxes = new double[6 * k];
            for (int j = 0; j < k; j++) BoxTree.edgeBox(p[j], p[next(j)], boxes, 6 * j);
            arcTree = new BoxTree(boxes);
        }
        double[] box = new double[6], other = new double[6];
        NVector ea = off[a][off[a].length - 1], si = off[i][0];
        BoxTree.edgeBox(p[i], ea, box, 0);
        BoxTree.edgeBox(p[i], si, other, 0);
        for (int t = 0; t < 3; t++) {
            box[t] = Math.min(box[t], other[t]);
            box[t + 3] = Math.max(box[t + 3], other[t + 3]);
        }
        int[] count = {0};
        arcTree.query(box, j -> count[0]++);
        return count[0] > NEAR;
    }

    /**
     * Whether the curve can take a shortcut at the inside turn at vertex i, after arc a: through the crossing point
     * of the offset arcs, if both are single chords that cross, and each offset end lies in the quadrilateral of the
     * other arc (see the planar {@code OffsetCurve}). Both quadrilaterals must lie near the vertex and be convex,
     * so that the piece of the shortcut lies in their union ({@code docs/geographic-buffer.md}, &sect;2.4).
     */
    private boolean canShortcut(int a, int i) {
        if (off[a].length != 2 || off[i].length != 2) return false;
        NVector sa = off[a][0], ea = off[a][1], si = off[i][0], ei = off[i][1];
        if (EllipsoidPredicates.samePosition(sa, ea) || EllipsoidPredicates.samePosition(si, ei)
                || antipodal(sa, ea) || antipodal(si, ei)) {
            return false;
        }
        return EllipsoidPredicates.edgeIntersection(sa, ea, si, ei) == SegmentIntersection.CROSSING
                && inQuadrilateral(i, ea) && inQuadrilateral(a, si) && near(a, i) && convex(a) && convex(i);
    }

    /**
     * Whether the vertices of the quadrilaterals of arcs a and i lie within a normal angle of acos(0.1) of their
     * common vertex: then both lie in a convex cap around it, and the outside positions of the pieces are far from
     * them. The bound leaves room for the rounding of the unit vectors.
     */
    private boolean near(int a, int i) {
        double[] c = BoxTree.unit(p[i]);
        for (NVector q : new NVector[]{p[a], off[a][0], off[a][1], off[i][0], off[i][1], p[next(i)]}) {
            double[] u = BoxTree.unit(q);
            if (!(c[0] * u[0] + c[1] * u[1] + c[2] * u[2] >= 0.1)) return false;
        }
        return true;
    }

    // whether the quadrilateral of arc j (start, offset start, offset end, end) turns left at every vertex
    private boolean convex(int j) {
        NVector a = p[j], b = p[next(j)], s = off[j][0], e = off[j][1];
        return orientation(a, s, e) > 0 && orientation(s, e, b) > 0 && orientation(e, b, a) > 0
                && orientation(b, a, s) > 0;
    }

    // whether x lies in the quadrilateral of arc j: (start, offset start, offset end, end), counterclockwise
    private boolean inQuadrilateral(int j, NVector x) {
        NVector a = p[j], b = p[next(j)], s = off[j][0], e = off[j][1];
        return orientation(a, s, x) >= 0 && orientation(s, e, x) >= 0 && orientation(e, b, x) >= 0
                && orientation(b, a, x) >= 0;
    }

    // ---------------------------------------------------------------------------------------------------------
    // joins
    // ---------------------------------------------------------------------------------------------------------

    // the positions of the curve at vertex i, between the offset of arc i - 1 and the offset of arc i; records the
    // piece of the join
    private void join(int i, boolean shortcut) {
        int a = i == 0 ? k - 1 : i - 1;
        NVector v = p[i], ea = off[a][off[a].length - 1], si = off[i][0];
        List<NVector> points = new ArrayList<>();
        boolean through = false;   // through the vertex: the piece is a chain there and back, with winding 0
        switch (kind[i]) {
            case SHORTCUT:
                if (shortcut) {
                    NVector x = EllipsoidConstructions.crossing(off[a][0], ea, si, off[i][1]);
                    points.add(NVector.of(x.getLon(), x.getLat()));
                    break;
                }
                // fall through
            case INSIDE:
            case SPIKE:
                points.add(ea);
                points.add(v);
                points.add(si);
                through = true;
                break;
            case OUTSIDE:
                outsideTurn(a, i, false, points);
                break;
            case STRAIGHT:
                points.add(ea);
                if (!offsets.circleChordFits(offsets.length(ea, si), r)) {
                    // the offsets of the two arcs differ by more than the rounding of their azimuths (on arcs of
                    // nanometres): through the vertex, as at an inside turn
                    points.add(v);
                    through = true;
                }
                points.add(si);
                break;
            case CAP:
                cap(a, i, points);
                break;
            default:
                outsideTurn(a, i, true, points);
        }
        out.addAll(points);
        if (through) return;
        // the piece: from the vertex to the end of the offset of arc a, through the join to the start of the offset
        // of arc i, and back to the vertex
        List<NVector> chain = new ArrayList<>(points.size() + 4);
        chain.add(v);
        chain.add(ea);
        chain.addAll(points);
        chain.add(si);
        NVector[] piece = finish(chain);
        if (piece != null) sink.add(new Piece(piece, antipode(v)));
    }

    // the antipode of a position
    private static NVector antipode(NVector v) {
        double[] u = BoxTree.unit(v);
        return new NVector(-u[0], -u[1], -u[2]);
    }

    /**
     * The antipode of a point of the arc from a to b that is within 0.26 rad (normal angle) of its midpoint: the
     * normalised sum of the ends, or for an arc longer than 2.6 rad, where that sum is ill-conditioned, the point at
     * a quarter turn from a.
     */
    private static NVector beyond(NVector a, NVector b) {
        double[] u = BoxTree.unit(a), v = BoxTree.unit(b);
        double x = u[0] + v[0], y = u[1] + v[1], z = u[2] + v[2];
        double n = Math.sqrt(x * x + y * y + z * z);
        if (n > 0.5) return new NVector(-x / n, -y / n, -z / n);
        return antipode(EllipsoidConstructions.quarter(a, b));
    }

    private void outsideTurn(int a, int i, boolean reversal, List<NVector> points) {
        switch (parameters.getJoin()) {
            case BEVEL:
                points.add(off[a][off[a].length - 1]);
                points.add(off[i][0]);
                break;
            case MITRE:
                mitre(a, i, reversal, points);
                break;
            default:
                roundJoin(a, i, points);
        }
    }

    private void cap(int a, int i, List<NVector> points) {
        NVector ea = off[a][off[a].length - 1], si = off[i][0];
        switch (parameters.getEndCap()) {
            case FLAT:
                points.add(ea);
                points.add(si);
                break;
            case SQUARE: {
                double[] forward = offsets.directWithAzimuth(p[i], azE[a], r);
                NVector f = NVector.of(forward[0], forward[1]);
                points.add(ea);
                points.add(offsets.direct(f, forward[2] + 90, r));
                points.add(offsets.direct(f, forward[2] - 90, r));
                points.add(si);
                break;
            }
            default:
                roundJoin(a, i, points);
        }
    }

    // the angle in degrees from the right normal of arc a to the right normal of arc i at vertex i, counterclockwise
    // (decreasing azimuth), in (0, 360]
    private double turn(int a, int i) {
        double total = azE[a] - azS[i];
        total -= 360 * Math.floor(total / 360);
        return total == 0 ? 360 : total;
    }

    /**
     * A counterclockwise arc around vertex i, from the end of the offset of arc a to the start of the offset of arc
     * i, at the larger offset distance of the two arcs; where an offset is less deep, the curve steps out along the
     * normal.
     */
    private void roundJoin(int a, int i, List<NVector> points) {
        NVector v = p[i], ea = off[a][off[a].length - 1], si = off[i][0];
        double from = azE[a] + 90, total = turn(a, i);
        double radius = depth == null ? r : Math.max(depth[a], depth[i]);
        NVector first = ea, last = si;
        points.add(ea);
        if (depth != null && depth[a] != radius) {
            first = offsets.direct(v, from, radius);
            points.add(first);
        }
        if (depth != null && depth[i] != radius) last = offsets.direct(v, azS[i] + 90, radius);
        points.addAll(offsets.arc(v, first, last, from, total, quantum, radius));
        if (last != si) points.add(last);
        points.add(si);
    }

    /**
     * A mitre join: the position along the bisector at r / cos(&beta;/2), with &beta; the turn, if it lies within
     * the mitre limit times the distance (and at most {@link GeographicOffsets#MAX_EXTENT}) from the vertex;
     * otherwise a mitre cut off perpendicular to the bisector at that limit, or a bevel if the bevel lies beyond it.
     */
    private void mitre(int a, int i, boolean reversal, List<NVector> points) {
        NVector v = p[i], ea = off[a][off[a].length - 1], si = off[i][0];
        double limit = Math.min(parameters.getMitreLimit() * offsets.d, GeographicOffsets.MAX_EXTENT);
        double total = reversal ? 180 : turn(a, i);
        double half = Math.toRadians(total / 2);
        double bisector = reversal ? azE[a] : azE[a] + 90 - total / 2;
        points.add(ea);
        if (!reversal && Math.cos(half) > 0) {
            double length = r / Math.cos(half);
            if (length <= limit) {
                points.add(offsets.direct(v, bisector, length));
                points.add(si);
                return;
            }
        }
        double bevel = r * Math.cos(half);
        if (bevel >= limit || !(Math.sin(half) > 1e-9)) {
            points.add(si);
            return;
        }
        double w = (r - limit * Math.cos(half)) / Math.sin(half);
        double[] c = offsets.directWithAzimuth(v, bisector, limit);
        NVector centre = NVector.of(c[0], c[1]);
        points.add(offsets.direct(centre, c[2] + 90, w));
        points.add(offsets.direct(centre, c[2] - 90, w));
        points.add(si);
    }
}
