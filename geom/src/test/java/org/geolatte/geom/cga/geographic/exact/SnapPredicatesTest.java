package org.geolatte.geom.cga.geographic.exact;

import org.geolatte.geom.cga.geographic.NVector;
import org.junit.Test;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.Random;

import static org.junit.Assert.*;

/**
 * Checks the snap predicates against reference implementations in BigDecimal with 300 digits, which use the
 * geometric definitions (unit vectors, projections, angles) rather than the polynomial forms of the predicates.
 */
public class SnapPredicatesTest {

    private static final MathContext MC = new MathContext(300);
    // reference values below this magnitude are treated as zero
    private static final BigDecimal TINY = new BigDecimal("1e-250");
    private static final double RHO = 1e-15;

    // ---------------------------------------------------------------------------------------------------------
    // BigDecimal vectors
    // ---------------------------------------------------------------------------------------------------------

    private static BigDecimal[] v(NVector p) {
        // the exact components: the products of the factors
        BigDecimal r = new BigDecimal(p.getR());
        return new BigDecimal[]{r.multiply(new BigDecimal(p.getC())), r.multiply(new BigDecimal(p.getS())),
                new BigDecimal(p.getZ())};
    }

    private static BigDecimal dot(BigDecimal[] u, BigDecimal[] w) {
        return u[0].multiply(w[0], MC).add(u[1].multiply(w[1], MC), MC).add(u[2].multiply(w[2], MC), MC);
    }

    private static BigDecimal[] cross(BigDecimal[] u, BigDecimal[] w) {
        return new BigDecimal[]{
                u[1].multiply(w[2], MC).subtract(u[2].multiply(w[1], MC), MC),
                u[2].multiply(w[0], MC).subtract(u[0].multiply(w[2], MC), MC),
                u[0].multiply(w[1], MC).subtract(u[1].multiply(w[0], MC), MC)};
    }

    private static BigDecimal[] scale(BigDecimal[] u, BigDecimal s) {
        return new BigDecimal[]{u[0].multiply(s, MC), u[1].multiply(s, MC), u[2].multiply(s, MC)};
    }

    private static BigDecimal[] sub(BigDecimal[] u, BigDecimal[] w) {
        return new BigDecimal[]{u[0].subtract(w[0], MC), u[1].subtract(w[1], MC), u[2].subtract(w[2], MC)};
    }

    private static BigDecimal[] unit(BigDecimal[] u) {
        return scale(u, BigDecimal.ONE.divide(dot(u, u).sqrt(MC), MC));
    }

    private static int sign(BigDecimal x) {
        return x.abs().compareTo(TINY) < 0 ? 0 : x.signum();
    }

    // ---------------------------------------------------------------------------------------------------------
    // references
    // ---------------------------------------------------------------------------------------------------------

    private static final class Frame {
        final BigDecimal[] n, u, w;

        Frame(NVector a, NVector d) {
            n = unit(cross(v(a), v(d)));
            u = unit(v(a));
            w = cross(n, u);
        }

        // the projection of the unit vector of p onto the plane of the edge, in the basis (u, w)
        BigDecimal[] q(NVector p) {
            BigDecimal[] s = unit(v(p));
            return new BigDecimal[]{dot(s, u), dot(s, w)};
        }

        BigDecimal height(NVector p) {
            return dot(unit(v(p)), n);
        }

        // the foot of p, as a unit vector
        BigDecimal[] foot(NVector p) {
            BigDecimal[] s = unit(v(p));
            return unit(sub(s, scale(n, dot(s, n))));
        }
    }

    private static int refEnvelope(NVector a, NVector d, NVector x, NVector y, NVector z) {
        Frame f = new Frame(a, d);
        BigDecimal[] qx = f.q(x), qy = f.q(y), qz = f.q(z);
        BigDecimal ux = qy[0].subtract(qx[0], MC), uy = qy[1].subtract(qx[1], MC);
        BigDecimal wx = qz[0].subtract(qx[0], MC), wy = qz[1].subtract(qx[1], MC);
        return sign(ux.multiply(wy, MC).subtract(uy.multiply(wx, MC), MC));
    }

    private static int refFoot(NVector a, NVector d, NVector s, NVector t) {
        BigDecimal[] foot = new Frame(a, d).foot(s);
        return -sign(dot(foot, unit(v(s))).subtract(dot(foot, unit(v(t))), MC));
    }

