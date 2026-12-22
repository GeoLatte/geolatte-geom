package org.geolatte.geom.cga.geographic;

import org.geolatte.geom.geodesic.Geodesic;
import org.geolatte.geom.geodesic.GeodesicData;
import org.geolatte.geom.*;
import org.geolatte.geom.GeographicGeometryOperations.EarthModel;
import org.geolatte.geom.cga.BufferParameters;
import org.geolatte.geom.cga.Grid;
import org.geolatte.geom.cga.geographic.exact.FixedLonLatGrid;
import org.junit.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.geolatte.geom.builder.DSL.*;
import static org.geolatte.geom.cga.geographic.GeographicOverlayGridTest.*;
import static org.geolatte.geom.crs.CoordinateReferenceSystems.WGS84;
import static org.junit.Assert.*;

/**
 * The buffer rounded to fixed grids of longitudes and latitudes ({@code docs/geographic-fixed-grid.md}, &sect;7):
 * the buffer on the double grid, rounded by {@code reducePrecision}. Every result is valid, polygonal, with its
 * vertices on the grid, within &kappa;&rho; of the buffer on the double grid, and within the distance plus
 * &kappa;&rho; of the geometry.
 */
public class GeographicBufferGridTest {

    private static final int RUNS = Integer.getInteger("buffergrid.runs", 6);

    // the largest radius of curvature of the ellipsoid, a^2 / b = 6 399 594 m at the poles: an angle between normals
    // of t is at most this times t on the ground
    private static final double CURVATURE = 6.4e6;

    private static final double SPHERE = (2 * 6378137 + 6378137 * (1 - 1 / 298.257223563)) / 3;
    private static final Geodesic SPHERE_GEODESIC = new Geodesic(SPHERE, 0);

    private static Point<G2D> pt(double lon, double lat) {
        return point(WGS84, g(lon, lat));
    }

    private static Polygon<G2D> box(double lon0, double lat0, double lon1, double lat1) {
        return polygon(WGS84, ring(g(lon0, lat0), g(lon1, lat0), g(lon1, lat1), g(lon0, lat1), g(lon0, lat0)));
    }

    private static LineString<G2D> line(double... lonLat) {
        List<G2D> positions = new ArrayList<>();
        for (int i = 0; i < lonLat.length; i += 2) positions.add(g(lonLat[i], lonLat[i + 1]));
        return linestring(WGS84, positions.toArray(new G2D[0]));
    }

    // ---------------------------------------------------------------------------------------------------------

    @Test
    public void theDoubleGridIsTheDefault() {
        Geometry<G2D> line = line(0, 0, 1, 0.5, 2, 0);
        assertEquals(GeographicBuffer.buffer(line, 5000, BufferParameters.DEFAULT, EarthModel.SPHEROID),
                GeographicBuffer.buffer(line, 5000, BufferParameters.DEFAULT, EarthModel.SPHEROID, Grid.DOUBLE));
    }

    @Test
    public void cellSizesThatAreNotAllowedThrow() {
        for (String size : new String[]{"0.7", "2", "1e-11"}) {
            try {
                GeographicBuffer.buffer(pt(0, 0), 1000, BufferParameters.DEFAULT, EarthModel.SPHEROID,
                        Grid.fixed(size));
                fail(size);
            } catch (IllegalArgumentException expected) {
                // as expected
            }
        }
    }

    @Test
    public void points() {
        check(pt(4.3517, 50.8466), 1000, BufferParameters.DEFAULT, EarthModel.SPHEROID, "0.0001", 1);
        check(pt(4.3517, 50.8466), 10_000, BufferParameters.DEFAULT, EarthModel.SPHEROID, "0.001", 2);
        check(pt(-70.1, -33.4), 100_000, BufferParameters.DEFAULT, EarthModel.SPHEROID, "0.01", 3);
        check(multipoint(pt(10, 10), pt(10.05, 10)), 4000, BufferParameters.DEFAULT, EarthModel.SPHEROID, "0.001",
                4);
        check(pt(10, 40), 5000, BufferParameters.DEFAULT, EarthModel.SPHERE, "0.0005", 5);
        // a circle of 1 km on a grid of 1e-7 has 33 vertices, as on the double grid
        Geometry<G2D> fine = check(pt(4.3517, 50.8466), 1000, BufferParameters.DEFAULT, EarthModel.SPHEROID,
                "0.0000001", 6);
        assertEquals(33, fine.getNumPositions());
    }

