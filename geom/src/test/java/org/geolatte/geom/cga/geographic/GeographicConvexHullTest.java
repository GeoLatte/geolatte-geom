package org.geolatte.geom.cga.geographic;

import org.geolatte.geom.*;
import org.geolatte.geom.crs.CoordinateReferenceSystem;
import org.geolatte.geom.crs.Units;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import static org.geolatte.geom.builder.DSL.*;
import static org.geolatte.geom.cga.geographic.exact.EllipsoidPredicates.orientation;
import static org.geolatte.geom.crs.CoordinateReferenceSystems.WGS84;
import static org.junit.Assert.*;

public class GeographicConvexHullTest {

    // ---- results ---------------------------------------------------------------------------------------------------

    @Test
    public void emptyGeometry() {
        Geometry<G2D> hull = GeographicConvexHull.of(new LineString<>(WGS84));
        assertTrue(hull.isEmpty());
        assertTrue(hull instanceof GeometryCollection);
    }

    @Test
    public void onePositionIsAPoint() {
        Geometry<G2D> hull = GeographicConvexHull.of(multipoint(WGS84, g(0, 90), g(45, 90), g(-170, 90)));
        assertTrue(hull instanceof Point);
        // the first of the positions that are the same position
        assertEquals(g(0, 90), ((Point<G2D>) hull).getPosition());
    }

    @Test
    public void positionsOnAGreatEllipseGiveTheExtremeOnes() {
        Geometry<G2D> equator = GeographicConvexHull.of(multipoint(WGS84, g(10, 0), g(-30, 0), g(100, 0), g(0, 0)));
        assertEquals(linestring(WGS84, g(-30, 0), g(100, 0)), equator);
        Geometry<G2D> meridian = GeographicConvexHull.of(linestring(WGS84, g(5, 10), g(5, 60), g(5, -20)));
        assertEquals(linestring(WGS84, g(5, -20), g(5, 60)), meridian);
        // a meridian through the pole: the great ellipse of longitudes 20 and -160
        Geometry<G2D> overThePole = GeographicConvexHull.of(multipoint(WGS84, g(20, 80), g(-160, 70), g(0, 90)));
        assertEquals(linestring(WGS84, g(-160, 70), g(20, 80)), overThePole);
    }

    @Test
    public void aSquareWithPositionsInside() {
        Geometry<G2D> hull = GeographicConvexHull.of(multipoint(WGS84, g(0.5, 0.5), g(1, 1), g(0, 0), g(0, 1),
                g(1, 0), g(0.2, 0.7), g(0.5, 0)));
        assertEquals(polygon(WGS84, ring(g(0, 0), g(1, 0), g(1, 1), g(0, 1), g(0, 0))), hull);
        assertTrue(GeographicValidity.isValid(hull));
    }

    @Test
    public void aPositionThatExtendsAnEdgeReplacesItsEnd() {
        // along the equator, beyond the end of the edge (0 0)-(1 0)
        assertEquals(polygon(WGS84, ring(g(0, 0), g(2, 0), g(0, 1), g(0, 0))),
                GeographicConvexHull.of(multipoint(WGS84, g(0, 0), g(1, 0), g(0, 1), g(2, 0))));
        // along the meridian, beyond the start of the edge (0 1)-(0 0)
        assertEquals(polygon(WGS84, ring(g(0, 0), g(1, 0), g(0, 2), g(0, 0))),
                GeographicConvexHull.of(multipoint(WGS84, g(0, 0), g(1, 0), g(0, 1), g(0, 2))));
        // and on a large input, with the monotone chain
        List<G2D> ps = new ArrayList<>();
        for (int i = 0; i <= 100; i++) ps.add(g(i * 0.01, 0));
        ps.add(g(0, 1));
        assertEquals(polygon(WGS84, ring(g(0, 0), g(1, 0), g(0, 1), g(0, 0))),
                GeographicConvexHull.of(multipoint(WGS84, ps.toArray(new G2D[0]))));
    }

    @Test
    public void theHullOfAPolygonCoversIt() {
        Polygon<G2D> l = polygon(WGS84, ring(g(0, 0), g(4, 0), g(4, 1), g(1, 1), g(1, 4), g(0, 4), g(0, 0)));
        Geometry<G2D> hull = GeographicConvexHull.of(l);
        assertEquals(polygon(WGS84, ring(g(0, 0), g(4, 0), g(4, 1), g(1, 4), g(0, 4), g(0, 0))), hull);
        assertTrue(GeographicRelate.covers(hull, l));
    }

    @Test
    public void acrossTheAntimeridianAndAroundAPole() {
        Geometry<G2D> antimeridian = GeographicConvexHull.of(multipoint(WGS84, g(179, -1), g(-179, -1), g(-179, 1),
                g(179, 1)));
        assertTrue(GeographicValidity.isValid(antimeridian));
        assertTrue(GeographicRelate.contains(antimeridian, point(WGS84, g(180, 0))));
        assertEquals(4, antimeridian.getNumPositions() - 1);

        List<G2D> ps = new ArrayList<>();
        for (int k = 0; k < 8; k++) ps.add(g(-180 + 45 * k, 80));
        Geometry<G2D> pole = GeographicConvexHull.of(multipoint(WGS84, ps.toArray(new G2D[0])));
        assertTrue(GeographicValidity.isValid(pole));
        assertTrue(GeographicRelate.contains(pole, point(WGS84, g(0, 90))));
        assertEquals(8, pole.getNumPositions() - 1);
    }

