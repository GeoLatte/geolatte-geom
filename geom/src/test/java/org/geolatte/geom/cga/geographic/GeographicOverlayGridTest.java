package org.geolatte.geom.cga.geographic;

import org.geolatte.geom.*;
import org.geolatte.geom.cga.Grid;
import org.geolatte.geom.cga.Reverse;
import org.geolatte.geom.cga.geographic.exact.EllipsoidPredicates;
import org.geolatte.geom.cga.geographic.exact.FixedLonLatGrid;
import org.geolatte.geom.crs.CoordinateReferenceSystem;
import org.geolatte.geom.crs.Unit;
import org.junit.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.geolatte.geom.builder.DSL.*;
import static org.geolatte.geom.cga.geographic.GeographicOverlay.*;
import static org.geolatte.geom.crs.CoordinateReferenceSystems.WGS84;
import static org.junit.Assert.*;

/**
 * The overlay rounded to fixed grids of longitudes and latitudes ({@code docs/geographic-fixed-grid.md}, &sect;7):
 * every result is valid, its vertices are nodes, and it lies within &kappa;&rho; of the exact result, here the
 * result on the double grid.
 */
public class GeographicOverlayGridTest {

    private static final int RUNS = Integer.getInteger("overlaygrid.runs", 12);

    private static Polygon<G2D> box(double lon0, double lat0, double lon1, double lat1) {
        return polygon(WGS84, ring(g(lon0, lat0), g(lon1, lat0), g(lon1, lat1), g(lon0, lat1), g(lon0, lat0)));
    }

    private static Point<G2D> pt(double lon, double lat) {
        return point(WGS84, g(lon, lat));
    }

    private static LineString<G2D> line(double... lonLat) {
        List<G2D> positions = new ArrayList<>();
        for (int i = 0; i < lonLat.length; i += 2) positions.add(g(lonLat[i], lonLat[i + 1]));
        return linestring(WGS84, positions.toArray(new G2D[0]));
    }

    private static Polygon<G2D> polygonOf(double... lonLat) {
        List<G2D> positions = new ArrayList<>();
        for (int i = 0; i < lonLat.length; i += 2) positions.add(g(lonLat[i], lonLat[i + 1]));
        positions.add(positions.get(0));
        return polygon(WGS84, ring(positions.toArray(new G2D[0])));
    }

    // ---------------------------------------------------------------------------------------------------------

    @Test
    public void cellSizesThatAreNotAllowedThrow() {
        for (String size : new String[]{"0.7", "2", "1e-11", "0.35"}) {
            try {
                reducePrecision(box(0, 0, 1, 1), Grid.fixed(size));
                fail(size);
            } catch (IllegalArgumentException expected) {
                // as expected
            }
        }
    }

    @Test
    public void theDoubleGridIsTheDefault() {
        Polygon<G2D> a = box(0, 0, 10, 10), b = box(5, 5, 15, 15);
        assertEquals(intersection(a, b), intersection(a, b, Grid.DOUBLE));
        assertEquals(union(a, b), union(a, b, Grid.DOUBLE));
        assertEquals(difference(a, b), difference(a, b, Grid.DOUBLE));
        assertEquals(symDifference(a, b), symDifference(a, b, Grid.DOUBLE));
        assertEquals(unaryUnion(multipolygon(a, b)), reducePrecision(multipolygon(a, b), Grid.DOUBLE));
    }

    /**
     * The crossings of the parallels and meridians of two boxes lie within &rho; of their nodes, so the union has
     * the vertices of the boxes and the two nodes there.
     */
    @Test
    public void inputOnTheGrid() {
        Polygon<G2D> a = box(0, 0, 10, 10), b = box(5, 5, 15, 15);
        Geometry<G2D> u = checked(union(a, b, Grid.fixed("1")), "1");
        assertTrue(u instanceof Polygon);
        assertEquals(9, u.getNumPositions());
        assertTrue(hasVertex(u, 10, 5));
        assertTrue(hasVertex(u, 5, 10));
        assertSame(polygonOf(5, 5, 10, 5, 10, 10, 5, 10), intersection(a, b, Grid.fixed("1")));
        // already on the grid, and without crossings: unchanged
        assertEquals(a, reducePrecision(a, Grid.fixed("0.25")));
    }

