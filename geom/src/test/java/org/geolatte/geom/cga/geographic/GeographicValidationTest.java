package org.geolatte.geom.cga.geographic;

import org.geolatte.geom.*;
import org.geolatte.geom.GeographicGeometryOperations.EarthModel;
import org.geolatte.geom.cga.BufferParameters;
import org.geolatte.geom.cga.geographic.exact.EllipsoidConstructions;
import org.geolatte.geom.cga.geographic.exact.EllipsoidPredicates;
import org.junit.Ignore;
import org.junit.Test;

import java.math.BigDecimal;

import static org.geolatte.geom.builder.DSL.*;
import static org.geolatte.geom.cga.geographic.NVector.of;
import static org.geolatte.geom.crs.CoordinateReferenceSystems.WGS84;
import static org.junit.Assert.*;

/**
 * Counterexamples to guarantees that the design notes ({@code docs/geographic-*.md}) once stated, each with the
 * behaviour that is intended. A case that is not fixed yet is ignored, with the open item of
 * {@code docs/geographic-operations.md} (&sect;7) that covers it.
 */
public class GeographicValidationTest {

    private static final double A = 6378137, B = A * (1 - 1 / 298.257223563);

    private final GeographicGeometryOperations ops = GeometryOperations.geographicGeometryOperations();

    private static Point<G2D> pt(double lon, double lat) {
        return point(WGS84, g(lon, lat));
    }

    // ---- positions and predicates ---------------------------------------------------------------------------------

    @Test
    public void aPointOnAMeridianLiesOnItsLine() {
        LineString<G2D> meridian = linestring(WGS84, g(10, 10), g(10, 30));
        Point<G2D> point = pt(10, 20);
        assertEquals(0, EllipsoidPredicates.orientation(of(10, 10), of(10, 30), of(10, 20)));
        assertTrue(ops.intersects(meridian, point));
        assertTrue(ops.intersects(point, meridian));
        assertEquals(point, ops.intersection(meridian, point));
    }

    @Test
    public void tilesThatShareAMeridianEdgeTouch() {
        Polygon<G2D> west = polygon(WGS84, ring(g(0, 0), g(10, 0), g(10, 10), g(0, 10), g(0, 0)));
        Polygon<G2D> east = polygon(WGS84, ring(g(10, 0), g(20, 0), g(20, 10), g(10, 10), g(10, 7), g(10, 3),
                g(10, 0)));
        assertTrue(ops.touches(west, east));
        assertTrue(ops.touches(east, west));
        assertEquals(linestring(WGS84, g(10, 0), g(10, 3), g(10, 7), g(10, 10)), ops.intersection(west, east));
    }

    @Test
    public void tilesThatShareAnArbitraryMeridianTouch() {
        // no special longitude, and vertices at latitudes that are not doubles in common
        double lon = 4.35;
        Polygon<G2D> west = polygon(WGS84, ring(g(4, 50), g(lon, 50), g(lon, 50.1), g(lon, 50.7), g(lon, 51),
                g(4, 51), g(4, 50)));
        Polygon<G2D> east = polygon(WGS84, ring(g(lon, 50), g(5, 50), g(5, 51), g(lon, 51), g(lon, 2 / 3. + 50),
                g(lon, 1 / 3. + 50), g(lon, 50)));
        assertEquals("FF2F11212", ops.relate(west, east).toString());
        assertTrue(ops.touches(west, east));
        assertTrue(ops.isValid(ops.union(west, east)));
        assertEquals(GeometryType.POLYGON, ops.union(west, east).getGeometryType());
        assertEquals(GeometryType.LINESTRING, ops.intersection(west, east).getGeometryType());
    }

    // ---- overlay --------------------------------------------------------------------------------------------------

    private static final LineString<G2D> EQUATOR = linestring(WGS84, g(-1, 0), g(1, 0));
    private static final LineString<G2D> NORTH = linestring(WGS84, g(-.5, 1e-14), g(.5, 1e-14));

