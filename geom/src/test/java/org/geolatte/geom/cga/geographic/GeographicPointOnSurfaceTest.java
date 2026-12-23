package org.geolatte.geom.cga.geographic;

import org.geolatte.geom.*;
import org.geolatte.geom.crs.CoordinateReferenceSystem;
import org.geolatte.geom.crs.CrsRegistry;
import org.geolatte.geom.crs.Units;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.geolatte.geom.builder.DSL.*;
import static org.geolatte.geom.crs.CoordinateReferenceSystems.WGS84;
import static org.junit.Assert.*;

public class GeographicPointOnSurfaceTest {

    private static final GeographicGeometryOperations OPS = GeographicGeometryOperations.Default;

    // ---- polygons --------------------------------------------------------------------------------------------------

    @Test
    public void emptyGeometry() {
        Point<G2D> point = GeographicPointOnSurface.of(new Polygon<>(WGS84));
        assertTrue(point.isEmpty());
        assertEquals(WGS84, point.getCoordinateReferenceSystem());
    }

    @Test
    public void aSquare() {
        Polygon<G2D> square = polygon(WGS84, ring(g(0, 0), g(2, 0), g(2, 2), g(0, 2), g(0, 0)));
        Point<G2D> point = assertInterior(square);
        // near the middle
        assertEquals(1, point.getPosition().getLon(), 0.5);
        assertEquals(1, point.getPosition().getLat(), 0.5);
    }

    @Test
    public void aHoleInTheMiddle() {
        Polygon<G2D> frame = polygon(WGS84, ring(g(0, 0), g(10, 0), g(10, 10), g(0, 10), g(0, 0)),
                ring(g(1, 1), g(1, 9), g(9, 9), g(9, 1), g(1, 1)));
        assertInterior(frame);
        // a U shape, whose middle is outside
        assertInterior(polygon(WGS84, ring(g(0, 0), g(10, 0), g(10, 10), g(9, 10), g(9, 1), g(1, 1), g(1, 10),
                g(0, 10), g(0, 0))));
    }

    @Test
    public void aroundAPoleAndAcrossTheAntimeridian() {
        Polygon<G2D> arctic = polygon(WGS84, ring(g(0, 66.5), g(90, 66.5), g(180, 66.5), g(-90, 66.5), g(0, 66.5)));
        assertInterior(arctic);
        Polygon<G2D> antarctic = polygon(WGS84, ring(g(0, -70), g(-90, -70), g(180, -70), g(90, -70), g(0, -70)));
        assertInterior(antarctic);
        Polygon<G2D> fiji = polygon(WGS84, ring(g(177, -19), g(-178, -19), g(-178, -15), g(177, -15), g(177, -19)));
        Point<G2D> point = assertInterior(fiji);
        assertTrue(Math.abs(point.getPosition().getLon()) > 177);
    }

    @Test
    public void largerThanAHemisphere() {
        Polygon<G2D> square = polygon(WGS84, ring(g(0, 0), g(1, 0), g(1, 1), g(0, 1), g(0, 0)));
        Polygon<G2D> rest = OPS.reverse(square);
        Point<G2D> point = assertInterior(rest);
        assertFalse(OPS.intersects(square, point));
        // everything south of the arctic ring
        assertInterior(OPS.reverse(polygon(WGS84, ring(g(0, 66.5), g(90, 66.5), g(180, 66.5), g(-90, 66.5),
                g(0, 66.5)))));
    }

    @Test
    public void aHemisphere() {
        // the vertices have no middle: the scan ellipses through the middle of the longest edges find the point
        Polygon<G2D> north = polygon(WGS84, ring(g(0, 0), g(90, 0), g(180, 0), g(-90, 0), g(0, 0)));
        Point<G2D> point = assertInterior(north);
        assertTrue(point.getPosition().getLat() > 0);
        Polygon<G2D> west = polygon(WGS84, ring(g(0, -90), g(0, 0), g(0, 90), g(180, 0), g(0, -90)));
        assertInterior(west);
    }

