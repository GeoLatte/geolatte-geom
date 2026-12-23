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
import org.geolatte.geom.cga.geographic.exact.EllipsoidPredicates;

import java.util.Arrays;
import java.util.List;

/**
 * The pairs of edges of a set of chains (lines or rings, as n-vectors) that meet, classified exactly with
 * {@link EllipsoidPredicates#edgeIntersection}. Used by {@link GeographicSimplicity} and
 * {@link GeographicValidity}. All pairs are reported, also consecutive edges of a chain (which touch in their common
 * vertex, and overlap if the chain turns back there).
 */
final class EdgeContacts {

    interface Visitor {
        /**
         * A pair of edges that meet: edge i (from vertex i to vertex i + 1) of chain a, and edge j of chain b
         *
         * @return true to stop
         */
        boolean contact(int a, int i, int b, int j, SegmentIntersection kind);
    }

    interface Candidate {
        /**
         * A pair of edges whose boxes meet: edge i of chain a and edge j of chain b, with (a, i) before (b, j)
         *
         * @return true to stop
         */
        boolean pair(int a, int i, int b, int j);
    }

    interface EdgeConsumer {
        void accept(int chain, int edge);
    }

    private final List<NVector[]> chains;
    private final int[] offsets;
    private final int[] itemChain;   // the chain of each edge
    private final BoxTree tree;

    /**
     * @param chains per chain, its positions: at least 2, without repeated consecutive positions, and without
     *               antipodal consecutive positions
     */
    EdgeContacts(List<NVector[]> chains) {
        this.chains = chains;
        this.offsets = new int[chains.size()];
        int items = 0;
        for (int k = 0; k < chains.size(); k++) {
            offsets[k] = items;
            items += chains.get(k).length - 1;
        }
        double[] boxes = new double[6 * items];
        this.itemChain = new int[items];
        for (int k = 0; k < chains.size(); k++) {
            NVector[] vs = chains.get(k);
            Arrays.fill(itemChain, offsets[k], offsets[k] + vs.length - 1, k);
            for (int i = 0; i + 1 < vs.length; i++) BoxTree.edgeBox(vs[i], vs[i + 1], boxes, 6 * (offsets[k] + i));
        }
        this.tree = new BoxTree(boxes);
    }

    private int chainOf(int item) {
        return itemChain[item];
    }

    /**
     * Calls the visitor for each pair of edges that meet, until it returns true
     *
     * @return true if the visitor stopped
     */
    boolean find(Visitor visitor) {
        return candidates((a, i, b, j) -> {
            NVector[] ca = chains.get(a), cb = chains.get(b);
            SegmentIntersection kind = EllipsoidPredicates.edgeIntersection(ca[i], ca[i + 1], cb[j], cb[j + 1]);
            return kind != SegmentIntersection.DISJOINT && visitor.contact(a, i, b, j, kind);
        });
    }

    /**
     * Calls the visitor for each pair of edges whose boxes meet, in the order of {@link #find}, until it returns
     * true: for callers that can tell some pairs apart without classifying them
     *
     * @return true if the visitor stopped
     */
    boolean candidates(Candidate visitor) {
        boolean[] stopped = {false};
        tree.selfJoin((x, y) -> {
            int a = chainOf(x), b = chainOf(y);
            int i = x - offsets[a], j = y - offsets[b];
            if (a > b || (a == b && i > j)) {
                stopped[0] = visitor.pair(b, j, a, i);
            } else {
                stopped[0] = visitor.pair(a, i, b, j);
            }
            return stopped[0];
        });
        return stopped[0];
    }

    /**
     * The common vertex of the edges p-q and r-s, if they have one with the same factors: 0 for p, 1 for q, or -1.
     * Such edges do not cross: they meet only in that vertex, or lie on one great ellipse.
     */
    static int sharedVertex(NVector p, NVector q, NVector r, NVector s) {
        if (p.sameFactors(r) || p.sameFactors(s)) return 0;
        if (q.sameFactors(r) || q.sameFactors(s)) return 1;
        return -1;
    }

    /**
     * Calls the consumer for each edge whose box meets the box
     */
    void query(double[] box, EdgeConsumer consumer) {
        tree.query(box, item -> {
            int k = chainOf(item);
            consumer.accept(k, item - offsets[k]);
        });
    }

    /**
     * Are edges i and j (i != j) of a chain with n edges consecutive: do they share a vertex? In a closed chain, the
     * first and the last edge are consecutive.
     */
    static boolean consecutive(int i, int j, int n, boolean closed) {
        int d = Math.abs(i - j);
        return d == 1 || (closed && n > 2 && d == n - 1);
    }

    /**
     * A position where edges i of chain a and j of chain b meet: the crossing point (rounded) of a proper crossing,
     * otherwise an endpoint of one of them that lies on the other
     */
    static NVector contactPoint(NVector[] a, int i, NVector[] b, int j, SegmentIntersection kind) {
        NVector p = a[i], q = a[i + 1], r = b[j], s = b[j + 1];
        if (kind == SegmentIntersection.CROSSING) {
            return org.geolatte.geom.cga.geographic.exact.EllipsoidConstructions.crossing(p, q, r, s);
        }
        if (EllipsoidPredicates.onEdge(r, s, p)) return p;
        if (EllipsoidPredicates.onEdge(r, s, q)) return q;
        if (EllipsoidPredicates.onEdge(p, q, r)) return r;
        return s;
    }
}
