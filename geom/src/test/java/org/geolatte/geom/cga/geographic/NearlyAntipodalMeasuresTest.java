package org.geolatte.geom.cga.geographic;

import org.geolatte.geom.*;
import org.geolatte.geom.GeographicGeometryOperations.EarthModel;
import org.geolatte.geom.builder.DSL;
import org.geolatte.geom.cga.geographic.exact.EllipsoidPredicates;
import org.junit.Test;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.Random;

import static org.geolatte.geom.builder.DSL.*;
import static org.geolatte.geom.crs.CoordinateReferenceSystems.WGS84;
import static org.junit.Assert.assertTrue;

/**
 * The area and the distance for edges close to a half-turn, and the distance on the sphere for points near the pole
 * of an arc, against references evaluated with 60 significant digits from the exact vectors of the positions.
 *
 * <p>Set {@code -Dantipodal.runs} for more random cases per angle (default 10); the largest errors are then
 * printed.</p>
 */
public class NearlyAntipodalMeasuresTest {

    private static final int RUNS = Integer.getInteger("antipodal.runs", 10);
    private static final MathContext MC = new MathContext(60);
    private static final BigDecimal EPS = new BigDecimal("1e-62");
    private static final BigDecimal PI =
            new BigDecimal("3.14159265358979323846264338327950288419716939937510582097494459230781640628620899");
    private static final BigDecimal TWO = BigDecimal.valueOf(2);
    private static final double A = 6378137, B = A * (1 - 1 / 298.257223563), R = (2 * A + B) / 3;
    /** The area of the northern hemisphere of WGS 84 per radian of longitude (as in GeographicValidationTest). */
    private static final BigDecimal HEMISPHERE_PER_RADIAN = new BigDecimal("40589732499314.759998143266071792");

    // ---- references -----------------------------------------------------------------------------------------------

    private static BigDecimal bd(double d) {
        return new BigDecimal(d);
    }

    /** The unit vector of the exact normal of a position (r c, r s, z). */
    private static BigDecimal[] unit(double[] position) {
        NVector v = NVector.of(position[0], position[1]);
        BigDecimal r = bd(v.getR());
        return unit(new BigDecimal[]{r.multiply(bd(v.getC())), r.multiply(bd(v.getS())), bd(v.getZ())});
    }

    private static BigDecimal[] unit(BigDecimal[] v) {
        BigDecimal n = norm(v);
        return new BigDecimal[]{v[0].divide(n, MC), v[1].divide(n, MC), v[2].divide(n, MC)};
    }

    private static BigDecimal norm(BigDecimal[] v) {
        return dot(v, v).sqrt(MC);
    }

    private static BigDecimal dot(BigDecimal[] u, BigDecimal[] v) {
        return u[0].multiply(v[0], MC).add(u[1].multiply(v[1], MC), MC).add(u[2].multiply(v[2], MC), MC);
    }

    private static BigDecimal[] cross(BigDecimal[] u, BigDecimal[] v) {
        return new BigDecimal[]{
                u[1].multiply(v[2], MC).subtract(u[2].multiply(v[1], MC), MC),
                u[2].multiply(v[0], MC).subtract(u[0].multiply(v[2], MC), MC),
                u[0].multiply(v[1], MC).subtract(u[1].multiply(v[0], MC), MC)};
    }

    // atan for |t| <= 1: three argument halvings, then the series
    private static BigDecimal atan(BigDecimal t) {
        for (int i = 0; i < 3; i++) {
            t = t.divide(BigDecimal.ONE.add(BigDecimal.ONE.add(t.multiply(t, MC)).sqrt(MC)), MC);
        }
        BigDecimal t2 = t.multiply(t, MC), pow = t, sum = t;
        for (int n = 1; pow.abs().compareTo(EPS) > 0; n++) {
            pow = pow.multiply(t2, MC).negate();
            sum = sum.add(pow.divide(BigDecimal.valueOf(2L * n + 1), MC), MC);
        }
        return sum.multiply(BigDecimal.valueOf(8));
    }

