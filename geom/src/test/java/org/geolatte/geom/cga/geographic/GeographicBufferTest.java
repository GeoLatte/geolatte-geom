package org.geolatte.geom.cga.geographic;

import org.geolatte.geom.*;
import org.geolatte.geom.GeographicGeometryOperations.EarthModel;
import org.geolatte.geom.cga.BufferParameters;
import org.geolatte.geom.geodesic.Geodesic;
import org.geolatte.geom.geodesic.GeodesicData;
import org.geolatte.geom.geodesic.PolygonArea;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.geolatte.geom.builder.DSL.*;
import static org.geolatte.geom.crs.CoordinateReferenceSystems.WGS84;
import static org.junit.Assert.*;

public class GeographicBufferTest {

    private static final double SPHERE = (2 * 6378137 + 6378137 * (1 - 1 / 298.257223563)) / 3;
    private static final Geodesic SPHERE_GEODESIC = new Geodesic(SPHERE, 0);

    private static Point<G2D> pt(double lon, double lat) {
        return point(WGS84, g(lon, lat));
    }

    private static Polygon<G2D> box(double lon0, double lat0, double lon1, double lat1) {
        return polygon(WGS84, ring(g(lon0, lat0), g(lon1, lat0), g(lon1, lat1), g(lon0, lat1), g(lon0, lat0)));
    }

    private static double area(Geometry<G2D> g) {
        return GeographicArea.of(g, EarthModel.SPHEROID);
    }

    private static Geometry<G2D> checked(Geometry<G2D> g) {
        assertTrue("not valid", GeographicValidity.isValid(g));
        assertTrue(g instanceof Polygon || g instanceof MultiPolygon);
        return g;
    }

    /** The area of the geodesic circle of radius d around (lon, lat), from a dense polygon. */
    private static double circleArea(double lon, double lat, double d) {
        PolygonArea polygon = new PolygonArea(Geodesic.WGS84, false);
        for (int i = 0; i < 4096; i++) {
            GeodesicData g = Geodesic.WGS84.Direct(lat, lon, -360.0 * i / 4096, d);
            polygon.AddPoint(g.lat2, g.lon2);
        }
        return Math.abs(polygon.Compute(false, true).area);
    }

    // ---- an oracle: the certified distance of G7 ------------------------------------------------------------------

    /**
     * Checks sample points around the geometry: with round joins and caps, a point in the buffer is within the
     * distance of the geometry, and a point within d_in of it is in the buffer (mirrored for a negative distance).
     */
    private static void checkWithOracle(Geometry<G2D> geometry, double d, BufferParameters parameters,
                                        EarthModel model, long seed) {
        Geometry<G2D> buffer = checked(GeographicBuffer.buffer(geometry, d, parameters, model));
        Random random = new Random(seed);
        double ad = Math.abs(d);
        double h = parameters.getJoin() == BufferParameters.Join.ROUND ? parameters.getSimplifyFactor() * ad : 0;
        double inner = ad * (1 - 1.001e-3) * Math.cos(3 * Math.PI / (8 * parameters.getQuadrantSegments())) - 2 * h
                - 1e-6;
        boolean polygonal = geometry instanceof Polygon || geometry instanceof MultiPolygon;
        Geometry<G2D> boundary = polygonal ? GeographicBoundary.of(geometry) : geometry;
        List<G2D> vertices = new ArrayList<>();
        for (G2D p : geometry.getPositions()) vertices.add(p);
        Geodesic geodesic = model == EarthModel.SPHERE ? SPHERE_GEODESIC : Geodesic.WGS84;
        for (int s = 0; s < 60; s++) {
            G2D v = vertices.get(random.nextInt(vertices.size()));
            double r = s % 2 == 0 ? 1.3 * ad * random.nextDouble() : ad * (0.98 + 0.04 * random.nextDouble());
            GeodesicData g = geodesic.Direct(v.getLat(), v.getLon(), 360 * random.nextDouble(), r);
            Point<G2D> x = pt(g.lon2, g.lat2);
            double distance = GeographicDistance.of(x, boundary, model);
            boolean inGeometry = polygonal && GeographicRelate.intersects(geometry, x);
            boolean in = GeographicRelate.intersects(buffer, x);
            if (d > 0) {
                double toGeometry = inGeometry ? 0 : distance;
                if (in) assertTrue("outside the buffer: " + toGeometry, toGeometry <= ad + 1e-6 + 2e-9 * ad);
                if (toGeometry < inner) assertTrue("missed at " + toGeometry, in);
            } else {
                if (in) assertTrue("not eroded at " + distance, inGeometry && distance >= inner);
                if (inGeometry && distance > ad + 1e-6 + 2e-9 * ad) assertTrue("over eroded at " + distance, in);
            }
        }
    }

