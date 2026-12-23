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
import org.geolatte.geom.cga.IntersectionMatrix;
import org.geolatte.geom.cga.geographic.exact.EllipsoidPredicates.EdgeOrder;
import org.geolatte.geom.curve.HilbertCurve;

import java.util.*;

import static org.geolatte.geom.cga.geographic.exact.EllipsoidPredicates.*;

/**
 * Computes the DE-9IM matrix of two geographic geometries, exactly and with union semantics; see
 * {@link GeographicRelate}. This mirrors the planar {@code RelateComputer}, on the sphere of surface normals, where
 * the edges are great circle arcs and all predicates are exact ({@link org.geolatte.geom.cga.geographic.exact}).
 *
 * <ol>
 *     <li><b>Nodes</b> are the points where elements meet: points, line endpoints, the first vertex of each ring,
 *     and all points where edges that are not consecutive in a line or ring meet. A crossing point of two edges is
 *     not representable; it is identified by the pair of edges, and ordered along an edge exactly
 *     ({@code compareAlong}). Nodes at the same position are merged: two nodes at the same position always lie on a
 *     common edge, and are found equal when the nodes on each edge are sorted along it, or when two vertices meet
 *     ({@code samePosition}).</li>
 *     <li><b>Edges</b> are the parts of lines and rings between consecutive nodes. Coinciding parts of edges
 *     (overlaps) become one edge. Each edge records, for each geometry, whether a line runs along it, and the net
 *     number of rings that have it on their boundary with their interior to its left.</li>
 *     <li>The edges around each node are sorted counterclockwise ({@code compareDirections}, or
 *     {@code compareDirectionsAtCrossing} at a crossing point), and the <b>depth</b> of each geometry (the number of
 *     its polygons covering a face) is propagated around the nodes and along the edges. The depth of one face of
 *     each connected component comes from a walk ({@link Walks}) from a node of a component labelled before, or
 *     from a reference position whose depth is computed ring by ring.</li>
 * </ol>
 * <p>Nodes, edges, and the faces next to the edges partition the sphere into cells, in each of which the location
 * relative to each geometry is constant. When there are edges, every face is next to one; otherwise the sphere,
 * minus the points, is a single face in the exterior of both geometries.</p>
 */
final class GeographicRelateComputer {

    static final int A = 0, B = 1;
    static final int POINT = 0, LINE = 1, RING = 2;

    private final Operand[] operands;
    private final List<Node> allNodes = new ArrayList<>();
    private final List<Seg> incident = new ArrayList<>();   // the segments with nodes in their interior
    private final List<Edge> edges = new ArrayList<>();
    private final Map<Long, Edge> sharedEdges = new HashMap<>();
    private int[][] sectors = new int[2][8];
    int inconsistencies = 0;   // edges that received different depths from their two ends (invalid input)
    private boolean keepSources;

    GeographicRelateComputer(GeographicElements a, GeographicElements b) {
        this.operands = new Operand[]{new Operand(A, a), new Operand(B, b)};
    }

    IntersectionMatrix compute() {
        return matrix(arrange(false));
    }

    /**
     * Builds the arrangement of the two geometries: the nodes, the edges between them with the depths of the faces
     * on both sides, and the cyclic order of the edges around each node. Everything is decided exactly, on the
     * input.
     *
     * @param sources whether each edge keeps the ranges of the chains that run along it (see {@link Source})
     * @return the nodes; the edges are {@link #edges()}
     */
    List<Node> arrange(boolean sources) {
        this.keepSources = sources;
        findContacts();
        addRequiredNodes();
        closeRings();
        mergeAlongSegments();
        for (int g = 0; g < 2; g++) {
            for (ChainData c : operands[g].chains) buildEdges(c);
        }
        List<Node> nodes = canonicalNodes();
        for (Node n : nodes) sortStar(n);
        label(nodes);
        return nodes;
    }

    List<Edge> edges() {
        return edges;
    }

    Operand operand(int g) {
        return operands[g];
    }

    // ---------------------------------------------------------------------------------------------------------
    // data
    // ---------------------------------------------------------------------------------------------------------

    /**
     * A geometry with an R-tree on its points (items 0 to p - 1) and on the segments of its lines and rings (the
     * following items, chain after chain)
     */
    static final class Operand {
        final int geom;
        final GeographicElements elements;
        final NVector[] points;
        final ChainData[] chains;
        final int[] offsets;          // the item of the first segment of each chain
        final BoxTree tree;
        final Seg[] pointSegs;
        final int[] ringsPerPolygon;
        private Reference reference;

