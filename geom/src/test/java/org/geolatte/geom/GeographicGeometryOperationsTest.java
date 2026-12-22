package org.geolatte.geom;

import org.geolatte.geom.GeographicGeometryOperations.EarthModel;
import org.geolatte.geom.GeographicGeometryOperations.EdgeModel;
import org.geolatte.geom.GeographicGeometryOperations.Precision;
import org.geolatte.geom.crs.*;
import org.geolatte.geom.geodesic.Geodesic;
import org.geolatte.geom.geodesic.GeodesicMask;
import org.junit.Test;

import java.util.Arrays;
import java.util.List;

import static org.geolatte.geom.builder.DSL.*;
import static org.geolatte.geom.crs.CoordinateReferenceSystems.WGS84;
import static org.junit.Assert.*;

public class GeographicGeometryOperationsTest {

    private static final GeographicGeometryOperations ops = GeometryOperations.geographicGeometryOperations();

    private static final double A = 6378137, F = 1 / 298.257223563, B = A * (1 - F);
    private static final double MEAN_RADIUS = (2 * A + B) / 3;
    /** The WGS 84 quarter meridian (Karney, GeographicLib). */
    private static final double QUARTER_MERIDIAN = 10001965.7293127228;

    @Test
    public void defaultImplementation() {
        assertSame(GeographicGeometryOperations.Default, ops);
        assertEquals(EdgeModel.GREAT_ELLIPTIC, ops.getEdgeModel());
        assertEquals(Precision.EXACT, ops.getPrecision());
        assertTrue(ops.getPrecision().isExact());
        assertEquals(0, ops.getPrecision().getTolerance(), 0);
    }

    @Test
    public void tolerancePrecision() {
        Precision p = Precision.tolerance(1e-3);
        assertFalse(p.isExact());
        assertEquals(1e-3, p.getTolerance(), 0);
        assertEquals(p, Precision.tolerance(1e-3));
        for (double bad : new double[]{0, -1, Double.NaN, Double.POSITIVE_INFINITY}) {
            try {
                Precision.tolerance(bad);
                fail("accepted " + bad);
            } catch (IllegalArgumentException expected) {
            }
        }
    }

    @Test
    public void lengthAlongTheEquatorAndAMeridian() {
        // along the equator, the geodesic is the equator for longitude differences up to (1 - f) 180°
        assertEquals(A * Math.PI / 2, ops.length(linestring(WGS84, g(0, 0), g(90, 0))), 1e-8);
        assertEquals(QUARTER_MERIDIAN, ops.length(linestring(WGS84, g(0, 0), g(0, 90))), 1e-6);
        assertEquals(A * Math.PI / 2 + QUARTER_MERIDIAN,
                ops.length(linestring(WGS84, g(0, 90), g(0, 0), g(90, 0))), 1e-6);
        // across the antimeridian
        assertEquals(A * 2 * Math.PI / 180, ops.length(linestring(WGS84, g(179, 0), g(-179, 0))), 1e-8);
    }

    @Test
    public void lengthIsTheSumOfGeodesicDistances() {
        LineString<G2D> line = linestring(WGS84, g(4.35, 50.85), g(2.35, 48.86), g(-0.13, 51.51), g(-73.94, 40.67));
        double expected = 0;
        for (int i = 1; i < line.getNumPositions(); i++) {
            G2D p = line.getPositionN(i - 1), q = line.getPositionN(i);
            expected += Geodesic.WGS84.Inverse(p.getLat(), p.getLon(), q.getLat(), q.getLon(), GeodesicMask.DISTANCE).s12;
        }
        assertEquals(expected, ops.length(line), 1e-8);
        MultiLineString<G2D> multi = multilinestring(line, linestring(WGS84, g(0, 0), g(90, 0)));
        assertEquals(expected + A * Math.PI / 2, ops.length(multi), 1e-8);
    }

    @Test
    public void lengthOnTheSphere() {
        assertEquals(6371008.771415059, MEAN_RADIUS, 1e-6);
        assertEquals(MEAN_RADIUS * Math.PI / 2, ops.length(linestring(WGS84, g(0, 0), g(90, 0)), EarthModel.SPHERE),
                1e-8);
        assertEquals(MEAN_RADIUS * Math.PI / 2, ops.length(linestring(WGS84, g(10, 0), g(30, 90)), EarthModel.SPHERE),
                1e-8);
        assertEquals(MEAN_RADIUS * Math.PI, ops.length(linestring(WGS84, g(10, 20), g(-170, -20)), EarthModel.SPHERE),
                1e-8);
        assertEquals(0, ops.length(linestring(WGS84, g(-10, 20), g(350, 20)), EarthModel.SPHERE), 0);
        // a tiny distance is accurate (no cancellation in 1 - cos)
        assertEquals(MEAN_RADIUS * 1e-9 * Math.PI / 180,
                ops.length(linestring(WGS84, g(0, 0), g(1e-9, 0)), EarthModel.SPHERE), 1e-15);
    }

