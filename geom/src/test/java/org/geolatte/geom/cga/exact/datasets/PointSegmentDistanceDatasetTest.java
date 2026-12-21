package org.geolatte.geom.cga.exact.datasets;

import org.geolatte.geom.C2D;
import org.geolatte.geom.cga.exact.Interval;
import org.geolatte.geom.cga.exact.MinimumDistance;
import org.geolatte.geom.cga.exact.Predicates;
import org.geolatte.geom.cga.exact.datasets.CgaDatasets.DistanceCase;
import org.geolatte.geom.cga.exact.datasets.CgaDatasets.Rational;
import org.junit.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.junit.Assert.*;

/**
 * Tests the exact point-segment distance primitives against the externally generated dataset
 * {@code cga/datasets/v1/point_segment_distance2d.jsonl} (see {@link CgaDatasets} and the README next to the file).
 *
 * <p>Each case holds a closed segment AB and a point P, with binary64 coordinates stored as exact bit patterns, the
 * exact squared Euclidean distance of P to the segment as a reduced fraction, and the signs of
 * {@code (P - A) . (B - A)} and {@code (P - B) . (B - A)}. These signs decide the nearest part of the segment: A if the
 * first is at most 0, B if the second is at least 0, and otherwise the foot of the perpendicular on the interior. A
 * degenerate segment (A = B) has both signs 0, and its distance is that to A.</p>
 *
 * <p>Because squared distances are rational, every primitive can be checked exactly:</p>
 * <ul>
 *     <li>{@link Predicates#dotSign}, against the two signs;</li>
 *     <li>{@link Predicates#compareDistanceToSegment(double, double, double, double, double, double, double, double)},
 *     for every pair of points of a group (same segment, scale and direction), against the comparison of their
 *     squared distances;</li>
 *     <li>{@link Predicates#compareDistanceToSegment(double, double, double, double, double, double, double)}, for
 *     distances d near the exact distance, against the comparison of the squared distance with d²;</li>
 *     <li>{@link Predicates#squaredDistanceToSegment} and {@link Predicates#squaredDistancesToSegment}, whose intervals
 *     must contain the exact squared distance;</li>
 *     <li>{@link MinimumDistance}, whose result must be the correctly rounded square root of the smallest squared
 *     distance (see {@link CgaDatasets#sqrtRoundingError}).</li>
 * </ul>
 *
 * <p>The answers were built by construction: hand-derived squared distances of integer points, scaled exactly by
 * 2<sup>k</sup> (which multiplies them by 2<sup>2k</sup>) or translated. Every group appears with the segment in both
 * directions, which swaps and negates the signs. The ids have the form {@code <family>_e<k>_<ab|ba>_<point>}. That
 * gives 202 cases. Below, m = 2<sup>24</sup> and n = 2<sup>27</sup>.</p>
 * <table>
 *     <caption>Case families</caption>
 *     <tr><th>Family</th><th>Scales k</th><th>Segment and points</th><th>What it exercises</th></tr>
 *     <tr><td>pythagorean</td><td>-1074, -500, 0, 500, 1000</td><td>(0, 0)-(6, 8); points at distance 5 beside the
 *     interior (on both sides), beyond either end and on the boundaries between the regions (where a dot product is
 *     0), a point at distance 10, and points on the segment</td><td>exact ties across all regions, subnormal
 *     coordinates, and overflowing squares at 2<sup>1000</sup></td></tr>
 *     <tr><td>pythagorean-translated</td><td>0</td><td>the same at (2<sup>52</sup>, -2<sup>52</sup>)</td><td>large
 *     coordinates without fractional bits</td></tr>
 *     <tr><td>near-tie</td><td>-600, 0, 600</td><td>(0, 0)-(6, 8); points at squared distance 25m² and 25m² + 1 in the
 *     interior region and beyond either end</td><td>distances that differ by 1 in about 2<sup>54</sup>, which a
 *     floating point evaluation cannot resolve; the distance 5m itself is a double</td></tr>
 *     <tr><td>skew</td><td>-500, 0, 500</td><td>0-2u with u = (n, n-1); points with u x P = &plusmn;1 at squared
 *     distance 1/(2n² - 2n + 1), one at 4/(2n² - 2n + 1), and one beyond A</td><td>equal tiny distances whose cross
 *     products are computed from terms of about 2<sup>54</sup></td></tr>
 *     <tr><td>degenerate</td><td>-1074, 0</td><td>A = B = (2, -1)</td><td>the distance to a point</td></tr>
 *     <tr><td>sqrt-tie</td><td>0</td><td>A = B = (1, 1); points at distance 2<sup>53</sup> + 1</td><td>a distance
 *     halfway between the adjacent doubles 2<sup>53</sup> and 2<sup>53</sup> + 2, which must round to
 *     2<sup>53</sup></td></tr>
 * </table>
 *
 * <p>Each test collects all mismatches before failing, and reports them by case id.</p>
 */
