package org.geolatte.geom.cga.exact.datasets;

import org.geolatte.geom.cga.exact.GridCell;
import org.geolatte.geom.cga.exact.datasets.CellOracle.Side;
import org.geolatte.geom.cga.exact.datasets.CgaDatasets.CellsCase;
import org.geolatte.geom.cga.exact.datasets.CgaDatasets.GridCrossingCase;
import org.geolatte.geom.cga.exact.datasets.CgaDatasets.GridRoundCase;
import org.geolatte.geom.cga.exact.datasets.CgaDatasets.Rational;
import org.junit.Test;

import java.math.BigInteger;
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
 * Tests {@link GridCell} against three externally generated datasets in {@code cga/datasets/v1} (see
 * {@link CgaDatasets} and the README next to the files).
 *
 * <p>The cell of the grid point (i g, j g) of a grid with decimal cell size g is
 * [(i - 1/2) g, (i + 1/2) g) &times; [(j - 1/2) g, (j + 1/2) g): halves round up, so a cell owns its lower and left
 * sides and its lower left corner. A cell is represented by the double nearest its grid point.</p>
 *
 * <p><b>{@code grid_cell2d.jsonl}</b> (58 cases) has the format of the rounding cell dataset (see
 * {@link RoundingCellDatasetTest}): a segment, cells by their representatives, whether the segment meets each cell,
 * and the order in which it enters them. It checks {@link GridCell#intersects} and {@link GridCell#compareAlong}.</p>
 * <table>
 *     <caption>Grid cell families</caption>
 *     <tr><th>Family</th><th>Segment</th><th>What it exercises</th></tr>
 *     <tr><td>row-side, column-side</td><td>along a cell side, from a side to a side</td><td>the included lower side
 *     and the excluded upper side: a segment on a side meets the cells above or right of it, and a segment ending on
 *     a side meets the next cell in a single point</td></tr>
 *     <tr><td>row-centre</td><td>through a row of grid points</td><td>crossing cell sides</td></tr>
 *     <tr><td>diagonal</td><td>through a row of corners, up and right</td><td>each corner belongs to the cell after
 *     it: the cells beside the diagonal are not met</td></tr>
 *     <tr><td>anti-diagonal</td><td>through a row of corners, down and right</td><td>each corner belongs to a cell
 *     beside the segment, which it meets in that single point</td></tr>
 *     <tr><td>near-outside, near-inside</td><td>passing a corner at about 2<sup>-25.5</sup> cell sizes</td>
 *     <td>exactness</td></tr>
 * </table>
 * <p>The grids are 0.5 (whose sides are doubles), 0.1 (around 0 and around -10), 1000, and 0.001 near
 * 2<sup>40</sup>, where a cell holds only four doubles. For long segments, only the cells near the ends are
 * listed.</p>
 *
 * <p><b>{@code grid_round.jsonl}</b> (140 cases) gives a value, the index floor(v / g + 1/2) of its cell, and the
 * representative, for {@link GridCell#round}. For g = m / 10<sup>s</sup>, the side (k + 1/2) g is a double when
 * 2k + 1 = 5<sup>s</sup> j with j odd; it belongs to the cell above. The cases are such sides for eight sizes from
 * 10<sup>-7</sup> to 1000, their neighbouring doubles, their mirror images (which also belong to the cell above),
 * zero, negative zero, and grid point representatives. One side lies near 2<sup>48</sup>, where v / g + 1/2 has no
 * fractional bits left.</p>
 *
 * <p><b>{@code grid_crossing2d.jsonl}</b> (88 cases) gives two crossing segments, the index of the cell that
 * contains their exact crossing point, and its representative, for {@link GridCell#roundCrossing}. The crossing
 * points lie on a cell side or corner, or a few units in the last place beside a side, where the correctly rounded
 * crossing point no longer decides the cell. Every seed appears mirrored, with its axes swapped, and with the
 * segments swapped.</p>
 */
public class GridCellDatasetTest {

    private static final List<CellsCase> CELLS = CgaDatasets.gridCellCases();
    private static final List<GridRoundCase> ROUND = CgaDatasets.gridRoundCases();
    private static final List<GridCrossingCase> CROSSING = CgaDatasets.gridCrossingCases();

    /**
     * The fixtures are complete, and agree with an independent exact evaluation: the cells of the representatives,
     * clipped against the segments; the cells of the values; and the cells of the exact crossing points. The
     * representatives are the doubles nearest the grid points. This guards against corrupted copies of the
     * resources.
     */
    @Test
    public void fixturesAreComplete() {
        assertEquals(58, CELLS.size());
        assertEquals(140, ROUND.size());
        assertEquals(88, CROSSING.size());
        Set<String> ids = new HashSet<>();
        for (CellsCase c : CELLS) assertTrue("Duplicate id " + c.id(), ids.add("cells " + c.id()));
        for (GridRoundCase c : ROUND) assertTrue("Duplicate id " + c.id(), ids.add("round " + c.id()));
        for (GridCrossingCase c : CROSSING) assertTrue("Duplicate id " + c.id(), ids.add("crossing " + c.id()));
        Map<String, Long> families = CELLS.stream()
                .collect(Collectors.groupingBy(CellsCase::family, TreeMap::new, Collectors.counting()));
        assertEquals(Map.of("anti-diagonal", 10L, "column-side", 10L, "diagonal", 10L, "near-inside", 4L,
                "near-outside", 4L, "row-centre", 10L, "row-side", 10L), families);
        List<String> failures = new ArrayList<>();
        failures.addAll(failures(CELLS, c -> {
            Rational size = CellOracle.of(c.size());
            Side[][] sides = new Side[c.cells().length][];
            for (int i = 0; i < sides.length; i++) {
                double[] p = c.cells()[i];
                BigInteger x = CellOracle.gridIndex(Rational.of(p[0]), size);
                BigInteger y = CellOracle.gridIndex(Rational.of(p[1]), size);
                if (p[0] != nearest(x, size) || p[1] != nearest(y, size)) return "cell " + i + " is no representative";
                sides[i] = new Side[]{CellOracle.gridSide(x, size), CellOracle.gridSide(y, size)};
            }
            boolean[] met = new boolean[sides.length];
            List<Integer> order = CellOracle.metInOrder(c.segment(), sides, met);
            return Arrays.equals(met, c.intersects()) && order.equals(RoundingCellDatasetTest.asList(c.order()))
                    ? null : "expected answer disagrees with the exact clip: " + Arrays.toString(met) + " " + order;
        }));
        failures.addAll(failures(ROUND, c -> {
            Rational size = CellOracle.of(c.size());
            BigInteger index = CellOracle.gridIndex(Rational.of(c.value()), size);
            return index.equals(c.index()) && same(c.representative(), nearest(index, size)) ? null
                    : "expected index or representative disagrees: " + index;
        }));
        failures.addAll(failures(CROSSING, c -> {
            Rational size = CellOracle.of(c.size());
            Rational[] x = crossingPoint(c.xy());
            if (x == null) return "the segments do not cross properly";
            BigInteger i = CellOracle.gridIndex(x[0], size), j = CellOracle.gridIndex(x[1], size);
            return i.equals(c.index()[0]) && j.equals(c.index()[1]) && same(c.point()[0], nearest(i, size))
                    && same(c.point()[1], nearest(j, size)) ? null
                    : "expected cell disagrees with the exact crossing point: " + i + ", " + j;
        }));
        assertTrue(failures.size() + " failures:\n" + String.join("\n", failures), failures.isEmpty());
    }

    /**
     * Every case lies in the range where the cells contain their representatives
     * ({@link GridCell#checkRange(double)}), where the cell predicates are defined.
     */
    @Test
    public void casesAreInRange() {
        check(CELLS, c -> {
            double max = Arrays.stream(c.segment()).map(Math::abs).max().orElse(0);
            for (double[] p : c.cells()) max = Math.max(max, Math.max(Math.abs(p[0]), Math.abs(p[1])));
            GridCell.of(c.size()).checkRange(max);
            return null;
        });
    }

    /**
     * {@link GridCell#intersects} decides exactly whether the segment meets each cell, on included and excluded
     * sides and corners, and for cells passed at a distance of about 2<sup>-25.5</sup> cell sizes.
     */
    @Test
    public void intersects() {
        check(CELLS, c -> {
            GridCell grid = GridCell.of(c.size());
            double[] s = c.segment();
            List<String> wrong = new ArrayList<>();
            for (int i = 0; i < c.cells().length; i++) {
                double[] p = c.cells()[i];
                if (grid.intersects(s[0], s[1], s[2], s[3], p[0], p[1]) != c.intersects()[i]) {
                    wrong.add("cell " + i + " should " + (c.intersects()[i] ? "" : "not ") + "intersect");
                }
            }
            return wrong.isEmpty() ? null : String.join(", ", wrong);
        });
    }

    /**
     * {@link GridCell#compareAlong} orders every pair of cells that the segment meets by where it enters them,
     * including a cell met in a single corner and the cell entered at that corner, where the corner's owner comes
     * first.
     */
    @Test
    public void compareAlong() {
        check(CELLS, c -> {
            GridCell grid = GridCell.of(c.size());
            double[] s = c.segment();
            int[] order = c.order();
            List<String> wrong = new ArrayList<>();
            for (int i = 0; i < order.length; i++) {
                for (int j = 0; j < order.length; j++) {
                    if (i == j) continue;
                    double[] p = c.cells()[order[i]], q = c.cells()[order[j]];
                    int actual = Integer.signum(grid.compareAlong(s[0], s[1], s[2], s[3], p[0], p[1], q[0], q[1]));
                    if (actual != Integer.signum(i - j)) wrong.add("cells " + order[i] + ", " + order[j] + ": " + actual);
                }
            }
            return wrong.isEmpty() ? null : String.join(", ", wrong);
        });
    }

    /**
     * {@link GridCell#round} gives the representative of the cell that contains the value: values on a side round
     * up, also below zero; negative zero rounds to positive zero.
     */
    @Test
    public void round() {
        check(ROUND, c -> {
            double r = GridCell.of(c.size()).round(c.value());
            return same(r, c.representative()) ? null : "rounds to " + r + ", expected " + c.representative();
        });
    }

    /**
     * {@link GridCell#roundCrossing} gives the representative of the cell that contains the exact crossing point,
     * also where the correctly rounded crossing point lies in another cell, or on its side.
     */
    @Test
    public void roundCrossing() {
        check(CROSSING, c -> {
            double[] p = c.xy();
            double[] r = GridCell.of(c.size()).roundCrossing(p[0], p[1], p[2], p[3], p[4], p[5], p[6], p[7]);
            return same(r[0], c.point()[0]) && same(r[1], c.point()[1]) ? null
                    : "rounds to " + Arrays.toString(r) + ", expected " + Arrays.toString(c.point());
        });
    }

    // ---------------------------------------------------------------------------------------------------------

    // the double nearest i size (BigDecimal.doubleValue is correctly rounded), without negative zero
    private static double nearest(BigInteger i, Rational size) {
        Rational v = new Rational(i, BigInteger.ONE).multiply(size);
        return new java.math.BigDecimal(v.num()).divide(new java.math.BigDecimal(v.den()),
                java.math.MathContext.UNLIMITED).doubleValue() + 0.0;
    }

    // equal including the sign of zero
    private static boolean same(double a, double b) {
        return Double.doubleToRawLongBits(a) == Double.doubleToRawLongBits(b);
    }

    // the exact crossing point of segments a-b and c-d, or null if they do not cross in their interiors
    private static Rational[] crossingPoint(double[] xy) {
        Rational[] p = new Rational[8];
        for (int i = 0; i < 8; i++) p[i] = Rational.of(xy[i]);
        Rational rx = p[2].subtract(p[0]), ry = p[3].subtract(p[1]);
        Rational sx = p[6].subtract(p[4]), sy = p[7].subtract(p[5]);
        Rational acx = p[4].subtract(p[0]), acy = p[5].subtract(p[1]);
        Rational den = rx.multiply(sy).subtract(ry.multiply(sx));
        if (den.signum() == 0) return null;
        Rational t = acx.multiply(sy).subtract(acy.multiply(sx)).divide(den);
        Rational u = acx.multiply(ry).subtract(acy.multiply(rx)).divide(den);
        Rational one = Rational.of(1);
        if (t.signum() <= 0 || t.compareTo(one) >= 0 || u.signum() <= 0 || u.compareTo(one) >= 0) return null;
        return new Rational[]{p[0].add(t.multiply(rx)), p[1].add(t.multiply(ry))};
    }

    private static <T> void check(List<T> cases, Function<T, String> test) {
        List<String> failures = failures(cases, test);
        assertTrue(failures.size() + " failures:\n" + String.join("\n", failures), failures.isEmpty());
    }

    private static <T> List<String> failures(List<T> cases, Function<T, String> test) {
        List<String> failures = new ArrayList<>();
        for (T c : cases) {
            try {
                String error = test.apply(c);
                if (error != null) failures.add(c + ": " + error);
            } catch (RuntimeException e) {
                failures.add(c + ": " + e);
            }
        }
        return failures;
    }
}
