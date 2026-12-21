package org.geolatte.geom.cga.geographic.exact;

import org.geolatte.geom.cga.geographic.NVector;
import org.geolatte.geom.geodesic.GeoMath;
import org.junit.BeforeClass;
import org.junit.Test;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

import static org.junit.Assert.*;

/**
 * Checks the bounds derived in {@code docs/geographic-snap-bound.md} against constructed worst cases and random
 * samples, with reference values computed with BigDecimal (70 digits):
 * <ul>
 *   <li>the constants: c, e_V, &delta; = c + e_V, and the window half widths k_&lambda; and k_&phi;;</li>
 *   <li>T1: toVector ({@link NVector#of}) is within e_V of the exact direction, and {@code StrictMath.sin} and
 *   {@code cos} are within 1 ulp (assumption A1);</li>
 *   <li>T2: the nearest grid position lies within the window around toLatLon, and within c; {@code
 *   StrictMath.atan2} is within 2 ulps (A1);</li>
 *   <li>T3: {@link LonLatGrid#snap} at grid cell centres, the worst case for the covering radius.</li>
 * </ul>
 * <p>The number of samples per set is 1 500; run with {@code -Dsnapbound.samples=40000} for the note's run.</p>
 */
public class SnapBoundTest {

    private static final int N = Integer.getInteger("snapbound.samples", 1500);
    private static final long SEED = Long.getLong("snapbound.seed", 7);

    private static final MathContext MC = new MathContext(70, RoundingMode.HALF_EVEN);
    private static final BigDecimal PI = new BigDecimal(
            "3.14159265358979323846264338327950288419716939937510582097494459230781640628620899862803482534211706798");
    private static final BigDecimal DEG = PI.divide(BigDecimal.valueOf(180), MC);
    private static final BigDecimal EPS = new BigDecimal("1e-75");
    private static final double U = 0x1p-53;

    private static double c, eV, delta;
    private static int kLon, kLat;

    @BeforeClass
    public static void constants() {
        // the covering radius: half the largest longitude gap (2^-45 degrees, |lon| in [128, 180]) at the equator
        c = 0x1p-46 * Math.PI / 180 * (1 + 1e-12);
        double kappa = bd(GeoMath.DEGREES_TO_RADIANS).subtract(DEG).divide(DEG, MC).doubleValue();
        double mu = bd(GeoMath.RADIANS_TO_DEGREES).subtract(BigDecimal.valueOf(180).divide(PI, MC))
                .divide(BigDecimal.valueOf(180).divide(PI, MC), MC).doubleValue();
        // sincosd: angular error A and radial error rho; e_V is the largest displacement over the latitude
        double a = (Math.abs(kappa) + U) * (Math.PI / 4) * (1 + 4 * U) + Math.sqrt(2) * U;
        double rho = Math.sqrt(2) * U;
        double max = 0;
        int n = 200_000;
        for (int i = 0; i <= n; i++) {
            double f = Math.PI / 2 * i / n;
            double east = (a + U) * Math.cos(f);
            double north = a + (rho + U) * Math.sin(f) * Math.cos(f);
            max = Math.max(max, Math.hypot(east, north));
        }
        eV = max * (1 + 1e-5);
        delta = c + eV;
        double rhoA = 5 + Math.abs(mu) / U + 1e-9;
        kLon = (int) Math.floor(rhoA + 1);
        kLat = (int) Math.floor(rhoA + 3);
    }

    @Test
    public void derivedConstants() {
        assertEquals(2.4803e-16, c, 1e-20);
        assertEquals(4.9165e-16, eV, 1e-20);
        assertEquals(7.3968e-16, delta, 1e-20);
        assertEquals(LonLatGrid.K_LON, kLon);
        assertEquals(LonLatGrid.K_LAT, kLat);
        // the radius that snap checks covers delta, and does not exceed SNAP_RADIUS (sin x <= x <= asin x)
        assertTrue(bd(LonLatGrid.SNAP_SIN2).compareTo(bd(delta).pow(2)) >= 0);
        double checked = Math.sqrt(LonLatGrid.SNAP_SIN2) * (1 + 1e-20) * (1 + 2 * U);
        assertTrue(checked < LonLatGrid.SNAP_RADIUS);
        // the covering radius in every latitude binade: 1/2 sqrt(h_phi^2 + cos^2(phi) h_lon^2) <= h_lon / 2
        double hLon = 0x1p-45;
        for (int e = -1074; e <= 6; e++) {
            double lo = Math.scalb(1.0, e), hPhi = Math.ulp(lo);
            double ce = 0.5 * Math.sqrt(hPhi * hPhi + Math.pow(Math.cos(Math.toRadians(lo)) * hLon, 2));
            assertTrue("binade " + e, ce <= 0.5 * hLon);
        }
    }