    @Test
    public void theEdgesAreGreatEllipticArcs() {
        // the great elliptic arc between (0, 60) and (90, 60) passes 67.8N at longitude 45, so the hull of four
        // positions on 60N is smaller than the cap north of 60N
        Geometry<G2D> hull = GeographicConvexHull.of(multipoint(WGS84, g(0, 60), g(90, 60), g(180, 60), g(-90, 60)));
        assertTrue(GeographicRelate.contains(hull, point(WGS84, g(45, 70))));
        assertFalse(GeographicRelate.intersects(hull, point(WGS84, g(45, 62))));
        assertFalse(GeographicRelate.intersects(hull, point(WGS84, g(0, 59.9))));
    }

    @Test
    public void measuresArePreserved() {
        CoordinateReferenceSystem<G3D> crs = WGS84.addVerticalSystem(Units.METER, G3D.class);
        Geometry<G3D> hull = GeographicConvexHull.of(multipoint(crs, g(0, 0, 1), g(1, 0, 2), g(0, 1, 3),
                g(0.2, 0.2, 4)));
        assertEquals(polygon(crs, ring(g(0, 0, 1), g(1, 0, 2), g(0, 1, 3), g(0, 0, 1))), hull);
    }

    @Test
    public void throughTheOperations() {
        Geometry<G2D> line = linestring(WGS84, g(0, 0), g(1, 1), g(2, 0));
        assertEquals(GeographicConvexHull.of(line), GeographicGeometryOperations.Default.convexHull(line));
    }

    // ---- the whole ellipsoid ---------------------------------------------------------------------------------------

    @Test
    public void positionsNotWithinAHemisphereThrow() {
        assertWholeEllipsoid(multipoint(WGS84, g(10, 20), g(-170, -20)));                    // antipodal
        assertWholeEllipsoid(multipoint(WGS84, g(0, 0), g(120, 0), g(-120, 0)));            // around the equator
        assertWholeEllipsoid(multipoint(WGS84, g(0, 0), g(100, 0), g(-100, 0)));
        assertWholeEllipsoid(multipoint(WGS84, g(0, 90), g(0, -30), g(120, -30), g(-120, -30)));   // a tetrahedron
        assertWholeEllipsoid(linestring(WGS84, g(0, 10), g(90, -10), g(180, 10), g(-90, -10), g(0, 10)));
        // a polygon larger than a hemisphere, although its vertices lie in one
        assertWholeEllipsoid(polygon(WGS84, ring(g(0, 0), g(0, 1), g(1, 1), g(1, 0), g(0, 0))));
        // random positions on the whole ellipsoid: detected on the sample
        Random random = new Random(1);
        List<G2D> ps = new ArrayList<>();
        for (int i = 0; i < 10_000; i++) ps.add(randomPosition(random, 0, 0, 180));
        assertWholeEllipsoid(multipoint(WGS84, ps.toArray(new G2D[0])));
        // a large input within a hemisphere, with a single position outside it
        ps.clear();
        for (int i = 0; i < 10_000; i++) ps.add(randomPosition(random, 20, 30, 80));
        ps.add(g(-160, -30));
        assertWholeEllipsoid(multipoint(WGS84, ps.toArray(new G2D[0])));
    }

    @Test
    public void theEdgeOfAHemisphere() {
        // within 10^-13 degrees of the equator: within the northern hemisphere, but no pole within 90 degrees is
        // certified in double precision, so the exact incremental algorithm decides
        List<G2D> ps = new ArrayList<>();
        for (int k = 0; k < 200; k++) ps.add(g(-180 + 1.8 * k, 1e-13));
        Geometry<G2D> hull = GeographicConvexHull.of(multipoint(WGS84, ps.toArray(new G2D[0])));
        assertEquals(201, hull.getNumPositions());
        assertTrue(GeographicValidity.isValid(hull));
        assertTrue(GeographicRelate.contains(hull, point(WGS84, g(0, 90))));
        // on the equator: in a closed hemisphere only
        ps.replaceAll(p -> g(p.getLon(), 0));
        assertWholeEllipsoid(multipoint(WGS84, ps.toArray(new G2D[0])));
        // half of the equator, and the cap of a ring on a parallel and its complement
        assertEquals(linestring(WGS84, g(0, 0), g(179, 0)),
                GeographicConvexHull.of(multipoint(WGS84, g(0, 0), g(60, 0), g(179, 0), g(120, 0))));
        Polygon<G2D> cap = polygon(WGS84, ring(g(-90, 1), g(0, 1), g(90, 1), g(180, 1), g(-90, 1)));
        assertEquals(cap, GeographicConvexHull.of(cap));
        assertWholeEllipsoid(polygon(WGS84, ring(g(0, 1), g(-90, 1), g(180, 1), g(90, 1), g(0, 1))));
    }

