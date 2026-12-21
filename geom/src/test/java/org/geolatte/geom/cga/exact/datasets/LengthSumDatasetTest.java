package org.geolatte.geom.cga.exact.datasets;

import org.geolatte.geom.C2D;
import org.geolatte.geom.Geometries;
import org.geolatte.geom.PositionSequenceBuilder;
import org.geolatte.geom.PositionSequenceBuilders;
import org.geolatte.geom.cga.Length;
import org.geolatte.geom.cga.exact.LengthSum;
import org.geolatte.geom.cga.exact.datasets.CgaDatasets.LengthCase;
import org.geolatte.geom.cga.exact.datasets.CgaDatasets.Rational;
import org.geolatte.geom.crs.CoordinateReferenceSystems;
import org.junit.Test;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.junit.Assert.*;

/**
 * Tests {@link LengthSum} and {@link Length} against the externally generated dataset
 * {@code cga/datasets/v1/length_sum2d.jsonl} (see {@link CgaDatasets} and the README next to the file).
 *
 * <p>Each case holds a path and the sum of the lengths of its segments, correctly rounded (to nearest, ties to
 * even). A sum of square roots is irrational in general, so the cases are of three kinds whose rounding is known by
 * construction: paths of Pythagorean steps, whose rational length is also given exactly; single segments of
 * irrational length, whose squared length is given; and two segments whose irrational length lies within a relative
 * 2<sup>-107</sup> of the midpoint between two doubles. Every path appears forwards and reversed. That gives 70
 * cases: 24 rational lengths, 16 rational lengths on a midpoint, and 30 irrational lengths.</p>
 * <table>
 *     <caption>Case families</caption>
 *     <tr><th>Family</th><th>Scales k</th><th>Path</th><th>What it exercises</th></tr>
 *     <tr><td>pythagorean, pythagorean-translated, many</td><td>-1074 to 900</td><td>Pythagorean steps of total
 *     length 130 (also at 2<sup>40</sup>), and 1000 steps of length 5</td><td>exact lengths, subnormal and large
 *     coordinates (computed in {@code BigDecimal})</td></tr>
 *     <tr><td>tie-down, tie-split, tie-up</td><td>-600, 0, 300</td><td>an axis segment and steps of length 5, of
 *     total length 2<sup>53</sup> + 1 or 2<sup>53</sup> + 3</td><td>exact midpoints: round to even, 2<sup>53</sup>
 *     and 2<sup>53</sup> + 4</td></tr>
 *     <tr><td>near-tie-above, near-tie-below</td><td>-400, 0, 300</td><td>one segment of length
 *     &radic;(T<sup>2</sup> &plusmn; 1), T = 2<sup>53</sup> + 1</td><td>irrational lengths a relative
 *     2<sup>-107</sup> above and below the midpoint T: they round to 2<sup>53</sup> + 2 and 2<sup>53</sup></td></tr>
 *     <tr><td>sqrt-two, sqrt-five, sqrt-long</td><td>-500, 0, 500</td><td>one segment of squared length 2, 5 or
 *     2<sup>52</sup> + 1</td><td>irrational lengths; &radic;(2<sup>52</sup> + 1) lies just below a midpoint</td></tr>
 *     <tr><td>point, zero-segment</td><td>0</td><td>no length</td><td>positive zero</td></tr>
 *     <tr><td>overflow, overflow-tie, largest</td><td>at the top of the range</td><td>lengths 2<sup>1024</sup>,
 *     2<sup>1024</sup> - 2<sup>970</sup> and the largest double</td><td>rounding to infinity, also from the midpoint
 *     between the largest double (odd) and 2<sup>1024</sup></td></tr>
 * </table>
 */
public class LengthSumDatasetTest {

    private static final List<LengthCase> CASES = CgaDatasets.lengthCases();

    /**
     * The fixture is complete: 70 distinct cases, with 24 rational lengths, 16 rational lengths on a midpoint and 30
     * irrational lengths. The rounded lengths agree with an independent exact evaluation: rational lengths from
     * exact square roots, irrational ones from their squares. This guards against a corrupted copy of the resource.
     */
    @Test
    public void fixtureIsComplete() {
        assertEquals(70, CASES.size());
        Set<String> ids = new HashSet<>();
        for (LengthCase c : CASES) assertTrue("Duplicate id " + c.id(), ids.add(c.id()));
        check(c -> {
            if (c.length() != null) {
                Rational length = Rational.ZERO;
                for (int i = 0; i + 1 < c.xs().length; i++) {
                    Rational square = squaredLength(c, i);
                    BigInteger n = square.num().sqrt(), d = square.den().sqrt();
                    if (!n.multiply(n).equals(square.num()) || !d.multiply(d).equals(square.den())) {
                        return "segment " + i + " has an irrational length";
                    }
                    length = length.add(new Rational(n, d));
                }
                if (!length.equals(c.length())) return "the lengths add up to " + length;
                return CgaDatasets.roundingError(c.rounded(), c.length());
            }
            if (c.xs().length != 2 || !squaredLength(c, 0).equals(c.squared())) return "wrong squared length";
            return CgaDatasets.sqrtRoundingError(c.rounded(), c.squared());
        });
        Map<String, Long> kinds = CASES.stream().collect(Collectors.groupingBy(
                c -> c.length() == null ? "irrational" : isMidpoint(c.length()) ? "midpoint" : "rational",
                TreeMap::new, Collectors.counting()));
        assertEquals(Map.of("irrational", 30L, "midpoint", 16L, "rational", 24L), kinds);
    }

