package org.geolatte.geom.cga.exact.datasets;

import org.geolatte.geom.C2D;
import org.geolatte.geom.PositionSequence;
import org.geolatte.geom.PositionSequenceBuilder;
import org.geolatte.geom.PositionSequenceBuilders;
import org.geolatte.geom.cga.exact.Predicates;
import org.geolatte.geom.cga.exact.Stages;
import org.geolatte.geom.cga.exact.datasets.CgaDatasets.Rational;
import org.geolatte.geom.cga.exact.datasets.CgaDatasets.RingCase;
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
 * Tests {@link Predicates#ringOrientation} against the externally generated dataset
 * {@code cga/datasets/v1/ring_orientation2d.jsonl} (see {@link CgaDatasets} and the README next to the file).
 *
 * <p>Each case holds a ring (the closed polyline through a list of positions, with or without the first position
 * repeated at the end), its exact signed area as a reduced fraction, and its orientation, the sign of that area: 1
 * counterclockwise, -1 clockwise, 0 for zero area (including rings of fewer than three positions).</p>
 *
 * <p>The answers were built by construction: integer seeds with hand-derived areas, scaled exactly by
 * 2<sup>k</sup> (which multiplies the area by 2<sup>2k</sup>) or translated. Each seed of three or more positions
 * appears in eight variants: reversed or not (which negates the area), starting at its first position or at another
 * one, and with or without the first position repeated at the end. The ids have the form
 * {@code <family>_e<k>_<variants>}. That gives 181 cases: 64 counterclockwise, 64 clockwise and 53 of zero area.</p>
 * <table>
 *     <caption>Case families</caption>
 *     <tr><th>Family</th><th>Scales k</th><th>Ring</th><th>What it exercises</th></tr>
 *     <tr><td>square</td><td>-1074, -500, 0, 500, 1000</td><td>a square of area 4</td><td>subnormal coordinates,
 *     and products that overflow</td></tr>
 *     <tr><td>sliver, sliver-translated, sliver-translated-left</td><td>-500, 0, 500; 0</td><td>a triangle of area
 *     1/2 whose edges have the cross product n<sup>2</sup> - (n - 1)(n + 1) = 1 for n = 2<sup>26</sup>, also at
 *     (&plusmn;2<sup>52</sup>, 2<sup>52</sup>)</td><td>severe cancellation, which the floating point error bound
 *     cannot decide</td></tr>
 *     <tr><td>spike</td><td>-500, 0, 500</td><td>the sliver with a spike out to 2<sup>34</sup> and back, which
 *     encloses no area</td><td>terms of about 2<sup>60</sup> for an area of 1/2</td></tr>
 *     <tr><td>comb, comb-translated</td><td>-500, 0; 0</td><td>202 positions: a strip with 50 teeth of height
 *     2<sup>40</sup>, also at (2<sup>52</sup>, 0)</td><td>many positions</td></tr>
 *     <tr><td>figure-eight, collinear, collinear-translated, out-and-back</td><td>-1074, 0, 1000; 0</td><td>rings of
 *     zero area: two equal lobes of opposite orientation, collinear positions, and a path out and back</td>
 *     <td>exact zeros</td></tr>
 *     <tr><td>two-points, one-point, empty</td><td>0</td><td>fewer than three positions</td><td>the documented
 *     result 0</td></tr>
 * </table>
 */
public class RingOrientationDatasetTest {

    private static final List<RingCase> CASES = CgaDatasets.ringCases();

    /**
     * The fixture is complete: 181 distinct cases in 14 families, with 64 counterclockwise, 64 clockwise and 53
     * rings of zero area. The answers agree with an independent evaluation of the shoelace formula in exact rational
     * arithmetic. This guards against a corrupted copy of the resource.
     */
    @Test
    public void fixtureIsComplete() {
        assertEquals(181, CASES.size());
        Set<String> ids = new HashSet<>();
        for (RingCase c : CASES) assertTrue("Duplicate id " + c.id(), ids.add(c.id()));
        assertEquals(14, CASES.stream().map(RingCase::family).distinct().count());
        check(c -> {
            int n = c.xs().length;
            Rational twice = Rational.ZERO;
            for (int i = 0; i < n; i++) {
                int j = (i + 1) % n;
                twice = twice.add(Rational.of(c.xs()[i]).multiply(Rational.of(c.ys()[j]))
                        .subtract(Rational.of(c.xs()[j]).multiply(Rational.of(c.ys()[i]))));
            }
            Rational area = twice.divide(Rational.of(2));
            boolean closed = n > 1 && c.xs()[0] == c.xs()[n - 1] && c.ys()[0] == c.ys()[n - 1];
            return area.equals(c.area()) && area.signum() == c.sign() && closed == c.closed() ? null
                    : "expected answer disagrees with the exact shoelace formula: " + area;
        });
        Map<Integer, Long> signs = CASES.stream()
                .collect(Collectors.groupingBy(RingCase::sign, TreeMap::new, Collectors.counting()));
        assertEquals(Map.of(-1, 64L, 0, 53L, 1, 64L), signs);
    }

    /**
     * {@link Predicates#ringOrientation(double[], double[], int)} gives the exact orientation. The arrays are
     * passed with an extra far position after the ring, which must be ignored.
     */
    @Test
    public void orientationOfArrays() {
        check(c -> {
            int n = c.xs().length;
            double[] xs = Arrays.copyOf(c.xs(), n + 1), ys = Arrays.copyOf(c.ys(), n + 1);
            xs[n] = 0x1p500;
            ys[n] = -0x1p500;
            int actual = Predicates.ringOrientation(xs, ys, n);
            return actual == c.sign() ? null : "orientation " + actual + ", expected " + c.sign();
        });
    }

    /**
     * {@link Predicates#ringOrientation(PositionSequence)} gives the exact orientation, whether or not the
     * sequence repeats its first position at the end.
     */
    @Test
    public void orientationOfPositionSequence() {
        check(c -> {
            PositionSequenceBuilder<C2D> builder = PositionSequenceBuilders.variableSized(C2D.class);
            for (int i = 0; i < c.xs().length; i++) builder.add(c.xs()[i], c.ys()[i]);
            int actual = Predicates.ringOrientation(builder.toPositionSequence());
            return actual == c.sign() ? null : "orientation " + actual + ", expected " + c.sign();
        });
    }

    /**
     * The floating point stages may leave a ring undecided, but never decide it wrongly: the error bound stage (for
     * arrays and for position sequences) and the interval filter return the exact orientation or
     * {@link Stages#UNDECIDED}. The 64 slivers, translated slivers and spikes defeat the error bound (as do the
     * overflowing and subnormal squares), so they reach the exact stages.
     */
    @Test
    public void stagesAreNeverWrong() {
        int[] undecided = {0};
        check(c -> {
            int n = c.xs().length;
            if (n < 3) return null;
            PositionSequenceBuilder<C2D> builder = PositionSequenceBuilders.variableSized(C2D.class);
            for (int i = 0; i < n; i++) builder.add(c.xs()[i], c.ys()[i]);
            int bound = Stages.ringOrientationErrorBound(c.xs(), c.ys(), n);
            int boundSequence = Stages.ringOrientationErrorBound(builder.toPositionSequence());
            int filter = Stages.ringOrientationFilter(c.xs(), c.ys(), n);
            if (bound == Stages.UNDECIDED && c.sign() != 0) undecided[0]++;
            for (int s : new int[]{bound, boundSequence, filter}) {
                if (s != Stages.UNDECIDED && s != c.sign()) {
                    return "stages give " + bound + ", " + boundSequence + ", " + filter + ", expected " + c.sign();
                }
            }
            return null;
        });
        assertTrue("Only " + undecided[0] + " non-zero rings defeat the error bound", undecided[0] >= 64);
    }

    private static void check(Function<RingCase, String> test) {
        List<String> failures = new ArrayList<>();
        for (RingCase c : CASES) {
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