    private static int refBisector(NVector a, NVector d, NVector x, NVector y, double sin2) {
        Frame f = new Frame(a, d);
        BigDecimal[] b = unit(cross(f.n, sub(unit(v(x)), unit(v(y)))));
        BigDecimal cos = dot(b, unit(v(x)));
        BigDecimal cosR = BigDecimal.ONE.subtract(new BigDecimal(sin2), MC).sqrt(MC);
        return -sign(cos.subtract(cosR, MC));
    }

    private static boolean refBelowChord(NVector a, NVector d, NVector b, NVector c, NVector q) {
        Frame f = new Frame(a, d);
        BigDecimal tb = azimuth(f, b), tc = azimuth(f, c), tq = azimuth(f, q);
        if (tq.compareTo(tb) <= 0 || tq.compareTo(tc) >= 0) return false;
        BigDecimal hq = f.height(q);
        if (sign(hq) == 0) return false;
        BigDecimal[] m = cross(v(b), v(c)), foot = f.foot(q);
        BigDecimal[] z = cross(m, cross(f.n, unit(v(q))));
        if (dot(z, foot).signum() < 0) z = scale(z, BigDecimal.ONE.negate());
        BigDecimal hz = dot(unit(z), f.n);
        if (sign(hz) != sign(hq)) return false;
        return hq.abs().compareTo(hz.abs()) <= 0 || sign(hq.abs().subtract(hz.abs(), MC)) == 0;
    }

    static boolean refChordExceeds(NVector a, NVector d, NVector b, NVector c, double sin2) {
        Frame f = new Frame(a, d);
        BigDecimal s2 = new BigDecimal(sin2);
        if (sign(f.height(b).pow(2, MC).subtract(s2, MC)) > 0) return true;
        if (sign(f.height(c).pow(2, MC).subtract(s2, MC)) > 0) return true;
        BigDecimal[] m = unit(cross(v(b), v(c)));
        BigDecimal[] p = sub(f.n, scale(m, dot(f.n, m)));
        // the chord on the great ellipse of the edge
        if (sign(dot(p, p)) == 0) return false;
        for (int s = -1; s <= 1; s += 2) {
            BigDecimal[] ps = scale(p, BigDecimal.valueOf(s));
            if (dot(cross(v(b), ps), m).signum() >= 0 && dot(cross(ps, v(c)), m).signum() >= 0) {
                return sign(dot(unit(ps), f.n).pow(2, MC).subtract(s2, MC)) > 0;
            }
        }
        return false;
    }

    private static BigDecimal azimuth(Frame f, NVector p) {
        BigDecimal[] q = f.q(p);
        // atan2 in BigDecimal is not available; the edges here are shorter than pi/2, so compare by the angle's
        // tangent where the cosine is positive, which holds for all positions used
        return q[1].divide(q[0], MC);
    }

    // ---------------------------------------------------------------------------------------------------------
    // positions
    // ---------------------------------------------------------------------------------------------------------

    // the grid position at azimuth t (radians) and height h above the edge a-d
    private static NVector near(NVector a, NVector d, double t, double h) {
        double[] n = unitD(crossD(a, d)), u = unitD(new double[]{a.getX(), a.getY(), a.getZ()});
        double[] w = crossD(n, u);
        double ch = Math.cos(h), sh = Math.sin(h), ct = Math.cos(t), st = Math.sin(t);
        double x = ch * (ct * u[0] + st * w[0]) + sh * n[0];
        double y = ch * (ct * u[1] + st * w[1]) + sh * n[1];
        double z = ch * (ct * u[2] + st * w[2]) + sh * n[2];
        return NVector.of(Math.toDegrees(Math.atan2(y, x)), Math.toDegrees(Math.atan2(z, Math.hypot(x, y))));
    }

    private static double[] crossD(NVector a, NVector b) {
        return new double[]{a.getY() * b.getZ() - a.getZ() * b.getY(), a.getZ() * b.getX() - a.getX() * b.getZ(),
                a.getX() * b.getY() - a.getY() * b.getX()};
    }

    private static double[] crossD(double[] a, double[] b) {
        return new double[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    private static double[] unitD(double[] a) {
        double r = Math.sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2]);
        return new double[]{a[0] / r, a[1] / r, a[2] / r};
    }

    private static NVector[] edge(Random random, int k) {
        switch (k % 4) {
            case 0:
                return new NVector[]{NVector.of(0, 0), NVector.of(60, 0)};          // the equator
            case 1:
                return new NVector[]{NVector.of(90, -20), NVector.of(90, 40)};      // a meridian
            case 2:
                return new NVector[]{NVector.of(45, -10), NVector.of(45, 50)};      // the plane x = y
            default:
                double lon = -180 + 360 * random.nextDouble(), lat = -60 + 120 * random.nextDouble();
                return new NVector[]{NVector.of(lon, lat),
                        NVector.of(lon + 1 + 50 * random.nextDouble(), Math.max(-89, Math.min(89, lat + 20 * random.nextDouble() - 10)))};
        }
    }

