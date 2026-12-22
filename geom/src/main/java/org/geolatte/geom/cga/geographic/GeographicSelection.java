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

import org.geolatte.geom.cga.Overlay;
import org.geolatte.geom.cga.geographic.GeographicRelateComputer.ChainData;
import org.geolatte.geom.cga.geographic.GeographicRelateComputer.Edge;
import org.geolatte.geom.cga.geographic.GeographicRelateComputer.End;
import org.geolatte.geom.cga.geographic.GeographicRelateComputer.Node;
import org.geolatte.geom.cga.geographic.GeographicRelateComputer.Source;

import java.util.ArrayList;
import java.util.List;

/**
 * The result of an overlay operation, selected on the exact arrangement of the two operands
 * ({@link GeographicRelateComputer#arrange}): nothing is rounded here.
 *
 * <p>The arrangement partitions the ellipsoid into nodes, open edges and open faces, and the location relative to
 * each operand is constant on each of them. The operation is evaluated on each cell:</p>
 * <ul>
 *     <li>a face is in the result if the operation holds for "covered by a polygon of the operand";</li>
 *     <li>an edge between a face in the result and a face outside it is a <b>boundary</b> edge. It is kept with the
 *     result on a known side;</li>
 *     <li>an edge with no face of the result next to it is a <b>line</b> edge if the operation holds for "the edge
 *     is in the operand" (on a line, or on or in a polygon);</li>
 *     <li>a node with no edge or face of the result at it is a <b>point</b> if the operation holds for "the node is
 *     in the operand".</li>
 * </ul>
 * <p>The result is the closure of the selected faces, edges and points. So a difference keeps the points of the
 * boundary that it has in common with the second operand, as a closed geometry must.</p>
 *
 * <p>The operation is a {@link Rule}: one of the binary operations, or the complement of the first operand, for
 * which no edge or node is in the result unless a face of it is next to it.</p>
 *
 * <p>The selected edges are joined into <b>runs</b>. A run follows one chain of an operand from a node to a node,
 * and nothing else of the selection meets it in between: a node in the interior of a segment at which exactly two
 * selected edges meet, both parts of that segment with the same role, is not an end of a run, unless it is a vertex
 * of another chain along these edges. Such a node exists only because of geometry that is not selected (an edge of
 * the other operand that crosses a line that is kept whole, say), and the result does not depend on it.</p>
 */
final class GeographicSelection {

    static final int A = GeographicRelateComputer.A, B = GeographicRelateComputer.B;

    /**
     * An operation, as a function of whether a point is in the first and in the second operand.
     */
    @FunctionalInterface
    interface Rule {

        /** The closure of the points of the ellipsoid that are not in the first operand; the second is ignored. */
        Rule COMPLEMENT = (a, b) -> !a;

        /**
         * @return whether a point that is (or is not) in the first and the second operand is in the result
         */
        boolean holds(boolean a, boolean b);

        static Rule of(Overlay.Operation op) {
            switch (op) {
                case INTERSECTION:
                    return (a, b) -> a && b;
                case UNION:
                    return (a, b) -> a || b;
                case DIFFERENCE:
                    return (a, b) -> a && !b;
                default:
                    return (a, b) -> a != b;
            }
        }
    }

    // the roles of an edge
    static final int NONE = 0, LEFT = 1, RIGHT = 2, LINE = 3, COVERED = 4;

    /**
     * A part of a chain between two nodes: from {@code from}, along segment {@code first} of the chain, through the
     * vertices first + 1 to last, to {@code to} along segment {@code last}. A node lies at the vertex where its
     * segment starts (from) or ends (to), or else in the interior of that segment.
     */
    static final class Run {
        final ChainData chain;
        final Node from, to;
        final int first, last;
        final boolean fromAtVertex, toAtVertex;
        /** {@link #LEFT} or {@link #RIGHT}: the side of the result, for a boundary; {@link #LINE} for a line. */
        final int role;
        /** For a line: 1 if the first input line along it has the direction of the run, -1 if the reverse, else 0. */
        final int direction;

        Run(Source start, Source end, int role, int direction) {
            this.chain = start.chain;
            this.from = start.u;
            this.first = start.first;
            this.fromAtVertex = start.uAtVertex;
            this.to = end.v;
            this.last = end.last;
            this.toAtVertex = end.vAtVertex;
            this.role = role;
            this.direction = direction;
        }

        int segments() {
            return last - first + 1;
        }
    }