        Operand(int geom, GeographicElements elements) {
            this.geom = geom;
            this.elements = elements;
            this.points = elements.points.toArray(new NVector[0]);
            int k = elements.chains.size();
            this.chains = new ChainData[k];
            this.offsets = new int[k];
            int items = points.length;
            for (int i = 0; i < k; i++) {
                GeographicElements.Chain c = elements.chains.get(i);
                chains[i] = new ChainData(geom, i, c);
                offsets[i] = items;
                items += c.segments();
            }
            double[] boxes = new double[6 * items];
            // the segments of the rings of a polygon form a group: they need not be tested against each other
            int[] groups = new int[items];
            Arrays.fill(groups, BoxTree.NONE);
            for (int i = 0; i < points.length; i++) BoxTree.pointBox(points[i], boxes, 6 * i);
            int polygons = 0;
            for (int i = 0; i < k; i++) {
                NVector[] vs = chains[i].vs;
                for (int j = 0; j + 1 < vs.length; j++) BoxTree.edgeBox(vs[j], vs[j + 1], boxes, 6 * (offsets[i] + j));
                if (chains[i].kind == RING) {
                    Arrays.fill(groups, offsets[i], offsets[i] + chains[i].segments(), chains[i].polygon);
                    polygons = Math.max(polygons, chains[i].polygon + 1);
                }
            }
            this.tree = new BoxTree(boxes, groups);
            this.pointSegs = new Seg[points.length];
            this.ringsPerPolygon = new int[polygons];
            for (ChainData c : chains) if (c.kind == RING) ringsPerPolygon[c.polygon]++;
        }

        // the chain of an item that is a segment
        int chainOf(int item) {
            int i = Arrays.binarySearch(offsets, item);
            if (i >= 0) {
                while (i + 1 < offsets.length && offsets[i + 1] == item) i++;   // skip chains without segments
                return i;
            }
            return -i - 2;
        }
    }

    static final class ChainData {
        final int geom, index, kind;
        final NVector[] vs;
        final int polygon;
        final Seg[] segs;
        final Node[] nodes;   // per vertex, if it is a node; for a ring, vertex n is vertex 0
        final GeographicElements.Chain source;

        ChainData(int geom, int index, GeographicElements.Chain c) {
            this.source = c;
            this.geom = geom;
            this.index = index;
            this.kind = c.kind == GeographicElements.RING ? RING : LINE;
            this.vs = c.vs;
            this.polygon = c.polygon;
            this.segs = new Seg[vs.length - 1];
            this.nodes = new Node[vs.length];
        }

        int segments() {
            return vs.length - 1;
        }

        boolean consecutive(int i, int j) {
            int n = segments();
            return Math.abs(i - j) == 1 || (kind == RING && n > 2 && Math.abs(i - j) == n - 1);
        }
    }

    /**
     * A segment (from vertex index to index + 1 of its chain) or a point, with the nodes in its interior
     */
    static final class Seg {
        final int geom, kind;
        final ChainData chain;   // null for a point
        final int index;         // the segment, or the point
        final NVector a, b;
        final List<Incidence> incidences = new ArrayList<>(2);
        boolean overlapping;
        Node point;              // the node of a point

        Seg(int geom, int kind, ChainData chain, int index, NVector a, NVector b) {
            this.geom = geom;
            this.kind = kind;
            this.chain = chain;
            this.index = index;
            this.a = a;
            this.b = b;
        }
    }

    /**
     * A node in the interior of a segment: a vertex of another element, or the crossing point with another segment
     */
    static final class Incidence {
        final Node node;
        final NVector vertex;   // the vertex, or null for a crossing point
        final Seg other;        // the crossing segment, or null for a vertex
        EdgeOrder.Point along;  // its place along the segment, for sorting

        Incidence(Node node, NVector vertex, Seg other) {
            this.node = node;
            this.vertex = vertex;
            this.other = other;
        }
    }

    static final class Node {
        final int id;
        Node parent = this;
        NVector vertex;          // the exact position, if a vertex lies at the node
        Seg s, t;                // the segments of a crossing point, if no vertex lies at the node
        final List<End> star = new ArrayList<>(2);
        final int[] endpoints = new int[2];      // number of line endpoints at the node, per geometry
        final boolean[] point = new boolean[2];  // a point of the geometry lies at the node
        final boolean[] areaAll = new boolean[2], areaAny = new boolean[2];
        final int[] depth = new int[2];          // for a node without edges
        boolean labeled, queued;
        End pending;             // the end through which a queued node was reached