    @Test
    public void perimeter() {
        Polygon<G2D> square = polygon(WGS84, ring(g(0, 0), g(1, 0), g(1, 1), g(0, 1), g(0, 0)));
        double expected = ops.length(linestring(WGS84, g(0, 0), g(1, 0), g(1, 1), g(0, 1), g(0, 0)));
        assertEquals(expected, ops.perimeter(square), 0);
        Polygon<G2D> withHole = polygon(WGS84, ring(g(0, 0), g(1, 0), g(1, 1), g(0, 1), g(0, 0)),
                ring(g(0.2, 0.2), g(0.2, 0.4), g(0.4, 0.4), g(0.2, 0.2)));
        double hole = ops.length(linestring(WGS84, g(0.2, 0.2), g(0.2, 0.4), g(0.4, 0.4), g(0.2, 0.2)));
        assertEquals(expected + hole, ops.perimeter(withHole), 1e-8);
        assertTrue(ops.perimeter(withHole, EarthModel.SPHERE) > 0);
    }

    @Test
    public void distanceBetweenPoints() {
        Point<G2D> brussels = point(WGS84, g(4.35, 50.85)), newYork = point(WGS84, g(-73.94, 40.67));
        double expected = Geodesic.WGS84.Inverse(50.85, 4.35, 40.67, -73.94, GeodesicMask.DISTANCE).s12;
        assertEquals(expected, ops.distance(brussels, newYork), 0);
        assertEquals(expected, ops.distance(newYork, brussels), 1e-8);
        assertEquals(0, ops.distance(brussels, brussels), 0);
        assertEquals(QUARTER_MERIDIAN * 2, ops.distance(point(WGS84, g(0, 90)), point(WGS84, g(0, -90))), 1e-6);
        assertEquals(MEAN_RADIUS * Math.PI / 2,
                ops.distance(point(WGS84, g(0, 0)), point(WGS84, g(90, 0)), EarthModel.SPHERE), 1e-8);
    }

    @Test
    public void emptyGeometries() {
        assertEquals(0, ops.length(new LineString<>(WGS84)), 0);
        assertTrue(Double.isNaN(ops.perimeter(new Polygon<>(WGS84))));
        assertTrue(Double.isNaN(ops.distance(new Point<>(WGS84), point(WGS84, g(1, 1)))));
        assertTrue(Double.isNaN(ops.distance(point(WGS84, g(1, 1)), new Point<>(WGS84))));
    }

    @Test
    public void invalidCoordinates() {
        assertInvalid(() -> ops.length(linestring(WGS84, g(0, 0), g(0, 90.000001))));
        assertInvalid(() -> ops.length(linestring(WGS84, g(0, -91), g(0, 0))));
        assertInvalid(() -> ops.length(linestring(WGS84, g(0, 0), g(Double.NaN, 0))));
        assertInvalid(() -> ops.length(linestring(WGS84, g(Double.POSITIVE_INFINITY, 0), g(0, 0))));
        assertInvalid(() -> ops.distance(point(WGS84, g(0, Double.NaN)), point(WGS84, g(0, 0))));
        assertInvalid(() -> ops.distance(point(WGS84, g(0, 0)),
                point(CoordinateReferenceSystems.ETRS89, g(0, 0))));
    }

    private static void assertInvalid(Runnable r) {
        try {
            r.run();
            fail("no IllegalArgumentException");
        } catch (IllegalArgumentException expected) {
        }
    }

    @Test
    public void ellipsoidOfTheDatum() {
        // NAD27 uses Clarke 1866
        GeographicCoordinateReferenceSystem<G2D> nad27 = CrsRegistry.getGeographicCoordinateReferenceSystemForEPSG(4267);
        double a = nad27.getDatum().getEllipsoid().getSemiMajorAxis();
        assertEquals(6378206.4, a, 0);
        assertEquals(a * Math.PI / 2, ops.length(linestring(nad27, g(0, 0), g(90, 0))), 1e-8);
    }