    @Test
    public void verticesMoveToTheirNodes() {
        Polygon<G2D> p = polygonOf(0.04, 0.03, 9.96, -0.02, 10.01, 10.04, 0.02, 9.97);
        assertEquals(box(0, 0, 10, 10), reducePrecision(p, Grid.fixed("0.1")));
        assertEquals(line(0, 0, 5, 1), reducePrecision(line(0.004, -0.003, 4.996, 1.004), Grid.fixed("0.01")));
        assertEquals(pt(0, 0), reducePrecision(pt(0.004, -0.003), Grid.fixed("0.01")));
    }

    /**
     * Operands closer than &rho; that do not touch: the intersection is decided on the operands, and is empty, while
     * their boundaries snap together in the union.
     */
    @Test
    public void disjointOperandsCloserThanRho() {
        Polygon<G2D> a = box(0, 0, 1, 1), b = box(1.0001, 0, 2, 1);
        Grid grid = Grid.fixed("0.01");
        assertTrue(intersection(a, b, grid).isEmpty());
        Geometry<G2D> u = checked(union(a, b, grid), "0.01");
        assertTrue(u instanceof Polygon);
        assertEquals(0, ((Polygon<G2D>) u).getNumInteriorRing());
        assertEquals(a, difference(a, b, grid));
    }

    @Test
    public void aPolygonSmallerThanACellCollapses() {
        Grid grid = Grid.fixed("1");
        Geometry<G2D> small = box(0.1, 0.1, 0.3, 0.3);
        assertTrue(reducePrecision(small, grid).isEmpty());
        assertTrue(reducePrecision(small, grid) instanceof Polygon);
        assertTrue(reducePrecision(line(0.1, 0.1, 0.3, 0.4), grid).isEmpty());
        // only the large polygon remains
        Geometry<G2D> r = reducePrecision(geometrycollection(box(10, 10, 20, 20), small, line(0.1, 0.1, 0.3, 0.4)),
                grid);
        assertEquals(box(10, 10, 20, 20), r);
    }

    /**
     * A spike narrower than the snap radius collapses onto the line from its base to its tip, and drops out of the
     * polygon.
     */
    @Test
    public void aThinSpikeCollapses() {
        Polygon<G2D> p = polygonOf(0, 0, 10, 0, 10, 10, 5.01, 10, 5, 15, 4.99, 10, 0, 10);
        Geometry<G2D> r = checked(reducePrecision(p, Grid.fixed("0.1")), "0.1");
        assertEquals(polygonOf(0, 0, 10, 0, 10, 10, 5, 10, 0, 10), r);
        // a sliver between two polygons that nearly share a side closes
        Geometry<G2D> u = checked(union(box(0, 0, 10, 10), polygonOf(10.02, 0, 20, 0, 20, 10, 10.01, 10),
                Grid.fixed("0.1")), "0.1");
        assertEquals(polygonOf(0, 0, 10, 0, 20, 0, 20, 10, 10, 10, 0, 10), u);
    }

    @Test
    public void polesAndTheAntimeridian() {
        Grid grid = Grid.fixed("0.5");
        Geometry<G2D> r = checked(reducePrecision(polygonOf(179.6, 0, -179.6, 0, -179.6, 1, 179.6, 1), grid), "0.5");
        assertEquals(polygonOf(179.5, 0, -179.5, 0, -179.5, 1, 179.5, 1), r);
        // the pole has the longitude 0; -180 becomes 180
        Geometry<G2D> cap = checked(reducePrecision(polygonOf(30, 90, -180, 80.1, -90.1, 79.9), grid), "0.5");
        assertEquals(polygonOf(0, 90, 180, 80, -90, 80), cap);
    }

