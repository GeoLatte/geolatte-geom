package org.geolatte.geom.cga.geographic;

import org.geolatte.geom.*;
import org.geolatte.geom.cga.IntersectionMatrix;
import org.geolatte.geom.cga.Location;
import org.geolatte.geom.cga.Reverse;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.geolatte.geom.builder.DSL.*;
import static org.geolatte.geom.cga.geographic.GeographicRelate.*;
import static org.geolatte.geom.crs.CoordinateReferenceSystems.WGS84;
import static org.junit.Assert.*;

public class GeographicRelateTest {

    // counterclockwise, seen from outside: the interior is the square
    private static final Polygon<G2D> SQUARE = polygon(WGS84, ring(g(0, 0), g(10, 0), g(10, 10), g(0, 10), g(0, 0)));
    // the same ring, clockwise: the interior is everything but the square
    private static final Polygon<G2D> OUTSIDE_SQUARE = Reverse.of(SQUARE);

    private static Point<G2D> pt(double lon, double lat) {
        return point(WGS84, g(lon, lat));
    }

    private static IntersectionMatrix relate(Geometry<G2D> a, Geometry<G2D> b) {
        IntersectionMatrix m = GeographicRelate.relate(a, b);
        IntersectionMatrix t = GeographicRelate.relate(b, a);
        assertEquals("relate(b, a) is the transpose of relate(a, b)", m, t.transpose());
        return m;
    }

    @Test
    public void pointsAndASquare() {
        assertEquals("0FFFFF212", relate(pt(5, 5), SQUARE).toString());
        assertEquals("FF0FFF212", relate(pt(20, 20), SQUARE).toString());
        assertEquals("F0FFFF212", relate(pt(5, 0), SQUARE).toString());
        assertEquals("F0FFFF212", relate(pt(10, 10), SQUARE).toString());
        assertTrue(within(pt(5, 5), SQUARE));
        assertTrue(touches(pt(0, 5), SQUARE));
        assertTrue(disjoint(pt(-5, 5), SQUARE));
    }

    @Test
    public void theReversedRingBoundsTheComplement() {
        assertTrue(disjoint(pt(5, 5), OUTSIDE_SQUARE));
        assertTrue(within(pt(20, 20), OUTSIDE_SQUARE));
        assertTrue(within(pt(-170, -80), OUTSIDE_SQUARE));
        assertTrue(within(pt(0, 90), OUTSIDE_SQUARE));
        assertTrue(touches(pt(5, 0), OUTSIDE_SQUARE));
        // the square and its complement share their boundary, and nothing else
        IntersectionMatrix m = relate(SQUARE, OUTSIDE_SQUARE);
        assertEquals("FF2F1F2FF", m.toString());
        assertTrue(touches(SQUARE, OUTSIDE_SQUARE));
    }

    @Test
    public void edgesAreGreatEllipticArcs() {
        // the edge from (0, 80) to (90, 80) bulges towards the pole: at longitude 45 it reaches latitude
        // atan(sqrt(2) tan 80) = 82.893
        Polygon<G2D> cap = polygon(WGS84, ring(g(0, 80), g(90, 80), g(180, 80), g(-90, 80), g(0, 80)));
        assertTrue(within(pt(0, 90), cap));
        assertTrue(within(pt(45, 85), cap));
        assertTrue(within(pt(45, 82.9), cap));
        assertTrue(disjoint(pt(45, 82.88), cap));
        assertTrue(disjoint(pt(45, 81), cap));
        assertTrue(disjoint(pt(-135, 82.88), cap));
        assertTrue(within(pt(0, 80.5), cap));
        assertTrue(touches(pt(0, 80), cap));
        assertTrue(touches(pt(-180, 80), cap));
    }

    @Test
    public void polygonAcrossTheAntimeridian() {
        Polygon<G2D> p = polygon(WGS84, ring(g(170, -10), g(-170, -10), g(-170, 10), g(170, 10), g(170, -10)));
        assertTrue(within(pt(180, 0), p));
        assertTrue(within(pt(-180, 0), p));
        assertTrue(within(pt(-175, 5), p));
        assertTrue(disjoint(pt(0, 0), p));
        assertTrue(disjoint(pt(160, 0), p));
    }

