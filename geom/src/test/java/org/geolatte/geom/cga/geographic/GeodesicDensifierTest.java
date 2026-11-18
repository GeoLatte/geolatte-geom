package org.geolatte.geom.cga.geographic;

import org.geolatte.geom.*;
import org.geolatte.geom.crs.CoordinateReferenceSystem;
import org.geolatte.geom.crs.LinearUnit;
import org.geolatte.geom.geodesic.Geodesic;
import org.geolatte.geom.geodesic.GeodesicData;
import org.geolatte.geom.geodesic.GeodesicLine;
import org.geolatte.geom.geodesic.GeodesicMask;
import org.junit.Test;

import java.util.SplittableRandom;

import static org.geolatte.geom.builder.DSL.*;
import static org.geolatte.geom.crs.CoordinateReferenceSystems.WGS84;
import static org.junit.Assert.*;

public class GeodesicDensifierTest {

    private static final double A = 6378137, F = 1 / 298.257223563, E2 = F * (2 - F);
    private static final Geodesic G = Geodesic.WGS84;

    /**
     * The bound on the separation between a great elliptic arc and the geodesic holds on random edges, and is
     * nearly reached.
     */
    @Test
    public void separationBoundHoldsAndIsTight() {
        SplittableRandom rnd = new SplittableRandom(5);
        for (double s : new double[]{1e4, 1e5, 1e6, 3e6, 1e7, 1.9e7}) {
            double bound = GeodesicDensifier.maxSeparation(s, A, F);
            double max = 0;
            for (int i = 0; i < 300; i++) {
                double lat1 = Math.toDegrees(Math.asin(rnd.nextDouble(-1, 1)));
                GeodesicLine line = G.Line(lat1, rnd.nextDouble(-180, 180), rnd.nextDouble(-180, 180));
                GeodesicData end = line.Position(s);
                double sep = maxDistanceToPlane(line, 0, s, ecef(line.Latitude(), line.Longitude()),
                        ecef(end.lat2, end.lon2), 100);
                assertTrue(s + ": " + sep + " > " + bound, sep <= bound);
                max = Math.max(max, sep);
            }
            if (s <= 3e6) assertTrue(s + ": bound not tight, " + max + " vs " + bound, max > 0.97 * bound);
        }
    }

    @Test
    public void boundValues() {
        double c = E2 * A * A / (2 * A * (1 - F));
        assertEquals(21420.7, c, 0.1);
        assertEquals(0.6626, GeodesicDensifier.maxSeparation(1e5, A, F), 1e-4);
        assertEquals(66.43, GeodesicDensifier.maxSeparation(1e6, A, F), 1e-2);
        assertEquals(0, GeodesicDensifier.maxSeparation(1e6, A, 0), 0);
        assertEquals(Double.POSITIVE_INFINITY, GeodesicDensifier.maxSeparation(2.1e7, A, F), 0);
        for (double t : new double[]{1e-6, 1e-3, 1, 1000}) {
            double s = GeodesicDensifier.maxEdgeLength(t, A, F);
            assertEquals(t, GeodesicDensifier.maxSeparation(s, A, F), t * 1e-9);
        }
        assertEquals(Double.POSITIVE_INFINITY, GeodesicDensifier.maxEdgeLength(1, A, 0), 0);
    }

    @Test
    public void densifiedEdgesStayWithinTheDeviation() {
        for (double t : new double[]{1e-6, 1e-3, 1, 100}) {
            LineString<G2D> line = linestring(WGS84, g(4.35, 50.85), g(-73.94, 40.67), g(151.2, -33.87));
            LineString<G2D> dense = GeodesicDensifier.densify(line, t);
            assertSame(LineString.class, dense.getClass());
            assertEquals(line.getCoordinateReferenceSystem(), dense.getCoordinateReferenceSystem());
            assertEquals(line.getStartPosition(), dense.getStartPosition());
            assertEquals(line.getEndPosition(), dense.getEndPosition());
            int k = 0;  // index in dense
            for (int i = 1; i < line.getNumPositions(); i++) {
                G2D p = line.getPositionN(i - 1), q = line.getPositionN(i);
                GeodesicLine geodesic = G.InverseLine(p.getLat(), p.getLon(), q.getLat(), q.getLon());
                double s = geodesic.Distance();
                int pieces = (int) Math.ceil(s / GeodesicDensifier.maxEdgeLength((t - 1e-7) / 1.01, A, F));
                assertEquals(p, dense.getPositionN(k));
                for (int j = 0; j < pieces; j++) {
                    G2D u = dense.getPositionN(k + j), v = dense.getPositionN(k + j + 1);
                    // the inserted vertices lie on the geodesic
                    GeodesicData expected = geodesic.Position(s * (j + 1) / pieces);
                    assertEquals(0, G.Inverse(expected.lat2, expected.lon2, v.getLat(), v.getLon()).s12, 1e-7);
                    // the great elliptic arc of the new edge lies within t of the geodesic
                    double sep = maxDistanceToPlane(geodesic, s * j / pieces, s * (j + 1) / pieces,
                            ecef(u.getLat(), u.getLon()), ecef(v.getLat(), v.getLon()), 50);
                    assertTrue(t + ": " + sep, sep <= t);
                }
                k += pieces;
                assertEquals(q, dense.getPositionN(k));
            }
            assertEquals(dense.getNumPositions() - 1, k);
        }
    }

