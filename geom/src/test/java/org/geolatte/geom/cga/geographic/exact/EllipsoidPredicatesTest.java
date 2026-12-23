package org.geolatte.geom.cga.geographic.exact;

import org.geolatte.geom.SegmentIntersection;
import org.geolatte.geom.cga.geographic.NVector;
import org.junit.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.SplittableRandom;

import static org.geolatte.geom.SegmentIntersection.*;
import static org.geolatte.geom.cga.geographic.exact.EllipsoidPredicates.*;
import static org.junit.Assert.*;

/**
 * Tests the predicates on exact configurations, against BigDecimal evaluations of their polynomials on
 * near-degenerate input (which the floating point filters cannot decide), and against double precision geometry on
 * well separated input.
 */
public class EllipsoidPredicatesTest {

    private static NVector v(double lon, double lat) {
        return NVector.of(lon, lat);
    }

    // ------------------------------------------------------------------------------------------------------------
    // Orientation

    @Test
    public void orientationOfExactConfigurations() {
        assertEquals(1, orientation(v(0, 0), v(90, 0), v(0, 90)));    // north is left of an eastward edge
        assertEquals(-1, orientation(v(0, 0), v(90, 0), v(10, -1)));
        assertEquals(0, orientation(v(0, 0), v(90, 0), v(45, 0)));    // on the equator
        assertEquals(0, orientation(v(0, 0), v(90, 0), v(200, 0)));
        // on a meridian, and on the other half of it; only the meridians 0, 90 and 180 (and those of the planes
        // x = y and x = -y) are exactly planes in doubles: sincosd(30) rounds cos 30, for example
        assertEquals(0, orientation(v(90, 10), v(90, 20), v(90, -50)));
        assertEquals(0, orientation(v(90, 10), v(90, 20), v(-90, 50)));
        assertEquals(0, orientation(v(0, 10), v(0, 20), v(180, 50)));
        assertEquals(0, orientation(v(45, 10), v(45, 20), v(-135, 3)));   // the plane x = y
        assertEquals(0, orientation(v(1, 2), v(1, 2), v(3, 4)));          // coinciding positions
        assertEquals(0, orientation(v(1, 2), v(-179, -2), v(3, 4)));      // antipodal positions
        // an edge northwards along a meridian, over 1e-300 degrees: a position just east of it is to the right
        assertEquals(-1, orientation(v(10, 0), v(10, 1e-300), v(10.000000000001, 0)));
    }

    @Test
    public void orientationMatchesBigDecimal() {
        SplittableRandom rnd = new SplittableRandom(1);
        int undecidedByFilter = 0;
        for (int i = 0; i < 20000; i++) {
            NVector a = randomVector(rnd), b = randomVector(rnd);
            NVector c = i % 2 == 0 ? nearGreatCircle(rnd, a, b) : randomVector(rnd);
            int expected = Ref.det(a, b, c).signum();
            int s = orientation(a, b, c);
            assertEquals(a + " " + b + " " + c, expected, s);
            assertEquals(s, orientation(b, c, a));
            assertEquals(-s, orientation(b, a, c));
            if (expected == 0 || Math.abs(Ref.det(a, b, c).doubleValue()) < 1e-15) undecidedByFilter++;
        }
        assertTrue("too few near-degenerate cases: " + undecidedByFilter, undecidedByFilter > 1000);
    }

    /**
     * Positions with the same longitude have the same factors c and s, and so lie exactly in one plane through the
     * axis, whatever the longitude: the products with the cosine of the latitude are not rounded.
     */
    @Test
    public void meridiansAreExactGreatEllipses() {
        SplittableRandom rnd = new SplittableRandom(12);
        for (int i = 0; i < 20000; i++) {
            // a multiple of 1/8, so that the longitude of the opposite meridian is exact too
            double lon = i % 2 == 0 ? rnd.nextDouble(-180, 180) : rnd.nextInt(-8 * 180, 8 * 180) / 8.0;
            double l1 = rnd.nextDouble(-89, 60), l2 = l1 + rnd.nextDouble(1, 29), l3 = rnd.nextDouble(-90, 90);
            NVector a = v(lon, l1), b = v(lon, l2), c = v(lon, l3);
            assertEquals(0, orientation(a, b, c));
            assertEquals(0, Ref.det(a, b, c).signum());
            assertEquals(l3 >= l1 && l3 <= l2, onEdge(a, b, c));
            if (i % 2 == 1) assertEquals(0, orientation(a, b, v(lon + (lon < 0 ? 180 : -180), l3)));
            // a position to the east is to the right of the edge to the north
            NVector east = v(lon + 1e-9, (l1 + l2) / 2);
            assertEquals(-1, orientation(a, b, east));
            assertEquals(1, orientation(b, a, east));
            double mid = (l1 + l2) / 2;
            assertEquals(OVERLAPPING, edgeIntersection(a, b, v(lon, mid), v(lon, l2 + 0.5)));
            assertEquals(TOUCHING, edgeIntersection(a, b, b, v(lon, l2 + 0.5)));
            assertEquals(TOUCHING, edgeIntersection(a, b, v(lon, mid), v(lon + 1, mid)));
            assertEquals(CROSSING, edgeIntersection(a, b, v(lon - 1, mid), v(lon + 1, mid)));
            assertEquals(DISJOINT, edgeIntersection(a, b, v(lon, l2 + 0.25), v(lon, l2 + 0.5)));
            assertEquals(-1, compareAlong(a, b, v(lon, mid - 0.25), v(lon, mid)));
        }
    }