    @Test
    public void hemisphere() {
        Polygon<G2D> north = polygon(WGS84, ring(g(0, 0), g(90, 0), g(180, 0), g(-90, 0), g(0, 0)));
        assertTrue(within(pt(10, 10), north));
        assertTrue(within(pt(0, 90), north));
        assertTrue(disjoint(pt(10, -10), north));
        assertTrue(touches(pt(10, 0), north));
        assertTrue(touches(pt(-135, 0), north));
        Polygon<G2D> south = Reverse.of(north);
        assertTrue(within(pt(10, -10), south));
        assertTrue(touches(north, south));
    }

    @Test
    public void polygonWithAHole() {
        Polygon<G2D> p = polygon(WGS84,
                ring(g(0, 0), g(10, 0), g(10, 10), g(0, 10), g(0, 0)),
                ring(g(2, 2), g(2, 8), g(8, 8), g(8, 2), g(2, 2)));
        assertTrue(within(pt(1, 1), p));
        assertTrue(disjoint(pt(5, 5), p));
        assertTrue(touches(pt(2, 2), p));   // only the meridians 0, 90 and 180 are exact: use a vertex
        assertTrue(disjoint(pt(20, 5), p));
        assertTrue(contains(SQUARE, p));
        assertFalse(contains(p, SQUARE));
        Polygon<G2D> hole = polygon(WGS84, ring(g(2, 2), g(8, 2), g(8, 8), g(2, 8), g(2, 2)));
        assertTrue(touches(p, hole));
        assertTrue(equalsTopologically(SQUARE, geometrycollection(p, hole)));
    }

    @Test
    public void positionsAtThePolesAndTheAntimeridianAreTheSame() {
        assertTrue(equalsTopologically(pt(0, 90), pt(45, 90)));
        assertTrue(equalsTopologically(pt(180, 0), pt(-180, 0)));
        assertTrue(equalsTopologically(pt(-10, 20), pt(350, 20)));
        assertFalse(equalsTopologically(pt(0, 90), pt(0, -90)));
        LineString<G2D> meridians = linestring(WGS84, g(0, 80), g(0, 90), g(90, 80));
        assertTrue(touches(pt(123, 90), linestring(WGS84, g(0, 80), g(77, 90))));
        assertTrue(within(pt(-30, 90), meridians));
    }

    @Test
    public void linesAndPolygons() {
        LineString<G2D> across = linestring(WGS84, g(-5, 5), g(15, 5));
        assertTrue(crosses(across, SQUARE));
        assertEquals("101FF0212", relate(across, SQUARE).toString());
        LineString<G2D> inside = linestring(WGS84, g(2, 2), g(8, 8));
        assertTrue(within(inside, SQUARE));
        // a line along the equator, on the boundary of the square
        LineString<G2D> alongEdge = linestring(WGS84, g(2, 0), g(8, 0));
        assertTrue(touches(alongEdge, SQUARE));
        assertEquals("F1FF0F212", relate(alongEdge, SQUARE).toString());
        LineString<G2D> overlapping = linestring(WGS84, g(-5, 0), g(5, 0));
        assertEquals("F11F00212", relate(overlapping, SQUARE).toString());
    }

    @Test
    public void polygonsThatOverlapOrTouch() {
        Polygon<G2D> shifted = polygon(WGS84, ring(g(5, 5), g(15, 5), g(15, 15), g(5, 15), g(5, 5)));
        assertTrue(overlaps(SQUARE, shifted));
        assertEquals("212101212", relate(SQUARE, shifted).toString());
        Polygon<G2D> adjacent = polygon(WGS84, ring(g(10, 0), g(20, 0), g(20, 10), g(10, 10), g(10, 0)));
        assertTrue(touches(SQUARE, adjacent));
        assertEquals("FF2F11212", relate(SQUARE, adjacent).toString());
        Polygon<G2D> corner = polygon(WGS84, ring(g(10, 10), g(20, 10), g(20, 20), g(10, 20), g(10, 10)));
        assertEquals("FF2F01212", relate(SQUARE, corner).toString());
        Polygon<G2D> otherStart = polygon(WGS84, ring(g(10, 10), g(0, 10), g(0, 0), g(10, 0), g(10, 10)));
        assertTrue(equalsTopologically(SQUARE, otherStart));
    }

