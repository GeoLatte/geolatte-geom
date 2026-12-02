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
import org.geolatte.geom.cga.geographic.GeographicOverlayGraph.End;
import org.geolatte.geom.cga.geographic.GeographicOverlayGraph.Edge;
import org.geolatte.geom.cga.geographic.GeographicOverlayGraph.Node;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;

/**
 * The polygons, lines and points of the result of an overlay, assembled from a labelled
 * {@link GeographicOverlayGraph}.
 *
 * <p>Polygons: the boundary of the result faces is traced with the result to the left, and split at repeated nodes
 * into simple cycles. Every cycle c has the result to its left, in L(c). The cycles are grouped into polygons with
 * the reference position R of the graph as the point at infinity: a cycle with R to its right is a <i>shell</i>,
 * which bounds the polygon on the side away from R; a cycle with R to its left is a <i>hole</i>. Each polygon that
 * does not contain R has exactly one shell, and each hole belongs to the innermost shell that contains it, as in the
 * plane. The holes in no shell bound the polygon that contains R. The exterior ring of each polygon is its cycle
 * with the smallest region to its left: the one whose complement, R(c), is the largest. Every choice is valid under the
 * orientation rule; this one gives the outer boundary as the exterior ring for polygons smaller than a
 * hemisphere.</p>
 *
 * <p>Lines: the result edges outside the result faces, merged into maximal lines through nodes where exactly two of
 * them meet and nothing else of the result does, and that are not endpoints of an input line. A line follows the
 * direction of the first input line along it.</p>
 *
 * <p>Points: the nodes of the result that are not on a result edge or in a result face.</p>
 */
final class GeographicOverlayResult {

    /**
     * The polygons, each as its exterior ring followed by its holes; each ring as its nodes, without repeating the
     * first
     */
    final List<List<List<Node>>> polygons = new ArrayList<>();
    final List<List<Node>> lines = new ArrayList<>();
    final List<Node> points = new ArrayList<>();

    private final GeographicOverlayGraph graph;
    private final Overlay.Operation op;
    private int stamp = 0;

    private GeographicOverlayResult(GeographicOverlayGraph graph, Overlay.Operation op) {
        this.graph = graph;
        this.op = op;
    }

    /**
     * @throws IllegalArgumentException if the result is the whole ellipsoid
     */
    static GeographicOverlayResult of(GeographicOverlayGraph graph, Overlay.Operation op) {
        GeographicOverlayResult result = new GeographicOverlayResult(graph, op);
        for (Node n : graph.nodes) n.mark = 0;
        result.buildPolygons();
        result.buildLines();
        result.buildPoints();
        return result;
    }

    // ---------------------------------------------------------------------------------------------------------
    // polygons
    // ---------------------------------------------------------------------------------------------------------

    private static final class Cycle {
        final List<Node> nodes;
        final NVector[] closed;   // the positions, closed
        double[] cap;             // for a shell: center x, y, z and the chord radius; null if L(c) is not in it
        List<Cycle> polygon;

        Cycle(List<Node> nodes) {
            this.nodes = nodes;
            int n = nodes.size();
            closed = new NVector[n + 1];
            for (int i = 0; i < n; i++) closed[i] = nodes.get(i).p;
            closed[n] = closed[0];
        }
    }

