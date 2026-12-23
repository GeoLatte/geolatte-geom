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

import org.geolatte.geom.curve.HilbertCurve;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;

/**
 * A static, packed R-tree over boxes in 3D, for the directions of positions and edges (see {@link #edgeBox}). The
 * items are sorted along a Hilbert curve on the faces of the cube, so that each node groups items that lie close to
 * each other; the indices reported are those of the items as given.
 *
 * <p>The boxes are conservative: every direction of an edge lies in its box. They only filter candidates for the
 * exact predicates, so their accuracy only affects the speed.</p>
 *
 * <p>Items may belong to groups, whose pairs {@link #selfJoin} does not report: each node records the group of its
 * items, if they all have the same one, so that pairs of nodes within one group are skipped as a whole.</p>
 */
final class BoxTree {

    /** The number of children of a node, and of items of a node at level 0. */
    static final int NODE_CAPACITY = 16;
    /** Absolute padding of the boxes: covers the error of the unit vectors computed in floating point. */
    private static final double PAD = 1e-14;

    private final double[][] levels;   // per level, 6 values per node: min x, y, z, max x, y, z; level 0: items
    private final int[] ids;           // the original index of each item at level 0
    private final double[] root = {Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY,
            Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY};
    // per level, the group of each node: that of all its items, or NONE; null without groups
    private final int[][] groups;
    private final int rootGroup;

    /** The group of an item that is in none, and of a node whose items are not all in one group. */
    static final int NONE = -1;

    interface PairConsumer {
        /**
         * @return true to stop
         */
        boolean accept(int i, int j);
    }

    /**
     * @param boxes 6 values per item: min x, y, z, max x, y, z
     */
    BoxTree(double[] boxes) {
        this(boxes, null);
    }

    /**
     * @param boxes      6 values per item: min x, y, z, max x, y, z
     * @param itemGroups per item, its group (at least 0) or {@link #NONE}; null if no item is in a group
     */
    BoxTree(double[] boxes, int[] itemGroups) {
        int n = boxes.length / 6;
        ids = curveOrder(boxes, n);
        double[] level = new double[6 * n];
        for (int i = 0; i < n; i++) System.arraycopy(boxes, 6 * ids[i], level, 6 * i, 6);
        int[] group = null;
        if (itemGroups != null) {
            group = new int[n];
            for (int i = 0; i < n; i++) group[i] = itemGroups[ids[i]];
        }
        List<double[]> result = new ArrayList<>();
        List<int[]> groupLevels = new ArrayList<>();
        result.add(level);
        groupLevels.add(group);
        int count = n;
        while (count > NODE_CAPACITY) {
            int parents = (count + NODE_CAPACITY - 1) / NODE_CAPACITY;
            double[] up = new double[6 * parents];
            int[] upGroup = group == null ? null : new int[parents];
            for (int p = 0; p < parents; p++) {
                reset(up, 6 * p);
                int from = p * NODE_CAPACITY, to = Math.min(count, (p + 1) * NODE_CAPACITY);
                for (int c = from; c < to; c++) include(up, 6 * p, level, 6 * c);
                if (group != null) upGroup[p] = common(group, from, to);
            }
            result.add(up);
            groupLevels.add(upGroup);
            level = up;
            group = upGroup;
            count = parents;
        }
        levels = result.toArray(new double[0][]);
        for (int c = 0; c < count; c++) include(root, 0, level, 6 * c);
        groups = itemGroups == null ? null : groupLevels.toArray(new int[0][]);
        rootGroup = group == null || count == 0 ? NONE : common(group, 0, count);
    }

    // the group of nodes from to to - 1, if they all have the same one, else NONE
    private static int common(int[] group, int from, int to) {
        int g = group[from];
        for (int c = from + 1; c < to && g != NONE; c++) if (group[c] != g) g = NONE;
        return g;
    }

    // do nodes a and b at the level have the same group?
    private boolean sameGroup(int level, int a, int b) {
        int g = groups[level][a];
        return g != NONE && g == groups[level][b];
    }

    // are all items below node a at the level in one group?
    private boolean grouped(int level, int a) {
        return groups[level][a] != NONE;
    }