        Node(int id, NVector vertex, Seg s, Seg t) {
            this.id = id;
            this.vertex = vertex;
            this.s = s;
            this.t = t;
        }
    }

    /**
     * A part of a chain that runs along an edge of the arrangement: from the node u, which it leaves along segment
     * {@code first} of the chain, to the node v, at which it arrives along segment {@code last}. Between them it
     * follows the chain, through the vertices first + 1 to last. A node lies at the vertex where its segment starts
     * (u) or ends (v), or else in the interior of that segment.
     */
    static final class Source {
        final ChainData chain;
        final Node u, v;
        final int first, last;
        final boolean uAtVertex, vAtVertex;

        Source(ChainData chain, Node u, int first, boolean uAtVertex, Node v, int last, boolean vAtVertex) {
            this.chain = chain;
            this.u = u;
            this.first = first;
            this.uAtVertex = uAtVertex;
            this.v = v;
            this.last = last;
            this.vAtVertex = vAtVertex;
        }
    }

    static final class Edge {
        final Node n0, n1;
        final int[] delta = new int[2];
        final boolean[] line = new boolean[2];
        final int[] left = new int[2], right = new int[2];
        boolean labeled;
        /** The first chain along the edge, in the direction of the edge; null unless sources are kept. */
        Source source;

        Edge(Node n0, Node n1) {
            this.n0 = n0;
            this.n1 = n1;
        }

        /** The direction of the first line along the edge: 1 from n0 to n1, -1 from n1 to n0, 0 if none. */
        int direction;
        /** For the selection of an overlay: the role of the edge in the result (see GeographicSelection). */
        int selected;
        Edge next;
        boolean continued;

        /** The number of chains along the edge. */
        int chains;

        void add(ChainData c, int sign) {
            chains++;
            if (c.kind == LINE) {
                line[c.geom] = true;
                if (direction == 0) direction = sign;
            } else {
                delta[c.geom] += sign;   // the interior of a ring lies to its left
            }
        }

        boolean in(int g) {
            return left[g] > 0 || right[g] > 0 || line[g];
        }
    }

    /**
     * An edge leaving a node, along the segment from {@code from} towards {@code to}
     */
    static final class End {
        final Edge edge;
        final boolean forward;   // leaves from edge.n0
        final NVector from, to;
        int index;               // the position in the sorted star

        End(Edge edge, boolean forward, NVector from, NVector to) {
            this.edge = edge;
            this.forward = forward;
            this.from = from;
            this.to = to;
        }

        int deltaOut(int g) {
            return forward ? edge.delta[g] : -edge.delta[g];
        }

        // the depth of the sector that follows this end counterclockwise (to its left)
        int leftOut(int g) {
            return forward ? edge.left[g] : edge.right[g];
        }

        Node far() {
            return forward ? edge.n1 : edge.n0;
        }

        End reverse() {
            for (End e : far().star) {
                if (e.edge == edge && e.forward != forward) return e;
            }
            throw new IllegalStateException();
        }
    }

    private static final class Reference {
        final NVector p1, p2;
        final int d1, d2;

        Reference(NVector p1, int d1, NVector p2, int d2) {
            this.p1 = p1;
            this.d1 = d1;
            this.p2 = p2;
            this.d2 = d2;
        }
    }

    // ---------------------------------------------------------------------------------------------------------
    // nodes
    // ---------------------------------------------------------------------------------------------------------

    private Node newNode(NVector vertex, Seg s, Seg t) {
        Node n = new Node(allNodes.size(), vertex, s, t);
        allNodes.add(n);
        return n;
    }

    static Node find(Node n) {
        while (n.parent != n) {
            n.parent = n.parent.parent;
            n = n.parent;
        }
        return n;
    }

    // merges two nodes at the same position
    private static void union(Node x, Node y) {
        Node rx = find(x), ry = find(y);
        if (rx == ry) return;
        if (ry.id < rx.id) {
            Node swap = rx;
            rx = ry;
            ry = swap;
        }
        ry.parent = rx;
        if (rx.vertex == null && ry.vertex != null) rx.vertex = ry.vertex;
        if (rx.s == null && ry.s != null) {
            rx.s = ry.s;
            rx.t = ry.t;
        }
    }

