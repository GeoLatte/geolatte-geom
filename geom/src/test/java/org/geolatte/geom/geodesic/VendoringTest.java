package org.geolatte.geom.geodesic;

import org.junit.Test;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;
import java.util.concurrent.*;

import static org.junit.Assert.*;

/**
 * Tests of the changes made to the vendored GeographicLib (see the package documentation): the explicit conversion
 * constants, {@link GeoMath#hypot}, and the reuse of temporary objects per thread.
 */
public class VendoringTest {

    private static final BigDecimal PI = new BigDecimal(
            "3.14159265358979323846264338327950288419716939937510582097494459230781640628620899863");
    private static final MathContext MC = new MathContext(80);

    @Test
    public void conversionConstantsAreTheNearestDoubles() {
        assertNearest(PI.divide(BigDecimal.valueOf(180), MC), GeoMath.DEGREES_TO_RADIANS);
        assertNearest(BigDecimal.valueOf(180).divide(PI, MC), GeoMath.RADIANS_TO_DEGREES);
    }

    private static void assertNearest(BigDecimal exact, double d) {
        BigDecimal error = new BigDecimal(d).subtract(exact).abs();
        BigDecimal halfUlp = new BigDecimal(Math.ulp(d)).divide(BigDecimal.valueOf(2), MC);
        assertTrue(d + " is not the double nearest to " + exact, error.compareTo(halfUlp) < 0);
    }

    @Test
    public void hypotSpecialCases() {
        assertEquals(5.0, GeoMath.hypot(3, 4), 0);
        assertEquals(0.0, GeoMath.hypot(0, 0), 0);
        assertEquals(0.0, GeoMath.hypot(-0.0, 0), 0);
        // the sum of squares underflows or overflows: same as StrictMath.hypot
        assertEquals(StrictMath.hypot(1e-200, 3e-200), GeoMath.hypot(1e-200, 3e-200), 0);
        assertEquals(StrictMath.hypot(1e200, -3e200), GeoMath.hypot(1e200, -3e200), 0);
        assertEquals(StrictMath.hypot(Double.MIN_VALUE, 0), GeoMath.hypot(Double.MIN_VALUE, 0), 0);
        assertEquals(Double.POSITIVE_INFINITY, GeoMath.hypot(Double.NEGATIVE_INFINITY, Double.NaN), 0);
        assertEquals(Double.POSITIVE_INFINITY, GeoMath.hypot(Double.NaN, Double.POSITIVE_INFINITY), 0);
        assertTrue(Double.isNaN(GeoMath.hypot(Double.NaN, 1)));
    }

    @Test
    public void hypotIsWithinOneAndAHalfUlp() {
        SplittableRandom rnd = new SplittableRandom(11);
        for (int i = 0; i < 100_000; i++) {
            double x = rnd.nextDouble(-1, 1) * Math.scalb(1.0, rnd.nextInt(-520, 500));
            double y = rnd.nextDouble(-1, 1) * Math.scalb(1.0, rnd.nextInt(-520, 500));
            double h = GeoMath.hypot(x, y);
            BigDecimal bx = new BigDecimal(x), by = new BigDecimal(y);
            BigDecimal exact = bx.multiply(bx).add(by.multiply(by)).sqrt(MC);
            BigDecimal error = new BigDecimal(h).subtract(exact).abs();
            assertTrue(x + ", " + y, error.compareTo(new BigDecimal(1.5 * Math.ulp(h))) < 0);
        }
    }

    @Test
    public void inverseReturnsANewResultOnEveryCall() {
        Geodesic g = Geodesic.WGS84;
        GeodesicData first = g.Inverse(10, 20, 30, 40);
        double s12 = first.s12, azi1 = first.azi1, azi2 = first.azi2;
        GeodesicData second = g.Inverse(-50, 60, 70, -80);
        assertNotSame(first, second);
        assertEquals(s12, first.s12, 0);
        assertEquals(azi1, first.azi1, 0);
        assertEquals(azi2, first.azi2, 0);
        // a quantity that is not requested is NaN, also after a call that computed it
        g.Inverse(1, 2, 3, 4, GeodesicMask.ALL);
        assertTrue(Double.isNaN(g.Inverse(1, 2, 3, 4, GeodesicMask.DISTANCE).S12));
    }