public class PointSegmentDistanceDatasetTest {

    private static final List<DistanceCase> CASES = CgaDatasets.distanceCases();
    private static final Map<String, List<DistanceCase>> GROUPS = CASES.stream().collect(Collectors.groupingBy(
            DistanceCase::group, LinkedHashMap::new, Collectors.toList()));

    /**
     * The fixture is complete: 202 distinct cases in 30 groups, of which 28 lie on the segment, 72 are nearest to
     * the interior and 102 to an endpoint. Every answer agrees with an independent evaluation in exact rational
     * arithmetic on the decoded coordinates. This guards against a corrupted copy of the resource.
     */
    @Test
    public void fixtureIsComplete() {
        assertEquals(202, CASES.size());
        assertEquals(30, GROUPS.size());
        Set<String> ids = new HashSet<>();
        int zero = 0, interior = 0, endpoint = 0;
        List<String> failures = new ArrayList<>();
        for (DistanceCase c : CASES) {
            assertTrue("Duplicate id " + c.id(), ids.add(c.id()));
            Rational[] p = exact(c.xy());
            Rational ex = p[2].subtract(p[0]), ey = p[3].subtract(p[1]);
            int dotA = dot(p[4].subtract(p[0]), p[5].subtract(p[1]), ex, ey).signum();
            int dotB = dot(p[4].subtract(p[2]), p[5].subtract(p[3]), ex, ey).signum();
            Rational length2 = dot(ex, ey, ex, ey);
            Rational squared;
            if (length2.signum() == 0 || dotA <= 0) {
                squared = dot(p[4].subtract(p[0]), p[5].subtract(p[1]), p[4].subtract(p[0]), p[5].subtract(p[1]));
            } else if (dotB >= 0) {
                squared = dot(p[4].subtract(p[2]), p[5].subtract(p[3]), p[4].subtract(p[2]), p[5].subtract(p[3]));
            } else {
                Rational cross = ex.multiply(p[5].subtract(p[1])).subtract(ey.multiply(p[4].subtract(p[0])));
                squared = cross.multiply(cross).divide(length2);
            }
            if (!squared.equals(c.squared()) || dotA != c.dotA() || dotB != c.dotB()) failures.add(c.id());
            if (squared.signum() == 0) zero++;
            else if (dotA > 0 && dotB < 0) interior++;
            else endpoint++;
        }
        assertTrue("Expected answer disagrees with exact arithmetic: " + failures, failures.isEmpty());
        assertEquals(List.of(28, 72, 102), List.of(zero, interior, endpoint));
    }

    /**
     * {@link Predicates#dotSign} gives the exact signs of {@code (P - A) . (B - A)} and {@code (P - B) . (B - A)},
     * including the zeros on the boundaries between the regions and for degenerate segments.
     */
    @Test
    public void dotSign() {
        check(c -> {
            double[] p = c.xy();
            int dotA = Predicates.dotSign(p[0], p[1], p[4], p[5], p[0], p[1], p[2], p[3]);
            int dotB = Predicates.dotSign(p[2], p[3], p[4], p[5], p[0], p[1], p[2], p[3]);
            return dotA == c.dotA() && dotB == c.dotB() ? null
                    : "dot signs are " + dotA + ", " + dotB + ", expected " + c.dotA() + ", " + c.dotB();
        });
    }