    // ---- properties ------------------------------------------------------------------------------------------------

    @Test
    public void randomInputs() {
        Random random = new Random(7);
        int[] sizes = {3, 10, 64, 65, 300, 3000};
        for (int run = 0; run < 120; run++) {
            int n = sizes[run % sizes.length];
            double lon = 360 * random.nextDouble() - 180, lat = 180 * random.nextDouble() - 90;
            double radius = run % 3 == 0 ? 89.9 : 89.9 * random.nextDouble();
            List<G2D> ps = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                // some on a circle, so that many positions are vertices, and some repeated
                ps.add(run % 4 == 1 ? circlePosition(random, lon, lat, radius) : randomPosition(random, lon, lat,
                        radius));
                if (i % 7 == 3) ps.add(ps.get(random.nextInt(ps.size())));
            }
            check(ps);
        }
    }

    private static void check(List<G2D> ps) {
        Geometry<G2D> input = multipoint(WGS84, ps.toArray(new G2D[0]));
        Geometry<G2D> hull = GeographicConvexHull.of(input);
        NVector[] vs = new NVector[ps.size()];
        for (int i = 0; i < vs.length; i++) vs[i] = NVector.of(ps.get(i).getLon(), ps.get(i).getLat());
        int[] h = GeographicConvexHull.vertices(vs);
        // the fast path and the incremental algorithm agree
        assertArrayEquals(GeographicConvexHull.incrementalVertices(vs), h);
        assertEquals(h.length + (h.length >= 3 ? 1 : 0), hull.getNumPositions());
        int k = h.length;
        for (int j = 0; j < k && k >= 3; j++) {
            // strictly convex
            assertEquals(1, orientation(vs[h[j]], vs[h[(j + 1) % k]], vs[h[(j + 2) % k]]));
            // every position on the left of every edge, or on it
            for (NVector p : vs) assertTrue(orientation(vs[h[j]], vs[h[(j + 1) % k]], p) >= 0);
        }
        if (k >= 3) assertTrue(GeographicValidity.isValid(hull));
        // the order of the positions does not matter
        List<G2D> shuffled = new ArrayList<>(ps);
        Collections.shuffle(shuffled, new Random(ps.size()));
        Geometry<G2D> other = GeographicConvexHull.of(multipoint(WGS84, shuffled.toArray(new G2D[0])));
        assertEquals(hull, other);
    }

    @Test
    public void linesAndPolygonsAreCovered() {
        Random random = new Random(11);
        for (int run = 0; run < 30; run++) {
            double lon = 360 * random.nextDouble() - 180, lat = 180 * random.nextDouble() - 90;
            double radius = 1 + 60 * random.nextDouble();
            G2D[] ps = new G2D[20];
            for (int i = 0; i < ps.length; i++) ps[i] = randomPosition(random, lon, lat, radius);
            LineString<G2D> line = linestring(WGS84, ps);
            assertTrue(GeographicRelate.covers(GeographicConvexHull.of(line), line));
            Geometry<G2D> hull = GeographicConvexHull.of(line);
            // the hull of a convex polygon is itself
            assertTrue(GeographicRelate.equalsTopologically(hull, GeographicConvexHull.of(hull)));
        }
    }

    // ---- helpers ---------------------------------------------------------------------------------------------------

    private static void assertWholeEllipsoid(Geometry<G2D> geometry) {
        try {
            GeographicConvexHull.of(geometry);
            fail("expected the whole ellipsoid for " + geometry);
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage(), expected.getMessage().contains("whole ellipsoid"));
        }
    }

    // a position within an angle of radius degrees of (lon, lat), on the unit sphere of geocentric directions
    private static G2D randomPosition(Random random, double lon, double lat, double radius) {
        double angle = Math.toRadians(radius) * Math.sqrt(random.nextDouble());
        return direct(lon, lat, 2 * Math.PI * random.nextDouble(), angle);
    }

    private static G2D circlePosition(Random random, double lon, double lat, double radius) {
        return direct(lon, lat, 2 * Math.PI * random.nextDouble(), Math.toRadians(radius));
    }

    private static G2D direct(double lon, double lat, double azimuth, double angle) {
        double l = Math.toRadians(lon), f = Math.toRadians(lat);
        double[] c = {Math.cos(f) * Math.cos(l), Math.cos(f) * Math.sin(l), Math.sin(f)};
        double[] east = {-Math.sin(l), Math.cos(l), 0};
        double[] north = {-Math.sin(f) * Math.cos(l), -Math.sin(f) * Math.sin(l), Math.cos(f)};
        double[] p = new double[3];
        for (int d = 0; d < 3; d++) {
            p[d] = Math.cos(angle) * c[d]
                    + Math.sin(angle) * (Math.cos(azimuth) * north[d] + Math.sin(azimuth) * east[d]);
        }
        return g(Math.toDegrees(Math.atan2(p[1], p[0])),
                Math.toDegrees(Math.atan2(p[2], Math.hypot(p[0], p[1]))));
    }
}