    /**
     * The sign of the filtered predicate is the exact sign, for positions on meridians and on the equator, vectors
     * of components, adjacent doubles, and products that underflow.
     */
    @Test
    public void orientationOfDegenerateTriplesMatchesBigDecimal() {
        SplittableRandom rnd = new SplittableRandom(13);
        double[] tiny = {0, 4.9e-324, 1e-310, -1e-300, 1e-290, 1e-200, -1e-17};
        int zero = 0;
        for (int i = 0; i < 100000; i++) {
            double lon = rnd.nextInt(-8 * 180, 8 * 180) / 8.0, lat = rnd.nextDouble(-80, 80);
            NVector[] t = new NVector[3];
            for (int j = 0; j < 3; j++) {
                switch (i % 5) {
                    case 0:   // on a meridian, or just off it
                        t[j] = v(step(rnd, lon), rnd.nextDouble(-90, 90));
                        break;
                    case 1:   // on the equator, or just off it
                        t[j] = v(rnd.nextDouble(-180, 180), tiny[rnd.nextInt(tiny.length)]);
                        break;
                    case 2:   // adjacent doubles
                        t[j] = v(step(rnd, lon), step(rnd, lat));
                        break;
                    case 3:   // products that underflow
                        t[j] = v(tiny[rnd.nextInt(tiny.length)], j == 0 ? lat : tiny[rnd.nextInt(tiny.length)]);
                        break;
                    default:  // a position and the vector of its rounded components
                        NVector g = j == 0 ? randomVector(rnd) : t[0];
                        t[j] = j == 1 ? new NVector(g.getX(), g.getY(), g.getZ()) : j == 2 ? randomVector(rnd) : g;
                }
            }
            int expected = Ref.det(t[0], t[1], t[2]).signum();
            assertEquals(t[0] + " " + t[1] + " " + t[2], expected, orientation(t[0], t[1], t[2]));
            assertEquals(expected, orientation(t[1], t[2], t[0]));
            assertEquals(-expected, orientation(t[1], t[0], t[2]));
            assertEquals(Ref.cross(t[0], t[1]).isZero(), samePosition(t[0], t[1]) || antipodal(t[0], t[1]));
            if (expected == 0) zero++;
        }
        assertTrue("too few degenerate cases: " + zero, zero > 10000);
    }

    /**
     * The sign of the filtered predicate is the exact sign for short edges, 10^-4 to 10^-11 degrees long, and a third
     * position within 10^-9 to 10^-17 degrees of their line in longitude and latitude: the cases that the first
     * filter leaves to the normal of the edge, and from 10^-15 or so to the exact stage.
     */
    @Test
    public void orientationOfShortEdgesMatchesBigDecimal() {
        SplittableRandom rnd = new SplittableRandom(17);
        int positive = 0, negative = 0;
        for (int i = 0; i < 100000; i++) {
            double lon = rnd.nextDouble(-180, 180), lat = rnd.nextDouble(-85, 85);
            double length = Math.pow(10, -rnd.nextDouble(4, 11)), azimuth = rnd.nextDouble(0, 2 * Math.PI);
            double dlon = length * Math.cos(azimuth), dlat = length * Math.sin(azimuth);
            double t = rnd.nextDouble(-1, 2), off = Math.pow(10, -rnd.nextDouble(9, 17)) * (rnd.nextBoolean() ? 1 : -1);
            NVector a = v(lon, lat), b = v(lon + dlon, lat + dlat);
            NVector c = v(lon + t * dlon - off * Math.sin(azimuth), lat + t * dlat + off * Math.cos(azimuth));
            if (samePosition(a, b) || samePosition(a, c) || samePosition(b, c)) continue;
            int expected = Ref.det(a, b, c).signum();
            assertEquals(a + " " + b + " " + c, expected, orientation(a, b, c));
            assertEquals(expected, orientation(c, a, b));
            assertEquals(-expected, orientation(b, a, c));
            if (expected > 0) positive++;
            if (expected < 0) negative++;
        }
        assertTrue(positive > 10000 && negative > 10000);
    }

    private static double step(SplittableRandom rnd, double x) {
        switch (rnd.nextInt(4)) {
            case 0:
                return Math.nextUp(x);
            case 1:
                return Math.nextDown(x);
            default:
                return x;
        }
    }

    @Test
    public void samePositions() {
        assertTrue(samePosition(v(0, 90), v(123, 90)));
        assertTrue(samePosition(v(180, 12), v(-180, 12)));
        // a vector of components has the direction of a position if the products of the position are exact
        assertTrue(v(0, 20).isExact());
        assertTrue(samePosition(v(0, 20), new NVector(2 * v(0, 20).getX(), 2 * v(0, 20).getY(),
                2 * v(0, 20).getZ())));
        // and not if they are rounded
        assertFalse(v(10, 20).isExact());
        assertFalse(samePosition(v(10, 20), new NVector(v(10, 20).getX(), v(10, 20).getY(), v(10, 20).getZ())));
        assertFalse(samePosition(v(10, 20), v(10, Math.nextUp(20.0))));
        assertFalse(samePosition(v(10, 20), v(-170, -20)));
        assertTrue(antipodal(v(10, 20), v(-170, -20)));
        assertTrue(antipodal(v(0, 90), v(0, -90)));
        assertFalse(antipodal(v(10, 20), v(10, 20)));
    }

    // ------------------------------------------------------------------------------------------------------------
    // Edge intersection