    /**
     * T1: the angle between toVector(l) and the exact direction is at most e_V, and | |V| - 1 | <= 3.83 u.
     */
    @Test
    public void toVectorError() {
        Max ev = new Max("angle(V, U)", eV);
        Max length = new Max("| |V|^2 - 1 | / 2 [u]", 2 * Math.sqrt(2) + 1);
        Max ulpSin = new Max("StrictMath.sin error [ulp]", 1);   // assumption A1
        Max ulpCos = new Max("StrictMath.cos error [ulp]", 1);
        SplittableRandom rnd = new SplittableRandom(SEED);
        for (int i = 0; i < 6 * N; i++) {
            double lon, lat;
            switch (i % 6) {
                case 0:
                    lon = rnd.nextDouble(-180, 180);
                    lat = rnd.nextDouble(-90, 90);
                    break;
                case 1:   // reduced arguments near +-45 degrees
                    lon = 45 * (2 * rnd.nextInt(-2, 2) + 1) + rnd.nextDouble(-1e-3, 1e-3);
                    lat = (rnd.nextBoolean() ? 1 : -1) * (45 + rnd.nextDouble(-1e-3, 1e-3));
                    break;
                case 2:   // the maximum of the north error term, longitude near 135
                    lon = 135 + rnd.nextDouble(-1e-2, 1e-2);
                    lat = rnd.nextDouble(20, 40);
                    break;
                case 3:   // reduced arguments near +-30 (special case), binade edges
                    lon = 30 * rnd.nextInt(-6, 7) + rnd.nextDouble(-1e-9, 1e-9);
                    lat = Math.min(90, Math.scalb(1.0, rnd.nextInt(-4, 7)) * (1 + rnd.nextInt(-3, 4) * U * 2));
                    break;
                case 4:   // reduced arguments around pi/6, where ulp(sin) changes
                    lon = (rnd.nextBoolean() ? 30 : 60) + rnd.nextDouble(-1e-6, 1e-6);
                    lat = (rnd.nextBoolean() ? 30 : 60) + rnd.nextDouble(-1e-6, 1e-6);
                    break;
                default:
                    lon = rnd.nextDouble(128, 180) * (rnd.nextBoolean() ? 1 : -1);
                    lat = rnd.nextDouble(-1, 1);
                    break;
            }
            NVector v = NVector.of(lon, lat);
            BigDecimal[] vb = bd(v);
            String at = lon + "," + lat;
            ev.add(angle(sin2(vb, exactDirection(lon, lat))), at);
            BigDecimal n2 = vb[0].pow(2).add(vb[1].pow(2)).add(vb[2].pow(2)).subtract(BigDecimal.ONE);
            length.add(Math.abs(n2.doubleValue()) / 2 / U, at);
            for (double x : new double[]{lon, lat}) {
                // the reduced argument of sincosd
                double d = x % 360.0;
                d -= 90 * (int) Math.round(d / 90);
                if (Math.abs(d) == 45 || Math.abs(d) == 30) continue;
                double r = d * GeoMath.DEGREES_TO_RADIANS;
                BigDecimal s = sin(bd(r)), co = cos(bd(r));
                ulpSin.add(bd(StrictMath.sin(r)).subtract(s).abs().doubleValue() / Math.ulp(s.doubleValue()), "r=" + r);
                ulpCos.add(bd(StrictMath.cos(r)).subtract(co).abs().doubleValue() / Math.ulp(co.doubleValue()),
                        "r=" + r);
            }
        }
        ev.check();
        length.check();
        ulpSin.check();
        ulpCos.check();
    }

