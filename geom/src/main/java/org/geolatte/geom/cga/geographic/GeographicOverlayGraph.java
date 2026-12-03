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

import org.geolatte.geom.cga.Overlay;
import org.geolatte.geom.curve.HilbertCurve;

import java.util.*;

import static org.geolatte.geom.cga.geographic.exact.EllipsoidPredicates.*;

/**
 * The overlay graph of two geographic geometries, on the sphere of surface normals.
 *
 * <p>The lines and rings of both geometries, and their isolated points, are snap rounded together
 * ({@link GeographicSnapRounder}): the snapped edges meet only in shared sites or along shared edges. The sites are
 * the nodes; the snapped edges, merged where they are equal, are the edges. Each edge carries per geometry the sum
 * of the deltas of the rings along it (+1 per ring in its own direction: the interior of a ring lies to its left)
 * and a flag for lines. Edges whose deltas sum to zero and that carry no line (collapsed parts) are dropped.</p>
 *
 * <p>The depths (number of polygons) of the faces are those of the snapped geometries. A reference position R, at
 * more than 10<sup>&minus;13</sup> rad from every input edge and point, gets its depths from the input rings
 * ({@link GeographicRelateComputer#leftOf}). The snapped rings lie within &kappa;&rho; of the input rings and are
 * homotopic to them in that band, which R avoids, so these are also its depths in the snapped arrangement. Each
 * connected component is then labelled by a walk ({@link Walks}) across the snapped ring edges, from the start node
 * of the previous component, or from R, and the depths are propagated around the nodes and along the edges, as in
 * {@link GeographicRelateComputer}. See {@code docs/geographic-overlay.md}.</p>
 */
final class GeographicOverlayGraph {

    static final int A = 0, B = 1;

    // the squared sine of the minimum distance of the reference position to the input: 1e-13 rad, far beyond the
    // deviation of the snapped edges
    private static final double SIN2_REFERENCE = 1e-26;
    private static final double REFERENCE_BOX = 1.1e-13;

    static final class Node {
        final int id;
        final NVector p;
        final double z, m;
        final List<End> star = new ArrayList<>(2);
        final int[] endpoints = new int[2];      // number of line endpoints at the node, per geometry
        final boolean[] point = new boolean[2];  // an isolated point of the geometry lies at the node
        final boolean[] areaAll = new boolean[2], areaAny = new boolean[2];
        final int[] depth = new int[2];          // for a node without edges
        boolean labeled, queued;
        End pending;             // the end through which a queued node was reached
        int mark;                // for the assembly of the result

        Node(int id, NVector p, double z, double m) {
            this.id = id;
            this.p = p;
            this.z = z;
            this.m = m;
        }

        boolean onLine(int g) {
            for (End e : star) {
                if (e.edge.line[g]) return true;
            }
            return false;
        }

        /**
         * @return whether the node is a point of geometry g
         */
        boolean in(int g) {
            return areaAny[g] || point[g] || onLine(g);
        }
    }

    static final class Edge {
        final Node n0, n1;
        final int[] delta = new int[2];          // of the rings along it, from n0 to n1
        final boolean[] line = new boolean[2];
        int direction;           // of the first line along it: 1 from n0 to n1, -1 from n1 to n0, 0 if none
        final int[] left = new int[2], right = new int[2];
        boolean labeled;
        End forward, backward;
        boolean resultLeft, resultRight, resultLine;

        Edge(Node n0, Node n1) {
            this.n0 = n0;
            this.n1 = n1;
        }

        boolean in(int g) {
            return left[g] > 0 || right[g] > 0 || line[g];
        }

        boolean isResultBoundary() {
            return resultLeft != resultRight;
        }

        boolean isResult() {
            return resultLeft || resultRight || resultLine;
        }
    }

    /**
     * An edge leaving a node
     */
    static final class End {
        final Edge edge;
        final boolean forward;   // leaves from edge.n0
        final Node from, to;
        int index;               // the position in the sorted star
        boolean visited;

        End(Edge edge, boolean forward) {
            this.edge = edge;
            this.forward = forward;
            this.from = forward ? edge.n0 : edge.n1;
            this.to = forward ? edge.n1 : edge.n0;
        }

        int deltaOut(int g) {
            return forward ? edge.delta[g] : -edge.delta[g];
        }

        // the depth of the sector that follows this end counterclockwise (to its left)
        int leftOut(int g) {
            return forward ? edge.left[g] : edge.right[g];
        }