    private void buildPolygons() {
        List<Cycle> shells = new ArrayList<>(), holes = new ArrayList<>();
        NVector r = graph.reference;
        for (Edge e : graph.edges) {
            if (!e.isResultBoundary()) continue;
            End start = e.resultLeft ? e.forward : e.backward;
            if (start.visited) continue;
            for (List<Node> nodes : split(trace(start))) {
                Cycle c = new Cycle(nodes);
                if (GeographicRelateComputer.leftOf(c.closed, r) == 0) {
                    c.cap = cap(c, r);
                    shells.add(c);
                } else {
                    holes.add(c);
                }
            }
        }
        boolean referenceInResult = graph.referenceInResult(op);
        if (shells.isEmpty() && holes.isEmpty()) {
            if (referenceInResult) {
                throw new IllegalArgumentException("The result is the whole ellipsoid, which a Polygon cannot "
                        + "represent");
            }
            return;
        }
        List<List<Cycle>> groups = new ArrayList<>();
        for (Cycle s : shells) {
            s.polygon = new ArrayList<>();
            s.polygon.add(s);
            groups.add(s.polygon);
        }
        List<Cycle> outer = new ArrayList<>();   // the holes of the polygon that contains R
        if (!holes.isEmpty()) {
            // the shells whose L lies in their cap, indexed by the box of the cap; the others are always candidates
            List<Cycle> capped = new ArrayList<>(), wide = new ArrayList<>();
            for (Cycle s : shells) (s.cap != null ? capped : wide).add(s);
            double[] boxes = new double[6 * capped.size()];
            for (int i = 0; i < capped.size(); i++) {
                double[] cap = capped.get(i).cap;
                for (int k = 0; k < 3; k++) {
                    boxes[6 * i + k] = cap[k] - cap[3];
                    boxes[6 * i + 3 + k] = cap[k] + cap[3];
                }
            }
            BoxTree tree = capped.isEmpty() ? null : new BoxTree(boxes);
            double[] box = new double[6];
            for (Cycle h : holes) {
                Cycle[] inner = {null};
                Node probe = h.nodes.get(0);
                BoxTree.pointBox(probe.p, box, 0);
                if (tree != null) tree.query(box, i -> inner[0] = innermost(inner[0], capped.get(i), h));
                for (Cycle s : wide) inner[0] = innermost(inner[0], s, h);
                if (inner[0] == null) {
                    outer.add(h);
                } else {
                    inner[0].polygon.add(h);
                }
            }
        }
        if (!outer.isEmpty()) {
            if (!referenceInResult) throw new IllegalStateException("A hole of the result lies outside all shells");
            groups.add(outer);
        } else if (referenceInResult) {
            throw new IllegalStateException("The reference position lies in the result, but no cycle bounds it");
        }
        for (List<Cycle> group : groups) {
            // the exterior ring: the cycle with the smallest region to its left
            int exterior = 0;
            double best = Double.POSITIVE_INFINITY;
            for (int i = 0; group.size() > 1 && i < group.size(); i++) {
                double area = areaLeft(group.get(i));
                if (area < best) {
                    best = area;
                    exterior = i;
                }
            }
            List<List<Node>> polygon = new ArrayList<>(group.size());
            polygon.add(group.get(exterior).nodes);
            for (int i = 0; i < group.size(); i++) {
                if (i != exterior) polygon.add(group.get(i).nodes);
            }
            polygons.add(polygon);
        }
    }

    // the innermost of the shells that contain the hole: inner (or null) or s
    private Cycle innermost(Cycle inner, Cycle s, Cycle h) {
        if (!contains(s, h)) return inner;
        // the shells that contain the hole are nested: keep the innermost
        return inner == null || contains(inner, s) ? s : inner;
    }

    /**
     * A cap that contains the shell, and the region to its left: its unit center and its radius as a chord length,
     * padded; null if L(c) may not lie in it. If the cap has an angular radius below 89 degrees and R lies outside
     * it, the complement of the cap is connected, contains R and does not meet the shell, so it lies to the right of
     * the shell, and L(c) lies in the cap. A cap of at most 90 degrees is convex, so it contains the edges between
     * its vertices.
     */
    private static double[] cap(Cycle c, NVector r) {
        double cx = 0, cy = 0, cz = 0;
        int n = c.nodes.size();
        double[][] us = new double[n][];
        for (int i = 0; i < n; i++) {
            us[i] = BoxTree.unit(c.nodes.get(i).p);
            cx += us[i][0];
            cy += us[i][1];
            cz += us[i][2];
        }
        double norm = Math.sqrt(cx * cx + cy * cy + cz * cz);
        if (!(norm > 0)) return null;
        cx /= norm;
        cy /= norm;
        cz /= norm;
        double radius = 0;
        for (double[] u : us) radius = Math.max(radius, chord(u, cx, cy, cz));
        radius = radius * (1 + 1e-12) + 1e-12;
        // a chord of 2 sin(44.5 degrees)
        if (radius > 1.4) return null;
        if (chord(BoxTree.unit(r), cx, cy, cz) <= radius + 1e-12) return null;
        return new double[]{cx, cy, cz, radius};
    }