    // ---------------------------------------------------------------------------------------------------------
    // boxes
    // ---------------------------------------------------------------------------------------------------------

    /**
     * The unit vector of a direction, in floating point
     */
    static double[] unit(NVector v) {
        double x = v.getX(), y = v.getY(), z = v.getZ();
        double r = Math.sqrt(x * x + y * y + z * z);
        return new double[]{x / r, y / r, z / r};
    }

    /**
     * Writes the box of a position into out[offset .. offset + 5]
     */
    static void pointBox(NVector p, double[] out, int offset) {
        double[] u = unit(p);
        for (int i = 0; i < 3; i++) {
            out[offset + i] = u[i] - PAD;
            out[offset + 3 + i] = u[i] + PAD;
        }
    }

    /**
     * Writes a box that contains the edge a-b into out[offset .. offset + 5]. A point of the arc between unit vectors
     * at angle &theta; lies within the sagitta 1 &minus; cos(&theta;/2) = 2 sin&sup2;(&theta;/4) &le; c&sup2;/4 of
     * the chord, where c = 2 sin(&theta;/2) is the length of the chord.
     */
    static void edgeBox(NVector a, NVector b, double[] out, int offset) {
        double[] ua = unit(a), ub = unit(b);
        double dx = ua[0] - ub[0], dy = ua[1] - ub[1], dz = ua[2] - ub[2];
        double chord = Math.sqrt(dx * dx + dy * dy + dz * dz) + PAD;
        double pad = 0.25 * chord * chord + PAD;
        for (int i = 0; i < 3; i++) {
            out[offset + i] = Math.min(ua[i], ub[i]) - pad;
            out[offset + 3 + i] = Math.max(ua[i], ub[i]) + pad;
        }
    }

    private static void reset(double[] box, int o) {
        for (int i = 0; i < 3; i++) {
            box[o + i] = Double.POSITIVE_INFINITY;
            box[o + 3 + i] = Double.NEGATIVE_INFINITY;
        }
    }

    private static void include(double[] box, int o, double[] other, int p) {
        for (int i = 0; i < 3; i++) {
            box[o + i] = Math.min(box[o + i], other[p + i]);
            box[o + 3 + i] = Math.max(box[o + 3 + i], other[p + 3 + i]);
        }
    }

    private static boolean intersects(double[] a, int i, double[] b, int j) {
        return a[i] <= b[j + 3] && b[j] <= a[i + 3]
                && a[i + 1] <= b[j + 4] && b[j + 1] <= a[i + 4]
                && a[i + 2] <= b[j + 5] && b[j + 2] <= a[i + 5];
    }

    // the items along a Hilbert curve over the faces of the cube, laid out in a 3 x 2 grid
    private static int[] curveOrder(double[] boxes, int n) {
        double[] xs = new double[n], ys = new double[n];
        for (int i = 0; i < n; i++) {
            double[] c = new double[3];
            for (int k = 0; k < 3; k++) c[k] = 0.5 * boxes[6 * i + k] + 0.5 * boxes[6 * i + 3 + k];
            int axis = 0;
            for (int k = 1; k < 3; k++) if (Math.abs(c[k]) > Math.abs(c[axis])) axis = k;
            double m = Math.abs(c[axis]);
            if (m == 0) m = 1;
            int face = 2 * axis + (c[axis] < 0 ? 1 : 0);
            double s = c[(axis + 1) % 3] / m, t = c[(axis + 2) % 3] / m;
            xs[i] = (face % 3) * 2.5 + s;
            ys[i] = (face / 3) * 2.5 + t;
        }
        return HilbertCurve.order(xs, ys);
    }

    // ---------------------------------------------------------------------------------------------------------
    // queries
    // ---------------------------------------------------------------------------------------------------------

    int size() {
        return ids.length;
    }

    // ---------------------------------------------------------------------------------------------------------
    // traversal, for best-first searches: level height() is the root (one node), level 0 the items
    // ---------------------------------------------------------------------------------------------------------

    int height() {
        return levels.length;
    }

    /** The boxes of the nodes at a level, 6 values per node. */
    double[] boxes(int level) {
        return level == levels.length ? root : levels[level];
    }