    @Ignore("G13: overlay of disjoint inputs")
    @Test
    public void disjointLinesHaveAnEmptyIntersection() {
        assertTrue(ops.disjoint(EQUATOR, NORTH));
        assertTrue(ops.intersection(EQUATOR, NORTH).isEmpty());
        assertTrue(ops.intersection(NORTH, EQUATOR).isEmpty());
    }

    @Ignore("G13: overlay of disjoint inputs")
    @Test
    public void theDifferenceOfDisjointLinesIsTheFirst() {
        assertEquals(NORTH, ops.difference(NORTH, EQUATOR));
        assertEquals(EQUATOR, ops.difference(EQUATOR, NORTH));
        // nothing is common, so the symmetric difference is the union
        assertEquals(ops.union(EQUATOR, NORTH), ops.symmetricDifference(EQUATOR, NORTH));
    }

    @Ignore("open: selection on the exact arrangement, before snap rounding")
    @Test
    public void mixedCollectionsIntersectInTheirCommonPointOnly() {
        Geometry<G2D> a = geometrycollection(EQUATOR, pt(5, 5));
        Geometry<G2D> b = geometrycollection(NORTH, pt(5, 5));
        assertEquals(pt(5, 5), ops.intersection(a, b));
        assertEquals(pt(5, 5), ops.intersection(b, a));
    }

    @Test
    public void reversingAPolygonWithAHoleDoesNotGiveItsComplement() {
        // documented: the reverse is the complement for a polygon with one ring only
        Polygon<G2D> poly = polygon(WGS84, ring(g(0, 0), g(4, 0), g(4, 4), g(0, 4), g(0, 0)),
                ring(g(1, 1), g(1, 2), g(2, 2), g(2, 1), g(1, 1)));
        assertTrue(ops.isValid(poly));
        assertFalse(ops.isValid(ops.reverse(poly)));
        Polygon<G2D> shell = polygon(WGS84, ring(g(0, 0), g(4, 0), g(4, 4), g(0, 4), g(0, 0)));
        assertTrue(ops.isValid(ops.reverse(shell)));
    }

    // ---- buffer ---------------------------------------------------------------------------------------------------

    @Test
    public void simplificationKeepsTheBufferAroundItsLine() {
        LineString<G2D> line = linestring(WGS84, g(-89.9, 0), g(-89.8, .00008), g(89.8, .00008), g(89.9, 0));
        // the middle arc bows north: its midpoint is at latitude phi, at least (b^2/a) phi > 2534 m from (0, 0)
        double phi = Math.atan(Math.tan(Math.toRadians(.00008)) / Math.cos(Math.toRadians(89.8)));
        assertTrue(B * B / A * phi > 2534);
        Point<G2D> mid = pt(0, Math.toDegrees(phi)), origin = pt(0, 0);
        for (EarthModel model : EarthModel.values()) {
            Geometry<G2D> buffer = ops.buffer(line, 1000, BufferParameters.DEFAULT, model);
            assertFalse(model + ": contains a point 2.5 km away", ops.intersects(buffer, origin));
            assertTrue(model + ": misses the line", ops.intersects(buffer, mid));
        }
    }

    @Test
    public void aLargePointBufferIsNotEmpty() {
        for (EarthModel model : EarthModel.values()) {
            for (int q : new int[]{8, 16, 32}) {
                Geometry<G2D> buffer = ops.buffer(pt(90, 0), 5e6, BufferParameters.DEFAULT.withQuadrantSegments(q),
                        model);
                assertFalse(model + ", q = " + q, buffer.isEmpty());
                assertTrue(ops.intersects(buffer, pt(90, 0)));
                assertTrue(ops.intersects(buffer, pt(45.657133193343185, -5.667824836800294)));
            }
        }
    }