    /**
     * T2: the nearest grid position lies within k_lon and k_lat doubles of toLatLon(p), and within c of p.
     */
    @Test
    public void toLatLonWindow() {
        Max stepsLon = new Max("longitude steps", kLon);
        Max stepsLat = new Max("latitude steps", kLat);
        Max covering = new Max("angle(p, U(nearest))", c);
        Max ulpAtan = new Max("StrictMath.atan2 error [ulp]", 2);   // assumption A1
        SplittableRandom rnd = new SplittableRandom(SEED + 1);
        double[] p = new double[3];
        for (int i = 0; i < 8 * N; i++) {
            double lon, lat;
            switch (i % 8) {
                case 0:
                    lon = rnd.nextDouble(-180, 180);
                    lat = Math.toDegrees(Math.asin(rnd.nextDouble(-1, 1)));
                    break;
                case 1:   // octant boundaries |x| = |y|
                    lon = 45 * (2 * rnd.nextInt(-2, 2) + 1) + rnd.nextDouble(-1e-9, 1e-9);
                    lat = rnd.nextDouble(-89, 89);
                    break;
                case 2:   // |z| = h
                    lon = rnd.nextDouble(-180, 180);
                    lat = (rnd.nextBoolean() ? 45 : -45) + rnd.nextDouble(-1e-9, 1e-9);
                    break;
                case 3:   // the antimeridian
                    lon = rnd.nextBoolean() ? 180 - rnd.nextDouble() * 1e-12 : -180 + rnd.nextDouble() * 1e-12;
                    lat = rnd.nextDouble(-89, 89);
                    break;
                case 4:   // binade edges in longitude and latitude
                    lon = (rnd.nextBoolean() ? 1 : -1) * Math.scalb(1.0, rnd.nextInt(-3, 8))
                            * (1 + rnd.nextDouble(-1e-15, 1e-15));
                    if (Math.abs(lon) > 180) lon = Math.copySign(128, lon);
                    lat = (rnd.nextBoolean() ? 1 : -1) * Math.scalb(1.0, rnd.nextInt(-3, 7))
                            * (1 + rnd.nextDouble(-1e-15, 1e-15));
                    if (Math.abs(lat) > 90) lat = Math.copySign(64, lat);
                    break;
                case 5:   // near the poles
                    lon = rnd.nextDouble(-180, 180);
                    lat = (rnd.nextBoolean() ? 1 : -1) * (90 - Math.pow(10, -rnd.nextDouble(1, 14)));
                    break;
                case 6:   // the worst covering region
                    lon = rnd.nextDouble(128, 180) * (rnd.nextBoolean() ? 1 : -1);
                    lat = rnd.nextDouble(-1e-3, 1e-3);
                    break;
                default:
                    lon = rnd.nextDouble(-180, 180);
                    lat = rnd.nextDouble(-1e-12, 1e-12);
                    break;
            }
            // p: the exact direction rounded to doubles and scaled by a power of two (atan2 is scale invariant)
            BigDecimal[] e = exactDirection(lon, lat);
            int s = rnd.nextInt(-300, 300);
            for (int d = 0; d < 3; d++) p[d] = Math.scalb(e[d].doubleValue(), s);
            if (i % 97 == 0) {   // horizontal components that underflow when squared
                p[0] = Math.scalb(rnd.nextDouble(-1, 1), -600);
                p[1] = Math.scalb(rnd.nextDouble(-1, 1), -600);
                p[2] = 1;
            }
            double lonC = NVector.toLongitude(p[0], p[1]), latC = NVector.toLatitude(p[0], p[1], p[2]);
            BigDecimal lonX = atan2(bd(p[1]), bd(p[0])).divide(DEG, MC);
            BigDecimal h = bd(p[0]).pow(2).add(bd(p[1]).pow(2)).sqrt(MC);
            BigDecimal latX = h.signum() == 0 ? BigDecimal.valueOf(90 * Math.signum(p[2]))
                    : atan2(bd(p[2]), h).divide(DEG, MC);
            double lonN = nearest(lonX), latN = nearest(latX);
            String at = "p=(" + p[0] + ", " + p[1] + ", " + p[2] + ")";
            long sl = Math.abs(lonN) == 180 && Math.abs(lonC) == 180 || Math.abs(latN) == 90 ? 0 : steps(lonC, lonN);
            stepsLon.add(sl, at);
            stepsLat.add(steps(latC, latN), at);
            covering.add(angle(sin2(bd(p), exactDirection(lonN, latN))), at);
            // atan2 on the reduced arguments of atan2d
            double y = p[1], x = p[0];
            if (Math.abs(y) > Math.abs(x)) {
                double t = x;
                x = y;
                y = t;
            }
            x = Math.abs(x);
            if (x != 0 && y != 0) {
                BigDecimal ref = atan2(bd(y), bd(x));
                ulpAtan.add(bd(StrictMath.atan2(y, x)).subtract(ref).abs().doubleValue() / Math.ulp(ref.doubleValue()),
                        at);
            }
        }
        ulpAtan.check();
        stepsLon.check();
        stepsLat.check();
        covering.check();
    }