    /** The first child (at level &minus; 1) of node i at a level &gt; 0. */
    int childFrom(int level, int i) {
        return level == levels.length ? 0 : i * NODE_CAPACITY;
    }

    /** One past the last child (at level &minus; 1) of node i at a level &gt; 0. */
    int childTo(int level, int i) {
        int count = levels[level - 1].length / 6;
        return level == levels.length ? count : Math.min(i * NODE_CAPACITY + NODE_CAPACITY, count);
    }

    /** The original index of item i at level 0. */
    int id(int i) {
        return ids[i];
    }

    /** The first item (at level 0) below node i at a level. */
    int itemFrom(int level, int i) {
        if (level == levels.length) return 0;
        int k = i;
        for (int l = 0; l < level; l++) k *= NODE_CAPACITY;
        return k;
    }

    /** One past the last item (at level 0) below node i at a level. */
    int itemTo(int level, int i) {
        if (level == levels.length) return ids.length;
        long k = i + 1;
        for (int l = 0; l < level && k < ids.length; l++) k *= NODE_CAPACITY;
        return (int) Math.min(k, ids.length);
    }

    /** The Euclidean distance between box i of a and box j of b (0 if they meet). */
    static double distance(double[] a, int i, double[] b, int j) {
        double sum = 0;
        for (int k = 0; k < 3; k++) {
            double gap = Math.max(a[i + k] - b[j + 3 + k], b[j + k] - a[i + 3 + k]);
            if (gap > 0) sum += gap * gap;
        }
        return Math.sqrt(sum);
    }

    /**
     * Calls the action once for each (unordered) pair of different items whose boxes meet, and that are not in the
     * same group, until it returns true
     */
    void selfJoin(PairConsumer action) {
        if (ids.length == 0) return;
        if (groups == null) selfJoin(levels.length, 0, 0, action);
        else if (rootGroup == NONE) groupedSelfJoin(levels.length, 0, 0, action);
    }

    // pairs below nodes i and j (i <= j) at the level, whose boxes meet; the level above the top is the root
    private boolean selfJoin(int level, int i, int j, PairConsumer action) {
        if (level == 0) return i != j && action.accept(ids[i], ids[j]);
        int child = level - 1;
        double[] boxes = levels[child];
        int count = boxes.length / 6;
        boolean top = level == levels.length;
        int iFrom = top ? 0 : i * NODE_CAPACITY, iTo = top ? count : Math.min(iFrom + NODE_CAPACITY, count);
        if (i == j) {
            for (int a = iFrom; a < iTo; a++) {
                if (selfJoin(child, a, a, action)) return true;
                for (int b = a + 1; b < iTo; b++) {
                    if (intersects(boxes, 6 * a, boxes, 6 * b) && selfJoin(child, a, b, action)) return true;
                }
            }
        } else {
            int jFrom = j * NODE_CAPACITY, jTo = Math.min(jFrom + NODE_CAPACITY, count);
            // only the children that meet the box of the other node can meet one of its children
            double[] nodes = levels[level];
            int meetI = meeting(boxes, jFrom, jTo, nodes, 6 * i);
            for (int a = iFrom; a < iTo && meetI != 0; a++) {
                if (!intersects(boxes, 6 * a, nodes, 6 * j)) continue;
                for (int m = meetI; m != 0; m &= m - 1) {
                    int b = jFrom + Integer.numberOfTrailingZeros(m);
                    if (intersects(boxes, 6 * a, boxes, 6 * b) && selfJoin(child, a, b, action)) return true;
                }
            }
        }
        return false;
    }

    // the children from..to - 1 (at most NODE_CAPACITY) whose boxes meet the box at o, as bits from the first
    private static int meeting(double[] boxes, int from, int to, double[] other, int o) {
        int mask = 0;
        for (int c = from; c < to; c++) if (intersects(boxes, 6 * c, other, o)) mask |= 1 << (c - from);
        return mask;
    }

