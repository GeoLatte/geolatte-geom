package org.geolatte.geom.cga.geographic.exact;

import org.geolatte.geom.SegmentIntersection;
import org.geolatte.geom.cga.geographic.NVector;
import org.junit.Test;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.SplittableRandom;

import static org.geolatte.geom.cga.geographic.exact.SnapBoundTest.*;
import static org.junit.Assert.*;

/**
 * Checks the fixed grids of {@code docs/geographic-fixed-grid.md}: the rounding to nodes (&sect;2), Theorem 1 on the
 * covering radius r_G, and the radii derived from it (&sect;3), with reference values computed with BigDecimal (70
 * digits). Theorem 1 is checked on random positions and on constructed worst cases: cell corners at the equator,
 * near &plusmn;180 and near the poles, longitudes close to the halves between nodes, and crossing points of edges.
 *
 * <p>The number of samples per set and grid is 300; run with {@code -Dfixedgrid.samples=20000} for a longer run.</p>
 */
public class FixedLonLatGridTest {

    private static final int N = Integer.getInteger("fixedgrid.samples", 300);
    private static final long SEED = Long.getLong("fixedgrid.seed", 11);

    // the cell sizes of the table in section 3 of the note, and two that are not powers of ten
    private static final String[] SIZES = {"1e-10", "1e-9", "1e-8", "1e-7", "1e-6", "1e-5", "1e-3", "1", "0.25", "5e-6"};
    // r_G for the sizes of the table, to five digits
    private static final double[] TABLE = {1.2411e-12, 1.2348e-11, 1.2342e-10, 1.2341e-9, 1.2341e-8, 1.2341e-7,
            1.2341e-5, 1.2341e-2};

    private static final BigDecimal E_V = new BigDecimal("4.9166e-16");
    private static final BigDecimal HALF = new BigDecimal("0.5");

    // ------------------------------------------------------------------------------------------------------------
    // cell sizes and rounding
    // ------------------------------------------------------------------------------------------------------------

    @Test
    public void cellSizes() {
        for (String s : new String[]{"1e-10", "1", "0.25", "5e-6", "0.3", "0.4", "1e-7", "0.0000001000", "2.5e-9"}) {
            assertEquals(0, FixedLonLatGrid.of(new BigDecimal(s)).cellSize().compareTo(new BigDecimal(s)));
        }
        for (String s : new String[]{"0.7", "0.8", "7e-8", "1e-11", "9e-11", "2", "1.5", "0", "-1e-7"}) {
            try {
                FixedLonLatGrid.of(new BigDecimal(s));
                fail("accepted " + s);
            } catch (IllegalArgumentException expected) {
                // D3
            }
        }
        assertEquals(grid("1e-7"), grid("0.00000010"));
        assertEquals(grid("1e-7").hashCode(), grid("0.00000010").hashCode());
        assertNotEquals(grid("1e-7"), grid("1e-6"));
        assertEquals("FixedLonLatGrid[0.0000001]", grid("1e-7").toString());
    }

    @Test
    public void rounding() {
        FixedLonLatGrid g = grid("0.25");
        // halves round up
        assertNode(g, 0.125, 0.125, 0.25, 0.25);
        assertNode(g, -0.125, -0.125, 0, 0);
        assertNode(g, -0.375, -0.375, -0.25, -0.25);
        assertNode(g, 0.124, 0.126, 0, 0.25);
        // the antimeridian: -180 is not a node
        assertNode(g, 179.875, 0, 180, 0);
        assertNode(g, -179.875, 0, -179.75, 0);
        assertNode(g, -179.9, 10, 180, 10);
        assertNode(g, -180, 10, 180, 10);
        assertNode(g, 180, 10, 180, 10);
        // longitudes beyond the range are reduced exactly
        assertNode(g, 190, 0, -170, 0);
        assertNode(g, 540, 0, 180, 0);
        assertNode(g, -540, 0, 180, 0);
        assertNode(g, 359.9, 0, 0, 0);
        assertNode(g, -720.125, 5, 0, 5);
        // the poles have longitude 0 (D5)
        assertNode(g, 37, 89.875, 0, 90);
        assertNode(g, -37, -89.9, 0, -90);
        assertNode(g, -37, -89.875, -37, -89.75);
        assertNode(g, 37, 89.874, 37, 89.75);
        assertNode(g, 180, 90, 0, 90);
        // a decimal grid
        FixedLonLatGrid h = grid("1e-7");
        assertNode(h, 4.123456749, 51.200000051, 4.1234567, 51.2000001);
        assertNode(h, -4.12345675000001, -51.20000004999999, -4.1234568, -51.2);
        assertNode(h, -179.999999949, 0, -179.9999999, 0);
        assertNode(h, -179.99999996, 0, 180, 0);
        try {
            g.node(Double.NaN, 0);
            fail();
        } catch (IllegalArgumentException expected) {
            // the longitude must be finite
        }
        try {
            g.node(0, 90.1);
            fail();
        } catch (IllegalArgumentException expected) {
            // the latitude must be in range
        }
    }