    @Test
    public void measuresOfVerticesThatMove() {
        CoordinateReferenceSystem<G3D> crs = WGS84.addVerticalSystem(Unit.METER, G3D.class);
        LineString<G3D> a = linestring(crs, g(0.04, 0.03, 10), g(4.97, 1.02, 20), g(9.98, 0.01, 30));
        Geometry<G3D> r = reducePrecision(a, Grid.fixed("0.1"));
        assertEquals(linestring(crs, g(0, 0, 10), g(5, 1, 20), g(10, 0, 30)), r);
        // a crossing gets the values interpolated along the first operand
        LineString<G3D> b = linestring(crs, g(5.03, -1, 0), g(5.03, 2, 0));
        Geometry<G3D> x = intersection(a, b, Grid.fixed("0.1"));
        assertTrue(x instanceof Point);
        assertEquals(5, x.getPositionN(0).getLon(), 0);
        assertEquals(20, x.getPositionN(0).getHeight(), 0.1);
    }

    /**
     * Points every 2 degrees: every position on the globe lies within 1.42 degrees of one, and 2 &kappa;&rho; is 1.56
     * degrees on a grid of 1 degree, so there is no reference position.
     */
    @Test
    public void inputThatIsDenseComparedWithTheGrid() {
        List<Point<G2D>> points = new ArrayList<>();
        for (int lat = -88; lat <= 88; lat += 2) {
            for (int lon = -178; lon <= 180; lon += 2) points.add(pt(lon, lat));
        }
        points.add(pt(0, 90));
        points.add(pt(0, -90));
        Geometry<G2D> dense = Geometries.mkMultiPoint(points);
        try {
            reducePrecision(dense, Grid.fixed("1"));
            fail();
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("reference position"));
        }
        assertEquals(points.size(), reducePrecision(dense, Grid.fixed("0.5")).getNumPositions());
    }

    /**
     * Copies of a polygon with its coordinates rounded to 7 and to 6 decimals: on a grid of 10<sup>&minus;6</sup>
     * their union has no holes. Where the copies round a vertex to different nodes (a 7th decimal of 5, rounded
     * half even by the copy and to the nearest node by the grid), it keeps an ear of one cell, which can be pinched
     * off as a polygon that touches the rest in a node, as on the planar fixed grid.
     */
    @Test
    public void copiesWithDifferentDecimals() {
        Random random = new Random(11);
        Grid grid = Grid.fixed("0.000001");
        double cell = Math.pow(Math.toRadians(1e-6), 2);
        int pinched = 0;
        for (int run = 0; run < 4 * RUNS; run++) {
            Polygon<G2D> p = star(random, -170 + 340 * random.nextDouble(), -60 + 120 * random.nextDouble(), 40, 0.01);
            Polygon<G2D> p7 = decimals(p, 7), p6 = decimals(p, 6);
            Geometry<G2D> u = checked(union(p7, p6, grid), "0.000001");
            List<Polygon<G2D>> polygons = new ArrayList<>();
            if (u instanceof Polygon) polygons.add((Polygon<G2D>) u);
            else for (int i = 0; i < count(u); i++) polygons.add(((MultiPolygon<G2D>) u).getGeometryN(i));
            polygons.sort((x, y) -> Double.compare(GeographicOverlayTest.area(y), GeographicOverlayTest.area(x)));
            for (Polygon<G2D> q : polygons) assertEquals(0, q.getNumInteriorRing());
            for (Polygon<G2D> q : polygons.subList(1, polygons.size())) {
                assertTrue(GeographicOverlayTest.area(q) < cell);
                // it touches the rest in a point
                assertEquals("FF2F01212", GeographicRelate.relate(q, polygons.get(0)).toString());
                pinched++;
            }
            check(p7, p6, "0.000001");
        }
        assertTrue(pinched > 0);
    }

    @Test
    public void randomStarPolygons() {
        Random random = new Random(5);
        String[] sizes = {"0.25", "0.01", "1e-4", "1e-7", "1e-10"};
        for (int run = 0; run < RUNS; run++) {
            for (String size : sizes) {
                double scale = Math.min(15, 2e4 * Double.parseDouble(size));
                double cx = -180 + 360 * random.nextDouble(), cy = -70 + 140 * random.nextDouble();
                Polygon<G2D> p = star(random, cx, cy, 30, scale);
                Polygon<G2D> q = star(random, cx + scale / 2 * random.nextGaussian(),
                        cy + scale / 3 * random.nextGaussian(), 30, scale);
                if (random.nextBoolean()) q = Reverse.of(q);
                check(p, q, size);
            }
        }
    }

    @Test
    public void linesAndPoints() {
        Random random = new Random(7);
        for (int run = 0; run < RUNS; run++) {
            for (String size : new String[]{"0.25", "1e-3", "1e-7"}) {
                double scale = Math.min(15, 2e4 * Double.parseDouble(size));
                double cx = -180 + 360 * random.nextDouble(), cy = -70 + 140 * random.nextDouble();
                Polygon<G2D> p = star(random, cx, cy, 20, scale);
                List<G2D> ps = new ArrayList<>();
                for (int i = 0; i < 12; i++) {
                    ps.add(g(wrap(cx + scale * random.nextGaussian()), clamp(cy + scale * random.nextGaussian())));
                }
                LineString<G2D> l = linestring(WGS84, ps.toArray(new G2D[0]));
                Geometry<G2D> mixed = geometrycollection(l, pt(ps.get(3).getLon(), ps.get(3).getLat()),
                        pt(wrap(cx + scale * random.nextGaussian()), clamp(cy + scale * random.nextGaussian())));
                check(p, mixed, size);
            }
        }
    }

    // ---------------------------------------------------------------------------------------------------------

    /**
     * Each operation on a and b on the grid, compared with the result on the double grid: valid, with its vertices
     * on the grid, within &kappa;&rho; of the exact result, with an area that differs by at most the area of the
     * band of 2 &kappa;&rho; around its boundary; the precision of the result can be reduced again.
     */
    private static void check(Geometry<G2D> a, Geometry<G2D> b, String size) {
        Grid grid = Grid.fixed(size);
        FixedLonLatGrid fixed = FixedLonLatGrid.of(new BigDecimal(size));
        for (org.geolatte.geom.cga.Overlay.Operation op : org.geolatte.geom.cga.Overlay.Operation.values()) {
            Geometry<G2D> exact = overlay(a, b, op), rounded = checked(overlay(a, b, op, grid), size);
            String at = op + " on " + size + " of " + a + " and " + b;
            double reach = fixed.deviation() + 1e-14;
            List<NVector[]> parts = parts(exact);
            for (NVector v : vertices(rounded)) assertTrue(at + ": " + v, near(v, parts, reach));
            double length = length(exact), da = Math.abs(GeographicOverlayTest.area(rounded)
                    - GeographicOverlayTest.area(exact));
            assertTrue(at + ": area " + da, da <= 2 * reach * length * 1.01 + 4 * reach * reach * vertices(exact).size()
                    + 1e-12);
            checked(reducePrecision(rounded, grid), size);
        }
    }

    private static Geometry<G2D> checked(Geometry<G2D> g, String size) {
        assertTrue("invalid result: " + g, GeographicValidity.isValid(g));
        FixedLonLatGrid grid = FixedLonLatGrid.of(new BigDecimal(size));
        for (NVector v : vertices(g)) assertTrue(v + " is not a node of " + grid + " in " + g, grid.isNode(v));
        return g;
    }

    // the same point set, with the same number of vertices
    private static void assertSame(Geometry<G2D> expected, Geometry<G2D> actual) {
        assertTrue(expected + " but was " + actual, GeographicRelate.equalsTopologically(expected, actual)
                && expected.getNumPositions() == actual.getNumPositions());
    }

    private static int count(Geometry<?> g) {
        return g instanceof AbstractGeometryCollection ? ((AbstractGeometryCollection<?, ?>) g).getNumGeometries() : 1;
    }

    private static boolean hasVertex(Geometry<G2D> g, double lon, double lat) {
        for (G2D p : g.getPositions()) {
            if (p.getLon() == lon && p.getLat() == lat) return true;
        }
        return false;
    }

    private static List<NVector> vertices(Geometry<?> g) {
        List<NVector> vs = new ArrayList<>();
        PositionSequence<?> ps = g.getPositions();
        for (int i = 0; i < ps.size(); i++) vs.add(NVector.of(ps.getPositionN(i).getCoordinate(0),
                ps.getPositionN(i).getCoordinate(1)));
        return vs;
    }

    // the points and the edges of the geometry
    private static List<NVector[]> parts(Geometry<?> g) {
        List<NVector[]> parts = new ArrayList<>();
        addParts(g, parts);
        return parts;
    }

    private static void addParts(Geometry<?> g, List<NVector[]> parts) {
        if (g.isEmpty()) return;
        if (g instanceof Point) {
            parts.add(new NVector[]{vertices(g).get(0)});
        } else if (g instanceof LineString) {
            List<NVector> vs = vertices(g);
            for (int i = 0; i + 1 < vs.size(); i++) parts.add(new NVector[]{vs.get(i), vs.get(i + 1)});
        } else if (g instanceof Polygon) {
            Polygon<?> p = (Polygon<?>) g;
            addParts(p.getExteriorRing(), parts);
            for (int i = 0; i < p.getNumInteriorRing(); i++) addParts(p.getInteriorRingN(i), parts);
        } else {
            AbstractGeometryCollection<?, ?> c = (AbstractGeometryCollection<?, ?>) g;
            for (int i = 0; i < c.getNumGeometries(); i++) addParts(c.getGeometryN(i), parts);
        }
    }

    // whether v lies within the angle of a part
    private static boolean near(NVector v, List<NVector[]> parts, double angle) {
        double sin2 = Math.pow(Math.sin(angle), 2) * (1 + 1e-9);
        for (NVector[] s : parts) {
            boolean in = s.length == 1 ? EllipsoidPredicates.compareDistance(v, s[0], sin2) <= 0
                    : EllipsoidPredicates.compareEdgeDistance(v, s[0], s[1], sin2) <= 0;
            if (in) return true;
        }
        return false;
    }

    // the length of the boundary, lines and points of the geometry on the sphere of normals, in floating point
    private static double length(Geometry<?> g) {
        double length = 0;
        for (NVector[] s : parts(g)) {
            if (s.length == 2) {
                double[] u = BoxTree.unit(s[0]), w = BoxTree.unit(s[1]);
                double cx = u[1] * w[2] - u[2] * w[1], cy = u[2] * w[0] - u[0] * w[2], cz = u[0] * w[1] - u[1] * w[0];
                length += Math.atan2(Math.sqrt(cx * cx + cy * cy + cz * cz), u[0] * w[0] + u[1] * w[1] + u[2] * w[2]);
            }
        }
        return length;
    }

    // a star shaped polygon, counterclockwise, with radius up to r degrees
    private static Polygon<G2D> star(Random random, double cx, double cy, int n, double r) {
        List<G2D> ps = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            double a = 2 * Math.PI * i / n, d = r * (0.3 + 0.7 * random.nextDouble());
            double lat = clamp(cy + d * Math.sin(a));
            ps.add(g(wrap(cx + d * Math.cos(a) / Math.cos(Math.toRadians(cy))), lat));
        }
        ps.add(ps.get(0));
        return polygon(WGS84, ring(ps.toArray(new G2D[0])));
    }

    private static Polygon<G2D> decimals(Polygon<G2D> p, int decimals) {
        List<G2D> ps = new ArrayList<>();
        for (G2D q : p.getExteriorRing().getPositions()) {
            ps.add(g(new BigDecimal(q.getLon()).setScale(decimals, java.math.RoundingMode.HALF_EVEN).doubleValue(),
                    new BigDecimal(q.getLat()).setScale(decimals, java.math.RoundingMode.HALF_EVEN).doubleValue()));
        }
        return polygon(WGS84, ring(ps.toArray(new G2D[0])));
    }

    private static double wrap(double lon) {
        return lon > 180 ? lon - 360 : lon < -180 ? lon + 360 : lon;
    }

    private static double clamp(double lat) {
        return Math.max(-89, Math.min(89, lat));
    }
}
