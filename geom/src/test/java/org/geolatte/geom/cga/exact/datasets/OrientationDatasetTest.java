package org.geolatte.geom.cga.exact.datasets;

import org.geolatte.geom.C2D;
import org.geolatte.geom.PositionSequence;
import org.geolatte.geom.PositionSequenceBuilders;
import org.geolatte.geom.cga.NumericalMethods;
import org.geolatte.geom.cga.exact.Predicates;
import org.geolatte.geom.cga.exact.datasets.CgaDatasets.OrientationCase;
import org.junit.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.ToIntFunction;

import static org.junit.Assert.*;

/**
 * Tests the exact orientation predicates against the externally generated dataset
 * {@code cga/datasets/v1/orientation2d.jsonl} (see {@link CgaDatasets} and the README next to the file).
 *
 * <p>Each case holds three points A, B and C, with binary64 coordinates stored as exact bit patterns, and the exact
 * sign of the determinant {@code (Bx - Ax)(Cy - Ay) - (By - Ay)(Cx - Ax)}: 1 if C lies to the left of the directed
 * line A-&gt;B (counterclockwise), -1 if to the right (clockwise) and 0 if the points are collinear. That is the
 * convention of {@link Predicates#orientation(double, double, double, double, double, double)}.</p>
 *
 * <p>The ids have the form {@code <family>_e<k>_<order>}: an integer seed triangle of the family is scaled by
 * 2<sup>k</sup> (exactly, which preserves the sign) and its points are listed in one of the six permutations
 * {@code <order>}. Every family and scale appears in all six orderings, so the sign alternates with the parity of
 * the permutation (or stays 0). The 84 cases are:</p>
 * <table>
 *     <caption>Case families</caption>
 *     <tr><th>Family</th><th>Scales</th><th>What it exercises</th></tr>
 *     <tr><td>triangle</td><td>2<sup>-1</sup>, 1</td><td>an ordinary, well-conditioned triangle; decided by the
 *     floating point filter</td></tr>
 *     <tr><td>translated</td><td>1</td><td>a unit-size triangle translated to 2<sup>52</sup>, where the coordinates
 *     have no fractional bits left</td></tr>
 *     <tr><td>collinear</td><td>1</td><td>three distinct collinear points (sign 0) that are not axis-aligned</td></tr>
 *     <tr><td>repeated</td><td>1</td><td>two equal points (sign 0)</td></tr>
 *     <tr><td>coincident</td><td>1</td><td>three equal points (sign 0)</td></tr>
 *     <tr><td>cancellation</td><td>2<sup>-500</sup>, 1, 2<sup>500</sup></td><td>the nearly collinear triangle
 *     (0, 0), (n, n-1), (n+1, n) with n = 2<sup>27</sup>: the exact determinant is &plusmn;1 (times the squared
 *     scale), but the two products 2<sup>54</sup> and 2<sup>54</sup>-1 round to the same double, so naive
 *     evaluation gives 0. Requires the exact stages of the predicate.</td></tr>
 *     <tr><td>axis</td><td>2<sup>-1074</sup>, 2<sup>-1022</sup>, 1, 2<sup>1023</sup></td><td>the unit right
 *     triangle at the smallest subnormal, the smallest normal and the largest power-of-two scale: products underflow
 *     to zero or overflow</td></tr>
 *     <tr><td>wide-span</td><td>2<sup>1023</sup></td><td>coordinates &plusmn;2<sup>1023</sup>, whose differences
 *     overflow to infinity although all inputs are finite</td></tr>
 * </table>
 *
 * <p>Each test collects all mismatches before failing, and reports them by case id.</p>
 */
public class OrientationDatasetTest {

    private static final List<OrientationCase> CASES = CgaDatasets.orientationCases();