    @Test
    public void emptyGeometries() {
        Polygon<G2D> empty = new Polygon<>(WGS84);
        assertEquals("FFFFFF212", relate(empty, SQUARE).toString());
        assertTrue(equalsTopologically(empty, new Point<G2D>(WGS84)));
        assertTrue(disjoint(empty, SQUARE));
    }

    /**
     * Many points against many polygons: the walks between components must agree with locating each point alone, and
     * with the polygons one by one.
     */
    @Test
    public void manyComponentsAgreeWithSeparateLocations() {
        Random random = new Random(7);
        List<Polygon<G2D>> polygons = new ArrayList<>();
        for (int i = 0; i < 30; i++) {
            double lon = -180 + 360 * random.nextDouble(), lat = -70 + 140 * random.nextDouble();
            double r = 1 + 10 * random.nextDouble();
            int n = 3 + random.nextInt(8);
            boolean cw = i % 5 == 0;   // a few complements of small polygons
            G2D[] ps = new G2D[n + 1];
            for (int k = 0; k < n; k++) {
                double a = 2 * Math.PI * (cw ? n - k : k) / n;
                ps[k] = new G2D(lon + r * Math.cos(a), lat + r * Math.sin(a));
            }
            ps[n] = ps[0];
            polygons.add(polygon(WGS84, ring(ps)));
        }
        Geometry<G2D> all = new GeometryCollection<>(polygons.toArray(new Polygon[0]));
        Geometry<G2D> smallOnes = new GeometryCollection<>(polygons.stream().filter(p -> !isComplement(p))
                .toArray(Polygon[]::new));
        List<Point<G2D>> points = new ArrayList<>();
        int inside = 0, insideSmall = 0;
        for (int i = 0; i < 300; i++) {
            Point<G2D> p = pt(-180 + 360 * random.nextDouble(), Math.toDegrees(Math.asin(2 * random.nextDouble() - 1)));
            points.add(p);
            boolean in = false, inSmall = false;
            for (Polygon<G2D> polygon : polygons) {
                IntersectionMatrix m = GeographicRelate.relate(p, polygon);
                assertTrue(m.toString(), m.matches("0FFFFF212") || m.matches("FF0FFF212"));
                if (m.matches("0FFFFF212")) {
                    in = true;
                    if (!isComplement(polygon)) inSmall = true;
                }
            }
            assertEquals(in, within(p, all));
            assertEquals(inSmall, within(p, smallOnes));
            if (in) inside++;
            if (inSmall) insideSmall++;
        }
        MultiPoint<G2D> multi = new MultiPoint<>(points.toArray(new Point[0]));
        IntersectionMatrix m = relate(multi, all);
        assertEquals(inside > 0 ? 0 : IntersectionMatrix.FALSE, m.get(Location.INTERIOR, Location.INTERIOR));
        assertEquals(inside < points.size() ? 0 : IntersectionMatrix.FALSE, m.get(Location.INTERIOR, Location.EXTERIOR));
        IntersectionMatrix ms = relate(multi, smallOnes);
        assertTrue(insideSmall > 0 && insideSmall < points.size());
        assertEquals("0F0FFF212", ms.toString());
    }

    private static boolean isComplement(Polygon<G2D> p) {
        return GeographicRelate.relate(pt(0, 90), p).matches("0********")
                && GeographicRelate.relate(pt(0, -90), p).matches("0********");
    }

    // ------------------------------------------------------------------------------------------------------------
    // properties on random input

