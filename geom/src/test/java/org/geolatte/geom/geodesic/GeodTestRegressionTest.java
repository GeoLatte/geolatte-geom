package org.geolatte.geom.geodesic;

import org.junit.Assume;
import org.junit.BeforeClass;
import org.junit.Test;

import java.io.*;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.GZIPInputStream;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * Regression test of the vendored GeographicLib against Karney's test set of geodesics on WGS84, C. F. F. Karney,
 * <i>Test set for geodesics</i>, <a href="https://doi.org/10.5281/zenodo.32156">doi:10.5281/zenodo.32156</a>
 * (CC0).
 *
 * <p>The resource {@code geodesic/GeodTest-sample.dat.gz} holds every 100th line of the 500,000 lines of
 * {@code GeodTest.dat}, so all nine categories of the set are covered (random, nearly antipodal, short, near a pole,
 * between opposite poles, nearly meridional, nearly equatorial, between vertices, near vertices). To run the test on
 * the full set, pass its path (plain or gzipped) in the system property {@code geodtest.file}.</p>
 *
 * <p>The tolerances are the published accuracy of the algorithms (15 nm for distances on WGS84) with a small
 * margin, or, for the area, about three times the largest error measured on the full set in that category. The area
 * between a geodesic and the equator is badly conditioned near the poles and for short lines far from the equator,
 * hence the larger tolerances there.</p>
 */
public class GeodTestRegressionTest {

    private static final Geodesic WGS84 = Geodesic.WGS84;
    private static final double DEG = Math.PI / 180;

    /** First line of each category in the full set. */
    private static final int[] CATEGORY_START = {0, 100_000, 150_000, 200_000, 250_000, 300_000, 350_000, 400_000,
            450_000};

    /** Tolerance for S12 of the direct problem, in m², per category (measured maxima: 1.4, 0.66, 101, 0.37,
     * 12 390, 620, 0.01, 143, 150). */
    private static final double[] AREA_TOLERANCE = {5, 5, 500, 5, 50_000, 2_000, 5, 500, 500};

    private static final double DISTANCE_TOLERANCE = 15e-9;  // m; measured maximum 11.2 nm
    private static final double POSITION_TOLERANCE = 20e-9;  // m; measured maximum 15.4 nm
    private static final double AZIMUTH_TOLERANCE = 1e-9;    // rad; measured maximum 3.1e-10 rad
    private static final double REDUCED_LENGTH_TOLERANCE = 15e-9; // m; measured maximum 8.3 nm

    private static final class Line {
        final int category;
        final double lat1, lon1, azi1, lat2, lon2, azi2, s12, a12, m12, S12;

        Line(int category, double[] v) {
            this.category = category;
            lat1 = v[0]; lon1 = v[1]; azi1 = v[2]; lat2 = v[3]; lon2 = v[4]; azi2 = v[5];
            s12 = v[6]; a12 = v[7]; m12 = v[8]; S12 = v[9];
        }
    }

    private static List<Line> lines;

    @BeforeClass
    public static void load() throws IOException {
        String file = System.getProperty("geodtest.file");
        int step;
        InputStream in;
        if (file != null) {
            in = new FileInputStream(file);
            step = 1;
        } else {
            in = GeodTestRegressionTest.class.getResourceAsStream("/geodesic/GeodTest-sample.dat.gz");
            step = 100;
            file = "GeodTest-sample.dat.gz";
        }
        if (file.endsWith(".gz")) in = new GZIPInputStream(in);
        lines = new ArrayList<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in))) {
            String l;
            int index = 0;
            while ((l = r.readLine()) != null) {
                String[] f = l.trim().split("\\s+");
                double[] v = new double[10];
                for (int i = 0; i < 10; i++) v[i] = Double.parseDouble(f[i]);
                int category = 0;
                while (category + 1 < CATEGORY_START.length && index * step >= CATEGORY_START[category + 1])
                    category++;
                lines.add(new Line(category, v));
                index++;
            }
        }
        assertTrue(lines.size() >= 5000);
    }

    @Test
    public void inverseDistance() {
        for (Line t : lines) {
            GeodesicData r = WGS84.Inverse(t.lat1, t.lon1, t.lat2, t.lon2, GeodesicMask.DISTANCE);
            assertEquals(describe(t), t.s12, r.s12, DISTANCE_TOLERANCE);
        }
    }

    @Test
    public void direct() {
        double a = WGS84.EquatorialRadius();
        for (Line t : lines) {
            GeodesicData r = WGS84.Direct(t.lat1, t.lon1, t.azi1, t.s12,
                    GeodesicMask.ALL | GeodesicMask.LONG_UNROLL);
            double dy = (r.lat2 - t.lat2) * DEG * a;
            double dx = (r.lon2 - t.lon2) * DEG * a * Math.cos(t.lat2 * DEG);
            assertEquals(describe(t), 0, Math.hypot(dx, dy), POSITION_TOLERANCE);
            assertEquals(describe(t), t.azi2, r.azi2, AZIMUTH_TOLERANCE / DEG);
            assertEquals(describe(t), t.m12, r.m12, REDUCED_LENGTH_TOLERANCE);
            assertEquals(describe(t), t.a12, r.a12, 1e-12);
            assertEquals(describe(t), t.S12, r.S12, AREA_TOLERANCE[t.category]);
        }
    }

    /**
     * The inverse problem followed by the direct problem with the computed azimuth returns to point 2. This holds
     * also where the azimuth itself is badly conditioned (nearly antipodal points, vertices).
     */
    @Test
    public void inverseThenDirectReturnsToPoint2() {
        double a = WGS84.EquatorialRadius();
        for (Line t : lines) {
            GeodesicData inv = WGS84.Inverse(t.lat1, t.lon1, t.lat2, t.lon2, GeodesicMask.STANDARD);
            GeodesicData dir = WGS84.Direct(t.lat1, t.lon1, inv.azi1, inv.s12, GeodesicMask.STANDARD);
            double dy = (dir.lat2 - t.lat2) * DEG * a;
            double dlon = Math.IEEEremainder(dir.lon2 - t.lon2, 360);
            double dx = dlon * DEG * a * Math.cos(t.lat2 * DEG);
            assertEquals(describe(t), 0, Math.hypot(dx, dy), 50e-9);
        }
    }

    /**
     * The results are bit-identical on every platform and JDK, because all transcendental functions come from
     * {@code StrictMath}. A hash of all results on the sample pins them down; it changes only when the computation
     * changes, for example with a new upstream version.
     */
    @Test
    public void resultsAreReproducible() {
        Assume.assumeTrue("only for the sample", System.getProperty("geodtest.file") == null);
        long hash = 17;
        for (Line t : lines) {
            GeodesicData i = WGS84.Inverse(t.lat1, t.lon1, t.lat2, t.lon2, GeodesicMask.ALL);
            GeodesicData d = WGS84.Direct(t.lat1, t.lon1, t.azi1, t.s12, GeodesicMask.ALL | GeodesicMask.LONG_UNROLL);
            for (double v : new double[]{i.azi1, i.azi2, i.s12, i.a12, i.m12, i.M12, i.M21, i.S12,
                    d.lat2, d.lon2, d.azi2, d.a12, d.m12, d.M12, d.M21, d.S12}) {
                hash = 31 * hash + Double.doubleToLongBits(v);
            }
        }
        assertEquals(EXPECTED_HASH, hash);
    }

    private static final long EXPECTED_HASH = -8596859840780734070L;

    private static String describe(Line t) {
        return String.format("category %d: %s %s %s %s %s", t.category, t.lat1, t.lon1, t.azi1, t.lat2, t.lon2);
    }
}