    private static BigDecimal atan2(BigDecimal y, BigDecimal x) {
        if (y.signum() == 0 && x.signum() == 0) return BigDecimal.ZERO;
        BigDecimal half = PI.divide(TWO, MC);
        if (y.abs().compareTo(x.abs()) <= 0) {
            BigDecimal a = atan(y.divide(x, MC));
            if (x.signum() < 0) a = y.signum() >= 0 ? a.add(PI) : a.subtract(PI);
            return a;
        }
        BigDecimal a = atan(x.divide(y, MC));
        return y.signum() > 0 ? half.subtract(a) : half.negate().subtract(a);
    }

    private static BigDecimal angle(BigDecimal[] u, BigDecimal[] v) {
        return atan2(norm(cross(u, v)), dot(u, v));
    }

    /** &Omega; of a ring (not closed) with great circle edges, reduced to [0, 4&pi;): triangles from an apex. */
    private static BigDecimal omega(double[][] ring) {
        BigDecimal[] o = unit(new BigDecimal[]{bd(0.31), bd(-0.52), bd(0.79)});
        BigDecimal sum = BigDecimal.ZERO;
        for (int i = 0; i < ring.length; i++) {
            BigDecimal[] a = unit(ring[i]), b = unit(ring[(i + 1) % ring.length]);
            BigDecimal det = dot(o, cross(a, b));
            BigDecimal den = BigDecimal.ONE.add(dot(o, a), MC).add(dot(o, b), MC).add(dot(a, b), MC);
            sum = sum.add(TWO.multiply(atan2(det, den), MC), MC);
        }
        BigDecimal full = PI.multiply(BigDecimal.valueOf(4));
        while (sum.signum() < 0) sum = sum.add(full, MC);
        while (sum.compareTo(full) >= 0) sum = sum.subtract(full, MC);
        return sum;
    }

    /** The angle between the normal of p and the arc of normals from a to b. */
    private static BigDecimal pointArc(double[] p, double[] a, double[] b) {
        BigDecimal[] up = unit(p), ua = unit(a), ub = unit(b);
        BigDecimal[] n = cross(ua, ub);
        if (dot(n, cross(ua, up)).signum() >= 0 && dot(n, cross(up, ub)).signum() >= 0) {
            BigDecimal nn = norm(n);
            return atan2(dot(up, n).abs().divide(nn, MC), norm(cross(n, up)).divide(nn, MC));
        }
        return angle(up, ua).min(angle(up, ub));
    }

    // ---- positions ------------------------------------------------------------------------------------------------

    private static double[] lonLat(double[] v) {
        return new double[]{NVector.toLongitude(v[0], v[1]), NVector.toLatitude(v[0], v[1], v[2])};
    }

    private static double[] doubles(BigDecimal[] v) {
        return new double[]{v[0].doubleValue(), v[1].doubleValue(), v[2].doubleValue()};
    }

    private static double[] random(Random random) {
        return new double[]{-180 + 360 * random.nextDouble(), Math.toDegrees(Math.asin(2 * random.nextDouble() - 1))};
    }

    /** A position at about the angle eps from the antipode of a, in a random direction. */
    private static double[] nearAntipode(double[] a, double eps, Random random) {
        double[] u = doubles(unit(a)), w = doubles(unit(random(random)));
        // the part of w perpendicular to u
        double k = u[0] * w[0] + u[1] * w[1] + u[2] * w[2];
        double[] t = {w[0] - k * u[0], w[1] - k * u[1], w[2] - k * u[2]};
        double tn = Math.sqrt(t[0] * t[0] + t[1] * t[1] + t[2] * t[2]);
        double c = Math.cos(eps), s = Math.sin(eps) / tn;
        return lonLat(new double[]{-c * u[0] + s * t[0], -c * u[1] + s * t[1], -c * u[2] + s * t[2]});
    }