    private Node vertexNode(ChainData c, int v) {
        if (c.kind == RING && v == c.segments()) v = 0;
        Node n = c.nodes[v];
        if (n == null) n = c.nodes[v] = newNode(c.vs[v], null, null);
        return n;
    }

    private Node vertexNode(Seg s, int end) {
        return vertexNode(s.chain, s.index + end);
    }

    private Seg seg(ChainData c, int i) {
        Seg s = c.segs[i];
        if (s == null) s = c.segs[i] = new Seg(c.geom, c.kind, c, i, c.vs[i], c.vs[i + 1]);
        return s;
    }

    private Seg item(int g, int item) {
        Operand op = operands[g];
        if (item < op.points.length) {
            Seg s = op.pointSegs[item];
            if (s == null) {
                NVector p = op.points[item];
                s = op.pointSegs[item] = new Seg(g, POINT, null, item, p, p);
                s.point = newNode(p, null, null);
            }
            return s;
        }
        int k = op.chainOf(item);
        return seg(op.chains[k], item - op.offsets[k]);
    }

    private void addIncidence(Seg s, Node n, NVector vertex, Seg other) {
        if (s.incidences.isEmpty()) incident.add(s);
        s.incidences.add(new Incidence(n, vertex, other));
    }

    // ---------------------------------------------------------------------------------------------------------
    // contacts
    // ---------------------------------------------------------------------------------------------------------

    // the pairs of elements that may meet, except the segments of the rings of one polygon, which the tree does not
    // report: the rings of a valid polygon are simple, and meet each other at most in single points where they do
    // not cross, and so in vertices of one of them (closeRings)
    private void findContacts() {
        for (int g = 0; g < 2; g++) {
            final int geom = g;
            operands[g].tree.selfJoin((i, j) -> {
                contact(item(geom, i), item(geom, j));
                return false;
            });
        }
        BoxTree.join(operands[A].tree, operands[B].tree, (i, j) -> {
            contact(item(A, i), item(B, j));
            return false;
        });
    }

    private void contact(Seg s, Seg t) {
        if (s.kind == POINT && t.kind == POINT) {
            if (samePosition(s.a, t.a)) union(s.point, t.point);
            return;
        }
        if (s.kind == POINT) {
            pointOn(s, t);
            return;
        }
        if (t.kind == POINT) {
            pointOn(t, s);
            return;
        }
        SegmentIntersection kind = edgeIntersection(s.a, s.b, t.a, t.b);
        if (s.chain == t.chain && s.chain.consecutive(s.index, t.index)) {
            // consecutive segments meet in their common vertex; they overlap if the chain turns back there
            if (kind == SegmentIntersection.OVERLAPPING) overlap(s, t);
            return;
        }
        switch (kind) {
            case DISJOINT:
                return;
            case CROSSING: {
                Node n = newNode(null, s, t);
                addIncidence(s, n, null, t);
                addIncidence(t, n, null, s);
                return;
            }
            case TOUCHING:
                endpointOn(s, 0, t);
                endpointOn(s, 1, t);
                endpointOn(t, 0, s);
                endpointOn(t, 1, s);
                return;
            default:
                overlap(s, t);
        }
    }

    // the endpoints of overlapping segments are nodes, so that the overlapping parts are edges between nodes
    private void overlap(Seg s, Seg t) {
        s.overlapping = true;
        t.overlapping = true;
        for (int end = 0; end < 2; end++) {
            vertexNode(s, end);
            vertexNode(t, end);
            endpointOn(s, end, t);
            endpointOn(t, end, s);
        }
    }

    private void pointOn(Seg p, Seg t) {
        if (!onEdge(t.a, t.b, p.a)) return;
        if (samePosition(p.a, t.a)) union(p.point, vertexNode(t, 0));
        else if (samePosition(p.a, t.b)) union(p.point, vertexNode(t, 1));
        else addIncidence(t, p.point, p.a, null);
    }

    // if endpoint `end` of s lies on t, it is a node, of s and of t
    private void endpointOn(Seg s, int end, Seg t) {
        NVector x = end == 0 ? s.a : s.b;
        if (!onEdge(t.a, t.b, x)) return;
        Node n = vertexNode(s, end);
        if (samePosition(x, t.a)) union(n, vertexNode(t, 0));
        else if (samePosition(x, t.b)) union(n, vertexNode(t, 1));
        else addIncidence(t, n, x, null);
    }

