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
import org.geolatte.geom.cga.geographic.exact.EllipsoidConstructions;
import org.geolatte.geom.cga.geographic.exact.EllipsoidPredicates;
import org.geolatte.geom.cga.geographic.exact.LonLatGrid;
import org.geolatte.geom.cga.geographic.exact.SnapPredicates;

import java.util.*;

/**
 * Snap rounding of chains of edges (great elliptic arcs) onto <i>sites</i>, positions with double longitudes and
 * latitudes, so that the snapped chains meet only in shared vertices and shared edges. Used by the overlay.
 *
 * <p>The sites are the input vertices, which never move, the crossing points of the edges snapped to the
 * {@link LonLatGrid}, and anchors added to keep the topology. Each site s has a <i>hot region</i>: the points
 * within the snap radius &rho; of s that are nearer to s than to any other site. An edge is replaced by the chain of
 * the sites whose hot regions it meets, in order; a chord of that chain that would pass on the wrong side of a site,
 * or deviate more than &kappa;&rho; from the edge, gets an anchor on the edge (the point equidistant from its ends,
 * snapped). The design and its proofs are in {@code docs/geographic-snap-rounding.md}. The result guarantees:</p>
 * <ul>
 *   <li>every output vertex is an input vertex, a crossing site (within &rho; of its crossing point) or an anchor
 *   (within 8.52&middot;10<sup>&minus;16</sup> of its edge);</li>
 *   <li>two output edges meet only in a common vertex, or along a common edge;</li>
 *   <li>every site keeps its side relative to every input edge that it is not snapped onto;</li>
 *   <li>every point of a snapped edge lies within &kappa;&rho; of its input edge, and the other way round;</li>
 *   <li>input without crossings, and without vertices within &rho; of edges that do not contain them, is returned
 *   unchanged.</li>
 * </ul>
 *
 * <p>All decisions are exact. An exact check of the output guards the proof: it throws an
 * {@code IllegalStateException}, which the proof excludes.</p>
 */
final class GeographicSnapRounder {

    /**
     * The squared sine of the snap radius &rho; = 1.0&middot;10<sup>&minus;15</sup> (at most 6.4 nm). It exceeds
     * the distance from a crossing point to its site, {@link EllipsoidConstructions#CROSSING_ERROR} +
     * {@link LonLatGrid#SNAP_RADIUS}, and the distance from an anchor to its point on the edge,
     * {@link EllipsoidConstructions#BISECTOR_ERROR} + {@link LonLatGrid#SNAP_RADIUS}.
     */
    static final double SIN2_RHO = 1e-30;

    /**
     * The squared sine of the bound &kappa;&rho; = 1.1&middot;10<sup>&minus;15</sup> on the deviation of a snapped
     * edge from its input edge (at most 7.0 nm).
     */
    static final double SIN2_DEVIATION = 1.21e-30;

    // the squared sine of 1.449e-16, less than rho - (BISECTOR_ERROR + SNAP_RADIUS): the distance from a new anchor
    // to every existing site exceeds it (Lemma 6), which proves termination
    private static final double SIN2_SEPARATION = 2.1e-32;

    /**
     * A snapped chain: its vertices, and for each vertex the index of the input edge it lies on (the edge that
     * starts at it, for the input vertices; the last edge, for the last vertex)
     */
    static final class Chain {
        final NVector[] vertices;
        final int[] origin;
        final int[] sites;   // the index of the site of each vertex

        Chain(NVector[] vertices, int[] origin, int[] sites) {
            this.vertices = vertices;
            this.origin = origin;
            this.sites = sites;
        }

        int size() {
            return vertices.length;
        }
    }

    /**
     * The result of snapping chains and isolated points: the snapped chains, the site of each point, and the sites
     * (a site index is an index into {@code sites})
     */
    static final class Snapped {
        final List<Chain> chains;
        final int[] pointSites;
        final List<NVector> sites;