    @Test
    public void crsWithoutDatumUsesWgs84() {
        GeographicCoordinateReferenceSystem<G2D> generic = CoordinateReferenceSystems.mkGeographic(Unit.DEGREE);
        assertNull(generic.getDatum());
        assertEquals(QUARTER_MERIDIAN, ops.length(linestring(generic, g(0, 0), g(0, 90))), 1e-6);
    }

    @Test
    public void coordinatesInGrads() {
        // NTF (Paris): Clarke 1880 (IGN), coordinates in grads, prime meridian of Paris
        GeographicCoordinateReferenceSystem<G2D> ntf = CrsRegistry.getGeographicCoordinateReferenceSystemForEPSG(4807);
        double a = ntf.getDatum().getEllipsoid().getSemiMajorAxis();
        assertEquals(a * Math.PI / 2, ops.length(linestring(ntf, Positions.mkPosition(ntf, 0, 0), Positions.mkPosition(ntf, 100, 0))), 1e-6);
        // 99 grads is a valid latitude, 101 grads is not
        assertTrue(ops.length(linestring(ntf, Positions.mkPosition(ntf, 0, 0), Positions.mkPosition(ntf, 0, 99))) > 0);
        assertInvalid(() -> Positions.mkPosition(ntf, 0, 101));
    }

    private static final Geographic2DCoordinateReferenceSystem LON_DEGREES_LAT_RADIANS =
            new Geographic2DCoordinateReferenceSystem(CrsId.UNDEFINED, "longitude degrees, latitude radians",
                    new EllipsoidalCoordinateSystem2D(new GeodeticLongitudeCSAxis("longitude", Unit.DEGREE),
                            new GeodeticLatitudeCSAxis("latitude", Unit.RADIAN)));

    @Test
    public void sphericalDistanceUsesEachAxisUnit() {
        var crs = LON_DEGREES_LAT_RADIANS;
        var origin = point(crs, Positions.mkPosition(crs, 0, 0));
        var northPole = point(crs, Positions.mkPosition(crs, 0, Math.PI / 2));
        var east = point(crs, Positions.mkPosition(crs, 90, 0));
        double quarterCircumference = MEAN_RADIUS * Math.PI / 2;
        assertEquals(quarterCircumference, ops.distance(origin, east, EarthModel.SPHERE), 1e-8);
        assertEquals(quarterCircumference, ops.distance(origin, northPole, EarthModel.SPHERE), 1e-8);
    }

    @Test
    public void densifiedVerticesRetainEachAxisUnit() {
        var crs = LON_DEGREES_LAT_RADIANS;
        var mixed = linestring(crs, Positions.mkPosition(crs, 10, 0), Positions.mkPosition(crs, 40, Math.PI / 3));
        var degrees = linestring(WGS84, g(10, 0), g(40, 60));
        var expected = ops.densifyGeodesic(degrees, 100);
        var actual = ops.densifyGeodesic(mixed, 100);
        assertTrue(expected.getNumPositions() > 2);
        assertEquals(expected.getNumPositions(), actual.getNumPositions());
        for (int i = 0; i < expected.getNumPositions(); i++) {
            assertEquals(expected.getPositionN(i).getLon(), actual.getPositionN(i).getLon(), 1e-10);
            assertEquals(Math.toRadians(expected.getPositionN(i).getLat()), actual.getPositionN(i).getLat(), 1e-12);
        }
    }

    @Test
    public void degreeOnlyTopologyChecksTheLatitudeAxisToo() {
        var crs = LON_DEGREES_LAT_RADIANS;
        var a = point(crs, Positions.mkPosition(crs, 0, 0));
        var b = point(crs, Positions.mkPosition(crs, 0, 1));
        assertThrows(IllegalArgumentException.class, () -> ops.intersects(a, b));
    }

    @Test
    public void latitudeAtEitherGradPoleIsValidForDistance() {
        var crs = CrsRegistry.getGeographicCoordinateReferenceSystemForEPSG(4807);
        var equator = point(crs, Positions.mkPosition(crs, 0, 0));
        // A pole is one quarter circumference from the equator, irrespective of longitude.
        var quarterEquator = point(crs, Positions.mkPosition(crs, 100, 0));
        double expected = ops.distance(equator, quarterEquator, EarthModel.SPHERE);
        for (double latitude : new double[]{-100, 100}) {
            var pole = point(crs, Positions.mkPosition(crs, 17, latitude));
            assertEquals(expected, ops.distance(equator, pole, EarthModel.SPHERE), 1e-8);
        }
    }

