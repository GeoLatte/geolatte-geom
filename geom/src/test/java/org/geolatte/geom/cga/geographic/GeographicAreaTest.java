package org.geolatte.geom.cga.geographic;

import org.geolatte.geom.*;
import org.geolatte.geom.GeographicGeometryOperations.EarthModel;
import org.geolatte.geom.cga.Reverse;
import org.geolatte.geom.geodesic.Geodesic;
import org.junit.Test;

import java.util.Random;

import static org.geolatte.geom.builder.DSL.*;
import static org.geolatte.geom.crs.CoordinateReferenceSystems.WGS84;
import static org.junit.Assert.*;

public class GeographicAreaTest {

    /** The area of the WGS 84 ellipsoid. */
    private static final double TOTAL = Geodesic.WGS84.EllipsoidArea();
    private static final double A = 6378137, SPHERE = (2 * A + A * (1 - 1 / 298.257223563)) / 3;

    private static Polygon<G2D> poly(double[]... v) {
        G2D[] ps = new G2D[v.length + 1];
        for (int i = 0; i < v.length; i++) ps[i] = g(v[i][0], v[i][1]);
        ps[v.length] = ps[0];
        return polygon(WGS84, ring(ps));
    }

    private static Polygon<G2D> box(double lon0, double lat0, double lon1, double lat1) {
        return polygon(WGS84, ring(g(lon0, lat0), g(lon1, lat0), g(lon1, lat1), g(lon0, lat1), g(lon0, lat0)));
    }

    private static double area(Geometry<G2D> geometry) {
        return GeographicArea.of(geometry, EarthModel.SPHEROID);
    }

    /** The stated accuracy: 2 nm times the perimeter, plus a relative 10^-15. */
    private static double tolerance(Geometry<G2D> geometry, double area) {
        return 2e-9 * GeodesicMeasures.length(geometry, EarthModel.SPHEROID) + 1e-15 * Math.abs(area) + 1e-12;
    }

    private static void assertArea(double expected, Geometry<G2D> geometry) {
        assertEquals(expected, area(geometry), tolerance(geometry, expected));
    }

    // ---- exact closed forms ------------------------------------------------------------------------------------

    @Test
    public void lune() {
        // the lune between the meridians 10 and 40: its edges are meridians, so the area is (30/360) of the total
        assertArea(TOTAL / 12, poly(new double[]{0, -90}, new double[]{40, 0}, new double[]{0, 90},
                new double[]{10, 0}));
    }

    @Test
    public void octant() {
        assertArea(TOTAL / 8, poly(new double[]{0, 0}, new double[]{90, 0}, new double[]{0, 90}));
    }

    @Test
    public void hemisphereBoundedByTheEquator() {
        assertArea(TOTAL / 2, poly(new double[]{0, 0}, new double[]{120, 0}, new double[]{-120, 0}));
        assertArea(TOTAL / 2, poly(new double[]{0, 0}, new double[]{-120, 0}, new double[]{120, 0}));
    }

    @Test
    public void poleEquatorTriangle() {
        // the triangle from the pole to the equator between longitudes -30 and 45
        assertArea(TOTAL / 2 * 75 / 360, poly(new double[]{-30, 0}, new double[]{45, 0}, new double[]{0, 90}));
        assertArea(TOTAL / 2 * 75 / 360, poly(new double[]{45, 0}, new double[]{-30, 0}, new double[]{0, -90}));
    }

    // ---- reference values: the formula evaluated with 60 significant digits ------------------------------------

    @Test
    public void referenceValues() {
        assertArea(7.834318758585432E7, box(4.3, 50.8, 4.4, 50.9));
        assertArea(1.0080839805123473E13, box(-10, 35, 30, 70));
        assertArea(4.948157712346211E12, box(170, -10, -170, 10));
        assertArea(1.6349500478524062E12, poly(new double[]{0, 80}, new double[]{120, 80}, new double[]{-120, 80}));
        assertArea(1.3968782691523443E13, polygon(WGS84,
                ring(g(0, 0), g(40, 0), g(40, 40), g(0, 40), g(0, 0)),
                ring(g(10, 10), g(10, 30), g(30, 30), g(30, 10), g(10, 10))));
        assertArea(3.91716074516253E-5, poly(new double[]{4.35, 50.85}, new double[]{4.3500001, 50.85},
                new double[]{4.3500001, 50.8500001}));
    }

    // ---- identities --------------------------------------------------------------------------------------------

    @Test
    public void complementsSumToTheTotal() {
        Random random = new Random(7);
        for (int k = 0; k < 200; k++) {
            Polygon<G2D> p = randomPolygon(random);
            double a = area(p), c = area(Reverse.of(p));
            assertEquals(TOTAL, a + c, tolerance(p, TOTAL));
            assertTrue(a >= 0 && c >= 0);
        }
    }

