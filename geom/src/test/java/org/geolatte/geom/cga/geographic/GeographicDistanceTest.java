package org.geolatte.geom.cga.geographic;

import org.geolatte.geom.*;
import org.geolatte.geom.GeographicGeometryOperations.EarthModel;
import org.geolatte.geom.crs.CoordinateReferenceSystems;
import org.geolatte.geom.geodesic.Geodesic;
import org.geolatte.geom.geodesic.GeodesicMask;
import org.junit.Test;

import java.util.Random;

import static org.geolatte.geom.builder.DSL.*;
import static org.geolatte.geom.crs.CoordinateReferenceSystems.WGS84;
import static org.junit.Assert.*;

public class GeographicDistanceTest {

    private static final double SPHERE = (2 * 6378137 + 6378137 * (1 - 1 / 298.257223563)) / 3;

    private static double distance(Geometry<G2D> a, Geometry<G2D> b) {
        return GeographicDistance.of(a, b, EarthModel.SPHEROID);
    }

    /** The stated accuracy: 1 µm or a relative 10^-9, plus the 15 nm of GeographicLib. */
    private static double tolerance(double d) {
        return Math.max(GeographicDistance.TOLERANCE, GeographicDistance.RELATIVE_TOLERANCE * d) + 2e-8;
    }

    private static Point<G2D> pt(double lon, double lat) {
        return point(WGS84, g(lon, lat));
    }

    private static LineString<G2D> line(double[]... v) {
        G2D[] ps = new G2D[v.length];
        for (int i = 0; i < v.length; i++) ps[i] = g(v[i][0], v[i][1]);
        return linestring(WGS84, ps);
    }

    private static Polygon<G2D> box(double lon0, double lat0, double lon1, double lat1) {
        return polygon(WGS84, ring(g(lon0, lat0), g(lon1, lat0), g(lon1, lat1), g(lon0, lat1), g(lon0, lat0)));
    }

    // ---- a reference by brute force: sampling, then coordinate descent -------------------------------------------

    /** The point at fraction t of the angle between the normals along the great elliptic arc from a to b. */
    private static double[] at(double[] a, double[] b, double t) {
        if (t == 0) return a;
        if (t == 1) return b;
        NVector p = NVector.of(a[0], a[1]), q = NVector.of(b[0], b[1]);
        double cx = p.getY() * q.getZ() - p.getZ() * q.getY(), cy = p.getZ() * q.getX() - p.getX() * q.getZ(),
                cz = p.getX() * q.getY() - p.getY() * q.getX();
        double angle = Math.atan2(Math.sqrt(cx * cx + cy * cy + cz * cz),
                p.getX() * q.getX() + p.getY() * q.getY() + p.getZ() * q.getZ());
        double sa = Math.sin(angle * (1 - t)) / Math.sin(angle), sb = Math.sin(angle * t) / Math.sin(angle);
        double x = sa * p.getX() + sb * q.getX(), y = sa * p.getY() + sb * q.getY(), z = sa * p.getZ() + sb * q.getZ();
        return new double[]{NVector.toLongitude(x, y), NVector.toLatitude(x, y, z)};
    }

    private static double geodesic(double[] u, double[] v) {
        return Geodesic.WGS84.Inverse(u[1], u[0], v[1], v[0], GeodesicMask.DISTANCE).s12;
    }