    @Test
    public void slivers() {
        // a triangle 10 km long and 1 mm wide, and one along the equator
        assertInterior(polygon(WGS84, ring(g(4, 50), g(4.1, 50.05), g(4.1, 50.05 + 1e-8), g(4, 50))));
        assertInterior(polygon(WGS84, ring(g(0, 0), g(1, 1e-9), g(2, 0), g(0, 0))));
        // one ulp wide along the meridian 100: no position with double coordinates lies in its interior, the
        // candidates lie on the meridian edge or outside, and the result is a vertex
        double u = Math.ulp(100.0);
        Polygon<G2D> meridian = polygon(WGS84, ring(g(100, 0), g(100 + u, 5), g(100, 10), g(100, 0)));
        Point<G2D> vertex = GeographicPointOnSurface.of(meridian);
        assertFalse(OPS.contains(meridian, vertex));
        assertOnSurface(meridian);
        // so thin that the double nearest to the middle of the crossings can lie on its boundary or outside
        Random random = new Random(7);
        for (int k = 0; k < 200; k++) {
            double lon = 360 * random.nextDouble() - 180, lat = 170 * random.nextDouble() - 85;
            double dLon = 1e-3 * random.nextDouble(), dLat = 1e-3 * random.nextDouble();
            double eps = Math.ulp(lat) * (1 + random.nextInt(64));
            Polygon<G2D> sliver = polygon(WGS84, ring(g(lon, lat), g(lon + dLon, lat + dLat),
                    g(lon + dLon, lat + dLat + eps), g(lon, lat)));
            assertOnSurface(sliver);
        }
    }

    @Test
    public void zeroAreaCountsAsItsRing() {
        // the ring has three distinct positions on the equator: no interior
        Polygon<G2D> flat = polygon(WGS84, ring(g(0, 0), g(2, 0), g(1, 0), g(0, 0)));
        Point<G2D> point = GeographicPointOnSurface.of(flat);
        assertEquals(g(1, 0), point.getPosition());
    }

    @Test
    public void multipolygonsAndCollections() {
        Polygon<G2D> small = polygon(WGS84, ring(g(0, 0), g(1, 0), g(1, 1), g(0, 1), g(0, 0)));
        Polygon<G2D> large = polygon(WGS84, ring(g(10, 0), g(20, 0), g(20, 10), g(10, 10), g(10, 0)));
        MultiPolygon<G2D> both = multipolygon(small, large);
        Point<G2D> point = assertInterior(both);
        // the widest interval is in the large polygon
        assertTrue(OPS.contains(large, point));
        // polygons count first, then lines, then points
        GeometryCollection<G2D> collection = geometrycollection(point(WGS84, g(50, 50)),
                linestring(WGS84, g(40, 40), g(41, 41)), small);
        assertTrue(OPS.contains(small, GeographicPointOnSurface.of(collection)));
    }

    @Test
    public void randomPolygons() {
        Random random = new Random(11);
        for (int run = 0; run < 300; run++) {
            Polygon<G2D> star = star(random);
            assertInterior(star);
            assertInterior(OPS.reverse(star));
        }
    }

    @Test
    public void overlayResults() {
        Random random = new Random(5);
        for (int run = 0; run < 40; run++) {
            Point<G2D> centre = point(WGS84, randomPosition(random));
            double d = 1000 * Math.exp(Math.log(5e3) * random.nextDouble());   // 1 km to 5,000 km
            Geometry<G2D> disc = OPS.buffer(centre, d);
            assertInterior(disc);
            // an annulus, whose middle is outside
            Geometry<G2D> annulus = OPS.difference(disc, OPS.buffer(centre, d * 0.9));
            assertInterior(annulus);
            // two discs, and what remains of the world
            Geometry<G2D> two = OPS.union(disc, OPS.buffer(point(WGS84, randomPosition(random)), d));
            assertInterior(two);
            assertInterior(OPS.complement(two));
        }
    }

    // ---- lines and points ------------------------------------------------------------------------------------------

    @Test
    public void linesGiveAnInteriorVertex() {
        assertEquals(g(1, 1), GeographicPointOnSurface.of(linestring(WGS84, g(0, 0), g(1, 1), g(2, 0)))
                .getPosition());
        // no interior vertex: the endpoint nearest to the middle of the vertices, at longitude 1.875
        assertEquals(g(2.5, 0), GeographicPointOnSurface.of(multilinestring(linestring(WGS84, g(0, 0), g(1, 0)),
                linestring(WGS84, g(2.5, 0), g(4, 0)))).getPosition());
        // a closed line has no endpoints
        Point<G2D> onRing = GeographicPointOnSurface.of(linestring(WGS84, g(0, 0), g(10, 0), g(10, 10), g(0, 0)));
        assertTrue(OPS.intersects(linestring(WGS84, g(0, 0), g(10, 0), g(10, 10), g(0, 0)), onRing));
    }