    @Test
    public void linesWithEveryStyle() {
        LineString<G2D> line = line(0, 0, 0.1, 0.05, 0.2, 0, 0.25, 0.08);
        BufferParameters p = BufferParameters.DEFAULT;
        check(line, 2000, p, EarthModel.SPHEROID, "0.001", 11);
        check(line, 2000, p.withEndCap(BufferParameters.EndCap.FLAT), EarthModel.SPHEROID, "0.001", 12);
        check(line, 2000, p.withEndCap(BufferParameters.EndCap.SQUARE), EarthModel.SPHEROID, "0.001", 13);
        check(line, 2000, p.withJoin(BufferParameters.Join.MITRE), EarthModel.SPHEROID, "0.001", 14);
        check(line, 2000, p.withJoin(BufferParameters.Join.BEVEL), EarthModel.SPHEROID, "0.0005", 15);
        // a line that crosses itself
        check(line(0, 0, 1, 1, 1, 0, 0, 1), 3000, p, EarthModel.SPHEROID, "0.001", 16);
    }

    @Test
    public void polygonsAndErosion() {
        Polygon<G2D> withHole = polygon(WGS84, ring(g(0, 0), g(1, 0), g(1, 1), g(0, 1), g(0, 0)),
                ring(g(0.4, 0.4), g(0.4, 0.6), g(0.6, 0.6), g(0.6, 0.4), g(0.4, 0.4)));
        check(withHole, 5000, BufferParameters.DEFAULT, EarthModel.SPHEROID, "0.001", 21);
        check(withHole, -5000, BufferParameters.DEFAULT, EarthModel.SPHEROID, "0.001", 22);
        // the hole closes
        Geometry<G2D> closed = check(withHole, 15_000, BufferParameters.DEFAULT, EarthModel.SPHEROID, "0.01", 23);
        assertEquals(0, ((Polygon<G2D>) closed).getNumInteriorRing());
        // 0 is the union of the polygons, rounded
        Polygon<G2D> off = box(0.00004, 0.00003, 1.00002, 0.99996);
        assertEquals(box(0, 0, 1, 1), GeographicBuffer.buffer(off, 0, BufferParameters.DEFAULT, EarthModel.SPHEROID,
                Grid.fixed("0.001")));
        // eroded until it vanishes: 1 degree is about 111 km
        assertTrue(GeographicBuffer.buffer(box(0, 0, 1, 1), -60_000, BufferParameters.DEFAULT, EarthModel.SPHEROID,
                Grid.fixed("0.01")).isEmpty());
    }

    /**
     * A buffer thinner than a cell has all its vertices owned by few nodes, and collapses.
     */
    @Test
    public void aBufferSmallerThanACellCollapses() {
        Grid grid = Grid.fixed("0.01");
        Geometry<G2D> small = GeographicBuffer.buffer(pt(0.123, 0.456), 100, BufferParameters.DEFAULT,
                EarthModel.SPHEROID, grid);
        assertTrue(small.isEmpty());
        assertTrue(small instanceof Polygon);
        Geometry<G2D> thin = GeographicBuffer.buffer(line(0.123, 0.456, 1.123, 0.456), 50, BufferParameters.DEFAULT,
                EarthModel.SPHEROID, grid);
        assertTrue(thin.isEmpty());
        // only the large part remains
        Geometry<G2D> both = GeographicBuffer.buffer(multipoint(pt(0.123, 0.456), pt(10, 10)), 100,
                BufferParameters.DEFAULT, EarthModel.SPHEROID, grid);
        assertTrue(both.isEmpty());
        Geometry<G2D> one = check(geometrycollection(pt(0.123, 0.456), box(10, 10, 10.5, 10.5)), 100,
                BufferParameters.DEFAULT, EarthModel.SPHEROID, "0.01", 31);
        assertTrue(one instanceof Polygon);
    }