    private static G2D offsetPosition(double longitude, double latitude) {
        return new G2D(Math.IEEEremainder(longitude, 360), latitude);
    }

    // a random polygon that is convex on the ellipsoid (checked exactly), counterclockwise
    private static Polygon<G2D> randomConvex(Random random, double maxRadius) {
        while (true) {
            double lon = -180 + 360 * random.nextDouble(), lat = -80 + 160 * random.nextDouble();
            double r = 0.001 + maxRadius * random.nextDouble();
            int n = 3 + random.nextInt(6);
            double start = 2 * Math.PI * random.nextDouble();
            G2D[] ps = new G2D[n + 1];
            NVector[] vs = new NVector[n];
            for (int k = 0; k < n; k++) {
                double a = start + 2 * Math.PI * k / n + 0.5 * random.nextDouble() / n;
                double plat = Math.max(-89.9, Math.min(89.9, lat + r * Math.sin(a)));
                ps[k] = offsetPosition(lon + r * Math.cos(a) / Math.cos(Math.toRadians(lat)), plat);
                vs[k] = NVector.of(ps[k].getLon(), ps[k].getLat());
            }
            ps[n] = ps[0];
            boolean convex = true;
            for (int k = 0; k < n && convex; k++) {
                for (int j = 0; j < n && convex; j++) {
                    if (j == k || j == (k + 1) % n) continue;
                    convex = orientation(vs[k], vs[(k + 1) % n], vs[j]) > 0;
                }
            }
            if (convex) return polygon(WGS84, ring(ps));
        }
    }

    private static int orientation(NVector a, NVector b, NVector c) {
        return org.geolatte.geom.cga.geographic.exact.EllipsoidPredicates.orientation(a, b, c);
    }

    private static NVector[] vertices(Polygon<G2D> p) {
        LinearRing<G2D> ring = p.getExteriorRing();
        NVector[] vs = new NVector[ring.getNumPositions() - 1];
        for (int i = 0; i < vs.length; i++) vs[i] = NVector.of(ring.getPositionN(i).getLon(), ring.getPositionN(i).getLat());
        return vs;
    }

    // the location of p in a convex polygon smaller than a hemisphere: the intersection of the hemispheres to the
    // left of its edges
    private static String convexLocation(NVector[] vs, NVector p) {
        boolean all = true, some = false;
        for (int k = 0; k < vs.length; k++) {
            int o = orientation(vs[k], vs[(k + 1) % vs.length], p);
            if (o < 0) return "E";
            if (o == 0) some = true;
        }
        return some ? "B" : "I";
    }

    @Test
    public void pointsInConvexPolygonsMatchTheHemisphereTest() {
        Random random = new Random(3);
        for (int t = 0; t < 300; t++) {
            Polygon<G2D> p = randomConvex(random, t % 3 == 0 ? 60 : 5);
            NVector[] vs = vertices(p);
            LinearRing<G2D> ring = p.getExteriorRing();
            for (int k = 0; k < 20; k++) {
                G2D q;
                if (k < vs.length) {
                    q = ring.getPositionN(k);
                } else {
                    G2D a = ring.getPositionN(random.nextInt(vs.length));
                    double d = Math.pow(10, -12 + 13 * random.nextDouble());
                    q = offsetPosition(a.getLon() + d * (2 * random.nextDouble() - 1),
                            Math.max(-90, Math.min(90, a.getLat() + d * (2 * random.nextDouble() - 1))));
                }
                String expected = convexLocation(vs, NVector.of(q.getLon(), q.getLat()));
                IntersectionMatrix m = relate(point(WGS84, q), p);
                String actual = m.matches("0********") ? "I" : m.matches("*0*******") ? "B" : "E";
                assertEquals(q + " in " + p, expected, actual);
                IntersectionMatrix c = GeographicRelate.relate(point(WGS84, q), Reverse.of(p));
                String complement = c.matches("0********") ? "I" : c.matches("*0*******") ? "B" : "E";
                assertEquals(expected.equals("I") ? "E" : expected.equals("E") ? "I" : "B", complement);
            }
        }
    }

