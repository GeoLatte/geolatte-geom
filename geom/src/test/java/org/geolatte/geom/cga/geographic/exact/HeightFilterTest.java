package org.geolatte.geom.cga.geographic.exact;

import org.geolatte.geom.cga.geographic.NVector;
import org.junit.Test;

import java.math.BigDecimal;
import java.util.Random;

import static org.junit.Assert.*;

/**
 * Checks the floating point filter of heights above the plane of an edge against exact rational arithmetic: its
 * bounds enclose the sine of the height, its decisions agree with the exact sign, and the chord test with the
 * 300-digit reference of {@link SnapPredicatesTest}.
 */
public class HeightFilterTest {

    private static final int RUNS = Integer.getInteger("heightfilter.runs", 4000);

    // the exact components
    private static BigDecimal[] v(NVector p) {
        BigDecimal r = new BigDecimal(p.getR());
        return new BigDecimal[]{r.multiply(new BigDecimal(p.getC())), r.multiply(new BigDecimal(p.getS())),
                new BigDecimal(p.getZ())};
    }

    private static BigDecimal dot(BigDecimal[] u, BigDecimal[] w) {
        return u[0].multiply(w[0]).add(u[1].multiply(w[1])).add(u[2].multiply(w[2]));
    }

    private static BigDecimal[] cross(BigDecimal[] u, BigDecimal[] w) {
        return new BigDecimal[]{
                u[1].multiply(w[2]).subtract(u[2].multiply(w[1])),
                u[2].multiply(w[0]).subtract(u[0].multiply(w[2])),
                u[0].multiply(w[1]).subtract(u[1].multiply(w[0]))};
    }

    // the sign of sin^2 h - s^2 for the exact sin^2 h = (x.n)^2 / (|x|^2 |n|^2), exactly
    private static int exactSign(NVector a, NVector d, NVector x, double s) {
        BigDecimal bs = new BigDecimal(s);
        return exactSign2(a, d, x, bs.multiply(bs));
    }

    // the sign of sin^2 h - sin2, exactly
    private static int exactSign2(NVector a, NVector d, NVector x, BigDecimal sin2) {
        BigDecimal[] n = cross(v(a), v(d)), xv = v(x);
        BigDecimal g = dot(xv, n);
        return Integer.signum(g.multiply(g).compareTo(sin2.multiply(dot(xv, xv)).multiply(dot(n, n))));
    }

    // the exact sine of the height, rounded to a double
    private static double exactSine(NVector a, NVector d, NVector x) {
        BigDecimal[] n = cross(v(a), v(d)), xv = v(x);
        BigDecimal g = dot(xv, n);
        java.math.MathContext mc = new java.math.MathContext(40);
        return g.multiply(g).divide(dot(xv, xv).multiply(dot(n, n)), mc).sqrt(mc).doubleValue();
    }

    // the width the filter is meant to achieve, as a bound on the sine of the height: about 10^-15, plus the relative
    // slack of 2^-45 of each of its steps
    private static double width(double sine) {
        return 2e-15 + 0x1p-40 * sine;
    }

    private static double[] unit(NVector p) {
        double x = p.getX(), y = p.getY(), z = p.getZ(), r = Math.sqrt(x * x + y * y + z * z);
        return new double[]{x / r, y / r, z / r};
    }

    private static double[] cross(double[] a, double[] b) {
        return new double[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    private static double[] normalize(double[] a) {
        double r = Math.sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2]);
        return new double[]{a[0] / r, a[1] / r, a[2] / r};
    }

    private static NVector position(double[] u) {
        return NVector.of(Math.toDegrees(Math.atan2(u[1], u[0])),
                Math.toDegrees(Math.atan2(u[2], Math.hypot(u[0], u[1]))));
    }

    // a random position, and one at the angle length from it
    private static NVector[] edge(Random random, double length) {
        NVector a = NVector.of(-180 + 360 * random.nextDouble(),
                Math.toDegrees(Math.asin(2 * random.nextDouble() - 1)));
        double[] u = unit(a), w = normalize(cross(u, normalize(new double[]{random.nextGaussian(),
                random.nextGaussian(), random.nextGaussian()})));
        double c = Math.cos(length), s = Math.sin(length);
        return new NVector[]{a, position(new double[]{c * u[0] + s * w[0], c * u[1] + s * w[1], c * u[2] + s * w[2]})};
    }

    // the position at the angle t along the edge from a, and the height h above its plane
    private static NVector near(NVector a, NVector d, double t, double h) {
        double[] n = normalize(cross(unit(a), unit(d))), u = unit(a), w = cross(n, u);
        double ch = Math.cos(h), sh = Math.sin(h), ct = Math.cos(t), st = Math.sin(t);
        return position(new double[]{ch * (ct * u[0] + st * w[0]) + sh * n[0],
                ch * (ct * u[1] + st * w[1]) + sh * n[1], ch * (ct * u[2] + st * w[2]) + sh * n[2]});
    }

