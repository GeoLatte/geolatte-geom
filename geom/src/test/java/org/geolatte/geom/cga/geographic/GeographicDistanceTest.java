package org.geolatte.geom.cga.geographic;

import org.geolatte.geom.*;
import org.geolatte.geom.GeographicGeometryOperations.EarthModel;
import org.geolatte.geom.crs.CoordinateReferenceSystems;
import org.geolatte.geom.geodesic.Geodesic;
import org.geolatte.geom.geodesic.GeodesicData;
import org.geolatte.geom.geodesic.GeodesicMask;
import org.junit.Test;

import java.util.Arrays;
import java.util.List;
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

    /** The end of the geodesic from p with the azimuth and the length. */
    private static double[] direct(double[] p, double azimuth, double length) {
        GeodesicData g = Geodesic.WGS84.Direct(p[1], p[0], azimuth, length);
        return new double[]{g.lon2, g.lat2};
    }

    private static double azimuth(double[] p, double[] q) {
        return Geodesic.WGS84.Inverse(p[1], p[0], q[1], q[0], GeodesicMask.AZIMUTH).azi1;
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
    public void longNearlyParallelArcsFarApart() {
        // beyond the 40 km of the chord bound, so that the bounds from the gradient decide; the second arc is shifted
        // along the first and turned a little, so the minimum lies inside one or both arcs
        Random random = new Random(17);
        for (int k = 0; k < 16; k++) {
            double[] a0 = {random.nextDouble() * 360 - 180, random.nextDouble() * 140 - 70};
            double length = Math.pow(10, 5 + 1.2 * random.nextDouble()), offset = Math.pow(10, 4.7 + 1.8 * random.nextDouble());
            double[] a1 = direct(a0, random.nextDouble() * 360, length);
            double side = azimuth(a0, a1) + (random.nextBoolean() ? 90 : -90);
            double[] b0 = direct(direct(a0, side, offset), azimuth(a0, a1), length * (random.nextDouble() - 0.5));
            double[] b1 = direct(b0, azimuth(b0, direct(a1, side, offset)) + 2 * (random.nextDouble() - 0.5), length);
            checkArcs(a0, a1, b0, b1);
        }
    }

    @Test
    public void parallelCopies() {
        // a line along a parallel or a meridian, and a copy with each vertex moved by the offset. Every vertex pair is
        // at the offset, and the minimum lies along the whole length: along the parallel, the edges bulge 12 mm to
        // the pole, so it is a little below the offset, a few metres from each vertex pair. All edge pairs (i, i)
        // along the parallel are the same up to a rotation; the reference is the best of three around the middle.
        int n = 300, k = n / 2;
        for (double azimuth : new double[]{0, 90}) {
            double[][] ps = new double[n][];
            for (int i = 0; i < n; i++) {
                ps[i] = azimuth == 0 ? new double[]{3.0 * i / (n - 1), 45} : new double[]{10, 40 + 3.0 * i / (n - 1)};
            }
            for (double offset : new double[]{20e3, 60e3, 300e3, 1000e3, 3000e3}) {
                double[][] qs = new double[n][];
                for (int i = 0; i < n; i++) qs[i] = direct(ps[i], azimuth, offset);
                double ours = distance(line(ps), line(qs));
                double reference = Math.min(brute(ps[k], ps[k + 1], qs[k], qs[k + 1]),
                        Math.min(brute(ps[k], ps[k + 1], qs[k + 1], qs[k + 2]), brute(ps[k + 1], ps[k + 2], qs[k], qs[k + 1])));
                String message = azimuth + " " + offset + ": ours " + ours + " reference " + reference;
                assertTrue(message, ours <= reference + tolerance(reference));
                assertEquals(message, reference, ours, Math.max(tolerance(reference), 1e-7 * reference));
            }
        }
    }

    /**
     * The first distance of the search lies near the minimum, also where the nearest piece is a point: a line along
     * a parallel or a meridian, and its vertices moved 15 km, each as a line or as points, in both orders, and a point
     * outside a polygon. It is a distance between points of the two, so at least the minimum; every vertex lies at
     * the offset from the other geometry, so it is at most that, give or take the bulge of the edges.
     */
    @Test
    public void firstDistanceLiesNearTheMinimum() {
        int n = 200;
        for (EarthModel model : EarthModel.values()) {
            for (double azimuth : new double[]{0, 90}) {
                G2D[] ps = new G2D[n], qs = new G2D[n];
                for (int i = 0; i < n; i++) {
                    double[] p = azimuth == 0 ? new double[]{2.0 * i / (n - 1), 45} : new double[]{10, 40 + 2.0 * i / (n - 1)};
                    double[] q = direct(p, azimuth, 15e3);
                    ps[i] = g(p[0], p[1]);
                    qs[i] = g(q[0], q[1]);
                }
                List<Geometry<G2D>> as = Arrays.asList(linestring(WGS84, ps), multipoint(WGS84, ps));
                List<Geometry<G2D>> bs = Arrays.asList(linestring(WGS84, qs), multipoint(WGS84, qs));
                for (Geometry<G2D> a : as) {
                    for (Geometry<G2D> b : bs) {
                        checkFirstDistance(model + " " + azimuth, a, b, model);
                        checkFirstDistance(model + " " + azimuth, b, a, model);
                    }
                }
            }
            checkFirstDistance(model.toString(), box(10, 40, 11, 41), pt(11.2, 40.5), model);
        }
    }

    private static void checkFirstDistance(String name, Geometry<G2D> a, Geometry<G2D> b, EarthModel model) {
        double first = GeographicDistance.firstDistance(a, b, model), minimum = GeographicDistance.of(a, b, model);
        String message = name + " " + a.getGeometryType() + " " + b.getGeometryType() + ": first " + first
                + ", minimum " + minimum;
        assertTrue(message, first >= minimum - tolerance(minimum));
        assertTrue(message, first <= minimum * 1.01);
    }

    /**
     * The bound of a link sees both ends of every piece: a line or an edge, more than {@code LINKS} away from the
     * other geometry, ends in a short edge towards it, whose margin (the sagitta) is below the tolerance.
     */
    @Test
    public void linksSeeBothEndsOfThePieces() {
        double[] end = {1.00005, 0}, beyond = {1.5, 0.01};
        assertEquals(geodesic(end, beyond), distance(line(new double[]{0, 0}, new double[]{1, 0}, end), pt(beyond[0], beyond[1])),
                tolerance(geodesic(end, beyond)));
        double[] start = {30, 41}, near = {30.00005, 41}, b0 = {31, 40}, b1 = {31, 42};
        double expected = brute(near, near, b0, b1);
        assertEquals(expected, distance(line(start, near), line(b0, b1)), tolerance(expected));
    }

    @Test
    public void wholeLinesAgainstTheirEdgePairs() {
        // the bounds of tree nodes against the searches of single edge pairs, which have no pruning above the edges:
        // meandering lines at all latitudes, 30 km to 3000 km apart, so that their nodes span different latitudes
        Random random = new Random(29);
        for (int k = 0; k < 12; k++) {
            int n = 10;
            double[][] as = new double[n][], bs = new double[n][];
            as[0] = new double[]{random.nextDouble() * 360 - 180, random.nextDouble() * 170 - 85};
            double heading = random.nextDouble() * 360, step = Math.pow(10, 4 + 1.7 * random.nextDouble());
            for (int i = 1; i < n; i++) as[i] = direct(as[i - 1], heading += 40 * (random.nextDouble() - 0.5), step);
            double side = random.nextDouble() * 360, offset = Math.pow(10, 4.5 + 2 * random.nextDouble());
            bs[0] = direct(as[random.nextInt(n)], side, offset);
            heading = random.nextBoolean() ? heading + 180 : random.nextDouble() * 360;
            for (int i = 1; i < n; i++) bs[i] = direct(bs[i - 1], heading += 40 * (random.nextDouble() - 0.5), step);
            double ours = distance(line(as), line(bs)), pairs = Double.POSITIVE_INFINITY;
            for (int i = 0; i + 1 < n; i++) {
                for (int j = 0; j + 1 < n; j++) pairs = Math.min(pairs, distance(line(as[i], as[i + 1]), line(bs[j], bs[j + 1])));
            }
            assertEquals("case " + k, pairs, ours, tolerance(pairs));
        }
    }

    @Test
    public void lowerBoundsOfTheSearchHold() {
        // the cheap lower bounds against GeographicLib, on random pairs of points: the scale times the angle between
        // the normals, and the bound from the chord and the curvature of geodesics, exact and polynomial
        double a = 6378137, f = 1 / 298.257223563, b = a * (1 - f), e2 = f * (2 - f);
        double kappa = a / (b * b), kappaMin = b / (a * a);
        Random random = new Random(41);
        for (int k = 0; k < 100_000; k++) {
            double[] p = {random.nextDouble() * 360 - 180, Math.toDegrees(Math.asin(2 * random.nextDouble() - 1))};
            double[] q = k % 3 == 0 ? new double[]{random.nextDouble() * 360 - 180, Math.toDegrees(Math.asin(2 * random.nextDouble() - 1))}
                    : direct(p, random.nextDouble() * 360, Math.pow(10, 2 + 5.3 * random.nextDouble()));
            double s = geodesic(p, q);
            NVector np = NVector.of(p[0], p[1]), nq = NVector.of(q[0], q[1]);
            double[] boxes = {np.getX(), np.getY(), np.getZ(), np.getX(), np.getY(), np.getZ(),
                    nq.getX(), nq.getY(), nq.getZ(), nq.getX(), nq.getY(), nq.getZ()};
            double dx = np.getX() - nq.getX(), dy = np.getY() - nq.getY(), dz = np.getZ() - nq.getZ();
            double angle = 2 * Math.asin(Math.min(1, Math.sqrt(dx * dx + dy * dy + dz * dz) / 2));
            double scale = GeographicDistance.scale(boxes, 0, boxes, 6, b * b / a, e2);
            assertTrue(k + ": " + s + " " + scale * angle, s >= scale * angle - 2e-8);
            double[] x = ecef(p, a, e2), y = ecef(q, a, e2);
            double chord = Math.sqrt(Math.pow(x[0] - y[0], 2) + Math.pow(x[1] - y[1], 2) + Math.pow(x[2] - y[2], 2));
            double bound = GeographicDistance.fromChord(chord, s, kappa, kappaMin);
            assertTrue(k + ": " + s + " " + bound, s >= bound - 2e-8);
            double cheap = GeographicDistance.chordBound(chord, chord, kappa, kappaMin);
            assertTrue(k + ": " + s + " " + cheap, s >= cheap - 2e-8);
        }
    }

    /**
     * The bound of a link P0Q0 (GeographicDistance.linkBound), point by point against GeographicLib: P and Q are
     * moved from P0 and Q0 in random directions, sideways together (where the distance shrinks with the curvature),
     * towards each other, and along the link, by up to half its length.
     */
    @Test
    public void linkBoundsHold() {
        double a = 6378137, f = 1 / 298.257223563, b = a * (1 - f), e2 = f * (2 - f);
        double kappa = a / (b * b), sqrtK = 1 / b, reach = Math.PI / 2 * b * (1 - 1e-12);
        Random random = new Random(43);
        double worstTogether = 0;
        for (int k = 0; k < 40_000; k++) {
            double[] p0 = {random.nextDouble() * 360 - 180, Math.toDegrees(Math.asin(1.98 * random.nextDouble() - 0.99))};
            double f0 = Math.pow(10, 4 + 2.95 * random.nextDouble());
            double[] q0 = direct(p0, random.nextDouble() * 360, f0);
            GeodesicData link = Geodesic.WGS84.Inverse(p0[1], p0[0], q0[1], q0[0],
                    GeodesicMask.DISTANCE | GeodesicMask.AZIMUTH);
            f0 = link.s12;
            double[] tp = GeographicDistance.tangent(p0, link.azi1), tq = GeographicDistance.tangent(q0, link.azi2);
            int kind = k % 4;
            double side = random.nextBoolean() ? 90 : -90;
            double azA = kind == 1 ? link.azi1 + side : kind == 2 ? link.azi1 : kind == 3 ? link.azi1 + 180 : random.nextDouble() * 360;
            double azB = kind == 1 ? link.azi2 + side : kind == 2 ? link.azi2 + 180 : kind == 3 ? link.azi2 : random.nextDouble() * 360;
            double scale = f0 * Math.pow(10, -6 * random.nextDouble()) / 2;
            double da = scale * random.nextDouble(), db = kind == 1 ? da : scale * random.nextDouble();
            double[] p = direct(p0, azA, da), q = direct(q0, azB, db);
            double[] x0 = ecef(p0, a, e2), y0 = ecef(q0, a, e2), x = ecef(p, a, e2), y = ecef(q, a, e2);
            double linearA = 0, linearB = 0, chordA = 0, chordB = 0;
            for (int d = 0; d < 3; d++) {
                linearA -= tp[d] * (x[d] - x0[d]);
                linearB += tq[d] * (y[d] - y0[d]);
                chordA += (x[d] - x0[d]) * (x[d] - x0[d]);
                chordB += (y[d] - y0[d]) * (y[d] - y0[d]);
            }
            double bound = GeographicDistance.linkBound(f0, linearA, linearB, Math.sqrt(chordA), Math.sqrt(chordB),
                    kappa, sqrtK, reach, 1e-8);
            double s = geodesic(p, q);
            assertTrue(k + ": kind " + kind + ", " + f0 + " " + da + " " + db + ": " + s + " < " + bound, s >= bound - 3e-8);
            // sideways together, by up to 1/10,000 of the length, the bound lies within 0.3 mm per 1,000 km
            if (kind == 1 && da <= f0 / 1e4) worstTogether = Math.max(worstTogether, (s - bound) / f0);
        }
        assertTrue("together: " + worstTogether, worstTogether < 3e-10);
    }

    // ---- a reference for nearly coincident lines: projections ----------------------------------------------------

    private static final double A2 = 6378137.0 * 6378137.0, B2 = Math.pow(6378137 * (1 - 1 / 298.257223563), 2);

    private static GeographicDistance.Primitives primitives(Geometry<G2D> g) {
        return new GeographicDistance.Primitives(GeographicElements.of(g));
    }

    private static double chord(double[] x, double[] y) {
        return Math.sqrt(Math.pow(x[0] - y[0], 2) + Math.pow(x[1] - y[1], 2) + Math.pow(x[2] - y[2], 2));
    }

    /** The parameter in [lo, hi] of the point of primitive i nearest to y in space, by Newton from both ends. */
    private static double nearest(GeographicDistance.Primitives p, int i, double[] y, double lo, double hi) {
        double best = Double.POSITIVE_INFINITY, arg = lo;
        for (double t : new double[]{lo, hi, 0.5 * (lo + hi)}) {
            for (int k = 0; k < 50; k++) {
                double[] x = p.ecef(i, t, A2, B2), v = p.velocity(i, t, A2, B2);
                double vv = v[0] * v[0] + v[1] * v[1] + v[2] * v[2];
                if (vv == 0) break;
                double next = Math.max(lo, Math.min(hi, t + ((y[0] - x[0]) * v[0] + (y[1] - x[1]) * v[1] + (y[2] - x[2]) * v[2]) / vv));
                if (next == t) break;
                t = next;
            }
            double c = chord(p.ecef(i, t, A2, B2), y);
            if (c < best) {
                best = c;
                arg = t;
            }
        }
        return arg;
    }

    /**
     * The smallest chord found between the pieces [s0, s1] of primitive i of p and [t0, t1] of primitive j of q: the
     * points of the second, sampled and then refined by golden section, each projected on the first. Returns the
     * chord and the two parameters.
     */
    private static double[] closest(GeographicDistance.Primitives p, int i, double s0, double s1,
                                    GeographicDistance.Primitives q, int j, double t0, double t1, int samples) {
        int n = t1 > t0 ? samples : 0, arg = 0;
        double[] c = new double[n + 1];
        for (int k = 0; k <= n; k++) {
            double t = n == 0 ? t0 : t0 + (t1 - t0) * k / n;
            double[] y = q.ecef(j, t, A2, B2);
            c[k] = chord(p.ecef(i, nearest(p, i, y, s0, s1), A2, B2), y);
            if (c[k] < c[arg]) arg = k;
        }
        double lo = n == 0 ? t0 : t0 + (t1 - t0) * Math.max(0, arg - 1) / n, hi = n == 0 ? t0 : t0 + (t1 - t0) * Math.min(n, arg + 1) / n;
        double g = (Math.sqrt(5) - 1) / 2;
        for (int k = 0; k < 64 && hi > lo; k++) {
            double m1 = hi - g * (hi - lo), m2 = lo + g * (hi - lo);
            double[] y1 = q.ecef(j, m1, A2, B2), y2 = q.ecef(j, m2, A2, B2);
            if (chord(p.ecef(i, nearest(p, i, y1, s0, s1), A2, B2), y1) < chord(p.ecef(i, nearest(p, i, y2, s0, s1), A2, B2), y2)) hi = m2;
            else lo = m1;
        }
        double t = 0.5 * (lo + hi);
        double[] y = q.ecef(j, t, A2, B2);
        double s = nearest(p, i, y, s0, s1), d = chord(p.ecef(i, s, A2, B2), y);
        return d < c[arg] ? new double[]{d, s, t} : new double[]{c[arg], nearest(p, i, q.ecef(j, t0 + (n == 0 ? 0 : (t1 - t0) * arg / n), A2, B2), s0, s1), t0 + (n == 0 ? 0 : (t1 - t0) * arg / n)};
    }

    /** The smallest chord found between two geometries, over all pairs of primitives, both ways. */
    private static double closest(Geometry<G2D> a, Geometry<G2D> b) {
        GeographicDistance.Primitives p = primitives(a), q = primitives(b);
        double best = Double.POSITIVE_INFINITY;
        for (int i = 0; i < p.theta.length; i++) {
            for (int j = 0; j < q.theta.length; j++) {
                best = Math.min(best, closest(p, i, 0, p.theta[i], q, j, 0, q.theta[j], 200)[0]);
                best = Math.min(best, closest(q, j, 0, q.theta[j], p, i, 0, p.theta[i], 200)[0]);
            }
        }
        return best;
    }

    @Test
    public void longEdgesMicrometresApart() {
        // lines with edges of 100 km to 1000 km, and a copy with each vertex moved a few micrometres in one
        // direction: the distance is nearly the same along every edge, so the search needs a bound without the
        // sagitta of the pieces (the plane bound), and a point of the valley for its best value. At these distances
        // the geodesic exceeds the chord by nothing, so the smallest chord is the reference.
        Random random = new Random(59);
        for (int k = 0; k < 6; k++) {
            int n = 5 + random.nextInt(6);
            double[][] ps = new double[n][], qs = new double[n][];
            ps[0] = new double[]{random.nextDouble() * 360 - 180, random.nextDouble() * 140 - 70};
            double heading = random.nextDouble() * 360;
            for (int i = 1; i < n; i++) {
                ps[i] = direct(ps[i - 1], heading += 30 * (random.nextDouble() - 0.5), Math.pow(10, 5 + random.nextDouble()));
            }
            double side = random.nextDouble() * 360, offset = Math.pow(10, -5 + 2 * random.nextDouble());
            for (int i = 0; i < n; i++) qs[i] = direct(ps[i], side, offset);
            double ours = distance(line(ps), line(qs)), reference = closest(line(ps), line(qs));
            String message = "case " + k + ": ours " + ours + " reference " + reference;
            assertTrue(message, ours <= reference + tolerance(reference));
            assertTrue(message, ours >= reference - 1e-8);
        }
    }

    @Test
    public void planeBoundsHold() {
        // the plane bound of cells against the smallest distance found in them, for pieces of nearly parallel edges
        // 1 um to 700 m apart, where the bound comes close to the distance, and of edges that cross or diverge
        double a = 6378137, f = 1 / 298.257223563, b = a * (1 - f), kappa = a / (b * b), rho = a * a / b;
        Random random = new Random(61);
        int tight = 0;
        for (int k = 0; k < 1500; k++) {
            double[] p0 = {random.nextDouble() * 360 - 180, Math.toDegrees(Math.asin(1.9 * random.nextDouble() - 0.95))};
            double heading = random.nextDouble() * 360, length = Math.pow(10, 2 + 4 * random.nextDouble());
            double[] p1 = direct(p0, heading, length);
            double offset = Math.pow(10, -6 + 10.6 * random.nextDouble()), side = heading + (random.nextBoolean() ? 90 : -90);
            double skew = k % 4 == 0 ? 0.3 : 1e-4;
            double[] q0 = direct(p0, side + 360 * skew * (random.nextDouble() - 0.5), offset * (1 + skew * random.nextDouble()));
            // one in four crosses the first edge
            double across = k % 4 == 1 ? 180 : 0;
            double[] q1 = direct(p1, azimuth(p1, p0) + 180 + across + (side - heading) + 360 * skew * (random.nextDouble() - 0.5),
                    offset * (1 + skew * random.nextDouble()));
            GeographicDistance.Primitives pa = primitives(line(p0, p1)), pb = primitives(line(q0, q1));
            if (pa.theta[0] == 0 || pb.theta[0] == 0) continue;
            double[] ua = GeographicDistance.planes(pa, A2, B2), ub = GeographicDistance.planes(pb, A2, B2);
            double ta = pa.theta[0], tb = pb.theta[0];
            double s0 = ta * random.nextDouble(), s1 = s0 + (ta - s0) * Math.pow(random.nextDouble(), 2);
            double t0 = Math.min(tb, s0 / ta * tb * (1 + 0.01 * (random.nextDouble() - 0.5)));
            double t1 = Math.min(tb, Math.max(t0, s1 / ta * tb * (1 + 0.01 * (random.nextDouble() - 0.5))));
            double[] x0 = pa.ecef(0, s0, A2, B2), x1 = pa.ecef(0, s1, A2, B2), y0 = pb.ecef(0, t0, A2, B2), y1 = pb.ecef(0, t1, A2, B2);
            double max = Math.max(Math.max(chord(x0, y0), chord(x0, y1)), Math.max(chord(x1, y0), chord(x1, y1)))
                    + kappa * Math.pow(rho * (s1 - s0), 2) / 8 + kappa * Math.pow(rho * (t1 - t0), 2) / 8 + 1e-8;
            double fmax = kappa * max / 2 >= 1 ? Double.POSITIVE_INFINITY : 2 / kappa * Math.asin(kappa * max / 2);
            double zlo = Math.min(Math.min(x0[2], x1[2]), Math.min(y0[2], y1[2]));
            double zhi = Math.max(Math.max(x0[2], x1[2]), Math.max(y0[2], y1[2]));
            double sag = kappa * Math.pow(rho * (s1 - s0), 2) / 8 + kappa * Math.pow(rho * (t1 - t0), 2) / 8 + 1e-8;
            // the chord is at least the height above either plane, as in the search
            double clo = Math.max(height(ua, y0, y1), height(ub, x0, x1)) - 3e-8;
            double bound = Math.max(GeographicDistance.plane(ua, 0, x0, x1, s1 - s0, y0, y1, zlo, zhi, sag, clo, fmax, a, b, 3e-8, null),
                    GeographicDistance.plane(ub, 0, y0, y1, t1 - t0, x0, x1, zlo, zhi, sag, clo, fmax, a, b, 3e-8, null));
            // the geodesic distance at the closest pair found, both ways: at least the smallest distance in the cell
            double[] c = closest(pa, 0, s0, s1, pb, 0, t0, t1, 16), d = closest(pb, 0, t0, t1, pa, 0, s0, s1, 16);
            double[] u = new double[2], v = new double[2];
            if (c[0] <= d[0]) {
                pa.position(0, c[1], u);
                pb.position(0, c[2], v);
            } else {
                pb.position(0, d[1], v);
                pa.position(0, d[2], u);
            }
            double found = geodesic(u, v);
            assertTrue(k + ": bound " + bound + " found " + found, bound <= found + 1e-9 + 1e-12 * found);
            if (bound > found - 1e-6) tight++;
        }
        // most cells of nearly parallel pieces are bounded within a micrometre
        assertTrue("tight " + tight, tight > 1100);
    }

    @Test
    public void planeBoundsAreTightBetweenCopies() {
        // an edge and its copy moved perpendicular to it by 1 m to 20 km: the distance between the copied vertices
        // is an upper bound of the smallest distance, and the plane bound must come within half the tolerance of it,
        // for the search to settle the pair at once
        double a = 6378137, f = 1 / 298.257223563, b = a * (1 - f), kappa = a / (b * b), rho = a * a / b;
        Random random = new Random(67);
        for (int k = 0; k < 400; k++) {
            double[] p0 = {random.nextDouble() * 360 - 180, Math.toDegrees(Math.asin(1.9 * random.nextDouble() - 0.95))};
            // along parallels and meridians, and at any azimuth
            double heading = k % 3 == 0 ? 90 : k % 3 == 1 ? 0 : random.nextDouble() * 360;
            double length = Math.pow(10, 1 + 1.5 * random.nextDouble()), offset = Math.pow(10, 4.3 * random.nextDouble());
            double[] p1 = direct(p0, heading, length);
            double side = heading + (random.nextBoolean() ? 90 : -90);
            double[] q0 = direct(p0, side, offset), q1 = direct(p1, azimuth(p1, p0) + 180 + (side - heading), offset);
            GeographicDistance.Primitives pa = primitives(line(p0, p1)), pb = primitives(line(q0, q1));
            double ta = pa.theta[0], tb = pb.theta[0];
            double[] x0 = pa.ecef(0, 0, A2, B2), x1 = pa.ecef(0, ta, A2, B2), y0 = pb.ecef(0, 0, A2, B2), y1 = pb.ecef(0, tb, A2, B2);
            double[] ua = GeographicDistance.planes(pa, A2, B2), ub = GeographicDistance.planes(pb, A2, B2);
            double sag = kappa * Math.pow(rho * ta, 2) / 8 + kappa * Math.pow(rho * tb, 2) / 8 + 1e-8;
            double max = Math.max(Math.max(chord(x0, y0), chord(x0, y1)), Math.max(chord(x1, y0), chord(x1, y1))) + sag;
            double fmax = 2 / kappa * Math.asin(kappa * max / 2);
            double zlo = Math.min(Math.min(x0[2], x1[2]), Math.min(y0[2], y1[2]));
            double zhi = Math.max(Math.max(x0[2], x1[2]), Math.max(y0[2], y1[2]));
            double clo = Math.max(height(ua, y0, y1), height(ub, x0, x1)) - 3e-8;
            double bound = Math.max(GeographicDistance.plane(ua, 0, x0, x1, ta, y0, y1, zlo, zhi, sag, clo, fmax, a, b, 3e-8, null),
                    GeographicDistance.plane(ub, 0, y0, y1, tb, x0, x1, zlo, zhi, sag, clo, fmax, a, b, 3e-8, null));
            // the distance at the closest pair in space, both ways, and at the vertices
            double upper = Math.min(geodesic(p0, q0), geodesic(p1, q1));
            double[] c = closest(pa, 0, 0, ta, pb, 0, 0, tb, 16), e = closest(pb, 0, 0, tb, pa, 0, 0, ta, 16);
            double[] u = new double[2], v = new double[2];
            pa.position(0, c[1], u);
            pb.position(0, c[2], v);
            upper = Math.min(upper, geodesic(u, v));
            pb.position(0, e[1], v);
            pa.position(0, e[2], u);
            upper = Math.min(upper, geodesic(u, v));
            String message = k + ": heading " + heading + " length " + length + " offset " + offset + " bound " + bound + " upper " + upper;
            assertTrue(message, bound <= upper + 1e-9);
            // in a search, the bound only needs to reach the best value less the tolerance
            double target = upper - tolerance(upper) / 2;
            double settled = Math.max(GeographicDistance.plane(ua, 0, x0, x1, ta, y0, y1, zlo, zhi, sag, clo, fmax, a, b, 3e-8, target),
                    GeographicDistance.plane(ub, 0, y0, y1, tb, x0, x1, zlo, zhi, sag, clo, fmax, a, b, 3e-8, target));
            assertTrue(message + " settled " + settled, settled >= target && settled <= upper + 1e-9);
        }
    }

    @Test
    public void planeBoundsHoldAcrossTheCurvature() {
        // edges along a parallel against their copies moved 5 km to 20 km toward the pole or the equator: the normal
        // curvature across them changes along the geodesics between them, and the bound must take the smallest
        double a = 6378137, f = 1 / 298.257223563, b = a * (1 - f), kappa = a / (b * b), rho = a * a / b;
        Random random = new Random(71);
        double worst = Double.NEGATIVE_INFINITY;
        for (int k = 0; k < 200; k++) {
            double lat = (random.nextBoolean() ? 1 : -1) * (10 + 70 * random.nextDouble());
            double[] p0 = {random.nextDouble() * 360 - 180, lat}, p1 = direct(p0, 90, 20 + 280 * random.nextDouble());
            double offset = 5000 + 15000 * random.nextDouble(), side = random.nextBoolean() ? 0 : 180;
            double[] q0 = direct(p0, side, offset), q1 = direct(p1, azimuth(p1, p0) + 180 + side - 90, offset);
            GeographicDistance.Primitives pa = primitives(line(p0, p1)), pb = primitives(line(q0, q1));
            double ta = pa.theta[0], tb = pb.theta[0];
            double[] x0 = pa.ecef(0, 0, A2, B2), x1 = pa.ecef(0, ta, A2, B2), y0 = pb.ecef(0, 0, A2, B2), y1 = pb.ecef(0, tb, A2, B2);
            double[] ua = GeographicDistance.planes(pa, A2, B2), ub = GeographicDistance.planes(pb, A2, B2);
            double sag = kappa * Math.pow(rho * ta, 2) / 8 + kappa * Math.pow(rho * tb, 2) / 8 + 1e-8;
            double max = Math.max(Math.max(chord(x0, y0), chord(x0, y1)), Math.max(chord(x1, y0), chord(x1, y1))) + sag;
            double fmax = 2 / kappa * Math.asin(kappa * max / 2);
            double zlo = Math.min(Math.min(x0[2], x1[2]), Math.min(y0[2], y1[2]));
            double zhi = Math.max(Math.max(x0[2], x1[2]), Math.max(y0[2], y1[2]));
            double clo = Math.max(height(ua, y0, y1), height(ub, x0, x1)) - 3e-8;
            double bound = Math.max(GeographicDistance.plane(ua, 0, x0, x1, ta, y0, y1, zlo, zhi, sag, clo, fmax, a, b, 3e-8, null),
                    GeographicDistance.plane(ub, 0, y0, y1, tb, x0, x1, zlo, zhi, sag, clo, fmax, a, b, 3e-8, null));
            double upper = Math.min(geodesic(p0, q0), geodesic(p1, q1));
            double[] c = closest(pa, 0, 0, ta, pb, 0, 0, tb, 16), e = closest(pb, 0, 0, tb, pa, 0, 0, ta, 16);
            double[] u = new double[2], v = new double[2];
            pa.position(0, c[1], u);
            pb.position(0, c[2], v);
            upper = Math.min(upper, geodesic(u, v));
            pb.position(0, e[1], v);
            pa.position(0, e[2], u);
            upper = Math.min(upper, geodesic(u, v));
            worst = Math.max(worst, (bound - upper) / tolerance(upper));
            assertTrue(k + ": lat " + lat + " offset " + offset + " side " + side + " bound " + bound + " upper " + upper,
                    bound <= upper + 1e-9);
        }
        if (System.getProperty("curvature") != null) System.out.println("CURVATURE worst (bound - upper) / tol " + worst);
    }

    @Test
    public void curvatureBoundsHold() {
        // the second fundamental form straight from A^-1, at random points and directions, against the bounds for
        // boxes of N.u and z around them, for WGS84 and a much flatter ellipsoid
        Random random = new Random(73);
        for (double flattening : new double[]{1 / 298.257223563, 0.2}) {
            double a = 6378137, b = a * (1 - flattening), d = a * a / (b * b) - 1;
            for (int k = 0; k < 20000; k++) {
                double z = b * (2 * random.nextDouble() - 1), lon = 2 * Math.PI * random.nextDouble();
                double r = a * Math.sqrt(1 - z * z / (b * b));
                double[] p = {r * Math.cos(lon), r * Math.sin(lon), z};
                double[] n = normalize(new double[]{p[0] / (a * a), p[1] / (a * a), p[2] / (b * b)});
                double[] u = normalize(new double[]{random.nextGaussian(), random.nextGaussian(), random.nextGaussian()});
                double g = dot(n, u);
                if (Math.abs(g) > 0.999) continue;
                double[] w = normalize(new double[]{u[0] - g * n[0], u[1] - g * n[1], u[2] - g * n[2]});
                double[] v = {n[1] * w[2] - n[2] * w[1], n[2] * w[0] - n[0] * w[2], n[0] * w[1] - n[1] * w[0]};
                double scale = Math.sqrt(p[0] * p[0] / Math.pow(a, 4) + p[1] * p[1] / Math.pow(a, 4) + p[2] * p[2] / Math.pow(b, 4));
                double kappa = second(w, w, a, b) / scale, twist = Math.abs(second(v, w, a, b) / scale);
                // boxes from a point to a tenth of the whole range
                double width = k % 4 == 0 ? 0 : Math.pow(10, -6 + 5 * random.nextDouble());
                double glo = Math.max(-1, g - width * random.nextDouble()), ghi = Math.min(1, g + width * random.nextDouble());
                double zlo = z - width * b * random.nextDouble(), zhi = z + width * b * random.nextDouble();
                double[] bounds = GeographicDistance.curvatures(u[2], glo, ghi, zlo, zhi, a, d);
                String message = "flattening " + flattening + " case " + k + ": kappa " + kappa + " twist " + twist
                        + " bounds " + Arrays.toString(bounds);
                assertTrue(message, bounds[0] <= kappa && kappa <= bounds[1] && twist <= bounds[2]);
            }
        }
    }

    // s^T A^-1 t
    private static double second(double[] s, double[] t, double a, double b) {
        return (s[0] * t[0] + s[1] * t[1]) / (a * a) + s[2] * t[2] / (b * b);
    }

    private static double[] normalize(double[] v) {
        double l = Math.sqrt(dot(v, v));
        return new double[]{v[0] / l, v[1] / l, v[2] / l};
    }

    private static double dot(double[] u, double[] v) {
        return u[0] * v[0] + u[1] * v[1] + u[2] * v[2];
    }

    // the smallest height of the piece y0y1 above the plane u, or 0 if it may change sign
    private static double height(double[] u, double[] y0, double[] y1) {
        double h0 = u[0] * y0[0] + u[1] * y0[1] + u[2] * y0[2], h1 = u[0] * y1[0] + u[1] * y1[1] + u[2] * y1[2];
        return h0 * h1 > 0 ? Math.min(Math.abs(h0), Math.abs(h1)) : 0;
    }

    private static double[] ecef(double[] p, double a, double e2) {
        double lat = Math.toRadians(p[1]), lon = Math.toRadians(p[0]), sin = Math.sin(lat);
        double n = a / Math.sqrt(1 - e2 * sin * sin);
        return new double[]{n * Math.cos(lat) * Math.cos(lon), n * Math.cos(lat) * Math.sin(lon), n * (1 - e2) * sin};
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
