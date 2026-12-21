package org.geolatte.geom.cga.exact.datasets;

import org.geolatte.geom.C2D;
import org.geolatte.geom.cga.exact.ExactSum;
import org.geolatte.geom.cga.exact.Predicates;
import org.geolatte.geom.cga.exact.Stages;
import org.geolatte.geom.cga.exact.datasets.CgaDatasets.InCircleCase;
import org.junit.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.ToIntFunction;
import java.util.stream.Collectors;

import static org.junit.Assert.*;

/**
 * Tests {@link Predicates#inCircle(double, double, double, double, double, double, double, double)} and each of its
 * evaluation stages against the externally generated dataset {@code cga/datasets/v1/incircle2d.jsonl} (see
 * {@link CgaDatasets} and the README next to the file).
 *
 * <p>Each case holds four points A, B, C and D, with binary64 coordinates stored as exact bit patterns, and the exact
 * sign of the determinant</p>
 * <pre>
 *     | ax ay ax²+ay² 1 |
 *     | bx by bx²+by² 1 |
 *     | cx cy cx²+cy² 1 |
 *     | dx dy dx²+dy² 1 |
 * </pre>
 * <p>For counterclockwise A, B, C this is 1 if D lies inside their circle, -1 if outside and 0 on it; clockwise
 * A, B, C reverse the sign, and for collinear A, B, C the circle degenerates into their line. That is the convention
 * of {@link Predicates#inCircle}.</p>
 *
 * <p>The signs were built by construction. The determinant is alternating, so every configuration appears in all 24
 * orders of its points, with the sign multiplied by the parity of the permutation: D takes every position, and the
 * triangle appears in both orientations. The ids have the form {@code <family>_e<k>_<order>}, with the configuration
 * scaled exactly by 2<sup>k</sup>, which multiplies the determinant by 2<sup>4k</sup>. That gives 432 cases. Below,
 * m = 2<sup>26</sup>.</p>
 * <table>
 *     <caption>Case families</caption>
 *     <tr><th>Family</th><th>Scales k</th><th>Configuration (sign in the listed order)</th><th>What it exercises</th></tr>
 *     <tr><td>inside</td><td>-1074, 0, 1000</td><td>A, B, C on the circle of radius 5, D = (1, 1) inside (1)</td>
 *     <td>an ordinary case, with subnormal coordinates at 2<sup>-1074</sup> and overflowing lifted terms at
 *     2<sup>1000</sup>; both are outside the range of the floating point stages</td></tr>
 *     <tr><td>outside</td><td>0</td><td>D = (6, 1) outside (-1)</td><td>an ordinary case</td></tr>
 *     <tr><td>cocircular</td><td>-1074, -1, 0, 1000</td><td>four points of the (3, 4, 5) triple (0)</td><td>an
 *     exact zero, which no error bound can decide</td></tr>
 *     <tr><td>cocircular-translated</td><td>0</td><td>the same at (2<sup>52</sup>, -2<sup>52</sup>) (0)</td><td>a zero
 *     with large coordinates, whose differences are still exact</td></tr>
 *     <tr><td>near-inside</td><td>-600, 0, 600</td><td>A, B, C on x² + y² = m² + 1, D = (0, -m) at squared
 *     distance m² (1)</td><td>D is inside by 1 in about 2<sup>52</sup>, and far from A, B and C: the determinant
 *     (about 2<sup>53</sup>) is tiny compared with its terms (about 2<sup>104</sup>), so a floating point evaluation
 *     cannot decide it; the naive one gives 0</td></tr>
 *     <tr><td>near-outside</td><td>-600, 0, 600</td><td>D = (2, -m) at squared distance m² + 4 (-1)</td><td>D is
 *     outside by 3 in about 2<sup>52</sup></td></tr>
 *     <tr><td>collinear</td><td>0</td><td>A, B, C on a line, D off it (1)</td><td>the degenerate circle</td></tr>
 *     <tr><td>collinear-on-line</td><td>0</td><td>all four points on a line (0)</td><td>a degenerate zero</td></tr>
 *     <tr><td>repeated</td><td>0</td><td>A = B (0)</td><td>equal rows</td></tr>
 * </table>
 *
 * <p>Besides the public predicate, each evaluation stage is checked on its own: a stage may leave a case
 * undecided, but whatever it decides must be the exact sign. Each test collects all mismatches before failing, and
 * reports them by case id.</p>
 */
public class InCircleDatasetTest {

    private static final List<InCircleCase> CASES = CgaDatasets.inCircleCases();

