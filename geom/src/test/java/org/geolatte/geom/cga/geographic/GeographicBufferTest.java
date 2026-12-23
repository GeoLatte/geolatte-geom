package org.geolatte.geom.cga.geographic;

import org.geolatte.geom.*;
import org.geolatte.geom.GeographicGeometryOperations.EarthModel;
import org.geolatte.geom.cga.BufferParameters;
import org.geolatte.geom.cga.geographic.exact.EllipsoidPredicates;
import org.geolatte.geom.crs.*;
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

    // ---- the proof of containment (docs/geographic-buffer.md, §2) ------------------------------------------------

    @Test
    public void chordsStayWithinTheAllowance() {
        // every point of an offset chord is within the reduced distance plus the allowance of the arc, and every
        // point of a spoke within the reduced distance plus k (a/b)^6 d^2 / 8 of its vertex; up to the tolerance of
        // the certified distance
        Random random = new Random(31);
        Frame frame = Frame.of(WGS84);
        double a = frame.a, b = a * (1 - frame.f), e2 = frame.f * (2 - frame.f);
        double k = e2 / (2 * Math.sqrt(1 - e2)) / (a * (1 - e2));
        int chords = 0;
        for (int run = 0; run < 150; run++) {
            EarthModel model = run % 5 == 0 ? EarthModel.SPHERE : EarthModel.SPHEROID;
            double d = Math.pow(10, -6 + 12.6 * random.nextDouble());
            GeographicOffsets offsets = new GeographicOffsets(frame, model, d);
            double r = offsets.reduced;
            double lon = 360 * random.nextDouble() - 180, lat = 170 * random.nextDouble() - 85;
            NVector p = NVector.of(lon, lat);
            double length = Math.min(1.9e7, d * Math.pow(10, -2 + 4 * random.nextDouble()));
            GeodesicData end = Geodesic.WGS84.Direct(lat, lon, 360 * random.nextDouble(), length);
            NVector q = NVector.of(end.lon2, end.lat2);
            if (EllipsoidPredicates.samePosition(p, q) || EllipsoidPredicates.antipodal(p, q)) continue;
            NVector[] o = offsets.offset(p, q, r);
            chords += checkChords(offsets, p, q, o, model, false);
            double spoke = model == EarthModel.SPHERE ? 0 : k * Math.pow(a / b, 6) * d * d / 8;
            for (NVector[] ends : new NVector[][]{{p, o[0]}, {q, o[o.length - 1]}}) {
                Point<G2D> v = point(WGS84, g(ends[0].getLon(), ends[0].getLat()));
                for (int s = 1; s <= 8; s++) {
                    NVector x = GeographicOffsets.at(ends[0], ends[1], s / 8.0);
                    double distance = GeographicDistance.of(point(WGS84, g(x.getLon(), x.getLat())), v, model);
                    assertTrue(d + ": spoke at " + distance, distance <= r + spoke + 1e-7 + tolerance(r));
                }
            }
        }
        assertTrue(chords > 300);
    }

    @Test
    public void longChordsAtSmallDistances() {
        // arcs of 10 km to 10,000 km at distances of 1 mm to 1 km: the lemma on linear correspondence accepts chords
        // of up to about 570 km, whatever the distance; they stay within the allowance, and do not sag inside the
        // reduced distance
        Random random = new Random(37);
        Frame frame = Frame.of(WGS84);
        int chords = 0, arcs = 0;
        for (int run = 0; run < 60; run++) {
            EarthModel model = run % 4 == 0 ? EarthModel.SPHERE : EarthModel.SPHEROID;
            double d = Math.pow(10, -3 + 6 * random.nextDouble());
            GeographicOffsets offsets = new GeographicOffsets(frame, model, d);
            double lon = 360 * random.nextDouble() - 180, lat = 178 * random.nextDouble() - 89;
            NVector p = NVector.of(lon, lat);
            double length = Math.pow(10, 4 + 3 * random.nextDouble());
            GeodesicData end = Geodesic.WGS84.Direct(lat, lon, 360 * random.nextDouble(), length);
            NVector q = NVector.of(end.lon2, end.lat2);
            NVector[] o = offsets.offset(p, q, offsets.reduced);
            // the bound accepts chords of about 570 km, and the subdivision halves the arcs: at most one chord per
            // 250 km (the previous bound needed one per 3 km at d = 1 m)
            assertTrue(d + ", " + length + ": " + (o.length - 1), o.length - 1 <= 1 + length / 2.5e5);
            chords += checkChords(offsets, p, q, o, model, true);
            arcs++;
        }
        assertTrue(chords > 2 * arcs);
    }

    /**
     * Checks that every point of the offset chords o of the arc p-q lies within the reduced distance plus the
     * allowance of the arc, and if {@code inside}, also at least the reduced distance from it, up to the tolerance
     * of the certified distance.
     */
    private static int checkChords(GeographicOffsets offsets, NVector p, NVector q, NVector[] o, EarthModel model,
                                   boolean inside) {
        double r = offsets.reduced;
        LineString<G2D> arc = linestring(WGS84, g(p.getLon(), p.getLat()), g(q.getLon(), q.getLat()));
        for (int j = 0; j + 1 < o.length; j++) {
            for (int s = 0; s <= 8; s++) {
                NVector x = GeographicOffsets.at(o[j], o[j + 1], s / 8.0);
                double distance = GeographicDistance.of(point(WGS84, g(x.getLon(), x.getLat())), arc, model);
                assertTrue(offsets.d + ": chord at " + distance,
                        distance <= r + offsets.allowance + 1e-7 + tolerance(r));
                if (inside) assertTrue(offsets.d + ": chord inside at " + distance, distance >= r - tolerance(r));
            }
        }
        return o.length - 1;
    }

    // the tolerance of the certified distance at a distance
    private static double tolerance(double distance) {
        return GeographicDistance.TOLERANCE + GeographicDistance.RELATIVE_TOLERANCE * distance;
    }

    @Test
    public void spokesAreAtMostTheirBoundLong() {
        // the normal angle between a vertex and an offset point at distance h is at most (a/b^2) h, so the great
        // elliptic arc between them is at most (a/b)^3 h long
        Random random = new Random(32);
        Frame frame = Frame.of(WGS84);
        double a = frame.a, b = a * (1 - frame.f);
        GeographicOffsets offsets = new GeographicOffsets(frame, EarthModel.SPHEROID, 5e6);
        for (int run = 0; run < 2000; run++) {
            NVector v = NVector.of(360 * random.nextDouble() - 180, 180 * random.nextDouble() - 90);
            double h = Math.pow(10, -6 + 12.7 * random.nextDouble());
            NVector p = offsets.direct(v, 360 * random.nextDouble(), h);
            double bound = Math.pow(a / b, 3) * (h + GeographicOffsets.DIRECT);
            assertTrue(h + ": " + offsets.rho() * GeographicOffsets.angle(v, p),
                    offsets.rho() * GeographicOffsets.angle(v, p) <= bound * (1 + 1e-12));
        }
    }

    @Test
    public void theBoundaryLiesWithinTheDistance() {
        // the vertices of the result, and the midpoints of its edges, against the certified distance
        Random random = new Random(33);
        G2D[] circle = new G2D[401];
        for (int i = 0; i < 400; i++) {
            double t = 2 * Math.PI * i / 400;
            circle[i] = g(10 + 0.5 * Math.cos(t) / Math.cos(Math.toRadians(45)), 45 + 0.5 * Math.sin(t));
        }
        circle[400] = circle[0];
        G2D[] noisy = new G2D[300];
        for (int i = 0; i < 300; i++) {
            noisy[i] = g(4 + i * 1.5e-4, 50 + 2e-3 * Math.sin(i / 20.0) + 5e-5 * random.nextGaussian());
        }
        Object[][] cases = {
                {polygon(WGS84, ring(circle)), 5000.0, 0.1},
                {polygon(WGS84, ring(circle)), 5000.0, 0.0},
                {linestring(WGS84, noisy), 500.0, 0.01},
                {linestring(WGS84, noisy), 500.0, 0.1},
                {linestring(WGS84, g(0, 0), g(50, 30), g(120, -10)), 3e6, 0.01},
                {linestring(WGS84, g(-80, 10), g(95, -10)), 1e6, 0.01},
                {pt(30, 60), 5e6, 0.01},
                {box(0, 0, 1, 1), 1.0, 0.01},
        };
        for (Object[] c : cases) {
            @SuppressWarnings("unchecked") Geometry<G2D> geometry = (Geometry<G2D>) c[0];
            double d = (Double) c[1];
            BufferParameters parameters = BufferParameters.DEFAULT.withSimplifyFactor((Double) c[2]);
            Geometry<G2D> buffer = checked(GeographicBuffer.buffer(geometry, d, parameters));
            List<G2D> ps = new ArrayList<>();
            for (G2D p : buffer.getPositions()) ps.add(p);
            for (int i = 0; i + 1 < ps.size(); i++) {
                NVector u = NVector.of(ps.get(i).getLon(), ps.get(i).getLat());
                NVector v = NVector.of(ps.get(i + 1).getLon(), ps.get(i + 1).getLat());
                List<NVector> samples = new ArrayList<>();
                samples.add(u);
                if (!EllipsoidPredicates.samePosition(u, v) && !EllipsoidPredicates.antipodal(u, v)) {
                    samples.add(GeographicOffsets.at(u, v, 0.5));
                }
                for (NVector x : samples) {
                    Point<G2D> point = point(WGS84, g(x.getLon(), x.getLat()));
                    if (geometry instanceof Polygon && GeographicRelate.intersects(geometry, point)) continue;
                    double distance = GeographicDistance.of(point, geometry, EarthModel.SPHEROID);
                    assertTrue(d + ": " + distance + " at " + point, distance <= d + 1e-6 + 2e-9 * d);
                }
            }
        }
    }

    @Test
    public void theDistanceIsLimitedByTheSizeOfTheEllipsoid() {
        assertEquals(5e6, GeographicOffsets.maxDistance(Frame.of(WGS84), EarthModel.SPHEROID), 0);
        assertEquals(5e6, GeographicOffsets.maxDistance(Frame.of(WGS84), EarthModel.SPHERE), 0);
        // a sphere of the size of the moon: at most 0.8 of its radius
        CoordinateReferenceSystem<G2D> moon = crs(1737400, 0);
        Geometry<G2D> p = point(moon, g(10, 20));
        assertEquals(0.8 * 1737400, GeographicOffsets.maxDistance(Frame.of(moon), EarthModel.SPHEROID), 1e-6);
        assertFalse(GeographicBuffer.buffer(p, 1.3e6).isEmpty());
        try {
            GeographicBuffer.buffer(p, 1.4e6);
            fail("beyond the limit");
        } catch (IllegalArgumentException expected) {
        }
        // a prolate ellipsoid
        try {
            GeographicBuffer.buffer(point(crs(6378137, -300), g(10, 20)), 1000);
            fail("prolate");
        } catch (IllegalArgumentException expected) {
        }
    }

    private static CoordinateReferenceSystem<G2D> crs(double a, double inverseFlattening) {
        EllipsoidalCoordinateSystem2D cs = new EllipsoidalCoordinateSystem2D(
                new GeodeticLongitudeCSAxis("lon", Units.DEGREE), new GeodeticLatitudeCSAxis("lat", Units.DEGREE));
        Geographic2DCoordinateReferenceSystem crs = new Geographic2DCoordinateReferenceSystem(
                CrsId.parse("EPSG:4326"), "test", cs);
        crs.setDatum(new Datum(CrsId.UNDEFINED, new Ellipsoid(CrsId.UNDEFINED, "test", a, inverseFlattening), "test",
                new double[]{0, 0, 0}));
        return crs;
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