    // ---- points --------------------------------------------------------------------------------------------------

    @Test
    public void pointBufferLiesInsideTheGeodesicCircle() {
        for (double d : new double[]{1, 1000, 1e5, 1e6, 5e6}) {
            Geometry<G2D> b = checked(GeographicBuffer.buffer(pt(4.35, 50.85), d));
            double circle = circleArea(4.35, 50.85, d);
            double a = area(b);
            // a 32-gon inscribed in the circle of radius d (1 - 1e-3): about 0.9916 of the circle
            assertTrue(d + ": " + a / circle, a < circle && a > 0.99 * circle);
            assertEquals(33, b.getNumPositions());
        }
    }

    @Test
    public void pointsAtThePoleAndOnTheAntimeridian() {
        Geometry<G2D> pole = checked(GeographicBuffer.buffer(pt(0, 90), 1e5));
        assertTrue(GeographicRelate.contains(pole, pt(123, 89.5)));
        assertFalse(GeographicRelate.contains(pole, pt(123, 89)));
        Geometry<G2D> east = checked(GeographicBuffer.buffer(pt(180, 0), 1e4));
        assertTrue(GeographicRelate.contains(east, pt(-179.95, 0)));
        assertTrue(GeographicRelate.contains(east, pt(179.95, 0)));
        assertEquals(area(checked(GeographicBuffer.buffer(pt(0, 0), 1e4))), area(east), 1e-6 * area(east));
    }

    @Test
    public void pointCaps() {
        BufferParameters flat = BufferParameters.DEFAULT.withEndCap(BufferParameters.EndCap.FLAT);
        assertTrue(GeographicBuffer.buffer(pt(4, 50), 1000, flat).isEmpty());
        BufferParameters square = BufferParameters.DEFAULT.withEndCap(BufferParameters.EndCap.SQUARE);
        Geometry<G2D> b = checked(GeographicBuffer.buffer(pt(4, 50), 1000, square));
        assertEquals(4 * 0.999 * 0.999 * 1e6, area(b), 1e3);
    }

    @Test
    public void multiPoint() {
        Geometry<G2D> mp = multipoint(pt(4, 50), pt(4.01, 50), pt(5, 51));
        checkWithOracle(mp, 1000, BufferParameters.DEFAULT, EarthModel.SPHEROID, 1);
        assertTrue(GeographicBuffer.buffer(mp, 1000) instanceof MultiPolygon);
    }

    // ---- lines ---------------------------------------------------------------------------------------------------

    @Test
    public void lineWithEveryStyle() {
        LineString<G2D> line = linestring(WGS84, g(0, 0), g(1, 0), g(1, 1));
        for (BufferParameters.Join join : BufferParameters.Join.values()) {
            for (BufferParameters.EndCap cap : BufferParameters.EndCap.values()) {
                BufferParameters p = BufferParameters.DEFAULT.withJoin(join).withEndCap(cap);
                Geometry<G2D> b = checked(GeographicBuffer.buffer(line, 5000, p));
                // about 221.9 km times 10 km, plus the caps and the join
                double a = area(b);
                assertTrue(join + "/" + cap + ": " + a, a > 2.2e9 && a < 2.4e9);
            }
        }
        checkWithOracle(line, 5000, BufferParameters.DEFAULT, EarthModel.SPHEROID, 2);
    }