    /**
     * The position at the fraction f of the arc from a to b (beyond it for f outside [0, 1]), moved by the angle h
     * off the plane of the arc.
     */
    private static double[] along(double[] a, double[] b, double f, double h) {
        BigDecimal[] ua = unit(a), ub = unit(b), c = cross(ua, ub);
        double theta = atan2(norm(c), dot(ua, ub)).doubleValue();
        BigDecimal[] n = unit(c);
        double[] p = doubles(ua), q = doubles(cross(n, ua)), m = doubles(n);
        double cf = Math.cos(f * theta), sf = Math.sin(f * theta), ch = Math.cos(h), sh = Math.sin(h);
        double[] v = new double[3];
        for (int i = 0; i < 3; i++) v[i] = (p[i] * cf + q[i] * sf) * ch + m[i] * sh;
        return lonLat(v);
    }

    private static Polygon<G2D> polygon(double[]... ring) {
        G2D[] ps = new G2D[ring.length + 1];
        for (int i = 0; i < ring.length; i++) ps[i] = g(ring[i][0], ring[i][1]);
        ps[ring.length] = ps[0];
        return DSL.polygon(WGS84, DSL.ring(ps));
    }

    private static LineString<G2D> line(double[] a, double[] b) {
        return linestring(WGS84, g(a[0], a[1]), g(b[0], b[1]));
    }

    private static Point<G2D> point(double[] p) {
        return DSL.point(WGS84, g(p[0], p[1]));
    }

    // ---- checks ---------------------------------------------------------------------------------------------------

    /** Prints a measurement when the number of runs is set. */
    private static void report(String line) {
        if (System.getProperty("antipodal.runs") != null) System.out.println(line);
    }

    /** The stated accuracy of the area: 2 nm times the perimeter, plus a relative 10^-15. */
    private static double areaTolerance(Polygon<G2D> polygon, double area, EarthModel model) {
        return 2e-9 * GeodesicMeasures.length(polygon, model) + 1e-15 * Math.abs(area) + 1e-12;
    }

    /** Returns the error relative to the tolerance. */
    private static double checkSphereArea(double[]... ring) {
        Polygon<G2D> polygon = polygon(ring);
        double ours = GeographicArea.of(polygon, EarthModel.SPHERE);
        BigDecimal reference = omega(ring).multiply(bd(R * R), MC);
        double error = bd(ours).subtract(reference, MC).doubleValue();
        double full = 4 * Math.PI * R * R;
        // near 0 and 4 pi the two may lie on opposite sides
        if (error > full / 2) error -= full;
        if (error < -full / 2) error += full;
        double tolerance = areaTolerance(polygon, reference.doubleValue(), EarthModel.SPHERE);
        assertTrue(polygon + ": error " + error + " tolerance " + tolerance, Math.abs(error) <= tolerance);
        return Math.abs(error) / tolerance;
    }

    /** Returns the error. */
    private static double checkSphereDistance(double[] p, double[] a, double[] b, double bound) {
        double ours = GeographicDistance.of(line(a, b), point(p), EarthModel.SPHERE);
        double reference = pointArc(p, a, b).multiply(bd(R), MC).doubleValue();
        double error = ours - reference;
        assertTrue("from " + p[0] + " " + p[1] + " to " + a[0] + " " + a[1] + ", " + b[0] + " " + b[1] + ": " + ours
                + " for " + reference, Math.abs(error) <= bound);
        return Math.abs(error);
    }

    // ---- area -----------------------------------------------------------------------------------------------------

    @Test
    public void areaOnTheSphere() {
        Random random = new Random(41);
        double max = 0;
        for (int k = 1; k <= 13; k++) {
            double eps = Math.pow(10, -k);
            for (int run = 0; run < RUNS; run++) {
                double[] a = random(random), b = nearAntipode(a, eps, random), c = random(random),
                        d = random(random);
                max = Math.max(max, checkSphereArea(a, b, c));
                max = Math.max(max, checkSphereArea(c, b, a));
                max = Math.max(max, checkSphereArea(a, b, c, d));
                // two nearly antipodal edges
                max = Math.max(max, checkSphereArea(a, b, c, nearAntipode(c, eps, random)));
            }
        }
        report("sphere area: error/tolerance " + max);
    }