    /*
     * Makes each node at a vertex of a ring a node of the other rings of the same polygon that pass through it, as
     * the contacts would have. The contacts between rings of one polygon are not computed (findContacts); all other
     * contacts are, so that every node is a node of every chain through it once this is done:
     * - at a vertex of a ring R of polygon P, a chain that is not a ring of P met R in the contacts;
     * - at a vertex of another chain C, or at a crossing of segments of chains C and D: C and D are not both rings of
     *   P, and say C is not. Then every ring of P through the node met C, and its node merges with this one along C.
     * Nodes made here are at positions done here, so one pass over the nodes that are there before suffices.
     */
    private void closeRings() {
        for (int g = 0; g < 2; g++) {
            Operand op = operands[g];
            // the segments that start at a node, of the rings of polygons with more than one ring
            List<Seg> segs = new ArrayList<>();
            for (ChainData c : op.chains) {
                if (c.kind != RING || op.ringsPerPolygon[c.polygon] < 2) continue;
                for (int v = 0; v < c.segments(); v++) if (c.nodes[v] != null) segs.add(seg(c, v));
            }
            double[] box = new double[6];
            for (Seg s : segs) {
                ChainData c = s.chain;
                BoxTree.pointBox(s.a, box, 0);
                op.tree.query(box, item -> {
                    if (item < op.points.length) return;
                    int j = op.chainOf(item);
                    ChainData d = op.chains[j];
                    if (d == c || d.kind != RING || d.polygon != c.polygon) return;
                    endpointOn(s, 0, seg(d, item - op.offsets[j]));
                });
            }
        }
    }

    // the endpoints of lines, the first vertex of each ring and the points are nodes
    private void addRequiredNodes() {
        for (int g = 0; g < 2; g++) {
            Operand op = operands[g];
            for (ChainData c : op.chains) {
                vertexNode(c, 0);
                if (c.kind == LINE) vertexNode(c, c.segments());
            }
            for (int i = 0; i < op.points.length; i++) item(g, i);
        }
    }

    // sorts the nodes in the interior of each segment along it, and merges those at the same position
    private void mergeAlongSegments() {
        for (Seg s : incident) {
            List<Incidence> incidences = s.incidences;
            if (incidences.size() < 2) continue;
            EdgeOrder order = new EdgeOrder(s.a, s.b);
            for (Incidence i : incidences) {
                i.along = i.vertex != null ? order.position(i.vertex) : order.crossing(i.other.a, i.other.b);
            }
            // by the lower ends of the keys; then each run of keys that overlap is sorted exactly. A run ends where
            // the next key starts after the end of all its keys: every incidence of the run comes before those that
            // follow. Nodes at the same place have overlapping keys, so they are in one run
            incidences.sort(Comparator.comparingDouble(i -> i.along.lo()));
            int n = incidences.size(), from = 0;
            double end = incidences.get(0).along.hi();
            for (int k = 1; k <= n; k++) {
                if (k < n && incidences.get(k).along.lo() <= end) {
                    end = Math.max(end, incidences.get(k).along.hi());
                    continue;
                }
                if (k - from > 1) sortRun(order, incidences.subList(from, k));
                if (k < n) {
                    from = k;
                    end = incidences.get(k).along.hi();
                }
            }
        }
    }

    // sorts incidences whose keys overlap exactly, and merges those at the same place
    private static void sortRun(EdgeOrder order, List<Incidence> run) {
        run.sort((i1, i2) -> compareIncidences(order, i1, i2));
        for (int k = 1; k < run.size(); k++) {
            Incidence i1 = run.get(k - 1), i2 = run.get(k);
            if (compareIncidences(order, i1, i2) == 0) union(i1.node, i2.node);
        }
    }

    private static int compareIncidences(EdgeOrder order, Incidence i1, Incidence i2) {
        if (find(i1.node) == find(i2.node)) return 0;
        return order.compare(i1.along, i2.along);
    }

    // ---------------------------------------------------------------------------------------------------------
    // edges
    // ---------------------------------------------------------------------------------------------------------