    @Test
    public void mitreJoinReachesTheCorner() {
        // the outer corner of a right angle: the mitre point lies at d / cos(45 degrees) from the vertex
        LineString<G2D> line = linestring(WGS84, g(0, 0), g(1, 0), g(1, 1));
        BufferParameters mitre = BufferParameters.DEFAULT.withJoin(BufferParameters.Join.MITRE);
        Geometry<G2D> b = GeographicBuffer.buffer(line, 5000, mitre);
        GeodesicData corner = Geodesic.WGS84.Direct(0, 1, 135, 5000 * Math.sqrt(2) * 0.99);
        assertTrue(GeographicRelate.contains(b, pt(corner.lon2, corner.lat2)));
        Geometry<G2D> round = GeographicBuffer.buffer(line, 5000);
        assertFalse(GeographicRelate.contains(round, pt(corner.lon2, corner.lat2)));
    }

    @Test
    public void selfCrossingAndClosedLines() {
        LineString<G2D> crossing = linestring(WGS84, g(0, 0), g(0.2, 0.2), g(0.2, 0), g(0, 0.2));
        checkWithOracle(crossing, 3000, BufferParameters.DEFAULT, EarthModel.SPHEROID, 3);
        LineString<G2D> closed = linestring(WGS84, g(0, 0), g(0.5, 0), g(0.5, 0.5), g(0, 0.5), g(0, 0));
        Geometry<G2D> b = checked(GeographicBuffer.buffer(closed, 1000));
        assertEquals(1, ((Polygon<G2D>) b).getNumInteriorRing());
        checkWithOracle(closed, 1000, BufferParameters.DEFAULT, EarthModel.SPHEROID, 4);
    }

    @Test
    public void lineAcrossTheAntimeridianAndNearAPole() {
        checkWithOracle(linestring(WGS84, g(179, 10), g(-179, 11), g(-178, 9)), 20000, BufferParameters.DEFAULT,
                EarthModel.SPHEROID, 5);
        checkWithOracle(linestring(WGS84, g(0, 89), g(90, 89), g(180, 89.5)), 20000, BufferParameters.DEFAULT,
                EarthModel.SPHEROID, 6);
    }

    @Test
    public void longEdgesAndLargeDistances() {
        // edges of thousands of kilometres are subdivided so that the offset chords stay inside the buffer
        LineString<G2D> line = linestring(WGS84, g(-30, 10), g(30, 20));
        checkWithOracle(line, 1e6, BufferParameters.DEFAULT, EarthModel.SPHEROID, 7);
        checkWithOracle(line, 3e6, BufferParameters.DEFAULT, EarthModel.SPHEROID, 8);
    }

    @Test
    public void denseNoisyLine() {
        // many inside turns closer together than the distance: long spikes, handled per chunk
        Random random = new Random(9);
        int n = 400;
        G2D[] ps = new G2D[n];
        for (int i = 0; i < n; i++) {
            ps[i] = g(4 + i * 1.5e-4, 50 + 2e-3 * Math.sin(i / 20.0) + 5e-5 * random.nextGaussian());
        }
        LineString<G2D> line = linestring(WGS84, ps);
        checkWithOracle(line, 500, BufferParameters.DEFAULT.withSimplifyFactor(0), EarthModel.SPHEROID, 10);
        checkWithOracle(line, 500, BufferParameters.DEFAULT, EarthModel.SPHEROID, 11);
        checkWithOracle(line, 500, BufferParameters.DEFAULT.withSimplifyFactor(0.1), EarthModel.SPHEROID, 12);
    }

    // ---- polygons ------------------------------------------------------------------------------------------------

    @Test
    public void polygonWithAHole() {
        Polygon<G2D> p = polygon(WGS84, ring(g(0, 0), g(1, 0), g(1, 1), g(0, 1), g(0, 0)),
                ring(g(0.4, 0.4), g(0.4, 0.6), g(0.6, 0.6), g(0.6, 0.4), g(0.4, 0.4)));
        checkWithOracle(p, 2000, BufferParameters.DEFAULT, EarthModel.SPHEROID, 13);
        checkWithOracle(p, -2000, BufferParameters.DEFAULT, EarthModel.SPHEROID, 14);
        // a distance larger than half the hole closes it
        Geometry<G2D> closed = checked(GeographicBuffer.buffer(p, 15000));
        assertEquals(0, ((Polygon<G2D>) closed).getNumInteriorRing());
    }