    /**
     * The exact accumulator {@link LengthSum#exact()} rounds the length correctly, ties to even, including lengths
     * within a relative 2<sup>-107</sup> of a midpoint, and lengths that round to infinity.
     */
    @Test
    public void exactAccumulatorIsCorrectlyRounded() {
        check(c -> {
            LengthSum sum = add(c, LengthSum.exact());
            double value = sum.value(), correct = sum.correctlyRounded();
            return same(value, c.rounded()) && same(correct, c.rounded()) ? null
                    : "value " + value + " and correctlyRounded " + correct + ", expected " + c.rounded();
        });
    }

    /**
     * The double-word accumulator never rounds wrongly: {@link LengthSum#correctlyRounded()} gives the correctly
     * rounded length or NaN, and {@link LengthSum#value()} one of the two doubles next to the exact length. It
     * cannot decide the midpoints, nor the lengths within a relative 2<sup>-100</sup> of one (near-tie and
     * sqrt-long), nor the paths with coordinate differences outside 2<sup>-450</sup> to 2<sup>450</sup>.
     */
    @Test
    public void doubleWordAccumulatorIsFaithful() {
        int[] undecided = {0};
        check(c -> {
            LengthSum sum = add(c, new LengthSum());
            double correct = sum.correctlyRounded(), value = sum.value();
            if (Double.isNaN(correct)) {
                undecided[0]++;
            } else if (!same(correct, c.rounded())) {
                return "correctlyRounded " + correct + ", expected " + c.rounded();
            }
            return isFaithful(value, c) ? null : "value " + value + " is not next to the exact length";
        });
        // at least the 16 midpoints and the 18 near-ties (sqrt-long included); coordinates outside 2^-450 to 2^450
        // are summed in BigDecimal, which is undecided too
        assertTrue("Only " + undecided[0] + " cases are undecided", undecided[0] >= 34);
    }

    /**
     * {@link Length#of} the path as a line string is correctly rounded.
     */
    @Test
    public void lengthOfLineString() {
        check(c -> {
            if (c.xs().length < 2) return null;
            PositionSequenceBuilder<C2D> builder = PositionSequenceBuilders.variableSized(C2D.class);
            for (int i = 0; i < c.xs().length; i++) builder.add(c.xs()[i], c.ys()[i]);
            double length = Length.of(Geometries.mkLineString(builder.toPositionSequence(),
                    CoordinateReferenceSystems.PROJECTED_2D_METER));
            return same(length, c.rounded()) ? null : "length " + length + ", expected " + c.rounded();
        });
    }

    // ---------------------------------------------------------------------------------------------------------

    private static LengthSum add(LengthCase c, LengthSum sum) {
        for (int i = 0; i + 1 < c.xs().length; i++) sum.add(c.xs()[i], c.ys()[i], c.xs()[i + 1], c.ys()[i + 1]);
        return sum;
    }

    private static Rational squaredLength(LengthCase c, int i) {
        Rational dx = Rational.of(c.xs()[i + 1]).subtract(Rational.of(c.xs()[i]));
        Rational dy = Rational.of(c.ys()[i + 1]).subtract(Rational.of(c.ys()[i]));
        return dx.multiply(dx).add(dy.multiply(dy));
    }

    // the sign of the exact length minus the non-negative double v
    private static int compareLength(LengthCase c, double v) {
        if (v == Double.POSITIVE_INFINITY) return -1;
        Rational r = Rational.of(v);
        return c.length() != null ? c.length().compareTo(r) : c.squared().compareTo(r.multiply(r));
    }

    // whether v is one of the two doubles next to the exact length (the length itself, if it is a double)
    private static boolean isFaithful(double v, LengthCase c) {
        if (!(v >= 0)) return false;
        int at = compareLength(c, v);
        if (at == 0) return true;
        double next = at > 0 ? Math.nextUp(v) : Math.nextDown(v);
        return compareLength(c, next) == -at;
    }

    // whether the rational length lies halfway between two doubles (or at the overflow threshold)
    private static boolean isMidpoint(Rational length) {
        if (length.signum() == 0) return false;
        double r = length.approximate();
        if (Double.isInfinite(r)) r = Double.MAX_VALUE;
        for (double lo : new double[]{Math.nextDown(r), r}) {
            double hi = Math.nextUp(lo);
            Rational upper = Double.isInfinite(hi) ? Rational.of(Double.MAX_VALUE).add(Rational.of(Math.ulp(Double.MAX_VALUE))) : Rational.of(hi);
            if (Rational.of(lo).add(upper).divide(Rational.of(2)).equals(length)) return true;
        }
        return false;
    }

    // equal including the sign of zero
    private static boolean same(double a, double b) {
        return Double.doubleToRawLongBits(a) == Double.doubleToRawLongBits(b);
    }

    private static void check(Function<LengthCase, String> test) {
        List<String> failures = new ArrayList<>();
        for (LengthCase c : CASES) {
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