    private static double length(NVector a, NVector d) {
        double[] u = unitD(new double[]{a.getX(), a.getY(), a.getZ()}), w = unitD(new double[]{d.getX(), d.getY(), d.getZ()});
        return Math.acos(Math.max(-1, Math.min(1, u[0] * w[0] + u[1] * w[1] + u[2] * w[2])));
    }

    // ---------------------------------------------------------------------------------------------------------

    @Test
    public void envelopeOrientationOnNearTies() {
        Random random = new Random(1);
        int ties = 0;
        for (int k = 0; k < 2000; k++) {
            NVector[] e = edge(random, k);
            NVector a = e[0], d = e[1];
            double len = length(a, d);
            // envelope ties need sites about rho apart: then the sag of the segment between the projections,
            // (t - tx)(tz - t) / 2, is comparable to the deficits 1 - |q| = h^2 / 2
            boolean close = k % 4 != 3;
            double tx = len * (0.1 + 0.5 * random.nextDouble());
            double tz = tx + (close ? RHO * (0.2 + 3 * random.nextDouble()) : len * 0.3 * random.nextDouble());
            double hx = RHO * (2 * random.nextDouble() - 1), hz = RHO * (2 * random.nextDouble() - 1);
            NVector x = near(a, d, tx, hx), z = near(a, d, tz, hz);
            // y on the segment between the projections, a tie up to the rounding of y
            double mu = random.nextDouble(), ty = tx + mu * (tz - tx);
            double h2 = (1 - mu) * hx * hx + mu * hz * hz + (ty - tx) * (tz - ty);
            double hy = Math.sqrt(h2) * (random.nextBoolean() ? 1 : -1);
            NVector y = near(a, d, ty, k % 8 != 7 ? hy : RHO * (2 * random.nextDouble() - 1));
            if (EllipsoidPredicates.samePosition(x, y) || EllipsoidPredicates.samePosition(y, z)
                    || EllipsoidPredicates.samePosition(x, z)) {
                continue;
            }
            int expected = refEnvelope(a, d, x, y, z);
            if (expected == 0) ties++;
            assertEquals(expected, SnapPredicates.envelopeOrientation(a, d, x, y, z));
        }
        assertTrue(ties < 2000);
    }

    @Test
    public void heightsAndFeet() {
        Random random = new Random(2);
        for (int k = 0; k < 2000; k++) {
            NVector[] e = edge(random, k);
            NVector a = e[0], d = e[1];
            double len = length(a, d);
            double ts = len * random.nextDouble(), hs = RHO * (2 * random.nextDouble() - 1);
            NVector s = near(a, d, ts, hs);
            // t at about the same distance from the foot of s
            double dt = RHO * random.nextDouble(), ht = Math.sqrt(Math.max(0, hs * hs - dt * dt));
            NVector t = near(a, d, ts + (random.nextBoolean() ? dt : -dt), k % 2 == 0 ? ht : -ht);
            assertEquals(refFoot(a, d, s, t), SnapPredicates.compareFootDistances(a, d, s, t));
            assertEquals(refFoot(a, d, t, s), SnapPredicates.compareFootDistances(a, d, t, s));
            Frame f = new Frame(a, d);
            int heights = sign(f.height(s).abs().subtract(f.height(t).abs(), MC));
            assertEquals(heights, SnapPredicates.compareHeights(a, d, s, t));
            double sin2 = Math.sin(hs) * Math.sin(hs);
            int expected = sign(f.height(s).pow(2, MC).subtract(new BigDecimal(sin2), MC));
            assertEquals(expected, SnapPredicates.compareHeight(a, d, s, sin2));
        }
    }

    @Test
    public void bisectorDistancesOnNearTies() {
        Random random = new Random(3);
        for (int k = 0; k < 2000; k++) {
            NVector[] e = edge(random, k);
            NVector a = e[0], d = e[1];
            double len = length(a, d);
            double tx = len * (0.1 + 0.4 * random.nextDouble()), dt = RHO * 3 * random.nextDouble();
            double hx = RHO * (2 * random.nextDouble() - 1), hy = RHO * (2 * random.nextDouble() - 1);
            NVector x = near(a, d, tx, hx), y = near(a, d, tx + dt + 1e-17, hy);
            if (EllipsoidPredicates.samePosition(x, y)) continue;
            // the radius: about the distance from x to the bisector point
            double tb = tx + dt / 2 + (hy * hy - hx * hx) / (2 * dt + 1e-30);
            double r = Math.hypot(tb - tx, hx);
            double sin2 = Math.min(0.5, Math.sin(r) * Math.sin(r));
            assertEquals(refBisector(a, d, x, y, sin2), SnapPredicates.compareBisectorDistance(a, d, x, y, sin2));
            double other = RHO * RHO * random.nextDouble() * 4;
            assertEquals(refBisector(a, d, x, y, other), SnapPredicates.compareBisectorDistance(a, d, x, y, other));
        }
    }