    /**
     * The fixture is complete: 432 distinct cases with 132 positive, 132 negative and 168 zero signs, each agreeing
     * with an independent {@code BigDecimal} evaluation of the determinant on the decoded coordinates. This guards
     * against a corrupted copy of the resource.
     */
    @Test
    public void fixtureIsComplete() {
        assertEquals(432, CASES.size());
        Map<Integer, Long> signs = CASES.stream().collect(Collectors.groupingBy(InCircleCase::expectedSign,
                TreeMap::new, Collectors.counting()));
        assertEquals(Map.of(1, 132L, -1, 132L, 0, 168L), signs);
        Set<String> ids = new HashSet<>();
        List<String> failures = new ArrayList<>();
        for (InCircleCase c : CASES) {
            assertTrue("Duplicate id " + c.id(), ids.add(c.id()));
            if (exactSign(c.xy()) != c.expectedSign()) failures.add(c.id());
        }
        assertTrue("Expected sign disagrees with the exact determinant: " + failures, failures.isEmpty());
    }

    /**
     * The public predicate, for coordinates and for {@link C2D} positions.
     */
    @Test
    public void inCircle() {
        check("inCircle(double...)", false, p -> Predicates.inCircle(p[0], p[1], p[2], p[3], p[4], p[5], p[6], p[7]));
        check("inCircle(Position...)", false, p -> Predicates.inCircle(new C2D(p[0], p[1]), new C2D(p[2], p[3]),
                new C2D(p[4], p[5]), new C2D(p[6], p[7])));
    }

    /**
     * The first stage, a floating point evaluation with Shewchuk's error bound, which leaves the hard cases (exact
     * zeros, near-cocircular points, coordinate differences outside its range) undecided.
     */
    @Test
    public void errorBoundStage() {
        check("inCircleErrorBound", true,
                p -> Stages.inCircleErrorBound(p[0], p[1], p[2], p[3], p[4], p[5], p[6], p[7]));
    }

    /**
     * The near-cocircular families are hard: the floating point stage with Shewchuk's error bound must leave all of
     * them undecided, at every scale and in every order. This guards the purpose of these families.
     */
    @Test
    public void nearCocircularDefeatsTheErrorBound() {
        List<String> decided = new ArrayList<>();
        int checked = 0;
        for (InCircleCase c : CASES) {
            if (!c.family().startsWith("near-")) continue;
            checked++;
            double[] p = c.xy();
            if (Stages.inCircleErrorBound(p[0], p[1], p[2], p[3], p[4], p[5], p[6], p[7]) != Stages.UNDECIDED) {
                decided.add(c.id());
            }
        }
        assertEquals(144, checked);
        assertTrue("Decided by the error bound: " + decided, decided.isEmpty());
    }

    /**
     * The second stage, an exact evaluation with floating point expansions, which is undecided only for coordinate
     * differences outside its range.
     */
    @Test
    public void expansionStage() {
        check("inCircleExpansion", true,
                p -> Stages.inCircleExpansion(p[0], p[1], p[2], p[3], p[4], p[5], p[6], p[7]));
    }

    /**
     * The fallback stages: the interval filter (which may be undecided), the exact sum of terms (when it is exact)
     * and {@code BigDecimal} arithmetic (always decided).
     */
    @Test
    public void fallbackStages() {
        check("inCircleFilter", true,
                p -> Stages.inCircleFilter(p[0], p[1], p[2], p[3], p[4], p[5], p[6], p[7]));
        check("inCircleTerms", true, p -> {
            ExactSum sum = Stages.inCircleTerms(p[0], p[1], p[2], p[3], p[4], p[5], p[6], p[7]);
            return sum.isExact() ? sum.signum() : Stages.UNDECIDED;
        });
        check("inCircleBig", false, p -> Stages.inCircleBig(p[0], p[1], p[2], p[3], p[4], p[5], p[6], p[7]));
    }

    // ---------------------------------------------------------------------------------------------------------

    private static void check(String what, boolean mayBeUndecided, ToIntFunction<double[]> predicate) {
        List<String> failures = new ArrayList<>();
        for (InCircleCase c : CASES) {
            try {
                int actual = predicate.applyAsInt(c.xy());
                if (actual == Stages.UNDECIDED && mayBeUndecided) continue;
                if (actual != c.expectedSign()) {
                    failures.add(c.id() + ": " + what + " gives " + actual + ", expected " + c.expectedSign());
                }
            } catch (RuntimeException e) {
                failures.add(c.id() + ": " + what + " throws " + e);
            }
        }
        assertTrue(failures.size() + " failures:\n" + String.join("\n", failures), failures.isEmpty());
    }

    private static int exactSign(double[] p) {
        BigDecimal dx = new BigDecimal(p[6]), dy = new BigDecimal(p[7]);
        BigDecimal[] x = new BigDecimal[3], y = new BigDecimal[3], lift = new BigDecimal[3];
        for (int i = 0; i < 3; i++) {
            x[i] = new BigDecimal(p[2 * i]).subtract(dx);
            y[i] = new BigDecimal(p[2 * i + 1]).subtract(dy);
            lift[i] = x[i].multiply(x[i]).add(y[i].multiply(y[i]));
        }
        BigDecimal det = BigDecimal.ZERO;
        for (int i = 0; i < 3; i++) {
            int j = (i + 1) % 3, k = (i + 2) % 3;
            det = det.add(lift[i].multiply(x[j].multiply(y[k]).subtract(x[k].multiply(y[j]))));
        }
        return det.signum();
    }
}