    /**
     * The rounding is exact: values next to the halves between nodes round as their exact decimal values do.
     */
    @Test
    public void roundingIsExact() {
        SplittableRandom rnd = new SplittableRandom(SEED);
        for (String s : SIZES) {
            FixedLonLatGrid g = grid(s);
            BigDecimal size = new BigDecimal(s);
            long kMax = BigDecimal.valueOf(180).divide(size).longValueExact();
            long jMax = kMax / 2;
            for (int i = 0; i < N; i++) {
                long k = rnd.nextLong(-kMax, kMax), j = rnd.nextLong(-jMax, jMax);
                double lon = size.multiply(BigDecimal.valueOf(k).add(HALF)).doubleValue();
                double lat = size.multiply(BigDecimal.valueOf(j).add(HALF)).doubleValue();
                for (int step = -3; step <= 3; step++) {
                    double lo = shift(lon, step), la = shift(lat, -step);
                    if (Math.abs(la) > 90) continue;
                    NVector q = g.node(lo, la);
                    double expectedLat = index(la, size).multiply(size).doubleValue() + 0.0;
                    double expectedLon = Math.abs(expectedLat) == 90 ? 0
                            : index(Math.IEEEremainder(lo, 360), size).multiply(size).doubleValue() + 0.0;
                    if (expectedLon == -180) expectedLon = 180;
                    String at = s + ": " + lo + ", " + la;
                    assertEquals(at, 0, Double.compare(expectedLon, q.getLon()));
                    assertEquals(at, 0, Double.compare(expectedLat, q.getLat()));
                }
            }
        }
    }

    @Test
    public void nodes() {
        FixedLonLatGrid g = grid("0.25");
        NVector q = g.node(12.3, 45.6);
        assertTrue(g.isNode(q));
        assertSame(q, g.snap(q));
        assertEquals(q, g.node(q.getLon(), q.getLat()));
        // the same positions as nodes, but not represented as nodes
        for (NVector p : new NVector[]{NVector.of(-180, 10), NVector.of(37, 90), NVector.of(-0.0, 10),
                NVector.of(10, -0.0), NVector.of(370, 10), NVector.of(10.25, 10)}) {
            boolean node = p.getLon() == 10.25;
            assertEquals(p.toString(), node, g.isNode(p));
            NVector r = g.snap(p);
            assertTrue(g.isNode(r));
            assertTrue(EllipsoidPredicates.samePosition(p, r));
            assertEquals(node, r == p);
        }
        assertEquals(180, g.snap(NVector.of(-180, 10)).getLon(), 0);
        assertEquals(0, Double.compare(0.0, g.snap(NVector.of(37, 90)).getLon()));
        assertEquals(0, Double.compare(0.0, g.snap(NVector.of(-0.0, 10)).getLon()));
        assertEquals(0, Double.compare(0.0, g.snap(NVector.of(10, -0.0)).getLat()));
        // a constructed vector is not a node, even at a node's position
        NVector c = new NVector(1, 0, 0);
        assertFalse(g.isNode(c));
        NVector r = g.snap(c);
        assertEquals(0, Double.compare(0.0, r.getLon()));
        assertEquals(0, Double.compare(0.0, r.getLat()));
        assertEquals(0, g.snap(new NVector(0, 0, -0.5)).getLon(), 0);
        assertEquals(-90, g.snap(new NVector(0, 0, -0.5)).getLat(), 0);
    }