    // the matrix with the interior and exterior of A (rows) and/or B (columns) swapped
    private static String swap(IntersectionMatrix m, boolean rows, boolean columns) {
        Location[] ls = {Location.INTERIOR, Location.BOUNDARY, Location.EXTERIOR};
        StringBuilder sb = new StringBuilder();
        for (int a = 0; a < 3; a++) {
            for (int b = 0; b < 3; b++) {
                int sa = rows && a != 1 ? 2 - a : a, sb2 = columns && b != 1 ? 2 - b : b;
                int v = m.get(ls[sa], ls[sb2]);
                sb.append(v < 0 ? 'F' : (char) ('0' + v));
            }
        }
        return sb.toString();
    }

    private static IntersectionMatrix checked(Geometry<G2D> a, Geometry<G2D> b) {
        GeographicRelateComputer computer = new GeographicRelateComputer(GeographicElements.of(a),
                GeographicElements.of(b));
        IntersectionMatrix m = computer.compute();
        assertEquals("labelling inconsistencies", 0, computer.inconsistencies);
        assertEquals(m.transpose(), GeographicRelate.relate(b, a));
        return m;
    }

    /**
     * The complement of a polygon has the same boundary, and its interior is the exterior of the polygon: reversing
     * A (or B) swaps the interior and exterior rows (or columns) of the matrix.
     */
    @Test
    public void complementsSwapInteriorAndExterior() {
        Random random = new Random(5);
        for (int t = 0; t < 400; t++) {
            Polygon<G2D> a = randomConvex(random, 20);
            Geometry<G2D> b;
            switch (t % 4) {
                case 0:
                    b = randomConvex(random, 20);
                    break;
                case 1: {
                    // a polygon that shares vertices with a
                    LinearRing<G2D> ring = a.getExteriorRing();
                    int n = ring.getNumPositions() - 1;
                    G2D v0 = ring.getPositionN(0), v1 = ring.getPositionN(1 + random.nextInt(n - 1));
                    G2D far = offsetPosition(v0.getLon() + 30 * (random.nextDouble() - 0.5), v0.getLat() * 0.5);
                    b = polygon(WGS84, ring(v0, far, v1, v0));
                    if (!GeographicValidity.isValid(b)) b = Reverse.of((Polygon<G2D>) b);
                    break;
                }
                case 2: {
                    // a line through vertices of a, and beyond
                    LinearRing<G2D> ring = a.getExteriorRing();
                    int n = ring.getNumPositions() - 1;
                    b = linestring(WGS84, offsetPosition(ring.getPositionN(0).getLon() - 25, 0), ring.getPositionN(0),
                            ring.getPositionN(random.nextInt(n)), offsetPosition(ring.getPositionN(0).getLon() + 25, 10));
                    break;
                }
                default:
                    b = multipoint(point(WGS84, a.getExteriorRing().getPositionN(0)),
                            point(WGS84, new G2D(360 * random.nextDouble() - 180, 180 * random.nextDouble() - 90)));
            }
            IntersectionMatrix m = checked(a, b);
            Polygon<G2D> ca = Reverse.of(a);
            assertEquals(a + " / " + b, swap(m, true, false), checked(ca, b).toString());
            if (b instanceof Polygon) {
                Polygon<G2D> cb = Reverse.of((Polygon<G2D>) b);
                assertEquals(swap(m, false, true), checked(a, cb).toString());
                assertEquals(swap(m, true, true), checked(ca, cb).toString());
            }
            // a polygon and its complement cover the sphere
            Geometry<G2D> sphere = new GeometryCollection<>(new Polygon[]{a, ca});
            assertTrue(checked(b, sphere).matches("T*F**F***") || b.getDimension() < 0);
            assertEquals("FF2F1F2FF", checked(a, ca).toString());
            assertTrue(GeographicRelate.equalsTopologically(a, a));
        }
    }