    /**
     * T3: snap at grid cell centres in the worst regions returns a position within SNAP_RADIUS; so does the window
     * search alone, which is within delta.
     */
    @Test
    public void snapAtCellCentres() {
        Max snapped = new Max("angle(p, snap(p))", LonLatGrid.SNAP_RADIUS);
        Max window = new Max("angle(p, window search)", delta);
        SplittableRandom rnd = new SplittableRandom(SEED + 2);
        for (int i = 0; i < N / 2; i++) {
            double lon, lat;
            switch (i % 4) {
                case 0:   // the largest covering radius
                    lon = rnd.nextDouble(128, 180);
                    lat = rnd.nextDouble(-1e-6, 1e-6);
                    break;
                case 1:   // the largest error of toVector
                    lon = 135 + rnd.nextDouble(-1e-3, 1e-3);
                    lat = rnd.nextDouble(20, 40);
                    break;
                case 2:
                    lon = rnd.nextDouble(128, 180);
                    lat = rnd.nextDouble(0, 64);
                    break;
                default:
                    lon = rnd.nextDouble(-180, 180);
                    lat = rnd.nextDouble(-90, 90);
                    break;
            }
            if (rnd.nextBoolean()) lon = -lon;
            // the exact centre of the grid cell, rounded to a vector of doubles
            BigDecimal lonC = bd(lon).add(bd(Math.ulp(lon)).divide(BigDecimal.valueOf(2)));
            BigDecimal latC = bd(lat).add(bd(Math.ulp(lat)).divide(BigDecimal.valueOf(2)));
            BigDecimal l = lonC.multiply(DEG, MC), f = latC.multiply(DEG, MC), cf = cos(f);
            NVector p = new NVector(cf.multiply(cos(l), MC).doubleValue(), cf.multiply(sin(l), MC).doubleValue(),
                    sin(f).doubleValue());
            String at = lonC.doubleValue() + "," + latC.doubleValue();
            NVector q = LonLatGrid.snap(p);
            assertTrue(q.hasLonLat());
            assertTrue(q.getLon() > -180 && q.getLon() <= 180);
            assertEquals(NVector.of(q.getLon(), q.getLat()), q);
            snapped.add(angle(sin2(bd(p), bd(q))), at);
            NVector w = LonLatGrid.windowSearch(p, NVector.toLongitude(p.getX(), p.getY()),
                    NVector.toLatitude(p.getX(), p.getY(), p.getZ()));
            window.add(angle(sin2(bd(p), bd(w))), at);
            // snap is idempotent
            assertSame(q, LonLatGrid.snap(q));
        }
        snapped.check();
        window.check();
    }

    // ------------------------------------------------------------------------------------------------------------

    private static final class Max {
        final String name;
        final double bound;
        double max = 0;
        long n = 0;
        final List<String> violations = new ArrayList<>();

        Max(String name, double bound) {
            this.name = name;
            this.bound = bound;
        }

        void add(double v, String at) {
            n++;
            max = Math.max(max, v);
            if (v > bound && violations.size() < 5) violations.add(v + " at " + at);
        }

        void check() {
            assertTrue(name + " exceeds " + bound + ": " + violations, violations.isEmpty());
        }
    }

    private static BigDecimal bd(double d) {
        return new BigDecimal(d);
    }

    private static BigDecimal[] bd(NVector v) {
        // the exact components: the products of the factors
        return new BigDecimal[]{bd(v.getR()).multiply(bd(v.getC())), bd(v.getR()).multiply(bd(v.getS())),
                bd(v.getZ())};
    }

    private static BigDecimal[] bd(double[] v) {
        return new BigDecimal[]{bd(v[0]), bd(v[1]), bd(v[2])};
    }

    private static BigDecimal sin(BigDecimal x) {
        BigDecimal x2 = x.multiply(x, MC), term = x, sum = x;
        for (int n = 1; term.abs().compareTo(EPS) > 0; n++) {
            term = term.multiply(x2, MC).divide(BigDecimal.valueOf(-(2L * n) * (2L * n + 1)), MC);
            sum = sum.add(term, MC);
        }
        return sum;
    }

