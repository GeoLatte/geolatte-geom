package org.geolatte.geom.cga.geographic;

import org.geolatte.geom.*;
import org.geolatte.geom.cga.Grid;
import org.geolatte.geom.cga.Reverse;
import org.geolatte.geom.crs.CoordinateReferenceSystem;
import org.geolatte.geom.crs.Units;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.geolatte.geom.builder.DSL.*;
import static org.geolatte.geom.cga.geographic.GeographicOverlay.*;
import static org.geolatte.geom.crs.CoordinateReferenceSystems.WGS84;
import static org.junit.Assert.*;

public class GeographicComplementTest {

    private static final double FULL = 4 * Math.PI;

    private static Polygon<G2D> box(double lon0, double lat0, double lon1, double lat1) {
        return polygon(WGS84, ring(g(lon0, lat0), g(lon1, lat0), g(lon1, lat1), g(lon0, lat1), g(lon0, lat0)));
    }

    // a square with a square hole
    private static Polygon<G2D> withHole(double lon0, double lat0, double size) {
        double h = size / 4;
        return polygon(WGS84,
                ring(g(lon0, lat0), g(lon0 + size, lat0), g(lon0 + size, lat0 + size), g(lon0, lat0 + size),
                        g(lon0, lat0)),
                ring(g(lon0 + h, lat0 + h), g(lon0 + h, lat0 + 3 * h), g(lon0 + 3 * h, lat0 + 3 * h),
                        g(lon0 + 3 * h, lat0 + h), g(lon0 + h, lat0 + h)));
    }

    private static Geometry<G2D> checked(Geometry<G2D> g) {
        assertTrue("invalid result: " + g, GeographicValidity.isValid(g));
        return g;
    }

    private static double area(Geometry<?> g) {
        return GeographicOverlayTest.area(g);
    }

    private static int polygons(Geometry<?> g) {
        if (g.isEmpty()) return 0;
        return g instanceof MultiPolygon ? ((MultiPolygon<?>) g).getNumGeometries() : 1;
    }

    /** The complement is valid, polygonal, and covers the rest of the ellipsoid. */
    private static Geometry<G2D> complementOf(Geometry<G2D> g) {
        Geometry<G2D> c = checked(complement(g));
        assertTrue(c instanceof Polygon || c instanceof MultiPolygon);
        assertEquals(FULL - area(unaryUnion(g)), area(c), 1e-9);
        return c;
    }

    // ---------------------------------------------------------------------------------------------------------

    @Test
    public void aSingleRingGivesItsReverse() {
        Polygon<G2D> square = box(0, 0, 10, 10);
        Geometry<G2D> c = complementOf(square);
        assertTrue(c instanceof Polygon);
        assertEquals(0, ((Polygon<G2D>) c).getNumInteriorRing());
        assertTrue(GeographicRelate.equalsTopologically(Reverse.of(square), c));
        // the input vertices do not move
        assertEquals(5, ((Polygon<G2D>) c).getExteriorRing().getNumPositions());
    }

    @Test
    public void aPolygonWithAHoleGivesTwoPolygons() {
        Polygon<G2D> p = withHole(0, 0, 8);
        Geometry<G2D> c = complementOf(p);
        assertTrue(c instanceof MultiPolygon);
        assertEquals(2, polygons(c));
        // the hole is one of them
        Polygon<G2D> hole = polygon(WGS84, ring(g(2, 2), g(6, 2), g(6, 6), g(2, 6), g(2, 2)));
        assertTrue(GeographicRelate.contains(c, hole));
        assertTrue(GeographicRelate.disjoint(c, pt(1, 1)));
        assertTrue(GeographicRelate.contains(c, pt(100, 0)));
    }

    @Test
    public void disjointPolygonsGiveOnePolygonWithHoles() {
        MultiPolygon<G2D> squares = multipolygon(box(0, 0, 10, 10), box(20, 0, 30, 10), box(0, 20, 10, 30));
        Geometry<G2D> c = complementOf(squares);
        assertTrue(c instanceof Polygon);
        assertEquals(2, ((Polygon<G2D>) c).getNumInteriorRing());
    }