    /**
     * The fixture is complete: 84 distinct cases with all three signs present, and every expected sign agrees with an
     * independent {@code BigDecimal} evaluation of the determinant on the decoded coordinates. This guards against a
     * corrupted copy of the resource.
     */
    @Test
    public void fixtureIsComplete() {
        assertEquals(84, CASES.size());
        Set<String> ids = new HashSet<>();
        Set<Integer> signs = new HashSet<>();
        List<String> failures = new ArrayList<>();
        for (OrientationCase c : CASES) {
            assertTrue("Duplicate id " + c.id(), ids.add(c.id()));
            signs.add(c.expectedSign());
            for (double v : c.xy()) assertTrue(c.id() + " has a non-finite coordinate", Double.isFinite(v));
            if (exactSign(c.xy()) != c.expectedSign()) failures.add(c.id());
        }
        assertEquals(Set.of(-1, 0, 1), signs);
        assertTrue("Expected sign disagrees with exact determinant: " + failures, failures.isEmpty());
    }

    /**
     * {@link Predicates#orientation(double, double, double, double, double, double)}.
     */
    @Test
    public void orientationOfDoubles() {
        check(c -> {
            double[] p = c.xy();
            return Predicates.orientation(p[0], p[1], p[2], p[3], p[4], p[5]);
        });
    }

    /**
     * {@link Predicates#orientation(org.geolatte.geom.Position, org.geolatte.geom.Position,
     * org.geolatte.geom.Position)} on {@link C2D} positions, and {@link NumericalMethods#orientation} mapped to its
     * {@link NumericalMethods.Orientation} values.
     */
    @Test
    public void orientationOfPositions() {
        check(c -> {
            C2D[] p = positions(c);
            return Predicates.orientation(p[0], p[1], p[2]);
        });
        check(c -> {
            C2D[] p = positions(c);
            switch (NumericalMethods.orientation(p[0], p[1], p[2])) {
                case Counterclockwise:
                    return 1;
                case Clockwise:
                    return -1;
                default:
                    return 0;
            }
        });
    }

    /**
     * {@link Predicates#crossProductSign} of the directions (A, B) and (A, C): with a common start point, the cross
     * product is the orientation determinant.
     */
    @Test
    public void crossProductSignWithCommonOrigin() {
        check(c -> {
            double[] p = c.xy();
            return Predicates.crossProductSign(p[0], p[1], p[2], p[3], p[0], p[1], p[4], p[5]);
        });
    }

    /**
     * {@link Predicates#ringOrientation} of the triangle A, B, C, both from coordinate arrays (open ring) and from a
     * closed {@link PositionSequence}. Twice the signed area of a triangle is the orientation determinant, so the
     * signs agree, including 0 for the degenerate triangles.
     */
    @Test
    public void ringOrientationOfTriangle() {
        check(c -> {
            double[] p = c.xy();
            return Predicates.ringOrientation(new double[]{p[0], p[2], p[4]}, new double[]{p[1], p[3], p[5]}, 3);
        });
        check(c -> {
            double[] p = c.xy();
            PositionSequence<C2D> ring = PositionSequenceBuilders.variableSized(C2D.class)
                    .add(p[0], p[1]).add(p[2], p[3]).add(p[4], p[5]).add(p[0], p[1])
                    .toPositionSequence();
            return Predicates.ringOrientation(ring);
        });
    }

    // ---------------------------------------------------------------------------------------------------------

    private static void check(ToIntFunction<OrientationCase> predicate) {
        List<String> failures = new ArrayList<>();
        for (OrientationCase c : CASES) {
            try {
                int actual = predicate.applyAsInt(c);
                if (actual != c.expectedSign()) {
                    failures.add(c.id() + ": expected " + c.expectedSign() + " but was " + actual);
                }
            } catch (RuntimeException e) {
                failures.add(c.id() + ": " + e);
            }
        }
        assertTrue(failures.size() + " failing cases:\n" + String.join("\n", failures), failures.isEmpty());
    }

    private static C2D[] positions(OrientationCase c) {
        double[] p = c.xy();
        return new C2D[]{new C2D(p[0], p[1]), new C2D(p[2], p[3]), new C2D(p[4], p[5])};
    }

    private static int exactSign(double[] p) {
        BigDecimal ax = new BigDecimal(p[0]), ay = new BigDecimal(p[1]);
        BigDecimal abx = new BigDecimal(p[2]).subtract(ax), aby = new BigDecimal(p[3]).subtract(ay);
        BigDecimal acx = new BigDecimal(p[4]).subtract(ax), acy = new BigDecimal(p[5]).subtract(ay);
        return abx.multiply(acy).subtract(aby.multiply(acx)).signum();
    }
}