    @Test
    public void theBufferOfAnEdgeCloseToAHalfTurn() {
        // the quadrilateral of the edge contains the antipode of its first position
        LineString<G2D> line = linestring(WGS84, g(-85, 0), g(85, 0));
        for (EarthModel model : EarthModel.values()) {
            Geometry<G2D> buffer = ops.buffer(line, 3e6, BufferParameters.DEFAULT, model);
            assertTrue(ops.isValid(buffer));
            for (double lon = -100; lon <= 100; lon += 12.5) {
                assertTrue(model + ": " + lon, ops.intersects(buffer, pt(lon, 10)));
                assertTrue(model + ": " + lon, ops.intersects(buffer, pt(lon, -20)));
                assertFalse(model + ": " + lon, ops.intersects(buffer, pt(lon, 40)));
            }
            assertFalse(ops.intersects(buffer, pt(180, 0)));
            assertFalse(ops.intersects(buffer, pt(130, 0)));
        }
    }

    @Test
    public void bufferDistancesBelowAMicrometreAreRejected() {
        try {
            ops.buffer(pt(0, 0), 1e-8);
            fail();
        } catch (IllegalArgumentException expected) {
            // the absolute margin of 100 nm would make the reduced distance negative
        }
        Geometry<G2D> buffer = ops.buffer(pt(0, 0), 1e-5);
        assertTrue(ops.intersects(buffer, pt(Math.toDegrees(9.5e-6 / A), 0)));
        assertFalse(ops.intersects(buffer, pt(Math.toDegrees(1.05e-5 / A), 0)));
    }

    // ---- measures -------------------------------------------------------------------------------------------------

    @Ignore("open: distance to a nearly antipodal edge")
    @Test
    public void distanceToANearlyAntipodalEdge() {
        double delta = 0x1p-30;
        LineString<G2D> edge = linestring(WGS84, g(-45 + delta, 40), g(135 - delta, -40));
        Point<G2D> p = pt(45, 1e-10), q = pt(45, 0);
        assertTrue(ops.intersects(edge, q));
        double pq = ops.distance(p, q);
        assertTrue(ops.distance(edge, p) <= pq + 1e-6);
        assertTrue(ops.distance(edge, p, EarthModel.SPHERE) <= pq + 1e-6);
    }

    @Ignore("open: area of a polygon with a nearly antipodal edge")
    @Test
    public void areaWithANearlyAntipodalEdge() {
        double lon = 179.999999;
        Polygon<G2D> tri = polygon(WGS84, ring(g(0, 0), g(lon, 0), g(0, 90), g(0, 0)));
        // the equator and two meridians bound the fraction lon/360 of the northern hemisphere
        BigDecimal reference = new BigDecimal("40589732499314.759998143266071792")
                .multiply(new BigDecimal(lon)).multiply(new BigDecimal("0.017453292519943295769236907684886127"));
        double error = new BigDecimal(ops.area(tri)).subtract(reference).doubleValue();
        assertTrue(Math.abs(error) <= 1.2e-8 * ops.perimeter(tri) + 1e-15 * reference.doubleValue());
    }

    @Ignore("open: cancellation in the point-arc distance on the sphere")
    @Test
    public void sphereDistanceFromNearThePoleToTheEquator() {
        double r = (2 * A + B) / 3;
        double d = ops.distance(EQUATOR, pt(0, 89.9999999), EarthModel.SPHERE);
        assertEquals(r * Math.toRadians(89.9999999), d, 1e-6);
    }

    // ---- kernel ---------------------------------------------------------------------------------------------------

    @Ignore("open: a certified accuracy for the anchor construction")
    @Test
    public void bisectorOfSitesFarBelowTheGrid() {
        NVector u = of(0, 1e-60), v = of(1e-122, 0);
        NVector m = EllipsoidConstructions.bisector(of(-45, 0), of(45, 0), u, v);
        double reference = Math.atan(-u.getZ() * u.getZ() / (2 * v.getY()));
        assertEquals(reference, Math.toRadians(m.getLon()), 1e-15);
    }

    @Test
    public void toLatLonIsOnlyMeaningfulForScaledVectors() {
        // documented: the bound on toLatLon holds for vectors whose largest component is in [1/4, 2]
        assertEquals(90.0, NVector.toLatitude(1e-200, 0, 1e-200), 0);
        assertEquals(45.0, NVector.toLatitude(1, 0, 1), 1e-13);
    }
}