    /**
     * The node of a crossing point depends only on the point: here the same point as the crossing of different
     * edges along one meridian, which lie in one plane, and in either order.
     */
    @Test
    public void junctionNodes() {
        SplittableRandom rnd = new SplittableRandom(SEED + 1);
        for (String s : SIZES) {
            FixedLonLatGrid g = grid(s);
            for (int i = 0; i < N / 10; i++) {
                double lon = rnd.nextDouble(-180, 180), lat = rnd.nextDouble(-80, 80);
                double h = rnd.nextDouble(1e-3, 1);
                NVector c = NVector.of(lon - h, lat - h * rnd.nextDouble(0.2, 2));
                NVector d = NVector.of(lon + h, lat + h * rnd.nextDouble(0.2, 2));
                NVector reference = null;
                for (int k = 0; k < 4; k++) {
                    NVector a = NVector.of(lon, lat - rnd.nextDouble(2, 5)), b = NVector.of(lon, lat + rnd.nextDouble(2, 5));
                    if (EllipsoidPredicates.edgeIntersection(a, b, c, d) != SegmentIntersection.CROSSING) continue;
                    NVector q = k % 2 == 0 ? g.snap(EllipsoidConstructions.crossing(a, b, c, d))
                            : g.snap(EllipsoidConstructions.crossing(d, c, b, a));
                    if (reference == null) reference = q;
                    assertEquals(reference, q);
                }
            }
        }
    }

    // ------------------------------------------------------------------------------------------------------------
    // radii
    // ------------------------------------------------------------------------------------------------------------

    @Test
    public void radii() {
        for (int i = 0; i < SIZES.length; i++) {
            FixedLonLatGrid g = grid(SIZES[i]);
            BigDecimal rG = coveringRadius(new BigDecimal(SIZES[i]));
            String at = SIZES[i];
            if (i < TABLE.length) assertEquals(at, TABLE[i], rG.doubleValue(), 5e-5 * TABLE[i]);
            BigDecimal rC = asinSqrt(g.sin2Covering()), rho = asinSqrt(g.sin2Rho());
            BigDecimal deviation = asinSqrt(g.sin2Deviation()), separation = asinSqrt(g.sin2Separation());
            // the covering radius, and the radius snap checks
            assertTrue(at, bd(g.coveringRadius()).compareTo(rG) >= 0);
            assertTrue(at, g.coveringRadius() < rG.doubleValue() * (1 + 1.1e-4));
            assertTrue(at, rC.compareTo(rG) >= 0);
            // rho covers the node of a crossing point and of a bisector point, with the separation to spare
            BigDecimal spare = rho.subtract(rC).subtract(bd(EllipsoidConstructions.BISECTOR_ERROR));
            assertTrue(at, bd(EllipsoidConstructions.BISECTOR_ERROR).compareTo(bd(EllipsoidConstructions.CROSSING_ERROR)) >= 0);
            assertTrue(at, spare.signum() > 0);
            assertTrue(at, separation.compareTo(spare) <= 0);
            assertTrue(at, separation.doubleValue() > 0.99 * spare.doubleValue());
            assertTrue(at, rho.compareTo(rG.multiply(new BigDecimal("1.001"))) >= 0);
            assertTrue(at, rho.doubleValue() < rG.doubleValue() * 1.0012);
            // the deviation bound is at least kappa rho
            assertTrue(at, deviation.compareTo(rho.multiply(new BigDecimal("1.1"))) >= 0);
            assertTrue(at, deviation.doubleValue() < rho.doubleValue() * 1.1 * (1 + 1e-5));
            // the upper bounds for filters
            assertTrue(at, bd(g.rho()).compareTo(rho) >= 0);
            assertTrue(at, bd(g.deviation()).compareTo(deviation) >= 0);
            assertTrue(at, g.rho() < rho.doubleValue() * (1 + 1e-4));
        }
    }

