package org.geolatte.geom.cga.exact.datasets;

import org.geolatte.geom.cga.exact.Constructions;
import org.geolatte.geom.cga.exact.Stages;
import org.geolatte.geom.cga.exact.datasets.CgaDatasets.CircumcenterCase;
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
 * Tests {@link Constructions#circumcenter(double, double, double, double, double, double)} and its evaluation stages
 * against the externally generated dataset {@code cga/datasets/v1/circumcenter2d.jsonl} (see {@link CgaDatasets} and
 * the README next to the file).
 *
 * <p>Each case holds three points A, B and C, with binary64 coordinates stored as exact bit patterns, whether they
 * are collinear, and otherwise the exact centre of the circle through them as reduced fractions.
 * {@link Constructions#circumcenter} promises correctly rounded coordinates (to nearest, ties to even; beyond the
 * largest double, infinite) and throws an {@link IllegalArgumentException} for collinear points. The tests check the
 * rounding with {@link CgaDatasets#roundingError}, independently of the implementation.</p>
 *
 * <p>The centres were built by construction: the generator chose each centre first, then integer points equidistant
 * from it, scaled exactly by 2<sup>k</sup> (which scales the centre) or translated by integers (which moves it). The
 * ids have the form {@code <family>_e<k>_<order>}: every triangle appears in all six orders of its points, which may
 * not change the result. That gives 90 cases. Below, n = 2<sup>27</sup>.</p>
 * <table>
 *     <caption>Case families</caption>
 *     <tr><th>Family</th><th>Scales k</th><th>Centre (unscaled)</th><th>What it exercises</th></tr>
 *     <tr><td>right-triangle</td><td>-1074, 0, 1021</td><td>(2, 1)</td><td>a representable centre (the midpoint of
 *     the hypotenuse), from subnormal coordinates up to coordinates near the largest double</td></tr>
 *     <tr><td>thirds</td><td>-1074, 0, 500</td><td>(1/3, 1/3)</td><td>rounded coordinates; at 2<sup>-1074</sup> they
 *     round to zero</td></tr>
 *     <tr><td>thirds-translated</td><td>0</td><td>(2<sup>52</sup> + 1/3, -2<sup>52</sup> + 1/3)</td><td>large
 *     coordinates without fractional bits</td></tr>
 *     <tr><td>mixed</td><td>0</td><td>(1/2, 1/3)</td><td>one exact and one rounded coordinate</td></tr>
 *     <tr><td>tie</td><td>0</td><td>(2<sup>52</sup> + 1/2, 2<sup>52</sup> + 3/2)</td><td>both coordinates halfway
 *     between adjacent doubles, which must round to the even one</td></tr>
 *     <tr><td>sliver</td><td>-500, 0, 500, 980</td><td>((-2n² + 2n + 1)/2, (2n² + 2n - 1)/2)</td><td>the nearly
 *     collinear triangle (0, 0), (n, n-1), (n+1, n), whose orientation determinant is exactly 1 and whose centre lies
 *     about 2<sup>54</sup> away; at 2<sup>980</sup> the centre is beyond the largest double and must be
 *     infinite</td></tr>
 *     <tr><td>collinear</td><td>0</td><td>none</td><td>three collinear points</td></tr>
 *     <tr><td>repeated</td><td>0</td><td>none</td><td>two equal points</td></tr>
 * </table>
 *
 * <p>Each test collects all mismatches before failing, and reports them by case id.</p>
 */
public class CircumcenterDatasetTest {

    private static final List<CircumcenterCase> CASES = CgaDatasets.circumcenterCases();

    /**
     * The fixture is complete: 90 distinct cases, 12 of them collinear. Every answer agrees with an independent
     * evaluation in exact rational arithmetic on the decoded coordinates (Cramer's rule for the equidistance
     * equations). This guards against a corrupted copy of the resource.
     */
    @Test
    public void fixtureIsComplete() {
        assertEquals(90, CASES.size());
        assertEquals(12, CASES.stream().filter(CircumcenterCase::collinear).count());
        Set<String> ids = new HashSet<>();
        List<String> failures = new ArrayList<>();
        for (CircumcenterCase c : CASES) {
            assertTrue("Duplicate id " + c.id(), ids.add(c.id()));
            Rational[] centre = exactCentre(c.xy());
            boolean ok = centre == null
                    ? c.collinear() && c.x() == null && c.y() == null
                    : !c.collinear() && centre[0].equals(c.x()) && centre[1].equals(c.y());
            if (!ok) failures.add(c.id());
        }
        assertTrue("Expected answer disagrees with exact arithmetic: " + failures, failures.isEmpty());
    }

    /**
     * {@link Constructions#circumcenter} returns the correctly rounded centre: exact where representable, the even
     * neighbour for the ties, zero where the exact value underflows, and infinite beyond the largest double. For
     * collinear points it throws an {@link IllegalArgumentException}.
     */
    @Test
    public void circumcenterIsCorrectlyRounded() {
        check(c -> {
            double[] p = c.xy();
            if (c.collinear()) {
                try {
                    double[] xy = Constructions.circumcenter(p[0], p[1], p[2], p[3], p[4], p[5]);
                    return "expected an exception for collinear points, but got (" + xy[0] + ", " + xy[1] + ")";
                } catch (IllegalArgumentException expected) {
                    return null;
                }
            }
            return centreError("circumcenter", Constructions.circumcenter(p[0], p[1], p[2], p[3], p[4], p[5]), c);
        });
    }

    /**
     * The six orders of each triangle give bitwise identical centres: since the result is the correctly rounded
     * exact centre, it cannot depend on the order of the points.
     */
    @Test
    public void orderDoesNotMatter() {
        Map<String, List<CircumcenterCase>> groups = CASES.stream().filter(c -> !c.collinear())
                .collect(Collectors.groupingBy(c -> c.id().substring(0, c.id().lastIndexOf('_')),
                        LinkedHashMap::new, Collectors.toList()));
        assertEquals(13, groups.size());
        List<String> failures = new ArrayList<>();
        for (List<CircumcenterCase> group : groups.values()) {
            assertEquals(6, group.size());
            Set<String> results = new HashSet<>();
            for (CircumcenterCase c : group) {
                double[] p = c.xy();
                double[] xy = Constructions.circumcenter(p[0], p[1], p[2], p[3], p[4], p[5]);
                results.add(Double.doubleToRawLongBits(xy[0]) + "," + Double.doubleToRawLongBits(xy[1]));
            }
            if (results.size() != 1) failures.add(group.get(0).id() + " and its other orders differ: " + results);
        }
        assertTrue(failures.size() + " failures:\n" + String.join("\n", failures), failures.isEmpty());
    }

    /**
     * The first stage, a double-word enclosure: each coordinate is NaN (undecided) or correctly rounded.
     */
    @Test
    public void doubleWordStage() {
        check(c -> {
            if (c.collinear()) return null;
            double[] p = c.xy();
            double[] xy = Stages.circumcenterDoubleWord(p[0], p[1], p[2], p[3], p[4], p[5]);
            String x = Double.isNaN(xy[0]) ? null : roundedError("double-word X", xy[0], c.x());
            String y = Double.isNaN(xy[1]) ? null : roundedError("double-word Y", xy[1], c.y());
            return x == null ? y : y == null ? x : x + "; " + y;
        });
    }

    /**
     * The exact stage, with {@code BigInteger} arithmetic: always correctly rounded.
     */
    @Test
    public void exactStage() {
        check(c -> {
            if (c.collinear()) return null;
            double[] p = c.xy();
            return centreError("exact", new double[]{
                    Stages.circumcenterExactly(false, p[0], p[1], p[2], p[3], p[4], p[5]),
                    Stages.circumcenterExactly(true, p[0], p[1], p[2], p[3], p[4], p[5])}, c);
        });
    }

    // ---------------------------------------------------------------------------------------------------------

    private static void check(Function<CircumcenterCase, String> test) {
        List<String> failures = new ArrayList<>();
        for (CircumcenterCase c : CASES) {
            try {
                String error = test.apply(c);
                if (error != null) failures.add(c.id() + ": " + error);
            } catch (RuntimeException e) {
                failures.add(c.id() + ": " + e);
            }
        }
        assertTrue(failures.size() + " failures:\n" + String.join("\n", failures), failures.isEmpty());
    }

    private static String roundedError(String what, double r, Rational exact) {
        String error = CgaDatasets.roundingError(r, exact);
        return error == null ? null : what + " = " + r + " for exact " + exact + " " + error;
    }

    private static String centreError(String what, double[] xy, CircumcenterCase c) {
        String x = roundedError(what + " X", xy[0], c.x());
        String y = roundedError(what + " Y", xy[1], c.y());
        return x == null ? y : y == null ? x : x + "; " + y;
    }

    // the exact centre, relative to A by Cramer's rule; null if the points are collinear
    private static Rational[] exactCentre(double[] p) {
        Rational ax = Rational.of(p[0]), ay = Rational.of(p[1]);
        Rational bx = Rational.of(p[2]).subtract(ax), by = Rational.of(p[3]).subtract(ay);
        Rational cx = Rational.of(p[4]).subtract(ax), cy = Rational.of(p[5]).subtract(ay);
        Rational d = bx.multiply(cy).subtract(by.multiply(cx));
        if (d.signum() == 0) return null;
        Rational b2 = bx.multiply(bx).add(by.multiply(by)), c2 = cx.multiply(cx).add(cy.multiply(cy));
        Rational twoD = d.multiply(Rational.of(2));
        return new Rational[]{
                ax.add(cy.multiply(b2).subtract(by.multiply(c2)).divide(twoD)),
                ay.add(bx.multiply(c2).subtract(cx.multiply(b2)).divide(twoD))};
    }
}