    @Test
    public void linesAndPointsDoNotChangeIt() {
        Polygon<G2D> square = box(0, 0, 10, 10);
        Geometry<G2D> mixed = geometrycollection(square, linestring(WGS84, g(-5, 5), g(15, 5)),
                linestring(WGS84, g(40, 40), g(50, 50)), pt(5, 5), pt(60, -10));
        Geometry<G2D> c = complementOf(mixed);
        assertTrue(GeographicRelate.equalsTopologically(complement(square), c));
        assertEquals(5, ((Polygon<G2D>) c).getExteriorRing().getNumPositions());
    }

    @Test
    public void overlappingMembersAreMerged() {
        Geometry<G2D> overlapping = geometrycollection(box(0, 0, 10, 10), box(5, 5, 15, 15));
        Geometry<G2D> c = complementOf(overlapping);
        assertTrue(GeographicRelate.equalsTopologically(complement(unaryUnion(overlapping)), c));
    }

    @Test
    public void withoutPolygonsItIsTheWholeEllipsoid() {
        List<Geometry<G2D>> inputs = new ArrayList<>();
        inputs.add(new Polygon<>(WGS84));
        inputs.add(pt(1, 2));
        inputs.add(linestring(WGS84, g(0, 0), g(10, 10)));
        inputs.add(geometrycollection(pt(1, 2), linestring(WGS84, g(0, 0), g(10, 10))));
        for (Geometry<G2D> g : inputs) {
            try {
                complement(g);
                fail("the complement of " + g + " is the whole ellipsoid");
            } catch (IllegalArgumentException expected) {
                // a Polygon cannot represent it
            }
        }
    }

    @Test
    public void aPolygonThatCollapsesInTheRoundingLeavesTheWholeEllipsoid() {
        // a triangle 2 nm across: thinner than the snap radius
        Polygon<G2D> tiny = polygon(WGS84, ring(g(10, 10), g(10 + 2e-14, 10), g(10, 10 + 2e-14), g(10, 10)));
        assertTrue(GeographicValidity.isValid(tiny));
        try {
            complement(tiny);
            fail();
        } catch (IllegalArgumentException expected) {
            // the whole ellipsoid
        }
        // with a polygon that remains, the tiny one is dropped
        Geometry<G2D> c = complementOf(multipolygon(tiny, box(0, 0, 5, 5)));
        assertTrue(GeographicRelate.equalsTopologically(complement(box(0, 0, 5, 5)), c));
    }

    @Test
    public void aCoverOfTheEllipsoidGivesAnEmptyPolygon() {
        Polygon<G2D> square = box(0, 0, 10, 10);
        Geometry<G2D> c = complement(geometrycollection(square, Reverse.of(square)));
        assertTrue(c.isEmpty());
        assertTrue(c instanceof Polygon);
        // two overlapping hemispheres
        Geometry<G2D> hemispheres = geometrycollection(
                polygon(WGS84, ring(g(0, 0), g(90, 0), g(180, 0), g(-90, 0), g(0, 0))),
                polygon(WGS84, ring(g(0, 1), g(-90, 1), g(180, 1), g(90, 1), g(0, 1))));
        assertTrue(complement(hemispheres).isEmpty());
    }

    @Test
    public void aroundThePoleAndAcrossTheAntimeridian() {
        Polygon<G2D> arctic = polygon(WGS84, ring(g(0, 66.5), g(90, 66.5), g(180, 66.5), g(-90, 66.5), g(0, 66.5)));
        Geometry<G2D> south = complementOf(arctic);
        assertTrue(GeographicRelate.contains(south, pt(0, -90)));
        assertFalse(GeographicRelate.intersects(south, pt(0, 90)));
        Polygon<G2D> across = box(170, -10, -170, 10);
        Geometry<G2D> rest = complementOf(across);
        assertTrue(GeographicRelate.contains(rest, pt(0, 0)));
        assertFalse(GeographicRelate.intersects(rest, pt(180, 0)));
    }