    /**
     * {@link Predicates#compareDistanceToSegment(double, double, double, double, double, double, double, double)}
     * (and its {@code Position} variant) compares the distances of every ordered pair of points of a group exactly:
     * ties across regions give 0, and the near ties differ in the right direction.
     */
    @Test
    public void compareDistancesOfPoints() {
        List<String> failures = new ArrayList<>();
        int pairs = 0;
        for (List<DistanceCase> group : GROUPS.values()) {
            for (DistanceCase c : group) {
                for (DistanceCase d : group) {
                    pairs++;
                    double[] p = c.xy(), q = d.xy();
                    int expected = c.squared().compareTo(d.squared());
                    try {
                        int actual = Predicates.compareDistanceToSegment(p[0], p[1], p[2], p[3], p[4], p[5], q[4], q[5]);
                        int positions = Predicates.compareDistanceToSegment(new C2D(p[0], p[1]), new C2D(p[2], p[3]),
                                new C2D(p[4], p[5]), new C2D(q[4], q[5]));
                        if (actual != expected || positions != expected) {
                            failures.add(c.id() + " vs " + d.id() + ": " + actual + " and " + positions
                                    + " (positions), expected " + expected);
                        }
                    } catch (RuntimeException e) {
                        failures.add(c.id() + " vs " + d.id() + ": " + e);
                    }
                }
            }
        }
        assertEquals(1470, pairs);
        assertTrue(failures.size() + " failures:\n" + String.join("\n", failures), failures.isEmpty());
    }

    /**
     * {@link Predicates#compareDistanceToSegment(double, double, double, double, double, double, double)} (and its
     * {@code Position} variant) compares the distance with a double d exactly, without rounding d²: for d near the
     * exact distance and its two neighbours, the result is the sign of the squared distance minus d². Exact
     * distances (5, 10, 5m, 0) give 0 for d itself.
     */
    @Test
    public void compareDistanceWithThreshold() {
        check(c -> {
            double[] p = c.xy();
            double r = c.squared().approximateSqrt();
            for (double d : new double[]{Math.nextDown(r), r, Math.nextUp(r)}) {
                if (d < 0) continue;
                int expected = c.squared().compareTo(Rational.of(d).multiply(Rational.of(d)));
                int actual = Predicates.compareDistanceToSegment(p[0], p[1], p[2], p[3], p[4], p[5], d);
                int positions = Predicates.compareDistanceToSegment(new C2D(p[0], p[1]), new C2D(p[2], p[3]),
                        new C2D(p[4], p[5]), d);
                if (actual != expected || positions != expected) {
                    return "compared with " + d + ": " + actual + " and " + positions + " (positions), expected "
                            + expected;
                }
            }
            return null;
        });
    }

    /**
     * The threshold must be finite and non-negative.
     */
    @Test
    public void compareDistanceRejectsInvalidThreshold() {
        double[] p = CASES.get(0).xy();
        for (double d : new double[]{-1, Double.NaN, Double.POSITIVE_INFINITY}) {
            assertThrows(IllegalArgumentException.class,
                    () -> Predicates.compareDistanceToSegment(p[0], p[1], p[2], p[3], p[4], p[5], d));
        }
    }