    @Test
    public void heightsAreIgnored() {
        CoordinateReferenceSystem<G3D> wgs84h = WGS84.addVerticalSystem(LinearUnit.METER, G3D.class);
        assertEquals(A * Math.PI / 2, ops.length(linestring(wgs84h, g(0, 0, 0), g(90, 0, 10_000))), 1e-8);
    }

    // ------------------------------------------------------------------------------------------------------------
    // topology

    private static final Polygon<G2D> SQUARE = polygon(WGS84, ring(g(0, 0), g(10, 0), g(10, 10), g(0, 10), g(0, 0)));

    @Test
    public void predicatesAndRelate() {
        Point<G2D> inside = point(WGS84, g(5, 5)), outside = point(WGS84, g(-5, 5));
        assertTrue(ops.contains(SQUARE, inside));
        assertTrue(ops.within(inside, SQUARE));
        assertTrue(ops.covers(SQUARE, inside));
        assertTrue(ops.coveredBy(inside, SQUARE));
        assertTrue(ops.intersects(SQUARE, inside));
        assertTrue(ops.disjoint(SQUARE, outside));
        assertTrue(ops.touches(SQUARE, point(WGS84, g(0, 5))));
        assertTrue(ops.crosses(linestring(WGS84, g(-5, 5), g(5, 5)), SQUARE));
        assertTrue(ops.overlaps(SQUARE, polygon(WGS84, ring(g(5, 5), g(15, 5), g(15, 15), g(5, 15), g(5, 5)))));
        assertTrue(ops.equalsTopologically(SQUARE, polygon(WGS84, ring(g(10, 10), g(0, 10), g(0, 0), g(10, 0),
                g(10, 10)))));
        assertEquals("0FFFFF212", ops.relate(inside, SQUARE).toString());
        assertTrue(ops.relates(inside, SQUARE, "T*F**F***"));
        // the reverse is the complement
        assertTrue(ops.within(outside, ops.reverse(SQUARE)));
    }

    @Test
    public void validitySimplicityBoundary() {
        assertTrue(ops.isValid(SQUARE));
        assertTrue(ops.isValid(ops.reverse(SQUARE)));
        assertFalse(ops.isValid(polygon(WGS84, ring(g(0, 0), g(10, 10), g(10, 0), g(0, 10), g(0, 0)))));
        assertTrue(ops.isSimple(linestring(WGS84, g(0, 0), g(10, 0))));
        assertFalse(ops.isSimple(linestring(WGS84, g(0, 0), g(10, 10), g(10, 0), g(0, 10))));
        assertEquals(multipoint(point(WGS84, g(0, 0)), point(WGS84, g(10, 0))),
                ops.boundary(linestring(WGS84, g(0, 0), g(5, 0), g(10, 0))));
    }

    @Test
    public void postGisOrientation() {
        Polygon<G2D> clockwise = polygon(WGS84, ring(g(0, 0), g(0, 10), g(10, 10), g(10, 0), g(0, 0)));
        assertTrue(ops.disjoint(point(WGS84, g(5, 5)), clockwise));
        assertEquals(SQUARE, ops.fromPostGisOrientation(clockwise));
        assertSame(SQUARE, ops.fromPostGisOrientation(SQUARE));
    }

    @Test
    public void topologyRequiresTheSameCrsInDegrees() {
        GeographicCoordinateReferenceSystem<G2D> nad27 = CrsRegistry.getGeographicCoordinateReferenceSystemForEPSG(4267);
        assertInvalid(() -> ops.intersects(SQUARE, point(nad27, g(5, 5))));
        GeographicCoordinateReferenceSystem<G2D> ntf = CrsRegistry.getGeographicCoordinateReferenceSystemForEPSG(4807);
        assertInvalid(() -> ops.isValid(point(ntf, g(5, 5))));
        assertInvalid(() -> ops.intersects(point(ntf, g(5, 5)), point(ntf, g(5, 5))));
        // antipodal consecutive positions
        assertInvalid(() -> ops.intersects(linestring(WGS84, g(0, 0), g(180, 0)), SQUARE));
        assertFalse(ops.isValid(linestring(WGS84, g(0, 0), g(180, 0))));
        // other datums in degrees are fine
        assertTrue(ops.intersects(point(nad27, g(5, 5)), polygon(nad27, ring(g(0, 0), g(10, 0), g(10, 10), g(0, 0)))));
    }