        Snapped(List<Chain> chains, int[] pointSites, List<NVector> sites) {
            this.chains = chains;
            this.pointSites = pointSites;
            this.sites = sites;
        }
    }

    private final List<NVector[]> chains;
    private final List<NVector> points;
    private final int[] offsets;
    private final int[] edgeChain;
    private final EdgeContacts contacts;

    private final List<NVector> sites = new ArrayList<>();
    private final Map<Long, IntList> siteCells = new HashMap<>();
    private final int[][] vertexSites;

    // per edge: the sites within kappa rho of it, as 2 * site + (1 if within rho)
    private final IntList[] near;
    // the pairs (edge, site) in near
    private final PairSet registered = new PairSet();
    // per edge: its chain of sites
    private final int[][] snapped;
    private int anchors = 0;

    private GeographicSnapRounder(List<NVector[]> chains, List<NVector> points) {
        this.chains = chains;
        this.points = points;
        this.offsets = new int[chains.size() + 1];
        for (int k = 0; k < chains.size(); k++) offsets[k + 1] = offsets[k] + chains.get(k).length - 1;
        int edges = offsets[chains.size()];
        this.edgeChain = new int[edges];
        for (int k = 0; k < chains.size(); k++) Arrays.fill(edgeChain, offsets[k], offsets[k + 1], k);
        this.contacts = new EdgeContacts(chains);
        this.vertexSites = new int[chains.size()][];
        this.near = new IntList[edges];
        for (int e = 0; e < edges; e++) near[e] = new IntList();
        this.snapped = new int[edges][];
    }

    /**
     * Snap rounds the chains.
     *
     * @param chains per chain, its positions: at least 2, without repeated consecutive positions, and without
     *               antipodal consecutive positions; a ring repeats its first position at the end
     * @return the snapped chains, in the same order
     * @throws IllegalStateException if the output check fails, which the proof excludes
     */
    static List<Chain> snap(List<NVector[]> chains) {
        return snap(chains, Collections.emptyList()).chains;
    }

    /**
     * Snap rounds the chains, with isolated points as additional sites: they do not move, edges snap onto them
     * like onto vertices, and they keep their side relative to every input edge that does not snap onto them.
     *
     * @param chains as for {@link #snap(List)}
     * @param points isolated positions
     * @return the snapped chains, the site of each point, and the sites
     * @throws IllegalStateException if the output check fails, which the proof excludes
     */
    static Snapped snap(List<NVector[]> chains, List<NVector> points) {
        GeographicSnapRounder rounder = new GeographicSnapRounder(chains, points);
        List<Chain> result = rounder.run();
        int[] pointSites = new int[points.size()];
        for (int i = 0; i < pointSites.length; i++) pointSites[i] = rounder.site(points.get(i));
        return new Snapped(result, pointSites, rounder.sites);
    }

    /**
     * @return the number of anchors that snapping the chains adds
     */
    static int anchorCount(List<NVector[]> chains) {
        GeographicSnapRounder rounder = new GeographicSnapRounder(chains, Collections.emptyList());
        rounder.run();
        return rounder.anchors;
    }

    private List<Chain> run() {
        for (int k = 0; k < chains.size(); k++) {
            NVector[] vs = chains.get(k);
            vertexSites[k] = new int[vs.length];
            for (int i = 0; i < vs.length; i++) vertexSites[k][i] = site(vs[i]);
        }
        for (NVector p : points) site(p);
        contacts.find((a, i, b, j, kind) -> {
            if (kind == SegmentIntersection.CROSSING) {
                NVector[] ca = chains.get(a), cb = chains.get(b);
                int s = site(LonLatGrid.snap(EllipsoidConstructions.crossing(ca[i], ca[i + 1], cb[j], cb[j + 1])));
                // a crossing site lies within CROSSING_ERROR + SNAP_RADIUS < rho of both edges
                addNear(offsets[a] + i, s, true);
                addNear(offsets[b] + j, s, true);
            }
            return false;
        });
        int edges = edgeChain.length;
        boolean[] queued = new boolean[edges];
        ArrayDeque<Integer> work = new ArrayDeque<>();
        for (int s = 0; s < sites.size(); s++) attach(s, null, null);
        for (int e = 0; e < edges; e++) {
            queued[e] = true;
            work.add(e);
        }
        while (!work.isEmpty()) {
            int e = work.poll();
            queued[e] = false;
            NVector anchor = process(e);
            if (anchor == null) continue;
            int m = sites.size();
            if (site(anchor) != m) throw new IllegalStateException("An anchor coincides with a site: " + anchor);
            anchors++;
            attach(m, queued, work);
        }
        List<Chain> result = output();
        check(result);
        return result;
    }