    // ------------------------------------------------------------------------------------------------------------
    // Theorem 1
    // ------------------------------------------------------------------------------------------------------------

    /**
     * Theorem 1: the node of a position lies within r_G of it, for input vertices and for constructed vectors. At
     * the cell corners near the equator, the distance comes close to r_G.
     */
    @Test
    public void theorem1() {
        SplittableRandom rnd = new SplittableRandom(SEED + 2);
        for (String s : SIZES) {
            FixedLonLatGrid g = grid(s);
            BigDecimal size = new BigDecimal(s);
            double gd = size.doubleValue();
            BigDecimal rG = coveringRadius(size);
            BigDecimal sin2RG = sin(rG).pow(2);
            long kMax = BigDecimal.valueOf(180).divide(size).longValueExact();
            Max all = new Max(s + ": angle(p, snap(p)) / r_G");
            Max corners = new Max(s + ": at equatorial corners");
            for (int set = 0; set < 7; set++) {
                for (int i = 0; i < N; i++) {
                    boolean vertex = i % 2 == 0;
                    double lon, lat;
                    long k = rnd.nextLong(-kMax, kMax);
                    double corner = size.multiply(BigDecimal.valueOf(k).add(HALF)).doubleValue();
                    switch (set) {
                        case 0:   // random positions
                            lon = rnd.nextDouble(-180, 180);
                            lat = Math.toDegrees(Math.asin(rnd.nextDouble(-1, 1)));
                            break;
                        case 1:   // cell corners at the equator, the worst case
                            lon = shift(corner, rnd.nextInt(-3, 4));
                            lat = shift(rnd.nextBoolean() ? gd / 2 : -gd / 2, rnd.nextInt(-3, 4));
                            break;
                        case 2:   // cell corners next to the antimeridian
                            lon = shift(rnd.nextBoolean() ? 180 - gd / 2 : -180 + gd / 2, rnd.nextInt(-3, 4));
                            lat = shift(rnd.nextBoolean() ? gd / 2 : -gd / 2, rnd.nextInt(-3, 4));
                            break;
                        case 3:   // cell corners next to the poles
                            lon = corner;
                            lat = shift(rnd.nextBoolean() ? 90 - gd / 2 : -90 + gd / 2, rnd.nextInt(-3, 4));
                            break;
                        case 4:   // longitudes next to a half, so that toLatLon can land on either side
                            lon = shift(corner, rnd.nextInt(-8, 9));
                            lat = rnd.nextDouble(-60, 60);
                            break;
                        case 5:   // latitudes next to a half
                            lon = rnd.nextDouble(-180, 180);
                            long j = rnd.nextLong(-kMax / 2, kMax / 2);
                            lat = shift(size.multiply(BigDecimal.valueOf(j).add(HALF)).doubleValue(), rnd.nextInt(-8, 9));
                            break;
                        default:  // crossing points of edges
                            vertex = false;
                            lon = rnd.nextDouble(-180, 180);
                            lat = rnd.nextDouble(-80, 80);
                            break;
                    }
                    if (Math.abs(lat) > 90) lat = Math.copySign(90, lat);
                    NVector p;
                    if (set == 6) {
                        p = crossing(lon, lat, rnd);
                        if (p == null) continue;
                    } else {
                        p = vertex ? NVector.of(lon, lat) : constructed(lon, lat, rnd.nextInt(-1, 2));
                    }
                    String at = (vertex ? "vertex " : "vector ") + p;
                    NVector q = g.snap(p);
                    assertTrue(at, g.isNode(q));
                    assertTrue(at, q.getLon() > -180 && q.getLon() <= 180);
                    if (Math.abs(q.getLat()) == 90) assertEquals(at, 0, Double.compare(0.0, q.getLon()));
                    BigDecimal sin2 = SnapBoundTest.sin2(bd(p), bd(q));
                    // sin2 flags an angle of a quarter turn or more with a value above 1
                    assertTrue(at + " -> " + q, sin2.compareTo(sin2RG) <= 0);
                    double ratio = angle(sin2) / rG.doubleValue();
                    all.add(ratio);
                    if (set == 1) corners.add(ratio);
                }
            }
            assertTrue(all.toString(), all.max <= 1);
            // the bound is nearly reached
            assertTrue(corners.toString(), corners.max > 0.99);
        }
    }