    @Test
    public void polesAndTheAntimeridian() {
        Geometry<G2D> pole = check(pt(0, 90), 50_000, BufferParameters.DEFAULT, EarthModel.SPHEROID, "0.01", 41);
        assertFalse(GeographicRelate.intersects(pole, pt(0, 89.5)));
        assertTrue(GeographicRelate.contains(pole, pt(0, 90)));
        check(pt(180, 0), 10_000, BufferParameters.DEFAULT, EarthModel.SPHEROID, "0.001", 42);
        check(line(179.5, 10, -179.5, 10.5), 5000, BufferParameters.DEFAULT, EarthModel.SPHEROID, "0.001", 43);
        check(line(0, 89.9, 180, 89.9), 3000, BufferParameters.DEFAULT, EarthModel.SPHEROID, "0.001", 44);
    }

    @Test
    public void emptyGeometry() {
        Geometry<G2D> b = GeographicBuffer.buffer(new LineString<>(WGS84), 1000, BufferParameters.DEFAULT,
                EarthModel.SPHEROID, Grid.fixed("0.001"));
        assertTrue(b.isEmpty());
        assertTrue(b instanceof Polygon);
    }

    @Test
    public void throughTheOperations() {
        LineString<G2D> line = line(0, 0, 1, 0);
        Grid grid = Grid.fixed("0.001");
        BufferParameters p = BufferParameters.DEFAULT.withEndCap(BufferParameters.EndCap.FLAT);
        Geometry<G2D> b = GeographicGeometryOperations.Default.buffer(line, 1000, p, EarthModel.SPHERE, grid);
        assertEquals(GeographicBuffer.buffer(line, 1000, p, EarthModel.SPHERE, grid), b);
        checked(b, "0.001");
        assertEquals(GeographicGeometryOperations.Default.buffer(line, 1000, p, EarthModel.SPHERE),
                GeographicGeometryOperations.Default.buffer(line, 1000, p, EarthModel.SPHERE, Grid.DOUBLE));
        try {
            GeographicGeometryOperations.Default.buffer(line, 1000, p, EarthModel.SPHERE, Grid.fixed("0.7"));
            fail();
        } catch (IllegalArgumentException expected) {
            // as expected
        }
    }

    @Test
    public void randomStarsAndLines() {
        Random random = new Random(7);
        String[] sizes = {"0.0001", "0.001", "0.01", "0.05"};
        for (int k = 0; k < RUNS; k++) {
            String size = sizes[random.nextInt(sizes.length)];
            double cx = -180 + 360 * random.nextDouble(), cy = -70 + 140 * random.nextDouble();
            Polygon<G2D> star = GeographicOverlayGridTest.star(random, cx, cy, 10 + random.nextInt(40),
                    0.1 + random.nextDouble());
            double d = (random.nextBoolean() ? 1 : -1) * Math.pow(10, 3 + 1.7 * random.nextDouble());
            check(star, d, BufferParameters.DEFAULT, EarthModel.SPHEROID, size, 100 + k);
            List<G2D> ps = new ArrayList<>();
            for (G2D p : star.getExteriorRing().getPositions()) ps.add(p);
            LineString<G2D> line = linestring(WGS84, ps.subList(0, ps.size() / 2).toArray(new G2D[0]));
            check(line, Math.abs(d), BufferParameters.DEFAULT.withJoin(BufferParameters.Join.MITRE),
                    EarthModel.SPHEROID, size, 200 + k);
        }
    }

    // ---------------------------------------------------------------------------------------------------------