    // ---------------------------------------------------------------------------------------------------------
    // sites
    // ---------------------------------------------------------------------------------------------------------

    private static final double CELL = 0x1p20;
    private static final double CELL_PAD = 1e-14;

    // the index of the site at the position of p, added if it is new
    private int site(NVector p) {
        double[] u = BoxTree.unit(p);
        int[] lo = new int[3], hi = new int[3];
        for (int i = 0; i < 3; i++) {
            lo[i] = (int) Math.floor((u[i] - CELL_PAD) * CELL);
            hi[i] = (int) Math.floor((u[i] + CELL_PAD) * CELL);
        }
        for (int x = lo[0]; x <= hi[0]; x++) {
            for (int y = lo[1]; y <= hi[1]; y++) {
                for (int z = lo[2]; z <= hi[2]; z++) {
                    IntList cell = siteCells.get(cellKey(x, y, z));
                    if (cell == null) continue;
                    for (int k = 0; k < cell.size; k++) {
                        if (EllipsoidPredicates.samePosition(sites.get(cell.values[k]), p)) return cell.values[k];
                    }
                }
            }
        }
        int s = sites.size();
        sites.add(p);
        long key = cellKey((int) Math.floor(u[0] * CELL), (int) Math.floor(u[1] * CELL), (int) Math.floor(u[2] * CELL));
        siteCells.computeIfAbsent(key, k -> new IntList()).add(s);
        return s;
    }

    private static long cellKey(int x, int y, int z) {
        return ((long) (x & 0x1fffff) << 42) | ((long) (y & 0x1fffff) << 21) | (z & 0x1fffff);
    }

    // the order that breaks ties between sites: by longitude, then latitude
    private boolean precedes(int s, int t) {
        NVector p = sites.get(s), q = sites.get(t);
        int c = Double.compare(p.getLon(), q.getLon());
        if (c == 0) c = Double.compare(p.getLat(), q.getLat());
        return c != 0 ? c < 0 : s < t;
    }

    // registers site s with the edges within kappa rho of it, and queues those edges
    private void attach(int s, boolean[] queued, ArrayDeque<Integer> work) {
        NVector p = sites.get(s);
        double[] box = new double[6];
        BoxTree.pointBox(p, box, 0);
        contacts.query(box, (k, i) -> {
            int e = offsets[k] + i;
            if (registered.contains(e, s)) return;
            // the endpoints of the edge are sites at distance 0
            if (s == vertexSites[k][i] || s == vertexSites[k][i + 1]) {
                addNear(e, s, true);
                return;
            }
            NVector[] vs = chains.get(k);
            NVector a = vs[i], d = vs[i + 1];
            if (farFromGreatCircle(p, a, d)) return;
            if (EllipsoidPredicates.compareEdgeDistance(p, a, d, SIN2_DEVIATION) > 0) return;
            boolean hot = EllipsoidPredicates.compareEdgeDistance(p, a, d, SIN2_RHO) <= 0;
            addNear(e, s, hot);
            if (queued != null && !queued[e]) {
                queued[e] = true;
                work.add(e);
            }
        });
    }