        End reverse() {
            return forward ? edge.backward : edge.forward;
        }

        boolean leftInResult() {
            return forward ? edge.resultLeft : edge.resultRight;
        }

        // an edge of the boundary of the result, with the result to its left
        boolean isResultShellSide() {
            return edge.isResultBoundary() && leftInResult();
        }
    }

    final List<Node> nodes = new ArrayList<>();
    final List<Edge> edges = new ArrayList<>();
    private final GeographicElements[] elements;
    private final Node[] bySite;
    private final List<NVector> sites;
    private final Map<Long, Edge> edgeIndex = new HashMap<>();
    private final Map<Integer, double[]> measures;   // {z, m} of the input vertices, per site; null if none

    // the reference position and its depths per geometry; a second one, for nodes antipodal to the first
    NVector reference, reference2;
    final int[] referenceDepth = new int[2], reference2Depth = new int[2];

    GeographicOverlayGraph(GeographicElements a, GeographicElements b) {
        this.elements = new GeographicElements[]{a, b};
        List<NVector[]> chains = new ArrayList<>();
        List<NVector> points = new ArrayList<>();
        for (GeographicElements e : elements) {
            for (GeographicElements.Chain c : e.chains) chains.add(c.vs);
            points.addAll(e.points);
        }
        GeographicSnapRounder.Snapped snapped = GeographicSnapRounder.snap(chains, points);
        this.sites = snapped.sites;
        this.bySite = new Node[sites.size()];
        this.measures = collectMeasures(snapped);

        int k = 0, p = 0;
        for (int g = 0; g < 2; g++) {
            for (GeographicElements.Chain c : elements[g].chains) addChain(g, c, snapped.chains.get(k++));
            for (int i = 0; i < elements[g].points.size(); i++) {
                int s = snapped.pointSites[p++];
                node(s, () -> NO_MEASURES).point[g] = true;
            }
        }
        for (Edge e : edges) {
            if (e.delta[A] == 0 && e.delta[B] == 0 && !e.line[A] && !e.line[B]) continue;
            e.forward = new End(e, true);
            e.backward = new End(e, false);
            e.n0.star.add(e.forward);
            e.n1.star.add(e.backward);
        }
        edges.removeIf(e -> e.forward == null);
        nodes.removeIf(n -> n.star.isEmpty() && !n.point[A] && !n.point[B]);
        for (Node n : nodes) sortStar(n);
    }

    // ---------------------------------------------------------------------------------------------------------
    // construction
    // ---------------------------------------------------------------------------------------------------------

    private static final double[] NO_MEASURES = {Double.NaN, Double.NaN};

    // the measures of the input vertices and points, per site: the first one (of the first geometry first)
    private Map<Integer, double[]> collectMeasures(GeographicSnapRounder.Snapped snapped) {
        boolean any = false;
        for (GeographicElements e : elements) {
            for (GeographicElements.Chain c : e.chains) any |= hasMeasures(c.zs) || hasMeasures(c.ms);
            for (double[] zm : e.pointMeasures) any |= !Double.isNaN(zm[0]) || !Double.isNaN(zm[1]);
        }
        if (!any) return null;
        Map<Integer, double[]> map = new HashMap<>();
        int k = 0, p = 0;
        for (GeographicElements e : elements) {
            for (GeographicElements.Chain c : e.chains) {
                GeographicSnapRounder.Chain s = snapped.chains.get(k++);
                if (c.zs == null) continue;
                for (int j = 0; j < s.size(); j++) {
                    int o = s.origin[j];
                    int i = s.vertices[j] == c.vs[o] ? o : s.vertices[j] == c.vs[o + 1] ? o + 1 : -1;
                    if (i >= 0) map.putIfAbsent(s.sites[j], new double[]{c.zs[i], c.ms[i]});
                }
            }
            for (int i = 0; i < e.points.size(); i++) {
                int site = snapped.pointSites[p++];
                if (!e.pointMeasures.isEmpty()) map.putIfAbsent(site, e.pointMeasures.get(i));
            }
        }
        return map;
    }

    private static boolean hasMeasures(double[] vs) {
        if (vs == null) return false;
        for (double v : vs) {
            if (!Double.isNaN(v)) return true;
        }
        return false;
    }

    private interface MeasureSource {
        double[] get();
    }

    private Node node(int site, MeasureSource zm) {
        Node n = bySite[site];
        if (n != null) return n;
        double[] measure = measures == null ? NO_MEASURES : measures.get(site);
        if (measure == null) measure = zm.get();
        n = new Node(nodes.size(), sites.get(site), measure[0], measure[1]);
        nodes.add(n);
        bySite[site] = n;
        return n;
    }