    private static double chord(double[] u, double cx, double cy, double cz) {
        double dx = u[0] - cx, dy = u[1] - cy, dz = u[2] - cz;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /**
     * @return whether the region to the left of the shell contains the cycle, which does not cross the shell and
     * shares at most isolated nodes with it: decided exactly with a node of the cycle that does not lie on the shell
     */
    private boolean contains(Cycle shell, Cycle ring) {
        int mark = ++stamp;
        for (Node n : shell.nodes) n.mark = mark;
        for (Node n : ring.nodes) {
            if (n.mark != mark) return GeographicRelateComputer.leftOf(shell.closed, n.p) == 1;
        }
        throw new IllegalStateException("A cycle of the result lies on another one");
    }

    /**
     * The area of the region to the left of the cycle, on the unit sphere of normals, in floating point: the sum of
     * the signed areas of the triangles from its first vertex (Van Oosterom and Strackee: tan(E/2) = det(a, b, c) /
     * (1 + a.b + b.c + c.a), accurate for small triangles and short edges), modulo 4&pi;
     */
    static double areaLeft(List<NVector> vertices) {
        int n = vertices.size();
        double[] a = BoxTree.unit(vertices.get(0));
        double sum = 0;
        double[] b = BoxTree.unit(vertices.get(1));
        for (int i = 2; i < n; i++) {
            double[] c = BoxTree.unit(vertices.get(i));
            double det = dot(a, cross(b, c));
            sum += 2 * Math.atan2(det, 1 + dot(a, b) + dot(b, c) + dot(c, a));
            b = c;
        }
        double area = sum % (4 * Math.PI);
        return area < 0 ? area + 4 * Math.PI : area;
    }

    private static double areaLeft(Cycle c) {
        List<NVector> vs = new ArrayList<>(c.nodes.size());
        for (Node n : c.nodes) vs.add(n.p);
        return areaLeft(vs);
    }

    private static double[] cross(double[] a, double[] b) {
        return new double[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    private static double dot(double[] a, double[] b) {
        return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
    }

    // the boundary trace that starts with the end, keeping the result to the left
    private static List<Node> trace(End start) {
        List<Node> trace = new ArrayList<>();
        End current = start;
        do {
            current.visited = true;
            trace.add(current.from);
            Node v = current.to;
            int k = v.star.size(), r = current.reverse().index;
            End next = null;
            for (int j = 1; j < k && next == null; j++) {
                End e = v.star.get((r - j + k) % k);
                if (e.isResultShellSide()) next = e;
            }
            if (next == null) throw new IllegalStateException("The boundary of the result is not closed");
            current = next;
        } while (current != start);
        return trace;
    }

    // splits a closed trace into simple cycles at the nodes it passes more than once
    private List<List<Node>> split(List<Node> trace) {
        List<List<Node>> cycles = new ArrayList<>(1);
        int mark = ++stamp;
        List<Node> stack = new ArrayList<>(trace.size());
        IdentityHashMap<Node, Integer> at = new IdentityHashMap<>();
        for (Node n : trace) {
            Integer i = n.mark == mark ? at.get(n) : null;
            if (i == null) {
                n.mark = mark;
                at.put(n, stack.size());
                stack.add(n);
                continue;
            }
            List<Node> cycle = new ArrayList<>(stack.subList(i, stack.size()));
            cycles.add(cycle);
            for (int j = i + 1; j < stack.size(); j++) at.remove(stack.get(j));
            stack.subList(i + 1, stack.size()).clear();
        }
        cycles.add(stack);
        return cycles;
    }

    // ---------------------------------------------------------------------------------------------------------
    // lines
    // ---------------------------------------------------------------------------------------------------------

    // whether lines are not merged through the node
    private static boolean isLineBreak(Node n) {
        if (n.endpoints[GeographicOverlayGraph.A] + n.endpoints[GeographicOverlayGraph.B] > 0) return true;
        int count = 0;
        for (End e : n.star) {
            if (e.edge.resultLine) {
                count++;
            } else if (e.edge.isResult()) {
                return true;
            }
        }
        return count != 2;
    }

    // the other result line end at a node that is not a line break
    private static End otherLineEnd(Node n, End end) {
        for (End e : n.star) {
            if (e.edge.resultLine && e != end) return e;
        }
        throw new IllegalStateException();
    }

    private void buildLines() {
        for (Edge e : graph.edges) {
            if (!e.resultLine || e.forward.visited) continue;
            // go back to the start of the line: a line break, or e again if the line is closed
            End start = e.forward;
            while (!isLineBreak(start.from)) {
                End previous = otherLineEnd(start.from, start).reverse();
                if (previous.edge == e) break;
                start = previous;
            }
            List<Node> line = new ArrayList<>();
            List<End> ends = new ArrayList<>();
            End current = start;
            line.add(current.from);
            while (true) {
                current.visited = true;
                current.reverse().visited = true;
                ends.add(current);
                line.add(current.to);
                Node v = current.to;
                if (isLineBreak(v)) break;
                End next = otherLineEnd(v, current.reverse());
                if (next.visited) break;   // closed
                current = next;
            }
            // the direction of the first input line along it
            for (End end : ends) {
                int d = end.edge.direction;
                if (d == 0) continue;
                if ((d > 0) != end.forward) java.util.Collections.reverse(line);
                break;
            }
            lines.add(line);
        }
    }

    // ---------------------------------------------------------------------------------------------------------
    // points
    // ---------------------------------------------------------------------------------------------------------

    private void buildPoints() {
        for (Node n : graph.nodes) {
            if (!GeographicOverlayGraph.holds(op, n.in(GeographicOverlayGraph.A), n.in(GeographicOverlayGraph.B))) {
                continue;
            }
            boolean covered;
            if (n.star.isEmpty()) {
                // in a result face?
                covered = GeographicOverlayGraph.holds(op, n.depth[GeographicOverlayGraph.A] > 0,
                        n.depth[GeographicOverlayGraph.B] > 0);
            } else {
                covered = false;
                for (End e : n.star) covered |= e.edge.isResult();
            }
            if (!covered) points.add(n);
        }
    }
}