    @Test
    public void edgeIntersectionOfExactConfigurations() {
        assertEquals(CROSSING, edgeIntersection(v(0, 0), v(10, 0), v(5, -5), v(5, 5)));
        // the great ellipses cross at longitude -175, on the antipodal side
        assertEquals(DISJOINT, edgeIntersection(v(0, 0), v(10, 0), v(-175, -5), v(-175, 5)));
        assertEquals(TOUCHING, edgeIntersection(v(0, 0), v(10, 0), v(10, 0), v(10, 10)));
        assertEquals(TOUCHING, edgeIntersection(v(0, 0), v(10, 0), v(5, 0), v(5, 10)));        // T junction
        assertEquals(TOUCHING, edgeIntersection(v(5, 0), v(5, 10), v(0, 0), v(10, 0)));
        assertEquals(DISJOINT, edgeIntersection(v(0, 0), v(10, 0), v(20, 0), v(20, 10)));
        assertEquals(DISJOINT, edgeIntersection(v(0, 0), v(10, 0), v(-170, 0), v(-170, 10)));
        // on one great ellipse
        assertEquals(OVERLAPPING, edgeIntersection(v(0, 0), v(10, 0), v(5, 0), v(15, 0)));
        assertEquals(OVERLAPPING, edgeIntersection(v(0, 0), v(10, 0), v(15, 0), v(5, 0)));
        assertEquals(OVERLAPPING, edgeIntersection(v(0, 0), v(10, 0), v(2, 0), v(3, 0)));
        assertEquals(OVERLAPPING, edgeIntersection(v(0, 0), v(10, 0), v(10, 0), v(0, 0)));
        assertEquals(TOUCHING, edgeIntersection(v(0, 0), v(10, 0), v(10, 0), v(20, 0)));
        assertEquals(DISJOINT, edgeIntersection(v(0, 0), v(10, 0), v(20, 0), v(30, 0)));
        assertEquals(DISJOINT, edgeIntersection(v(0, 0), v(10, 0), v(-170, 0), v(-160, 0)));
        assertEquals(TOUCHING, edgeIntersection(v(0, 0), v(170, 0), v(170, 0), v(-30, 0)));
        // across the pole and the antimeridian
        assertEquals(CROSSING, edgeIntersection(v(0, 80), v(180, 80), v(90, 85), v(-90, 85)));
        assertEquals(TOUCHING, edgeIntersection(v(0, 80), v(180, 80), v(45, 90), v(45, 85)));
        assertEquals(CROSSING, edgeIntersection(v(170, 0), v(-170, 0), v(180, -1), v(-180, 1)));
    }