    private static BigDecimal cos(BigDecimal x) {
        BigDecimal x2 = x.multiply(x, MC), term = BigDecimal.ONE, sum = BigDecimal.ONE;
        for (int n = 1; term.abs().compareTo(EPS) > 0; n++) {
            term = term.multiply(x2, MC).divide(BigDecimal.valueOf(-(2L * n - 1) * (2L * n)), MC);
            sum = sum.add(term, MC);
        }
        return sum;
    }

    // atan for |t| <= 1: three argument halvings, then the series
    private static BigDecimal atan(BigDecimal t) {
        for (int i = 0; i < 3; i++) {
            t = t.divide(BigDecimal.ONE.add(BigDecimal.ONE.add(t.multiply(t, MC)).sqrt(MC)), MC);
        }
        BigDecimal t2 = t.multiply(t, MC), pow = t, sum = t;
        for (int n = 1; pow.abs().compareTo(EPS) > 0; n++) {
            pow = pow.multiply(t2, MC).negate();
            sum = sum.add(pow.divide(BigDecimal.valueOf(2L * n + 1), MC), MC);
        }
        return sum.multiply(BigDecimal.valueOf(8));
    }

    // atan2 with the conventions of Math.atan2 for a zero y (which carries the sign of the double)
    private static BigDecimal atan2(BigDecimal y, BigDecimal x) {
        if (y.signum() == 0 && x.signum() == 0) return BigDecimal.ZERO;
        BigDecimal half = PI.divide(BigDecimal.valueOf(2), MC);
        if (y.abs().compareTo(x.abs()) <= 0) {
            BigDecimal a = atan(y.divide(x, MC));
            if (x.signum() < 0) a = y.signum() >= 0 ? a.add(PI) : a.subtract(PI);
            return a;
        }
        BigDecimal a = atan(x.divide(y, MC));
        return y.signum() > 0 ? half.subtract(a) : half.negate().subtract(a);
    }

    private static BigDecimal[] exactDirection(double lon, double lat) {
        BigDecimal l = bd(lon).multiply(DEG, MC), f = bd(lat).multiply(DEG, MC);
        BigDecimal cf = cos(f);
        return new BigDecimal[]{cf.multiply(cos(l), MC), cf.multiply(sin(l), MC), sin(f)};
    }

    // the double nearest to v (ties do not occur in practice)
    private static double nearest(BigDecimal v) {
        double d = v.doubleValue(), best = d;
        BigDecimal err = bd(d).subtract(v).abs();
        for (double c : new double[]{Math.nextUp(d), Math.nextDown(d)}) {
            BigDecimal e = bd(c).subtract(v).abs();
            if (e.compareTo(err) < 0) {
                err = e;
                best = c;
            }
        }
        return best;
    }

    private static long ord(double x) {
        long b = Double.doubleToRawLongBits(Math.abs(x));
        return x < 0 ? -b : b;
    }

    private static long steps(double a, double b) {
        return Math.abs(ord(a) - ord(b));
    }

    // sin^2 of the angle between two directions; > 1 flags an angle of at least pi/2
    static BigDecimal sin2(BigDecimal[] p, BigDecimal[] q) {
        BigDecimal c0 = p[1].multiply(q[2]).subtract(p[2].multiply(q[1]));
        BigDecimal c1 = p[2].multiply(q[0]).subtract(p[0].multiply(q[2]));
        BigDecimal c2 = p[0].multiply(q[1]).subtract(p[1].multiply(q[0]));
        BigDecimal dot = p[0].multiply(q[0]).add(p[1].multiply(q[1])).add(p[2].multiply(q[2]));
        if (dot.signum() <= 0) return BigDecimal.TEN;
        BigDecimal cc = c0.multiply(c0).add(c1.multiply(c1)).add(c2.multiply(c2));
        BigDecimal pp = p[0].multiply(p[0]).add(p[1].multiply(p[1])).add(p[2].multiply(p[2]));
        BigDecimal qq = q[0].multiply(q[0]).add(q[1].multiply(q[1])).add(q[2].multiply(q[2]));
        return cc.divide(pp.multiply(qq, MC), MC);
    }

    // the angle for a squared sine below 1e-28: asin(x) = x (1 + O(x^2))
    static double angle(BigDecimal sin2) {
        return Math.sqrt(sin2.doubleValue());
    }
}
