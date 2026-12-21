package org.geolatte.geom.cga.exact.datasets;

import org.geolatte.geom.cga.exact.RoundingCell;
import org.geolatte.geom.cga.exact.datasets.CellOracle.Side;
import org.geolatte.geom.cga.exact.datasets.CgaDatasets.CellsCase;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.junit.Assert.*;

/**
 * Tests {@link RoundingCell} against the externally generated dataset {@code cga/datasets/v1/rounding_cell2d.jsonl}
 * (see {@link CgaDatasets} and the README next to the file).
 *
 * <p>The rounding cell of a double point is the set of points whose coordinates round to it (to nearest, ties to
 * even): in each axis the interval between the midpoints with the neighbouring doubles, closed if the double is even
 * (last significand bit 0) and open if it is odd. Each case holds a closed segment, a list of cells (by their double
 * points), whether the segment meets each cell, and the order in which it enters the cells it meets. This checks
 * {@link RoundingCell#intersects} for every cell, and {@link RoundingCell#compareAlong} for every pair of cells met.</p>
 *
 * <p>The answers were built by construction in local integer frames, in which the cell sides are integers. A
 * segment along an axis or a diagonal through cell corners meets the cells of its points at every half step. Every
 * corner belongs to exactly one of its four cells (the one that is even in both axes), so a diagonal through a
 * corner also meets, in that single point, a cell beside it that owns the corner, and the cells beside it that do
 * not own it are not met. Every case appears with the segment in both directions ({@code ab}, {@code ba}); reversed,
 * the order is reversed. That gives 170 cases.</p>
 * <table>
 *     <caption>Case families and frames</caption>
 *     <tr><th>Family</th><th>Segment</th><th>What it exercises</th></tr>
 *     <tr><td>diagonal, anti-diagonal</td><td>through a row of cell corners</td><td>closed and open sides: which
 *     cell owns a corner, single-point intersections, and entries at equal parameters (the owner of a corner first)
 *     </td></tr>
 *     <tr><td>row</td><td>through a row of cell centres</td><td>crossing cell sides</td></tr>
 *     <tr><td>near-outside, near-inside</td><td>passing a corner of a cell at about 2<sup>-25.5</sup> cell sizes,
 *     outside or inside it</td><td>exactness: the segment misses the cell, or cuts a sliver from it, and cuts a sliver
 *     from a cell beside it or not</td></tr>
 * </table>
 * <table>
 *     <caption>Frames</caption>
 *     <tr><th>Frame</th><th>Where</th><th>What it exercises</th></tr>
 *     <tr><td>unit, negative</td><td>[1, 2), (-2, -1]</td><td>ordinary cells, in both signs</td></tr>
 *     <tr><td>huge</td><td>[2<sup>1023</sup>, 2<sup>1024</sup>)</td><td>products of differences that overflow, so
 *     the floating point filters give up</td></tr>
 *     <tr><td>subnormal</td><td>around 0</td><td>subnormal cells, and the cell of zero</td></tr>
 *     <tr><td>binade</td><td>around 1</td><td>asymmetric cells at a power of two: the cell of 1 is [1 - 2<sup>-54</sup>,
 *     1 + 2<sup>-53</sup>]</td></tr>
 *     <tr><td>wide</td><td>from corner to corner of the double range</td><td>the largest coordinates, through the
 *     cells around the origin</td></tr>
 * </table>
 * <p>In the uniform frames, the variants {@code o00} to {@code o11} shift each axis by zero or one double, which
 * swaps the even and odd cells.</p>
 */
public class RoundingCellDatasetTest {

    private static final List<CellsCase> CASES = CgaDatasets.roundingCellCases();