    @Test
    public void shortEdgesAreKept() {
        LineString<G2D> line = linestring(WGS84, g(4.35, 50.85), g(4.36, 50.86));
        assertSame(line, GeodesicDensifier.densify(line, 1e-3));
        Point<G2D> point = point(WGS84, g(1, 2));
        assertSame(point, GeodesicDensifier.densify(point, 1e-3));
        LineString<G2D> empty = new LineString<>(WGS84);
        assertSame(empty, GeodesicDensifier.densify(empty, 1e-3));
    }

    @Test
    public void typesArePreserved() {
        Polygon<G2D> polygon = polygon(WGS84, ring(g(0, 0), g(20, 0), g(20, 20), g(0, 20), g(0, 0)));
        Polygon<G2D> densePolygon = GeodesicDensifier.densify(polygon, 1);
        assertTrue(densePolygon.getExteriorRing().getNumPositions() > 5);
        assertTrue(densePolygon.getExteriorRing().isClosed());
        MultiLineString<G2D> multi = multilinestring(linestring(WGS84, g(0, 0), g(20, 20)),
                linestring(WGS84, g(1, 1), g(1.0001, 1.0001)));
        MultiLineString<G2D> denseMulti = GeodesicDensifier.densify(multi, 1);
        assertEquals(2, denseMulti.getNumGeometries());
        assertSame(multi.getGeometryN(1), denseMulti.getGeometryN(1));
        GeometryCollection<G2D> collection = geometrycollection(point(WGS84, g(5, 5)), polygon);
        GeometryCollection<G2D> denseCollection = GeodesicDensifier.densify(collection, 1);
        assertEquals(densePolygon, denseCollection.getGeometryN(1));
    }

    @Test
    public void acrossTheAntimeridian() {
        LineString<G2D> dense = GeodesicDensifier.densify(linestring(WGS84, g(170, 10), g(-170, 10)), 1e-3);
        for (int i = 1; i < dense.getNumPositions() - 1; i++) {
            double lon = dense.getPositionN(i).getLon();
            assertTrue("" + lon, lon >= 170 || lon <= -170);
        }
    }

    @Test
    public void heightsAreInterpolated() {
        CoordinateReferenceSystem<G3D> crs = WGS84.addVerticalSystem(LinearUnit.METER, G3D.class);
        LineString<G3D> dense = GeodesicDensifier.densify(linestring(crs, g(0, 0, 0), g(0, 10, 100)), 1);
        int n = dense.getNumPositions();
        assertTrue(n > 3);
        for (int i = 0; i < n; i++) {
            assertEquals(100.0 * i / (n - 1), dense.getPositionN(i).getHeight(), 1e-9);
        }
    }

    @Test
    public void invalidDeviation() {
        LineString<G2D> line = linestring(WGS84, g(0, 0), g(10, 10));
        for (double t : new double[]{0, 1e-7, -1, Double.NaN, Double.POSITIVE_INFINITY}) {
            try {
                GeodesicDensifier.densify(line, t);
                fail("accepted " + t);
            } catch (IllegalArgumentException expected) {
            }
        }
    }

    /**
     * The largest distance from points on the geodesic between distances s0 and s1 to the plane through the centre
     * and the ECEF points p and q: the separation between the geodesic and the great elliptic arc from p to q.
     */
    private static double maxDistanceToPlane(GeodesicLine line, double s0, double s1, double[] p, double[] q,
                                             int samples) {
        // m = p x (q - p) and the distance (x - p).m/|m| avoid the cancellation of p x q for short edges
        double[] d = {q[0] - p[0], q[1] - p[1], q[2] - p[2]};
        double[] m = {p[1] * d[2] - p[2] * d[1], p[2] * d[0] - p[0] * d[2], p[0] * d[1] - p[1] * d[0]};
        double mn = Math.sqrt(m[0] * m[0] + m[1] * m[1] + m[2] * m[2]);
        double max = 0;
        for (int k = 1; k < samples; k++) {
            GeodesicData r = line.Position(s0 + (s1 - s0) * k / samples);
            double[] x = ecef(r.lat2, r.lon2);
            double dot = m[0] * (x[0] - p[0]) + m[1] * (x[1] - p[1]) + m[2] * (x[2] - p[2]);
            max = Math.max(max, Math.abs(dot) / mn);
        }
        return max;
    }

    private static double[] ecef(double lat, double lon) {
        double p = Math.toRadians(lat), l = Math.toRadians(lon);
        double n = A / Math.sqrt(1 - E2 * Math.sin(p) * Math.sin(p));
        return new double[]{n * Math.cos(p) * Math.cos(l), n * Math.cos(p) * Math.sin(l), n * (1 - E2) * Math.sin(p)};
    }
}