    private void addChain(int g, GeographicElements.Chain in, GeographicSnapRounder.Chain c) {
        Node previous = chainNode(in, c, 0);
        boolean ring = in.kind == GeographicElements.RING;
        if (!ring) previous.endpoints[g]++;
        for (int v = 1; v < c.size(); v++) {
            Node node = chainNode(in, c, v);
            addSegment(g, ring, previous, node);
            previous = node;
        }
        if (!ring) previous.endpoints[g]++;
    }

    private Node chainNode(GeographicElements.Chain in, GeographicSnapRounder.Chain c, int v) {
        return node(c.sites[v], () -> in.zs == null ? NO_MEASURES : interpolate(in, c.origin[v], c.vertices[v]));
    }

    // the Z and M at the position of p along input edge i, by the fraction of its angle
    private static double[] interpolate(GeographicElements.Chain in, int i, NVector p) {
        double[] a = BoxTree.unit(in.vs[i]), d = BoxTree.unit(in.vs[i + 1]), u = BoxTree.unit(p);
        double total = angle(a, d), t = total > 0 ? angle(a, u) / total : 0;
        if (!(t > 0)) t = 0;   // also for NaN
        if (t > 1) t = 1;
        return new double[]{in.zs[i] + t * (in.zs[i + 1] - in.zs[i]), in.ms[i] + t * (in.ms[i + 1] - in.ms[i])};
    }

    private static double angle(double[] a, double[] b) {
        double cx = a[1] * b[2] - a[2] * b[1], cy = a[2] * b[0] - a[0] * b[2], cz = a[0] * b[1] - a[1] * b[0];
        return Math.atan2(Math.sqrt(cx * cx + cy * cy + cz * cz), a[0] * b[0] + a[1] * b[1] + a[2] * b[2]);
    }

    private void addSegment(int g, boolean ring, Node p, Node q) {
        int ip = p.id, iq = q.id;
        Node n0 = ip < iq ? p : q, n1 = ip < iq ? q : p;
        // multiplying by an odd constant is a bijection, and mixes the bits for the hash of the Long
        long key = (((long) Math.min(ip, iq) << 32) | Math.max(ip, iq)) * 0x9E3779B97F4A7C15L;
        Edge e = edgeIndex.get(key);
        if (e == null) {
            e = new Edge(n0, n1);
            edgeIndex.put(key, e);
            edges.add(e);
        }
        int sign = p == n0 ? 1 : -1;
        if (ring) {
            e.delta[g] += sign;
        } else {
            e.line[g] = true;
            if (e.direction == 0) e.direction = sign;
        }
    }

    // sorts the ends around the node counterclockwise
    private static void sortStar(Node n) {
        List<End> star = n.star;
        if (star.size() > 1) {
            NVector o = n.p;
            star.sort((e1, e2) -> compareDirections(o, e1.to.p, e2.to.p));
        }
        for (int i = 0; i < star.size(); i++) star.get(i).index = i;
    }

    // ---------------------------------------------------------------------------------------------------------
    // reference positions
    // ---------------------------------------------------------------------------------------------------------

    /**
     * Chooses the reference positions, and computes their depths: the first from the input rings, the second by a
     * walk across the snapped ring edges
     */
    private void chooseReferences() {
        int items = 0;
        for (GeographicElements e : elements) {
            items += e.points.size();
            for (GeographicElements.Chain c : e.chains) items += c.segments();
            if (e.avoid != null) for (NVector[] c : e.avoid) items += c.length - 1;
        }
        List<NVector[]> segments = new ArrayList<>(items);
        double[] boxes = new double[6 * items];
        int i = 0;
        for (GeographicElements e : elements) {
            for (NVector p : e.points) {
                BoxTree.pointBox(p, boxes, 6 * i++);
                segments.add(new NVector[]{p});
            }
            for (GeographicElements.Chain c : e.chains) {
                for (int j = 0; j < c.segments(); j++) {
                    BoxTree.edgeBox(c.vs[j], c.vs[j + 1], boxes, 6 * i++);
                    segments.add(new NVector[]{c.vs[j], c.vs[j + 1]});
                }
            }
            if (e.avoid != null) {
                for (NVector[] c : e.avoid) {
                    for (int j = 0; j + 1 < c.length; j++) {
                        BoxTree.edgeBox(c[j], c[j + 1], boxes, 6 * i++);
                        segments.add(new NVector[]{c[j], c[j + 1]});
                    }
                }
            }
        }
        BoxTree tree = new BoxTree(boxes);
        reference = Walks.reference(p -> nearInput(tree, segments, p));
        NVector r = reference;
        reference2 = Walks.reference(q -> nearInput(tree, segments, q) || samePosition(q, r) || antipodal(q, r));
        for (int g = 0; g < 2; g++) referenceDepth[g] = depthAt(elements[g], reference);
        int[] crossings = new int[2];
        walk(reference, reference2, crossings);
        for (int g = 0; g < 2; g++) reference2Depth[g] = referenceDepth[g] + crossings[g];
    }