    @Test
    public void theComplementOfTheComplement() {
        List<Geometry<G2D>> inputs = new ArrayList<>();
        inputs.add(box(0, 0, 10, 10));
        inputs.add(withHole(-20, 30, 12));
        inputs.add(multipolygon(withHole(0, 0, 8), box(20, 0, 30, 10)));
        // a hole that touches the exterior ring at a vertex
        inputs.add(polygon(WGS84, ring(g(0, 0), g(10, 0), g(10, 10), g(0, 10), g(0, 0)),
                ring(g(0, 0), g(5, 8), g(8, 5), g(0, 0))));
        for (Geometry<G2D> g : inputs) {
            Geometry<G2D> c = complementOf(g);
            Geometry<G2D> cc = complementOf(c);
            assertTrue(g + " and " + cc, GeographicRelate.equalsTopologically(g, cc));
        }
    }

    /** B &minus; A = B &cap; complement(A), and A &cap; complement(A) is the boundary of A. */
    @Test
    public void identitiesWithTheOtherOperations() {
        Random random = new Random(17);
        for (int k = 0; k < 40; k++) {
            Polygon<G2D> a = star(random, 360 * random.nextDouble() - 180, 140 * random.nextDouble() - 70,
                    5 + random.nextInt(20), 1 + 30 * random.nextDouble());
            Polygon<G2D> b = star(random, 360 * random.nextDouble() - 180, 140 * random.nextDouble() - 70,
                    5 + random.nextInt(20), 1 + 30 * random.nextDouble());
            if (!GeographicValidity.isValid(a) || !GeographicValidity.isValid(b)) continue;
            Geometry<G2D> ca = complementOf(a);
            Geometry<G2D> d = checked(difference(b, a)), i = checked(intersection(b, ca));
            assertEquals(area(d), area(i), 1e-9);
            assertTrue(d + " and " + i, GeographicRelate.equalsTopologically(d, i));
            Geometry<G2D> boundary = checked(intersection(a, ca));
            assertEquals(0, area(boundary), 0);
            assertTrue(GeographicRelate.equalsTopologically(GeographicBoundary.of(a), boundary));
            // and on a complement larger than a hemisphere
            Geometry<G2D> u = checked(union(b, ca));
            assertEquals(area(b) + area(ca) - area(checked(intersection(b, ca))), area(u), 1e-9);
        }
    }

    /**
     * De Morgan: complement(A &cup; B) = complement(A) &cap; complement(B), and complement(A &cap; B) =
     * complement(A) &cup; complement(B), where both sides are the whole ellipsoid if A and B are disjoint. Set
     * {@code -Dcomplement.runs} for more cases (default 60).
     */
    @Test
    public void deMorgan() {
        Random random = new Random(23);
        int runs = Integer.getInteger("complement.runs", 60), checked = 0, disjoint = 0;
        for (int k = 0; k < runs; k++) {
            double lon = 360 * random.nextDouble() - 180, lat = 140 * random.nextDouble() - 70;
            Geometry<G2D> a = star(random, lon, lat, 5 + random.nextInt(30), 1 + 40 * random.nextDouble());
            Geometry<G2D> b = star(random, lon + 20 * random.nextDouble(), lat + 20 * random.nextDouble() - 10,
                    5 + random.nextInt(30), 1 + 40 * random.nextDouble());
            if (random.nextBoolean()) a = difference(a, star(random, lon, lat, 8, 1 + 5 * random.nextDouble()));
            if (a.isEmpty() || !GeographicValidity.isValid(a) || !GeographicValidity.isValid(b)) continue;
            checked++;
            Geometry<G2D> ca = complementOf(a), cb = complementOf(b);
            Geometry<G2D> left = complementOf(checked(union(a, b))), right = checked(intersection(ca, cb));
            assertEquals(area(left), area(right), 1e-9);
            assertTrue(a + "\n" + b, GeographicRelate.equalsTopologically(left, right));
            Geometry<G2D> i = checked(intersection(a, b));
            if (area(i) == 0) {
                try {
                    union(ca, cb);
                    fail("disjoint " + a + " and " + b);
                } catch (IllegalArgumentException expected) {
                    // the whole ellipsoid
                }
                disjoint++;
                continue;
            }
            Geometry<G2D> l2 = complementOf(i), r2 = checked(union(ca, cb));
            assertEquals(area(l2), area(r2), 1e-9);
            assertTrue(a + "\n" + b, GeographicRelate.equalsTopologically(l2, r2));
        }
        assertTrue(checked + " of " + runs, checked > runs / 2 && disjoint < checked / 2);
        if (System.getProperty("complement.runs") != null) {
            System.out.println("De Morgan: " + checked + " cases, " + disjoint + " disjoint");
        }
    }

