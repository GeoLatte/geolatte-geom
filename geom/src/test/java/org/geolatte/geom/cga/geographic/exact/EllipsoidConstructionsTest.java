package org.geolatte.geom.cga.geographic.exact;

import org.geolatte.geom.SegmentIntersection;
import org.geolatte.geom.cga.exact.SummationTest;
import org.geolatte.geom.cga.geographic.NVector;
import org.geolatte.geom.cga.geographic.exact.EllipsoidPredicatesTest.Ref;
import org.junit.Test;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.SplittableRandom;

import static org.geolatte.geom.cga.geographic.exact.EllipsoidConstructions.crossing;
import static org.geolatte.geom.cga.geographic.exact.EllipsoidPredicatesTest.nearby;
import static org.geolatte.geom.cga.geographic.exact.EllipsoidPredicatesTest.randomVector;
import static org.junit.Assert.*;

public class EllipsoidConstructionsTest {

    private static NVector v(double lon, double lat) {
        return NVector.of(lon, lat);
    }

    @Test
    public void crossingsOfExactConfigurations() {
        NVector x = crossing(v(0, 0), v(90, 0), v(45, -10), v(45, 10));
        assertEquals(x.getX(), x.getY(), 0);
        assertEquals(0, x.getZ(), 0);
        assertEquals(45, x.getLon(), 0);
        assertEquals(0, x.getLat(), 0);
        assertFalse(x.hasLonLat());
        NVector snapped = LonLatGrid.snap(crossing(v(-10, 0), v(10, 0), v(0, -10), v(0, 10)));
        assertEquals(0, snapped.getLon(), 0);
        assertEquals(0, snapped.getLat(), 0);
        // at the north pole, and across the antimeridian
        NVector pole = crossing(v(0, 80), v(180, 80), v(90, 85), v(-90, 85));
        assertEquals(0, pole.getX(), 0);
        assertEquals(0, pole.getY(), 0);
        assertTrue(pole.getZ() > 0);
        assertEquals(90, LonLatGrid.snap(pole).getLat(), 0);
        assertEquals(180, LonLatGrid.snap(crossing(v(170, 0), v(-170, 0), v(180, -1), v(-180, 1))).getLon(), 0);
    }