    /**
     * The intervals of {@link Predicates#squaredDistanceToSegment} and, per group, of
     * {@link Predicates#squaredDistancesToSegment} contain the exact squared distance (an infinite upper bound is
     * allowed when the squares overflow).
     */
    @Test
    public void squaredDistanceIntervalsContainTheExactValue() {
        check(c -> {
            double[] p = c.xy();
            Interval interval = Predicates.squaredDistanceToSegment(p[0], p[1], p[2], p[3], p[4], p[5]);
            return contains(interval.lo(), interval.hi(), c.squared()) ? null
                    : "squaredDistanceToSegment " + interval + " does not contain " + c.squared();
        });
        List<String> failures = new ArrayList<>();
        for (List<DistanceCase> group : GROUPS.values()) {
            double[] s = group.get(0).xy();
            int n = group.size();
            double[] xs = new double[n], ys = new double[n], lo = new double[n], hi = new double[n];
            for (int i = 0; i < n; i++) {
                xs[i] = group.get(i).xy()[4];
                ys[i] = group.get(i).xy()[5];
            }
            Predicates.squaredDistancesToSegment(s[0], s[1], s[2], s[3], xs, ys, 0, n, lo, hi);
            for (int i = 0; i < n; i++) {
                if (!contains(lo[i], hi[i], group.get(i).squared())) {
                    failures.add(group.get(i).id() + ": squaredDistancesToSegment [" + lo[i] + ", " + hi[i]
                            + "] does not contain " + group.get(i).squared());
                }
            }
        }
        assertTrue(failures.size() + " failures:\n" + String.join("\n", failures), failures.isEmpty());
    }

    /**
     * {@link MinimumDistance#addPointSegment} gives the correctly rounded distance of each point, including the
     * tie at 2<sup>53</sup> + 1; for a degenerate segment {@link MinimumDistance#addPointPoint} gives the same. Per
     * group, the minimum over all points is the correctly rounded square root of the smallest squared distance.
     */
    @Test
    public void minimumDistanceIsCorrectlyRounded() {
        check(c -> {
            double[] p = c.xy();
            MinimumDistance single = new MinimumDistance();
            single.addPointSegment(p[4], p[5], p[0], p[1], p[2], p[3]);
            String error = sqrtError("addPointSegment", single.distance(), c.squared());
            if (error != null || p[0] != p[2] || p[1] != p[3]) return error;
            MinimumDistance point = new MinimumDistance();
            point.addPointPoint(p[4], p[5], p[0], p[1]);
            return sqrtError("addPointPoint", point.distance(), c.squared());
        });
        List<String> failures = new ArrayList<>();
        for (List<DistanceCase> group : GROUPS.values()) {
            MinimumDistance all = new MinimumDistance();
            Rational min = null;
            for (DistanceCase c : group) {
                double[] p = c.xy();
                all.addPointSegment(p[4], p[5], p[0], p[1], p[2], p[3]);
                if (min == null || c.squared().compareTo(min) < 0) min = c.squared();
            }
            String error = sqrtError("minimum of " + group.get(0).group(), all.distance(), min);
            if (error != null) failures.add(error);
        }
        assertTrue(failures.size() + " failures:\n" + String.join("\n", failures), failures.isEmpty());
    }

    // ---------------------------------------------------------------------------------------------------------

    private static void check(Function<DistanceCase, String> test) {
        List<String> failures = new ArrayList<>();
        for (DistanceCase c : CASES) {
            try {
                String error = test.apply(c);
                if (error != null) failures.add(c.id() + ": " + error);
            } catch (RuntimeException e) {
                failures.add(c.id() + ": " + e);
            }
        }
        assertTrue(failures.size() + " failures:\n" + String.join("\n", failures), failures.isEmpty());
    }

    private static String sqrtError(String what, double r, Rational squared) {
        String error = CgaDatasets.sqrtRoundingError(r, squared);
        return error == null ? null : what + " = " + r + " for exact squared distance " + squared + " " + error;
    }

    private static boolean contains(double lo, double hi, Rational exact) {
        return !(lo > hi) && exact.compareTo(lo) >= 0 && (hi == Double.POSITIVE_INFINITY || exact.compareTo(hi) <= 0);
    }

    private static Rational[] exact(double[] p) {
        Rational[] r = new Rational[p.length];
        for (int i = 0; i < p.length; i++) r[i] = Rational.of(p[i]);
        return r;
    }

    private static Rational dot(Rational ax, Rational ay, Rational bx, Rational by) {
        return ax.multiply(bx).add(ay.multiply(by));
    }
}