    @Test
    public void onAFixedGrid() {
        Grid grid = Grid.fixed("0.001");
        // vertices on the grid: the same as on the double grid
        Polygon<G2D> p = withHole(1, 2, 8);
        Geometry<G2D> c = checked(complement(p, grid));
        assertTrue(GeographicRelate.equalsTopologically(complement(p), c));
        // vertices off the grid are rounded
        Polygon<G2D> q = box(0.00012, 0.00034, 10.00056, 10.00078);
        Geometry<G2D> r = checked(complement(q, grid));
        for (G2D v : ((Polygon<G2D>) r).getExteriorRing().getPositions()) {
            assertEquals(0, Math.abs(Math.rint(v.getLon() * 1000) - v.getLon() * 1000), 1e-9);
            assertEquals(0, Math.abs(Math.rint(v.getLat() * 1000) - v.getLat() * 1000), 1e-9);
        }
        // the corners move to their nearest nodes
        Polygon<G2D> rounded = box(0, 0, 10.001, 10.001);
        assertTrue(r + "", GeographicRelate.equalsTopologically(complement(rounded), r));
        assertEquals(FULL - area(rounded), area(r), 1e-9);
    }

    @Test
    public void throughTheOperations() {
        Polygon<G2D> p = withHole(0, 0, 8);
        GeographicGeometryOperations ops = GeographicGeometryOperations.Default;
        assertTrue(GeographicRelate.equalsTopologically(complement(p), ops.complement(p)));
        assertTrue(GeographicRelate.equalsTopologically(complement(p, Grid.fixed("0.5")),
                ops.complement(p, Grid.fixed("0.5"))));
    }

    @Test
    public void theHeightsAreKept() {
        CoordinateReferenceSystem<G3D> crs = WGS84.addVerticalSystem(Units.METER, G3D.class);
        Polygon<G3D> p = polygon(crs, ring(g(0, 0, 1), g(10, 0, 2), g(10, 10, 3), g(0, 10, 4), g(0, 0, 1)));
        Geometry<G3D> c = complement(p);
        for (G3D v : ((Polygon<G3D>) c).getExteriorRing().getPositions()) {
            double expected = v.getLon() == 0 ? (v.getLat() == 0 ? 1 : 4) : (v.getLat() == 0 ? 2 : 3);
            assertEquals(expected, v.getHeight(), 0);
        }
    }

    // ---------------------------------------------------------------------------------------------------------

    private static Point<G2D> pt(double lon, double lat) {
        return point(WGS84, g(lon, lat));
    }

    // a star shaped polygon, counterclockwise, with radius up to r degrees
    private static Polygon<G2D> star(Random random, double cx, double cy, int n, double r) {
        List<G2D> ps = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            double a = 2 * Math.PI * i / n, d = r * (0.3 + 0.7 * random.nextDouble());
            double lat = Math.max(-89, Math.min(89, cy + d * Math.sin(a)));
            double lon = cx + d * Math.cos(a) / Math.cos(Math.toRadians(cy));
            ps.add(g(lon > 180 ? lon - 360 : lon < -180 ? lon + 360 : lon, lat));
        }
        ps.add(ps.get(0));
        return polygon(WGS84, ring(ps.toArray(new G2D[0])));
    }
}