    /** The smallest distance found between arc a0-a1 and arc b0-b1: an upper bound of the true minimum. */
    private static double brute(double[] a0, double[] a1, double[] b0, double[] b1) {
        int n = 60;
        double best = Double.MAX_VALUE, bs = 0, bt = 0;
        for (int i = 0; i <= n; i++) {
            for (int j = 0; j <= n; j++) {
                double v = geodesic(at(a0, a1, i / (double) n), at(b0, b1, j / (double) n));
                if (v < best) {
                    best = v;
                    bs = i / (double) n;
                    bt = j / (double) n;
                }
            }
        }
        double h = 1.0 / n;
        double[][] directions = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {-1, -1}, {1, -1}, {-1, 1}};
        for (int k = 0; k < 2000 && h > 1e-16; k++) {
            boolean moved = false;
            for (double[] d : directions) {
                double s = Math.max(0, Math.min(1, bs + d[0] * h)), t = Math.max(0, Math.min(1, bt + d[1] * h));
                double v = geodesic(at(a0, a1, s), at(b0, b1, t));
                if (v < best) {
                    best = v;
                    bs = s;
                    bt = t;
                    moved = true;
                }
            }
            if (!moved) h /= 2;
        }
        return best;
    }

    /**
     * Checks the distance between two arcs against the brute force: the result may not exceed the brute force (an
     * upper bound) by more than the tolerance, and lies at most a little below it (the brute force may stop in a
     * local minimum, which is then reported).
     */
    private static void checkArcs(double[] a0, double[] a1, double[] b0, double[] b1) {
        double ours = distance(line(a0, a1), line(b0, b1));
        double reference = brute(a0, a1, b0, b1);
        assertTrue("ours " + ours + " reference " + reference, ours <= reference + tolerance(reference));
        assertEquals(reference, ours, Math.max(tolerance(reference), 1e-7 * reference));
    }

    // ---- tests ---------------------------------------------------------------------------------------------------

    @Test
    public void pointToPointIsTheGeodesicDistance() {
        Point<G2D> p = pt(4.35, 50.85), q = pt(2.35, 48.86);
        for (EarthModel model : EarthModel.values()) {
            assertEquals(GeodesicMeasures.distance(p, q, model), GeographicDistance.of(p, q, model), 0);
        }
    }

    @Test
    public void intersectingGeometriesAreAtDistanceZero() {
        Polygon<G2D> square = box(0, 0, 10, 10);
        assertEquals(0, distance(square, pt(5, 5)), 0);
        assertEquals(0, distance(square, box(5, 5, 15, 15)), 0);
        assertEquals(0, distance(square, box(2, 2, 3, 3)), 0);
        assertEquals(0, distance(line(new double[]{-5, 5}, new double[]{15, 5}), square), 0);
        assertEquals(0, distance(square, pt(10, 5)), 0);
    }

    @Test
    public void emptyGeometriesGiveNaN() {
        assertTrue(Double.isNaN(distance(new Point<>(WGS84), pt(0, 0))));
        assertTrue(Double.isNaN(distance(box(0, 0, 1, 1), new LineString<>(WGS84))));
    }

    @Test(expected = IllegalArgumentException.class)
    public void differentCrsThrows() {
        GeographicGeometryOperations.Default.distance(point(CoordinateReferenceSystems.WGS84, g(0, 0)),
                (Geometry<G2D>) (Geometry<?>) point(CoordinateReferenceSystems.ETRS89, g(1, 1)));
    }

    @Test
    public void pointToAMeridianOnTheSphere() {
        // a point on the equator, 3 degrees east of a meridian segment crossing the equator
        double d = GeographicDistance.of(pt(3, 0), line(new double[]{0, -10}, new double[]{0, 10}), EarthModel.SPHERE);
        assertEquals(SPHERE * Math.toRadians(3), d, 1e-8);
        // beyond the end of the segment, the closest point is its end
        d = GeographicDistance.of(pt(0, 20), line(new double[]{0, -10}, new double[]{0, 10}), EarthModel.SPHERE);
        assertEquals(SPHERE * Math.toRadians(10), d, 1e-8);
    }

    @Test
    public void pointToAnEquatorSegmentOnTheSpheroid() {
        // the equator is a geodesic, and the meridian through the point meets it at right angles
        Point<G2D> p = pt(5, 1);
        double expected = GeodesicMeasures.distance(p, pt(5, 0), EarthModel.SPHEROID);
        assertEquals(expected, distance(p, line(new double[]{0, 0}, new double[]{10, 0})), tolerance(expected));
    }

    @Test
    public void pointToLine() {
        Random random = new Random(3);
        for (int k = 0; k < 20; k++) {
            double lon = random.nextDouble() * 360 - 180, lat = random.nextDouble() * 160 - 80;
            double length = Math.pow(10, -3 + 4 * random.nextDouble());
            double[] a0 = {lon, lat}, a1 = {lon + length, lat + length * (random.nextDouble() - 0.5)};
            double[] p = {lon + length * random.nextDouble(), lat + length * (2 * random.nextDouble() - 1)};
            double ours = distance(line(a0, a1), pt(p[0], p[1]));
            double reference = brute(a0, a1, p, p);
            assertEquals(reference, ours, Math.max(tolerance(reference), 1e-7 * reference));
        }
    }

    @Test
    public void nearlyParallelArcs() {
        // the minimum lies inside both arcs
        checkArcs(new double[]{0, 45}, new double[]{3, 46}, new double[]{0.5, 45.2}, new double[]{3.5, 46.15});
        // 40 km apart
        checkArcs(new double[]{10, -30}, new double[]{12, -29}, new double[]{10.1, -29.6}, new double[]{12.1, -28.62});
        // 10 m apart over 300 km
        checkArcs(new double[]{20, 10}, new double[]{22, 11}, new double[]{20, 10.00009}, new double[]{22, 11.00009});
    }

    @Test
    public void crossingArcsInTheirExtensionsAreNotAtZero() {
        checkArcs(new double[]{0, 0}, new double[]{1, 1}, new double[]{1.5, 0}, new double[]{3, -1});
    }

    @Test
    public void nearlyAntipodalGeometries() {
        double[] a0 = {0, 10}, a1 = {1, 12}, b0 = {179.5, -11}, b1 = {-179.8, -9.5};
        double ours = distance(line(a0, a1), line(b0, b1));
        double reference = brute(a0, a1, b0, b1);
        assertTrue(ours <= reference + tolerance(reference));
        assertEquals(reference, ours, 1e-7 * reference);
    }

    @Test
    public void symmetric() {
        Geometry<G2D> a = line(new double[]{4, 50}, new double[]{5, 51}, new double[]{6, 50.5});
        Geometry<G2D> b = box(5.5, 51, 6.5, 52);
        for (EarthModel model : EarthModel.values()) {
            double ab = GeographicDistance.of(a, b, model), ba = GeographicDistance.of(b, a, model);
            assertEquals(ab, ba, tolerance(ab));
        }
    }

    @Test
    public void polygonWithAHoleAndAPointInTheHole() {
        Polygon<G2D> p = polygon(WGS84, ring(g(0, 0), g(10, 0), g(10, 10), g(0, 10), g(0, 0)),
                ring(g(2, 2), g(2, 8), g(8, 8), g(8, 2), g(2, 2)));
        // the closest boundary is the eastern side of the hole, at longitude 8
        Point<G2D> q = pt(7, 5);
        double expected = brute(new double[]{8, 2}, new double[]{8, 8}, new double[]{7, 5}, new double[]{7, 5});
        assertEquals(expected, distance(p, q), tolerance(expected));
    }

    @Test
    public void sphereIsCloseToTheSpheroid() {
        Geometry<G2D> a = line(new double[]{4, 50}, new double[]{5, 51}), b = box(6, 49, 7, 50);
        double spheroid = distance(a, b), sphere = GeographicDistance.of(a, b, EarthModel.SPHERE);
        assertEquals(spheroid, sphere, 0.005 * spheroid);
    }

    @Test
    public void throughTheOperations() {
        Geometry<G2D> a = line(new double[]{4, 50}, new double[]{5, 51}), b = box(6, 49, 7, 50);
        assertEquals(distance(a, b), GeographicGeometryOperations.Default.distance(a, b), 0);
        assertEquals(GeographicDistance.of(a, b, EarthModel.SPHERE),
                GeographicGeometryOperations.Default.distance(a, b, EarthModel.SPHERE), 0);
    }
}