    /**
     * The rings of one polygon are not tested against each other: where they touch, the nodes of one ring are made
     * nodes of the others. Here a hole touches the shell in the interior of a meridian edge, at (10, 5), and a second
     * hole touches the first at (7, 4), with every start vertex of the rings.
     */
    @Test
    public void ringsOfAPolygonThatTouch() {
        G2D[] shell = {g(0, 0), g(10, 0), g(10, 10), g(0, 10)};
        G2D[] hole1 = {g(10, 5), g(7, 4), g(7, 6)};
        G2D[] hole2 = {g(7, 4), g(4, 3), g(5, 5)};
        String[][] expected = {
                // the meridian edge, through the touch point with the shell
                {"FF2101FF2", "LINESTRING(10 2, 10 8)"},
                // the touch points
                {"FF20F1FF2", "POINT(10 5)"},
                {"FF20F1FF2", "POINT(7 4)"},
                // a triangle in the first hole, with a vertex at the touch point with the shell
                {"FF2F01212", "POLYGON((10 5, 8 5.2, 8 4.8, 10 5))"},
                // a line from outside the shell into the first hole, through the touch point
                {"FF20F1102", "LINESTRING(11 5, 10 5, 8 5)"},
                // a box over the touch point
                {"212101212", "POLYGON((9 4, 11 4, 11 6, 9 6, 9 4))"},
                // points in the second hole and in the interior
                {"FF2FF10F2", "POINT(5.3 4)"},
                {"0F2FF1FF2", "POINT(9 7)"}};
        for (int s = 0; s < shell.length; s++) {
            for (int h = 0; h < 3; h++) {
                Polygon<G2D> p = new Polygon<>(new LinearRing[]{closed(shell, s), closed(hole1, h),
                        closed(hole2, (h + 1) % 3)});
                assertTrue(GeographicValidity.isValid(p));
                for (String[] e : expected) {
                    Geometry<G2D> b = wkt(e[1]);
                    assertEquals(e[1] + " against rotation " + s + ", " + h, e[0], checked(p, b).toString());
                }
            }
        }
    }

    // the closed ring through the positions, starting at position k
    private static LinearRing<G2D> closed(G2D[] positions, int k) {
        G2D[] r = new G2D[positions.length + 1];
        for (int i = 0; i <= positions.length; i++) r[i] = positions[(i + k) % positions.length];
        return ring(WGS84, r);
    }

    @SuppressWarnings("unchecked")
    private static Geometry<G2D> wkt(String wkt) {
        return (Geometry<G2D>) org.geolatte.geom.codec.Wkt.fromWkt(wkt, WGS84);
    }

    @Test
    public void threeEdgesCrossAtThePole() {
        // the planes y = 0, x = 0 and x = y: their edges pass over the north pole, which is a vertex of none
        LineString<G2D> l1 = linestring(WGS84, g(0, 80), g(180, 80));
        LineString<G2D> l2 = linestring(WGS84, g(90, 80), g(-90, 80));
        LineString<G2D> l3 = linestring(WGS84, g(45, 80), g(-135, 80));
        assertEquals("0F1FF0102", checked(l1, l2).toString());
        assertEquals("0F1FF0102", checked(l1, multilinestring(l2, l3)).toString());
        assertEquals("1FFF0FFF2", checked(multilinestring(l1, l2, l3), multilinestring(l3, l2, l1)).toString());
        // a polygon whose boundary passes over the pole, and lines through the pole
        Polygon<G2D> p = polygon(WGS84, ring(g(180, 80), g(0, 80), g(-90, 60), g(180, 80)));
        if (!GeographicValidity.isValid(p)) p = Reverse.of(p);
        assertTrue(GeographicValidity.isValid(p));
        IntersectionMatrix m = checked(multilinestring(l2, l3), p);
        assertTrue(m.toString(), m.isCrosses());
        assertEquals(swap(m, false, true), checked(multilinestring(l2, l3), Reverse.of(p)).toString());
        assertTrue(GeographicRelate.touches(point(WGS84, g(0, 90)), p));
    }
}