    /**
     * A floating point filter: whether p lies certainly farther than &kappa;&rho; from the great circle of a and d,
     * and so from the edge. It works on the rounded components, each within a relative u = 2<sup>&minus;53</sup> of
     * the exact one, so each vector is within &radic;3 u of its position. The computed normal n = a &times; d has an
     * error below (2&radic;2 + 2&radic;3) u |a| |d|, which tilts its plane by at most &tau; =
     * 10<sup>&minus;15</sup> |a| |d| / |n|; the sine of the distance is computed within
     * 6&middot;10<sup>&minus;16</sup> + &tau;. A sine above &tau; + 2.4&middot;10<sup>&minus;15</sup> thus exceeds
     * &kappa;&rho; = 1.1&middot;10<sup>&minus;15</sup>.
     */
    private static boolean farFromGreatCircle(NVector p, NVector a, NVector d) {
        double ax = a.getX(), ay = a.getY(), az = a.getZ(), dx = d.getX(), dy = d.getY(), dz = d.getZ();
        double nx = ay * dz - az * dy, ny = az * dx - ax * dz, nz = ax * dy - ay * dx;
        double nn = nx * nx + ny * ny + nz * nz;
        if (!(nn > 0)) return false;
        double aa = ax * ax + ay * ay + az * az, dd = dx * dx + dy * dy + dz * dz;
        double px = p.getX(), py = p.getY(), pz = p.getZ();
        double pn = px * nx + py * ny + pz * nz, pp = px * px + py * py + pz * pz;
        double threshold = 1e-15 * Math.sqrt(aa * dd / nn) + 2.4e-15;
        return pn * pn > threshold * threshold * pp * nn * (1 + 1e-9);
    }

    private void addNear(int e, int s, boolean hot) {
        if (registered.add(e, s)) near[e].add(2 * s + (hot ? 1 : 0));
    }

    // ---------------------------------------------------------------------------------------------------------
    // chains and anchors
    // ---------------------------------------------------------------------------------------------------------

    /**
     * Computes the chain of edge e. Returns the anchor for its first chord that violates the empty sliver
     * condition or the deviation bound, or null if there is none.
     */
    private NVector process(int e) {
        int k = edgeChain[e], i = e - offsets[k];
        NVector a = chains.get(k)[i], d = chains.get(k)[i + 1];
        int aSite = vertexSites[k][i], dSite = vertexSites[k][i + 1];

        // the sites within kappa rho with azimuth strictly between those of a and d, sorted by azimuth, then by
        // height (lowest first), then by the tie order
        List<Integer> inside = new ArrayList<>();
        IntList list = near[e];
        for (int j = 0; j < list.size; j++) {
            int s = list.values[j] >> 1;
            if (s == aSite || s == dSite) continue;
            NVector p = sites.get(s);
            if (EllipsoidPredicates.compareAlong(a, d, a, p) < 0 && EllipsoidPredicates.compareAlong(a, d, p, d) < 0) {
                inside.add(list.values[j]);
            }
        }
        inside.sort((x, y) -> {
            NVector p = sites.get(x >> 1), q = sites.get(y >> 1);
            int c = EllipsoidPredicates.compareAlong(a, d, p, q);
            if (c == 0) c = SnapPredicates.compareHeights(a, d, p, q);
            if (c == 0) c = precedes(x >> 1, y >> 1) ? -1 : 1;
            return c;
        });
        int count = inside.size() + 2;
        int[] ids = new int[count];
        boolean[] hot = new boolean[count];
        ids[0] = aSite;
        hot[0] = true;
        for (int j = 0; j < inside.size(); j++) {
            ids[j + 1] = inside.get(j) >> 1;
            hot[j + 1] = (inside.get(j) & 1) != 0;
        }
        ids[count - 1] = dSite;
        hot[count - 1] = true;

        // the envelope: the candidates (within rho; the lowest of those with equal azimuths) that are nearest to
        // some point of the edge, by a stack scan in azimuth order
        int[] stack = new int[count];
        int top = 0;
        int previous = -1;
        for (int j = 0; j < count; j++) {
            if (!hot[j]) continue;
            if (previous > 0 && j < count - 1
                    && EllipsoidPredicates.compareAlong(a, d, site(ids, previous), site(ids, j)) == 0) {
                continue;
            }
            previous = j;
            while (top >= 2) {
                int x = stack[top - 2], y = stack[top - 1];
                int o = SnapPredicates.envelopeOrientation(a, d, site(ids, x), site(ids, y), site(ids, j));
                if (o > 0 || (o == 0 && precedes(ids[y], ids[x]) && precedes(ids[y], ids[j]))) break;
                top--;
            }
            stack[top++] = j;
        }

        // the chain: the envelope sites whose interval along the edge meets their hot region
        int[] chain = new int[top];
        int size = 0;
        chain[size++] = stack[0];
        for (int j = 1; j < top - 1; j++) {
            if (isHot(a, d, ids, stack[j - 1], stack[j], stack[j + 1])) chain[size++] = stack[j];
        }
        chain[size++] = stack[top - 1];

        // the chords; a chain without interior sites is the edge itself
        for (int j = 0; size > 2 && j + 1 < size; j++) {
            int from = chain[j], to = chain[j + 1];
            NVector b = site(ids, from), c = site(ids, to);
            boolean trigger = SnapPredicates.chordExceeds(a, d, b, c, SIN2_DEVIATION);
            for (int q = from + 1; !trigger && q < to; q++) {
                trigger = SnapPredicates.belowChord(a, d, b, c, site(ids, q));
            }
            if (trigger) return anchor(a, d, b, c, near[e]);
        }
        int[] result = new int[size];
        for (int j = 0; j < size; j++) result[j] = ids[chain[j]];
        snapped[e] = result;
        return null;
    }