    // whether p lies within 1e-13 rad of an input point or edge
    private static boolean nearInput(BoxTree tree, List<NVector[]> segments, NVector p) {
        double[] u = BoxTree.unit(p), box = new double[6];
        for (int k = 0; k < 3; k++) {
            box[k] = u[k] - REFERENCE_BOX;
            box[k + 3] = u[k] + REFERENCE_BOX;
        }
        boolean[] near = {false};
        tree.query(box, item -> {
            if (near[0]) return;
            NVector[] s = segments.get(item);
            near[0] = s.length == 1 ? compareDistance(p, s[0], SIN2_REFERENCE) <= 0
                    : compareEdgeDistance(p, s[0], s[1], SIN2_REFERENCE) <= 0;
        });
        return near[0];
    }

    // the number of polygons of the geometry that contain p, which lies on none of its rings
    static int depthAt(GeographicElements e, NVector p) {
        if (e.depth != null) return e.depth.applyAsInt(p);
        int depth = 0;
        for (GeographicElements.Chain c : e.chains) {
            if (c.kind == GeographicElements.RING) depth += GeographicRelateComputer.leftOf(c.vs, p);
        }
        for (int k : e.ringsPerPolygon) depth -= k - 1;
        return depth;
    }

    // ---------------------------------------------------------------------------------------------------------
    // labelling
    // ---------------------------------------------------------------------------------------------------------

    private int[][] sectors = new int[2][8];
    private BoxTree ringTree;
    private List<Edge> ringEdges;

    void label() {
        chooseReferences();
        int count = nodes.size();
        double[] lons = new double[count], lats = new double[count];
        for (int i = 0; i < count; i++) {
            lons[i] = nodes.get(i).p.getLon();
            lats[i] = nodes.get(i).p.getLat();
        }
        int[] order = HilbertCurve.order(lons, lats);
        Deque<Node> queue = new ArrayDeque<>();
        int[] depth = new int[2];
        Node previous = null;
        for (int k : order) {
            Node v = nodes.get(k);
            if (v.labeled) continue;
            // the first node of a new component
            int sector = startDepths(v, previous, depth);
            labelNode(v, sector, depth, queue);
            while (!queue.isEmpty()) {
                Node n = queue.poll();
                End end = n.pending;
                for (int g = 0; g < 2; g++) depth[g] = end.leftOut(g);
                labelNode(n, end.index, depth, queue);
            }
            previous = v;
        }
    }

    // the depths of a sector at v, and that sector: by a walk from the node of the previous component, or from a
    // reference position
    private int startDepths(Node v, Node previous, int[] depth) {
        NVector p = v.p;
        int[] crossings = new int[2];
        if (previous != null && !antipodal(previous.p, p)) {
            walk(previous.p, p, crossings);
            int start = sectorAt(previous, p, false);
            for (int g = 0; g < 2; g++) depth[g] = depthIn(previous, start, g) + crossings[g];
            return sectorAt(v, previous.p, true);
        }
        boolean second = antipodal(reference, p);
        NVector q = second ? reference2 : reference;
        int[] d = second ? reference2Depth : referenceDepth;
        walk(q, p, crossings);
        for (int g = 0; g < 2; g++) depth[g] = d[g] + crossings[g];
        return sectorAt(v, q, true);
    }

    // the sector at node n that contains the direction of the target, rotated infinitesimally counterclockwise
    // (plus) or clockwise; 0 if the node has no edges
    private static int sectorAt(Node n, NVector target, boolean plus) {
        int k = n.star.size();
        if (k == 0) return 0;
        NVector[] targets = new NVector[k];
        for (int i = 0; i < k; i++) targets[i] = n.star.get(i).to.p;
        return Walks.sector(n.p, targets, target, plus);
    }