    @Test
    public void edgesThatDoNotCrossAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> crossing(v(0, 0), v(10, 0), v(10, 0), v(10, 10)));
        assertThrows(IllegalArgumentException.class, () -> crossing(v(0, 0), v(10, 0), v(-175, -5), v(-175, 5)));
        assertThrows(IllegalArgumentException.class, () -> crossing(v(0, 0), v(10, 0), v(5, 0), v(15, 0)));
    }

    /**
     * The components are the exact components of s (a x b) x (c x d), divided by the largest in absolute value and
     * correctly rounded; the direction is within CROSSING_ERROR of the exact one, and the snapped site within
     * CROSSING_ERROR + SNAP_RADIUS.
     */
    @Test
    public void crossingsAreExactlyRounded() {
        SplittableRandom rnd = new SplittableRandom(8);
        double maxError = 0;
        int tested = 0;
        for (int i = 0; i < 100000 && tested < 5000; i++) {
            NVector a = randomVector(rnd), b = nearby(rnd, a), c = nearby(rnd, a), d = nearby(rnd, b);
            if (Ref.cross(a, b).isZero() || Ref.cross(c, d).isZero()
                    || EllipsoidPredicates.edgeIntersection(a, b, c, d) != SegmentIntersection.CROSSING) continue;
            tested++;
            NVector x = crossing(a, b, c, d);
            Ref.Vec exact = Ref.cross(Ref.cross(a, b), Ref.cross(c, d))
                    .times(EllipsoidPredicates.orientation(c, d, a));
            BigDecimal[] e = {exact.x, exact.y, exact.z};
            BigDecimal max = e[0].abs().max(e[1].abs()).max(e[2].abs());
            double[] expected = new double[3];
            for (int k = 0; k < 3; k++) {
                expected[k] = SummationTest.roundExactly(e[k], max);
            }
            // the same from the edges in the other order, and reversed: a function of the crossing point
            NVector y = crossing(d, c, b, a);
            assertTrue(x.getX() == y.getX() && x.getY() == y.getY() && x.getZ() == y.getZ());
            assertEquals(expected[0], x.getX(), 0);
            assertEquals(expected[1], x.getY(), 0);
            assertEquals(expected[2], x.getZ(), 0);
            double error = SnapBoundTest.angle(sin2(Ref.vec(x), exact));
            maxError = Math.max(maxError, error);
            assertTrue(error + " at " + a + " " + b + " " + c + " " + d,
                    error <= EllipsoidConstructions.CROSSING_ERROR);
            NVector site = LonLatGrid.snap(x);
            assertTrue(SnapBoundTest.angle(sin2(Ref.vec(site), exact))
                    <= EllipsoidConstructions.CROSSING_ERROR + LonLatGrid.SNAP_RADIUS);
        }
        assertEquals(5000, tested);
        assertTrue(maxError > 0.5 * EllipsoidConstructions.CROSSING_ERROR);
    }

    // ---- the bisector -----------------------------------------------------------------------------------------

    private static final MathContext REF = new MathContext(3000);

    private static Ref.Vec unit(Ref.Vec p) {
        BigDecimal length = p.dot(p).sqrt(REF);
        return new Ref.Vec(p.x.divide(length, REF), p.y.divide(length, REF), p.z.divide(length, REF));
    }

    /**
     * The angle between m and the point of the edge a-d equidistant from b and c, computed another way: from the
     * unit vectors of b and c, to 3000 digits
     */
    private static double bisectorError(NVector a, NVector d, NVector b, NVector c, NVector m) {
        Ref.Vec n = Ref.cross(a, d), bu = unit(Ref.vec(b)), cu = unit(Ref.vec(c));
        Ref.Vec w = new Ref.Vec(bu.x.subtract(cu.x), bu.y.subtract(cu.y), bu.z.subtract(cu.z));
        Ref.Vec beta = unit(Ref.cross(n, w));
        if (Ref.cross(Ref.vec(a), beta).dot(n).signum() < 0) beta = beta.negate();
        Ref.Vec mu = Ref.vec(m);
        assertTrue("on the other side", mu.dot(beta).signum() > 0);
        assertTrue("not on the edge", Ref.cross(Ref.vec(a), beta).dot(n).signum() >= 0
                && Ref.cross(beta, Ref.vec(d)).dot(n).signum() >= 0);
        return SnapBoundTest.angle(sin2(mu, beta));
    }

    /**
     * Sites whose unit vectors differ far less than their vectors: the difference cancels to 10^-124 of their
     * length, which 80 digits do not resolve (the construction used to return longitude 0, 0.72 rad away)
     */
    @Test
    public void bisectorOfSitesFarBelowTheGrid() {
        NVector a = v(-45, 0), d = v(45, 0), b = v(0, 1e-60), c = v(1e-122, 0);
        NVector m = EllipsoidConstructions.bisector(a, d, b, c);
        double reference = Math.atan(-b.getZ() * b.getZ() / (2 * c.getY()));
        assertEquals(reference, Math.toRadians(m.getLon()), 1e-15);
        assertTrue(bisectorError(a, d, b, c, m) <= EllipsoidConstructions.BISECTOR_ERROR);
    }

    /**
     * b = (1, 0, z1) and c = (1, 0, -z2) on the equator: the equidistant point is the longitude 90 exactly, from a
     * difference of 10^-600 between the lengths; with z1 = z2 they are mirror images, equidistant from every point
     */
    @Test
    public void bisectorOfNearMirrorImages() {
        NVector a = v(0, 0), d = v(120, 0);
        for (double[] z : new double[][]{{1e-300, 2e-300}, {3e-300, 1e-300}, {1e-320, 2e-320}, {1e-160, 1.5e-160}}) {
            NVector b = v(0, z[0]), c = v(0, -z[1]);
            NVector m = EllipsoidConstructions.bisector(a, d, b, c);
            assertEquals(0, m.getX(), 0);
            assertEquals(1, m.getY(), 0);
            assertEquals(0, m.getZ(), 0);
        }
        try {
            EllipsoidConstructions.bisector(a, d, v(0, 1e-300), v(0, -1e-300));
            fail("mirror images");
        } catch (IllegalArgumentException expected) {
            // equidistant from all points of the edge
        }
        try {
            EllipsoidConstructions.bisector(v(-45, 0), v(45, 0), v(0, 1e-300), v(0, -2e-300));
            fail("the point is at longitude 90");
        } catch (IllegalArgumentException expected) {
            // not on the edge
        }
    }

    /**
     * Shallow crossings: b - c almost perpendicular to an edge along the equator or a meridian, so that the circle
     * of points equidistant from them meets the edge far from both. b|c| - c|b| cancels to h^2 for an offset h of
     * down to 10^-151 degrees; a fixed 80 digits was wrong for about a third of these, by up to 0.6 rad. Set
     * {@code -Dbisector.runs} for more cases (default 300).
     */
    @Test
    public void bisectorOfShallowCrossings() {
        SplittableRandom random = new SplittableRandom(13);
        int runs = Integer.getInteger("bisector.runs", 300), tested = 0;
        double[] bases = {0, 90, -90, 180};
        for (int k = 0; k < runs; k++) {
            double lon0 = bases[random.nextInt(bases.length)];
            double h = Math.pow(10, -1 - 150 * random.nextDouble());
            double h2 = random.nextInt(3) == 0 ? 0 : h * (2 * random.nextDouble() - 1);
            // the offset along the edge for which the point lies 2 to 45 degrees from the sites
            double along = 0.0097 * (h * h - h2 * h2) * Math.pow(10, 0.08 + 3 * random.nextDouble())
                    * (random.nextBoolean() ? 1 : -1);
            NVector a, d, b, c;
            if (random.nextBoolean()) {
                a = v(lon0 - 45, 0);
                d = v(wrap(lon0 + 45), 0);
                b = v(lon0, h);
                c = v(wrap(lon0 + along), h2);
            } else {
                a = v(lon0, -45);
                d = v(lon0, 45);
                b = v(wrap(lon0 + h), 0);
                c = v(wrap(lon0 + h2), along);
            }
            if (EllipsoidPredicates.samePosition(b, c)) continue;
            NVector m;
            try {
                m = EllipsoidConstructions.bisector(a, d, b, c);
            } catch (IllegalArgumentException e) {
                // the point is beyond the edge: decided exactly
                continue;
            }
            double error = bisectorError(a, d, b, c, m);
            assertTrue("error " + error + " for " + b + " " + c, error <= EllipsoidConstructions.BISECTOR_ERROR);
            tested++;
        }
        assertTrue(tested + " tested", tested > runs / 2);
    }

    /**
     * The anchor depends on the edge only through its great ellipse: sub-edges of the equator and of a meridian, whose
     * positions are exactly coplanar, and the reversed edge give the same doubles
     */
    @Test
    public void bisectorDependsOnlyOnTheGreatEllipse() {
        SplittableRandom random = new SplittableRandom(17);
        int compared = 0;
        for (int k = 0; k < 300; k++) {
            boolean equator = random.nextBoolean();
            double lon = equator ? 0 : 360 * random.nextDouble() - 180;
            // sites about rho apart along the edge, at nearly the same height, so that the point lies near them
            double t = 60 * random.nextDouble() - 30, h = Math.pow(10, -12 - 10 * random.nextDouble());
            double h2 = h * (1 + 1e-3 * (2 * random.nextDouble() - 1)), along = Math.pow(10, -12 - 2 * random.nextDouble());
            NVector b = equator ? v(t, h) : v(lon + h > 180 ? lon - h : lon + h, t);
            NVector c = equator ? v(t + along, h2) : v(lon + h2 > 180 ? lon - h2 : lon + h2, t + along);
            NVector[][] edges = new NVector[4][];
            double[] from = {-60, -40 - 10 * random.nextDouble(), -35, 60}, to = {60, 50 + 30 * random.nextDouble(), 35, -60};
            for (int i = 0; i < 4; i++) {
                edges[i] = equator ? new NVector[]{v(from[i], 0), v(to[i], 0)}
                        : new NVector[]{v(lon, Math.max(-89, Math.min(89, from[i]))), v(lon, Math.max(-89, Math.min(89, to[i])))};
            }
            NVector first = EllipsoidConstructions.bisector(edges[0][0], edges[0][1], b, c);
            for (int i = 1; i < 4; i++) {
                NVector m = EllipsoidConstructions.bisector(edges[i][0], edges[i][1], b, c);
                assertEquals(first.getX(), m.getX(), 0);
                assertEquals(first.getY(), m.getY(), 0);
                assertEquals(first.getZ(), m.getZ(), 0);
                compared++;
            }
        }
        assertEquals(900, compared);
    }

    private static double wrap(double lon) {
        return lon > 180 ? lon - 360 : lon;
    }

    /**
     * Pairs of sites with offsets from 10^-15 rad down to subnormal ones, in longitude and latitude, on edges in
     * all directions: within BISECTOR_ERROR of the reference
     */
    @Test
    public void bisectorOfSitesAtAllScales() {
        SplittableRandom random = new SplittableRandom(11);
        double[] offsets = {0, 4.9e-324, 1e-320, 1e-300, 1e-200, 1e-150, 1e-60, 1e-20, 1e-15, 1e-14};
        int tested = 0;
        double maxError = 0;
        // tiny offsets survive at longitudes 0, 90, -90 and 180 and latitude 0, where the components are tiny too
        double[] lons = {0, 90, -90, 180}, lats = {0, 0, 60};
        for (int k = 0; k < 600; k++) {
            double lon = random.nextBoolean() ? lons[random.nextInt(lons.length)] : 360 * random.nextDouble() - 180;
            double lat = random.nextBoolean() ? lats[random.nextInt(lats.length)] : 170 * random.nextDouble() - 85;
            double h1 = offsets[random.nextInt(offsets.length)] * (random.nextBoolean() ? 1 : -1);
            double h2 = offsets[random.nextInt(offsets.length)] * (random.nextBoolean() ? 1 : -1);
            double dl = offsets[random.nextInt(offsets.length)];
            NVector b = v(lon, lat + h1), c = v(lon + dl, lat + h2);
            if (EllipsoidPredicates.samePosition(b, c)) continue;
            // an edge through b, along the larger of the offsets, so that the point lies near b on it
            double l = Math.toRadians(lon), f = Math.toRadians(lat), len = Math.toRadians(1 + 30 * random.nextDouble());
            double[] p0 = {Math.cos(f) * Math.cos(l), Math.cos(f) * Math.sin(l), Math.sin(f)};
            // the difference of the vectors, exactly, in the directions east and north: below 1e-16 rad it is
            // the rounding of the vectors rather than the offsets
            Ref.Vec vb = Ref.vec(b), vc = Ref.vec(c);
            double[] delta = {vc.x.subtract(vb.x).doubleValue(), vc.y.subtract(vb.y).doubleValue(),
                    vc.z.subtract(vb.z).doubleValue()};
            double[] east = {-Math.sin(l), Math.cos(l), 0};
            double[] north = {-Math.sin(f) * Math.cos(l), -Math.sin(f) * Math.sin(l), Math.cos(f)};
            double de = delta[0] * east[0] + delta[1] * east[1], dn = delta[0] * north[0] + delta[1] * north[1]
                    + delta[2] * north[2];
            double[] t = Math.abs(de) >= Math.abs(dn) ? east : north;
            NVector a = lonLat(p0, t, -len), d = lonLat(p0, t, len);
            NVector m = EllipsoidConstructions.bisector(a, d, b, c);
            double error = bisectorError(a, d, b, c, m);
            assertTrue("error " + error + " for " + b + " " + c, error <= EllipsoidConstructions.BISECTOR_ERROR);
            maxError = Math.max(maxError, error);
            tested++;
        }
        assertTrue(tested + " tested", tested > 300);
        assertTrue(maxError > 0.3 * EllipsoidConstructions.BISECTOR_ERROR);
    }

    // the position at angle s from p0 in the direction t
    private static NVector lonLat(double[] p0, double[] t, double s) {
        double x = p0[0] * Math.cos(s) + t[0] * Math.sin(s), y = p0[1] * Math.cos(s) + t[1] * Math.sin(s);
        double z = p0[2] * Math.cos(s) + t[2] * Math.sin(s);
        return v(Math.toDegrees(Math.atan2(y, x)), Math.toDegrees(Math.atan2(z, Math.hypot(x, y))));
    }

    private static BigDecimal sin2(Ref.Vec p, Ref.Vec q) {
        Ref.Vec c = Ref.cross(p, q);
        return c.dot(c).divide(p.dot(p).multiply(q.dot(q)), new MathContext(40));
    }

    // the exponent e with 2^e <= v < 2^(e+1), for v > 0
    private static int exponent(BigDecimal v) {
        int e = (int) Math.floor((v.precision() - v.scale() - 1) * 3.321928094887362);
        while (pow2(e).compareTo(v) > 0) e--;
        while (pow2(e + 1).compareTo(v) <= 0) e++;
        return e;
    }

    private static BigDecimal pow2(int e) {
        return e >= 0 ? BigDecimal.valueOf(2).pow(e) : BigDecimal.ONE.divide(BigDecimal.valueOf(2).pow(-e));
    }
}