    private NVector site(int[] ids, int j) {
        return sites.get(ids[j]);
    }

    // does the envelope interval of s (between its neighbours t and u) meet the cap of radius rho around s?
    private boolean isHot(NVector a, NVector d, int[] ids, int t, int s, int u) {
        NVector pt = site(ids, t), ps = site(ids, s), pu = site(ids, u);
        int ft = SnapPredicates.compareFootDistances(a, d, ps, pt);
        int fu = SnapPredicates.compareFootDistances(a, d, ps, pu);
        if (ft < 0 && fu < 0) {
            // the foot of s lies inside its interval
            return SnapPredicates.compareHeight(a, d, ps, SIN2_RHO) <= 0;
        }
        if (ft >= 0 && fu >= 0) {
            // the interval is a single point, which belongs to s by the tie order (see the scan)
            return SnapPredicates.compareBisectorDistance(a, d, pt, ps, SIN2_RHO) <= 0;
        }
        // the closest point of the interval is the end on the side of the foot
        int r = ft >= 0
                ? SnapPredicates.compareBisectorDistance(a, d, pt, ps, SIN2_RHO)
                : SnapPredicates.compareBisectorDistance(a, d, ps, pu, SIN2_RHO);
        return r < 0 || (r == 0 && precedes(ids[s], ids[ft >= 0 ? t : u]));
    }

    // the anchor for the chord b-c of the edge a-d: the snapped point of the edge equidistant from b and c
    private NVector anchor(NVector a, NVector d, NVector b, NVector c, IntList nearby) {
        NVector m = LonLatGrid.snap(EllipsoidConstructions.bisector(a, d, b, c));
        // the proof of termination: the anchor lies farther than rho - rho_F from all sites; those that could be
        // closer lie within kappa rho of the edge
        for (int j = 0; j < nearby.size; j++) {
            if (EllipsoidPredicates.compareDistance(m, sites.get(nearby.values[j] >> 1), SIN2_SEPARATION) <= 0) {
                throw new IllegalStateException("An anchor lies too close to a site: " + m);
            }
        }
        return m;
    }

    // ---------------------------------------------------------------------------------------------------------
    // output
    // ---------------------------------------------------------------------------------------------------------