    @Test
    public void erosionUntilTheSquareVanishes() {
        Polygon<G2D> square = box(0, 0, 0.1, 0.1);
        Geometry<G2D> eroded = checked(GeographicBuffer.buffer(square, -1000));
        assertFalse(eroded.isEmpty());
        assertTrue(area(eroded) < area(square));
        assertTrue(GeographicBuffer.buffer(square, -6000).isEmpty());
    }

    @Test
    public void erosionOfAnLShape() {
        Polygon<G2D> l = polygon(WGS84, ring(g(0, 0), g(0.3, 0), g(0.3, 0.1), g(0.1, 0.1), g(0.1, 0.3),
                g(0, 0.3), g(0, 0)));
        checkWithOracle(l, -2000, BufferParameters.DEFAULT, EarthModel.SPHEROID, 15);
        checkWithOracle(l, -2000, BufferParameters.DEFAULT.withQuadrantSegments(2), EarthModel.SPHEROID, 16);
    }

    @Test
    public void zeroDistanceIsTheUnionOfThePolygons() {
        MultiPolygon<G2D> mp = multipolygon(box(0, 0, 1, 1), box(0.5, 0.5, 1.5, 1.5));
        Geometry<G2D> b = checked(GeographicBuffer.buffer(mp, 0));
        assertTrue(GeographicRelate.equalsTopologically(GeographicOverlay.unaryUnion(mp), b));
        assertTrue(GeographicBuffer.buffer(linestring(WGS84, g(0, 0), g(1, 1)), 0).isEmpty());
    }

    @Test
    public void collectionWithOverlappingPolygonsIsUnitedBeforeErosion() {
        Geometry<G2D> c = geometrycollection(box(0, 0, 0.1, 0.1), box(0.05, 0, 0.15, 0.1));
        Geometry<G2D> b = checked(GeographicBuffer.buffer(c, -2000));
        // the eroded union is one polygon
        assertTrue(b instanceof Polygon);
    }

    @Test
    public void largePolygon() {
        // larger than a hemisphere: the complement of a small square
        Polygon<G2D> outside = org.geolatte.geom.cga.Reverse.of(box(0, 0, 1, 1));
        Geometry<G2D> b = checked(GeographicBuffer.buffer(outside, 10000));
        assertTrue(GeographicRelate.contains(b, pt(0.5, -0.05)));
        assertFalse(GeographicRelate.contains(b, pt(0.5, 0.5)));
        Geometry<G2D> e = checked(GeographicBuffer.buffer(outside, -10000));
        assertFalse(GeographicRelate.contains(e, pt(0.5, -0.05)));
        assertTrue(GeographicRelate.contains(e, pt(0.5, -0.2)));
    }

    // ---- the sphere ------------------------------------------------------------------------------------------------

    @Test
    public void sphereModel() {
        Polygon<G2D> p = box(10, 40, 11, 41);
        checkWithOracle(p, 5000, BufferParameters.DEFAULT, EarthModel.SPHERE, 17);
        checkWithOracle(linestring(WGS84, g(0, 0), g(2, 1)), 50000, BufferParameters.DEFAULT, EarthModel.SPHERE, 18);
    }

    // ---- arguments ------------------------------------------------------------------------------------------------

    @Test
    public void emptyGeometry() {
        assertTrue(GeographicBuffer.buffer(new LineString<>(WGS84), 1000).isEmpty());
    }

    @Test(expected = IllegalArgumentException.class)
    public void tooLargeDistanceThrows() {
        GeographicBuffer.buffer(pt(0, 0), 5.1e6);
    }

    @Test(expected = IllegalArgumentException.class)
    public void nanDistanceThrows() {
        GeographicBuffer.buffer(pt(0, 0), Double.NaN);
    }

    @Test
    public void throughTheOperations() {
        LineString<G2D> line = linestring(WGS84, g(0, 0), g(1, 0));
        assertTrue(GeographicRelate.equalsTopologically(GeographicBuffer.buffer(line, 1000),
                GeographicGeometryOperations.Default.buffer(line, 1000)));
        BufferParameters p = BufferParameters.DEFAULT.withEndCap(BufferParameters.EndCap.FLAT);
        assertTrue(GeographicRelate.equalsTopologically(
                GeographicBuffer.buffer(line, 1000, p, EarthModel.SPHERE),
                GeographicGeometryOperations.Default.buffer(line, 1000, p, EarthModel.SPHERE)));
    }
}