    @Test
    public void overlay() {
        Polygon<G2D> other = polygon(WGS84, ring(g(5, 0), g(15, 0), g(15, 10), g(5, 10), g(5, 0)));
        Geometry<G2D> intersection = ops.intersection(SQUARE, other);
        assertTrue(ops.isValid(intersection));
        assertTrue(ops.contains(intersection, point(WGS84, g(7, 5))));
        assertFalse(ops.intersects(intersection, point(WGS84, g(2, 5))));
        Geometry<G2D> union = ops.union(SQUARE, other);
        assertTrue(ops.contains(union, point(WGS84, g(2, 5))));
        assertTrue(ops.contains(union, point(WGS84, g(12, 5))));
        Geometry<G2D> difference = ops.difference(SQUARE, other);
        assertTrue(ops.contains(difference, point(WGS84, g(2, 5))));
        assertFalse(ops.intersects(difference, point(WGS84, g(7, 5))));
        Geometry<G2D> symDifference = ops.symmetricDifference(SQUARE, other);
        assertTrue(symDifference instanceof MultiPolygon);
        assertTrue(ops.equalsTopologically(union, ops.unaryUnion(geometrycollection(SQUARE, other))));
        // the difference with the complement of the other square is the intersection
        assertTrue(ops.equalsTopologically(intersection, ops.difference(SQUARE, ops.reverse(other))));
        assertInvalid(() -> ops.union(SQUARE, ops.reverse(SQUARE)));
        GeographicCoordinateReferenceSystem<G2D> nad27 = CrsRegistry.getGeographicCoordinateReferenceSystemForEPSG(4267);
        assertInvalid(() -> ops.intersection(SQUARE, polygon(nad27, ring(g(0, 0), g(10, 0), g(10, 10), g(0, 0)))));
    }

    /**
     * The crossings of the meridian 10 with the parallels of the other polygon lie within the snap radius of the
     * nodes (10, 0) and (10, 5) of the grid of half a degree.
     */
    @Test
    public void overlayOnAGrid() {
        org.geolatte.geom.cga.Grid grid = org.geolatte.geom.cga.Grid.fixed("0.5");
        Polygon<G2D> other = polygon(WGS84, ring(g(5.1, 0.2), g(15, 0.2), g(15, 5), g(5.1, 5), g(5.1, 0.2)));
        Geometry<G2D> intersection = ops.intersection(SQUARE, other, grid);
        assertEquals(5, intersection.getNumPositions());
        assertTrue(ops.equalsTopologically(intersection,
                polygon(WGS84, ring(g(5, 0), g(10, 0), g(10, 5), g(5, 5), g(5, 0)))));
        List<Geometry<G2D>> results = Arrays.asList(intersection, ops.union(SQUARE, other, grid),
                ops.difference(SQUARE, other, grid), ops.symmetricDifference(SQUARE, other, grid));
        for (Geometry<G2D> r : results) {
            assertTrue(ops.isValid(r));
            for (G2D p : r.getPositions()) {
                assertEquals(0, p.getLon() % 0.5, 0);
                assertEquals(0, p.getLat() % 0.5, 0);
            }
        }
        assertEquals(results.get(1), ops.unaryUnion(geometrycollection(SQUARE, other), grid));
        assertEquals(results.get(1), ops.reducePrecision(geometrycollection(SQUARE, other), grid));
        assertEquals(ops.union(SQUARE, other), ops.union(SQUARE, other, org.geolatte.geom.cga.Grid.DOUBLE));
        assertInvalid(() -> ops.reducePrecision(SQUARE, org.geolatte.geom.cga.Grid.fixed("0.7")));
        GeographicCoordinateReferenceSystem<G2D> nad27 = CrsRegistry.getGeographicCoordinateReferenceSystemForEPSG(4267);
        assertInvalid(() -> ops.union(SQUARE, polygon(nad27, ring(g(0, 0), g(10, 0), g(10, 10), g(0, 0))), grid));
    }

    @Test
    public void overlayKeepsHeights() {
        CoordinateReferenceSystem<G3D> wgs84h = WGS84.addVerticalSystem(LinearUnit.METER, G3D.class);
        LineString<G3D> line = linestring(wgs84h, g(-10, 5, 100), g(10, 5, 300));
        Polygon<G3D> square = polygon(wgs84h, ring(g(0, 0, 0), g(20, 0, 0), g(20, 10, 0), g(0, 10, 0), g(0, 0, 0)));
        Geometry<G3D> inside = ops.intersection(line, square);
        assertTrue(inside instanceof LineString);
        // the new vertex at the crossing with the meridian 0 gets the height interpolated along the line
        G3D start = inside.getPositionN(0), end = inside.getPositionN(1);
        assertEquals(0, start.getLon(), 1e-12);
        assertEquals(200, start.getHeight(), 1e-6);
        assertEquals(300, end.getHeight(), 0);
    }
}