    // as selfJoin, without the pairs of nodes whose items are all in one group
    private boolean groupedSelfJoin(int level, int i, int j, PairConsumer action) {
        if (level == 0) return i != j && !sameGroup(0, i, j) && action.accept(ids[i], ids[j]);
        int child = level - 1;
        double[] boxes = levels[child];
        int count = boxes.length / 6;
        boolean top = level == levels.length;
        int iFrom = top ? 0 : i * NODE_CAPACITY, iTo = top ? count : Math.min(iFrom + NODE_CAPACITY, count);
        if (i == j) {
            for (int a = iFrom; a < iTo; a++) {
                if (!grouped(child, a) && groupedSelfJoin(child, a, a, action)) return true;
                for (int b = a + 1; b < iTo; b++) {
                    if (intersects(boxes, 6 * a, boxes, 6 * b) && !sameGroup(child, a, b)
                            && groupedSelfJoin(child, a, b, action)) return true;
                }
            }
        } else {
            int jFrom = j * NODE_CAPACITY, jTo = Math.min(jFrom + NODE_CAPACITY, count);
            double[] nodes = levels[level];
            int meetI = meeting(boxes, jFrom, jTo, nodes, 6 * i);
            for (int a = iFrom; a < iTo && meetI != 0; a++) {
                if (!intersects(boxes, 6 * a, nodes, 6 * j)) continue;
                for (int m = meetI; m != 0; m &= m - 1) {
                    int b = jFrom + Integer.numberOfTrailingZeros(m);
                    if (intersects(boxes, 6 * a, boxes, 6 * b) && !sameGroup(child, a, b)
                            && groupedSelfJoin(child, a, b, action)) return true;
                }
            }
        }
        return false;
    }

    /**
     * Calls the action once for each pair (i, j) of an item i of tree a and an item j of tree b whose boxes meet,
     * until it returns true
     */
    static void join(BoxTree a, BoxTree b, PairConsumer action) {
        if (a.ids.length > 0 && b.ids.length > 0) join(a, a.levels.length, 0, b, b.levels.length, 0, action);
    }

    private static boolean join(BoxTree a, int la, int i, BoxTree b, int lb, int j, PairConsumer action) {
        if (la == 0 && lb == 0) return action.accept(a.ids[i], b.ids[j]);
        if (la >= lb) {
            double[] boxes = a.levels[la - 1];
            int from = la == a.levels.length ? 0 : i * NODE_CAPACITY;
            int to = la == a.levels.length ? boxes.length / 6 : Math.min(from + NODE_CAPACITY, boxes.length / 6);
            for (int c = from; c < to; c++) {
                if (b.nodeIntersects(lb, j, boxes, 6 * c) && join(a, la - 1, c, b, lb, j, action)) return true;
            }
        } else {
            double[] boxes = b.levels[lb - 1];
            int from = lb == b.levels.length ? 0 : j * NODE_CAPACITY;
            int to = lb == b.levels.length ? boxes.length / 6 : Math.min(from + NODE_CAPACITY, boxes.length / 6);
            for (int c = from; c < to; c++) {
                if (a.nodeIntersects(la, i, boxes, 6 * c) && join(a, la, i, b, lb - 1, c, action)) return true;
            }
        }
        return false;
    }

    // does node i at the level meet the box at boxes[c]?
    private boolean nodeIntersects(int level, int i, double[] boxes, int c) {
        if (level == levels.length) return intersects(root, 0, boxes, c);
        return intersects(levels[level], 6 * i, boxes, c);
    }

    /**
     * Calls the action with the index of each item whose box meets the query box (6 values)
     */
    void query(double[] box, IntConsumer action) {
        if (ids.length > 0 && intersects(root, 0, box, 0)) query(levels.length, 0, box, action);
    }

    private void query(int level, int i, double[] box, IntConsumer action) {
        if (level == 0) {
            action.accept(ids[i]);
            return;
        }
        double[] boxes = levels[level - 1];
        int from = level == levels.length ? 0 : i * NODE_CAPACITY;
        int to = level == levels.length ? boxes.length / 6 : Math.min(from + NODE_CAPACITY, boxes.length / 6);
        for (int c = from; c < to; c++) {
            if (intersects(boxes, 6 * c, box, 0)) query(level - 1, c, box, action);
        }
    }
}