    /**
     * The temporary objects are reused per thread. A sequence of calls with different inputs and output masks on one
     * instance gives the same bits as a new instance for every call.
     */
    @Test
    public void reusedTemporariesGiveTheSameResultsAsNewOnes() {
        int[] masks = {GeodesicMask.ALL, GeodesicMask.DISTANCE, GeodesicMask.AZIMUTH,
                GeodesicMask.STANDARD | GeodesicMask.AREA, GeodesicMask.REDUCEDLENGTH | GeodesicMask.GEODESICSCALE,
                GeodesicMask.ALL | GeodesicMask.LONG_UNROLL};
        Geodesic shared = new Geodesic(Constants.WGS84_a, Constants.WGS84_f);
        List<double[]> inputs = inputs(3000);
        for (int i = 0; i < inputs.size(); i++) {
            double[] in = inputs.get(i);
            int mask = masks[i % masks.length];
            Geodesic fresh = new Geodesic(Constants.WGS84_a, Constants.WGS84_f);
            assertSameBits(fresh.Inverse(in[0], in[1], in[2], in[3], mask),
                    shared.Inverse(in[0], in[1], in[2], in[3], mask));
            assertSameBits(fresh.Direct(in[0], in[1], in[4], in[5], mask),
                    shared.Direct(in[0], in[1], in[4], in[5], mask));
        }
    }

    @Test
    public void concurrentUseGivesTheSameResultsAsSequentialUse() throws Exception {
        Geodesic g = Geodesic.WGS84;
        List<double[]> inputs = inputs(20_000);
        List<GeodesicData> expected = new ArrayList<>();
        for (double[] in : inputs) expected.add(g.Inverse(in[0], in[1], in[2], in[3], GeodesicMask.ALL));
        int threads = 8;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            List<Future<?>> futures = new ArrayList<>();
            for (int t = 0; t < threads; t++) {
                int offset = t * 997;
                futures.add(pool.submit(() -> {
                    for (int k = 0; k < inputs.size(); k++) {
                        int i = (k + offset) % inputs.size();
                        double[] in = inputs.get(i);
                        assertSameBits(expected.get(i), g.Inverse(in[0], in[1], in[2], in[3], GeodesicMask.ALL));
                    }
                    return null;
                }));
            }
            for (Future<?> f : futures) f.get(60, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }
    }

    /**
     * Random inputs (lat1, lon1, lat2, lon2, azi1, s12), with special cases mixed in: nearly antipodal points,
     * points at and near the poles, coincident points and points on the equator.
     */
    private static List<double[]> inputs(int n) {
        SplittableRandom rnd = new SplittableRandom(3);
        List<double[]> result = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            double lat1 = rnd.nextDouble(-90, 90), lon1 = rnd.nextDouble(-180, 180);
            double lat2 = rnd.nextDouble(-90, 90), lon2 = rnd.nextDouble(-180, 180);
            switch (i % 6) {
                case 1: lat2 = -lat1 + rnd.nextDouble(-0.5, 0.5); lon2 = lon1 + 180 + rnd.nextDouble(-0.5, 0.5); break;
                case 2: lat1 = 90 - rnd.nextDouble() * 1e-6; lat2 = rnd.nextBoolean() ? -90 : 90; break;
                case 3: lat2 = lat1; lon2 = lon1; break;
                case 4: lat1 = 0; lat2 = 0; break;
                default: break;
            }
            result.add(new double[]{lat1, lon1, lat2, lon2, rnd.nextDouble(-180, 180), rnd.nextDouble(0, 2e7)});
        }
        return result;
    }

    private static void assertSameBits(GeodesicData a, GeodesicData b) {
        double[] x = {a.lat1, a.lon1, a.azi1, a.lat2, a.lon2, a.azi2, a.s12, a.a12, a.m12, a.M12, a.M21, a.S12};
        double[] y = {b.lat1, b.lon1, b.azi1, b.lat2, b.lon2, b.azi2, b.s12, b.a12, b.m12, b.M12, b.M21, b.S12};
        for (int k = 0; k < x.length; k++)
            assertEquals("field " + k, Double.doubleToLongBits(x[k]), Double.doubleToLongBits(y[k]));
    }
}