    @Test
    public void sitesBelowChords() {
        Random random = new Random(4);
        int below = 0;
        for (int k = 0; k < 3000; k++) {
            NVector[] e = edge(random, k);
            NVector a = e[0], d = e[1];
            double len = length(a, d);
            double tb = len * 0.3 * random.nextDouble(), tc = tb + len * 0.6 * random.nextDouble() + 1e-14;
            double hb = RHO * (2 * random.nextDouble() - 1), hc = RHO * (2 * random.nextDouble() - 1);
            NVector b = near(a, d, tb, hb), c = near(a, d, tc, hc);
            if (EllipsoidPredicates.samePosition(b, c)) continue;
            double lambda = random.nextDouble(), tq = tb + lambda * (tc - tb);
            // q near the chord: the chord height at tq is about the interpolated height divided by the projection
            double hz = ((1 - lambda) * Math.sin(hb) * Math.sin(tc - tq) / Math.sin(tc - tb)
                    + lambda * Math.sin(hc) * Math.sin(tq - tb) / Math.sin(tc - tb));
            double hq = hz * (1 + 1e-3 * (2 * random.nextDouble() - 1));
            NVector q = near(a, d, tq, k % 3 == 0 ? hq : RHO * (4 * random.nextDouble() - 2));
            boolean expected = refBelowChord(a, d, b, c, q);
            if (expected) below++;
            assertEquals(expected, SnapPredicates.belowChord(a, d, b, c, q));
        }
        assertTrue(below > 100);
    }

    @Test
    public void chordsThatExceedTheDeviation() {
        Random random = new Random(5);
        int exceeds = 0;
        for (int k = 0; k < 3000; k++) {
            NVector[] e = edge(random, k);
            NVector a = e[0], d = e[1];
            double len = length(a, d);
            double tb = len * 0.3 * random.nextDouble(), tc = tb + len * 0.6 * random.nextDouble() + 1e-14;
            double hb = RHO * (2 * random.nextDouble() - 1), hc = hb * (0.5 + random.nextDouble());
            NVector b = near(a, d, tb, hb), c = near(a, d, tc, hc);
            if (EllipsoidPredicates.samePosition(b, c)) continue;
            // the peak of the chord is about max(|hb|, |hc|) / cos((tc - tb) / 2)
            double peak = Math.max(Math.abs(hb), Math.abs(hc)) / Math.cos((tc - tb) / 2);
            double r = peak * (1 + 1e-3 * (2 * random.nextDouble() - 1));
            double sin2 = Math.sin(r) * Math.sin(r);
            boolean expected = refChordExceeds(a, d, b, c, sin2);
            if (expected) exceeds++;
            assertEquals("k=" + k + " a=" + a + " d=" + d + " b=" + b + " c=" + c + " sin2=" + sin2 + " hb=" + hb
                    + " hc=" + hc + " tb=" + tb + " tc=" + tc, expected, SnapPredicates.chordExceeds(a, d, b, c, sin2));
        }
        assertTrue(exceeds > 100);
    }