    final GeographicRelateComputer arrangement;
    final List<Run> runs = new ArrayList<>();
    /** The nodes of the result that no edge or face of the result contains. */
    final List<Node> points = new ArrayList<>();
    /** The number of boundary edges and line edges of the arrangement that are selected. */
    int boundaryEdges, lineEdges;
    /** Without boundary edges: whether the faces are all in the result (true) or all outside it. */
    boolean everywhere;

    private GeographicSelection(GeographicRelateComputer arrangement) {
        this.arrangement = arrangement;
    }

    /**
     * @throws IllegalStateException if the depths of the arrangement are inconsistent, which they are not for valid
     *                               operands
     */
    static GeographicSelection of(GeographicElements a, GeographicElements b, Overlay.Operation op) {
        return of(a, b, Rule.of(op));
    }

    /**
     * @throws IllegalStateException if the depths of the arrangement are inconsistent, which they are not for valid
     *                               operands
     */
    static GeographicSelection of(GeographicElements a, GeographicElements b, Rule op) {
        GeographicRelateComputer arrangement = new GeographicRelateComputer(a, b);
        List<Node> nodes = arrangement.arrange(true);
        if (arrangement.inconsistencies > 0) {
            throw new IllegalStateException("Inconsistent depths in the overlay graph: is the input valid?");
        }
        GeographicSelection selection = new GeographicSelection(arrangement);
        selection.selectEdges(op);
        selection.selectPoints(nodes, op);
        selection.buildRuns();
        return selection;
    }

    boolean isEmpty() {
        return runs.isEmpty() && points.isEmpty();
    }

    private void selectEdges(Rule op) {
        List<Edge> edges = arrangement.edges();
        // without edges the ellipsoid, minus the points, is one face outside both operands
        everywhere = op.holds(false, false);
        boolean first = true;
        for (Edge e : edges) {
            boolean left = op.holds(e.left[A] > 0, e.left[B] > 0);
            boolean right = op.holds(e.right[A] > 0, e.right[B] > 0);
            if (first) {
                everywhere = left;
                first = false;
            }
            if (left && right) {
                e.selected = COVERED;
            } else if (left || right) {
                e.selected = left ? LEFT : RIGHT;
                boundaryEdges++;
            } else if (op.holds(e.in(A), e.in(B))) {
                e.selected = LINE;
                lineEdges++;
            } else {
                e.selected = NONE;
            }
        }
    }

    private static boolean in(Node n, int g) {
        if (n.areaAny[g] || n.point[g]) return true;
        for (End end : n.star) {
            if (end.edge.line[g]) return true;
        }
        return false;
    }

    private void selectPoints(List<Node> nodes, Rule op) {
        for (Node n : nodes) {
            if (!op.holds(in(n, A), in(n, B))) continue;
            boolean covered;
            if (n.star.isEmpty()) {
                // in a face of the result?
                covered = op.holds(n.depth[A] > 0, n.depth[B] > 0);
            } else {
                covered = false;
                for (End end : n.star) covered |= end.edge.selected != NONE;
            }
            if (!covered) points.add(n);
        }
    }

    private static boolean isSelected(Edge e) {
        return e.selected == LEFT || e.selected == RIGHT || e.selected == LINE;
    }

    // the selected edge that continues e through the node at its end, if that node is not an end of a run
    private static Edge continuation(Edge e) {
        Source s = e.source;
        if (s.vAtVertex) return null;
        Node x = e.n1;
        Edge other = null;
        for (End end : x.star) {
            Edge f = end.edge;
            if (f == e || !isSelected(f)) continue;
            if (other != null && other != f) return null;
            other = f;
        }
        if (other == null) return null;
        Source t = other.source;
        if (t.chain != s.chain || t.u != x || t.uAtVertex || t.first != s.last) return null;
        if (other.selected != e.selected || other.direction != e.direction) return null;
        // a vertex at the node is a vertex of the selection if another chain runs along these edges; otherwise it
        // belongs to geometry that only touches them, and that is not selected: it would be a third end
        if (x.vertex != null && (e.chains > 1 || other.chains > 1)) return null;
        return other;
    }

    private void buildRuns() {
        List<Edge> edges = arrangement.edges();
        for (Edge e : edges) {
            if (!isSelected(e)) continue;
            Edge next = continuation(e);
            if (next != null) {
                e.next = next;
                next.continued = true;
            }
        }
        for (Edge e : edges) {
            if (!isSelected(e) || e.continued) continue;
            Edge last = e;
            while (last.next != null) last = last.next;
            runs.add(new Run(e.source, last.source, e.selected, e.selected == LINE ? e.direction : 0));
        }
    }
}