    /** Triangles of the equator and two meridians: the fraction &Delta;&lambda;/2&pi; of a hemisphere. */
    @Test
    public void areaOfTrianglesOnTheEquator() {
        Random random = new Random(42);
        double max = 0;
        for (int k = 1; k <= 13; k++) {
            for (int run = 0; run < RUNS; run++) {
                double lon0 = run == 0 ? 0 : -180 + 360 * random.nextDouble();
                double lon1 = lon0 + 180 - Math.pow(10, -k) * (1 + random.nextDouble());
                double[] p = {lon0, 0}, q = {lon1, 0};
                BigDecimal dlon = bd(lon1).subtract(bd(lon0)).multiply(PI, MC).divide(BigDecimal.valueOf(180), MC);
                for (EarthModel model : EarthModel.values()) {
                    BigDecimal reference = model == EarthModel.SPHERE
                            ? dlon.multiply(bd(R * R), MC)
                            : dlon.multiply(HEMISPHERE_PER_RADIAN, MC);
                    for (Polygon<G2D> polygon : new Polygon[]{polygon(p, q, new double[]{lon0, 90}),
                            polygon(p, new double[]{lon1, -90}, q)}) {
                        double ours = GeographicArea.of(polygon, model);
                        double error = bd(ours).subtract(reference, MC).doubleValue();
                        double tolerance = areaTolerance(polygon, ours, model);
                        max = Math.max(max, Math.abs(error) / tolerance);
                        assertTrue(model + " " + polygon + ": error " + error + " tolerance " + tolerance,
                                Math.abs(error) <= tolerance);
                    }
                }
            }
        }
        report("equator area: error/tolerance " + max);
    }

    /**
     * Thin triangles along a nearly antipodal edge, and their complements: their &Omega; lies within the error bound of
     * 0 or 4&pi;, so the branch is decided exactly, with triangles from an apex opposite a reference point.
     */
    @Test
    public void sliversAlongANearlyAntipodalEdge() {
        Random random = new Random(47);
        double full = 4 * Math.PI * R * R;
        for (int k = 1; k <= 13; k++) {
            double eps = Math.pow(10, -k);
            for (int run = 0; run < RUNS; run++) {
                double[] a = random(random), b = nearAntipode(a, eps, random);
                for (double h : new double[]{0, 1e-16, -1e-16, 1e-15, -1e-15, 1e-13}) {
                    double[] c = along(a, b, 0.2 + 0.6 * random.nextDouble(), h);
                    // a vertex on the edge makes a ring that retraces itself, with no area or the whole surface
                    if (EllipsoidPredicates.orientation(NVector.of(a[0], a[1]), NVector.of(b[0], b[1]),
                            NVector.of(c[0], c[1])) == 0) continue;
                    for (double[][] ring : new double[][][]{{a, b, c}, {c, b, a}}) {
                        Polygon<G2D> polygon = polygon(ring);
                        double ours = GeographicArea.of(polygon, EarthModel.SPHERE);
                        BigDecimal reference = omega(ring).multiply(bd(R * R), MC);
                        double error = bd(ours).subtract(reference, MC).doubleValue();
                        double tolerance = areaTolerance(polygon, reference.doubleValue(), EarthModel.SPHERE);
                        // no reduction modulo 4 pi: a nearly empty polygon is not nearly full
                        assertTrue(polygon + ": " + ours + " for " + reference + " of " + full,
                                Math.abs(error) <= tolerance);
                    }
                }
            }
        }
    }