    // ------------------------------------------------------------------------------------------------------------

    private static FixedLonLatGrid grid(String size) {
        return FixedLonLatGrid.of(new BigDecimal(size));
    }

    private static void assertNode(FixedLonLatGrid g, double lon, double lat, double expectedLon, double expectedLat) {
        NVector q = g.node(lon, lat);
        String at = g + ": " + lon + ", " + lat + " -> " + q;
        // compare the doubles, with 0 and -0 distinct
        assertEquals(at, 0, Double.compare(expectedLon + 0.0, q.getLon()));
        assertEquals(at, 0, Double.compare(expectedLat + 0.0, q.getLat()));
        assertTrue(at, g.isNode(q));
    }

    // floor(v / g + 1/2), exactly
    private static BigDecimal index(double v, BigDecimal g) {
        BigDecimal two = BigDecimal.valueOf(2);
        return bd(v).multiply(two).add(g).divide(g.multiply(two), 0, RoundingMode.FLOOR);
    }

    // the double n steps up (or down, for negative n) from v
    private static double shift(double v, int n) {
        for (; n > 0; n--) v = Math.nextUp(v);
        for (; n < 0; n++) v = Math.nextDown(v);
        return v;
    }

    // a vector of doubles in the direction of (lon, lat), scaled by 2^scale; it carries no longitude and latitude
    private static NVector constructed(double lon, double lat, int scale) {
        double l = Math.toRadians(lon), f = Math.toRadians(lat);
        double x = Math.cos(f) * Math.cos(l), y = Math.cos(f) * Math.sin(l), z = Math.sin(f);
        return new NVector(Math.scalb(x, scale), Math.scalb(y, scale), Math.scalb(z, scale));
    }

    // the crossing point of two random edges that cross near (lon, lat), as computed for a junction; null if they
    // do not cross
    private static NVector crossing(double lon, double lat, SplittableRandom rnd) {
        double s1 = rnd.nextDouble(1e-3, 1), t1 = rnd.nextDouble(1e-3, 1);
        double s2 = rnd.nextDouble(1e-3, 1), t2 = rnd.nextDouble(1e-3, 1);
        NVector a = NVector.of(lon - s1, lat - t1), b = NVector.of(lon + s1, lat + t1);
        NVector c = NVector.of(lon - s2, lat + t2), d = NVector.of(lon + s2, lat - t2);
        if (EllipsoidPredicates.edgeIntersection(a, b, c, d) != SegmentIntersection.CROSSING) return null;
        return EllipsoidConstructions.crossing(a, b, c, d);
    }

    // r_G = 2 asin(sqrt(A^2 + B^2) / 2) + 2 e_V, A = B = (g/2 + 8.5 2^-45) pi / 180
    static BigDecimal coveringRadius(BigDecimal size) {
        BigDecimal a = size.divide(BigDecimal.valueOf(2)).add(bd(8.5 * 0x1p-45)).multiply(PI)
                .divide(BigDecimal.valueOf(180), MC);
        BigDecimal half = a.multiply(BigDecimal.valueOf(2).sqrt(MC), MC).divide(BigDecimal.valueOf(2), MC);
        return asin(half).multiply(BigDecimal.valueOf(2)).add(E_V.multiply(BigDecimal.valueOf(2)));
    }

    private static BigDecimal asinSqrt(double sin2) {
        return asin(bd(sin2).sqrt(MC));
    }

    // asin for 0 <= x < 1
    private static BigDecimal asin(BigDecimal x) {
        BigDecimal c = BigDecimal.ONE.subtract(x.multiply(x, MC)).sqrt(MC);
        return atan(x.divide(c, MC));
    }

    private static final class Max {
        final String name;
        double max = 0;

        Max(String name) {
            this.name = name;
        }

        void add(double v) {
            max = Math.max(max, v);
        }

        @Override
        public String toString() {
            return name + ": max " + max;
        }
    }
}