    private static int depthIn(Node n, int sector, int g) {
        return n.star.isEmpty() ? n.depth[g] : n.star.get(sector).leftOut(g);
    }

    /**
     * Adds the change of depth along the walk from u to v, across the snapped ring edges, to crossings
     */
    void walk(NVector u, NVector v, int[] crossings) {
        if (ringTree == null) {
            ringEdges = new ArrayList<>();
            for (Edge e : edges) {
                if (e.delta[A] != 0 || e.delta[B] != 0) ringEdges.add(e);
            }
            double[] boxes = new double[6 * ringEdges.size()];
            for (int i = 0; i < ringEdges.size(); i++) {
                Edge e = ringEdges.get(i);
                BoxTree.edgeBox(e.n0.p, e.n1.p, boxes, 6 * i);
            }
            ringTree = new BoxTree(boxes);
        }
        if (ringEdges.isEmpty()) return;
        ringTree.query(Walks.box(u, v), i -> {
            Edge e = ringEdges.get(i);
            int c = Walks.crossing(u, v, e.n0.p, e.n1.p);
            if (c == 0) return;
            crossings[A] += c * e.delta[A];
            crossings[B] += c * e.delta[B];
        });
    }

    // labels the edges around the node, given the depths of the sector that follows end number sector
    private void labelNode(Node n, int sector, int[] depth, Deque<Node> queue) {
        n.labeled = true;
        int k = n.star.size();
        if (k == 0) {
            for (int g = 0; g < 2; g++) {
                n.depth[g] = depth[g];
                n.areaAll[g] = n.areaAny[g] = depth[g] > 0;
            }
            return;
        }
        if (sectors[0].length < k) sectors = new int[2][2 * k];
        for (int g = 0; g < 2; g++) {
            int[] s = sectors[g];
            s[sector] = depth[g];
            for (int j = 1; j < k; j++) {
                int i = (sector + j) % k;
                s[i] = s[(i + k - 1) % k] + n.star.get(i).deltaOut(g);
            }
            boolean all = true, any = false;
            for (int i = 0; i < k; i++) {
                all &= s[i] > 0;
                any |= s[i] > 0;
            }
            n.areaAll[g] = all;
            n.areaAny[g] = any;
        }
        for (int i = 0; i < k; i++) {
            End end = n.star.get(i);
            Edge e = end.edge;
            int previous = (i + k - 1) % k;
            if (e.labeled) {
                for (int g = 0; g < 2; g++) {
                    int leftOut = end.forward ? e.left[g] : e.right[g];
                    int rightOut = end.forward ? e.right[g] : e.left[g];
                    if (leftOut != sectors[g][i] || rightOut != sectors[g][previous]) {
                        throw new IllegalStateException("Inconsistent depths in the overlay graph: is the input "
                                + "valid?");
                    }
                }
                continue;
            }
            for (int g = 0; g < 2; g++) {
                int leftOut = sectors[g][i], rightOut = sectors[g][previous];
                e.left[g] = end.forward ? leftOut : rightOut;
                e.right[g] = end.forward ? rightOut : leftOut;
            }
            e.labeled = true;
            Node far = end.to;
            if (!far.labeled && !far.queued) {
                far.queued = true;
                far.pending = end.reverse();
                queue.add(far);
            }
        }
    }

    // ---------------------------------------------------------------------------------------------------------
    // selection
    // ---------------------------------------------------------------------------------------------------------

    /**
     * @return whether a point that is (or is not) in the first and the second geometry is in the result
     */
    static boolean holds(Overlay.Operation op, boolean a, boolean b) {
        switch (op) {
            case INTERSECTION:
                return a && b;
            case UNION:
                return a || b;
            case DIFFERENCE:
                return a && !b;
            default:
                return a != b;
        }
    }

    /**
     * Marks the faces and edges of the result: the faces for which the operation holds, and the edges for which it
     * holds that are not next to such a face
     */
    void select(Overlay.Operation op) {
        for (Edge e : edges) {
            e.resultLeft = holds(op, e.left[A] > 0, e.left[B] > 0);
            e.resultRight = holds(op, e.right[A] > 0, e.right[B] > 0);
            e.resultLine = !e.resultLeft && !e.resultRight && holds(op, e.in(A), e.in(B));
        }
    }

    /**
     * @return whether the operation holds at the reference position
     */
    boolean referenceInResult(Overlay.Operation op) {
        return holds(op, referenceDepth[A] > 0, referenceDepth[B] > 0);
    }
}