    /**
     * Where the filter of the envelope orientation decides, it agrees with the reference: three positions near an
     * edge, spaced rho to a third of the edge apart, at heights up to a thousand times rho, with the middle one off
     * the segment between the other two by a relative 10^-17 to 10^-3, across the threshold of the filter.
     */
    @Test
    public void envelopeFilterAgreesWithTheReference() {
        Random random = new Random(7);
        int decided = 0, cases = 0;
        for (int k = 0; k < 6000; k++) {
            NVector[] e = edge(random, k);
            NVector a = e[0], d = e[1];
            double len = length(a, d);
            double spacing = Math.min(0.3 * len, RHO * Math.pow(10, 14 * random.nextDouble()));
            double height = RHO * Math.pow(10, 3 * random.nextDouble());
            double tx = len * (0.1 + 0.5 * random.nextDouble()), tz = tx + spacing * (0.2 + random.nextDouble());
            double hx = height * (2 * random.nextDouble() - 1), hz = height * (2 * random.nextDouble() - 1);
            NVector x = near(a, d, tx, hx), z = near(a, d, tz, hz);
            double mu = random.nextDouble(), ty = tx + mu * (tz - tx);
            double h2 = (1 - mu) * hx * hx + mu * hz * hz + (ty - tx) * (tz - ty);
            double off = Math.pow(10, -17 + 14 * random.nextDouble()) * (random.nextBoolean() ? 1 : -1);
            NVector y = near(a, d, ty, Math.sqrt(h2 * (1 + off)) * (random.nextBoolean() ? 1 : -1));
            if (EllipsoidPredicates.samePosition(x, y) || EllipsoidPredicates.samePosition(y, z)
                    || EllipsoidPredicates.samePosition(x, z)) {
                continue;
            }
            cases++;
            int f = SnapFilter.envelopeOrientation(a, d, x, y, z);
            if (f == org.geolatte.geom.cga.exact.Interval.UNDECIDED) continue;
            decided++;
            assertEquals("k=" + k, refEnvelope(a, d, x, y, z), f);
        }
        assertTrue(decided + " of " + cases, decided > cases / 10 && decided < cases);
    }

    /**
     * Where the filter of the foot distances decides, it agrees with the reference: t about as far from the foot of
     * s as s, by a relative 10^-17 to 10^-3, at heights of rho to 10^12 rho, in both orders. For positions less than
     * about 10^-7 apart the difference of the distances lies below the bound, so the filter decides only the others.
     */
    @Test
    public void footFilterAgreesWithTheReference() {
        Random random = new Random(8);
        int decided = 0, cases = 0;
        for (int k = 0; k < 6000; k++) {
            NVector[] e = edge(random, k);
            NVector a = e[0], d = e[1];
            double len = length(a, d);
            double hs = RHO * Math.pow(10, 12 * random.nextDouble()) * (random.nextBoolean() ? 1 : -1);
            double ts = len * (0.1 + 0.5 * random.nextDouble()), ht = hs * 0.99 * (2 * random.nextDouble() - 1);
            double off = Math.pow(10, -17 + 14 * random.nextDouble()) * (random.nextBoolean() ? 1 : -1);
            double dt = Math.sqrt(hs * hs * (1 + off) - ht * ht) * (random.nextBoolean() ? 1 : -1);
            NVector s = near(a, d, ts, hs), t = near(a, d, ts + dt, ht);
            if (EllipsoidPredicates.samePosition(s, t)) continue;
            for (int order = 0; order < 2; order++) {
                NVector p = order == 0 ? s : t, q = order == 0 ? t : s;
                cases++;
                int f = SnapFilter.compareFootDistances(a, d, p, q);
                if (f == org.geolatte.geom.cga.exact.Interval.UNDECIDED) continue;
                decided++;
                assertEquals("k=" + k, refFoot(a, d, p, q), f);
            }
        }
        assertTrue(decided + " of " + cases, decided > cases / 10 && decided < cases);
    }

    @Test
    public void bisectorConstruction() {
        Random random = new Random(6);
        for (int k = 0; k < 500; k++) {
            NVector[] e = edge(random, k);
            NVector a = e[0], d = e[1];
            double len = length(a, d);
            double tb = len * (0.1 + 0.3 * random.nextDouble()), tc = tb + len * 0.5 * random.nextDouble() + 1e-14;
            NVector b = near(a, d, tb, RHO * (2 * random.nextDouble() - 1));
            NVector c = near(a, d, tc, RHO * (2 * random.nextDouble() - 1));
            if (EllipsoidPredicates.samePosition(b, c)) continue;
            NVector m = EllipsoidConstructions.bisector(a, d, b, c);
            // the exact point is equidistant from b and c and lies on the edge; m is within BISECTOR_ERROR of it
            Frame f = new Frame(a, d);
            BigDecimal[] exact = unit(cross(f.n, sub(unit(v(b)), unit(v(c)))));
            BigDecimal[] mu = unit(v(m));
            BigDecimal[] diff = cross(exact, mu);
            double angle = Math.sqrt(dot(diff, diff).doubleValue());
            assertTrue(dot(exact, mu).signum() > 0);
            assertTrue("error " + angle, angle <= EllipsoidConstructions.BISECTOR_ERROR);
            assertTrue(EllipsoidPredicates.onEdge(a, d, a) && EllipsoidPredicates.compareAlong(a, d, a, m) < 0
                    && EllipsoidPredicates.compareAlong(a, d, m, d) < 0);
        }
    }
}