    /**
     * The fixture is complete: 170 distinct cases in five families. The answers agree with an independent exact
     * clip of the segment against cells computed from the neighbouring doubles. This guards against a corrupted
     * copy of the resource.
     */
    @Test
    public void fixtureIsComplete() {
        assertEquals(170, CASES.size());
        Set<String> ids = new HashSet<>();
        for (CellsCase c : CASES) assertTrue("Duplicate id " + c.id(), ids.add(c.id()));
        Map<String, Long> families = CASES.stream()
                .collect(Collectors.groupingBy(CellsCase::family, TreeMap::new, Collectors.counting()));
        assertEquals(Map.of("anti-diagonal", 36L, "diagonal", 36L, "near-inside", 32L, "near-outside", 32L,
                "row", 34L), families);
        check(c -> {
            Side[][] sides = new Side[c.cells().length][];
            for (int i = 0; i < sides.length; i++) {
                sides[i] = new Side[]{CellOracle.roundingSide(c.cells()[i][0]),
                        CellOracle.roundingSide(c.cells()[i][1])};
            }
            boolean[] met = new boolean[sides.length];
            List<Integer> order = CellOracle.metInOrder(c.segment(), sides, met);
            return Arrays.equals(met, c.intersects()) && order.equals(asList(c.order())) ? null
                    : "expected answer disagrees with the exact clip: " + Arrays.toString(met) + " " + order;
        });
    }

    /**
     * {@link RoundingCell#intersects} decides exactly whether the segment meets each cell, including cells touched
     * in a single corner, and cells passed at a distance of about 2<sup>-25.5</sup> cell sizes.
     */
    @Test
    public void intersects() {
        check(c -> {
            double[] s = c.segment();
            List<String> wrong = new ArrayList<>();
            for (int i = 0; i < c.cells().length; i++) {
                double[] p = c.cells()[i];
                if (RoundingCell.intersects(s[0], s[1], s[2], s[3], p[0], p[1]) != c.intersects()[i]) {
                    wrong.add("cell " + i + " should " + (c.intersects()[i] ? "" : "not ") + "intersect");
                }
            }
            return wrong.isEmpty() ? null : String.join(", ", wrong);
        });
    }

    /**
     * {@link RoundingCell#compareAlong} orders every pair of cells that the segment meets by where it enters them,
     * including cells entered at the same point, where the cell that contains the point comes first.
     */
    @Test
    public void compareAlong() {
        check(c -> {
            double[] s = c.segment();
            int[] order = c.order();
            List<String> wrong = new ArrayList<>();
            for (int i = 0; i < order.length; i++) {
                for (int j = 0; j < order.length; j++) {
                    if (i == j) continue;
                    double[] p = c.cells()[order[i]], q = c.cells()[order[j]];
                    int actual = Integer.signum(
                            RoundingCell.compareAlong(s[0], s[1], s[2], s[3], p[0], p[1], q[0], q[1]));
                    if (actual != Integer.signum(i - j)) {
                        wrong.add("cells " + order[i] + ", " + order[j] + ": " + actual);
                    }
                }
            }
            return wrong.isEmpty() ? null : String.join(", ", wrong);
        });
    }

    /**
     * {@link RoundingCell#compareAlong} rejects a cell compared with itself.
     */
    @Test
    public void compareAlongRejectsEqualCells() {
        CellsCase c = CASES.get(0);
        double[] s = c.segment(), p = c.cells()[c.order()[0]];
        assertThrows(IllegalArgumentException.class,
                () -> RoundingCell.compareAlong(s[0], s[1], s[2], s[3], p[0], p[1], p[0], p[1]));
    }

    static List<Integer> asList(int[] values) {
        return Arrays.stream(values).boxed().collect(Collectors.toList());
    }

    private static void check(Function<CellsCase, String> test) {
        List<String> failures = new ArrayList<>();
        for (CellsCase c : CASES) {
            try {
                String error = test.apply(c);
                if (error != null) failures.add(c.id() + ": " + error);
            } catch (RuntimeException e) {
                failures.add(c.id() + ": " + e);
            }
        }
        assertTrue(failures.size() + " failures:\n" + String.join("\n", failures), failures.isEmpty());
    }
}