    private static double angle(NVector a, NVector d) {
        double[] u = unit(a), w = unit(d), c = cross(u, w);
        return Math.atan2(Math.sqrt(c[0] * c[0] + c[1] * c[1] + c[2] * c[2]), u[0] * w[0] + u[1] * w[1] + u[2] * w[2]);
    }

    // ---------------------------------------------------------------------------------------------------------

    /**
     * Edges from 10<sup>&minus;12</sup> rad to nearly a half turn, and positions from on the plane to far from it:
     * the bounds enclose the exact sine of the height, and are tight where the normal is accurate.
     */
    @Test
    public void boundsEncloseTheHeight() {
        Random random = new Random(1);
        int tight = 0, all = 0;
        for (int k = 0; k < RUNS; k++) {
            double length = k % 10 == 9 ? Math.PI - Math.pow(10, -1 - 6 * random.nextDouble())
                    : Math.pow(10, -12 * random.nextDouble());
            NVector[] e = edge(random, length);
            NVector a = e[0], d = e[1];
            if (EllipsoidPredicates.samePosition(a, d) || EllipsoidPredicates.antipodal(a, d)) continue;
            HeightFilter filter = HeightFilter.of(a, d);
            assertNotNull(filter);
            double h = random.nextInt(4) == 0 ? 0
                    : (random.nextBoolean() ? 1 : -1) * Math.pow(10, -16 * random.nextDouble());
            NVector x = near(a, d, angle(a, d) * (2 * random.nextDouble() - 0.5), h);
            double lower = filter.lower(x), upper = filter.upper(x);
            String at = "k=" + k + " a=" + a + " d=" + d + " x=" + x;
            assertTrue(at + " lower " + lower, exactSign(a, d, x, lower) >= 0);
            assertTrue(at + " upper " + upper, Double.isInfinite(upper) || exactSign(a, d, x, upper) <= 0);
            all++;
            if (upper - lower <= width(upper)) tight++;
        }
        assertTrue(tight + " of " + all, tight == all);
    }

    /**
     * Thresholds close to the height: where the filter decides, it agrees with the exact comparison.
     */
    @Test
    public void decisionsAgreeWithTheExactSign() {
        Random random = new Random(2);
        int decided = 0;
        for (int k = 0; k < RUNS; k++) {
            NVector[] e = edge(random, Math.pow(10, -10 * random.nextDouble()));
            NVector a = e[0], d = e[1];
            if (EllipsoidPredicates.samePosition(a, d)) continue;
            double h = Math.pow(10, -4 - 12 * random.nextDouble());
            NVector x = near(a, d, angle(a, d) * random.nextDouble(), random.nextBoolean() ? h : -h);
            double r = h * (1 + Math.pow(10, -2 - 12 * random.nextDouble()) * (random.nextBoolean() ? 1 : -1));
            double sin2 = Math.sin(r) * Math.sin(r);
            int f = HeightFilter.of(a, d).compare(x, HeightFilter.sqrtLo(sin2), HeightFilter.sqrtHi(sin2));
            int exact = exactSign2(a, d, x, new BigDecimal(sin2));
            int predicate = SnapPredicates.compareHeight(a, d, x, sin2);
            String at = "k=" + k + " a=" + a + " d=" + d + " x=" + x + " sin2=" + sin2;
            if (f != 0) {
                decided++;
                assertEquals(at, exact, f);
            } else {
                // undecided only within the width of the filter
                double sine = exactSine(a, d, x);
                assertTrue(at + " sine " + sine, Math.abs(Math.sqrt(sin2) - sine) <= width(sine));
            }
            assertEquals(at, exact, predicate);
        }
        assertTrue(decided + " of " + RUNS, decided > RUNS / 4);
    }

    /**
     * Positions exactly on the plane: on the meridian of a meridian edge, and on the equator. The lower bound is 0,
     * so the filter never decides that they lie above it.
     */
    @Test
    public void positionsOnThePlane() {
        Random random = new Random(3);
        for (int k = 0; k < 200; k++) {
            double lon = -180 + 360 * random.nextDouble();
            NVector a = NVector.of(lon, -80 + 70 * random.nextDouble()), d = NVector.of(lon, 10 * random.nextDouble());
            NVector x = NVector.of(lon, -89 + 178 * random.nextDouble());
            assertEquals(0, HeightFilter.of(a, d).lower(x), 0);
            assertEquals(1, HeightFilter.of(a, d).compare(NVector.of(lon + 1e-9, 0), 0, Double.MIN_VALUE));
            NVector b = NVector.of(lon, 0), c = NVector.of(lon + 1e-7 + random.nextDouble(), 0);
            assertEquals(0, HeightFilter.of(b, c).lower(NVector.of(-180 + 360 * random.nextDouble(), 0)), 0);
            assertEquals(-1, SnapPredicates.compareHeight(b, c, NVector.of(lon + 3, 0), 1e-30));
            assertEquals(0, SnapPredicates.compareHeight(b, c, NVector.of(lon + 3, 0), 0));
        }
        // components with products below 2^-968 have no exact errors, and give no filter
        NVector tiny = NVector.of(1e-300, 10);
        assertFalse(tiny.hasErrors());
        assertNull(HeightFilter.of(tiny, NVector.of(5, 5)));
        assertEquals(1, SnapPredicates.compareHeight(tiny, NVector.of(5, 5), NVector.of(3, 40), 0.01));
    }

