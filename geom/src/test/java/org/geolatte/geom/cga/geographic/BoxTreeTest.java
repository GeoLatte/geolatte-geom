package org.geolatte.geom.cga.geographic;

import org.junit.Test;

import java.util.HashSet;
import java.util.Random;
import java.util.Set;

import static org.junit.Assert.*;

public class BoxTreeTest {

    /**
     * The self-join and the join report each pair of meeting boxes once, against all pairs; the self-join skips the
     * pairs within a group, also when whole nodes of the tree are in one group.
     */
    @Test
    public void joinsReportThePairsOfMeetingBoxes() {
        Random random = new Random(7);
        for (int k = 0; k < 300; k++) {
            int n = 1 + random.nextInt(k < 100 ? 40 : 700);
            double[] boxes = randomBoxes(random, n);
            int[] groups = randomGroups(random, boxes);
            BoxTree tree = new BoxTree(boxes, groups);
            Set<Long> expected = new HashSet<>(), plain = new HashSet<>();
            for (int i = 0; i < n; i++) {
                for (int j = i + 1; j < n; j++) {
                    if (!meet(boxes, i, boxes, j)) continue;
                    plain.add(key(i, j));
                    if (groups[i] == BoxTree.NONE || groups[i] != groups[j]) expected.add(key(i, j));
                }
            }
            assertEquals(expected, selfJoin(tree));
            assertEquals(plain, selfJoin(new BoxTree(boxes)));
            // the join with another tree ignores the groups
            int m = 1 + random.nextInt(200);
            double[] other = randomBoxes(random, m);
            Set<Long> pairs = new HashSet<>(), found = new HashSet<>();
            for (int i = 0; i < n; i++) {
                for (int j = 0; j < m; j++) if (meet(boxes, i, other, j)) pairs.add(key(i, n + j));
            }
            BoxTree.join(tree, new BoxTree(other, randomGroups(random, other)), (i, j) -> {
                assertTrue("reported twice", found.add(key(i, n + j)));
                return false;
            });
            assertEquals(pairs, found);
        }
    }

    // boxes in [-1, 1]³ with sides from 0 to 1
    private static double[] randomBoxes(Random random, int n) {
        double[] boxes = new double[6 * n];
        for (int i = 0; i < n; i++) {
            double size = Math.pow(10, -3 * random.nextDouble());
            for (int a = 0; a < 3; a++) {
                double lo = random.nextDouble() * 2 - 1, w = size * random.nextDouble();
                boxes[6 * i + a] = lo;
                boxes[6 * i + 3 + a] = lo + w;
            }
        }
        return boxes;
    }

    // no groups, one group for all, runs of items in a few groups with some items in none, or groups by position
    // (the octant of the box), so that whole nodes of the tree are in one group but the root is not
    private static int[] randomGroups(Random random, double[] boxes) {
        int n = boxes.length / 6;
        int[] groups = new int[n];
        int kind = random.nextInt(5);
        int group = 0;
        for (int i = 0; i < n; i++) {
            if (kind == 0) {
                groups[i] = BoxTree.NONE;
            } else if (kind == 1) {
                groups[i] = 3;
            } else if (kind == 4) {
                groups[i] = (boxes[6 * i] > 0 ? 1 : 0) + (boxes[6 * i + 1] > 0 ? 2 : 0) + (boxes[6 * i + 2] > 0 ? 4 : 0);
            } else {
                if (random.nextInt(50) == 0) group = random.nextInt(4);
                groups[i] = kind == 3 && random.nextInt(10) == 0 ? BoxTree.NONE : group;
            }
        }
        return groups;
    }

    private static Set<Long> selfJoin(BoxTree tree) {
        Set<Long> found = new HashSet<>();
        tree.selfJoin((i, j) -> {
            assertNotEquals(i, j);
            assertTrue("reported twice", found.add(key(Math.min(i, j), Math.max(i, j))));
            return false;
        });
        return found;
    }

    private static boolean meet(double[] a, int i, double[] b, int j) {
        for (int k = 0; k < 3; k++) {
            if (a[6 * i + k] > b[6 * j + 3 + k] || b[6 * j + k] > a[6 * i + 3 + k]) return false;
        }
        return true;
    }

    private static long key(int i, int j) {
        return ((long) i << 32) | j;
    }

    /** The items below a node are those below its children, down to level 0, for trees of 1 to 5,000 items. */
    @Test
    public void itemRangesOfNodes() {
        Random random = new Random(5);
        for (int k = 0; k < 60; k++) {
            int n = k < 40 ? 1 + k : 1 + random.nextInt(5000);
            BoxTree tree = new BoxTree(randomBoxes(random, n));
            for (int level = 0; level <= tree.height(); level++) {
                int count = tree.boxes(level).length / 6;
                for (int i = 0; i < count; i++) {
                    int from = i, to = i + 1;
                    for (int l = level; l > 0; l--) {
                        from = tree.childFrom(l, from);
                        to = tree.childTo(l, to - 1);
                    }
                    assertEquals(n + " " + level + " " + i, from, tree.itemFrom(level, i));
                    assertEquals(n + " " + level + " " + i, to, tree.itemTo(level, i));
                }
            }
        }
    }
}