    @Test
    public void pointsGiveTheNearestToTheMiddle() {
        assertEquals(g(1, 1), GeographicPointOnSurface.of(multipoint(WGS84, g(0, 0), g(1, 1), g(2, 2)))
                .getPosition());
        // across the antimeridian, the middle is at 180
        assertEquals(g(179, 0), GeographicPointOnSurface.of(multipoint(WGS84, g(170, 0), g(179, 0), g(-170, 0)))
                .getPosition());
        // no middle: the first
        assertEquals(g(0, 0), GeographicPointOnSurface.of(multipoint(WGS84, g(0, 0), g(180, 0))).getPosition());
    }

    // ---- results ---------------------------------------------------------------------------------------------------

    @Test
    public void otherCoordinatesAreNaN() {
        CoordinateReferenceSystem<G3D> crs = WGS84.addVerticalSystem(Units.METER, G3D.class);
        Polygon<G3D> square = polygon(crs, ring(g(0, 0, 5), g(2, 0, 5), g(2, 2, 5), g(0, 2, 5), g(0, 0, 5)));
        Point<G3D> point = GeographicPointOnSurface.of(square);
        assertEquals(crs, point.getCoordinateReferenceSystem());
        assertTrue(Double.isNaN(point.getPosition().getHeight()));
        assertTrue(point.getPosition().getLon() > 0 && point.getPosition().getLon() < 2);
    }

    @Test
    public void throughTheOperations() {
        Polygon<G2D> square = polygon(WGS84, ring(g(0, 0), g(2, 0), g(2, 2), g(0, 2), g(0, 0)));
        assertEquals(GeographicPointOnSurface.of(square), OPS.pointOnSurface(square));
        assertTrue(OPS.pointOnSurface(new MultiPolygon<>(WGS84)).isEmpty());
    }

    @Test(expected = IllegalArgumentException.class)
    public void aCrsInOtherUnitsThrows() {
        // NTF (Paris), in grads
        CoordinateReferenceSystem<G2D> grads = CrsRegistry.getGeographicCoordinateReferenceSystemForEPSG(4807);
        GeographicPointOnSurface.of(polygon(grads, ring(g(0, 0), g(2, 0), g(2, 2), g(0, 2), g(0, 0))));
    }

    // ---- helpers ---------------------------------------------------------------------------------------------------

    // the point lies in the interior, decided exactly
    private static <G extends Geometry<G2D>> Point<G2D> assertInterior(G geometry) {
        Point<G2D> point = GeographicPointOnSurface.of(geometry);
        assertFalse(point.isEmpty());
        assertTrue(geometry + ": " + point, OPS.contains(geometry, point));
        return point;
    }

    // the point lies on the geometry: in its interior, or a vertex if it found none
    private static void assertOnSurface(Polygon<G2D> polygon) {
        Point<G2D> point = GeographicPointOnSurface.of(polygon);
        if (OPS.contains(polygon, point)) return;
        boolean vertex = false;
        for (G2D p : polygon.getExteriorRing().getPositions()) vertex |= p.equals(point.getPosition());
        assertTrue(polygon + ": " + point, vertex);
    }

    // a valid polygon that is star-shaped around a random centre, with 3 to 40 vertices, from 1 m to 6,000 km across
    private static Polygon<G2D> star(Random random) {
        Polygon<G2D> star;
        do {
            star = starCandidate(random);
        } while (!OPS.isValid(star));
        return star;
    }

    private static Polygon<G2D> starCandidate(Random random) {
        G2D centre = randomPosition(random);
        int n = 3 + random.nextInt(38);
        double scale = Math.toRadians(1e-5 * Math.exp(Math.log(5e6) * random.nextDouble()));
        List<G2D> ps = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            double azimuth = -2 * Math.PI * (i + 0.8 * random.nextDouble()) / n;   // clockwise azimuths: ccw ring
            ps.add(direct(centre.getLon(), centre.getLat(), azimuth, scale * (0.1 + random.nextDouble())));
        }
        ps.add(ps.get(0));
        return polygon(WGS84, ring(ps.toArray(new G2D[0])));
    }

    private static G2D randomPosition(Random random) {
        return g(360 * random.nextDouble() - 180, Math.toDegrees(Math.asin(2 * random.nextDouble() - 1)));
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