    @Test
    public void tinyPolygonAndItsComplement() {
        // a 1 mm square: the rounded spherical area is far below the error of a sum near 4 pi
        Polygon<G2D> tiny = box(4.35, 50.85, 4.35000001, 50.85000001);
        double a = area(tiny);
        assertEquals(7.83e-7, a, 0.02e-7);
        assertEquals(TOTAL - a, area(Reverse.of(tiny)), tolerance(tiny, TOTAL));
    }

    @Test
    public void independentOfTheStartVertexAndALongitudeShift() {
        double[][] v = {{4, 50}, {7, 51}, {6, 54}, {3, 53}};
        double a = area(poly(v));
        assertArea(a, poly(v[2], v[3], v[0], v[1]));
        // a rotation about the polar axis leaves the area unchanged
        double[][] w = new double[v.length][];
        for (int i = 0; i < v.length; i++) w[i] = new double[]{v[i][0] + 177.5, v[i][1]};
        assertArea(a, poly(w));
    }

    @Test
    public void additiveUnderOverlay() {
        Polygon<G2D> p = poly(new double[]{0, 0}, new double[]{20, 2}, new double[]{18, 25}, new double[]{-3, 20});
        Polygon<G2D> q = poly(new double[]{8, -5}, new double[]{30, 8}, new double[]{12, 30});
        double whole = area(p);
        double parts = area(GeographicOverlay.intersection(p, q)) + area(GeographicOverlay.difference(p, q));
        assertEquals(whole, parts, 1e-9 * whole);
        double union = area(GeographicOverlay.union(p, q));
        assertEquals(union, whole + area(q) - area(GeographicOverlay.intersection(p, q)), 1e-9 * union);
    }

    @Test
    public void polygonsAroundAPoleAndAcrossTheAntimeridian() {
        // a cap of latitude 80 to 90: the polygon about the pole minus nothing, checked against its complement
        Polygon<G2D> cap = poly(new double[]{0, 80}, new double[]{90, 80}, new double[]{180, 80},
                new double[]{-90, 80});
        Polygon<G2D> shifted = poly(new double[]{-180, 80}, new double[]{-90, 80}, new double[]{0, 80},
                new double[]{90, 80});
        assertArea(area(cap), shifted);
        Polygon<G2D> across = box(175, -5, -175, 5);
        assertArea(area(box(-5, -5, 5, 5)), across);
    }

    @Test
    public void multiPolygonIsTheSumOfItsPolygons() {
        Polygon<G2D> p = box(0, 0, 1, 1), q = box(10, 10, 12, 11);
        MultiPolygon<G2D> mp = multipolygon(p, q);
        assertArea(area(p) + area(q), mp);
    }

    @Test
    public void emptyGeometryHasZeroArea() {
        assertEquals(0, area(new Polygon<>(WGS84)), 0);
    }

    // ---- the sphere ----------------------------------------------------------------------------------------------

    @Test
    public void sphereModel() {
        double total = 4 * Math.PI * SPHERE * SPHERE;
        assertEquals(total / 8, GeographicArea.of(poly(new double[]{0, 0}, new double[]{90, 0}, new double[]{0, 90}),
                EarthModel.SPHERE), 1e-15 * total);
        // the lune between the meridians 10 and 40
        assertEquals(total / 12, GeographicArea.of(poly(new double[]{0, -90}, new double[]{40, 0},
                new double[]{0, 90}, new double[]{10, 0}), EarthModel.SPHERE), 1e-15 * total);
        // close to the ellipsoidal area
        Polygon<G2D> p = box(0, 0, 10, 10);
        assertEquals(area(p), GeographicArea.of(p, EarthModel.SPHERE), 0.01 * area(p));
    }

    // ---- through the API ----------------------------------------------------------------------------------------

    @Test
    public void throughTheOperations() {
        Polygon<G2D> p = box(4.3, 50.8, 4.4, 50.9);
        assertEquals(area(p), GeographicGeometryOperations.Default.area(p), 0);
        assertEquals(GeographicArea.of(p, EarthModel.SPHERE),
                GeographicGeometryOperations.Default.area(p, EarthModel.SPHERE), 0);
    }

    private static Polygon<G2D> randomPolygon(Random random) {
        double lon = random.nextDouble() * 360 - 180, lat = random.nextDouble() * 160 - 80;
        double radius = Math.pow(10, -6 + 7 * random.nextDouble());
        int n = 3 + random.nextInt(8);
        double[][] v = new double[n][];
        for (int i = 0; i < n; i++) {
            double angle = 2 * Math.PI * i / n, r = radius * (0.5 + random.nextDouble());
            v[i] = new double[]{Math.IEEEremainder(lon + r * Math.cos(angle) / Math.cos(Math.toRadians(lat)), 360),
                    Math.max(-89.9, Math.min(89.9, lat + r * Math.sin(angle)))};
        }
        return poly(v);
    }
}