    /**
     * On the ellipsoid: a vertex at the middle of a nearly antipodal edge leaves the edge, and so the area, the same
     * (up to the rounding of the vertex, which moves the edge by about a nanometre).
     */
    @Test
    public void areaOnTheSpheroidIsUnchangedBySplittingAnEdge() {
        Random random = new Random(43);
        double max = 0;
        for (int k = 1; k <= 13; k++) {
            double eps = Math.pow(10, -k);
            for (int run = 0; run < RUNS; run++) {
                double[] a = random(random), b = nearAntipode(a, eps, random), c = random(random);
                double[] m = along(a, b, 0.5, 0);
                Polygon<G2D> whole = polygon(a, b, c), split = polygon(a, m, b, c);
                double x = GeographicArea.of(whole, EarthModel.SPHEROID);
                double y = GeographicArea.of(split, EarthModel.SPHEROID);
                double tolerance = areaTolerance(whole, x, EarthModel.SPHEROID)
                        + areaTolerance(split, y, EarthModel.SPHEROID) + 0.05;
                max = Math.max(max, Math.abs(x - y) / tolerance);
                assertTrue(whole + ": " + x + " split " + y, Math.abs(x - y) <= tolerance);
            }
        }
        report("split area: difference/tolerance " + max);
    }

    // ---- distance -------------------------------------------------------------------------------------------------

    @Test
    public void distanceOnTheSphereToANearlyAntipodalArc() {
        Random random = new Random(44);
        double max = 0;
        double[] offsets = {0, 1e-12, 1e-9, 1e-6, 1e-3, 0.3, 1.5};
        for (int k = 1; k <= 13; k++) {
            double eps = Math.pow(10, -k);
            for (int run = 0; run < RUNS; run++) {
                double[] a = random(random), b = nearAntipode(a, eps, random);
                for (double h : offsets) {
                    double f = -0.1 + 1.2 * random.nextDouble();
                    max = Math.max(max, checkSphereDistance(along(a, b, f, random.nextBoolean() ? h : -h), a, b, 1e-8));
                }
            }
        }
        report("antipodal distance: max error " + max);
    }

    @Test
    public void distanceOnTheSphereFromNearThePoleOfAnArc() {
        Random random = new Random(45);
        double max = 0;
        for (int k = 1; k <= 13; k++) {
            double eta = Math.pow(10, -k);
            for (int run = 0; run < RUNS; run++) {
                double[] a = random(random), b = along(a, random(random), 0.1 + 0.8 * random.nextDouble(), 0);
                // at the angle eta from the pole of the plane, towards a random point of the arc
                double[] p = along(a, b, random.nextDouble(), (random.nextBoolean() ? 1 : -1) * (Math.PI / 2 - eta));
                max = Math.max(max, checkSphereDistance(p, a, b, 1e-8));
            }
        }
        // the case of GeographicValidationTest, on one edge
        max = Math.max(max, checkSphereDistance(new double[]{0, 89.9999999}, new double[]{-60, 0},
                new double[]{60, 0}, 1e-8));
        report("pole distance: max error " + max);
    }

    /** On the ellipsoid, points on (rounded) and near a nearly antipodal edge. */
    @Test
    public void distanceOnTheSpheroidToANearlyAntipodalEdge() {
        Random random = new Random(46);
        for (int k = 1; k <= 13; k++) {
            double eps = Math.pow(10, -k);
            for (int run = 0; run < RUNS; run++) {
                double[] a = random(random), b = nearAntipode(a, eps, random);
                LineString<G2D> edge = line(a, b);
                double f = random.nextDouble();
                // the search may stop 1 µm above the minimum, GeographicLib adds 15 nm, and the rounded point lies a
                // few nm off the edge
                double on = GeographicDistance.of(edge, point(along(a, b, f, 0)), EarthModel.SPHEROID);
                assertTrue("on the edge: " + on, on <= GeographicDistance.TOLERANCE + 3e-8);
                for (double h : new double[]{1e-6, 1e-4, 1e-2}) {
                    Point<G2D> p = point(along(a, b, f, h));
                    double ellipsoid = GeographicDistance.of(edge, p, EarthModel.SPHEROID);
                    double sphere = GeographicDistance.of(edge, p, EarthModel.SPHERE);
                    assertTrue(ellipsoid + " on the sphere " + sphere, Math.abs(ellipsoid / sphere - 1) < 0.01);
                }
            }
        }
    }
}
