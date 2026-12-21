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