    private List<Chain> output() {
        List<Chain> result = new ArrayList<>(chains.size());
        for (int k = 0; k < chains.size(); k++) {
            NVector[] vs = chains.get(k);
            List<NVector> vertices = new ArrayList<>();
            IntList origin = new IntList(), ids = new IntList();
            for (int i = 0; i + 1 < vs.length; i++) {
                int[] chain = snapped[offsets[k] + i];
                vertices.add(vs[i]);
                origin.add(i);
                ids.add(vertexSites[k][i]);
                for (int j = 1; j + 1 < chain.length; j++) {
                    vertices.add(sites.get(chain[j]));
                    origin.add(i);
                    ids.add(chain[j]);
                }
            }
            vertices.add(vs[vs.length - 1]);
            origin.add(vs.length - 2);
            ids.add(vertexSites[k][vs.length - 1]);
            result.add(new Chain(vertices.toArray(new NVector[0]), Arrays.copyOf(origin.values, origin.size),
                    Arrays.copyOf(ids.values, ids.size)));
        }
        return result;
    }

    // the snapped edges must meet only in shared vertices or along shared edges
    private static void check(List<Chain> result) {
        List<NVector[]> vs = new ArrayList<>(result.size());
        for (Chain c : result) vs.add(c.vertices);
        new EdgeContacts(vs).find((a, i, b, j, kind) -> {
            NVector p = vs.get(a)[i], q = vs.get(a)[i + 1], r = vs.get(b)[j], s = vs.get(b)[j + 1];
            boolean ok;
            if (kind == SegmentIntersection.TOUCHING) {
                ok = same(p, r) || same(p, s) || same(q, r) || same(q, s);
            } else if (kind == SegmentIntersection.OVERLAPPING) {
                ok = (same(p, r) && same(q, s)) || (same(p, s) && same(q, r));
            } else {
                ok = false;
            }
            if (!ok) {
                throw new IllegalStateException("Snap rounding produced edges that meet in their interior: "
                        + p + " - " + q + " and " + r + " - " + s);
            }
            return false;
        });
    }

    private static boolean same(NVector p, NVector q) {
        return EllipsoidPredicates.samePosition(p, q);
    }

    // ---------------------------------------------------------------------------------------------------------

    private static final class IntList {
        int[] values = new int[4];
        int size = 0;

        void add(int v) {
            if (size == values.length) values = Arrays.copyOf(values, 2 * size);
            values[size++] = v;
        }
    }

    // a set of pairs of non-negative ints, with open addressing
    private static final class PairSet {
        private long[] keys = new long[64];
        private int size = 0;

        PairSet() {
            Arrays.fill(keys, -1);
        }

        private static int slot(long key, int mask) {
            long h = key * 0x9E3779B97F4A7C15L;
            return (int) (h ^ (h >>> 32)) & mask;
        }

        boolean contains(int a, int b) {
            long key = ((long) a << 32) | b;
            int mask = keys.length - 1;
            for (int i = slot(key, mask); ; i = (i + 1) & mask) {
                if (keys[i] == key) return true;
                if (keys[i] == -1) return false;
            }
        }

        // adds the pair; returns false if it was present
        boolean add(int a, int b) {
            if (2 * (size + 1) > keys.length) grow();
            long key = ((long) a << 32) | b;
            int mask = keys.length - 1;
            for (int i = slot(key, mask); ; i = (i + 1) & mask) {
                if (keys[i] == key) return false;
                if (keys[i] == -1) {
                    keys[i] = key;
                    size++;
                    return true;
                }
            }
        }

        private void grow() {
            long[] old = keys;
            keys = new long[2 * old.length];
            Arrays.fill(keys, -1);
            int mask = keys.length - 1;
            for (long key : old) {
                if (key == -1) continue;
                int i = slot(key, mask);
                while (keys[i] != -1) i = (i + 1) & mask;
                keys[i] = key;
            }
        }
    }
}