    // splits the chain into edges at its nodes, starting at vertex 0
    private void buildEdges(ChainData c) {
        int n = c.segments();
        Node from = find(c.nodes[0]);
        int first = 0;   // the segment in which the current edge starts
        boolean atVertex = true;   // whether it starts at the first vertex of that segment
        for (int i = 0; i < n; i++) {
            if (i > 0 && c.nodes[i] != null) {
                Node v = find(c.nodes[i]);
                addEdge(c, from, first, atVertex, v, i - 1, true);
                from = v;
                first = i;
                atVertex = true;
            }
            Seg s = c.segs[i];
            if (s == null) continue;
            Node previous = null;
            for (Incidence incidence : s.incidences) {
                Node v = find(incidence.node);
                if (v == previous) continue;
                addEdge(c, from, first, atVertex, v, i, false);
                from = previous = v;
                first = i;
                atVertex = false;
            }
        }
        addEdge(c, from, first, atVertex, find(c.kind == RING ? c.nodes[0] : c.nodes[n]), n - 1, true);
    }

    // adds the edge from u to v, which leaves u along segment first and arrives at v along segment last
    private void addEdge(ChainData c, Node u, int first, boolean uAtVertex, Node v, int last, boolean vAtVertex) {
        Seg firstSeg = c.segs[first];
        boolean shared = first == last && firstSeg != null && firstSeg.overlapping;
        long key = u.id < v.id ? ((long) u.id << 32) | v.id : ((long) v.id << 32) | u.id;
        if (shared) {
            Edge e = sharedEdges.get(key);
            if (e != null) {
                e.add(c, e.n0 == u ? 1 : -1);
                return;
            }
        }
        Edge e = new Edge(u, v);
        e.add(c, 1);
        if (keepSources) e.source = new Source(c, u, first, uAtVertex, v, last, vAtVertex);
        edges.add(e);
        NVector[] vs = c.vs;
        u.star.add(new End(e, true, vs[first], vs[first + 1]));
        v.star.add(new End(e, false, vs[last + 1], vs[last]));
        if (shared) sharedEdges.put(key, e);
    }

    private List<Node> canonicalNodes() {
        for (int g = 0; g < 2; g++) {
            Operand op = operands[g];
            for (ChainData c : op.chains) {
                if (c.kind != LINE) continue;
                find(c.nodes[0]).endpoints[g]++;
                find(c.nodes[c.segments()]).endpoints[g]++;
            }
            for (Seg p : op.pointSegs) find(p.point).point[g] = true;
        }
        List<Node> nodes = new ArrayList<>();
        for (Node n : allNodes) if (n.parent == n) nodes.add(n);
        return nodes;
    }

    // sorts the ends around the node counterclockwise
    private static void sortStar(Node n) {
        List<End> star = n.star;
        if (star.size() > 1) {
            if (n.vertex != null) {
                NVector o = n.vertex;
                star.sort((e1, e2) -> compareDirections(o, e1.to, e2.to));
            } else if (!crossingStar(n)) {
                Seg s = n.s, t = n.t;
                star.sort((e1, e2) -> compareDirectionsAtCrossing(s.a, s.b, t.a, t.b, e1.from, e1.to, e2.from,
                        e2.to));
            }
        }
        for (int i = 0; i < star.size(); i++) star.get(i).index = i;
    }

    // the star of a proper crossing of two segments s and t, and nothing else: counterclockwise from s forward, t
    // leaves towards its endpoint on the left of s
    private static boolean crossingStar(Node n) {
        List<End> star = n.star;
        if (star.size() != 4) return false;
        Seg s = n.s, t = n.t;
        End[] ends = new End[4];   // s forward, t forward, s backward, t backward
        for (End e : star) {
            int k;
            if (e.from == s.a && e.to == s.b) k = 0;
            else if (e.from == t.a && e.to == t.b) k = 1;
            else if (e.from == s.b && e.to == s.a) k = 2;
            else if (e.from == t.b && e.to == t.a) k = 3;
            else return false;
            if (ends[k] != null) return false;
            ends[k] = e;
        }
        boolean tbLeft = orientation(s.a, s.b, t.b) > 0;
        star.clear();
        star.add(ends[0]);
        star.add(ends[tbLeft ? 1 : 3]);
        star.add(ends[2]);
        star.add(ends[tbLeft ? 3 : 1]);
        return true;
    }

    // ---------------------------------------------------------------------------------------------------------
    // depth labelling
    // ---------------------------------------------------------------------------------------------------------