    @Test
    public void degenerateEdgesAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> edgeIntersection(v(1, 1), v(1, 1), v(0, 0), v(1, 0)));
        assertThrows(IllegalArgumentException.class, () -> edgeIntersection(v(0, 0), v(1, 0), v(0, 90), v(50, 90)));
        assertThrows(IllegalArgumentException.class, () -> edgeIntersection(v(0, 0), v(180, 0), v(0, 1), v(1, 0)));
        assertThrows(IllegalArgumentException.class, () -> onEdge(v(5, 5), v(5, 5), v(0, 0)));
    }

    /**
     * The sign rule of edgeIntersection against an independent formulation: the edges cross if one of
     * &plusmn;(a &times; b) &times; (c &times; d) is a positive combination of a and b, and of c and d.
     */
    @Test
    public void edgeIntersectionMatchesBigDecimal() {
        SplittableRandom rnd = new SplittableRandom(2);
        int[] counts = new int[4];
        for (int i = 0; i < 20000; i++) {
            NVector a = randomVector(rnd), b = nearby(rnd, a), c, d;
            switch (i % 5) {
                case 4:   // all on the equator, so that edges can overlap
                    a = v(rnd.nextInt(-8, 8), 0);
                    b = v(rnd.nextInt(-8, 8), 0);
                    c = v(rnd.nextInt(-8, 8), 0);
                    d = v(rnd.nextInt(-8, 8), 0);
                    break;
                case 0:   // c near the edge, d anywhere nearby
                    c = nearGreatCircle(rnd, a, b);
                    d = nearby(rnd, c);
                    break;
                case 1:   // an endpoint shared
                    c = rnd.nextBoolean() ? a : b;
                    d = nearby(rnd, c);
                    break;
                case 2:   // nearly the same great ellipse
                    c = nearGreatCircle(rnd, a, b);
                    d = nearGreatCircle(rnd, a, b);
                    break;
                default:
                    c = nearby(rnd, a);
                    d = nearby(rnd, b);
            }
            if (Ref.cross(a, b).isZero() || Ref.cross(c, d).isZero()) continue;
            SegmentIntersection s = edgeIntersection(a, b, c, d);
            counts[s.ordinal()]++;
            assertEquals(s, edgeIntersection(c, d, a, b));
            assertEquals(s, edgeIntersection(b, a, d, c));
            Ref.Vec x = Ref.cross(Ref.cross(a, b), Ref.cross(c, d));
            if (!x.isZero()) {
                boolean crossing = Ref.strictlyInside(x, a, b) && Ref.strictlyInside(x, c, d)
                        || Ref.strictlyInside(x.negate(), a, b) && Ref.strictlyInside(x.negate(), c, d);
                if (crossing) assertEquals(CROSSING, s);
                else assertNotEquals(a + " " + b + " " + c + " " + d, CROSSING, s);
            }
        }
        for (int count : counts) assertTrue(Arrays.toString(counts), count > 100);
    }

    @Test
    public void positionsOnAnEdge() {
        assertTrue(EllipsoidPredicates.onEdge(v(0, 0), v(10, 0), v(5, 0)));
        assertTrue(EllipsoidPredicates.onEdge(v(0, 0), v(10, 0), v(10, 0)));
        assertFalse(EllipsoidPredicates.onEdge(v(0, 0), v(10, 0), v(11, 0)));
        assertFalse(EllipsoidPredicates.onEdge(v(0, 0), v(10, 0), v(-175, 0)));
        assertFalse(EllipsoidPredicates.onEdge(v(0, 0), v(10, 0), v(5, 1e-300)));
        assertTrue(EllipsoidPredicates.onEdge(v(0, 80), v(180, 80), v(77, 90)));
    }

    // ------------------------------------------------------------------------------------------------------------
    // Directions around a position

    @Test
    public void directionsAroundAPosition() {
        // counterclockwise from north, seen from outside: north, west, south, east
        assertSorted(v(0, 0), v(0, 10), v(-10, 0), v(0, -10), v(10, 0));
        assertEquals(0, compareDirections(v(0, 0), v(0, 10), v(0, 20)));
        assertEquals(0, compareDirections(v(0, 0), v(-10, 0), v(-170, 0)));
        // at the north pole: from longitude 0, counterclockwise seen from above
        assertSorted(v(0, 90), v(0, 80), v(90, 80), v(180, 89), v(-90, 10));
        assertSorted(v(0, -90), v(0, -80), v(-90, -80), v(180, -89), v(90, -10));
        assertThrows(IllegalArgumentException.class, () -> compareDirections(v(1, 1), v(1, 1), v(2, 2)));
        assertThrows(IllegalArgumentException.class, () -> compareDirections(v(1, 1), v(2, 2), v(-179, -1)));
    }

    private static void assertSorted(NVector o, NVector... ordered) {
        for (int i = 0; i < ordered.length; i++) {
            for (int j = 0; j < ordered.length; j++) {
                assertEquals(i + " " + j, Integer.signum(Integer.compare(i, j)),
                        Integer.signum(compareDirections(o, ordered[i], ordered[j])));
            }
        }
    }

    @Test
    public void directionsMatchAzimuths() {
        SplittableRandom rnd = new SplittableRandom(3);
        for (int k = 0; k < 300; k++) {
            NVector o = randomVector(rnd);
            List<NVector> around = new ArrayList<>();
            for (int i = 0; i < 20; i++) around.add(rnd.nextInt(4) == 0 ? nearby(rnd, o) : randomVector(rnd));
            around.removeIf(a -> samePosition(o, a) || antipodal(o, a));
            List<NVector> sorted = new ArrayList<>(around);
            sorted.sort((a, b) -> compareDirections(o, a, b));
            for (int i = 1; i < sorted.size(); i++) {
                double p = angleFromNorth(o, sorted.get(i - 1)), q = angleFromNorth(o, sorted.get(i));
                // directions within the error of the reference computation of north are ambiguous
                boolean ambiguous = Math.min(p, 2 * Math.PI - p) < 1e-9 || Math.min(q, 2 * Math.PI - q) < 1e-9;
                if (!ambiguous && Math.abs(p - q) > 1e-9) assertTrue(p + " " + q, p < q);
            }
        }
    }

    // the angle in [0, 2 pi) of the direction from o to a, counterclockwise from north seen from outside. The
    // tangents are computed exactly: for a position close to o, the rounding of the components would turn them
    private static double angleFromNorth(NVector o, NVector a) {
        Ref.Vec ov = Ref.vec(o);
        Ref.Vec ref = o.isPole() ? new Ref.Vec(BigDecimal.ONE, BigDecimal.ZERO, BigDecimal.ZERO)
                : new Ref.Vec(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ONE);
        // the tangent at o towards v is (o x v) x o
        Ref.Vec ta = Ref.cross(Ref.cross(ov, Ref.vec(a)), ov), tr = Ref.cross(Ref.cross(ov, ref), ov);
        double sin = Ref.cross(tr, ta).dot(ov).doubleValue() / norm(vec(o)), cos = tr.dot(ta).doubleValue();
        double angle = Math.atan2(sin, cos);
        return angle < 0 ? angle + 2 * Math.PI : angle;
    }

    // ------------------------------------------------------------------------------------------------------------
    // Along an edge

    @Test
    public void alongAnEdgeOnTheEquator() {
        NVector a = v(0, 0), b = v(90, 0);
        assertEquals(-1, compareAlong(a, b, v(10, 0), v(20, 0)));
        assertEquals(1, compareAlong(a, b, v(20, 0), v(10, 0)));
        assertEquals(0, compareAlong(a, b, v(20, 0), v(20, 0)));
        assertEquals(0, compareAlong(a, b, v(45, 5), v(45, -7)));       // the same projection (x = y)
        assertEquals(-1, compareAlong(b, a, v(20, 0), v(10, 0)));
        // crossings with meridians, and a position
        assertEquals(-1, compareAlong(a, b, v(10, -1), v(10, 1), v(20, 1), v(20, -1)));
        assertEquals(1, compareAlong(a, b, v(30, -1), v(30, 1), v(20, 1), v(20, -1)));
        assertEquals(0, compareAlong(a, b, v(20, -1), v(20, 1), v(20, 1), v(20, -1)));
        assertEquals(-1, compareAlong(a, b, v(15, 3), v(20, 1), v(20, -1)));
        assertEquals(0, compareAlong(a, b, v(45, 3), v(45, 1), v(45, -1)));
        assertEquals(1, compareAlong(a, b, v(25, 0), v(20, 1), v(20, -1)));
        assertThrows(IllegalArgumentException.class, () -> compareAlong(a, b, v(15, 3), v(100, 1), v(100, -1)));
    }

    /**
     * EdgeOrder compares as compareAlong, and its keys order the points: disjoint keys are in the order of the
     * points, and points at the same place have overlapping keys. The edges are on the equator, on a meridian and
     * in general position; the points are crossings with edges through a few common points (several crossings at
     * the same place), crossings in general position, and positions on the edge.
     */
    @Test
    public void edgeOrderComparesAsCompareAlong() {
        SplittableRandom random = new SplittableRandom(23);
        for (int k = 0; k < 300; k++) {
            NVector a, b;
            int kind = k % 3;
            if (kind == 0) {
                double lon = random.nextDouble(-170, 0);
                a = v(lon, 0);
                b = v(lon + random.nextDouble(1e-6, 170), 0);
            } else if (kind == 1) {
                double lon = random.nextDouble(-180, 180), lat = random.nextDouble(-80, 70);
                a = v(lon, lat);
                b = v(lon, lat + random.nextDouble(1e-6, 89.9 - lat));
            } else {
                a = v(random.nextDouble(-180, 180), random.nextDouble(-80, 80));
                double scale = Math.pow(10, random.nextDouble(-6, 1.5));
                b = v(a.getLon() + scale * random.nextDouble(-1, 1), clamp(a.getLat() + scale * random.nextDouble(-1, 1)));
                if (samePosition(a, b) || antipodal(a, b)) continue;
            }
            EdgeOrder order = new EdgeOrder(a, b);
            List<EdgeOrder.Point> points = new ArrayList<>();
            List<String> labels = new ArrayList<>();
            List<NVector[]> crossings = new ArrayList<>();
            List<NVector> positions = new ArrayList<>();
            // exact points on the equator or the meridian: positions, and the ends of edges across them
            int common = kind < 2 ? 1 + random.nextInt(4) : 0;
            for (int c = 0; c < common; c++) {
                double f = random.nextDouble(0.01, 0.99);
                NVector p = kind == 0 ? v(a.getLon() + f * (b.getLon() - a.getLon()), 0)
                        : v(a.getLon(), a.getLat() + f * (b.getLat() - a.getLat()));
                positions.add(p);
                for (int e = 0; e < 1 + random.nextInt(4); e++) {
                    double d = Math.pow(10, random.nextDouble(-7, 0)), angle = random.nextDouble(0.1, Math.PI - 0.1);
                    // an edge through p, from one side of the edge a-b to the other, along a meridian or a slope
                    NVector c1, c2;
                    if (kind == 0) {
                        double dl = e == 0 ? 0 : d * Math.cos(angle);
                        c1 = v(p.getLon() - dl, -d * Math.sin(angle));
                        c2 = v(p.getLon() + dl, d * Math.sin(angle));
                    } else {
                        c1 = v(p.getLon() - d, p.getLat());
                        c2 = v(p.getLon() + d, p.getLat());
                    }
                    if (edgeIntersection(a, b, c1, c2) == CROSSING) crossings.add(new NVector[]{c1, c2});
                }
            }
            // crossings in general position
            for (int c = 0; c < 6; c++) {
                double f = random.nextDouble(0.02, 0.98), d = Math.pow(10, random.nextDouble(-8, 0.5));
                NVector m = v(a.getLon() + f * (b.getLon() - a.getLon()), clamp(a.getLat() + f * (b.getLat() - a.getLat())));
                NVector c1 = v(m.getLon() + d * random.nextDouble(-1, 1), clamp(m.getLat() + d * random.nextDouble(-1, 1)));
                NVector c2 = v(2 * m.getLon() - c1.getLon(), clamp(2 * m.getLat() - c1.getLat()));
                if (!samePosition(c1, c2) && edgeIntersection(a, b, c1, c2) == CROSSING) crossings.add(new NVector[]{c1, c2});
            }
            for (NVector p : positions) {
                points.add(order.position(p));
                labels.add("p");
            }
            for (NVector[] c : crossings) {
                points.add(order.crossing(c[0], c[1]));
                labels.add("x");
            }
            for (int i = 0; i < points.size(); i++) {
                for (int j = 0; j < points.size(); j++) {
                    EdgeOrder.Point x = points.get(i), y = points.get(j);
                    int expected;
                    if (i < positions.size() && j < positions.size()) {
                        expected = compareAlong(a, b, positions.get(i), positions.get(j));
                    } else if (i < positions.size()) {
                        NVector[] c = crossings.get(j - positions.size());
                        expected = compareAlong(a, b, positions.get(i), c[0], c[1]);
                    } else if (j < positions.size()) {
                        NVector[] c = crossings.get(i - positions.size());
                        expected = -compareAlong(a, b, positions.get(j), c[0], c[1]);
                    } else {
                        NVector[] c = crossings.get(i - positions.size()), e = crossings.get(j - positions.size());
                        expected = compareAlong(a, b, c[0], c[1], e[0], e[1]);
                    }
                    String where = labels.get(i) + i + " " + labels.get(j) + j + " on " + a + " - " + b;
                    assertEquals(where, expected, order.compare(x, y));
                    if (x.hi() < y.lo()) assertEquals(where, -1, expected);
                    if (expected == 0) assertTrue(where, x.lo() <= y.hi() && y.lo() <= x.hi());
                    assertTrue(where, x.lo() <= x.hi());
                }
                // the keys decide: they are narrow (a key without bounds is [0, 2])
                assertTrue(labels.get(i) + i + " on " + a + " - " + b, points.get(i).hi() - points.get(i).lo() < 1e-12);
            }
        }
    }

    /**
     * The key bounds contain the pseudo-angle 1 - C / (|C| + S) of every point of the box, computed exactly; without
     * S > 0 they are [0, 2].
     */
    @Test
    public void edgeOrderKeysEncloseThePseudoAngle() {
        SplittableRandom random = new SplittableRandom(29);
        java.math.MathContext mc = new java.math.MathContext(60);
        for (int k = 0; k < 20000; k++) {
            double scale = Math.pow(2, random.nextInt(-600, 600));
            double c0 = scale * random.nextDouble(-2, 2), c1 = c0 + scale * random.nextDouble() * (k % 2 == 0 ? 1 : 1e-12);
            double s0 = scale * random.nextDouble(k % 7 == 0 ? -0.5 : 0, 2), s1 = s0 + scale * random.nextDouble();
            double lo = EdgeOrder.keyLo(c0, c1, s0, s1), hi = EdgeOrder.keyHi(c0, c1, s0, s1);
            if (!(s0 > 0)) {
                assertEquals(0, lo, 0);
                assertEquals(2, hi, 0);
                continue;
            }
            for (int i = 0; i < 4; i++) {
                // the corners, and points inside
                double c = i == 0 ? c0 : i == 1 ? c1 : c0 + random.nextDouble() * (c1 - c0);
                double s = i == 0 ? s1 : i == 1 ? s0 : s0 + random.nextDouble() * (s1 - s0);
                c = Math.min(Math.max(c, c0), c1);
                s = Math.min(Math.max(s, s0), s1);
                BigDecimal bc = new BigDecimal(c), bs = new BigDecimal(s);
                BigDecimal key = BigDecimal.ONE.subtract(bc.divide(bc.abs().add(bs), mc));
                assertTrue(key + " below " + lo, new BigDecimal(lo).compareTo(key) <= 0);
                assertTrue(key + " above " + hi, new BigDecimal(hi).compareTo(key) >= 0);
            }
        }
    }

    private static double clamp(double lat) {
        return Math.max(-89.9, Math.min(89.9, lat));
    }

    @Test
    public void alongMatchesBigDecimal() {
        SplittableRandom rnd = new SplittableRandom(4);
        int tested = 0;
        for (int i = 0; i < 20000 && tested < 3000; i++) {
            NVector a = randomVector(rnd), b = nearby(rnd, a);
            if (Ref.cross(a, b).isZero()) continue;
            NVector c = nearGreatCircle(rnd, a, b), d = crossingPartner(rnd, a, b, c);
            NVector e = rnd.nextInt(3) == 0 ? c : nearGreatCircle(rnd, a, b), f = crossingPartner(rnd, a, b, e);
            if (d == null || f == null) continue;
            tested++;
            Ref.Vec n = Ref.cross(a, b);
            Ref.Vec x1 = Ref.cross(n, Ref.cross(c, d)).times(orientation(c, d, a));
            Ref.Vec x2 = Ref.cross(n, Ref.cross(e, f)).times(orientation(e, f, a));
            assertEquals(-Ref.cross(x1, x2).dot(n).signum(), compareAlong(a, b, c, d, e, f));
            NVector p = rnd.nextBoolean() ? c : nearGreatCircle(rnd, a, b);
            assertEquals(-Ref.cross(Ref.vec(p), x2).dot(n).signum(), compareAlong(a, b, p, e, f));
            assertEquals(-Ref.cross(Ref.vec(p), Ref.vec(e)).dot(n).signum(), compareAlong(a, b, p, e));
        }
        assertTrue(tested >= 3000);
    }

    // a position d such that c-d crosses a-b, or null
    private static NVector crossingPartner(SplittableRandom rnd, NVector a, NVector b, NVector c) {
        for (int k = 0; k < 10; k++) {
            NVector d = nearby(rnd, c);
            if (!Ref.cross(c, d).isZero() && edgeIntersection(a, b, c, d) == CROSSING) return d;
        }
        return null;
    }

    // ------------------------------------------------------------------------------------------------------------
    // Distances

    @Test
    public void distancesOfExactConfigurations() {
        assertEquals(0, compareDistances(v(0, 0), v(10, 0), v(-10, 0)));
        assertEquals(0, compareDistances(v(0, 0), v(0, 10), v(0, -10)));
        assertEquals(-1, compareDistances(v(0, 0), v(0, 10), v(0, -11)));
        assertEquals(1, compareDistances(v(0, 0), v(170, 0), v(100, 0)));    // obtuse angles
        assertEquals(0, compareDistances(v(0, 0), v(90, 0), v(0, 90)));
        assertEquals(-1, compareDistances(v(0, 0), v(89, 0), v(0, 90)));
        assertEquals(0, compareDistance(v(0, 0), v(90, 0), 1));
        assertEquals(1, compareDistance(v(0, 0), v(90, 0), 0.999));
        assertEquals(1, compareDistance(v(0, 0), v(91, 0), 1));
        assertEquals(0, compareDistance(v(0, 0), v(0, 0), 0));
        assertEquals(1, compareDistance(v(0, 0), v(0, 1e-300), 0));
        assertEquals(0, compareDistance(v(0, 0), v(45, 0), 0.5));             // x = y: sin^2 = 1/2 exactly
        assertEquals(1, compareDistance(v(0, 0), v(45, 0), 0.4999999999999999));
        assertThrows(IllegalArgumentException.class, () -> compareDistance(v(0, 0), v(1, 0), 1.5));
        // the edge on the equator from 0 to 10
        // (0, 45) is (s, 0, s): at an angle with sin^2 = 1/2 exactly from the plane of the edge
        assertEquals(0, compareEdgeDistance(v(0, 45), v(-10, 0), v(10, 0), 0.5));
        assertEquals(1, compareEdgeDistance(v(0, 45), v(-10, 0), v(10, 0), 0.4999999999999999));
        assertEquals(-1, compareEdgeDistance(v(5, 29), v(0, 0), v(10, 0), 0.25));
        assertEquals(1, compareEdgeDistance(v(40, 0), v(0, 0), v(10, 0), 0.2));    // beyond the end: 30 degrees
        assertEquals(-1, compareEdgeDistance(v(40, 0), v(0, 0), v(10, 0), 0.3));
        assertEquals(0, compareEdgeDistance(v(7, 0), v(0, 0), v(10, 0), 0));
        assertEquals(1, compareEdgeDistance(v(-175, 0), v(0, 0), v(10, 0), 1));    // farther than 90 degrees
    }

    @Test
    public void distancesMatchBigDecimal() {
        SplittableRandom rnd = new SplittableRandom(5);
        for (int i = 0; i < 20000; i++) {
            NVector x = randomVector(rnd), a = nearby(rnd, x), b;
            if (i % 2 == 0) {
                // b nearly as far from x as a: mirrored through a meridian plane through x, with rounding
                double dl = a.getLon() - x.getLon();
                b = v(x.getLon() - dl, a.getLat());
            } else {
                b = nearby(rnd, x);
            }
            assertEquals(Ref.compareDistances(x, a, b), compareDistances(x, a, b));
            assertEquals(-compareDistances(x, a, b), compareDistances(x, b, a));
            // a radius close to the angle
            double angle = angle(x, a);
            double sin = Math.sin(angle * (1 + rnd.nextDouble(-1e-15, 1e-15)));
            double sin2 = Math.min(1, sin * sin);
            assertEquals(Ref.compareDistance(x, a, sin2), compareDistance(x, a, sin2));
        }
    }

    @Test
    public void edgeDistancesMatchSampling() {
        SplittableRandom rnd = new SplittableRandom(6);
        for (int i = 0; i < 3000; i++) {
            NVector a = randomVector(rnd), b = nearby(rnd, a), x = nearby(rnd, rnd.nextBoolean() ? a : b);
            if (Ref.cross(a, b).isZero()) continue;
            double d = edgeDistanceBySampling(x, a, b);
            // the reference has an absolute error of a few 1e-16 rad
            if (d > Math.PI / 2 * 0.99 || d < 1e-7) continue;
            double smaller = Math.sin(d * (1 - 1e-6)), larger = Math.sin(d * (1 + 1e-6));
            assertEquals(1, compareEdgeDistance(x, a, b, smaller * smaller));
            assertEquals(-1, compareEdgeDistance(x, a, b, larger * larger));
            // the exact stage on a radius near the distance
            double sin = Math.sin(d);
            assertEquals(Ref.compareEdgeDistance(x, a, b, sin * sin), compareEdgeDistance(x, a, b, sin * sin));
        }
    }

    // the distance from x to the edge a-b: the minimum over the edge, by golden section search on the slerp
    // parameter (the distance is unimodal along an edge shorter than half a turn)
    private static double edgeDistanceBySampling(NVector x, NVector a, NVector b) {
        double[] ua = unit(a), ub = unit(b), ux = unit(x);
        double omega = Math.atan2(norm(crossD(ua, ub)), dot(ua, ub));
        double lo = 0, hi = 1, g = (Math.sqrt(5) - 1) / 2;
        for (int k = 0; k < 200; k++) {
            double m1 = hi - g * (hi - lo), m2 = lo + g * (hi - lo);
            if (angleTo(ux, slerp(ua, ub, omega, m1)) < angleTo(ux, slerp(ua, ub, omega, m2))) hi = m2;
            else lo = m1;
        }
        double t = (lo + hi) / 2;
        return Math.min(angleTo(ux, slerp(ua, ub, omega, t)), Math.min(angleTo(ux, ua), angleTo(ux, ub)));
    }

    private static double[] slerp(double[] a, double[] b, double omega, double t) {
        double s = Math.sin(omega);
        return plus(scale(a, Math.sin((1 - t) * omega) / s), scale(b, Math.sin(t * omega) / s));
    }

    // ------------------------------------------------------------------------------------------------------------
    // Random input

    // a position on the grid, or a constructed vector
    // ------------------------------------------------------------------------------------------------------------
    // Directions at a crossing point

    @Test
    public void directionsAtACrossingOfExactPlanes() {
        // the planes z = 0, y = 0 and y = z meet in (1, 0, 0); seen from outside, the direction of a-b (east, +y) has
        // angle 0, and north (+z) has angle 90 degrees
        NVector a = new NVector(1, -0.5, 0), b = new NVector(1, 0.5, 0);
        NVector c = new NVector(1, 0, -0.5), d = new NVector(1, 0, 0.5);
        NVector e = new NVector(1, -0.5, -0.5), f = new NVector(1, 0.5, 0.5);
        // at 0, 45, 90, 180, 225 and 270 degrees
        NVector[][] ends = {{a, b}, {e, f}, {c, d}, {b, a}, {f, e}, {d, c}};
        for (int i = 0; i < 6; i++) {
            for (int j = 0; j < 6; j++) {
                NVector[] p = ends[i], q = ends[j];
                assertEquals(Integer.compare(i, j),
                        Integer.signum(compareDirectionsAtCrossing(a, b, c, d, p[0], p[1], q[0], q[1])));
                // from the direction of e-f, at 45 degrees
                assertEquals(Integer.compare((i + 5) % 6, (j + 5) % 6),
                        Integer.signum(compareDirectionsAtCrossing(e, f, c, d, p[0], p[1], q[0], q[1])));
                // at the vertex (1, 0, 0): from north, at 90 degrees
                NVector x = new NVector(1, 0, 0);
                assertEquals(Integer.compare((i + 4) % 6, (j + 4) % 6), Integer.signum(compareDirections(x, p[1], q[1])));
            }
        }
    }

    @Test
    public void directionsAtRandomCrossings() {
        SplittableRandom rnd = new SplittableRandom(11);
        int tested = 0;
        while (tested < 2000) {
            NVector a = randomVector(rnd), b = randomVector(rnd), c = randomVector(rnd), d = randomVector(rnd);
            if (rnd.nextBoolean()) {
                // nearly the same great ellipse
                c = nearby(rnd, a);
                d = nearby(rnd, b);
            }
            if (samePosition(a, b) || antipodal(a, b) || samePosition(c, d) || antipodal(c, d)) continue;
            if (edgeIntersection(a, b, c, d) != CROSSING) continue;
            tested++;
            boolean dLeft = orientation(a, b, d) > 0;
            NVector[][] expected = {{a, b}, dLeft ? new NVector[]{c, d} : new NVector[]{d, c}, {b, a},
                    dLeft ? new NVector[]{d, c} : new NVector[]{c, d}};
            List<NVector[]> ends = new ArrayList<>(Arrays.asList(expected[3], expected[1], expected[2], expected[0]));
            NVector fa = a, fb = b, fc = c, fd = d;
            ends.sort((p, q) -> compareDirectionsAtCrossing(fa, fb, fc, fd, p[0], p[1], q[0], q[1]));
            for (int i = 0; i < 4; i++) assertSame(expected[i], ends.get(i));
            assertEquals(0, compareDirectionsAtCrossing(a, b, c, d, c, d, c, d));
        }
    }

    static NVector randomVector(SplittableRandom rnd) {
        switch (rnd.nextInt(6)) {
            case 0:
                return v(rnd.nextInt(-180, 181), rnd.nextInt(-90, 91));
            case 1: {
                NVector g = v(rnd.nextDouble(-180, 180), Math.toDegrees(Math.asin(rnd.nextDouble(-1, 1))));
                double s = Math.scalb(1.0, rnd.nextInt(-2, 2));
                double[] c = {g.getX() * s, g.getY() * s, g.getZ() * s};
                double max = Math.max(Math.abs(c[0]), Math.max(Math.abs(c[1]), Math.abs(c[2])));
                return max >= 0.25 && max <= 2 ? new NVector(c[0], c[1], c[2]) : g;
            }
            default:
                return v(rnd.nextDouble(-180, 180), Math.toDegrees(Math.asin(rnd.nextDouble(-1, 1))));
        }
    }

    // a position at a random distance from 1e-12 to 30 degrees of p
    static NVector nearby(SplittableRandom rnd, NVector p) {
        double d = Math.pow(10, rnd.nextDouble(-12, 1.5));
        double lat = Math.max(-90, Math.min(90, p.getLat() + rnd.nextDouble(-d, d)));
        return v(p.getLon() + rnd.nextDouble(-d, d), lat);
    }

    // a grid position very close to the great ellipse of a and b: a combination of a and b, rounded to the grid
    static NVector nearGreatCircle(SplittableRandom rnd, NVector a, NVector b) {
        double t = rnd.nextDouble(-0.5, 1.5);
        double x = a.getX() * (1 - t) + b.getX() * t, y = a.getY() * (1 - t) + b.getY() * t,
                z = a.getZ() * (1 - t) + b.getZ() * t;
        if (Math.abs(x) + Math.abs(y) + Math.abs(z) < 1e-3) return a;
        return v(NVector.toLongitude(x, y), NVector.toLatitude(x, y, z));
    }

    // ------------------------------------------------------------------------------------------------------------
    // Double precision vector helpers

    private static double[] vec(NVector v) {
        return new double[]{v.getX(), v.getY(), v.getZ()};
    }

    private static double[] unit(NVector v) {
        double[] a = vec(v);
        return scale(a, 1 / norm(a));
    }

    private static double angle(NVector p, NVector q) {
        return angleTo(unit(p), unit(q));
    }

    private static double angleTo(double[] p, double[] q) {
        return Math.atan2(norm(crossD(p, q)), dot(p, q));
    }

    private static double dot(double[] a, double[] b) {
        return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
    }

    private static double[] crossD(double[] a, double[] b) {
        return new double[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    private static double norm(double[] a) {
        return Math.sqrt(dot(a, a));
    }

    private static double[] scale(double[] a, double s) {
        return new double[]{a[0] * s, a[1] * s, a[2] * s};
    }

    private static double[] plus(double[] a, double[] b) {
        return new double[]{a[0] + b[0], a[1] + b[1], a[2] + b[2]};
    }

    private static double[] minus(double[] a, double[] b) {
        return new double[]{a[0] - b[0], a[1] - b[1], a[2] - b[2]};
    }

    // ------------------------------------------------------------------------------------------------------------

    /**
     * Exact vector arithmetic with BigDecimal, and the reference formulas.
     */
    static final class Ref {

        static final class Vec {
            final BigDecimal x, y, z;

            Vec(BigDecimal x, BigDecimal y, BigDecimal z) {
                this.x = x;
                this.y = y;
                this.z = z;
            }

            BigDecimal dot(Vec o) {
                return x.multiply(o.x).add(y.multiply(o.y)).add(z.multiply(o.z));
            }

            Vec times(int s) {
                BigDecimal f = BigDecimal.valueOf(s);
                return new Vec(x.multiply(f), y.multiply(f), z.multiply(f));
            }

            Vec negate() {
                return times(-1);
            }

            boolean isZero() {
                return x.signum() == 0 && y.signum() == 0 && z.signum() == 0;
            }
        }

        static Vec vec(NVector v) {
            // the exact components: the products of the factors
            BigDecimal r = new BigDecimal(v.getR());
            return new Vec(r.multiply(new BigDecimal(v.getC())), r.multiply(new BigDecimal(v.getS())),
                    new BigDecimal(v.getZ()));
        }

        static Vec cross(Vec a, Vec b) {
            return new Vec(a.y.multiply(b.z).subtract(a.z.multiply(b.y)), a.z.multiply(b.x).subtract(a.x.multiply(b.z)),
                    a.x.multiply(b.y).subtract(a.y.multiply(b.x)));
        }

        static Vec cross(NVector a, NVector b) {
            return cross(vec(a), vec(b));
        }

        static BigDecimal det(NVector a, NVector b, NVector c) {
            return vec(a).dot(cross(b, c));
        }

        // is x = alpha a + beta b + gamma (a x b) with alpha, beta > 0 and gamma = 0?
        static boolean strictlyInside(Vec x, NVector a, NVector b) {
            Vec va = vec(a), vb = vec(b), n = cross(va, vb);
            return x.dot(n).signum() == 0 && cross(x, vb).dot(n).signum() > 0 && cross(va, x).dot(n).signum() > 0;
        }

        static int compareDistances(NVector x, NVector a, NVector b) {
            Vec vx = vec(x), va = vec(a), vb = vec(b);
            BigDecimal da = vx.dot(va), db = vx.dot(vb);
            if (da.signum() != db.signum()) return da.signum() > db.signum() ? -1 : 1;
            int s = db.pow(2).multiply(va.dot(va)).subtract(da.pow(2).multiply(vb.dot(vb))).signum();
            return da.signum() >= 0 ? s : -s;
        }

        static int compareDistance(NVector x, NVector y, double sin2) {
            Vec vx = vec(x), vy = vec(y);
            int d = vx.dot(vy).signum();
            if (d < 0) return 1;
            if (d == 0) return sin2 == 1 ? 0 : 1;
            Vec c = cross(vx, vy);
            return c.dot(c).subtract(new BigDecimal(sin2).multiply(vx.dot(vx)).multiply(vy.dot(vy))).signum();
        }

        static int compareEdgeDistance(NVector x, NVector a, NVector b, double sin2) {
            Vec vx = vec(x), va = vec(a), vb = vec(b), n = cross(va, vb);
            if (cross(vx, vb).dot(n).signum() >= 0 && cross(va, vx).dot(n).signum() >= 0) {
                return vx.dot(n).pow(2).subtract(new BigDecimal(sin2).multiply(vx.dot(vx)).multiply(n.dot(n)))
                        .signum();
            }
            return Math.min(compareDistance(x, a, sin2), compareDistance(x, b, sin2));
        }
    }
}
