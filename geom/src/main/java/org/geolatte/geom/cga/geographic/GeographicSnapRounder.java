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
import org.geolatte.geom.cga.Grid;
import org.geolatte.geom.cga.geographic.exact.EllipsoidConstructions;
import org.geolatte.geom.cga.geographic.exact.EllipsoidPredicates;
import org.geolatte.geom.cga.geographic.exact.FixedLonLatGrid;
import org.geolatte.geom.cga.geographic.exact.LonLatGrid;
import org.geolatte.geom.cga.geographic.exact.SnapPredicates;
import org.geolatte.geom.cga.exact.Summation;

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
 *
 * <p>{@link #snapArcs} rounds <i>arcs</i>: parts of edges that can start and end at a {@link Junction}, an exact
 * crossing point that is not a site. The overlay uses it for the parts of its operands that it has selected, so
 * that nothing else is rounded. The guarantees are the same, with the arc in the place of the input edge and the
 * owner of a junction, the site nearest to it, in the place of an end
 * ({@code docs/geographic-snap-rounding.md}, &sect;14).</p>
 *
 * <p>Arcs can also be rounded to a fixed grid of longitudes and latitudes ({@link SnapGrid#fixed}). The sites are
 * then nodes of the grid, and the snap radius is about its covering radius. A vertex or point that is not a node
 * moves to its owner, as a junction does. The guarantees are the same, with every vertex of the output a node
 * ({@code docs/geographic-fixed-grid.md}, &sect;4 to &sect;6).</p>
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
     * The grid that the arcs are rounded to, with its radii: the double grid ({@link #DOUBLE}), with the constants
     * above, or a fixed grid of longitudes and latitudes ({@link #fixed}).
     *
     * <p>On the double grid every vertex is a site. On a fixed grid a vertex or point is a site only if it is a node;
     * otherwise it is an end like a junction: it gets its node as candidate, and is represented by its owner
     * ({@code docs/geographic-fixed-grid.md}, &sect;4). Anchors are nodes.</p>
     */
    static final class SnapGrid {

        /**
         * The double grid
         */
        static final SnapGrid DOUBLE = new SnapGrid(null, SIN2_RHO, SIN2_DEVIATION, SIN2_SEPARATION, 1.1e-15,
                2.4e-15, JUNCTION_REACH, CELL, CELL_PAD, 0);

        private final FixedLonLatGrid fixed;
        final double sin2Rho, sin2Deviation, sin2Separation;
        // an upper bound on kappa rho, in rad
        final double deviation;
        // the bound on the sine of the deviation in the floating point filter farFromGreatCircle, with its margin
        final double farDeviation;
        // a chord: a site farther than this from the unit vector of a junction is farther than rho from it
        final double junctionReach;
        // the cells of the junctions: 1 / junctionCell is at least junctionPad, which is at least junctionReach
        final double junctionCell, junctionPad;
        // added to the box of a site, beyond the padding of BoxTree, so that it meets the boxes of all edges that
        // are within rho + kappa rho of it
        final double boxPad;

        private SnapGrid(FixedLonLatGrid fixed, double sin2Rho, double sin2Deviation, double sin2Separation,
                         double deviation, double farDeviation, double junctionReach, double junctionCell,
                         double junctionPad, double boxPad) {
            this.fixed = fixed;
            this.sin2Rho = sin2Rho;
            this.sin2Deviation = sin2Deviation;
            this.sin2Separation = sin2Separation;
            this.deviation = deviation;
            this.farDeviation = farDeviation;
            this.junctionReach = junctionReach;
            this.junctionCell = junctionCell;
            this.junctionPad = junctionPad;
            this.boxPad = boxPad;
        }

        /**
         * The fixed grid. Its radii are those of {@link FixedLonLatGrid}:
         * <ul>
         *   <li>the filter of farFromGreatCircle compares with the upper bound on &kappa;&rho; plus the same
         *   1.3&middot;10<sup>&minus;15</sup> for the errors of the computed sine as on the double grid;</li>
         *   <li>the reach of a junction is &rho;(1 + 10<sup>&minus;9</sup>) + 10<sup>&minus;15</sup>: the unit
         *   vectors are within 3&middot;10<sup>&minus;16</sup> of their directions, the rounded vector of a
         *   crossing point within {@link EllipsoidConstructions#CROSSING_ERROR} of it, and a chord is shorter than
         *   its angle;</li>
         *   <li>the cells of the junctions are powers of two no smaller than the reach, and at most 2<sup>20</sup>
         *   per unit;</li>
         *   <li>sites are attached to the edges within &rho; + &kappa;&rho;: the owners at the ends of an arc lie
         *   within &rho; of them.</li>
         * </ul>
         */
        static SnapGrid fixed(FixedLonLatGrid grid) {
            double reach = grid.rho() * (1 + 1e-9) + 1e-15;
            int cells = Math.min(20, -(Math.getExponent(reach) + 1));
            return new SnapGrid(grid, grid.sin2Rho(), grid.sin2Deviation(), grid.sin2Separation(), grid.deviation(),
                    grid.deviation() + 1.3e-15, reach, Math.scalb(1.0, cells), reach,
                    grid.rho() + grid.deviation() + 1e-15);
        }

        /**
         * @param grid the double grid, or a fixed grid whose cell size is read in degrees
         * @return the grid for the snap rounding
         * @throws IllegalArgumentException if the cell size of a fixed grid is not allowed for longitudes and
         *                                  latitudes ({@link FixedLonLatGrid#of})
         */
        static SnapGrid of(Grid grid) {
            return grid.isFixed() ? fixed(FixedLonLatGrid.of(grid.cellSize())) : DOUBLE;
        }

        boolean isFixed() {
            return fixed != null;
        }

        // the grid position of a constructed vector, or the node of a vertex
        NVector snap(NVector p) {
            return fixed == null ? LonLatGrid.snap(p) : fixed.snap(p);
        }

        // whether a vertex is a site: on the double grid always
        boolean isNode(NVector vertex) {
            return fixed == null || fixed.isNode(vertex);
        }

        @Override
        public String toString() {
            return fixed == null ? "SnapGrid[double]" : "SnapGrid[" + fixed.cellSize().toPlainString() + "]";
        }
    }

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

    /**
     * A position that is not given by doubles: a point of a great ellipse where another plane cuts it, as an exact
     * vector. It gets a candidate site within &rho; of it, and is represented in the output by its <i>owner</i>: the
     * site nearest to it.
     */
    static final class Junction {
        final Summation[] x;
        // on a fixed grid: the vertex or point that is not a node, which this junction represents; else null
        private final NVector vertex;
        private double[] unit;        // of the rounded vector, within CROSSING_ERROR of the position
        private int candidate = -1;   // the site constructed for it
        private int owner = -1;       // -1 when it has to be determined again
        private final IntList near = new IntList();   // the sites that can be within rho of it
        private final IntList arcs = new IntList();   // the arcs that start or end at it

        /**
         * @param x an exact vector in the direction of the position, not zero
         */
        Junction(Summation[] x) {
            this.x = x;
            this.vertex = null;
        }

        // a vertex or point that is not a node of a fixed grid
        private Junction(NVector vertex) {
            this.x = vertex.exact();
            this.vertex = vertex;
        }

        // forgets the sites of an earlier run
        private void reset() {
            candidate = owner = -1;
            near.size = 0;
            arcs.size = 0;
        }
    }

    /**
     * A part of the edge from a to d: from the junction {@code start}, or from a if that is null, to the junction
     * {@code end}, or to d. The junctions lie on the edge, the start before the end.
     */
    static final class Arc {
        final NVector a, d;
        final Junction start, end;

        Arc(NVector a, NVector d, Junction start, Junction end) {
            this.a = a;
            this.d = d;
            this.start = start;
            this.end = end;
        }
    }

    /**
     * The result of snapping arcs: per arc the indices of the sites of its chain (a single one if the arc has
     * collapsed), the site of each point and of each junction that is a point, the sites, and the number of anchors
     * among them
     */
    static final class SnappedArcs {
        final int[][] chains;
        final int[] pointSites, junctionSites;
        final List<NVector> sites;
        final int anchors;

        SnappedArcs(int[][] chains, int[] pointSites, int[] junctionSites, List<NVector> sites, int anchors) {
            this.chains = chains;
            this.pointSites = pointSites;
            this.junctionSites = junctionSites;
            this.sites = sites;
            this.anchors = anchors;
        }
    }

    private final SnapGrid grid;
    private final List<NVector[]> chains;
    private final List<NVector> points;
    // for arcs: the junction at which each edge starts and ends (null where it is its vertex); null for chains
    private final Junction[] startJunction, endJunction;
    private final List<Junction> junctions = new ArrayList<>();
    private final Map<Long, List<Junction>> junctionCells = new HashMap<>();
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
        this(chains, points, null, null, SnapGrid.DOUBLE);
    }

    private GeographicSnapRounder(List<NVector[]> chains, List<NVector> points, Junction[] startJunction,
                                  Junction[] endJunction, SnapGrid grid) {
        this.grid = grid;
        this.chains = chains;
        this.points = points;
        this.startJunction = startJunction;
        this.endJunction = endJunction;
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

    /**
     * Snap rounds arcs that meet only at their ends: at vertices that are the same position, or at junctions that
     * are the same object. Nothing but these arcs, the points and the junctions determines the result.
     *
     * <p>An arc that starts or ends at a junction is replaced by the chain of the sites whose hot regions it meets,
     * as an edge is; the chain starts and ends at the owners of its junctions. The arcs at a junction therefore
     * stay connected. An arc of a quarter turn or more with a junction at an end is first cut in two, a quarter
     * turn from its start, so that the sites near it lie within less than a half turn. See
     * {@code docs/geographic-snap-rounding.md}, &sect;14.</p>
     *
     * @param arcs           the arcs; a and d of each are not the same position and not antipodal
     * @param points         isolated positions
     * @param junctionPoints isolated positions that are junctions
     * @throws IllegalStateException if the output check fails, which the proof excludes
     */
    static SnappedArcs snapArcs(List<Arc> arcs, List<NVector> points, List<Junction> junctionPoints) {
        return snapArcs(arcs, points, junctionPoints, SnapGrid.DOUBLE);
    }

    /**
     * Snap rounds arcs as {@link #snapArcs(List, List, List)}, to the given grid.
     *
     * <p>On a fixed grid, an end of an arc that is a vertex but not a node is treated like a junction: its candidate
     * is its node, and the chains of all arcs at that position end at its owner, the site nearest to it. So is an
     * isolated point that is not a node: it moves to its owner. An arc of a quarter turn or more with such an end is
     * cut, as an arc with a junction. Every site is a node. See {@code docs/geographic-fixed-grid.md}, &sect;4.</p>
     *
     * @throws IllegalStateException if the output check fails, or an anchor is a node that is already a site, which
     *                               the proof excludes
     */
    static SnappedArcs snapArcs(List<Arc> arcs, List<NVector> points, List<Junction> junctionPoints, SnapGrid grid) {
        // the pieces: an arc, or its two parts
        List<NVector[]> pairs = new ArrayList<>(arcs.size());
        List<Junction> starts = new ArrayList<>(arcs.size()), ends = new ArrayList<>(arcs.size());
        int[] firstPiece = new int[arcs.size() + 1];
        for (Arc arc : arcs) {
            if (arc.start != null) arc.start.reset();
            if (arc.end != null) arc.end.reset();
        }
        for (Junction j : junctionPoints) j.reset();
        // on a fixed grid: one junction per position of a vertex or point that is not a node
        Map<VertexKey, Junction> vertexJunctions = new HashMap<>();
        List<NVector> sitePoints = points;
        Junction[] pointJunctions = null;
        if (grid.isFixed()) {
            sitePoints = new ArrayList<>(points.size());
            pointJunctions = new Junction[points.size()];
            for (int i = 0; i < points.size(); i++) {
                NVector p = points.get(i);
                if (grid.isNode(p)) sitePoints.add(p);
                else pointJunctions[i] = vertexJunction(p, vertexJunctions);
            }
        }
        for (int i = 0; i < arcs.size(); i++) {
            Arc arc = arcs.get(i);
            if (grid.isFixed()) arc = withVertexEnds(arc, grid, vertexJunctions);
            firstPiece[i] = pairs.size();
            NVector[] pair = {arc.a, arc.d};
            Junction middle = quarter(arc);
            if (middle != null) {
                pairs.add(pair);
                starts.add(arc.start);
                ends.add(middle);
            }
            pairs.add(pair);
            starts.add(middle != null ? middle : arc.start);
            ends.add(arc.end);
        }
        firstPiece[arcs.size()] = pairs.size();
        GeographicSnapRounder rounder = new GeographicSnapRounder(pairs, sitePoints, starts.toArray(new Junction[0]),
                ends.toArray(new Junction[0]), grid);
        for (Junction j : junctionPoints) rounder.register(j);
        if (pointJunctions != null) {
            for (Junction j : pointJunctions) if (j != null) rounder.register(j);
        }
        rounder.run();
        int[][] chains = new int[arcs.size()][];
        for (int i = 0; i < arcs.size(); i++) {
            int[] chain = rounder.snapped[firstPiece[i]];
            if (firstPiece[i + 1] - firstPiece[i] == 2) {
                // the two parts share the owner of the junction between them
                int[] second = rounder.snapped[firstPiece[i] + 1];
                int[] joined = Arrays.copyOf(chain, chain.length + second.length - 1);
                System.arraycopy(second, 1, joined, chain.length, second.length - 1);
                chain = joined;
            }
            chains[i] = chain;
        }
        int[] pointSites = new int[points.size()];
        for (int i = 0; i < pointSites.length; i++) {
            pointSites[i] = pointJunctions != null && pointJunctions[i] != null ? rounder.owner(pointJunctions[i])
                    : rounder.site(points.get(i));
        }
        int[] junctionSites = new int[junctionPoints.size()];
        for (int i = 0; i < junctionSites.length; i++) junctionSites[i] = rounder.owner(junctionPoints.get(i));
        return new SnappedArcs(chains, pointSites, junctionSites, rounder.sites, rounder.anchors);
    }

    // the arc with a junction at each end that is a vertex but not a node
    private static Arc withVertexEnds(Arc arc, SnapGrid grid, Map<VertexKey, Junction> vertexJunctions) {
        Junction start = arc.start, end = arc.end;
        if (start == null && !grid.isNode(arc.a)) start = vertexJunction(arc.a, vertexJunctions);
        if (end == null && !grid.isNode(arc.d)) end = vertexJunction(arc.d, vertexJunctions);
        return start == arc.start && end == arc.end ? arc : new Arc(arc.a, arc.d, start, end);
    }

    // the junction of a vertex or point, shared by all ends and points at its position
    private static Junction vertexJunction(NVector v, Map<VertexKey, Junction> vertexJunctions) {
        return vertexJunctions.computeIfAbsent(new VertexKey(v), k -> new Junction(v));
    }

    /**
     * A position given by the factors of its vector, as a key. The representations of one position by
     * {@link NVector#of} differ only in the sign of zeros, and at the poles, where the longitude is arbitrary; these
     * are made equal. Two keys that differ can still be the same position, and get two junctions. They have the
     * same candidate and the same owner, so this only costs time.
     */
    private static final class VertexKey {
        private final double r, c, s, z;

        VertexKey(NVector v) {
            boolean pole = v.isPole();
            this.r = pole ? 0 : v.getR() + 0.0;
            this.c = pole ? 0 : v.getC() + 0.0;
            this.s = pole ? 0 : v.getS() + 0.0;
            this.z = v.getZ() + 0.0;
        }

        @Override
        public boolean equals(Object o) {
            if (!(o instanceof VertexKey)) return false;
            VertexKey k = (VertexKey) o;
            return r == k.r && c == k.c && s == k.s && z == k.z;
        }

        @Override
        public int hashCode() {
            int h = Double.hashCode(r);
            h = 31 * h + Double.hashCode(c);
            h = 31 * h + Double.hashCode(s);
            return 31 * h + Double.hashCode(z);
        }
    }

    // The junction a quarter turn from the start of the arc, if the arc has a junction at an end and is a quarter
    // turn long or more; null otherwise. It depends on the arc between its ends only, not on a and d beyond them.
    private static Junction quarter(Arc arc) {
        if (arc.start == null && arc.end == null) return null;
        double[] ua = BoxTree.unit(arc.a), ud = BoxTree.unit(arc.d);
        // the arc lies on the edge, which is certainly shorter than a quarter turn here
        if (ua[0] * ud[0] + ua[1] * ud[1] + ua[2] * ud[2] > 0.02) return null;
        Summation[] from = arc.start != null ? arc.start.x : arc.a.exact();
        Summation[] to = arc.end != null ? arc.end.x : arc.d.exact();
        if (EllipsoidPredicates.dotSign(from, to) > 0) return null;
        return new Junction(EllipsoidConstructions.quarterVector(arc.a, arc.d, from));
    }

    private boolean isClipped(int e) {
        return startJunction != null && (startJunction[e] != null || endJunction[e] != null);
    }

    // gives the junction its candidate site, and indexes it
    private void register(Junction j) {
        if (j.candidate >= 0) return;
        // a vertex is rounded from the longitude and latitude it carries
        NVector rounded = j.vertex != null ? j.vertex : EllipsoidConstructions.round(j.x);
        j.unit = BoxTree.unit(rounded);
        // the candidate lies within rho of the junction: within CROSSING_ERROR plus the radius that snap checks
        // (LonLatGrid.SNAP_RADIUS, or the covering radius of a fixed grid)
        j.candidate = site(grid.snap(rounded));
        junctions.add(j);
        double cell = grid.junctionCell;
        long key = cellKey((int) Math.floor(j.unit[0] * cell), (int) Math.floor(j.unit[1] * cell),
                (int) Math.floor(j.unit[2] * cell));
        junctionCells.computeIfAbsent(key, k -> new ArrayList<>(1)).add(j);
    }

    // on the double grid: a site farther than this (as a chord between the computed unit vectors) from the rounded
    // vector of a junction is farther than rho from the junction: the unit vectors are within 3e-16 of their
    // directions, and the rounded vector within CROSSING_ERROR of the junction
    private static final double JUNCTION_REACH = 4e-15;

    /**
     * The owner of a junction: the site nearest to it, the first in the tie order among equally near ones. The
     * candidate lies within &rho;, so the owner does too, and the junction lies in its hot region.
     */
    private int owner(Junction j) {
        if (j.owner >= 0) return j.owner;
        int best = j.candidate;
        for (int i = 0; i < j.near.size; i++) {
            int s = j.near.values[i];
            if (s == best) continue;
            // for a vertex, the same exact comparison with a floating point filter first
            int c = j.vertex != null ? EllipsoidPredicates.compareDistances(j.vertex, sites.get(s), sites.get(best))
                    : EllipsoidPredicates.compareDistances(j.x, sites.get(s), sites.get(best));
            if (c < 0 || (c == 0 && precedes(s, best))) best = s;
        }
        return j.owner = best;
    }

    private List<Chain> run() {
        boolean arcs = startJunction != null;
        for (int k = 0; k < chains.size(); k++) {
            NVector[] vs = chains.get(k);
            vertexSites[k] = new int[vs.length];
            if (arcs) {
                // an end at a junction is not a site
                int e = offsets[k];
                vertexSites[k][0] = startJunction[e] == null ? site(vs[0]) : -1;
                vertexSites[k][1] = endJunction[e] == null ? site(vs[1]) : -1;
                for (Junction j : new Junction[]{startJunction[e], endJunction[e]}) {
                    if (j == null) continue;
                    register(j);
                    j.arcs.add(e);
                }
            } else {
                for (int i = 0; i < vs.length; i++) vertexSites[k][i] = site(vs[i]);
            }
        }
        for (NVector p : points) site(p);
        // arcs meet only at their ends, by construction; edges with a common vertex do not cross
        if (!arcs) contacts.candidates((a, i, b, j) -> {
            NVector[] ca = chains.get(a), cb = chains.get(b);
            NVector p = ca[i], q = ca[i + 1], r = cb[j], s0 = cb[j + 1];
            if (EdgeContacts.sharedVertex(p, q, r, s0) < 0
                    && EllipsoidPredicates.edgeIntersection(p, q, r, s0) == SegmentIntersection.CROSSING) {
                int s = site(grid.snap(EllipsoidConstructions.crossing(p, q, r, s0)));
                // a crossing site lies within CROSSING_ERROR + SNAP_RADIUS < rho of both edges
                addNear(offsets[a] + i, s, true);
                addNear(offsets[b] + j, s, true);
            }
            return false;
        });
        int edges = edgeChain.length;
        boolean[] queued = new boolean[edges];
        for (int s = 0; s < sites.size(); s++) attach(s, null, null);
        // Every edge is computed once, in order; an edge that gets a new site near it is computed again. Of the
        // edges that wait, the one with the lowest index goes first, so that the order does not depend on the
        // order in which the box tree reports the edges near a site. The edges from `next` on wait for their
        // first turn, and those in `work`, which all come before them, for another.
        Arrays.fill(queued, true);
        PriorityQueue<Integer> work = new PriorityQueue<>();
        int next = 0;
        while (next < edges || !work.isEmpty()) {
            int e = work.isEmpty() ? next++ : work.poll();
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
    private void attach(int s, boolean[] queued, Queue<Integer> work) {
        NVector p = sites.get(s);
        double[] box = new double[6];
        BoxTree.pointBox(p, box, 0);
        for (int i = 0; grid.boxPad > 0 && i < 3; i++) {
            box[i] -= grid.boxPad;
            box[3 + i] += grid.boxPad;
        }
        if (!junctions.isEmpty()) attachToJunctions(s, BoxTree.unit(p), queued, work);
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
            if (farFromGreatCircle(p, a, d, grid.farDeviation)) return;
            boolean hot;
            if (isClipped(e)) {
                // the owners of the junctions can lie beyond the ends, so the distance to the great ellipse
                // counts; process selects by azimuth
                if (SnapPredicates.compareHeight(a, d, p, grid.sin2Deviation) > 0) return;
                hot = SnapPredicates.compareHeight(a, d, p, grid.sin2Rho) <= 0;
            } else {
                if (EllipsoidPredicates.compareEdgeDistance(p, a, d, grid.sin2Deviation) > 0) return;
                hot = EllipsoidPredicates.compareEdgeDistance(p, a, d, grid.sin2Rho) <= 0;
            }
            addNear(e, s, hot);
            if (queued != null && !queued[e]) {
                queued[e] = true;
                work.add(e);
            }
        });
    }

    // adds site s to the junctions it can own; their owners are determined again, and their arcs are queued
    private void attachToJunctions(int s, double[] u, boolean[] queued, Queue<Integer> work) {
        int[] lo = new int[3], hi = new int[3];
        double scale = grid.junctionCell, pad = grid.junctionPad, reach = grid.junctionReach;
        for (int i = 0; i < 3; i++) {
            lo[i] = (int) Math.floor((u[i] - pad) * scale);
            hi[i] = (int) Math.floor((u[i] + pad) * scale);
        }
        for (int x = lo[0]; x <= hi[0]; x++) {
            for (int y = lo[1]; y <= hi[1]; y++) {
                for (int z = lo[2]; z <= hi[2]; z++) {
                    List<Junction> cell = junctionCells.get(cellKey(x, y, z));
                    if (cell == null) continue;
                    for (Junction j : cell) {
                        double dx = u[0] - j.unit[0], dy = u[1] - j.unit[1], dz = u[2] - j.unit[2];
                        if (dx * dx + dy * dy + dz * dz > reach * reach) continue;
                        j.near.add(s);
                        j.owner = -1;
                        for (int k = 0; queued != null && k < j.arcs.size; k++) {
                            int e = j.arcs.values[k];
                            if (!queued[e]) {
                                queued[e] = true;
                                work.add(e);
                            }
                        }
                    }
                }
            }
        }
    }

    /**
     * A floating point filter: whether p lies certainly farther than &kappa;&rho; from the great circle of a and d,
     * and so from the edge. It works on the rounded components, each within a relative u = 2<sup>&minus;53</sup> of
     * the exact one, so each vector is within &radic;3 u of its position. The computed normal n = a &times; d has an
     * error below (2&radic;2 + 2&radic;3) u |a| |d|, which tilts its plane by at most &tau; =
     * 10<sup>&minus;15</sup> |a| |d| / |n|; the sine of the distance is computed within
     * 6&middot;10<sup>&minus;16</sup> + &tau;, plus a relative error of a few u that the factor
     * 1 + 10<sup>&minus;9</sup> covers. A sine above &tau; + 2.4&middot;10<sup>&minus;15</sup> thus exceeds
     * &kappa;&rho; = 1.1&middot;10<sup>&minus;15</sup>. On a fixed grid, {@code deviation} is an upper bound on &kappa;&rho; plus the
     * same 1.3&middot;10<sup>&minus;15</sup>.
     */
    private static boolean farFromGreatCircle(NVector p, NVector a, NVector d, double deviation) {
        double ax = a.getX(), ay = a.getY(), az = a.getZ(), dx = d.getX(), dy = d.getY(), dz = d.getZ();
        double nx = ay * dz - az * dy, ny = az * dx - ax * dz, nz = ax * dy - ay * dx;
        double nn = nx * nx + ny * ny + nz * nz;
        if (!(nn > 0)) return false;
        double aa = ax * ax + ay * ay + az * az, dd = dx * dx + dy * dy + dz * dz;
        double px = p.getX(), py = p.getY(), pz = p.getZ();
        double pn = px * nx + py * ny + pz * nz, pp = px * px + py * py + pz * pz;
        double threshold = 1e-15 * Math.sqrt(aa * dd / nn) + deviation;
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
        // the ends of the chain: the vertices, or the owners of the junctions. The junctions lie in the hot regions
        // of their owners, so these are the first and the last site of the chain, and by Lemma 1 all others have
        // their azimuth strictly between them
        boolean clipped = isClipped(e);
        int aSite = clipped && startJunction[e] != null ? owner(startJunction[e]) : vertexSites[k][i];
        int dSite = clipped && endJunction[e] != null ? owner(endJunction[e]) : vertexSites[k][i + 1];
        if (aSite == dSite) {
            // both ends lie in one hot region, which is convex: the arc has collapsed
            snapped[e] = new int[]{aSite};
            return null;
        }
        NVector first = sites.get(aSite), last = sites.get(dSite);
        double[] middle = clipped ? middle(e, a, d) : null;

        // the sites within kappa rho with azimuth strictly between those of the ends, sorted by azimuth, then by
        // height (lowest first), then by the tie order
        List<Integer> inside = new ArrayList<>();
        IntList list = near[e];
        for (int j = 0; j < list.size; j++) {
            int s = list.values[j] >> 1;
            if (s == aSite || s == dSite) continue;
            NVector p = sites.get(s);
            if (clipped && !within(p, middle)) continue;
            if (EllipsoidPredicates.compareAlong(a, d, first, p) < 0
                    && EllipsoidPredicates.compareAlong(a, d, p, last) < 0) {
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

        // the chords; a chain without interior sites is the edge itself, unless an end is the owner of a junction
        for (int j = 0; (clipped || size > 2) && j + 1 < size; j++) {
            int from = chain[j], to = chain[j + 1];
            NVector b = site(ids, from), c = site(ids, to);
            boolean trigger = SnapPredicates.chordExceeds(a, d, b, c, grid.sin2Deviation);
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

    // The unit vector halfway between the ends of the arc on edge e, approximately. The arc is at most a quarter
    // turn long, so its points lie within pi/4 of it.
    private double[] middle(int e, NVector a, NVector d) {
        double[] u = startJunction[e] != null ? startJunction[e].unit : BoxTree.unit(a);
        double[] v = endJunction[e] != null ? endJunction[e].unit : BoxTree.unit(d);
        double x = u[0] + v[0], y = u[1] + v[1], z = u[2] + v[2];
        double r = Math.sqrt(x * x + y * y + z * z);
        return new double[]{x / r, y / r, z / r};
    }

    // Whether p lies within 60 degrees of the middle of an arc, by a wide margin either way: every site within
    // kappa rho of the arc does, and the sites that do lie within less than a half turn of each other, which
    // compareAlong requires
    private static boolean within(NVector p, double[] middle) {
        double[] u = BoxTree.unit(p);
        return u[0] * middle[0] + u[1] * middle[1] + u[2] * middle[2] > 0.5;
    }

    // does the envelope interval of s (between its neighbours t and u) meet the cap of radius rho around s?
    private boolean isHot(NVector a, NVector d, int[] ids, int t, int s, int u) {
        NVector pt = site(ids, t), ps = site(ids, s), pu = site(ids, u);
        int ft = SnapPredicates.compareFootDistances(a, d, ps, pt);
        int fu = SnapPredicates.compareFootDistances(a, d, ps, pu);
        if (ft < 0 && fu < 0) {
            // the foot of s lies inside its interval
            return SnapPredicates.compareHeight(a, d, ps, grid.sin2Rho) <= 0;
        }
        if (ft >= 0 && fu >= 0) {
            // the interval is a single point, which belongs to s by the tie order (see the scan)
            return SnapPredicates.compareBisectorDistance(a, d, pt, ps, grid.sin2Rho) <= 0;
        }
        // the closest point of the interval is the end on the side of the foot
        int r = ft >= 0
                ? SnapPredicates.compareBisectorDistance(a, d, pt, ps, grid.sin2Rho)
                : SnapPredicates.compareBisectorDistance(a, d, ps, pu, grid.sin2Rho);
        return r < 0 || (r == 0 && precedes(ids[s], ids[ft >= 0 ? t : u]));
    }

    // the anchor for the chord b-c of the edge a-d: the snapped point of the edge equidistant from b and c; on a
    // fixed grid, its node
    private NVector anchor(NVector a, NVector d, NVector b, NVector c, IntList nearby) {
        NVector m = grid.snap(EllipsoidConstructions.bisector(a, d, b, c));
        // the proof of termination: the anchor lies farther than rho - rho_F from all sites; those that could be
        // closer lie within kappa rho of the edge. On a fixed grid termination follows from the check in run that
        // the anchor is not yet a site
        for (int j = 0; j < nearby.size; j++) {
            if (EllipsoidPredicates.compareDistance(m, sites.get(nearby.values[j] >> 1), grid.sin2Separation) <= 0) {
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
        if (startJunction != null) {
            // per arc, the sites of its chain; a collapsed arc has no edge
            for (int e = 0; e < snapped.length; e++) {
                int[] chain = snapped[e];
                if (chain.length < 2) continue;
                NVector[] vertices = new NVector[chain.length];
                for (int j = 0; j < chain.length; j++) vertices[j] = sites.get(chain[j]);
                result.add(new Chain(vertices, new int[chain.length], chain));
            }
            return result;
        }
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
    static void check(List<Chain> result) {
        List<NVector[]> vs = new ArrayList<>(result.size());
        for (Chain c : result) vs.add(c.vertices);
        new EdgeContacts(vs).candidates((a, i, b, j) -> {
            NVector p = vs.get(a)[i], q = vs.get(a)[i + 1], r = vs.get(b)[j], s = vs.get(b)[j + 1];
            // edges with a common vertex x and their other ends u and w meet only in x if x, u and w are not on one
            // great ellipse; most pairs are consecutive edges
            int shared = EdgeContacts.sharedVertex(p, q, r, s);
            if (shared >= 0) {
                NVector x = shared == 0 ? p : q, u = shared == 0 ? q : p, w = x.sameFactors(r) ? s : r;
                if (EllipsoidPredicates.orientation(x, u, w) != 0) return false;
            }
            SegmentIntersection kind = EllipsoidPredicates.edgeIntersection(p, q, r, s);
            if (kind == SegmentIntersection.DISJOINT) return false;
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