    private void label(List<Node> nodes) {
        // the vertex nodes, along a Hilbert curve, so that walks between consecutive components are short
        List<Node> vertices = new ArrayList<>();
        for (Node n : nodes) if (n.vertex != null) vertices.add(n);
        int count = vertices.size();
        double[] lons = new double[count], lats = new double[count];
        for (int i = 0; i < count; i++) {
            lons[i] = vertices.get(i).vertex.getLon();
            lats[i] = vertices.get(i).vertex.getLat();
        }
        int[] order = HilbertCurve.order(lons, lats);
        Deque<Node> queue = new ArrayDeque<>();
        int[] sector = new int[2], depth = new int[2];
        Node previous = null;
        for (int k : order) {
            Node v = vertices.get(k);
            if (v.labeled) continue;
            // the first node of a new component
            startDepths(v, previous, sector, depth);
            labelNode(v, sector, depth, queue);
            while (!queue.isEmpty()) {
                Node n = queue.poll();
                End end = n.pending;
                for (int g = 0; g < 2; g++) {
                    depth[g] = end.leftOut(g);
                    sector[g] = end.index;
                }
                labelNode(n, sector, depth, queue);
            }
            previous = v;
        }
    }

    // the depths of a sector at v, per geometry: by a walk from the node of the previous component, or from the
    // reference position of the geometry
    private void startDepths(Node v, Node previous, int[] sector, int[] depth) {
        NVector p = v.vertex;
        boolean fromPrevious = previous != null && !antipodal(previous.vertex, p);
        int[] crossings = new int[2];
        if (fromPrevious) {
            walk(previous.vertex, p, new boolean[]{true, true}, crossings);
            int start = sectorAt(previous, p, false);
            int end = sectorAt(v, previous.vertex, true);
            for (int g = 0; g < 2; g++) {
                depth[g] = depthIn(previous, start, g) + crossings[g];
                sector[g] = end;
            }
            return;
        }
        for (int g = 0; g < 2; g++) {
            sector[g] = 0;
            depth[g] = 0;
            if (operands[g].elements.ringCount == 0) continue;
            Reference r = reference(g);
            boolean second = antipodal(r.p1, p);
            NVector q = second ? r.p2 : r.p1;
            int d = second ? r.d2 : r.d1;
            if (samePosition(q, p)) {
                depth[g] = d;   // no ring of g passes through p: all sectors have this depth
                continue;
            }
            boolean[] which = new boolean[2];
            which[g] = true;
            crossings[g] = 0;
            walk(q, p, which, crossings);
            depth[g] = d + crossings[g];
            sector[g] = sectorAt(v, q, true);
        }
    }

    // the sector at the vertex node n that contains the direction of the target, rotated infinitesimally
    // counterclockwise (plus) or clockwise; 0 if the node has no edges
    private static int sectorAt(Node n, NVector target, boolean plus) {
        int k = n.star.size();
        if (k == 0) return 0;
        NVector[] targets = new NVector[k];
        for (int i = 0; i < k; i++) targets[i] = n.star.get(i).to;
        return Walks.sector(n.vertex, targets, target, plus);
    }

    private static int depthIn(Node n, int sector, int g) {
        return n.star.isEmpty() ? n.depth[g] : n.star.get(sector).leftOut(g);
    }

    // adds the change of depth along the walk from u to v to crossings[g], for the selected geometries
    private void walk(NVector u, NVector v, boolean[] which, int[] crossings) {
        double[] box = Walks.box(u, v);
        for (int g = 0; g < 2; g++) {
            Operand op = operands[g];
            if (!which[g] || op.elements.ringCount == 0) continue;
            int[] sum = {0};
            op.tree.query(box, item -> {
                if (item < op.points.length) return;
                int k = op.chainOf(item);
                ChainData c = op.chains[k];
                if (c.kind != RING) return;
                int j = item - op.offsets[k];
                sum[0] += Walks.crossing(u, v, c.vs[j], c.vs[j + 1]);
            });
            crossings[g] += sum[0];
        }
    }

    // two reference positions that lie on no ring of geometry g, not the same nor antipodal, with their depths
    private Reference reference(int g) {
        Operand op = operands[g];
        if (op.reference != null) return op.reference;
        NVector p1 = Walks.reference(p -> onRing(op, p));
        NVector p2 = Walks.reference(p -> onRing(op, p) || samePosition(p, p1) || antipodal(p, p1));
        int d1 = depthAt(op, p1);
        boolean[] which = new boolean[2];
        which[g] = true;
        int[] crossings = new int[2];
        walk(p1, p2, which, crossings);
        op.reference = new Reference(p1, d1, p2, d1 + crossings[g]);
        return op.reference;
    }