    // compareDistance in exact rational arithmetic
    private static int exactDistance(NVector x, NVector y, double sin2) {
        BigDecimal[] xv = v(x), yv = v(y), c = cross(xv, yv);
        int sd = dot(xv, yv).signum();
        if (sd < 0) return 1;
        if (sd == 0) return sin2 == 1 ? 0 : 1;
        return Integer.signum(dot(c, c).compareTo(new BigDecimal(sin2).multiply(dot(xv, xv)).multiply(dot(yv, yv))));
    }

    /**
     * Angles between positions from 10<sup>&minus;12</sup> rad to nearly a half turn, against thresholds close to
     * them: the filter of compareDistance agrees with the exact comparison, and decides all but the closest.
     */
    @Test
    public void distances() {
        Random random = new Random(5);
        int decided = 0;
        for (int k = 0; k < RUNS; k++) {
            double angle = k % 10 == 9 ? Math.PI - Math.pow(10, -1 - 6 * random.nextDouble())
                    : Math.pow(10, -12 * random.nextDouble());
            NVector[] e = edge(random, angle);
            NVector x = e[0], y = e[1];
            double r = Math.min(Math.PI / 2, angle * (1 + Math.pow(10, -2 - 12 * random.nextDouble())
                    * (random.nextBoolean() ? 1 : -1)));
            double sin2 = Math.min(1, Math.sin(r) * Math.sin(r));
            int exact = exactDistance(x, y, sin2);
            int f = HeightFilter.compareDistance(x, y, HeightFilter.sqrtLo(sin2), HeightFilter.sqrtHi(sin2));
            String at = "k=" + k + " x=" + x + " y=" + y + " sin2=" + sin2;
            if (f != 0) {
                decided++;
                assertEquals(at, exact, f);
            }
            assertEquals(at, exact, EllipsoidPredicates.compareDistance(x, y, sin2));
        }
        assertTrue(decided + " of " + RUNS, decided > RUNS / 2);
        // the same position, and positions a quarter turn apart
        NVector p = NVector.of(10, 20);
        assertEquals(0, HeightFilter.compareDistance(p, p, 0, Double.MIN_VALUE));
        // the same position has no normal, so the exact stage decides
        assertEquals(0, HeightFilter.compareDistance(p, p, 1e-20, 1.0000001e-20));
        assertEquals(-1, EllipsoidPredicates.compareDistance(p, p, 1e-40));
        assertEquals(0, HeightFilter.compareDistance(NVector.of(0, 0), NVector.of(90, 0), 0.99999, 1.00001));
        assertEquals(0, EllipsoidPredicates.compareDistance(NVector.of(0, 0), NVector.of(90, 0), 1));
        assertEquals(1, EllipsoidPredicates.compareDistance(NVector.of(0, 0), NVector.of(90, 0), 0.5));
    }

    /**
     * Chords of up to 80 degrees whose ends lie near the band of a fixed grid: the chord test agrees with the
     * reference, also where its floating point bound decides.
     */
    @Test
    public void chordsOnTheScaleOfAGrid() {
        Random random = new Random(4);
        int exceeds = 0, runs = RUNS / 4;
        for (int k = 0; k < runs; k++) {
            double rho = Math.pow(10, -6 - 6 * random.nextDouble());
            double len = Math.toRadians(1 + 88 * random.nextDouble());
            NVector[] e = edge(random, len);
            NVector a = e[0], d = e[1];
            double tb = len * 0.2 * random.nextDouble(), tc = tb + len * 0.8 * random.nextDouble() + 1e-9;
            double hb = rho * (2 * random.nextDouble() - 1), hc = rho * (2 * random.nextDouble() - 1);
            NVector b = near(a, d, tb, hb), c = near(a, d, tc, hc);
            if (EllipsoidPredicates.samePosition(b, c)) continue;
            double peak = Math.max(Math.abs(hb), Math.abs(hc)) / Math.cos((tc - tb) / 2);
            double r = random.nextBoolean() ? peak * (1 + 0.2 * (2 * random.nextDouble() - 1))
                    : Math.max(Math.abs(hb), Math.abs(hc)) * (1 + 1e-6 * (2 * random.nextDouble() - 1));
            double sin2 = Math.sin(r) * Math.sin(r);
            boolean expected = SnapPredicatesTest.refChordExceeds(a, d, b, c, sin2);
            if (expected) exceeds++;
            assertEquals("k=" + k + " a=" + a + " d=" + d + " b=" + b + " c=" + c + " sin2=" + sin2, expected,
                    SnapPredicates.chordExceeds(a, d, b, c, sin2));
        }
        assertTrue(exceeds > runs / 10 && exceeds < runs * 9 / 10);
    }
}