    /**
     * The buffer on the grid, compared with the buffer on the double grid: valid, polygonal, with its vertices on
     * the grid, within &kappa;&rho; of it, with an area that differs by at most the band of 2&kappa;&rho; around its
     * boundary; and against the distance, as the oracle of {@code GeographicBufferTest}, with &kappa;&rho; more.
     */
    private static Geometry<G2D> check(Geometry<G2D> geometry, double d, BufferParameters parameters,
                                       EarthModel model, String size, long seed) {
        Grid grid = Grid.fixed(size);
        FixedLonLatGrid fixed = FixedLonLatGrid.of(new BigDecimal(size));
        Geometry<G2D> exact = GeographicBuffer.buffer(geometry, d, parameters, model);
        Geometry<G2D> rounded = checked(GeographicBuffer.buffer(geometry, d, parameters, model, grid), size);
        String at = "buffer " + d + " on " + size + " of " + geometry;
        assertTrue(at, rounded instanceof Polygon || rounded instanceof MultiPolygon);
        double reach = fixed.deviation() + 1e-14;
        List<NVector[]> parts = parts(exact);
        for (NVector v : vertices(rounded)) assertTrue(at + ": " + v, near(v, parts, reach));
        double length = length(exact), da = Math.abs(GeographicOverlayTest.area(rounded)
                - GeographicOverlayTest.area(exact));
        assertTrue(at + ": area " + da, da <= 2 * reach * length * 1.01 + 4 * reach * reach * vertices(exact).size()
                + 1e-12);
        oracle(geometry, rounded, d, parameters, model, CURVATURE * reach, seed, at);
        return rounded;
    }

    // as the oracle of GeographicBufferTest, with the margin m for the rounding to the grid
    private static void oracle(Geometry<G2D> geometry, Geometry<G2D> buffer, double d, BufferParameters parameters,
                               EarthModel model, double m, long seed, String label) {
        Random random = new Random(seed);
        double ad = Math.abs(d);
        double h = parameters.getJoin() == BufferParameters.Join.ROUND ? parameters.getSimplifyFactor() * ad : 0;
        double inner = ad * (1 - 1.001e-3) * Math.cos(3 * Math.PI / (8 * parameters.getQuadrantSegments())) - 2 * h
                - 1e-6;
        // round joins and caps lie within the distance; square caps and mitres contain the round ones, flat caps and
        // bevels do not
        boolean round = parameters.getJoin() == BufferParameters.Join.ROUND
                && parameters.getEndCap() == BufferParameters.EndCap.ROUND;
        boolean covers = parameters.getJoin() != BufferParameters.Join.BEVEL
                && parameters.getEndCap() != BufferParameters.EndCap.FLAT;
        boolean polygonal = geometry instanceof Polygon || geometry instanceof MultiPolygon;
        Geometry<G2D> boundary = polygonal ? GeographicBoundary.of(geometry) : geometry;
        List<G2D> vertices = new ArrayList<>();
        for (G2D p : geometry.getPositions()) vertices.add(p);
        Geodesic geodesic = model == EarthModel.SPHERE ? SPHERE_GEODESIC : Geodesic.WGS84;
        for (int s = 0; s < 40; s++) {
            G2D v = vertices.get(random.nextInt(vertices.size()));
            double r = s % 2 == 0 ? 1.3 * ad * random.nextDouble() : ad * (0.98 + 0.04 * random.nextDouble());
            GeodesicData g = geodesic.Direct(v.getLat(), v.getLon(), 360 * random.nextDouble(), r);
            Point<G2D> x = pt(g.lon2, g.lat2);
            double distance = GeographicDistance.of(x, boundary, model);
            boolean inGeometry = polygonal && GeographicRelate.intersects(geometry, x);
            boolean in = GeographicRelate.intersects(buffer, x);
            String at = label + ": at " + x;
            if (d > 0) {
                double toGeometry = inGeometry ? 0 : distance;
                if (in && round) assertTrue(at + ": outside the buffer: " + toGeometry,
                        toGeometry <= ad + m + 1e-6 + 2e-9 * ad);
                if (covers && toGeometry < inner - m) assertTrue(at + ": missed at " + toGeometry, in);
            } else if (round) {
                // the depth in the geometry; the rounded result can reach up to m outside it
                double depth = inGeometry ? distance : -distance;
                if (in) assertTrue(at + ": not eroded at " + depth, depth >= inner - m);
                if (depth > ad + m + 1e-6 + 2e-9 * ad) assertTrue(at + ": over eroded at " + depth, in);
            }
        }
    }
}