    private static boolean onRing(Operand op, NVector p) {
        double[] box = new double[6];
        BoxTree.pointBox(p, box, 0);
        boolean[] on = {false};
        op.tree.query(box, item -> {
            if (on[0] || item < op.points.length) return;
            int k = op.chainOf(item);
            ChainData c = op.chains[k];
            int j = item - op.offsets[k];
            if (c.kind == RING && onEdge(c.vs[j], c.vs[j + 1], p)) on[0] = true;
        });
        return on[0];
    }

    // the number of polygons of the operand that contain p, which lies on none of its rings: the sum over the rings
    // of the indicator of their left side, minus (k - 1) per polygon with k rings
    static int depthAt(Operand op, NVector p) {
        int depth = 0;
        for (ChainData c : op.chains) {
            if (c.kind == RING) depth += leftOf(c.vs, p);
        }
        for (int k : op.elements.ringsPerPolygon) depth -= k - 1;
        return depth;
    }

    /**
     * 1 if p, which does not lie on the ring, lies in the region to its left, 0 otherwise: by a walk from a vertex
     * of the ring, which starts inside the region if the direction of p lies in the interior wedge there
     */
    static int leftOf(NVector[] vs, NVector p) {
        int i = 0;
        while (antipodal(vs[i], p)) i++;   // at most one of three distinct vertices is antipodal to p
        NVector w = vs[i];
        int left = Walks.inside(vs, i, p) ? 1 : 0;
        for (int j = 0; j + 1 < vs.length; j++) left += Walks.crossing(w, p, vs[j], vs[j + 1]);
        return left;
    }

    // labels the edges around the node, given the depth per geometry of the sector that follows end sector[g]
    private void labelNode(Node n, int[] sector, int[] depth, Deque<Node> queue) {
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
            s[sector[g]] = depth[g];
            for (int j = 1; j < k; j++) {
                int i = (sector[g] + j) % k;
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
                    if (leftOut != sectors[g][i] || rightOut != sectors[g][previous]) inconsistencies++;
                }
                continue;
            }
            for (int g = 0; g < 2; g++) {
                int leftOut = sectors[g][i], rightOut = sectors[g][previous];
                e.left[g] = end.forward ? leftOut : rightOut;
                e.right[g] = end.forward ? rightOut : leftOut;
            }
            e.labeled = true;
            Node far = end.far();
            if (!far.labeled && !far.queued) {
                far.queued = true;
                far.pending = end.reverse();
                queue.add(far);
            }
        }
    }

    // ---------------------------------------------------------------------------------------------------------
    // locations and matrix
    // ---------------------------------------------------------------------------------------------------------

    static final int I = 0, BD = 1, E = 2;

    static int nodeLocation(Node n, int g) {
        if (n.areaAll[g]) return I;
        if (n.areaAny[g]) return BD;
        boolean onLine = false;
        for (End end : n.star) onLine |= end.edge.line[g];
        if (onLine) return n.endpoints[g] % 2 == 1 ? BD : I;
        return n.point[g] ? I : E;
    }

    private static int edgeLocation(Edge e, int g) {
        boolean l = e.left[g] > 0, r = e.right[g] > 0;
        if (l && r) return I;
        if (l || r) return BD;
        return e.line[g] ? I : E;
    }

    private static int faceLocation(int depth) {
        return depth > 0 ? I : E;
    }

    private IntersectionMatrix matrix(List<Node> nodes) {
        int[] m = new int[9];
        Arrays.fill(m, IntersectionMatrix.FALSE);
        if (edges.isEmpty()) m[3 * E + E] = 2;
        for (Node n : nodes) {
            set(m, nodeLocation(n, A), nodeLocation(n, B), 0);
        }
        for (Edge e : edges) {
            set(m, edgeLocation(e, A), edgeLocation(e, B), 1);
            set(m, faceLocation(e.left[A]), faceLocation(e.left[B]), 2);
            set(m, faceLocation(e.right[A]), faceLocation(e.right[B]), 2);
        }
        return new IntersectionMatrix(m, operands[A].elements.dimension, operands[B].elements.dimension);
    }

    private static void set(int[] m, int a, int b, int dimension) {
        m[3 * a + b] = Math.max(m[3 * a + b], dimension);
    }
}
